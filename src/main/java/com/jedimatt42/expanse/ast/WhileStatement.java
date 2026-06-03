package com.jedimatt42.expanse.ast;

public record WhileStatement(Expression condition, Statement body) implements Statement {
}
