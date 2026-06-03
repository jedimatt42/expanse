package com.jedimatt42.expanse.ast;

public record CaseStatement(Expression value, Statement statement) implements Statement {
}
