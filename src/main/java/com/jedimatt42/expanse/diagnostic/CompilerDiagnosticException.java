package com.jedimatt42.expanse.diagnostic;

public final class CompilerDiagnosticException extends RuntimeException {
    private final SourceLocation location;
    private final String detail;

    public CompilerDiagnosticException(SourceLocation location, String message) {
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
