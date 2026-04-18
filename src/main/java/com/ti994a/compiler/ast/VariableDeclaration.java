package com.ti994a.compiler.ast;

import java.util.List;

public record VariableDeclaration(TypeName type, List<InitDeclarator> declarators, boolean isExtern) {
}
