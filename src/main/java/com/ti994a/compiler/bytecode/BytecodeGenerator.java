package com.ti994a.compiler.bytecode;

import com.ti994a.compiler.api.ApiRegistry;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.ir.ModuleIr.AssignmentIr;
import com.ti994a.compiler.ir.ModuleIr.BinaryIr;
import com.ti994a.compiler.ir.ModuleIr.BlockIr;
import com.ti994a.compiler.ir.ModuleIr.BooleanLiteralIr;
import com.ti994a.compiler.ir.ModuleIr.BreakIr;
import com.ti994a.compiler.ir.ModuleIr.CallIr;
import com.ti994a.compiler.ir.ModuleIr.CharacterLiteralIr;
import com.ti994a.compiler.ir.ModuleIr.CommaIr;
import com.ti994a.compiler.ir.ModuleIr.ContinueIr;
import com.ti994a.compiler.ir.ModuleIr.ExpressionForInitializerIr;
import com.ti994a.compiler.ir.ModuleIr.ExpressionInitializerIr;
import com.ti994a.compiler.ir.ModuleIr.ExpressionIr;
import com.ti994a.compiler.ir.ModuleIr.ExpressionStatementIr;
import com.ti994a.compiler.ir.ModuleIr.ForIr;
import com.ti994a.compiler.ir.ModuleIr.FunctionIr;
import com.ti994a.compiler.ir.ModuleIr.GlobalIr;
import com.ti994a.compiler.ir.ModuleIr.IfIr;
import com.ti994a.compiler.ir.ModuleIr.IndexIr;
import com.ti994a.compiler.ir.ModuleIr.InitializerIr;
import com.ti994a.compiler.ir.ModuleIr.InitializerListIr;
import com.ti994a.compiler.ir.ModuleIr.IntegerLiteralIr;
import com.ti994a.compiler.ir.ModuleIr.IrType;
import com.ti994a.compiler.ir.ModuleIr.ReferenceIr;
import com.ti994a.compiler.ir.ModuleIr.ReferenceKind;
import com.ti994a.compiler.ir.ModuleIr.ReturnIr;
import com.ti994a.compiler.ir.ModuleIr.StatementIr;
import com.ti994a.compiler.ir.ModuleIr.StringLiteralIr;
import com.ti994a.compiler.ir.ModuleIr.UnaryIr;
import com.ti994a.compiler.ir.ModuleIr.VariableDeclarationForInitializerIr;
import com.ti994a.compiler.ir.ModuleIr.VariableDeclarationStatementIr;
import com.ti994a.compiler.ir.ModuleIr.VariableInitIr;
import com.ti994a.compiler.ir.ModuleIr.WhileIr;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BytecodeGenerator {
    private static final int BYTECODE_VERSION = 1;
    private final ApiRegistry apiRegistry = new ApiRegistry();

    public BytecodeModule generate(ModuleIr module) {
        Map<String, Integer> importIds = new LinkedHashMap<>();
        Map<String, BytecodeModule.BytecodeImport> imports = new LinkedHashMap<>();
        Map<String, Integer> functionIds = new LinkedHashMap<>();
        Map<String, Integer> globalIds = new LinkedHashMap<>();
        List<BytecodeModule.BytecodeGlobal> globals = new ArrayList<>();
        LiteralPool literals = new LiteralPool();

        int importId = 0;
        int functionId = 0;
        int globalId = 0;

        for (FunctionIr function : module.functions()) {
            if (function.external()) {
                BytecodeModule.BytecodeImport importEntry = new BytecodeModule.BytecodeImport(
                    importId,
                    function.name(),
                    apiRegistry.lookup(function.name()).ordinal(),
                    function.parameters().size(),
                    typeCode(function.returnType())
                );
                importIds.put(function.name(), importId);
                imports.put(function.name(), importEntry);
                importId++;
            } else {
                functionIds.put(function.name(), functionId++);
            }
        }

        for (GlobalIr global : module.globals()) {
            globalIds.put(global.name(), globalId);
            BytecodeModule.BytecodeInitializer initializer = global.initializer() == null ? null : lowerInitializer(global.initializer(), literals, functionIds, importIds, globalIds, module);
            globals.add(new BytecodeModule.BytecodeGlobal(
                globalId,
                global.name(),
                typeCode(global.type()),
                global.type().arrayLengths(),
                initializer,
                global.external()
            ));
            globalId++;
        }

        List<BytecodeModule.BytecodeFunction> functions = new ArrayList<>();
        for (FunctionIr function : module.functions()) {
            if (!function.external()) {
                functions.add(lowerFunction(function, functionIds, importIds, globalIds, literals, module));
            }
        }

        int entryFunctionId = functionIds.containsKey("main")
            ? functionIds.get("main")
            : functions.isEmpty() ? -1 : functions.get(0).id();

        return new BytecodeModule(
            BYTECODE_VERSION,
            entryFunctionId,
            List.copyOf(functions),
            List.copyOf(imports.values()),
            List.copyOf(globals),
            literals.values()
        );
    }

    private BytecodeModule.BytecodeFunction lowerFunction(
        FunctionIr function,
        Map<String, Integer> functionIds,
        Map<String, Integer> importIds,
        Map<String, Integer> globalIds,
        LiteralPool literals,
        ModuleIr module
    ) {
        FunctionEmitter emitter = new FunctionEmitter(function, functionIds, importIds, globalIds, literals, module);
        emitter.emit(function.body());

        if (typeCode(function.returnType()) == 0) {
            if (emitter.instructions().isEmpty() || emitter.instructions().get(emitter.instructions().size() - 1).opcode() != Opcode.RET) {
                emitter.emitSimple(Opcode.RET);
            }
        }

        return new BytecodeModule.BytecodeFunction(
            functionIds.get(function.name()),
            function.name(),
            function.parameters().size(),
            function.locals().size(),
            emitter.maxStack(),
            typeCode(function.returnType()),
            emitter.instructions()
        );
    }

    private BytecodeModule.BytecodeInitializer lowerInitializer(
        InitializerIr initializer,
        LiteralPool literals,
        Map<String, Integer> functionIds,
        Map<String, Integer> importIds,
        Map<String, Integer> globalIds,
        ModuleIr module
    ) {
        if (initializer instanceof ExpressionInitializerIr expressionInitializer) {
            InitializerEmitter emitter = new InitializerEmitter(functionIds, importIds, globalIds, literals, module);
            emitter.emitExpression(expressionInitializer.expression());
            return new BytecodeModule.InstructionInitializer(emitter.instructions());
        }

        InitializerListIr list = (InitializerListIr) initializer;
        List<BytecodeModule.BytecodeInitializer> lowered = new ArrayList<>();
        for (InitializerIr nested : list.initializers()) {
            lowered.add(lowerInitializer(nested, literals, functionIds, importIds, globalIds, module));
        }
        return new BytecodeModule.ListInitializer(List.copyOf(lowered));
    }

    private static int typeCode(IrType type) {
        if (type.pointerDepth() > 0 || !type.arrayLengths().isEmpty()) {
            return 4;
        }
        return switch (type.base()) {
            case "void" -> 0;
            case "int" -> 1;
            case "char" -> 2;
            case "bool" -> 3;
            default -> 1;
        };
    }

    private static int elementScale(IrType type) {
        IrType element = type;
        if (!type.arrayLengths().isEmpty()) {
            List<Integer> rest = type.arrayLengths().size() == 1 ? List.of() : type.arrayLengths().subList(1, type.arrayLengths().size());
            element = new IrType(type.base(), type.pointerDepth(), rest);
        } else if (type.pointerDepth() > 0) {
            element = new IrType(type.base(), type.pointerDepth() - 1, List.of());
        }

        if (element.pointerDepth() > 0 || !element.arrayLengths().isEmpty()) {
            return 4;
        }
        return element.base().equals("char") ? 1 : 2;
    }

    private static final class InitializerEmitter {
        private final FunctionEmitter delegate;

        private InitializerEmitter(
            Map<String, Integer> functionIds,
            Map<String, Integer> importIds,
            Map<String, Integer> globalIds,
            LiteralPool literals,
            ModuleIr module
        ) {
            FunctionIr fake = new FunctionIr("<init>", new IrType("void", 0, List.of()), List.of(), List.of(), false, new BlockIr(List.of()));
            this.delegate = new FunctionEmitter(fake, functionIds, importIds, globalIds, literals, module);
        }

        private void emitExpression(ExpressionIr expression) {
            delegate.emitExpression(expression);
        }

        private List<BytecodeModule.BytecodeInstruction> instructions() {
            return delegate.instructions();
        }
    }

    private static final class FunctionEmitter {
        private final FunctionIr function;
        private final Map<String, Integer> functionIds;
        private final Map<String, Integer> importIds;
        private final Map<String, Integer> globalIds;
        private final LiteralPool literals;
        private final ModuleIr module;
        private final List<BytecodeModule.BytecodeInstruction> instructions = new ArrayList<>();
        private final Map<String, Integer> parameterSlots = new LinkedHashMap<>();
        private final Map<String, Integer> localSlots = new LinkedHashMap<>();
        private final Deque<LoopLabels> loopStack = new ArrayDeque<>();

        private int stackDepth;
        private int maxStack;
        private int nextLabelId;

        private FunctionEmitter(
            FunctionIr function,
            Map<String, Integer> functionIds,
            Map<String, Integer> importIds,
            Map<String, Integer> globalIds,
            LiteralPool literals,
            ModuleIr module
        ) {
            this.function = function;
            this.functionIds = functionIds;
            this.importIds = importIds;
            this.globalIds = globalIds;
            this.literals = literals;
            this.module = module;

            int slot = 0;
            for (ModuleIr.ParameterIr parameter : function.parameters()) {
                parameterSlots.put(parameter.name(), slot++);
            }
            slot = 0;
            for (ModuleIr.LocalIr local : function.locals()) {
                localSlots.put(local.name(), slot++);
            }
        }

        private List<BytecodeModule.BytecodeInstruction> instructions() {
            return List.copyOf(instructions);
        }

        private int maxStack() {
            return maxStack;
        }

        private void emit(BlockIr block) {
            for (StatementIr statement : block.statements()) {
                emitStatement(statement);
            }
        }

        private void emitStatement(StatementIr statement) {
            if (statement instanceof BlockIr block) {
                emit(block);
                return;
            }
            if (statement instanceof IfIr ifIr) {
                emitExpression(ifIr.condition());
                Label elseLabel = label();
                Label endLabel = label();
                emitJump(Opcode.JZ, elseLabel);
                emitStatement(ifIr.thenBranch());
                if (ifIr.elseBranch() != null) {
                    emitJump(Opcode.JMP, endLabel);
                    mark(elseLabel);
                    emitStatement(ifIr.elseBranch());
                    mark(endLabel);
                } else {
                    mark(elseLabel);
                }
                return;
            }
            if (statement instanceof WhileIr whileIr) {
                Label start = label();
                Label end = label();
                loopStack.push(new LoopLabels(start, end));
                mark(start);
                emitExpression(whileIr.condition());
                emitJump(Opcode.JZ, end);
                emitStatement(whileIr.body());
                emitJump(Opcode.JMP, start);
                mark(end);
                loopStack.pop();
                return;
            }
            if (statement instanceof ForIr forIr) {
                Label start = label();
                Label update = label();
                Label end = label();
                if (forIr.initializer() instanceof ModuleIr.ExpressionForInitializerIr expressionForInitializer) {
                    emitExpression(expressionForInitializer.expression());
                    discardValue(expressionForInitializer.expression());
                } else if (forIr.initializer() instanceof ModuleIr.VariableDeclarationForInitializerIr variableInitializer) {
                    emitLocalVariableInitializers(variableInitializer.declarations());
                }
                loopStack.push(new LoopLabels(update, end));
                mark(start);
                if (forIr.condition() != null) {
                    emitExpression(forIr.condition());
                    emitJump(Opcode.JZ, end);
                }
                emitStatement(forIr.body());
                mark(update);
                if (forIr.update() != null) {
                    emitExpression(forIr.update());
                    discardValue(forIr.update());
                }
                emitJump(Opcode.JMP, start);
                mark(end);
                loopStack.pop();
                return;
            }
            if (statement instanceof ReturnIr returnIr) {
                if (returnIr.expression() == null) {
                    emitSimple(Opcode.RET);
                } else {
                    emitExpression(returnIr.expression());
                    emitSimple(Opcode.RET_VAL);
                    popValue();
                }
                return;
            }
            if (statement instanceof BreakIr) {
                emitJump(Opcode.JMP, loopStack.peek().breakLabel());
                return;
            }
            if (statement instanceof ContinueIr) {
                emitJump(Opcode.JMP, loopStack.peek().continueLabel());
                return;
            }
            if (statement instanceof ExpressionStatementIr expressionStatement) {
                if (expressionStatement.expression() != null) {
                    emitExpression(expressionStatement.expression());
                    discardValue(expressionStatement.expression());
                }
                return;
            }

            ModuleIr.VariableDeclarationStatementIr declaration = (VariableDeclarationStatementIr) statement;
            emitLocalVariableInitializers(declaration.declarations());
        }

        private void emitLocalVariableInitializers(List<VariableInitIr> declarations) {
            for (VariableInitIr declaration : declarations) {
                if (declaration.initializer() instanceof InitializerListIr) {
                    continue;
                }
                if (declaration.initializer() instanceof ModuleIr.ExpressionInitializerIr expressionInitializer) {
                    emitExpression(expressionInitializer.expression());
                    emitStoreReference(new ModuleIr.ReferenceIr(declaration.name(), ReferenceKind.LOCAL, declaration.type()));
                }
            }
        }

        private void emitExpression(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                emitReferenceValue(reference);
                return;
            }
            if (expression instanceof IntegerLiteralIr integerLiteral) {
                emit(Opcode.PUSH_I16, parseNumeric(integerLiteral.lexeme()));
                pushValue();
                return;
            }
            if (expression instanceof CharacterLiteralIr characterLiteral) {
                emit(Opcode.PUSH_I16, parseCharacter(characterLiteral.lexeme()));
                pushValue();
                return;
            }
            if (expression instanceof StringLiteralIr stringLiteral) {
                emit(Opcode.ADDR_LITERAL, literals.intern(stringLiteral.lexeme()));
                pushValue();
                return;
            }
            if (expression instanceof BooleanLiteralIr bool) {
                emitSimple(bool.value() ? Opcode.PUSH_TRUE : Opcode.PUSH_FALSE);
                pushValue();
                return;
            }
            if (expression instanceof UnaryIr unary) {
                emitUnary(unary);
                return;
            }
            if (expression instanceof BinaryIr binary) {
                emitBinary(binary);
                return;
            }
            if (expression instanceof AssignmentIr assignment) {
                emitAssignment(assignment);
                return;
            }
            if (expression instanceof CallIr call) {
                emitCall(call);
                return;
            }
            if (expression instanceof IndexIr index) {
                emitIndexAddress(index);
                if (elementType(index.target()).base().equals("char") && elementType(index.target()).pointerDepth() == 0 && elementType(index.target()).arrayLengths().isEmpty()) {
                    emitSimple(Opcode.LOAD_U8);
                } else {
                    emitSimple(Opcode.LOAD_I16);
                }
                return;
            }

            CommaIr comma = (CommaIr) expression;
            for (int i = 0; i < comma.expressions().size(); i++) {
                ExpressionIr nested = comma.expressions().get(i);
                emitExpression(nested);
                if (i < comma.expressions().size() - 1) {
                    discardValue(nested);
                }
            }
        }

        private void emitUnary(UnaryIr unary) {
            switch (unary.operator()) {
                case "-" -> {
                    emitExpression(unary.operand());
                    emitSimple(Opcode.NEG_I16);
                }
                case "!" -> {
                    emitExpression(unary.operand());
                    emitSimple(Opcode.NOT);
                }
                case "&" -> emitAddress(unary.operand());
                case "*" -> {
                    emitExpression(unary.operand());
                    if (inferType(unary).base().equals("char") && inferType(unary).pointerDepth() == 0 && inferType(unary).arrayLengths().isEmpty()) {
                        emitSimple(Opcode.LOAD_U8);
                    } else {
                        emitSimple(Opcode.LOAD_I16);
                    }
                }
                default -> throw new IllegalStateException("Unsupported unary operator " + unary.operator());
            }
        }

        private void emitBinary(BinaryIr binary) {
            if (binary.operator().equals("&&")) {
                emitLogicalAnd(binary);
                return;
            }
            if (binary.operator().equals("||")) {
                emitLogicalOr(binary);
                return;
            }

            IrType leftType = inferType(binary.left());
            IrType rightType = inferType(binary.right());
            emitExpression(binary.left());
            emitExpression(binary.right());
            emitStackBinaryOperation(binary.operator(), leftType, rightType);
        }

        private void emitAssignment(AssignmentIr assignment) {
            if (!assignment.operator().equals("=")) {
                emitExpression(assignment.target());
                emitExpression(assignment.value());
                emitStackBinaryOperation(
                    assignment.operator().substring(0, 1),
                    inferType(assignment.target()),
                    inferType(assignment.value())
                );
            } else {
                emitExpression(assignment.value());
            }
            emitStoreReference(assignment.target());
            if (!(assignment.target() instanceof ReferenceIr reference && reference.kind() == ReferenceKind.FUNCTION)) {
                emitExpression(assignment.target());
            }
        }

        private void emitLogicalAnd(BinaryIr binary) {
            Label falseLabel = label();
            Label endLabel = label();

            emitExpression(binary.left());
            emitJump(Opcode.JZ, falseLabel);
            emitExpression(binary.right());
            emitJump(Opcode.JZ, falseLabel);
            emitSimple(Opcode.PUSH_TRUE);
            pushValue();
            emitJump(Opcode.JMP, endLabel);
            mark(falseLabel);
            emitSimple(Opcode.PUSH_FALSE);
            pushValue();
            mark(endLabel);
        }

        private void emitLogicalOr(BinaryIr binary) {
            Label trueLabel = label();
            Label endLabel = label();

            emitExpression(binary.left());
            emitJump(Opcode.JNZ, trueLabel);
            emitExpression(binary.right());
            emitJump(Opcode.JNZ, trueLabel);
            emitSimple(Opcode.PUSH_FALSE);
            pushValue();
            emitJump(Opcode.JMP, endLabel);
            mark(trueLabel);
            emitSimple(Opcode.PUSH_TRUE);
            pushValue();
            mark(endLabel);
        }

        private void emitStackBinaryOperation(String operator, IrType leftType, IrType rightType) {
            if ((operator.equals("+") || operator.equals("-")) && (isPointerLike(leftType) || isPointerLike(rightType))) {
                emitPointerArithmetic(operator, leftType, rightType);
                return;
            }

            Opcode opcode = switch (operator) {
                case "+" -> Opcode.ADD_I16;
                case "-" -> Opcode.SUB_I16;
                case "*" -> Opcode.MUL_I16;
                case "/" -> Opcode.DIV_I16;
                case "%" -> Opcode.MOD_I16;
                case "==" -> Opcode.EQ_I16;
                case "!=" -> Opcode.NE_I16;
                case "<" -> Opcode.LT_I16;
                case "<=" -> Opcode.LE_I16;
                case ">" -> Opcode.GT_I16;
                case ">=" -> Opcode.GE_I16;
                default -> throw new IllegalStateException("Unsupported binary operator " + operator);
            };
            emitSimple(opcode);
            popValue();
        }

        private void emitPointerArithmetic(String operator, IrType leftType, IrType rightType) {
            if (isPointerLike(leftType) && isNumeric(rightType)) {
                if (operator.equals("-")) {
                    emitSimple(Opcode.NEG_I16);
                }
                emit(Opcode.INDEX_ADDR, elementScale(leftType));
                popValue();
                return;
            }
            if (operator.equals("+") && isNumeric(leftType) && isPointerLike(rightType)) {
                emitSimple(Opcode.SWAP);
                emit(Opcode.INDEX_ADDR, elementScale(rightType));
                popValue();
                return;
            }
            throw new IllegalStateException("Unsupported pointer arithmetic for operator " + operator);
        }

        private void emitCall(CallIr call) {
            for (ExpressionIr argument : call.arguments()) {
                emitExpression(argument);
            }

            if (importIds.containsKey(call.functionName())) {
                emit(Opcode.CALL_IMPORT, importIds.get(call.functionName()), call.arguments().size());
            } else {
                emit(Opcode.CALL, functionIds.get(call.functionName()), call.arguments().size());
            }

            for (int i = 0; i < call.arguments().size(); i++) {
                popValue();
            }

            if (!inferType(call).base().equals("void") || inferType(call).pointerDepth() > 0 || !inferType(call).arrayLengths().isEmpty()) {
                pushValue();
            }
        }

        private void emitReferenceValue(ReferenceIr reference) {
            if (!reference.type().arrayLengths().isEmpty()) {
                emitAddress(reference);
                return;
            }

            switch (reference.kind()) {
                case LOCAL -> emit(Opcode.LOAD_LOCAL, localSlots.get(reference.name()));
                case PARAMETER -> emit(Opcode.LOAD_ARG, parameterSlots.get(reference.name()));
                case GLOBAL -> emit(reference.type().base().equals("char") ? Opcode.LOAD_GLOBAL_U8 : Opcode.LOAD_GLOBAL_I16, globalIds.get(reference.name()));
                case FUNCTION -> throw new IllegalStateException("Function reference value not supported outside calls");
            }
            pushValue();
        }

        private void emitAddress(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                switch (reference.kind()) {
                    case LOCAL -> emit(Opcode.ADDR_LOCAL, localSlots.get(reference.name()));
                    case PARAMETER -> emit(Opcode.ADDR_ARG, parameterSlots.get(reference.name()));
                    case GLOBAL -> emit(Opcode.ADDR_GLOBAL, globalIds.get(reference.name()));
                    case FUNCTION -> throw new IllegalStateException("Cannot take address of function in version 1");
                }
                pushValue();
                return;
            }
            if (expression instanceof UnaryIr unary && unary.operator().equals("*")) {
                emitExpression(unary.operand());
                return;
            }
            if (expression instanceof IndexIr index) {
                emitIndexAddress(index);
                return;
            }
            throw new IllegalStateException("Expression is not addressable: " + expression.getClass().getSimpleName());
        }

        private void emitIndexAddress(IndexIr index) {
            emitAddressLike(index.target());
            emitExpression(index.index());
            emit(Opcode.INDEX_ADDR, elementScale(inferType(index.target())));
            popValue();
        }

        private void emitAddressLike(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference && !reference.type().arrayLengths().isEmpty()) {
                emitAddress(reference);
                return;
            }
            emitExpression(expression);
        }

        private void emitStoreReference(ExpressionIr target) {
            if (target instanceof ReferenceIr reference) {
                switch (reference.kind()) {
                    case LOCAL -> emit(Opcode.STORE_LOCAL, localSlots.get(reference.name()));
                    case PARAMETER -> emit(Opcode.STORE_ARG, parameterSlots.get(reference.name()));
                    case GLOBAL -> emit(reference.type().base().equals("char") ? Opcode.STORE_GLOBAL_U8 : Opcode.STORE_GLOBAL_I16, globalIds.get(reference.name()));
                    case FUNCTION -> throw new IllegalStateException("Cannot store to function reference");
                }
                popValue();
                return;
            }
            if (target instanceof IndexIr index) {
                emitIndexAddress(index);
                emitSimple(Opcode.SWAP);
                emitSimple(elementType(index.target()).base().equals("char") ? Opcode.STORE_U8 : Opcode.STORE_I16);
                popValue();
                popValue();
                return;
            }
            if (target instanceof UnaryIr unary && unary.operator().equals("*")) {
                emitExpression(unary.operand());
                emitSimple(Opcode.SWAP);
                emitSimple(inferType(unary).base().equals("char") ? Opcode.STORE_U8 : Opcode.STORE_I16);
                popValue();
                popValue();
                return;
            }
            throw new IllegalStateException("Unsupported assignment target: " + target.getClass().getSimpleName());
        }

        private void discardValue(ExpressionIr expression) {
            IrType type = inferType(expression);
            if (!type.base().equals("void") || type.pointerDepth() > 0 || !type.arrayLengths().isEmpty()) {
                emitSimple(Opcode.POP);
                popValue();
            }
        }

        private IrType inferType(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                return reference.type();
            }
            if (expression instanceof IntegerLiteralIr) {
                return new IrType("int", 0, List.of());
            }
            if (expression instanceof CharacterLiteralIr) {
                return new IrType("char", 0, List.of());
            }
            if (expression instanceof StringLiteralIr) {
                return new IrType("char", 1, List.of());
            }
            if (expression instanceof BooleanLiteralIr) {
                return new IrType("bool", 0, List.of());
            }
            if (expression instanceof UnaryIr unary) {
                return switch (unary.operator()) {
                    case "-" -> new IrType("int", 0, List.of());
                    case "!" -> new IrType("bool", 0, List.of());
                    case "&" -> addressType(inferType(unary.operand()));
                    case "*" -> elementType(inferType(unary.operand()));
                    default -> throw new IllegalStateException();
                };
            }
            if (expression instanceof BinaryIr binary) {
                return switch (binary.operator()) {
                    case "+" -> additiveResultType(inferType(binary.left()), inferType(binary.right()));
                    case "-" -> subtractiveResultType(inferType(binary.left()), inferType(binary.right()));
                    case "*", "/", "%" -> new IrType("int", 0, List.of());
                    case "==", "!=", "<", "<=", ">", ">=", "&&", "||" -> new IrType("bool", 0, List.of());
                    default -> throw new IllegalStateException();
                };
            }
            if (expression instanceof AssignmentIr assignment) {
                return inferType(assignment.target());
            }
            if (expression instanceof CallIr call) {
                for (FunctionIr functionIr : module.functions()) {
                    if (functionIr.name().equals(call.functionName())) {
                        return functionIr.returnType();
                    }
                }
                throw new IllegalStateException("Unknown call target " + call.functionName());
            }
            if (expression instanceof IndexIr index) {
                return elementType(inferType(index.target()));
            }
            if (expression instanceof CommaIr comma) {
                return inferType(comma.expressions().get(comma.expressions().size() - 1));
            }
            throw new IllegalStateException("Unknown expression type " + expression.getClass().getSimpleName());
        }

        private IrType addressType(IrType type) {
            return new IrType(type.base(), type.pointerDepth() + 1, List.of());
        }

        private IrType additiveResultType(IrType left, IrType right) {
            if (isPointerLike(left) && isNumeric(right)) {
                return left;
            }
            if (isNumeric(left) && isPointerLike(right)) {
                return right;
            }
            if (isNumeric(left) && isNumeric(right)) {
                return new IrType("int", 0, List.of());
            }
            throw new IllegalStateException("Unsupported additive expression types");
        }

        private IrType subtractiveResultType(IrType left, IrType right) {
            if (isPointerLike(left) && isNumeric(right)) {
                return left;
            }
            if (isNumeric(left) && isNumeric(right)) {
                return new IrType("int", 0, List.of());
            }
            throw new IllegalStateException("Unsupported subtractive expression types");
        }

        private boolean isPointerLike(IrType type) {
            return type.pointerDepth() > 0 || !type.arrayLengths().isEmpty();
        }

        private boolean isNumeric(IrType type) {
            return type.pointerDepth() == 0
                && type.arrayLengths().isEmpty()
                && (type.base().equals("int") || type.base().equals("char") || type.base().equals("bool"));
        }

        private IrType elementType(ExpressionIr target) {
            return elementType(inferType(target));
        }

        private IrType elementType(IrType type) {
            if (!type.arrayLengths().isEmpty()) {
                List<Integer> rest = type.arrayLengths().size() == 1 ? List.of() : type.arrayLengths().subList(1, type.arrayLengths().size());
                return new IrType(type.base(), type.pointerDepth(), rest);
            }
            if (type.pointerDepth() > 0) {
                return new IrType(type.base(), type.pointerDepth() - 1, List.of());
            }
            return type;
        }

        private void emitSimple(Opcode opcode) {
            instructions.add(BytecodeModule.BytecodeInstruction.of(opcode));
        }

        private void emit(Opcode opcode, int... operands) {
            instructions.add(BytecodeModule.BytecodeInstruction.of(opcode, operands));
        }

        private Label label() {
            return new Label(nextLabelId++);
        }

        private void mark(Label label) {
            label.position = instructions.size();
        }

        private void emitJump(Opcode opcode, Label target) {
            int index = instructions.size();
            emit(opcode, 0);
            if (opcode == Opcode.JZ || opcode == Opcode.JNZ) {
                popValue();
            }
            target.patches.add(index);
            patchTargets(target);
        }

        private void patchTargets(Label label) {
            if (label.position < 0) {
                return;
            }
            for (Integer patchIndex : label.patches) {
                int relative = label.position - (patchIndex + 1);
                BytecodeModule.BytecodeInstruction patched = BytecodeModule.BytecodeInstruction.of(
                    instructions.get(patchIndex).opcode(),
                    relative
                );
                instructions.set(patchIndex, patched);
            }
            label.patches.clear();
        }

        private void pushValue() {
            stackDepth++;
            maxStack = Math.max(maxStack, stackDepth);
        }

        private void popValue() {
            stackDepth--;
        }

        private int parseNumeric(String lexeme) {
            if (lexeme.startsWith("0x") || lexeme.startsWith("0X")) {
                return Integer.parseInt(lexeme.substring(2), 16);
            }
            return Integer.parseInt(lexeme);
        }

        private int parseCharacter(String lexeme) {
            if (lexeme.length() == 3) {
                return lexeme.charAt(1);
            }
            char escaped = lexeme.charAt(2);
            return switch (escaped) {
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                case '\\' -> '\\';
                case '\'' -> '\'';
                case '0' -> 0;
                default -> escaped;
            };
        }

        private record LoopLabels(Label continueLabel, Label breakLabel) {
        }

        private static final class Label {
            private final int id;
            private final List<Integer> patches = new ArrayList<>();
            private int position = -1;

            private Label(int id) {
                this.id = id;
            }
        }
    }

    private static final class LiteralPool {
        private final Map<String, Integer> offsets = new LinkedHashMap<>();

        private int intern(String literal) {
            return offsets.computeIfAbsent(literal, ignored -> offsets.size());
        }

        private List<String> values() {
            return List.copyOf(offsets.keySet());
        }
    }
}
