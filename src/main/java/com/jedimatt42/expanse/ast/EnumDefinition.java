package com.jedimatt42.expanse.ast;

import java.util.List;

public record EnumDefinition(String name, List<EnumConstant> constants)
    implements ExternalDeclaration {}
