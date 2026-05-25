package com.ti994a.compiler.ast;

public record MemberAccessExpression(Expression target, String member) implements Expression {
}
