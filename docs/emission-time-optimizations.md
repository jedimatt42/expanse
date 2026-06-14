# Path A: Emission-Time Optimization Fixes

Targeted, low-risk changes in `Tms9900CodeGenerator.FunctionEmitter` to avoid generating wasteful
R1-through patterns at the source. No new pass — just smarter code emission.

## Problem

The code generator funnels all expression results through `REG_RESULT` (R1) as a fixed convention,
then copies to the actual target register. This creates redundant moves:

```
MOV R4, R1      ; load register-allocated var (R4) into R1
MOV R1, R14     ; save R1 to R14 for binary left operand
LI  R1, >00FF   ; immediately overwrite R1 with the right operand
                              ↓
MOV R4, R14     ; load directly to R14 (eliminates R1 detour)
LI  R1, >00FF   ; right operand still goes to R1
```

## Optimization #1: Binary left-operand R1 detour

**File:** `Tms9900CodeGenerator.java`, lines 2785-2789

**Current code (simplified):**
```java
emitExpression(binary.left());                          // MOV R4, R1
builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(R14)));  // MOV R1, R14
emitExpression(binary.right());                         // LI R1, >00FF
```

**Fix:** When the left operand is a register-allocated variable, load directly to R14.
For frame-based locals/params, load via indexed addressing directly to R14.
For nested expressions (other cases), fall back to the current R1 path.

```java
ExpressionIr left = binary.left();
if (left instanceof ReferenceIr ref && (ref.kind() == LOCAL || ref.kind() == PARAMETER)) {
    Integer reg = variableRegisters.get(ref.name());
    if (reg != null) {
        // Register-allocated: load directly to R14
        builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_WORK2)), "left->R14");
        emitExpression(binary.right());
    } else if (calleeSavedUsed.contains(REG_WORK2)) {
        // Frame-based: load directly to R14 via indexed addressing
        int offset = ref.kind() == LOCAL
            ? localOffsets.get(ref.name())
            : parameterOffsets.get(ref.name());
        IrType storageType = ref.kind() == PARAMETER
            ? parameterStorageType(ref.type()) : ref.type();
        loadFromFrameIntoReg(storageType, offset, REG_WORK2);
        emitExpression(binary.right());
    } else {
        // R14 not saved — fall back to original R1 path
        emitExpression(left);
        builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK2)), "left->R14");
        emitExpression(binary.right());
    }
} else if (left instanceof IntegerLiteralIr lit) {
    // Constant left operand: load constant directly to R14
    builder.emit(Asm.li(REG_WORK2, parseNumeric(lit.lexeme())), "left->R14");
    emitExpression(binary.right());
} else {
    // Complex left operand: original R1 path
    emitExpression(left);
    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK2)), "left->R14");
    emitExpression(binary.right());
}
```

**Savings:** Eliminates `MOV Ra,R1` per binary expression where left is a register var (1 instruction, 2 bytes).
Plus eliminates R1 bus contention, potentially leading to further peephole wins.

**Edge cases:**
- Recursive binary depth (`calleeSavedDepth14 > 0`): still uses the stack path for inner expressions.
  The optimization only triggers when `calleeSavedDepth14 == 0` (outermost binary).
- Boolean/strength-reduced/shift expressions don't use the R14 path at all (`tryEmitStrengthReducedBinary`,
  `tryEmitShiftBinary`, `emitLogicalBinary` are checked first and return early).

## Optimization #2: Comparison left-operand R1 detour

**File:** `Tms9900CodeGenerator.java`, lines 2468-2482 (`emitBranchIfZero`)

**Current code (simplified):**
```java
emitExpression(binary.left());     // MOV R4, R1
pushResult();                      // AI R10,-2; MOV R1,*R10
emitExpression(binary.right());    // LI R1, >00FF
popInto(REG_WORK);                 // MOV *R10+, R2
builder.emit(Asm.c(Asm.r(R1), Asm.r(R2)), null);
```

**Fix:** When the left operand is a register-allocated variable, load it directly to R2.

