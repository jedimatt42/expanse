package com.jedimatt42.expanse.api;

import java.util.List;

public record ApiSymbol(
    String name,
    int ordinal,
    String returnType,
    List<String> parameterTypes,
    boolean unsupported
) {
    public ApiSymbol(String name, int ordinal) {
        this(name, ordinal, "int", List.of(), false);
    }

    public String describeSignature() {
        StringBuilder sb = new StringBuilder();
        sb.append(returnType).append(" ").append(name).append("(");
        for (int i = 0; i < parameterTypes.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(parameterTypes.get(i));
        }
        sb.append(")");
        return sb.toString();
    }
}
