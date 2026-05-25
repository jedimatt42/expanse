package com.ti994a.compiler.ast;

public sealed interface Statement permits CompoundStatement, IfStatement, SwitchStatement, CaseStatement, DefaultStatement, WhileStatement, ForStatement, ReturnStatement, BreakStatement, ContinueStatement, ExpressionStatement, VariableDeclarationStatement {
}
