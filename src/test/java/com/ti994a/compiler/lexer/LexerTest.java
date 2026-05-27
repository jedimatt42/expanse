package com.ti994a.compiler.lexer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class LexerTest {
    private final Lexer lexer = new Lexer();

    @Test
    void tokenizesKeywordsIdentifiersAndSymbols() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", "extern int main(char* args) { return 0; }"));

        assertToken(tokens.get(0), TokenType.KEYWORD, "extern", 0);
        assertToken(tokens.get(1), TokenType.KEYWORD, "int", 7);
        assertToken(tokens.get(2), TokenType.IDENTIFIER, "main", 11);
        assertToken(tokens.get(3), TokenType.SYMBOL, "(", 15);
        assertToken(tokens.get(4), TokenType.KEYWORD, "char", 16);
        assertToken(tokens.get(5), TokenType.SYMBOL, "*", 20);
        assertToken(tokens.get(6), TokenType.IDENTIFIER, "args", 22);
        assertToken(tokens.get(7), TokenType.SYMBOL, ")", 26);
        assertToken(tokens.get(8), TokenType.SYMBOL, "{", 28);
        assertToken(tokens.get(9), TokenType.KEYWORD, "return", 30);
        assertToken(tokens.get(10), TokenType.INTEGER, "0", 37);
        assertToken(tokens.get(11), TokenType.SYMBOL, ";", 38);
        assertToken(tokens.get(12), TokenType.SYMBOL, "}", 40);
        assertToken(tokens.get(13), TokenType.EOF, "", 41);
    }

    @Test
    void tokenizesCommentsHexStringsCharsAndOperators() {
        String source = "// line\n0x2A += '\\n'; /* block */ \"ok\\t\" && false";

        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", source));

        assertToken(tokens.get(0), TokenType.INTEGER, "0x2A", 8);
        assertToken(tokens.get(1), TokenType.SYMBOL, "+=", 13);
        assertToken(tokens.get(2), TokenType.CHARACTER, "'\\n'", 16);
        assertToken(tokens.get(3), TokenType.SYMBOL, ";", 20);
        assertToken(tokens.get(4), TokenType.STRING, "\"ok\\t\"", 34);
        assertToken(tokens.get(5), TokenType.SYMBOL, "&&", 41);
        assertToken(tokens.get(6), TokenType.KEYWORD, "false", 44);
        assertToken(tokens.get(7), TokenType.EOF, "", source.length());
    }

    @Test
    void rejectsUnterminatedBlockComment() {
        LexerException exception = assertThrows(
            LexerException.class,
            () -> lexer.tokenize(new SourceFile("sample.fc", "/* unterminated"))
        );

        assertEquals("sample.fc:0: unterminated block comment", exception.getMessage());
    }

    @Test
    void rejectsBadHexLiteral() {
        LexerException exception = assertThrows(
            LexerException.class,
            () -> lexer.tokenize(new SourceFile("sample.fc", "0x"))
        );

        assertEquals("sample.fc:0: hex literal requires at least one hex digit", exception.getMessage());
    }

    @Test
    void rejectsMultiCharacterCharLiteral() {
        LexerException exception = assertThrows(
            LexerException.class,
            () -> lexer.tokenize(new SourceFile("sample.fc", "'ab'"))
        );

        assertEquals("sample.fc:0: character literal may contain only one character", exception.getMessage());
    }

    @Test
    void tokenizesIncrementDecrementSymbols() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", "x++ y--"));

        assertEquals(5, tokens.size());
        assertToken(tokens.get(0), TokenType.IDENTIFIER, "x", 0);
        assertToken(tokens.get(1), TokenType.SYMBOL, "++", 1);
        assertToken(tokens.get(2), TokenType.IDENTIFIER, "y", 4);
        assertToken(tokens.get(3), TokenType.SYMBOL, "--", 5);
        assertToken(tokens.get(4), TokenType.EOF, "", 7);
    }

    @Test
    void tokenizesAggregateKeywordsAndMemberAccessSymbols() {
        String source = "struct Node { int value; }; handle<struct Node> h; h->value = h.value; union Bits { char c; int i; };";

        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", source));

        assertEquals(List.of("struct", "Node", "{", "int", "value", ";", "}", ";"),
            tokens.subList(0, 8).stream().map(Token::lexeme).toList());
        assertEquals("handle", tokens.get(8).lexeme());
        assertEquals("<", tokens.get(9).lexeme());
        assertEquals("struct", tokens.get(10).lexeme());
        assertEquals(">", tokens.get(12).lexeme());
        assertEquals("->", tokens.get(16).lexeme());
        assertEquals(".", tokens.get(20).lexeme());
        assertEquals("union", tokens.get(23).lexeme());
    }

    @Test
    void tokenizesSwitchKeywordsAndCaseColon() {
        String source = "switch (x) { case 1: default: break; }";

        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", source));

        assertEquals(List.of("switch", "(", "x", ")", "{", "case", "1", ":", "default", ":", "break", ";", "}", ""),
            tokens.stream().map(Token::lexeme).toList());
    }

    @Test
    void tokenizesTypedefKeyword() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", "typedef int word_t;"));

        assertToken(tokens.get(0), TokenType.KEYWORD, "typedef", 0);
        assertToken(tokens.get(1), TokenType.KEYWORD, "int", 8);
        assertToken(tokens.get(2), TokenType.IDENTIFIER, "word_t", 12);
    }

    @Test
    void tokenizesEnumKeyword() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.fc", "enum Color { RED, GREEN, BLUE };"));

        assertToken(tokens.get(0), TokenType.KEYWORD, "enum", 0);
        assertToken(tokens.get(1), TokenType.IDENTIFIER, "Color", 5);
        assertToken(tokens.get(2), TokenType.SYMBOL, "{", 11);
        assertToken(tokens.get(3), TokenType.IDENTIFIER, "RED", 13);
        assertToken(tokens.get(8), TokenType.SYMBOL, "}", 30);
    }

    @Test
    void rejectsUnsupportedEscape() {
        LexerException exception = assertThrows(
            LexerException.class,
            () -> lexer.tokenize(new SourceFile("sample.fc", "\"bad\\x\""))
        );

        assertEquals("sample.fc:5: unsupported escape sequence '\\x'", exception.getMessage());
    }

    private static void assertToken(Token token, TokenType type, String lexeme, int offset) {
        assertEquals(type, token.type());
        assertEquals(lexeme, token.lexeme());
        assertEquals(offset, token.offset());
    }
}
