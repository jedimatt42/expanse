package com.jedimatt42.expanse.ast;

import java.util.Arrays;

public record PatternInitializer(byte[] data) implements Initializer {
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PatternInitializer that)) return false;
        return Arrays.equals(data, that.data);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(data);
    }

    @Override
    public String toString() {
        return "PatternInitializer{data=" + Arrays.toString(data) + "}";
    }
}
