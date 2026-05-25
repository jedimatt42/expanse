package com.ti994a.compiler.ast;

public record SwitchStatement(Expression expression, Statement body) implements Statement {
}