```java
if (binary.left() instanceof ReferenceIr ref
    && (ref.kind() == LOCAL || ref.kind() == PARAMETER)) {
    Integer reg = variableRegisters.get(ref.name());
    if (reg != null) {
        builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_WORK)), "left->R2");
        emitExpression(binary.right());
        // Right side already in R1, left side already in R2
        builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
    } else {
        int offset = ref.kind() == LOCAL
            ? localOffsets.get(ref.name())
            : parameterOffsets.get(ref.name());
        IrType storageType = ref.kind() == PARAMETER
            ? parameterStorageType(ref.type()) : ref.type();
        // Load directly to R2 via indexed addressing
        loadFromFrameIntoReg(storageType, offset, REG_WORK);
        emitExpression(binary.right());
        builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
    }
    invertAndBranch(binary.operator(), falseLabel);
} else {
    // Fall back to original push/pop path
    emitExpression(binary.left());
    pushResult();
    emitExpression(binary.right());
    popInto(REG_WORK);
    builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
    invertAndBranch(binary.operator(), falseLabel);
}
```

**Savings:** Eliminates push/pop pair (2 instructions, 4 bytes) per comparison-in-condition
where left operand is a register or frame variable. Also avoids R1->R2 copy on pop.

## Optimization #3: Assignment value detour

**File:** `Tms9900CodeGenerator.java`, lines 3521-3533

**Current code (simplified):**
```java
// For local/param target, simple "=":
emitExpression(assignment.value()); // value → R1
Integer reg = variableRegisters.get(ref.name());
if (reg != null) {
    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(reg)), null); // R1 → Rdest
    return;
}
```

This is already reasonably efficient — the value must go through R1 since
`emitExpression` always deposits in R1. No change needed here unless the value
expression is itself a register-allocated variable reference:

```java
// When the value is a register-allocated variable:
int x = y;  // →  MOV R4, R1; MOV R1, R5  (could be MOV R4, R5)
```

**Fix:** Detect when the value expression is a reference to a register-allocated variable
and move directly to the target register:

```java
if (assignment.value() instanceof ReferenceIr valueRef
    && variableRegisters.containsKey(valueRef.name())
    && variableRegisters.get(valueRef.name()).equals(reg)) {
    // Source and destination are the same register — no-op!
    return;
}
if (assignment.value() instanceof ReferenceIr valueRef
    && reg != null) {
    Integer srcReg = variableRegisters.get(valueRef.name());
    if (srcReg != null) {
        builder.emit(Asm.mov(Asm.r(srcReg), Asm.r(reg)), null);
        return;
    }
}
// Fall back to normal path
emitExpression(assignment.value());
if (reg != null) {
    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(reg)), null);
}
```

**Savings:** 1 instruction (2 bytes) per direct register-to-register assignment.

## Optimization #4: Postfix inc/dec detour

**File:** `Tms9900CodeGenerator.java`, lines 2586-2621

**Current code for register-allocated variables (lines 2589-2604):**
```java
Integer reg = variableRegisters.get(ref.name());
builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_RESULT)), null);  // R4 → R1
pushResult();                                                   // save old value
INC/DEC Rreg;                                                   // modify in place
popInto(REG_RESULT);                                            // restore old value → R1
```

The flow is: save old value to stack via R1, then restore to R1. But we could
save directly from the register to the stack, avoiding the R1 detour entirely:

**Fix:**
```java
Integer reg = variableRegisters.get(ref.name());
pushRegister(reg);                                              // save old value directly
INC/DEC Rreg;                                                   // modify in place
popInto(REG_RESULT);                                            // old value → R1 (required by ABI)
```

**Savings:** Eliminates `MOV R4,R1` (1 instruction, 2 bytes) per postfix inc/dec
on register-allocated variables.

## Optimization #5: Prefix inc/dec detour

**File:** `Tms9900CodeGenerator.java`, lines 2702-2718

**Current code (simplified):**
```java
Integer reg = variableRegisters.get(ref.name());
INC/DEC Rreg;
builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_RESULT)), null);   // R4 → R1
```

