package com.jedimatt42.expanse.ast;

import java.util.List;

public record FunctionDefinition(
    TypeName returnType,
    String name,
    int pointerDepth,
    List<Parameter> parameters,
    Integer bankId,
    CompoundStatement body
) implements ExternalDeclaration {
}
