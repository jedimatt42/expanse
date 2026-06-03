package com.jedimatt42.expanse.ast;

import java.util.List;

public record VariableDeclaration(TypeName type, List<InitDeclarator> declarators) {
}
