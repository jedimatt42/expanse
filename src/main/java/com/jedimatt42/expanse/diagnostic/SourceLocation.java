package com.jedimatt42.expanse.diagnostic;

import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.lexer.Token;

public record SourceLocation(SourceFile source, int offset, int length) {
    public SourceLocation {
        int contentLength = source.content().length();
        offset = Math.max(0, Math.min(offset, contentLength));
        length = Math.max(1, length);
    }

    public static SourceLocation at(SourceFile source, int offset) {
        return new SourceLocation(source, offset, 1);
    }

    public static SourceLocation from(Token token) {
        return new SourceLocation(token.source(), token.offset(), Math.max(1, token.lexeme().length()));
    }

    public String format(String message) {
        return describe() + ": " + message + "\n" + sourceLine() + "\n" + pointerLine();
    }

    public String describe() {
        return source.name() + ":" + line() + ":" + column();
    }

    public int line() {
        int line = 1;
        String content = source.content();
        for (int i = 0; i < offset; i++) {
            if (content.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    public int column() {
        int column = 1;
        String content = source.content();
        for (int i = 0; i < offset; i++) {
            if (content.charAt(i) == '\n') {
                column = 1;
            } else {
                column++;
            }
        }
        return column;
    }

    public String sourceLine() {
        String content = source.content();
        int start = offset;
        while (start > 0 && content.charAt(start - 1) != '\n') {
            start--;
        }

        int end = offset;
        while (end < content.length() && content.charAt(end) != '\n' && content.charAt(end) != '\r') {
            end++;
        }
        return content.substring(start, end);
    }

    public String pointerLine() {
        String line = sourceLine();
        int zeroBasedColumn = Math.max(0, column() - 1);
        StringBuilder pointer = new StringBuilder();
        for (int i = 0; i < zeroBasedColumn && i < line.length(); i++) {
            pointer.append(line.charAt(i) == '\t' ? '\t' : ' ');
        }
        if (zeroBasedColumn > line.length()) {
            pointer.append(" ".repeat(zeroBasedColumn - line.length()));
        }

        int visibleLength = Math.min(length, Math.max(1, line.length() - zeroBasedColumn));
        pointer.append("^".repeat(visibleLength));
        return pointer.toString();
    }
}
