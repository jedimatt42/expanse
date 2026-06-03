package com.jedimatt42.expanse.ast;

public sealed interface ExternalDeclaration permits AggregateDefinition, EnumDefinition, FunctionDeclaration, FunctionDefinition, GlobalVariableDeclaration, TypedefDeclaration {
}
