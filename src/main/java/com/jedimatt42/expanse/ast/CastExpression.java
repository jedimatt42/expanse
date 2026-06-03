package com.jedimatt42.expanse.ast;

public record CastExpression(TypeName targetType, Expression expression) implements Expression {
}
