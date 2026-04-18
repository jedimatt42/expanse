package com.ti994a.compiler.ast;

public record IndexExpression(Expression target, Expression index) implements Expression {
}
