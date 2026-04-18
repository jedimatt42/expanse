package com.ti994a.compiler.lexer;

import java.util.List;

public final class Lexer {
    public List<Token> tokenize(SourceFile sourceFile) {
        return List.of(new Token(TokenType.EOF, "", sourceFile.content().length()));
    }
}
