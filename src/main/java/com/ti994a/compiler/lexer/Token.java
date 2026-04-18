package com.ti994a.compiler.lexer;

public record Token(TokenType type, String lexeme, int offset) {
}
