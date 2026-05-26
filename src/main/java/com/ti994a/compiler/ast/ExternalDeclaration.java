package com.ti994a.compiler.ast;

public sealed interface ExternalDeclaration permits AggregateDefinition, FunctionDeclaration, FunctionDefinition, GlobalVariableDeclaration, TypedefDeclaration {
}
