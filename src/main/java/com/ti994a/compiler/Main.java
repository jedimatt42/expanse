package com.ti994a.compiler;

import com.ti994a.compiler.cli.CompilerCli;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        int exitCode = new CompilerCli().run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }
}
