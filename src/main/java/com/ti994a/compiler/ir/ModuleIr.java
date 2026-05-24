package com.ti994a.compiler.ir;

import java.util.List;

public record ModuleIr(List<FunctionIr> functions, List<GlobalIr> globals) {
    public List<String> functionNames() {
        return functions.stream().map(FunctionIr::name).toList();
    }

    public List<String> globalNames() {
        return globals.stream().map(GlobalIr::name).toList();
    }

    public record FunctionIr(
        String name,
        IrType returnType,
        List<ParameterIr> parameters,
        List<LocalIr> locals,
        boolean external,
        BlockIr body
    ) {
    }

    public record GlobalIr(String name, IrType type, InitializerIr initializer, boolean external) {
    }

    public record ParameterIr(String name, IrType type) {
    }

    public record LocalIr(String name, IrType type) {
    }

    public record VariableInitIr(String name, IrType type, InitializerIr initializer) {
    }

    public record IrType(String base, int pointerDepth, List<Integer> arrayLengths) {
    }

    public enum ReferenceKind {
        LOCAL,
        PARAMETER,
        GLOBAL,
        FUNCTION
    }

    public sealed interface StatementIr permits BlockIr, IfIr, WhileIr, ForIr, ReturnIr, BreakIr, ContinueIr, ExpressionStatementIr, VariableDeclarationStatementIr {
    }

    public record BlockIr(List<StatementIr> statements) implements StatementIr {
    }

    public record IfIr(ExpressionIr condition, StatementIr thenBranch, StatementIr elseBranch) implements StatementIr {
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

    public sealed interface InitializerIr permits ExpressionInitializerIr, InitializerListIr {
    }

    public record ExpressionInitializerIr(ExpressionIr expression) implements InitializerIr {
    }

    public record InitializerListIr(List<InitializerIr> initializers) implements InitializerIr {
    }

    public sealed interface ExpressionIr permits ReferenceIr, IntegerLiteralIr, StringLiteralIr, CharacterLiteralIr, BooleanLiteralIr, UnaryIr, BinaryIr, AssignmentIr, CallIr, IndexIr, CommaIr, PostfixIr {
    }

    public record ReferenceIr(String name, ReferenceKind kind, IrType type) implements ExpressionIr {
    }

    public record IntegerLiteralIr(String lexeme) implements ExpressionIr {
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

    public record IndexIr(ExpressionIr target, ExpressionIr index) implements ExpressionIr {
    }

    public record CommaIr(List<ExpressionIr> expressions) implements ExpressionIr {
    }
}
