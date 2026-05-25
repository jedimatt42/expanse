package com.ti994a.compiler.ast;

public record CaseStatement(Expression value, Statement statement) implements Statement {
}
