package com.jedimatt42.expanse.ast;

public record BinaryExpression(Expression left, String operator, Expression right)
    implements Expression {}
