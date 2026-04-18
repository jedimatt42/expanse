package com.ti994a.compiler.ast;

public record AssignmentExpression(Expression target, String operator, Expression value) implements Expression {
}
