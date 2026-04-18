package com.ti994a.compiler.ast;

public record WhileStatement(Expression condition, Statement body) implements Statement {
}
