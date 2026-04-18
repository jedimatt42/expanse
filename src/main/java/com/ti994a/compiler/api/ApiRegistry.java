package com.ti994a.compiler.api;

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
    private static final String RESOURCE = "/fc_api.lst";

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

    private Map<String, ApiSymbol> loadSymbols() {
        InputStream inputStream = ApiRegistry.class.getResourceAsStream(RESOURCE);
        if (inputStream == null) {
            throw new IllegalStateException("Missing FC API resource " + RESOURCE);
        }

        Map<String, ApiSymbol> symbols = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.US_ASCII))) {
            String line;
            int ordinal = 0;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }

                String[] names = trimmed.split("\\s+");
                ApiSymbol primary = new ApiSymbol(names[0], ordinal);
                for (String name : names) {
                    symbols.put(name, primary);
                    symbols.put("fc_" + name, primary);
                }
                ordinal++;
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load FC API symbols", exception);
        }
        return symbols;
    }
}
