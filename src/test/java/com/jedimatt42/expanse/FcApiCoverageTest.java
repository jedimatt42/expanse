package com.jedimatt42.expanse;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Guards the promise that the example suite exercises every supported Force Command API at least
 * once. The API names come from the compiler's own signature table, so this check does not depend
 * on a sibling fcmd checkout.
 */
class FcApiCoverageTest {
  private static final Pattern SIGNATURE =
      Pattern.compile("^\\s*(\\d+)\\s+(?:UNSUPPORTED\\s+)?\\S+\\s+(\\w+)\\s*\\(");

  @Test
  void everySupportedFcApiIsReferencedByAnExample() throws IOException {
    Set<String> apiNames = loadApiNames(Path.of("src/main/resources/fc_api_signatures.txt"));
    String sources = loadExampleSources(Path.of("examples"));

    List<String> missing = new ArrayList<>();
    for (String name : apiNames) {
      if (!Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(sources).find()) {
        missing.add(name);
      }
    }

    assertTrue(
        missing.isEmpty(),
        "examples should reference every supported FC API; missing: " + String.join(", ", missing));
  }

  private static Set<String> loadApiNames(Path signatures) throws IOException {
    Set<String> names = new LinkedHashSet<>();
    for (String line : Files.readAllLines(signatures)) {
      String trimmed = line.trim();
      if (trimmed.isEmpty() || trimmed.startsWith("#")) {
        continue;
      }
      Matcher matcher = SIGNATURE.matcher(line);
      if (!matcher.find()) {
        continue;
      }
      int ordinal = Integer.parseInt(matcher.group(1));
      // Ordinal 1000 is a compiler backend test entry, not a Force Command API.
      if (ordinal == 1000 || line.contains("UNSUPPORTED")) {
        continue;
      }
      names.add(matcher.group(2));
    }
    return names;
  }

  private static String loadExampleSources(Path examples) throws IOException {
    StringBuilder text = new StringBuilder();
    try (Stream<Path> files = Files.walk(examples)) {
      for (Path path : files.filter(p -> p.toString().endsWith(".xfc")).sorted().toList()) {
        text.append(Files.readString(path)).append('\n');
      }
    }
    return text.toString();
  }
}
