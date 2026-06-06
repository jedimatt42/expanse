package com.jedimatt42.expanse.ast;

import java.util.List;

public record TypeName(String name, AggregateKind aggregateKind, TypeName handleTarget, int pointerDepth, List<Integer> arrayLengths, TypeName funcptrReturnType, List<TypeName> funcptrParamTypes) {
    public TypeName(String name, AggregateKind aggregateKind, TypeName handleTarget, int pointerDepth, List<Integer> arrayLengths) {
        this(name, aggregateKind, handleTarget, pointerDepth, arrayLengths, null, List.of());
    }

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

    public static TypeName scalar(String name) {
        return new TypeName(name, null, null, 0, List.of());
    }

    public static TypeName funcptr(TypeName returnType, List<TypeName> paramTypes) {
        return new TypeName("funcptr", null, null, 0, List.of(), returnType, paramTypes);
    }

    public boolean isAggregate() {
        return aggregateKind != null;
    }

    public boolean isHandle() {
        return name.equals("handle") && aggregateKind == null;
    }

    public boolean isFuncPtr() {
        return name.equals("funcptr") && aggregateKind == null;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < pointerDepth; i++) {
            sb.append("*");
        }

        if (funcptrReturnType != null) {
            sb.append("funcptr<");
            sb.append(funcptrReturnType.describe());
            sb.append("(");
            for (int i = 0; i < funcptrParamTypes.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(funcptrParamTypes.get(i).describe());
            }
            sb.append(")>");
        } else if (handleTarget != null) {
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

        for (int length : arrayLengths) {
            sb.append("[");
            sb.append(length);
            sb.append("]");
        }

        return sb.toString();
    }
}
