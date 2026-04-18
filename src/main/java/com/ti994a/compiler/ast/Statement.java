package com.ti994a.compiler.ast;

public sealed interface Statement permits CompoundStatement, IfStatement, WhileStatement, ForStatement, ReturnStatement, BreakStatement, ContinueStatement, ExpressionStatement, VariableDeclarationStatement {
}
