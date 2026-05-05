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

    private static final int OP_AI = 0x0220;
    private static final int OP_CI = 0x0280;
    private static final int OP_LI = 0x0200;
    private static final int OP_MOV = 0xC000;
    private static final int OP_A = 0xA000;
    private static final int OP_S = 0x6000;
    private static final int OP_C = 0x8000;
    private static final int OP_BL = 0x0680;
    private static final int OP_B = 0x0440;
    private static final int OP_CLR = 0x04C0;
    private static final int OP_NEG = 0x0500;
    private static final int OP_JEQ = 0x1300;
    private static final int OP_JGT = 0x1500;
    private static final int OP_JHE = 0x1400;
    private static final int OP_JL = 0x1A00;
    private static final int OP_JLE = 0x1200;
    private static final int OP_JLT = 0x1100;
    private static final int OP_JMP = 0x1000;
    private static final int OP_JNE = 0x1600;

    private static final int REG_ORDINAL = 0;
    private static final int REG_RESULT = 1;
    private static final int REG_WORK = 2;
    private static final int REG_FRAME = 8;
    private static final int REG_SCRATCH = 9;
    private static final int REG_STACK = 10;
    private static final int REG_RETURN = 11;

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
        builder.emitImmediateReg(OP_AI, "AI", REG_STACK, -2, null);
        builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_RETURN), IndirectOperand.of(REG_STACK), null);
        if (mainTarget != null) {
            builder.emitSingleOperand(OP_BL, "BL", SymbolOperand.of(mainTarget), null);
        } else {
            builder.emitSingleOperand(OP_CLR, "CLR", RegisterOperand.of(REG_RESULT), null);
        }
        builder.emitTwoOperand(OP_MOV, "MOV", IndirectOperand.of(REG_STACK), RegisterOperand.of(REG_RETURN), null);
        builder.emitImmediateReg(OP_AI, "AI", REG_STACK, 2, null);
        builder.emitSingleOperand(OP_B, "B", IndirectOperand.of(REG_RETURN), null);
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
                builder.emitSingleOperand(OP_CLR, "CLR", RegisterOperand.of(REG_RESULT), null);
                emitEpilogue();
            }
        }

        private void emitPrologue() {
            builder.emitImmediateReg(OP_AI, "AI", REG_STACK, -frameSize, null);
            builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_FRAME), IndexedOperand.of(0, REG_STACK), null);
            builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_STACK), RegisterOperand.of(REG_FRAME), null);
            for (int i = 0; i < function.parameters().size(); i++) {
                builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    RegisterOperand.of(REG_RESULT + i),
                    IndexedOperand.of(parameterOffsets.get(function.parameters().get(i).name()), REG_FRAME),
                    null
                );
            }
        }

        private void emitEpilogue() {
            builder.emitTwoOperand(OP_MOV, "MOV", IndexedOperand.of(0, REG_FRAME), RegisterOperand.of(REG_SCRATCH), null);
            builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_FRAME), RegisterOperand.of(REG_STACK), null);
            builder.emitImmediateReg(OP_AI, "AI", REG_STACK, frameSize, null);
            builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_SCRATCH), RegisterOperand.of(REG_FRAME), null);
            builder.emitSingleOperand(OP_B, "B", IndirectOperand.of(REG_RETURN), null);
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
                    builder.emitJump(OP_JMP, "JMP", endLabel, null);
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
                builder.emitJump(OP_JMP, "JMP", start, null);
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
                builder.emitJump(OP_JMP, "JMP", start, null);
                builder.mark(end);
                loopStack.pop();
                return;
            }
            if (statement instanceof ReturnIr returnIr) {
                if (returnIr.expression() == null) {
                    builder.emitSingleOperand(OP_CLR, "CLR", RegisterOperand.of(REG_RESULT), null);
                } else {
                    emitExpression(returnIr.expression());
                }
                emitEpilogue();
                return;
            }
            if (statement instanceof BreakIr) {
                builder.emitJump(OP_JMP, "JMP", loopStack.peek().breakLabel, null);
                return;
            }
            if (statement instanceof ContinueIr) {
                builder.emitJump(OP_JMP, "JMP", loopStack.peek().continueLabel, null);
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
            builder.emitImmediateReg(OP_CI, "CI", REG_RESULT, 0, null);
            builder.emitJump(OP_JEQ, "JEQ", falseLabel, null);
        }

        private void emitExpression(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                loadReference(reference);
                return;
            }
            if (expression instanceof IntegerLiteralIr integerLiteral) {
                builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, parseNumeric(integerLiteral.lexeme()), null);
                return;
            }
            if (expression instanceof CharacterLiteralIr characterLiteral) {
                builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, parseCharacter(characterLiteral.lexeme()), null);
                return;
            }
            if (expression instanceof BooleanLiteralIr booleanLiteral) {
                builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, booleanLiteral.value() ? 1 : 0, null);
                return;
            }
            if (expression instanceof StringLiteralIr stringLiteral) {
                builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, 0, literalSymbol(stringLiteral.lexeme()));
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
                    builder.emitSingleOperand(OP_NEG, "NEG", RegisterOperand.of(REG_RESULT), null);
                }
                case "!" -> {
                    emitExpression(unary.operand());
                    Label trueLabel = builder.label();
                    Label endLabel = builder.label();
                    builder.emitImmediateReg(OP_CI, "CI", REG_RESULT, 0, null);
                    builder.emitJump(OP_JEQ, "JEQ", trueLabel, null);
                    builder.emitSingleOperand(OP_CLR, "CLR", RegisterOperand.of(REG_RESULT), null);
                    builder.emitJump(OP_JMP, "JMP", endLabel, null);
                    builder.mark(trueLabel);
                    builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, 1, null);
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
                case "+" -> builder.emitTwoOperand(OP_A, "A", RegisterOperand.of(REG_WORK), RegisterOperand.of(REG_RESULT), null);
                case "-" -> {
                    builder.emitTwoOperand(OP_S, "S", RegisterOperand.of(REG_RESULT), RegisterOperand.of(REG_WORK), null);
                    builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_WORK), RegisterOperand.of(REG_RESULT), null);
                }
                case "==" -> emitComparisonResult(OP_JEQ, "JEQ", null, null);
                case "!=" -> emitComparisonResult(OP_JNE, "JNE", null, null);
                case "<" -> emitComparisonResult(OP_JLT, "JLT", null, null);
                case "<=" -> emitComparisonResult(OP_JLE, "JLE", null, null);
                case ">" -> emitComparisonResult(OP_JLE, "JLE", OP_JMP, "JMP");
                case ">=" -> emitComparisonResult(OP_JLT, "JLT", OP_JMP, "JMP");
                default -> throw new UnsupportedOperationException("Unsupported binary operator " + operator);
            }
        }

        private void emitComparisonResult(int trueOpcode, String trueMnemonic, Integer falseOpcode, String falseMnemonic) {
            Label trueLabel = builder.label();
            Label endLabel = builder.label();
            builder.emitTwoOperand(OP_C, "C", RegisterOperand.of(REG_RESULT), RegisterOperand.of(REG_WORK), null);
            if (falseOpcode == null) {
                builder.emitJump(trueOpcode, trueMnemonic, trueLabel, null);
                builder.emitSingleOperand(OP_CLR, "CLR", RegisterOperand.of(REG_RESULT), null);
                builder.emitJump(OP_JMP, "JMP", endLabel, null);
                builder.mark(trueLabel);
                builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, 1, null);
            } else {
                Label falseLabel = builder.label();
                builder.emitJump(trueOpcode, trueMnemonic, falseLabel, null);
                builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, 1, null);
                builder.emitJump(falseOpcode, falseMnemonic, endLabel, null);
                builder.mark(falseLabel);
                builder.emitSingleOperand(OP_CLR, "CLR", RegisterOperand.of(REG_RESULT), null);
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
            if (call.arguments().size() > 7) {
                throw new UnsupportedOperationException("Calls with more than 7 arguments are not yet supported");
            }
            for (int i = call.arguments().size() - 1; i >= 0; i--) {
                emitExpression(call.arguments().get(i));
                pushResult();
            }
            for (int i = 0; i < call.arguments().size(); i++) {
                popInto(REG_RESULT + i);
            }

            Tms9900Module.NativeImport importEntry = importsByName.get(call.functionName());
            if (importEntry != null) {
                builder.emitImmediateReg(OP_LI, "LI", REG_ORDINAL, importEntry.ordinal(), null);
                builder.emitSingleOperand(OP_BL, "BL", AbsoluteOperand.of(FC_API_DISPATCH), "fc_api");
                return;
            }
            if (!internalFunctions.containsKey(call.functionName())) {
                throw new IllegalArgumentException("Unknown function " + call.functionName());
            }
            builder.emitSingleOperand(OP_BL, "BL", SymbolOperand.of(call.functionName()), null);
        }

        private void loadReference(ReferenceIr reference) {
            switch (reference.kind()) {
                case LOCAL -> builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    IndexedOperand.of(localOffsets.get(reference.name()), REG_FRAME),
                    RegisterOperand.of(REG_RESULT),
                    null
                );
                case PARAMETER -> builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    IndexedOperand.of(parameterOffsets.get(reference.name()), REG_FRAME),
                    RegisterOperand.of(REG_RESULT),
                    null
                );
                case GLOBAL -> builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    SymbolOperand.of(reference.name()),
                    RegisterOperand.of(REG_RESULT),
                    null
                );
                case FUNCTION -> builder.emitImmediateReg(OP_LI, "LI", REG_RESULT, 0, reference.name());
            }
        }

        private void storeReference(ReferenceIr reference) {
            switch (reference.kind()) {
                case LOCAL -> builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    RegisterOperand.of(REG_RESULT),
                    IndexedOperand.of(localOffsets.get(reference.name()), REG_FRAME),
                    null
                );
                case PARAMETER -> builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    RegisterOperand.of(REG_RESULT),
                    IndexedOperand.of(parameterOffsets.get(reference.name()), REG_FRAME),
                    null
                );
                case GLOBAL -> builder.emitTwoOperand(
                    OP_MOV,
                    "MOV",
                    RegisterOperand.of(REG_RESULT),
                    SymbolOperand.of(reference.name()),
                    null
                );
                case FUNCTION -> throw new UnsupportedOperationException("Cannot assign to function reference");
            }
        }

        private void pushResult() {
            builder.emitImmediateReg(OP_AI, "AI", REG_STACK, -2, null);
            builder.emitTwoOperand(OP_MOV, "MOV", RegisterOperand.of(REG_RESULT), IndirectOperand.of(REG_STACK), null);
        }

        private void popInto(int register) {
            builder.emitTwoOperand(OP_MOV, "MOV", AutoIncrementOperand.of(REG_STACK), RegisterOperand.of(register), null);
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

        private void emitImmediateReg(int opcode, String mnemonic, int register, int value, String symbol) {
            int start = words.size();
            words.add((opcode | register) & 0xFFFF);
            words.add(value & 0xFFFF);
            if (symbol != null) {
                patches.add(Patch.absolute(start + 1, symbol));
            }
            instructions.add(new InstructionSeed(start * 2, words.size() - start, mnemonic, List.of("R" + register, formatImmediate(value, symbol)), null));
        }

        private void emitSingleOperand(int opcode, String mnemonic, Operand operand, String comment) {
            int start = words.size();
            OperandEncoding encoding = encodeOperand(operand, start + 1);
            words.add((opcode | (encoding.type << 4) | encoding.register) & 0xFFFF);
            if (encoding.extraWord != null) {
                words.add(encoding.extraWord);
            }
            if (encoding.symbol != null) {
                patches.add(Patch.absolute(start + 1, encoding.symbol));
            }
            instructions.add(new InstructionSeed(start * 2, words.size() - start, mnemonic, List.of(operand.render()), comment));
        }

        private void emitTwoOperand(int opcode, String mnemonic, Operand source, Operand destination, String comment) {
            int start = words.size();
            OperandEncoding src = encodeOperand(source, start + 1);
            int dstExtraIndex = start + 1 + (src.extraWord == null ? 0 : 1);
            OperandEncoding dst = encodeOperand(destination, dstExtraIndex);
            words.add((opcode | (dst.type << 10) | (dst.register << 6) | (src.type << 4) | src.register) & 0xFFFF);
            if (src.extraWord != null) {
                words.add(src.extraWord);
            }
            if (dst.extraWord != null) {
                words.add(dst.extraWord);
            }
            if (src.symbol != null) {
                patches.add(Patch.absolute(start + 1, src.symbol));
            }
            if (dst.symbol != null) {
                patches.add(Patch.absolute(dstExtraIndex, dst.symbol));
            }
            instructions.add(new InstructionSeed(start * 2, words.size() - start, mnemonic, List.of(source.render(), destination.render()), comment));
        }

        private void emitJump(int opcode, String mnemonic, Label target, String comment) {
            int start = words.size();
            words.add(opcode & 0xFF00);
            patches.add(Patch.relativeByte(start, target.id));
            instructions.add(new InstructionSeed(start * 2, 1, mnemonic, List.of("L" + target.id), comment));
        }

        private FinalizedFunction finalize(Map<String, Integer> symbolAddresses) {
            int[] resolved = words.stream().mapToInt(Integer::intValue).toArray();
            int baseAddress = PAYLOAD_BASE_ADDRESS + entryOffset;
            for (Patch patch : patches) {
                if (patch.kind == PatchKind.ABSOLUTE) {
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

        private OperandEncoding encodeOperand(Operand operand, int extraWordIndex) {
            if (operand instanceof RegisterOperand registerOperand) {
                return new OperandEncoding(0, registerOperand.register, null, null, extraWordIndex);
            }
            if (operand instanceof IndirectOperand indirectOperand) {
                return new OperandEncoding(1, indirectOperand.register, null, null, extraWordIndex);
            }
            if (operand instanceof SymbolOperand symbolOperand) {
                return new OperandEncoding(2, 0, 0, symbolOperand.symbol, extraWordIndex);
            }
            if (operand instanceof IndexedOperand indexedOperand) {
                return new OperandEncoding(2, indexedOperand.register, indexedOperand.offset & 0xFFFF, null, extraWordIndex);
            }
            if (operand instanceof AutoIncrementOperand autoIncrementOperand) {
                return new OperandEncoding(3, autoIncrementOperand.register, null, null, extraWordIndex);
            }
            AbsoluteOperand absoluteOperand = (AbsoluteOperand) operand;
            return new OperandEncoding(2, 0, absoluteOperand.address & 0xFFFF, null, extraWordIndex);
        }

        private static String formatImmediate(int value, String symbol) {
            if (symbol != null) {
                return symbol;
            }
            return String.format(">%04X", value & 0xFFFF);
        }
    }

    private sealed interface Operand permits RegisterOperand, IndirectOperand, SymbolOperand, IndexedOperand, AutoIncrementOperand, AbsoluteOperand {
        String render();
    }

    private record RegisterOperand(int register) implements Operand {
        private static RegisterOperand of(int register) {
            return new RegisterOperand(register);
        }

        @Override
        public String render() {
            return "R" + register;
        }
    }

    private record IndirectOperand(int register) implements Operand {
        private static IndirectOperand of(int register) {
            return new IndirectOperand(register);
        }

        @Override
        public String render() {
            return "*R" + register;
        }
    }

    private record AutoIncrementOperand(int register) implements Operand {
        private static AutoIncrementOperand of(int register) {
            return new AutoIncrementOperand(register);
        }

        @Override
        public String render() {
            return "*R" + register + "+";
        }
    }

    private record SymbolOperand(String symbol) implements Operand {
        private static SymbolOperand of(String symbol) {
            return new SymbolOperand(symbol);
        }

        @Override
        public String render() {
            return "@" + symbol;
        }
    }

    private record AbsoluteOperand(int address) implements Operand {
        private static AbsoluteOperand of(int address) {
            return new AbsoluteOperand(address);
        }

        @Override
        public String render() {
            return String.format("@>%04X", address & 0xFFFF);
        }
    }

    private record IndexedOperand(int offset, int register) implements Operand {
        private static IndexedOperand of(int offset, int register) {
            return new IndexedOperand(offset, register);
        }

        @Override
        public String render() {
            return String.format("@>%04X(R%d)", offset & 0xFFFF, register);
        }
    }

    private record OperandEncoding(int type, int register, Integer extraWord, String symbol, int extraWordIndex) {
    }

    private record InstructionSeed(int offset, int wordCount, String mnemonic, List<String> operands, String comment) {
    }

    private enum PatchKind {
        ABSOLUTE,
        RELATIVE_BYTE
    }

    private record Patch(PatchKind kind, int wordIndex, String symbol, int labelId) {
        private static Patch absolute(int wordIndex, String symbol) {
            return new Patch(PatchKind.ABSOLUTE, wordIndex, symbol, -1);
        }

        private static Patch relativeByte(int wordIndex, int labelId) {
            return new Patch(PatchKind.RELATIVE_BYTE, wordIndex, null, labelId);
        }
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
