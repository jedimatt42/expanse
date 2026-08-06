package com.jedimatt42.expanse.ast;

public sealed interface Statement
    permits CompoundStatement,
        IfStatement,
        SwitchStatement,
        CaseStatement,
        DefaultStatement,
        WhileStatement,
        ForStatement,
        ReturnStatement,
        BreakStatement,
        ContinueStatement,
        ExpressionStatement,
        VariableDeclarationStatement {}
