package com.ti994a.compiler.ast;

public record CastExpression(TypeName targetType, Expression expression) implements Expression {
}
