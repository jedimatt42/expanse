package com.ti994a.compiler.ast;

public record PostfixExpression(Expression operand, String operator) implements Expression {
}
