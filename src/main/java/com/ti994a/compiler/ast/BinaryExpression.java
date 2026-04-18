package com.ti994a.compiler.ast;

public record BinaryExpression(Expression left, String operator, Expression right) implements Expression {
}
