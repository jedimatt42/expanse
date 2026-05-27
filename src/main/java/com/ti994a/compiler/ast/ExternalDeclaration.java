package com.ti994a.compiler.ast;

public sealed interface ExternalDeclaration permits AggregateDefinition, EnumDefinition, FunctionDeclaration, FunctionDefinition, GlobalVariableDeclaration, TypedefDeclaration {
}
