package com.ti994a.compiler.backend.tms9900;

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
import com.ti994a.compiler.ir.ModuleIr.ForInitializerIr;
import com.ti994a.compiler.ir.ModuleIr.FunctionIr;
import com.ti994a.compiler.ir.ModuleIr.GlobalIr;
import com.ti994a.compiler.ir.ModuleIr.IfIr;
import com.ti994a.compiler.ir.ModuleIr.IndexIr;
import com.ti994a.compiler.ir.ModuleIr.InitializerIr;
import com.ti994a.compiler.ir.ModuleIr.InitializerListIr;
import com.ti994a.compiler.ir.ModuleIr.IntegerLiteralIr;
import com.ti994a.compiler.ir.ModuleIr.IrType;
import com.ti994a.compiler.ir.ModuleIr.LocalIr;
import com.ti994a.compiler.ir.ModuleIr.ParameterIr;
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
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Tms9900CodeGenerator {
    private static final int PAYLOAD_BASE_ADDRESS = 0xA008;
    private static final int FC_API_DISPATCH = 0x2000;

    private static final int REG_ORDINAL = 0;
    private static final int REG_RESULT = 1;
    private static final int REG_WORK = 2;
    private static final int REG_FRAME = 8;
    private static final int REG_SCRATCH = 9;
    private static final int REG_STACK = 10;
    private static final int REG_RETURN = 11;
    private static final int[] EXTERNAL_CALL_SAVED_REGISTERS = {
        REG_FRAME,
        13,
        14,
        15
    };
    private static final int[] ENTRY_SAVED_REGISTERS = {
        REG_RETURN,
        REG_SCRATCH,
        REG_FRAME,
        7,
        6,
        5,
        4,
        3,
        REG_WORK
    };

    private final ApiRegistry apiRegistry = new ApiRegistry();

    public Tms9900Module generate(ModuleIr module) {
        Map<String, Tms9900Module.NativeImport> importsByName = new LinkedHashMap<>();
        Map<String, FunctionIr> internalFunctions = new LinkedHashMap<>();
        LiteralPool literalPool = new LiteralPool();

        for (FunctionIr function : module.functions()) {
            if (function.external()) {
                importsByName.put(
                    function.name(),
                    new Tms9900Module.NativeImport(
                        function.name(),
                        apiRegistry.lookup(function.name()).ordinal(),
                        function.parameters().size()
                    )
                );
            } else {
                internalFunctions.put(function.name(), function);
                scanBlockForLiterals(function.body(), literalPool);
            }
        }

        for (GlobalIr global : module.globals()) {
            scanInitializerForLiterals(global.initializer(), literalPool);
        }

        String mainTarget = internalFunctions.containsKey("main")
            ? "main"
            : internalFunctions.keySet().stream().findFirst().orElse(null);

        List<FunctionBuilder> functions = new ArrayList<>();
        FunctionBuilder entryWrapper = buildEntryWrapper(mainTarget);
        functions.add(entryWrapper);

        for (FunctionIr function : internalFunctions.values()) {
            functions.add(lowerFunction(function, importsByName, internalFunctions));
        }

        int nextTextOffset = 0;
        for (FunctionBuilder function : functions) {
            function.entryOffset = nextTextOffset;
            nextTextOffset += function.byteLength();
        }

        Map<String, Integer> symbolAddresses = new LinkedHashMap<>();
        for (FunctionBuilder function : functions) {
            symbolAddresses.put(function.name, PAYLOAD_BASE_ADDRESS + function.entryOffset);
        }

        int literalBaseOffset = nextTextOffset;
        byte[] literalBytes = literalPool.toBytes();
        int runningLiteralOffset = 0;
        List<Tms9900Module.StringLiteral> stringLiterals = new ArrayList<>();
        for (LiteralPool.Entry entry : literalPool.entries()) {
            symbolAddresses.put(entry.symbol(), PAYLOAD_BASE_ADDRESS + literalBaseOffset + runningLiteralOffset);
            stringLiterals.add(new Tms9900Module.StringLiteral(runningLiteralOffset, entry.lexeme(), entry.decoded()));
            runningLiteralOffset += entry.encodedLength();
        }

        List<GlobalLayout> globals = new ArrayList<>();
        int globalOffset = literalBytes.length;
        for (GlobalIr global : module.globals()) {
            if (global.external()) {
                globals.add(new GlobalLayout(global, -1, 0));
                continue;
            }
            int storageSize = storageSize(global.type());
            globals.add(new GlobalLayout(global, globalOffset, storageSize));
            symbolAddresses.put(global.name(), PAYLOAD_BASE_ADDRESS + nextTextOffset + globalOffset);
            globalOffset += storageSize;
        }

        byte[] globalBytes = new byte[globalOffset];
        System.arraycopy(literalBytes, 0, globalBytes, 0, literalBytes.length);
        for (GlobalLayout layout : globals) {
            if (layout.global.external()) {
                continue;
            }
            byte[] initializerBytes = lowerGlobalInitializer(layout.global, layout.storageSize, symbolAddresses);
            System.arraycopy(initializerBytes, 0, globalBytes, layout.storageOffset, initializerBytes.length);
        }

        byte[] textBytes = new byte[nextTextOffset];
        List<Tms9900Module.NativeFunction> nativeFunctions = new ArrayList<>();
        for (FunctionBuilder function : functions) {
            FinalizedFunction finalized = function.finalize(symbolAddresses);
            System.arraycopy(finalized.bytes(), 0, textBytes, function.entryOffset, finalized.bytes().length);
            nativeFunctions.add(new Tms9900Module.NativeFunction(
                function.name,
                function.parameterCount,
                function.localCount,
                function.entryOffset,
                finalized.instructions()
            ));
        }

        List<Tms9900Module.NativeGlobal> nativeGlobals = globals.stream()
            .map(layout -> new Tms9900Module.NativeGlobal(
                layout.global.name(),
                layout.storageOffset,
                layout.storageSize,
                layout.global.external()
            ))
            .toList();

        return new Tms9900Module(
            0,
            nativeFunctions,
            List.copyOf(importsByName.values()),
            nativeGlobals,
            stringLiterals,
            textBytes,
            globalBytes
        );
    }

    private FunctionBuilder buildEntryWrapper(String mainTarget) {
        FunctionBuilder builder = new FunctionBuilder("fc_main", 1, 0);
        for (int register : ENTRY_SAVED_REGISTERS) {
            builder.emit(Asm.ai(REG_STACK, -2), null);
            builder.emit(Asm.mov(Asm.r(register), Asm.ind(REG_STACK)), null);
        }
        if (mainTarget != null) {
            builder.emit(Asm.bl(Asm.sym(mainTarget)), null);
        } else {
            builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
        }
        for (int i = ENTRY_SAVED_REGISTERS.length - 1; i >= 0; i--) {
            builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(ENTRY_SAVED_REGISTERS[i])), null);
        }
        builder.emit(Asm.b(Asm.ind(REG_RETURN)), null);
        return builder;
    }

    private FunctionBuilder lowerFunction(
        FunctionIr function,
        Map<String, Tms9900Module.NativeImport> importsByName,
        Map<String, FunctionIr> internalFunctions
    ) {
        if (function.parameters().size() > 7) {
            throw new UnsupportedOperationException("Functions with more than 7 parameters are not yet supported");
        }

        FunctionBuilder builder = new FunctionBuilder(function.name(), function.parameters().size(), function.locals().size());
        FunctionEmitter emitter = new FunctionEmitter(function, builder, importsByName, internalFunctions);
        emitter.emitFunction();
        return builder;
    }

    private void scanBlockForLiterals(BlockIr block, LiteralPool literals) {
        for (StatementIr statement : block.statements()) {
            scanStatementForLiterals(statement, literals);
        }
    }

    private void scanStatementForLiterals(StatementIr statement, LiteralPool literals) {
        if (statement instanceof BlockIr block) {
            scanBlockForLiterals(block, literals);
        } else if (statement instanceof IfIr ifIr) {
            scanExpressionForLiterals(ifIr.condition(), literals);
            scanStatementForLiterals(ifIr.thenBranch(), literals);
            if (ifIr.elseBranch() != null) {
                scanStatementForLiterals(ifIr.elseBranch(), literals);
            }
        } else if (statement instanceof WhileIr whileIr) {
            scanExpressionForLiterals(whileIr.condition(), literals);
            scanStatementForLiterals(whileIr.body(), literals);
        } else if (statement instanceof ForIr forIr) {
            scanForInitializerForLiterals(forIr.initializer(), literals);
            if (forIr.condition() != null) {
                scanExpressionForLiterals(forIr.condition(), literals);
            }
            if (forIr.update() != null) {
                scanExpressionForLiterals(forIr.update(), literals);
            }
            scanStatementForLiterals(forIr.body(), literals);
        } else if (statement instanceof ReturnIr returnIr) {
            if (returnIr.expression() != null) {
                scanExpressionForLiterals(returnIr.expression(), literals);
            }
        } else if (statement instanceof ExpressionStatementIr expressionStatement) {
            if (expressionStatement.expression() != null) {
                scanExpressionForLiterals(expressionStatement.expression(), literals);
            }
        } else if (statement instanceof VariableDeclarationStatementIr declarationStatement) {
            for (VariableInitIr declaration : declarationStatement.declarations()) {
                scanInitializerForLiterals(declaration.initializer(), literals);
            }
        }
    }

    private void scanForInitializerForLiterals(ForInitializerIr initializer, LiteralPool literals) {
        if (initializer instanceof ExpressionForInitializerIr expressionInitializer) {
            scanExpressionForLiterals(expressionInitializer.expression(), literals);
        } else if (initializer instanceof VariableDeclarationForInitializerIr declarationInitializer) {
            for (VariableInitIr declaration : declarationInitializer.declarations()) {
                scanInitializerForLiterals(declaration.initializer(), literals);
            }
        }
    }

    private void scanInitializerForLiterals(InitializerIr initializer, LiteralPool literals) {
        if (initializer == null) {
            return;
        }
        if (initializer instanceof ExpressionInitializerIr expressionInitializer) {
            scanExpressionForLiterals(expressionInitializer.expression(), literals);
        } else if (initializer instanceof InitializerListIr listInitializer) {
            for (InitializerIr nested : listInitializer.initializers()) {
                scanInitializerForLiterals(nested, literals);
            }
        }
    }

    private void scanExpressionForLiterals(ExpressionIr expression, LiteralPool literals) {
        if (expression instanceof StringLiteralIr stringLiteral) {
            literals.intern(stringLiteral.lexeme());
        } else if (expression instanceof UnaryIr unary) {
            scanExpressionForLiterals(unary.operand(), literals);
        } else if (expression instanceof BinaryIr binary) {
            scanExpressionForLiterals(binary.left(), literals);
            scanExpressionForLiterals(binary.right(), literals);
        } else if (expression instanceof AssignmentIr assignment) {
            scanExpressionForLiterals(assignment.target(), literals);
            scanExpressionForLiterals(assignment.value(), literals);
        } else if (expression instanceof CallIr call) {
            for (ExpressionIr argument : call.arguments()) {
                scanExpressionForLiterals(argument, literals);
            }
        } else if (expression instanceof IndexIr index) {
            scanExpressionForLiterals(index.target(), literals);
            scanExpressionForLiterals(index.index(), literals);
        } else if (expression instanceof CommaIr comma) {
            for (ExpressionIr nested : comma.expressions()) {
                scanExpressionForLiterals(nested, literals);
            }
        }
    }

    private byte[] lowerGlobalInitializer(GlobalIr global, int storageSize, Map<String, Integer> symbolAddresses) {
        byte[] bytes = new byte[storageSize];
        if (global.initializer() == null) {
            return bytes;
        }
        if (!(global.initializer() instanceof ExpressionInitializerIr expressionInitializer)) {
            throw new UnsupportedOperationException("Non-scalar global initializers are not yet supported: " + global.name());
        }

        int value = evaluateConstantExpression(expressionInitializer.expression(), symbolAddresses);
        if (storageSize == 1) {
            bytes[0] = (byte) (value & 0xFF);
        } else if (storageSize == 2) {
            bytes[0] = (byte) ((value >>> 8) & 0xFF);
            bytes[1] = (byte) (value & 0xFF);
        } else {
            throw new UnsupportedOperationException("Global initializer width not yet supported for " + global.name());
        }
        return bytes;
    }

    private int evaluateConstantExpression(ExpressionIr expression, Map<String, Integer> symbolAddresses) {
        if (expression instanceof IntegerLiteralIr integerLiteral) {
            return parseNumeric(integerLiteral.lexeme());
        }
        if (expression instanceof CharacterLiteralIr characterLiteral) {
            return parseCharacter(characterLiteral.lexeme());
        }
        if (expression instanceof BooleanLiteralIr booleanLiteral) {
            return booleanLiteral.value() ? 1 : 0;
        }
        if (expression instanceof StringLiteralIr stringLiteral) {
            return symbolAddresses.get(literalSymbol(stringLiteral.lexeme()));
        }
        if (expression instanceof UnaryIr unary) {
            int value = evaluateConstantExpression(unary.operand(), symbolAddresses);
            return switch (unary.operator()) {
                case "+" -> value;
                case "-" -> -value;
                default -> throw new UnsupportedOperationException("Unsupported constant unary operator " + unary.operator());
            };
        }
        throw new UnsupportedOperationException("Unsupported global initializer expression");
    }

    private static int storageSize(IrType type) {
        if (!type.arrayLengths().isEmpty()) {
            int count = 1;
            for (Integer extent : type.arrayLengths()) {
                count *= extent;
            }
            return count * elementSize(new IrType(type.base(), type.pointerDepth(), List.of()));
        }
        return elementSize(type);
    }

    private static int elementSize(IrType type) {
        if (type.pointerDepth() > 0) {
            return 2;
        }
        return switch (type.base()) {
            case "char" -> 1;
            case "void" -> 0;
            default -> 2;
        };
    }

    private static int parseNumeric(String lexeme) {
        if (lexeme.startsWith("0x") || lexeme.startsWith("0X")) {
            return Integer.parseInt(lexeme.substring(2), 16);
        }
        return Integer.parseInt(lexeme);
    }

    private static int parseCharacter(String lexeme) {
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

    private static String decodeStringLiteral(String lexeme) {
        StringBuilder decoded = new StringBuilder();
        for (int i = 1; i < lexeme.length() - 1; i++) {
            char c = lexeme.charAt(i);
            if (c == '\\') {
                char escaped = lexeme.charAt(++i);
                decoded.append(switch (escaped) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    case 't' -> '\t';
                    case '\\' -> '\\';
                    case '\'' -> '\'';
                    case '"' -> '"';
                    case '0' -> '\0';
                    default -> escaped;
                });
            } else {
                decoded.append(c);
            }
        }
        return decoded.toString();
    }

    private static String literalSymbol(String lexeme) {
        return "$lit$" + Integer.toHexString(lexeme.hashCode());
    }

    private static final class FunctionEmitter {
        private final FunctionIr function;
        private final FunctionBuilder builder;
        private final Map<String, Tms9900Module.NativeImport> importsByName;
        private final Map<String, FunctionIr> internalFunctions;
        private final Map<String, Integer> parameterOffsets = new LinkedHashMap<>();
        private final Map<String, Integer> localOffsets = new LinkedHashMap<>();
        private final Deque<LoopLabels> loopStack = new ArrayDeque<>();
        private final int frameSize;

        private FunctionEmitter(
            FunctionIr function,
            FunctionBuilder builder,
            Map<String, Tms9900Module.NativeImport> importsByName,
            Map<String, FunctionIr> internalFunctions
        ) {
            this.function = function;
            this.builder = builder;
            this.importsByName = importsByName;
            this.internalFunctions = internalFunctions;

            int offset = 2;
            for (ParameterIr parameter : function.parameters()) {
                parameterOffsets.put(parameter.name(), offset);
                offset += 2;
            }
            for (LocalIr local : function.locals()) {
                localOffsets.put(local.name(), offset);
                offset += 2;
            }
            this.frameSize = Math.max(2, offset);
        }

        private void emitFunction() {
            emitPrologue();
            emitBlock(function.body());
            if (isVoid(function.returnType())) {
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                emitEpilogue();
            }
        }

        private void emitPrologue() {
            builder.emit(Asm.ai(REG_STACK, -2), null);
            builder.emit(Asm.mov(Asm.r(REG_RETURN), Asm.ind(REG_STACK)), null);
            builder.emit(Asm.ai(REG_STACK, -frameSize), null);
            builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.idx(0, REG_STACK)), null);
            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_FRAME)), null);
            for (int i = 0; i < function.parameters().size(); i++) {
                builder.emit(Asm.mov(Asm.r(REG_RESULT + i), Asm.idx(parameterOffsets.get(function.parameters().get(i).name()), REG_FRAME)), null);
            }
        }

        private void emitEpilogue() {
            builder.emit(Asm.mov(Asm.idx(0, REG_FRAME), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.r(REG_STACK)), null);
            builder.emit(Asm.ai(REG_STACK, frameSize), null);
            builder.emit(Asm.mov(Asm.r(REG_SCRATCH), Asm.r(REG_FRAME)), null);
            builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(REG_RETURN)), null);
            builder.emit(Asm.b(Asm.ind(REG_RETURN)), null);
        }

        private void emitBlock(BlockIr block) {
            for (StatementIr statement : block.statements()) {
                emitStatement(statement);
            }
        }

        private void emitStatement(StatementIr statement) {
            if (statement instanceof BlockIr block) {
                emitBlock(block);
                return;
            }
            if (statement instanceof IfIr ifIr) {
                Label elseLabel = builder.label();
                Label endLabel = builder.label();
                emitBranchIfZero(ifIr.condition(), elseLabel);
                emitStatement(ifIr.thenBranch());
                if (ifIr.elseBranch() != null) {
                    builder.emit(Asm.jmp(endLabel.id()), null);
                    builder.mark(elseLabel);
                    emitStatement(ifIr.elseBranch());
                    builder.mark(endLabel);
                } else {
                    builder.mark(elseLabel);
                }
                return;
            }
            if (statement instanceof WhileIr whileIr) {
                Label start = builder.label();
                Label end = builder.label();
                loopStack.push(new LoopLabels(start, end));
                builder.mark(start);
                emitBranchIfZero(whileIr.condition(), end);
                emitStatement(whileIr.body());
                builder.emit(Asm.jmp(start.id()), null);
                builder.mark(end);
                loopStack.pop();
                return;
            }
            if (statement instanceof ForIr forIr) {
                Label start = builder.label();
                Label update = builder.label();
                Label end = builder.label();
                emitForInitializer(forIr.initializer());
                loopStack.push(new LoopLabels(update, end));
                builder.mark(start);
                if (forIr.condition() != null) {
                    emitBranchIfZero(forIr.condition(), end);
                }
                emitStatement(forIr.body());
                builder.mark(update);
                if (forIr.update() != null) {
                    emitExpression(forIr.update());
                }
                builder.emit(Asm.jmp(start.id()), null);
                builder.mark(end);
                loopStack.pop();
                return;
            }
            if (statement instanceof ReturnIr returnIr) {
                if (returnIr.expression() == null) {
                    builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                } else {
                    emitExpression(returnIr.expression());
                }
                emitEpilogue();
                return;
            }
            if (statement instanceof BreakIr) {
                builder.emit(Asm.jmp(loopStack.peek().breakLabel.id()), null);
                return;
            }
            if (statement instanceof ContinueIr) {
                builder.emit(Asm.jmp(loopStack.peek().continueLabel.id()), null);
                return;
            }
            if (statement instanceof ExpressionStatementIr expressionStatement) {
                if (expressionStatement.expression() != null) {
                    emitExpression(expressionStatement.expression());
                }
                return;
            }

            VariableDeclarationStatementIr declarationStatement = (VariableDeclarationStatementIr) statement;
            for (VariableInitIr declaration : declarationStatement.declarations()) {
                if (declaration.initializer() instanceof ExpressionInitializerIr expressionInitializer) {
                    emitExpression(expressionInitializer.expression());
                    storeReference(new ReferenceIr(declaration.name(), ReferenceKind.LOCAL, declaration.type()));
                }
            }
        }

        private void emitForInitializer(ForInitializerIr initializer) {
            if (initializer instanceof ExpressionForInitializerIr expressionInitializer) {
                emitExpression(expressionInitializer.expression());
            } else if (initializer instanceof VariableDeclarationForInitializerIr declarationInitializer) {
                for (VariableInitIr declaration : declarationInitializer.declarations()) {
                    if (declaration.initializer() instanceof ExpressionInitializerIr expressionInitializer) {
                        emitExpression(expressionInitializer.expression());
                        storeReference(new ReferenceIr(declaration.name(), ReferenceKind.LOCAL, declaration.type()));
                    }
                }
            }
        }

        private void emitBranchIfZero(ExpressionIr condition, Label falseLabel) {
            emitExpression(condition);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jeq(falseLabel.id()), null);
        }

        private void emitExpression(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                loadReference(reference);
                return;
            }
            if (expression instanceof IntegerLiteralIr integerLiteral) {
                builder.emit(Asm.li(REG_RESULT, parseNumeric(integerLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof CharacterLiteralIr characterLiteral) {
                builder.emit(Asm.li(REG_RESULT, parseCharacter(characterLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof BooleanLiteralIr booleanLiteral) {
                builder.emit(Asm.li(REG_RESULT, booleanLiteral.value() ? 1 : 0), null);
                return;
            }
            if (expression instanceof StringLiteralIr stringLiteral) {
                builder.emit(Asm.li(REG_RESULT, literalSymbol(stringLiteral.lexeme())), null);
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
            if (expression instanceof CommaIr comma) {
                for (ExpressionIr nested : comma.expressions()) {
                    emitExpression(nested);
                }
                return;
            }
            if (expression instanceof IndexIr) {
                throw new UnsupportedOperationException("Indexed native code generation is not yet implemented");
            }
            throw new UnsupportedOperationException("Unsupported expression " + expression.getClass().getSimpleName());
        }

        private void emitUnary(UnaryIr unary) {
            switch (unary.operator()) {
                case "+" -> emitExpression(unary.operand());
                case "-" -> {
                    emitExpression(unary.operand());
                    builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
                }
                case "!" -> {
                    emitExpression(unary.operand());
                    Label trueLabel = builder.label();
                    Label endLabel = builder.label();
                    builder.emit(Asm.ci(REG_RESULT, 0), null);
                    builder.emit(Asm.jeq(trueLabel.id()), null);
                    builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.jmp(endLabel.id()), null);
                    builder.mark(trueLabel);
                    builder.emit(Asm.li(REG_RESULT, 1), null);
                    builder.mark(endLabel);
                }
                default -> throw new UnsupportedOperationException("Unsupported unary operator " + unary.operator());
            }
        }

        private void emitBinary(BinaryIr binary) {
            String operator = binary.operator();
            if (operator.equals("+") || operator.equals("-")
                || operator.equals("==") || operator.equals("!=")
                || operator.equals("<") || operator.equals("<=")
                || operator.equals(">") || operator.equals(">=")) {
                emitExpression(binary.left());
                pushResult();
                emitExpression(binary.right());
                popInto(REG_WORK);
            }

            switch (operator) {
                case "+" -> builder.emit(Asm.a(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                case "-" -> {
                    builder.emit(Asm.s(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                    builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                }
                case "==" -> emitComparisonResult(Asm::jeq, null);
                case "!=" -> emitComparisonResult(Asm::jne, null);
                case "<" -> emitComparisonResult(Asm::jlt, null);
                case "<=" -> emitComparisonResult(Asm::jle, null);
                case ">" -> emitComparisonResult(Asm::jle, Asm::jmp);
                case ">=" -> emitComparisonResult(Asm::jlt, Asm::jmp);
                default -> throw new UnsupportedOperationException("Unsupported binary operator " + operator);
            }
        }

        private void emitComparisonResult(
            java.util.function.IntFunction<Asm.Statement> trueBranch,
            java.util.function.IntFunction<Asm.Statement> falseBranch
        ) {
            Label trueLabel = builder.label();
            Label endLabel = builder.label();
            builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
            if (falseBranch == null) {
                builder.emit(trueBranch.apply(trueLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(trueLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
            } else {
                Label falseLabel = builder.label();
                builder.emit(trueBranch.apply(falseLabel.id()), null);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.emit(falseBranch.apply(endLabel.id()), null);
                builder.mark(falseLabel);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
            }
            builder.mark(endLabel);
        }

        private void emitAssignment(AssignmentIr assignment) {
            if (!(assignment.target() instanceof ReferenceIr reference)) {
                throw new UnsupportedOperationException("Only simple reference assignments are currently supported");
            }
            if (!assignment.operator().equals("=")) {
                throw new UnsupportedOperationException("Compound native assignments are not yet supported");
            }
            emitExpression(assignment.value());
            storeReference(reference);
        }

        private void emitCall(CallIr call) {
            Tms9900Module.NativeImport importEntry = importsByName.get(call.functionName());
            int maxArguments = importEntry != null ? 8 : 7;
            if (call.arguments().size() > maxArguments) {
                throw new UnsupportedOperationException("Calls with more than " + maxArguments + " arguments are not yet supported");
            }
            for (int i = call.arguments().size() - 1; i >= 0; i--) {
                emitExpression(call.arguments().get(i));
                pushResult();
            }

            if (importEntry != null) {
                int registerArguments = Math.min(call.arguments().size(), 7);
                for (int i = 0; i < registerArguments; i++) {
                    popInto(REG_RESULT + i);
                }
                if (call.arguments().size() == 8) {
                    popInto(REG_SCRATCH);
                }
                saveRegisters(EXTERNAL_CALL_SAVED_REGISTERS);
                if (call.arguments().size() == 8) {
                    builder.emit(Asm.mov(Asm.r(REG_SCRATCH), Asm.r(REG_FRAME)), "fc_api arg8");
                }
                builder.emit(Asm.li(REG_ORDINAL, importEntry.ordinal()), null);
                builder.emit(Asm.mov(Asm.absAddr(FC_API_DISPATCH), Asm.r(REG_SCRATCH)), "fc_api dispatch pointer");
                builder.emit(Asm.bl(Asm.ind(REG_SCRATCH)), "fc_api");
                restoreRegisters(EXTERNAL_CALL_SAVED_REGISTERS);
                return;
            }
            for (int i = 0; i < call.arguments().size(); i++) {
                popInto(REG_RESULT + i);
            }
            if (!internalFunctions.containsKey(call.functionName())) {
                throw new IllegalArgumentException("Unknown function " + call.functionName());
            }
            builder.emit(Asm.bl(Asm.sym(call.functionName())), null);
        }

        private void loadReference(ReferenceIr reference) {
            switch (reference.kind()) {
                case LOCAL -> builder.emit(Asm.mov(Asm.idx(localOffsets.get(reference.name()), REG_FRAME), Asm.r(REG_RESULT)), null);
                case PARAMETER -> builder.emit(Asm.mov(Asm.idx(parameterOffsets.get(reference.name()), REG_FRAME), Asm.r(REG_RESULT)), null);
                case GLOBAL -> builder.emit(Asm.mov(Asm.sym(reference.name()), Asm.r(REG_RESULT)), null);
                case FUNCTION -> builder.emit(Asm.li(REG_RESULT, reference.name()), null);
            }
        }

        private void storeReference(ReferenceIr reference) {
            switch (reference.kind()) {
                case LOCAL -> builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.idx(localOffsets.get(reference.name()), REG_FRAME)), null);
                case PARAMETER -> builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.idx(parameterOffsets.get(reference.name()), REG_FRAME)), null);
                case GLOBAL -> builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.sym(reference.name())), null);
                case FUNCTION -> throw new UnsupportedOperationException("Cannot assign to function reference");
            }
        }

        private void pushResult() {
            pushRegister(REG_RESULT);
        }

        private void pushRegister(int register) {
            builder.emit(Asm.ai(REG_STACK, -2), null);
            builder.emit(Asm.mov(Asm.r(register), Asm.ind(REG_STACK)), null);
        }

        private void popInto(int register) {
            builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(register)), null);
        }

        private void saveRegisters(int[] registers) {
            for (int register : registers) {
                pushRegister(register);
            }
        }

        private void restoreRegisters(int[] registers) {
            for (int i = registers.length - 1; i >= 0; i--) {
                popInto(registers[i]);
            }
        }

        private static boolean isVoid(IrType type) {
            return type.pointerDepth() == 0 && type.arrayLengths().isEmpty() && type.base().equals("void");
        }
    }

    private static final class FunctionBuilder {
        private final String name;
        private final int parameterCount;
        private final int localCount;
        private final List<Integer> words = new ArrayList<>();
        private final List<Patch> patches = new ArrayList<>();
        private final List<InstructionSeed> instructions = new ArrayList<>();
        private final Map<Integer, Integer> labels = new LinkedHashMap<>();

        private int nextLabelId;
        private int entryOffset;

        private FunctionBuilder(String name, int parameterCount, int localCount) {
            this.name = name;
            this.parameterCount = parameterCount;
            this.localCount = localCount;
        }

        private int byteLength() {
            return words.size() * 2;
        }

        private Label label() {
            return new Label(nextLabelId++);
        }

        private void mark(Label label) {
            labels.put(label.id, words.size() * 2);
        }

        private void emit(Asm.Statement statement, String comment) {
            int start = words.size();
            appendEncoded(start, statement.encoded());
            instructions.add(new InstructionSeed(start * 2, words.size() - start, statement.mnemonic(), statement.operands(), comment));
        }

        private void appendEncoded(int start, Tms9900Assembler.EncodedInstruction encoded) {
            words.addAll(encoded.words());
            for (Tms9900Assembler.Patch patch : encoded.patches()) {
                patches.add(new Patch(patch.kind(), start + patch.wordOffset(), patch.symbol(), patch.labelId()));
            }
        }

        private FinalizedFunction finalize(Map<String, Integer> symbolAddresses) {
            int[] resolved = words.stream().mapToInt(Integer::intValue).toArray();
            int baseAddress = PAYLOAD_BASE_ADDRESS + entryOffset;
            for (Patch patch : patches) {
                if (patch.kind == Tms9900Assembler.PatchKind.ABSOLUTE) {
                    Integer address = symbolAddresses.get(patch.symbol);
                    if (address == null) {
                        throw new IllegalStateException("Unknown symbol " + patch.symbol);
                    }
                    resolved[patch.wordIndex] = address & 0xFFFF;
                } else {
                    Integer labelOffset = labels.get(patch.labelId);
                    if (labelOffset == null) {
                        throw new IllegalStateException("Unresolved label L" + patch.labelId + " in " + name);
                    }
                    int instructionAddress = baseAddress + (patch.wordIndex * 2);
                    int targetAddress = baseAddress + labelOffset;
                    int displacement = (targetAddress - (instructionAddress + 2)) / 2;
                    if (displacement < -128 || displacement > 127) {
                        throw new IllegalStateException("Branch target out of range in " + name);
                    }
                    resolved[patch.wordIndex] = (resolved[patch.wordIndex] & 0xFF00) | (displacement & 0xFF);
                }
            }

            byte[] bytes = new byte[resolved.length * 2];
            for (int i = 0; i < resolved.length; i++) {
                bytes[i * 2] = (byte) ((resolved[i] >>> 8) & 0xFF);
                bytes[(i * 2) + 1] = (byte) (resolved[i] & 0xFF);
            }

            List<Tms9900Module.NativeInstruction> finalizedInstructions = new ArrayList<>();
            for (InstructionSeed seed : instructions) {
                List<Integer> instructionWords = new ArrayList<>();
                int firstWord = seed.offset / 2;
                for (int i = 0; i < seed.wordCount; i++) {
                    instructionWords.add(resolved[firstWord + i] & 0xFFFF);
                }
                finalizedInstructions.add(new Tms9900Module.NativeInstruction(seed.offset, instructionWords, seed.mnemonic, seed.operands, seed.comment));
            }
            return new FinalizedFunction(bytes, finalizedInstructions);
        }

        private static String formatImmediate(int value, String symbol) {
            if (symbol != null) {
                return symbol;
            }
            return String.format(">%04X", value & 0xFFFF);
        }
    }

    private record InstructionSeed(int offset, int wordCount, String mnemonic, List<String> operands, String comment) {
    }

    private record Patch(Tms9900Assembler.PatchKind kind, int wordIndex, String symbol, int labelId) {
    }

    private record Label(int id) {
    }

    private record LoopLabels(Label continueLabel, Label breakLabel) {
    }

    private record GlobalLayout(GlobalIr global, int storageOffset, int storageSize) {
    }

    private record FinalizedFunction(byte[] bytes, List<Tms9900Module.NativeInstruction> instructions) {
    }

    private static final class LiteralPool {
        private final Map<String, Entry> entriesByLexeme = new LinkedHashMap<>();

        private Entry intern(String lexeme) {
            return entriesByLexeme.computeIfAbsent(lexeme, key -> new Entry(literalSymbol(key), key, decodeStringLiteral(key)));
        }

        private List<Entry> entries() {
            return List.copyOf(entriesByLexeme.values());
        }

        private byte[] toBytes() {
            int total = entriesByLexeme.values().stream().mapToInt(Entry::encodedLength).sum();
            byte[] bytes = new byte[total];
            int offset = 0;
            for (Entry entry : entriesByLexeme.values()) {
                byte[] encoded = entry.encodedBytes();
                System.arraycopy(encoded, 0, bytes, offset, encoded.length);
                offset += encoded.length;
            }
            return bytes;
        }

        private record Entry(String symbol, String lexeme, String decoded) {
            private int encodedLength() {
                return decoded.getBytes(java.nio.charset.StandardCharsets.US_ASCII).length + 1;
            }

            private byte[] encodedBytes() {
                byte[] text = decoded.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                byte[] bytes = Arrays.copyOf(text, text.length + 1);
                bytes[bytes.length - 1] = 0;
                return bytes;
            }
        }
    }
}
