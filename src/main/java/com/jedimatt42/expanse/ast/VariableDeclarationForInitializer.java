package com.jedimatt42.expanse.ast;

public record VariableDeclarationForInitializer(VariableDeclaration declaration)
    implements ForInitializer {}
