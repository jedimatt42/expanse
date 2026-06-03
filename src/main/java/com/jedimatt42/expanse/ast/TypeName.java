package com.jedimatt42.expanse.ast;

import java.util.List;

public record TypeName(String name, AggregateKind aggregateKind, TypeName handleTarget, int pointerDepth, List<Integer> arrayLengths) {
    public TypeName(String name) {
        this(name, null, null, 0, List.of());
    }

    public static TypeName aggregate(AggregateKind kind, String name) {
        return new TypeName(name, kind, null, 0, List.of());
    }

    public static TypeName handle() {
        return new TypeName("handle", null, null, 0, List.of());
    }

    public static TypeName handle(TypeName target) {
        return new TypeName("handle", null, target, 0, List.of());
    }

    public boolean isAggregate() {
        return aggregateKind != null;
    }

    public boolean isHandle() {
        return name.equals("handle") && aggregateKind == null;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();

        // Add pointer depth
        for (int i = 0; i < pointerDepth; i++) {
            sb.append("*");
        }

        if (handleTarget != null) {
            sb.append("handle<");
            sb.append(handleTarget.describe());
            sb.append(">");
        } else if (aggregateKind != null) {
            sb.append(aggregateKind.keyword());
            sb.append(" ");
            sb.append(name);
        } else {
            sb.append(name);
        }

        // Add array lengths
        for (int length : arrayLengths) {
            sb.append("[");
            sb.append(length);
            sb.append("]");
        }

        return sb.toString();
    }
}