The `INC`/`DEC` already operates directly on the register variable. The final
`MOV Rreg,R1` is necessary only because R1 must hold the result of the expression.
This is already optimal — no detour to eliminate beyond the unavoidable move.

**Status:** No fix needed. The prefix path is already efficient.

## Optimization #6: `Asm.mov` self-move guard

**File:** `Asm.java`, line 35

Add a guard to suppress `MOV Rn,Rn` at the source:

```java
public static Statement mov(Operand source, Operand destination) {
    if (source.equals(destination)) {
        // MOV Rn,Rn is a no-op — return an empty statement
        // (or null with a caller-side check, or a NOP alternative)
        return empty();
    }
    return dual(Mnemonic.MOV, source, destination);
}
```

Since `Statement` is a record that bundles `EncodedInstruction` and the encoding
is eager (done in `dual()`), we need an "empty" statement option.

**Option A:** Add a `Statement.empty()` sentinel that `FunctionBuilder.emit()` checks:

```java
// In Asm.java
public static Statement empty() {
    return new Statement("NOP", List.of(), new EncodedInstruction(List.of(), List.of()));
}

// In FunctionBuilder.emit():
if (statement.encoded().words().isEmpty()) return;
```

**Option B:** Use `null` and check in `FunctionBuilder.emit()` — riskier, less Javatic.

**Option C:** Move operand comparison to `FunctionBuilder.emit()` — requires exposing operand
info at the call site, which fights the current architecture.

**Recommendation:** Option A — `Statement.empty()` with zero words. The `NOP` mnemonic
is metadata only; no instruction is emitted.

## Optimization #7: Comparison right-operand load

**File:** `Tms9900CodeGenerator.java`, lines 2476-2478 (`emitBranchIfZero`)

Current push/pop pattern already covered by Optimization #2 for the left operand.
For the right operand, `emitExpression(binary.right())` always deposits in R1.
After Optimization #2, the compare becomes:

```
LI  R1, >00FF    ; right operand (already in R1)
C   R1, R2       ; R1 = right, R2 = left
```

This is the correct TMS9900 convention (`C R1,R2` computes `R2 - R1`). No further
optimization is needed for the right operand — it lands naturally in R1.

If the right operand is also a register-allocated variable, we could load it
directly too, but the current C instruction uses R1 as the first operand by
convention throughout the code generator, so changing this would be invasive.

**Status:** No fix needed beyond Optimization #2.

## Testing Strategy

Each optimization should be tested with focused JUnit additions to
`Tms9900CodeGeneratorTest`:

1. Write small `.xfc` source fragments that exercise the specific pattern.
2. Parse → analyze → lower → fold → generate as the existing tests do.
3. Use `assertDoesNotContainSequence` to verify the wasteful pattern is absent.
4. Use `assertContainsSequence` to verify the optimized pattern appears.

Example:
```java
@Test void binaryLeftRegisterVarLoadsDirectlyToR14() {
    var module = generate("""
        int f(int a, int b) { return a + b; }
    """);
    var func = module.nativeFunctions().get("f");
    assertContainsSequence(func, "MOV R4, R14");
    assertDoesNotContainSequence(func, "MOV R4, R1");
}
```

A `loadFromFrameIntoReg` helper may need to be added or made accessible
for the comparison-path optimization (loading directly to R2).

## Interaction with Path B

These emission-time fixes are complementary to the post-generation peephole
optimizer (Path B, `docs/peephole-optimizer.md`):

- Path A prevents wasteful patterns from being generated in the first place.
- Path B catches remaining cases where the waste arises from expression nesting,
  indirect addressing, or paths not covered by these targeted fixes.
- Path B also handles inter-instruction optimizations (branch cleanup, stack
  adjustment folding) that are outside the scope of Path A.

Both paths should be tested together to ensure no double-optimization bugs
(e.g., the peephole optimizer trying to eliminate a move that Path A already
removed, causing an empty-instruction skip).
