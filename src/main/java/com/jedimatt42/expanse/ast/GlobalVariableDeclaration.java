package com.jedimatt42.expanse.ast;

public record GlobalVariableDeclaration(VariableDeclaration declaration)
    implements ExternalDeclaration {}
