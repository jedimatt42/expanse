package com.jedimatt42.expanse.ast;

import java.util.List;

public record CompoundStatement(List<Statement> statements) implements Statement {
}
