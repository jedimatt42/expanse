package com.ti994a.compiler.ast;

import java.util.List;

public record FunctionDeclaration(
    TypeName returnType,
    String name,
    int pointerDepth,
    List<Parameter> parameters
) implements ExternalDeclaration {
}
