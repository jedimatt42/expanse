package com.jedimatt42.expanse.ast;

import java.util.List;

public record TypedefDeclaration(TypeName type, String name, AggregateDefinition aggregateDefinition) implements ExternalDeclaration {
    public TypedefDeclaration(TypeName type, String name) {
        this(type, name, null);
    }
}