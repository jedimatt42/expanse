package com.jedimatt42.expanse.ast;

public record MemberAccessExpression(Expression target, String member) implements Expression {
}
