package com.ti994a.compiler.ast;

public record ForStatement(ForInitializer initializer, Expression condition, Expression update, Statement body) implements Statement {
}
