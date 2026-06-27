package com.jedimatt42.expanse.lexer;

import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.jedimatt42.expanse.lexer.TokenType.CHARACTER;
import static com.jedimatt42.expanse.lexer.TokenType.EOF;
import static com.jedimatt42.expanse.lexer.TokenType.FLOAT;
import static com.jedimatt42.expanse.lexer.TokenType.IDENTIFIER;
import static com.jedimatt42.expanse.lexer.TokenType.INTEGER;
import static com.jedimatt42.expanse.lexer.TokenType.KEYWORD;
import static com.jedimatt42.expanse.lexer.TokenType.STRING;
import static com.jedimatt42.expanse.lexer.TokenType.SYMBOL;

public final class Lexer {
    private static final Set<String> KEYWORDS = Set.of(
        "int",
        "char",
        "bool",
        "void",
        "double",
        "struct",
        "union",
        "enum",
        "if",
        "else",
        "switch",
        "case",
        "default",
        "while",
        "for",
        "return",
        "break",
        "continue",
        "true",
        "false",
        "handle",
        "funcptr",
        "typedef",
        "sizeof",
        "pattern"
    );

    private static final Set<String> THREE_CHAR_SYMBOLS = Set.of(
        "<<=",
        ">>="
    );

    private static final Set<String> TWO_CHAR_SYMBOLS = Set.of(
        "==",
        "!=",
        "<=",
        ">=",
        "+=",
        "-=",
        "*=",
        "/=",
        "%=",
        "&=",
        "|=",
        "^=",
        "&&",
        "||",
        "++",
        "--",
        "->",
        "<<",
        ">>"
    );

    private static final Set<Character> ONE_CHAR_SYMBOLS = Set.of(
        '(', ')', '{', '}', '[', ']', ',', ';',
        ':', '=', '+', '-', '*', '/', '%', '!', '&', '|', '^', '<', '>', '.', '~', '@'
    );

    public List<Token> tokenize(SourceFile sourceFile) {
        String content = sourceFile.content();
        List<Token> tokens = new ArrayList<>();
        int offset = 0;

        while (offset < content.length()) {
            char c = content.charAt(offset);

            if (Character.isWhitespace(c)) {
                offset++;
                continue;
            }

            if (c == '/' && offset + 1 < content.length()) {
                char next = content.charAt(offset + 1);
                if (next == '/') {
                    offset = skipLineComment(content, offset + 2);
                    continue;
                }
                if (next == '*') {
                    offset = skipBlockComment(sourceFile, content, offset);
                    continue;
                }
            }

            if (isIdentifierStart(c)) {
                int start = offset;
                offset++;
                while (offset < content.length() && isIdentifierPart(content.charAt(offset))) {
                    offset++;
                }
                String lexeme = content.substring(start, offset);
                tokens.add(new Token(KEYWORDS.contains(lexeme) ? KEYWORD : IDENTIFIER, lexeme, start, sourceFile));
                continue;
            }

            if (Character.isDigit(c)) {
                int start = offset;
                Token token = scanNumber(sourceFile, content, offset);
                tokens.add(token);
                offset = start + token.lexeme().length();
                continue;
            }

            if (c == '"') {
                int start = offset;
                offset = scanQuotedLiteral(sourceFile, content, offset, '"');
                tokens.add(new Token(STRING, content.substring(start, offset), start, sourceFile));
                continue;
            }

            if (c == '\'') {
                int start = offset;
                offset = scanQuotedLiteral(sourceFile, content, offset, '\'');
                tokens.add(new Token(CHARACTER, content.substring(start, offset), start, sourceFile));
                continue;
            }

            String threeChar = tryThreeCharSymbol(content, offset);
            if (threeChar != null) {
                tokens.add(new Token(SYMBOL, threeChar, offset, sourceFile));
                offset += 3;
                continue;
            }

            String twoChar = tryTwoCharSymbol(content, offset);
            if (twoChar != null) {
                tokens.add(new Token(SYMBOL, twoChar, offset, sourceFile));
                offset += 2;
                continue;
            }

            if (ONE_CHAR_SYMBOLS.contains(c)) {
                tokens.add(new Token(SYMBOL, String.valueOf(c), offset, sourceFile));
                offset++;
                continue;
            }

            throw error(sourceFile, offset, "unexpected character '" + c + "'");
        }

        tokens.add(new Token(EOF, "", content.length(), sourceFile));
        return List.copyOf(tokens);
    }

