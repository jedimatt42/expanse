package com.jedimatt42.expanse.ast;

import java.util.List;

public record FunctionDefinition(
    TypeName returnType,
    String name,
    int pointerDepth,
    List<Parameter> parameters,
    CompoundStatement body
) implements ExternalDeclaration {
}
