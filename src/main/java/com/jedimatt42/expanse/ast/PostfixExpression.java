package com.jedimatt42.expanse.ast;

public record PostfixExpression(Expression operand, String operator) implements Expression {
}
