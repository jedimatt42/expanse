package com.jedimatt42.expanse.ast;

import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.util.IdentityHashMap;
import java.util.Map;

public final class SourceMap {
    private static final SourceMap EMPTY = new SourceMap(Map.of());

    private final IdentityHashMap<Object, SourceLocation> locations;

    public SourceMap(Map<Object, SourceLocation> locations) {
        this.locations = new IdentityHashMap<>(locations);
    }

    public static SourceMap empty() {
        return EMPTY;
    }

    public SourceLocation location(Object node) {
        return locations.get(node);
    }
}
