package com.jedimatt42.expanse.lsp;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;

public final class LanguageServerMain {
    public int run(InputStream input, OutputStream output, PrintStream error) {
        try {
            new LspServer(input, output, error, new ExpanseLanguageService()).run();
            return 0;
        } catch (Exception exception) {
            error.println("language server error: " + exception.getMessage());
            return 1;
        }
    }
}
