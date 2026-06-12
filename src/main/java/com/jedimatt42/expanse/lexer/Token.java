package com.jedimatt42.expanse.lexer;

public record Token(TokenType type, String lexeme, int offset, SourceFile source) {
}