    private static int skipLineComment(String content, int offset) {
        while (offset < content.length() && content.charAt(offset) != '\n') {
            offset++;
        }
        return offset;
    }

    private static int skipBlockComment(SourceFile sourceFile, String content, int offset) {
        int cursor = offset + 2;
        while (cursor + 1 < content.length()) {
            if (content.charAt(cursor) == '*' && content.charAt(cursor + 1) == '/') {
                return cursor + 2;
            }
            cursor++;
        }
        throw error(sourceFile, offset, "unterminated block comment");
    }

    private static Token scanNumber(SourceFile sourceFile, String content, int offset) {
        if (content.charAt(offset) == '0' && offset + 1 < content.length()) {
            char next = content.charAt(offset + 1);
            if (next == 'x' || next == 'X') {
                int cursor = offset + 2;
                if (cursor >= content.length() || !isHexDigit(content.charAt(cursor))) {
                    throw error(sourceFile, offset, "hex literal requires at least one hex digit");
                }
                while (cursor < content.length() && isHexDigit(content.charAt(cursor))) {
                    cursor++;
                }
                return new Token(INTEGER, content.substring(offset, cursor), offset, sourceFile);
            }
        }

        int cursor = offset + 1;
        while (cursor < content.length() && Character.isDigit(content.charAt(cursor))) {
            cursor++;
        }

        if (cursor < content.length() && content.charAt(cursor) == '.') {
            cursor++;
            while (cursor < content.length() && Character.isDigit(content.charAt(cursor))) {
                cursor++;
            }
            return new Token(FLOAT, content.substring(offset, cursor), offset, sourceFile);
        }

        return new Token(INTEGER, content.substring(offset, cursor), offset, sourceFile);
    }

    private static int scanQuotedLiteral(SourceFile sourceFile, String content, int offset, char quote) {
        int cursor = offset + 1;
        int characterUnits = 0;

        while (cursor < content.length()) {
            char c = content.charAt(cursor);
            if (c == '\n' || c == '\r') {
                throw error(sourceFile, offset, "unterminated literal");
            }
            if (c == quote) {
                if (quote == '\'' && characterUnits == 0) {
                    throw error(sourceFile, offset, "empty character literal");
                }
                return cursor + 1;
            }
            if (c == '\\') {
                characterUnits++;
                if (quote == '\'' && characterUnits > 1) {
                    throw error(sourceFile, offset, "character literal may contain only one character");
                }
                cursor = scanEscape(sourceFile, content, cursor, offset);
                continue;
            }
            characterUnits++;
            if (quote == '\'' && characterUnits > 1) {
                throw error(sourceFile, offset, "character literal may contain only one character");
            }
            cursor++;
        }

        throw error(sourceFile, offset, "unterminated literal");
    }

    private static int scanEscape(SourceFile sourceFile, String content, int cursor, int literalOffset) {
        int escapeIndex = cursor + 1;
        if (escapeIndex >= content.length()) {
            throw error(sourceFile, literalOffset, "unterminated escape sequence");
        }

        char escaped = content.charAt(escapeIndex);
        if (escaped == 'n' || escaped == 'r' || escaped == 't' || escaped == '\\' || escaped == '\'' || escaped == '0' || escaped == '"') {
            return escapeIndex + 1;
        }

        throw error(sourceFile, escapeIndex, "unsupported escape sequence '\\" + escaped + "'");
    }

    private static String tryThreeCharSymbol(String content, int offset) {
        if (offset + 2 >= content.length()) {
            return null;
        }

        String candidate = content.substring(offset, offset + 3);
        return THREE_CHAR_SYMBOLS.contains(candidate) ? candidate : null;
    }

    private static String tryTwoCharSymbol(String content, int offset) {
        if (offset + 1 >= content.length()) {
            return null;
        }

        String candidate = content.substring(offset, offset + 2);
        return TWO_CHAR_SYMBOLS.contains(candidate) ? candidate : null;
    }

    private static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static boolean isHexDigit(char c) {
        return (c >= '0' && c <= '9')
            || (c >= 'a' && c <= 'f')
            || (c >= 'A' && c <= 'F');
    }

    private static LexerException error(SourceFile sourceFile, int offset, String message) {
        return new LexerException(SourceLocation.at(sourceFile, offset), message);
    }
}
