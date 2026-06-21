package com.jedimatt42.expanse.sema;

import com.jedimatt42.expanse.diagnostic.SourceLocation;

public final class SemanticException extends RuntimeException {
    private final SourceLocation location;
    private final String detail;

    public SemanticException(String message) {
        super(message);
        this.location = null;
        this.detail = message;
    }

    public SemanticException(SourceLocation location, String message) {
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
