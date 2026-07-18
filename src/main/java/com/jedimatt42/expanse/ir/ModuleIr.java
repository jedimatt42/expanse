package com.jedimatt42.expanse.ir;

import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.util.List;

public record ModuleIr(List<AggregateTypeIr> aggregates, List<FunctionIr> functions, List<GlobalIr> globals) {
    public ModuleIr(List<FunctionIr> functions, List<GlobalIr> globals) {
        this(List.of(), functions, globals);
    }

    public List<String> aggregateNames() {
        return aggregates.stream().map(aggregate -> aggregate.kind().keyword() + " " + aggregate.name()).toList();
    }

    public List<String> functionNames() {
        return functions.stream().map(FunctionIr::name).toList();
    }

    public List<String> globalNames() {
        return globals.stream().map(GlobalIr::name).toList();
    }

    public record AggregateTypeIr(AggregateKind kind, String name, List<AggregateMemberIr> members) {
    }

    public record AggregateMemberIr(String name, IrType type) {
    }

    public record FunctionIr(
        String name,
        IrType returnType,
        List<ParameterIr> parameters,
        List<LocalIr> locals,
        boolean external,
        Integer bankId,
        String asmText,
        BlockIr body,
        SourceLocation location
    ) {
        public FunctionIr(String name, IrType returnType, List<ParameterIr> parameters, List<LocalIr> locals, boolean external, BlockIr body) {
            this(name, returnType, parameters, locals, external, null, null, body, null);
        }
    }

    public record GlobalIr(String name, IrType type, InitializerIr initializer, boolean external, SourceLocation location) {
        public GlobalIr(String name, IrType type, InitializerIr initializer, boolean external) {
            this(name, type, initializer, external, null);
        }
    }

    public record ParameterIr(String name, IrType type) {
    }

    public record LocalIr(String name, IrType type) {
    }

    public record VariableInitIr(String name, IrType type, InitializerIr initializer) {
    }

    public record IrType(String name, AggregateKind aggregateKind, int pointerDepth, List<Integer> arrayLengths, IrType handleTarget, IrType funcptrReturnType, List<IrType> funcptrParamTypes) {
        public IrType(String name, AggregateKind aggregateKind, int pointerDepth, List<Integer> arrayLengths, IrType handleTarget) {
            this(name, aggregateKind, pointerDepth, arrayLengths, handleTarget, null, List.of());
        }

        public IrType(String name, int pointerDepth, List<Integer> arrayLengths) {
            this(name, null, pointerDepth, arrayLengths, null);
        }

        public String describe() {
            StringBuilder builder = new StringBuilder();
            if (funcptrReturnType != null) {
                builder.append("funcptr<");
                builder.append(funcptrReturnType.describe());
                builder.append("(");
                for (int i = 0; i < funcptrParamTypes.size(); i++) {
                    if (i > 0) builder.append(", ");
                    builder.append(funcptrParamTypes.get(i).describe());
                }
                builder.append(")>");
            } else if (handleTarget != null) {
                builder.append("handle<").append(handleTarget.describe()).append('>');
            } else if (aggregateKind != null) {
                builder.append(aggregateKind.keyword()).append(' ').append(name);
            } else {
                builder.append(name);
            }
            for (int i = 0; i < pointerDepth; i++) {
                builder.append('*');
            }
            for (Integer extent : arrayLengths) {
                builder.append('[').append(extent).append(']');
            }
            return builder.toString();
        }
    }

    public enum ReferenceKind {
        LOCAL,
        PARAMETER,
        GLOBAL,
        FUNCTION
    }

    public sealed interface StatementIr permits BlockIr, IfIr, SwitchIr, CaseIr, DefaultIr, WhileIr, ForIr, ReturnIr, BreakIr, ContinueIr, ExpressionStatementIr, VariableDeclarationStatementIr {
    }

    public record BlockIr(List<StatementIr> statements) implements StatementIr {
    }

