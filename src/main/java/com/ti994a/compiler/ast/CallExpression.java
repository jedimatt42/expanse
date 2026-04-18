package com.ti994a.compiler.ast;

import java.util.List;

public record CallExpression(Expression callee, List<Expression> arguments) implements Expression {
}
