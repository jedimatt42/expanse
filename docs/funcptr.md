# Function Pointer Types and Indirect Calls

## Design

### Representation

A function pointer is a 4‑byte (2‑word) value:

```
word 0: bank_id   (SAMS bank containing the function's code)
word 1: address   (16‑bit CPU address within the code window, 0xA000–0xBFFF)
```

Size: 4 bytes, alignment: 2 bytes.

This is structurally identical to `handle` — both carry bank + offset. The
existing `handle` code paths (load/store 2 words, `isHandle`, `returnsAddressAsValue`,
`isPointerLike`, `isScalar`) serve as templates for the corresponding `isFuncPtr`
paths.

### Syntax

Use `funcptr<returnType(paramTypes)>` following the `handle<struct Name>` generic‑style
pattern established in the language:

```c
funcptr<void(int)> cb;                     // variable
funcptr<void(struct VolInfo*)> vol_cb;     // typed parameter
void set_hook(funcptr<void(int)> cb);      // parameter in another function
funcptr<> bare;                            // bare funcptr ≡ funcptr<void(void)>
```

Bare `funcptr` (no angle brackets) is equivalent to `funcptr<void(void)>`. Casts
between funcptr types are permitted:

```c
funcptr<void(int)> typed;
funcptr<> bare = (funcptr<>)typed;         // allowed
```

Taking a function's address (`&f`) or using a function name in a value context
(function‑to‑pointer decay) produces the 2‑word value `{bank, address}`.

---

## Pipeline Changes

### Lexer

Add `"funcptr"` to the keyword token table.



### AST — `TypeName.java`

Add two new fields mirroring `handleTarget`:

```java
public record TypeName(
    String name,
    AggregateKind aggregateKind,
    TypeName handleTarget,
    int pointerDepth,
    List<Integer> arrayLengths,
    TypeName funcptrReturnType,
    List<TypeName> funcptrParamTypes
) {
    public static TypeName funcptr(TypeName returnType, List<TypeName> paramTypes) {
        return new TypeName("funcptr", null, null, 0, List.of(), returnType, paramTypes);
    }

    public boolean isFuncPtr() {
        return name.equals("funcptr") && aggregateKind == null;
    }
}
```

Existing record‑canonical constructors remain unchanged — the old `new TypeName(name, aggregateKind, handleTarget, pointerDepth, arrayLengths)` form
compiles without the new fields because Java records support both canonical
and compact constructors (add the new fields with `null` / `List.of()` defaults).

### Parser — `Parser.java`

`parseTypeName()` gains a `"funcptr"` branch:

```
"funcptr" → peek "<" ?
  → YES: advance past "<", parse return type → peek "(" →
         ")" → bare `funcptr<void(void)>`
         else parse parameter‑type list → ")" → ">" → funcptr(return, params)
  → NO:  bare funcptr (void(void))
```

`looksLikeCast()` gains a `funcptr` lookahead case to distinguish
`(funcptr<void(int)>)expr` from `(funcptr < expr`.

`isTypeSpecifier()` includes `"funcptr"`.

### Semantic Analysis — `SemanticAnalyzer.java`

#### Type Resolution (`resolveTypeName`)

When `typeName.isFuncPtr()` is true, produce a `SemanticType` with:

- `name = "funcptr"`
- `funcptrReturnType` = resolved return type
- `funcptrParamTypes` = resolved parameter types
- `pointerDepth = 0`, `arrayLengths = []`, `aggregateKind = null`, `handleTarget = null`

#### Size and Alignment

- `typeElementSize`: funcptr → 4
- `typeStorageAlignment`: funcptr → 2

#### Type Checks

- `isScalar()`: return true if funcptr (like handle)
- `isPointerLike()`: return true if funcptr (like handle)
- `elementType()`: dereferencing a funcptr → error (function pointers are not
  data pointers; you call them, not dereference them)
- `addressOf()`: `&funcptrVar` → pointer to funcptr (pointerDepth + 1)

#### Type Compatibility (`sameBase`)

Two funcptr types are compatible if return types and parameter types match
element‑wise (same rules as function‑type compatibility). A typed funcptr is
assignable to/from bare `funcptr`.

#### Call Validation (`analyzeCallExpression`)

Relax the identifier‑only callee restriction:

```java
ExpressionInfo calleeInfo = analyzeExpression(callExpression.callee(), true);
if (calleeInfo.type().isFuncPtr()) {
    // indirect call: validate args against funcptr's parameter types
    // ...
} else if (callExpression.callee() instanceof IdentifierExpression ident) {
    // existing direct-call logic
}
```

### IR — `ModuleIr.java`

#### `IrType`

Add funcptr fields:

