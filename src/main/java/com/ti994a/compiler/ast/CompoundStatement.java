package com.ti994a.compiler.ast;

import java.util.List;

public record CompoundStatement(List<Statement> statements) implements Statement {
}
