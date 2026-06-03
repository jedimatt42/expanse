package com.jedimatt42.expanse.ast;

import java.util.List;

public record AggregateDefinition(
    AggregateKind kind,
    String name,
    List<AggregateMember> members
) implements ExternalDeclaration {
}
