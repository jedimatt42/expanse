package com.jedimatt42.expanse.lexer;

import com.jedimatt42.expanse.diagnostic.SourceLocation;

public final class LexerException extends RuntimeException {
    private final SourceLocation location;
    private final String detail;

    public LexerException(String message) {
        super(message);
        this.location = null;
        this.detail = message;
    }

    public LexerException(SourceLocation location, String message) {
        super(message);
        this.location = location;
        this.detail = message;
    }

    public SourceLocation location() {
        return location;
    }

    public String detail() {
        return detail;
    }

    public String formattedMessage() {
        return location == null ? detail : location.format(detail);
    }
}
