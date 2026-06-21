package com.jedimatt42.expanse.lexer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class LexerTest {
    private final Lexer lexer = new Lexer();

    @Test
    void tokenizesKeywordsIdentifiersAndSymbols() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", "int main(char* args) { return 0; }"));

        assertToken(tokens.get(0), TokenType.KEYWORD, "int", 0);
        assertToken(tokens.get(1), TokenType.IDENTIFIER, "main", 4);
        assertToken(tokens.get(2), TokenType.SYMBOL, "(", 8);
        assertToken(tokens.get(3), TokenType.KEYWORD, "char", 9);
        assertToken(tokens.get(4), TokenType.SYMBOL, "*", 13);
        assertToken(tokens.get(5), TokenType.IDENTIFIER, "args", 15);
        assertToken(tokens.get(6), TokenType.SYMBOL, ")", 19);
        assertToken(tokens.get(7), TokenType.SYMBOL, "{", 21);
        assertToken(tokens.get(8), TokenType.KEYWORD, "return", 23);
        assertToken(tokens.get(9), TokenType.INTEGER, "0", 30);
        assertToken(tokens.get(10), TokenType.SYMBOL, ";", 31);
        assertToken(tokens.get(11), TokenType.SYMBOL, "}", 33);
        assertToken(tokens.get(12), TokenType.EOF, "", 34);
    }

    @Test
    void tokenizesCommentsHexStringsCharsAndOperators() {
        String source = "// line\n0x2A += '\\n'; /* block */ \"ok\\t\" && false";

        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", source));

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
            () -> lexer.tokenize(new SourceFile("sample.xfc", "/* unterminated"))
        );

        assertEquals("sample.xfc:1:1: unterminated block comment\n/* unterminated\n^", exception.formattedMessage());
    }

    @Test
    void rejectsBadHexLiteral() {
        LexerException exception = assertThrows(
            LexerException.class,
            () -> lexer.tokenize(new SourceFile("sample.xfc", "0x"))
        );

        assertEquals("sample.xfc:1:1: hex literal requires at least one hex digit\n0x\n^", exception.formattedMessage());
    }

    @Test
    void rejectsMultiCharacterCharLiteral() {
        LexerException exception = assertThrows(
            LexerException.class,
            () -> lexer.tokenize(new SourceFile("sample.xfc", "'ab'"))
        );

        assertEquals("sample.xfc:1:1: character literal may contain only one character\n'ab'\n^", exception.formattedMessage());
    }

    @Test
    void tokenizesIncrementDecrementSymbols() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", "x++ y--"));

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

        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", source));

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

        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", source));

        assertEquals(List.of("switch", "(", "x", ")", "{", "case", "1", ":", "default", ":", "break", ";", "}", ""),
            tokens.stream().map(Token::lexeme).toList());
    }

    @Test
    void tokenizesTypedefKeyword() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", "typedef int word_t;"));

        assertToken(tokens.get(0), TokenType.KEYWORD, "typedef", 0);
        assertToken(tokens.get(1), TokenType.KEYWORD, "int", 8);
        assertToken(tokens.get(2), TokenType.IDENTIFIER, "word_t", 12);
    }

    @Test
    void tokenizesEnumKeyword() {
        List<Token> tokens = lexer.tokenize(new SourceFile("sample.xfc", "enum Color { RED, GREEN, BLUE };"));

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
            () -> lexer.tokenize(new SourceFile("sample.xfc", "\"bad\\x\""))
        );

        assertEquals("sample.xfc:1:6: unsupported escape sequence '\\x'\n\"bad\\x\"\n     ^", exception.formattedMessage());
    }

    private static void assertToken(Token token, TokenType type, String lexeme, int offset) {
        assertEquals(type, token.type());
        assertEquals(lexeme, token.lexeme());
        assertEquals(offset, token.offset());
    }
}