```java
public record IrType(
    String name, AggregateKind aggregateKind,
    int pointerDepth, List<Integer> arrayLengths,
    IrType handleTarget,
    IrType funcptrReturnType, List<IrType> funcptrParamTypes
) { ... }
```

#### `IndirectCallIr`

New node for calls through a funcptr expression:

```java
public record IndirectCallIr(ExpressionIr callee, List<ExpressionIr> arguments)
    implements ExpressionIr {}
```

The existing `CallIr(String functionName, ...)` stays for direct calls.

### IR Lowering — `IrLowerer.java`

#### Funcptr Type Conversion

`resolveTypeName(TypeName, ...)`: when `typeName.isFuncPtr()`, recursively
lower `funcptrReturnType` and `funcptrParamTypes`.

#### `&function` / Function‑to‑Pointer Decay

When a function reference appears in a value context:

```java
// In lowerExpression, for a ReferenceIr(FUNCTION) in non-callee position:
if (ref.kind() == ReferenceKind.FUNCTION && !isCallee) {
    // Return the funcptr literal value {bank, address}
    // bank is resolved at codegen time from functionBankMap
    // address is resolved at codegen time from symbolAddresses
}
```

The IR carries the function name; final bank/address resolution is at codegen
time.

#### Indirect Calls

When the callee of a `CallExpression` is not an `IdentifierExpression` (or is
an identifier with funcptr type), lower to `IndirectCallIr`:

```java
if (callExpr.callee() is funcptr-typed) {
    return new IndirectCallIr(lowerExpression(callee), loweredArgs);
}
```

#### Adapter‑Needs Tracking

During FC API call lowering: if an argument is a `ReferenceIr(FUNCTION)` and
the API parameter type is `funcptr<...>`, record that function as needing a
callback adapter. The adapter is generated at codegen time only for marked
functions.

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
- **Load**: `MOV @funcptr_var, R1; MOV @funcptr_var+2, R2` — bank in R1, addr in R2
- **Store**: `MOV R1, @target; MOV R2, @target+2` — writes both words
- **Handle‑style copy**: same 2‑word copy pattern as `storeLValue` for handle

#### Indirect Call (`emitIndirectCall`)

```asm
; R1 = bank, R2 = address from funcptr load
; CALLER_BANK_ID is a compile-time constant

CI  R1, CALLER_BANK_ID        ; compare target bank with current bank
JEQ same_bank

; --- Cross-bank: SAMS trampoline via stack tramp data ---
AI  R10, -6                   ; 6 bytes for {target_bank, return_bank, func_addr}
MOV R1, *R10                  ; target bank
LI  R3, CALLER_BANK_ID
MOV R3, @2(R10)               ; return bank
MOV R2, @4(R10)               ; func address
AI  R10, -2                   ; 2 bytes to save R11
MOV R11, *R10
MOV R10, R3
AI  R3, 2                     ; R3 points past R11 save → the tramp data
MOV R3, @>2002                ; set SAMS trampoline data pointer
MOV @>2004, R3
BL  *R3                       ; call FC SAMS trampoline
AI  R10, 6                    ; free tramp data
MOV *R10+, R11                ; restore return address
JMP done

; --- Same-bank: BL indirect ---
same_bank:
BL  *R2                       ; same bank, just call indirectly

done:
```

#### Callback Adapters

**Placement:** Data section offset 4096–4351 (256 bytes, page 1 at `0xD000`).
Auto‑pad data section to at least 4K + 256 to guarantee page 1 exists.

**Generation per `needsAdapter` function:**

```asm
; $$cb_adapter_<funcName>
; Called by FC (code at 0x6000-0x7FFF, SAMS mapper untouched)
; Placed in data page 1 (0xD000-0xDFFF, always resident)

AI  R10, -2
MOV R11, *R10                     ; save FC's return address

; Save current code window SAMS mapper state
LI  R12, >1E00                    ; SAMS mapper CRU base
SBO 0
MOV @>4014, R1                    ; read 0xA000 window page
MOV @>4016, R2                    ; read 0xB000 window page
SBZ 0
AI  R10, -4
MOV R1, *R10                      ; save lower page
MOV R2, @2(R10)                   ; save upper page

; Map callback's bank into code window
; SAMS pages = proc_base + bank*2, proc_base+1
MOV @procInfoPtr, R12             ; >2006: ProcInfo pointer
MOV *R12, R1                      ; R1 = proc_base
AI  R1, CALLBACK_BANK_MUL2        ; R1 = proc_base + bank*2 (lower page)
MOV R1, R2
INC R2                            ; R2 = lower + 1 (upper page)

LI  R12, >1E00
SBO 0
MOV R1, @>4014                    ; map lower page at 0xA000
MOV R2, @>4016                    ; map upper page at 0xB000
SBZ 0

BL  @CALLBACK_ADDRESS              ; call actual callback

; Restore
LI  R12, >1E00
SBO 0
MOV *R10, @>4014                  ; restore 0xA000 page
MOV @2(R10), @>4016              ; restore 0xB000 page
SBZ 0

AI  R10, 4
MOV *R10+, R11
B   *R11
```

