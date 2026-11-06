package com.jedimatt42.expanse.api;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ApiRegistry {
  private static final String SIGNATURE_RESOURCE = "/fc_api_signatures.txt";

  private final Map<String, ApiSymbol> symbolsByName;

  public ApiRegistry() {
    this.symbolsByName = loadSymbols();
  }

  public List<ApiSymbol> symbols() {
    return List.copyOf(symbolsByName.values());
  }

  public ApiSymbol lookup(String name) {
    ApiSymbol symbol = symbolsByName.get(name);
    if (symbol == null) {
      throw new IllegalArgumentException("Unknown FC API symbol: " + name);
    }
    return symbol;
  }

  public boolean isKnown(String name) {
    return symbolsByName.containsKey(name);
  }

  private Map<String, ApiSymbol> loadSymbols() {
    InputStream inputStream = ApiRegistry.class.getResourceAsStream(SIGNATURE_RESOURCE);
    if (inputStream == null) {
      throw new IllegalStateException("Missing FC API resource " + SIGNATURE_RESOURCE);
    }

    Map<String, ApiSymbol> symbols = new LinkedHashMap<>();
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.US_ASCII))) {
      String line;
      while ((line = reader.readLine()) != null) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
          continue;
        }

        ApiSymbol symbol = parseSignatureLine(trimmed);
        symbols.put(symbol.name(), symbol);
      }
    } catch (IOException exception) {
      throw new IllegalStateException("Failed to load FC API signatures", exception);
    }
    return symbols;
  }

  private static ApiSymbol parseSignatureLine(String line) {
    String[] tokens = line.split("\\s+", 3);
    if (tokens.length < 3) {
      throw new IllegalStateException("Invalid FC API signature line: " + line);
    }

    int ordinal = Integer.parseInt(tokens[0]);
    String returnTypeOrFlag = tokens[1];
    String nameAndParams = tokens[2];

    if (returnTypeOrFlag.equals("UNSUPPORTED")) {
      // Format: <ordinal> UNSUPPORTED <return type> <name>(<params>)
      String declaration = nameAndParams;
      int parenOpen = declaration.indexOf('(');
      int split = parenOpen < 0 ? -1 : declaration.substring(0, parenOpen).trim().lastIndexOf(' ');
      if (split < 0) {
        throw new IllegalStateException("Invalid FC API signature line: " + line);
      }
      String name = declaration.substring(split + 1, parenOpen).trim();
      return new ApiSymbol(name, ordinal, "void", List.of(), true);
    }

    // The return type may itself contain whitespace (for example
    // "struct DeviceServiceRoutine*"). Re-join the type and declaration, then
    // treat the final word before '(' as the function name.
    String declaration = returnTypeOrFlag + " " + nameAndParams;
    int parenOpen = declaration.indexOf('(');
    if (parenOpen < 0) {
      throw new IllegalStateException("Invalid FC API signature (missing parentheses): " + line);
    }

    String prefix = declaration.substring(0, parenOpen).trim();
    int split = prefix.lastIndexOf(' ');
    if (split < 0) {
      throw new IllegalStateException("Invalid FC API signature (missing return type): " + line);
    }
    String returnType = prefix.substring(0, split).trim();
    String name = prefix.substring(split + 1).trim();
    String paramsPart = declaration.substring(parenOpen + 1, declaration.length() - 1);

    List<String> parameterTypes = new ArrayList<>();
    if (!paramsPart.isEmpty()) {
      for (String param : paramsPart.split(",")) {
        String trimmed = param.trim();
        if (!trimmed.isEmpty()) {
          parameterTypes.add(trimmed);
        }
      }
    }

    return new ApiSymbol(name, ordinal, returnType, List.copyOf(parameterTypes), false);
  }
}
