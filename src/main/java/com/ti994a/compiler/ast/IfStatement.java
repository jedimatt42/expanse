package com.ti994a.compiler.ast;

public record IfStatement(Expression condition, Statement thenBranch, Statement elseBranch) implements Statement {
}
