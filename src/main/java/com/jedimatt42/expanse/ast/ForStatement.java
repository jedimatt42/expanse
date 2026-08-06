package com.jedimatt42.expanse.ast;

public record ForStatement(
    ForInitializer initializer, Expression condition, Expression update, Statement body)
    implements Statement {}
