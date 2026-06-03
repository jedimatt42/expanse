package com.jedimatt42.expanse.ast;

import java.util.List;

public record FunctionDeclaration(
    TypeName returnType,
    String name,
    int pointerDepth,
    List<Parameter> parameters
) implements ExternalDeclaration {
}
