package com.jedimatt42.expanse.cli;

import java.io.InputStream;
import java.util.Properties;

public final class Version {
    public static final String VERSION;
    public static final String BUILD_DATE;
    public static final String URL = "jedimatt42.com";

    private Version() {
    }

    static {
        String v = "unknown";
        String d = "unknown";
        try (InputStream in = Version.class.getResourceAsStream("/version.properties")) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                v = props.getProperty("version", "unknown");
                d = props.getProperty("build.date", "unknown");
            }
        } catch (Exception ignored) {
        }
        VERSION = v;
        BUILD_DATE = d;
    }

    public static void printBanner() {
        System.out.println(BANNER);
    }

    public static void printVersion() {
        System.out.println("Expanse v" + VERSION + " (" + BUILD_DATE + ")");
        System.out.println(URL);
    }

    private static final String BANNER = String.format("""
   ███████ ██   ██ ██████   █████  ███    ██ ███████ ███████    v%s
   ██       ██ ██  ██   ██ ██   ██ ████   ██ ██      ██         %s
   █████     ███   ██████  ███████ ██ ██  ██ ███████ █████      %s
   ██       ██ ██  ██      ██   ██ ██  ██ ██      ██ ██  
   ███████ ██   ██ ██      ██   ██ ██   ████ ███████ ███████
   """, VERSION, BUILD_DATE, URL);
}