Size: ~22 words (44 bytes) per adapter. Max ~4 fit in the 256‑byte reservation.

#### FC API Call Argument Substitution

When lowering an FC API call argument:
- If the argument is a function reference and the API parameter type is
  `funcptr<...>`, emit the adapter's 16‑bit address (resident data address
  in `0xD000‑0xDFFF`) instead of the 2‑word funcptr value.
- If the argument is already a funcptr‑typed expression (variable, cast),
  emit a compile‑time error: only direct function references can be passed
  to FC API callback parameters in v1.

---

## FC API Signatures

### `fc_api_signatures.txt`

Unmark the two callback‑based APIs with proper funcptr parameter types:

```
25 int dsr_catalog(struct DeviceServiceRoutine*, char*, funcptr<void(struct VolInfo*)>, funcptr<void(struct DirEntry*)>)
73 void set_identify_hook(funcptr<void(int)>)
```

### `ApiRegistry`

Extend signature parsing to handle `funcptr<retType(paramTypes)>` syntax.
Nested type names (like `struct VolInfo*`) are allowed inside the angle
brackets.

---

## Edge Cases

| Case | Behavior |
|------|----------|
| Bare `funcptr` | ≡ `funcptr<void(void)>` |
| Cast expression | `(funcptr<void(int)>)expr` — reinterprets 4 bytes |
| Null funcptr | `funcptr<void(int)> cb = 0;` — both words zero; calling crashes |
| `&func` | Produces `{bank, address}` from `functionBankMap` / `symbolAddresses` |
| Function‑to‑pointer decay | `cb = funcName` — same as `&funcName` |
| Same‑bank indirect call | Runtime check → `BL *Rx` |
| Cross‑bank indirect call | Runtime check → stack tramp + `>2004` |
| Funcptr as struct member | 4 bytes inline |
| Funcptr array | `funcptr<void(int)> cbs[10]` — 40 bytes |
| `sizeof(funcptr<void(int)>)` | 4 |
| Comparison | `cb1 == cb2` — compares both words |
| Passing funcptr to FC API | Adapter's 16‑bit address substituted |
| Data section < 4K | Auto‑padded to 4K + 256 adapter region |
| Adapter capacity exceeded | Compile‑time error (>4 adapters needed) |

---

## Implementation Order

1. **Type system** — `TypeName`, `SemanticType`, `IrType`: add funcptr fields,
   factory methods, `isFuncPtr()`, size/alignment
2. **Lexer + Parser** — `funcptr` keyword, grammar, type parsing, cast parsing
3. **Semantic analysis** — funcptr type resolution, call validation for indirect
   callees, function‑to‑pointer decay
4. **IR** — `IrType` funcptr fields, `IndirectCallIr` node, lowering of funcptr
   construction and indirect calls, adapter‑needs tracking
5. **Backend — type support** — `isFuncPtr()`, elementSize, load/store 2‑word
   values, `returnsAddressAsValue`
6. **Backend — indirect calls** — `emitIndirectCall()` with runtime bank check,
   stack‑based trampoline for cross‑bank
7. **Backend — callback adapters** — `generateCallbackAdapters()`, adapter stub
   generation, data section reservation, FC API call substitution
8. **API signature parsing** — funcptr type in `fc_api_signatures.txt`,
   `ApiRegistry` updates
9. **Grammar doc** — `docs/language-grammar.md` update
10. **Tests** — all test cases

---

## Decision Log

### 2026‑06‑03

- Function pointers are always a 2‑word `{bank, address}` structure, 4 bytes,
  structurally identical to `handle`.
- Syntax uses `funcptr<retType(paramTypes)>` generic‑style, matching the
  `handle<struct Name>` pattern.
- Bare `funcptr` ≡ `funcptr<void(void)>`; casts between funcptr types allowed.
- Indirect calls check target bank at runtime: same‑bank → `BL *Rx`;
  cross‑bank → stack‑based trampoline data + SAMS trampoline at `>2004`.
- Callback adapters for FC API calls are placed in data page 1 (`0xD000–0xDFFF`,
  always resident). They save/restore the code window's SAMS mapper state.
- Adapters are generated lazily — only when a function's address flows to an
  FC API callback parameter.
- `dsr_catalog` and `set_identify_hook` unmarked and added to
  `fc_api_signatures.txt` with funcptr parameter types.
