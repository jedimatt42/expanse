package com.jedimatt42.expanse.ast;

public record IndexExpression(Expression target, Expression index) implements Expression {
}