    public record IfIr(ExpressionIr condition, StatementIr thenBranch, StatementIr elseBranch) implements StatementIr {
    }

    public record SwitchIr(ExpressionIr expression, StatementIr body) implements StatementIr {
    }

    public record CaseIr(int value, StatementIr statement) implements StatementIr {
    }

    public record DefaultIr(StatementIr statement) implements StatementIr {
    }

    public record WhileIr(ExpressionIr condition, StatementIr body) implements StatementIr {
    }

    public record ForIr(ForInitializerIr initializer, ExpressionIr condition, ExpressionIr update, StatementIr body) implements StatementIr {
    }

    public record ReturnIr(ExpressionIr expression) implements StatementIr {
    }

    public record BreakIr() implements StatementIr {
    }

    public record ContinueIr() implements StatementIr {
    }

    public record ExpressionStatementIr(ExpressionIr expression) implements StatementIr {
    }

    public record VariableDeclarationStatementIr(List<VariableInitIr> declarations) implements StatementIr {
    }

    public sealed interface ForInitializerIr permits ExpressionForInitializerIr, VariableDeclarationForInitializerIr {
    }

    public record ExpressionForInitializerIr(ExpressionIr expression) implements ForInitializerIr {
    }

    public record VariableDeclarationForInitializerIr(List<VariableInitIr> declarations) implements ForInitializerIr {
    }

    public sealed interface InitializerIr permits ExpressionInitializerIr, InitializerListIr, PatternInitializerIr {
    }

    public record ExpressionInitializerIr(ExpressionIr expression) implements InitializerIr {
    }

    public record InitializerListIr(List<InitializerIr> initializers) implements InitializerIr {
    }

    public record PatternInitializerIr(byte[] data) implements InitializerIr {
    }

    public sealed interface ExpressionIr permits ReferenceIr, IntegerLiteralIr, FloatLiteralIr, StringLiteralIr, CharacterLiteralIr, BooleanLiteralIr, UnaryIr, BinaryIr, AssignmentIr, CallIr, IndirectCallIr, FuncPtrLiteralIr, IndexIr, MemberAccessIr, CommaIr, PostfixIr, SizeofIr, CastIr {
    }

    public record ReferenceIr(String name, ReferenceKind kind, IrType type) implements ExpressionIr {
    }

    public record IntegerLiteralIr(String lexeme) implements ExpressionIr {
    }

    public record FloatLiteralIr(String lexeme) implements ExpressionIr {
    }

    public record StringLiteralIr(String lexeme) implements ExpressionIr {
    }

    public record CharacterLiteralIr(String lexeme) implements ExpressionIr {
    }

    public record BooleanLiteralIr(boolean value) implements ExpressionIr {
    }

    public record UnaryIr(String operator, ExpressionIr operand) implements ExpressionIr {
    }

    public record PostfixIr(ExpressionIr operand, String operator) implements ExpressionIr {
    }

    public record BinaryIr(ExpressionIr left, String operator, ExpressionIr right) implements ExpressionIr {
    }

    public record AssignmentIr(ExpressionIr target, String operator, ExpressionIr value) implements ExpressionIr {
    }

    public record CallIr(String functionName, List<ExpressionIr> arguments) implements ExpressionIr {
    }

    public record IndirectCallIr(ExpressionIr callee, List<ExpressionIr> arguments) implements ExpressionIr {
    }

    public record FuncPtrLiteralIr(String functionName) implements ExpressionIr {
    }

    public record IndexIr(ExpressionIr target, ExpressionIr index) implements ExpressionIr {
    }

    public record MemberAccessIr(ExpressionIr target, String member) implements ExpressionIr {
    }

    public record CommaIr(List<ExpressionIr> expressions) implements ExpressionIr {
    }

    public record SizeofIr(IrType sizeofType) implements ExpressionIr {
    }

    public record CastIr(IrType targetType, ExpressionIr expression) implements ExpressionIr {
    }
}
