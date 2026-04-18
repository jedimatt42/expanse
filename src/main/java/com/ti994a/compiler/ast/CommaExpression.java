package com.ti994a.compiler.ast;

import java.util.List;

public record CommaExpression(List<Expression> expressions) implements Expression {
}
