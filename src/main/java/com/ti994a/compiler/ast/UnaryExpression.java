package com.ti994a.compiler.ast;

public record UnaryExpression(String operator, Expression operand) implements Expression {
}
