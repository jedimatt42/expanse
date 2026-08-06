package com.jedimatt42.expanse.ast;

public record IfStatement(Expression condition, Statement thenBranch, Statement elseBranch)
    implements Statement {}
