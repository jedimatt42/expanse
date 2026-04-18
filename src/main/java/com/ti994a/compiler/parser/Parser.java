package com.ti994a.compiler.parser;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.lexer.Token;
import java.util.List;

public final class Parser {
    public TranslationUnit parse(List<Token> tokens) {
        return new TranslationUnit(List.of());
    }
}
