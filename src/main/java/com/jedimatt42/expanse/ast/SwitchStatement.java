package com.jedimatt42.expanse.ast;

public record SwitchStatement(Expression expression, Statement body) implements Statement {
}
