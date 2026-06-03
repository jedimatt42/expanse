package com.jedimatt42.expanse;

import com.jedimatt42.expanse.cli.CompilerCli;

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
