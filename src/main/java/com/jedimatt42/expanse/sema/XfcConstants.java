package com.jedimatt42.expanse.sema;

import com.jedimatt42.expanse.cli.Version;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compiler-provided XFC_* constants. */
public final class XfcConstants {
  public static final String CONST_VERSION = "XFC_VERSION";
  public static final String CONST_VERSION_MAJOR = "XFC_VERSION_MAJOR";
  public static final String CONST_VERSION_MINOR = "XFC_VERSION_MINOR";
  public static final String CONST_VERSION_PATCH = "XFC_VERSION_PATCH";
  public static final String CONST_COMPILE_DATE = "XFC_COMPILE_DATE";
  public static final String CONST_COMPILE_TIME = "XFC_COMPILE_TIME";
  public static final String CONST_BUILD_DATE = "XFC_BUILD_DATE";
  public static final String CONST_FILE = "XFC_FILE";
  public static final String CONST_LINE = "XFC_LINE";
  public static final String CONST_FUNCTION = "XFC_FUNCTION";

  public static final List<String> ALL_NAMES =
      List.of(
          CONST_VERSION,
          CONST_VERSION_MAJOR,
          CONST_VERSION_MINOR,
          CONST_VERSION_PATCH,
          CONST_COMPILE_DATE,
          CONST_COMPILE_TIME,
          CONST_BUILD_DATE,
          CONST_FILE,
          CONST_LINE,
          CONST_FUNCTION);

  private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
  private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

  public record CompileInfo(
      String version,
      int major,
      int minor,
      int patch,
      String compileDate,
      String compileTime,
      String buildDate) {
    public static CompileInfo now() {
      return now(Clock.systemDefaultZone());
    }

    public static CompileInfo now(Clock clock) {
      LocalDateTime timestamp = LocalDateTime.now(clock);
      String version = Version.VERSION;
      int[] parts = parseVersion(version);
      return new CompileInfo(
          version,
          parts[0],
          parts[1],
          parts[2],
          timestamp.toLocalDate().format(DATE_FORMAT),
          timestamp.toLocalTime().format(TIME_FORMAT),
          Version.BUILD_DATE);
    }
  }

  private static int[] parseVersion(String version) {
    int[] parts = new int[3];
    if (version == null || version.isBlank()) {
      return parts;
    }
    String core = version.split("[-+]", 2)[0];
    String[] pieces = core.split("\\.");
    for (int i = 0; i < parts.length && i < pieces.length; i++) {
      try {
        parts[i] = Integer.parseInt(pieces[i]);
      } catch (NumberFormatException ignored) {
        parts[i] = 0;
      }
    }
    return parts;
  }

  public static Map<String, Integer> integerConstants(CompileInfo info) {
    Map<String, Integer> constants = new LinkedHashMap<>();
    constants.put(CONST_VERSION_MAJOR, info.major());
    constants.put(CONST_VERSION_MINOR, info.minor());
    constants.put(CONST_VERSION_PATCH, info.patch());
    return constants;
  }

  public static boolean isBuiltinName(String name) {
    return ALL_NAMES.contains(name);
  }

  public static boolean isIntegerConstant(String name) {
    return switch (name) {
      case CONST_VERSION_MAJOR, CONST_VERSION_MINOR, CONST_VERSION_PATCH, CONST_LINE -> true;
      default -> false;
    };
  }

  public static boolean isStringConstant(String name) {
    return switch (name) {
      case CONST_VERSION,
              CONST_COMPILE_DATE,
              CONST_COMPILE_TIME,
              CONST_BUILD_DATE,
              CONST_FILE,
              CONST_FUNCTION ->
          true;
      default -> false;
    };
  }

  public static Integer resolveInteger(String name, CompileInfo info, SourceLocation location) {
    return switch (name) {
      case CONST_VERSION_MAJOR -> info.major();
      case CONST_VERSION_MINOR -> info.minor();
      case CONST_VERSION_PATCH -> info.patch();
      case CONST_LINE -> location == null ? null : location.line();
      default -> null;
    };
  }

  public static String resolveString(
      String name, CompileInfo info, SourceLocation location, String currentFunction) {
    return switch (name) {
      case CONST_VERSION -> info.version();
      case CONST_COMPILE_DATE -> info.compileDate();
      case CONST_COMPILE_TIME -> info.compileTime();
      case CONST_BUILD_DATE -> info.buildDate();
      case CONST_FILE -> location == null ? null : location.source().name();
      case CONST_FUNCTION -> currentFunction;
      default -> null;
    };
  }

  public static String toLiteralLexeme(String value) {
    StringBuilder builder = new StringBuilder(value.length() + 2);
    builder.append('"');
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      switch (c) {
        case '\\' -> builder.append("\\\\");
        case '"' -> builder.append("\\\"");
        case '\n' -> builder.append("\\n");
        case '\r' -> builder.append("\\r");
        case '\t' -> builder.append("\\t");
        case '\0' -> builder.append("\\0");
        default -> builder.append(c);
      }
    }
    builder.append('"');
    return builder.toString();
  }

  private XfcConstants() {}
}
