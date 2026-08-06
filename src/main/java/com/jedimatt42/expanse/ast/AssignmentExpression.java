package com.jedimatt42.expanse.ast;

public record AssignmentExpression(Expression target, String operator, Expression value)
    implements Expression {}
