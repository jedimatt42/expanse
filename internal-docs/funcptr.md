# Function Pointer Types and Indirect Calls

## Design

### Representation

A function pointer is a 4‑byte (2‑word) value:

```
word 0: bank_id   (SAMS bank containing the function's code)
word 1: address   (16‑bit CPU address within the code window, 0xA000–0xBFFF)
```

Size: 4 bytes, alignment: 2 bytes.

This is structurally identical to `handle` — both carry bank + address. The
existing `handle` code paths (load/store 2 words, `isHandle`, `returnsAddressAsValue`,
`isPointerLike`, `isScalar`) serve as templates for the corresponding `isFuncPtr`
paths.

### Funcptr Data Constants

Funcptr literal values (from function‑to‑pointer decay, e.g. `f = add` or
`apply(add, 5)`) are stored as 2‑word data section constants:

```
$$fptr_data_add:
    data BANK_ID     ; SAMS bank containing the function's code
    data FUNC_ADDR   ; function address in code window
```

This avoids the stack‑interleaving problem that occurs when a 4‑byte funcptr
value is pushed inline between normal 2‑byte argument pushes. The `emitFuncPtrLiteral`
method just loads the address of this constant (`LI R1, $$fptr_data_add`),
producing a normal 2‑byte value that works cleanly with the push/pop protocol.

Constants are generated at codegen time for every function whose name appears
in a non‑call value context (assignment, argument passing, etc.). Detection
happens via `collectFuncPtrReferences()` which scans the IR for
`FuncPtrLiteralIr` and `ReferenceKind.FUNCTION` nodes.

### Syntax

Use `funcptr<returnType(paramTypes)>` following the `handle<struct Name>` generic‑style
pattern established in the language:

```c
funcptr<void(int)> cb;                     // variable
funcptr<void(struct VolInfo*)> vol_cb;     // typed parameter
void set_hook(funcptr<void(int)> cb);      // parameter in another function
funcptr bare;                              // bare funcptr ≡ funcptr<void(void)>
```

Bare `funcptr` (no angle brackets) is equivalent to `funcptr<void(void)>`. Casts
between funcptr types are permitted:

```c
funcptr<void(int)> typed;
funcptr bare = (funcptr)typed;            // allowed
```

Taking a function's address (`&f`) or using a function name in a value context
(function‑to‑pointer decay) produces the 2‑word value `{bank, address}`.

---

## Pipeline Changes

### Lexer

`"funcptr"` added to keyword token table.

### AST — `TypeName.java`

Added fields `funcptrReturnType: TypeName` and `funcptrParamTypes: List<TypeName>`.
Factory `TypeName.funcptr(retType, paramTypes)` creates a bare `name="funcptr"` type.
`isFuncPtr()` checks `name.equals("funcptr") && aggregateKind == null`.

A non‑canonical constructor preserves backward compatibility for existing
5‑parameter `new TypeName(...)` calls.

### Parser — `Parser.java`

`parseTypeName()` parses `funcptr<retType(paramTypes)>`:
```
"funcptr" → peek "<" ?
  → YES: parse return type → "(" → parse param types → ")" → ">"
  → NO:  bare funcptr<void(void)>
```

`looksLikeCast()` handles `(funcptr<...>)expr` lookahead.
`isTypeSpecifier()` includes `"funcptr"`.

### Semantic Analysis — `SemanticAnalyzer.java`

#### Type Resolution

`resolveTypeName()`: when `typeName.isFuncPtr()`, resolve return and parameter
types recursively, produce `SemanticType(name="funcptr", funcptrReturnType=..., funcptrParamTypes=...)`.

#### Size and Alignment

- `typeElementSize`: funcptr → 4
- `typeStorageAlignment`: funcptr → 2
- `isScalar()`: includes funcptr
- `isPointerLike()`: includes funcptr
- `sameBase()`: two funcptr types are compatible if return types and parameter
  types match; bare funcptr is compatible with any typed funcptr.

