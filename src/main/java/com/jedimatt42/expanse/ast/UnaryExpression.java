package com.jedimatt42.expanse.ast;

public record UnaryExpression(String operator, Expression operand) implements Expression {
}
