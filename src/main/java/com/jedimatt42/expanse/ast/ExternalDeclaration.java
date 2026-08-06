package com.jedimatt42.expanse.ast;

public sealed interface ExternalDeclaration
    permits AggregateDefinition,
        EnumDefinition,
        FunctionDefinition,
        GlobalVariableDeclaration,
        TypedefDeclaration {}