#### Call Validation

`analyzeCallExpression`: first checks if callee is an `IdentifierExpression`
that resolves to a known function (direct call). Otherwise, evaluates the callee
expression and validates it has funcptr type; then validates argument types
against the funcptr's parameter types and returns the funcptr's return type.

### IR — `ModuleIr.java`

#### `IrType`

Added `funcptrReturnType: IrType` and `funcptrParamTypes: List<IrType>`.

#### `IndirectCallIr`

```java
public record IndirectCallIr(ExpressionIr callee, List<ExpressionIr> arguments)
    implements ExpressionIr {}
```

Existing `CallIr(String functionName, ...)` stays for direct calls.

#### `FuncPtrLiteralIr`

```java
public record FuncPtrLiteralIr(String functionName) implements ExpressionIr {}
```

Carries the function name; final bank/address resolution happens at codegen
time via the data section constant `$$fptr_data_<funcName>`.

### IR Lowering — `IrLowerer.java`

#### Function‑to‑Pointer Decay

In `lowerExpression`, when an `IdentifierExpression` resolves to a function,
the resulting `ReferenceIr` now carries a `funcptr` type (instead of the
function's return type). This enables funcptr‑typed function references
everywhere.

#### Direct vs Indirect Calls

For `CallExpression` lowering:
- If callee is an `IdentifierExpression` that matches a known function (user‑defined,
  FC API, or builtin) → `CallIr(functionName, args)` — direct call.
- Otherwise → `IndirectCallIr(loweredCallee, args)` — indirect call.

### TMS9900 Backend — `Tms9900CodeGenerator.java`

#### Type Support

```java
private boolean isFuncPtr(IrType type) {
    return type.pointerDepth() == 0 && !isArray(type)
        && type.aggregateKind() == null && type.name().equals("funcptr");
}
```

- `elementSize`: funcptr → 4
- `returnsAddressAsValue`: funcptr → true (like handle)
- `isPointerLike`: funcptr → true
- Load: `emitExpression` for a funcptr variable returns the ADDRESS of the
  funcptr data (consistent with `returnsAddressAsValue`). For a FuncPtrLiteralIr
  or ReferenceKind.FUNCTION, returns the address of the data section constant
  `$$fptr_data_<name>`.
- Store: 2‑word copy from source address (`*R1 = bank, @2(R1) = addr`) to
  destination address (`*R_WORK, @2(R_WORK)`).

#### Funcptr Data Constants

Generated during `generate()`:
1. `collectFuncPtrReferences(module)` scans all function IRs for
   `FuncPtrLiteralIr` and `ReferenceKind.FUNCTION` nodes.
2. For each referenced function, reserves 4 bytes at the end of the data section.
3. Writes `{bank, address}` and registers the `$$fptr_data_<name>` symbol.

#### Indirect Call (`emitIndirectCall`)

Arguments are set up in R1‑R7 first (standard ABI). Then R1 (first argument)
is saved on the stack. The funcptr callee is evaluated next, and the bank and
address are loaded from the funcptr data. The bank is saved to R3 (REG_TEMP)
to free R1 for the argument restore. Then R1 is restored from the stack. The
bank is moved to R2 (REG_WORK) and passed to `emitTrampolineIndirectCall(R2, R9)`
along with the address in R9 (REG_SCRATCH).

The trampoline data is built on the stack and the SAMS trampoline at `>2004`
is called. R1 (the first argument) passes through the trampoline unchanged to
the target function.

No same‑bank runtime check is implemented — the trampoline is always used.
This can be optimized later.

---

## FC API Signatures

### `fc_api_signatures.txt`

Both callback‑based APIs are unmarked with proper funcptr parameter types:

```
25 int dsr_catalog(struct DeviceServiceRoutine*, char*, funcptr<void(struct VolInfo*)>, funcptr<void(struct DirEntry*)>)
73 void term_set_identify_hook(funcptr<void(int)>)
```

### `ApiRegistry`

`parseSignatureLine` splits parameters at commas (with depth tracking for
nested `<>`). `parseApiType` and `parseApiIrType` handle `funcptr<retType(params)>`
recursively.

---

## Callback Adapters

When an Expanse function's address is passed to an FC API that expects a
callback (e.g. `term_set_identify_hook(myCb)`), the compiler generates a
callback adapter stub in the data section. At call‑back time, the SAMS code
window (`0xA000‑0xBFFF`) may show any bank — not necessarily the callback's bank.

A **callback adapter** is a small piece of code that:
1. Saves the current code window SAMS mapper state
2. Maps the callback function's bank
3. Calls the callback
4. Restores the original code window state
5. Returns to FC

The adapter must be placed in a location that's accessible regardless of the
current SAMS mapping. Since FC API dispatch at `>2000` does NOT touch the SAMS
mapper (it only switches cartridge ROM banks via `0x6000‑0x7FFF`), the SAMS
data pages at `0xC000‑0xFFFF` are preserved during FC calls. Adapters can
therefore be placed in the data section's resident pages 1‑3
(`0xD000‑0xDFFF`, never swapped by the compiler's page‑switching logic).

### Design

1. **Detection**: Scan FC API call arguments in `emitCall`. If an argument is
   a `ReferenceIr(FUNCTION)` or `FuncPtrLiteralIr` and the API parameter type
   starts with `funcptr<`, mark that function as needing an adapter.

2. **Generation**: For each marked function, generate an adapter in a 128‑byte
   slot at the end of the data section (pages 1‑3). The adapter code:
   - Saves R11 (FC's return address) and the incoming R1 callback argument
   - Reads current code window mapper registers at `0x4014`/`0x4016`
   - Computes SAMS page = `procInfoPtr‑>base_page + callback_bank * 2`
     and places the page number in the high byte (`SWPB`) before writing the
     mapper registers
   - Maps pages for the callback's bank
   - Restores the callback argument into R1
   - BL to the callback function
   - Restores mapper registers
   - Returns to FC

3. **Substitution**: In `emitCall`, when the argument is a direct function
   reference and the API parameter is `funcptr<...>`, emit the adapter's
   16‑bit data address instead of the funcptr data constant address.

4. **Reservation**: Reserve 512 bytes at data offset 4096+ (page 1,
   `0xD000+`), 128 bytes per slot. Auto‑pad the data section to at least
   4K + 512 bytes.

### Adapter Code

```asm
; $$cb_adapter_<funcName>
; Called by FC. Saves/restores code window SAMS state.

AI  R10, -2
MOV R11, *R10                     ; save FC's return address
AI  R10, -2
MOV R1, *R10                      ; save callback argument

LI  R12, >1E00                    ; SAMS mapper CRU base
SBO 0                              ; enable mapper register access
MOV @>4014, R1                    ; read 0xA000 window page
MOV @>4016, R2                    ; read 0xB000 window page
SBZ 0                              ; disable mapper
AI  R10, -4
MOV R1, *R10                      ; save lower page
MOV R2, @2(R10)                   ; save upper page

MOV @procInfoPtr, R12             ; >2006: ProcInfo pointer
MOV *R12, R1                      ; R1 = proc_base
AI  R1, CALLBACK_BANK_MUL2        ; R1 = proc_base + bank*2 (lower page)
SWPB R1                           ; page number lives in the SAMS high byte
LI  R12, >1E00
SBO 0
MOV R1, @>4014                    ; map lower page at 0xA000
AI  R1, >0100                     ; upper page = lower + 1
MOV R1, @>4016                    ; map upper page at 0xB000
SBZ 0

MOV @4(R10), R1                   ; restore callback argument

BL  @CALLBACK_ADDRESS              ; call actual callback

LI  R12, >1E00
SBO 0
MOV *R10, @>4014                  ; restore 0xA000 page
MOV @2(R10), @>4016              ; restore 0xB000 page
SBZ 0

AI  R10, 4                        ; drop saved pages
AI  R10, 2                        ; drop saved argument
MOV *R10+, R11
B   *R11
```

---

## Edge Cases

| Case                         | Behavior                                                                         |
| ---------------------------- | -------------------------------------------------------------------------------- |
| Bare `funcptr`               | ≡ `funcptr<void(void)>`                                                          |
| Cast expression              | `(funcptr<void(int)>)expr` — reinterprets 4 bytes                                |
| Null funcptr                 | `funcptr<void(int)> cb = 0;` — both words zero; calling crashes                  |
| `&func`                      | Produces `{bank, address}` — stored as data constant                             |
| Function‑to‑pointer decay    | `cb = funcName` — same as `&funcName`, uses data constant                        |
| Indirect call                | Always through SAMS trampoline at `>2004` (same‑bank opt deferred)               |
| Funcptr as struct member     | 4 bytes inline                                                                   |
| Funcptr array                | `funcptr<void(int)> cbs[10]` — 40 bytes                                          |
| `sizeof(funcptr<void(int)>)` | 4                                                                                |
| Comparison                   | `cb1 == cb2` — compares both words                                               |
| Passing funcptr as arg       | Address of `$$fptr_data_<name>` constant (2 bytes, standard push/pop)            |
| Passing funcptr to FC API    | Compiler generates callback adapter stub in data section                         |
| Return funcptr from function | Stack‑allocated literal, returned as address (like handle)                       |
| Funcptr param in callee      | Frame stores 16‑bit pointer to funcptr data; param deref uses double indirection |
| dataTotalSize grows          | 4 bytes per referenced funcptr function                                          |

---

## Implementation Plan — Callback Adapters

### Overview

When a user passes an Expanse function to an FC API that expects a callback:
```c
void myCallback(int flag) { ... }
int main(char* args) {
    term_set_identify_hook(myCallback);
}
```

The compiler generates a small adapter stub in the data section (resident pages
1‑3 at `0xD000‑0xDFFF`). The adapter's address is passed to the FC API. When
FC later calls this address, the adapter saves the current SAMS code window
mapping, maps the callback's bank, calls the callback, restores the mapping,
and returns to FC.

### Implementation Steps

#### Step 1: Adapter Detection in `Tms9900CodeGenerator.generate()`

After the function lowering and bank assignment (after `functionBankMap` is
populated), scan all `CallIr` nodes in every function body. For each call
whose name matches an FC API import, check the API's parameter types.
If a parameter type starts with `funcptr<` and the corresponding argument is
a `ReferenceIr(FUNCTION)` or `FuncPtrLiteralIr`, mark the referenced function
as needing an adapter.

**Output**: `Set<String> needsAdapter`

#### Step 2: Data Section Reservation

Reserve adapter code space at the end of the data section:

```java
int adapterBase = align(dataTotalSize, 2);
int adapterSize = needsAdapter.size() * ADAPTER_STUB_SIZE; // 64 bytes each
// Pad to guarantee page 1 presence if data < 4K
int minDataSize = 4096 + 256;
if (adapterBase + adapterSize < minDataSize) {
    adapterBase = Math.max(adapterBase, 4096);
}
dataTotalSize = adapterBase + adapterSize;
```

Track adapter addresses per function:
```java
Map<String, Integer> adapterAddrs = new LinkedHashMap<>();
int off = adapterBase;
for (String name : needsAdapter) {
    adapterAddrs.put(name, DATA_BASE_ADDRESS + off);
    off += ADAPTER_STUB_SIZE;
}
```

#### Step 3: Adapter Code Generation

For each adapter, emit ~44 bytes of code using a `FunctionBuilder` (as a
temporary code buffer), then extract the assembled bytes into `dataBytes`.
Encode using `Tms9900Assembler` to produce raw words with no unresolved
symbols (all addresses known at this point — bank from `functionBankMap`,
func address from `symbolAddresses`, CRU addresses are constants).

```java
private byte[] buildCallbackAdapter(String funcName,
    Map<String, Integer> bankMap, Map<String, Integer> addrMap) {

    int bankId = bankMap.getOrDefault(funcName, 0);
    int funcAddr = addrMap.getOrDefault(funcName, 0);
    Tms9900Assembler asm = new Tms9900Assembler();
    List<Integer> words = new ArrayList<>();

    // AI R10, -2
    addEncoded(words, asm.encodeRegisterImmediate(AI, R10, -2, null));
    // MOV R11, *R10
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, R(R11), ind(R10)));
    // LI R12, >1E00
    addEncoded(words, asm.encodeRegisterImmediate(LI, R12, 0x1E00, null));
    // SBO 0
    addEncoded(words, asm.encodeCruBit(SBO, 0));
    // MOV @>4014, R1
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, abs(0x4014), R(R1)));
    // MOV @>4016, R2
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, abs(0x4016), R(R2)));
    // SBZ 0
    addEncoded(words, asm.encodeCruBit(SBZ, 0));
    // AI R10, -4
    addEncoded(words, asm.encodeRegisterImmediate(AI, R10, -4, null));
    // MOV R1, *R10
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, R(R1), ind(R10)));
    // MOV R2, @2(R10)
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, R(R2), idx(R10, 2)));

    // MOV @procInfoPtr, R12
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, abs(0x2006), R(R12)));
    // MOV *R12, R1
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, ind(R12), R(R1)));
    // AI R1, bank * 2
    addEncoded(words, asm.encodeRegisterImmediate(AI, R1, bankId * 2, null));
    // MOV R1, R2
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, R(R1), R(R2)));
    // INC R2
    addEncoded(words, asm.encodeSingleGeneralAddress(INC, R(R2)));

    // LI R12, >1E00; SBO 0; MOV R1, @>4014; MOV R2, @>4016; SBZ 0
    addEncoded(words, asm.encodeRegisterImmediate(LI, R12, 0x1E00, null));
    addEncoded(words, asm.encodeCruBit(SBO, 0));
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, R(R1), abs(0x4014)));
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, R(R2), abs(0x4016)));
    addEncoded(words, asm.encodeCruBit(SBZ, 0));

    // BL @funcAddr
    addEncoded(words, asm.encodeGeneralAddressPair(BL, abs(funcAddr), R(0)));

    // LI R12, >1E00; SBO 0; MOV *R10, @>4014; MOV @2(R10), @>4016; SBZ 0
    addEncoded(words, asm.encodeRegisterImmediate(LI, R12, 0x1E00, null));
    addEncoded(words, asm.encodeCruBit(SBO, 0));
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, ind(R10), abs(0x4014)));
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, idx(R10, 2), abs(0x4016)));
    addEncoded(words, asm.encodeCruBit(SBZ, 0));

    // AI R10, 4; MOV *R10+, R11; B *R11
    addEncoded(words, asm.encodeRegisterImmediate(AI, R10, 4, null));
    addEncoded(words, asm.encodeGeneralAddressPair(MOV, auto(R10), R(R11)));
    addEncoded(words, asm.encodeGeneralAddressPair(B, ind(R11), R(R11)));

    byte[] bytes = new byte[ADAPTER_STUB_SIZE];
    for (int i = 0; i < words.size() && i * 2 < bytes.length; i++) {
        bytes[i * 2] = (byte)(words.get(i) >>> 8);
        bytes[i * 2 + 1] = (byte) words.get(i);
    }
    return bytes;
}
```

Add the adapter address to `symbolAddresses`:
```java
symbolAddresses.put("$$cb_adapter_" + funcName, adapterAddr);
```

#### Step 4: FC API Call Argument Substitution

In `emitCall`, when processing an FC API call argument:
- If the argument is a `FuncPtrLiteralIr` or `ReferenceIr(FUNCTION)` and the
  API parameter type starts with `funcptr<`, emit `LI R1, $$cb_adapter_funcName`
  instead of `LI R1, $$fptr_data_funcName`.
- If the argument is any other funcptr‑typed expression (variable, cast),
  emit a compile‑time error since the compiler cannot guarantee the callback
  lives at a known bank.

#### Step 5: Tests

| Test                             | What it covers                                                |
| -------------------------------- | ------------------------------------------------------------- |
| `callbackAdapterGenerated`       | Adapter stub emitted for function passed to `dsr_catalog`     |
| `fcApiCallSubstitutesAdapter`    | `LI R1, $$cb_adapter_*` instead of `$$fptr_data_*`            |
| `adapterSaveRestoreCodeWindow`   | Adapter contains MOV/SBO/SBZ save/restore sequence            |
| `dsrCatalogSignatureParsed`      | `funcptr<void(struct VolInfo*)>` parsed correctly             |
| `setIdentifyHookSignatureParsed` | `funcptr<void(int)>` parsed correctly                         |
| `nonFuncptrArgToCallbackApi`     | Error when passing funcptr variable to callback API parameter |

### Files to Change

| File                        | Change                                                                 |
| --------------------------- | ---------------------------------------------------------------------- |
| `Tms9900CodeGenerator.java` | Add adapter detection, code generation, FC API arg substitution        |
| `Tms9900CodeGenerator.java` | Add `ADAPTER_STUB_SIZE` constant, data section reservation             |
| `ApiSymbol.java`            | Add `funcptrReturnType`/`funcptrParamTypes` fields (for type matching) |
| `Tms9900CodeGenerator.java` | `emitCall()`: check for funcptr params, substitute adapter addr        |

### Constants

```java
private static final int ADAPTER_STUB_SIZE = 64;  // pad to 64 bytes
private static final int PROC_INFO_PTR = 0x2006;
private static final int SAMS_CRU_BASE = 0x1E00;
private static final int SAMS_BOT_ADDR = 0x4014;   // 0xA000 window
private static final int SAMS_TOP_ADDR = 0x4016;   // 0xB000 window
```

---

## Implementation Status

| Step                           | Status                                 |
| ------------------------------ | -------------------------------------- |
| 1. Type system                 | ✓ Implemented                          |
| 2. Lexer + Parser              | ✓ Implemented                          |
| 3. Semantic analysis           | ✓ Implemented                          |
| 4. IR                          | ✓ Implemented                          |
| 5. Backend — type support      | ✓ Implemented                          |
| 6. Backend — indirect calls    | ✓ Implemented (always via trampoline)  |
| 7. Backend — callback adapters | ❌ Not yet implemented (see plan above) |
| 8. API signature parsing       | ✓ Implemented                          |
| 9. Grammar doc                 | ✓ Updated                              |
| 10. Tests                      | ✓ 174 tests pass                       |

---

## Decision Log

### 2026‑06‑03

- Function pointers are always a 2‑word `{bank, address}` structure, 4 bytes,
  structurally identical to `handle`.
- Syntax uses `funcptr<retType(paramTypes)>` generic‑style, matching the
  `handle<struct Name>` pattern.
- Bare `funcptr` ≡ `funcptr<void(void)>`; casts between funcptr types allowed.
- Indirect calls always use the SAMS trampoline (same‑bank optimization deferred).
- Funcptr literal `{bank, address}` is stored as a data section constant
  (`$$fptr_data_<name>`) rather than inline stack allocation, avoiding
  argument push/pop interleaving issues.
- Indirect call argument passing: evaluates funcptr callee first, saves its
  bank/addr, then sets up arguments. Uses R3 (REG_TEMP) as temporary storage
  for the bank value so R1 remains available for the first argument.
- Callback adapters for FC API calls deferred. Design is specified above
  under "Callback Adapters (Not Yet Implemented)".
- `dsr_catalog` and `term_set_identify_hook` unmarked and added to
  `fc_api_signatures.txt` with funcptr parameter types.
