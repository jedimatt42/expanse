package com.ti994a.compiler.ast;

public record TypeName(String name, AggregateKind aggregateKind, TypeName handleTarget) {
    public TypeName(String name) {
        this(name, null, null);
    }

    public static TypeName aggregate(AggregateKind kind, String name) {
        return new TypeName(name, kind, null);
    }

    public static TypeName handle() {
        return new TypeName("handle", null, null);
    }

    public static TypeName handle(TypeName target) {
        return new TypeName("handle", null, target);
    }

    public boolean isAggregate() {
        return aggregateKind != null;
    }

    public boolean isHandle() {
        return name.equals("handle") && aggregateKind == null;
    }

    public String describe() {
        if (handleTarget != null) {
            return "handle<" + handleTarget.describe() + ">";
        }
        if (aggregateKind != null) {
            return aggregateKind.keyword() + " " + name;
        }
        return name;
    }
}
