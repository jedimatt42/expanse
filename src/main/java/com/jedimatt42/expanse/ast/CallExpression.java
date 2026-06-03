package com.jedimatt42.expanse.ast;

import java.util.List;

public record CallExpression(Expression callee, List<Expression> arguments) implements Expression {
}
