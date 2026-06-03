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
        if (symbol == null && name.startsWith("fc_")) {
            symbol = symbolsByName.get(name.substring(3));
        }
        if (symbol == null) {
            throw new IllegalArgumentException("Unknown FC API symbol: " + name);
        }
        return symbol;
    }

    public boolean isKnown(String name) {
        if (symbolsByName.containsKey(name)) {
            return true;
        }
        if (name.startsWith("fc_") && symbolsByName.containsKey(name.substring(3))) {
            return true;
        }
        return false;
    }

    private Map<String, ApiSymbol> loadSymbols() {
        InputStream inputStream = ApiRegistry.class.getResourceAsStream(SIGNATURE_RESOURCE);
        if (inputStream == null) {
            throw new IllegalStateException("Missing FC API resource " + SIGNATURE_RESOURCE);
        }

        Map<String, ApiSymbol> symbols = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.US_ASCII))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }

                ApiSymbol symbol = parseSignatureLine(trimmed);
                symbols.put(symbol.name(), symbol);
                symbols.put("fc_" + symbol.name(), symbol);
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
            return new ApiSymbol(nameAndParams, ordinal, "void", List.of(), true);
        }

        int parenOpen = nameAndParams.indexOf('(');
        if (parenOpen < 0) {
            throw new IllegalStateException("Invalid FC API signature (missing parentheses): " + line);
        }

        String name = nameAndParams.substring(0, parenOpen);
        String paramsPart = nameAndParams.substring(parenOpen + 1, nameAndParams.length() - 1);

        List<String> parameterTypes = new ArrayList<>();
        if (!paramsPart.isEmpty()) {
            for (String param : paramsPart.split(",")) {
                String trimmed = param.trim();
                if (!trimmed.isEmpty()) {
                    parameterTypes.add(trimmed);
                }
            }
        }

        return new ApiSymbol(name, ordinal, returnTypeOrFlag, List.copyOf(parameterTypes), false);
    }
}
