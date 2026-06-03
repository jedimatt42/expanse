package com.jedimatt42.expanse.ast;

public enum AggregateKind {
    STRUCT,
    UNION;

    public String keyword() {
        return switch (this) {
            case STRUCT -> "struct";
            case UNION -> "union";
        };
    }
}
