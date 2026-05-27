package com.ti994a.compiler.ast;

import java.util.List;

public record EnumDefinition(String name, List<EnumConstant> constants) implements ExternalDeclaration {
}
