package com.jedimatt42.expanse.ast;

import java.util.List;

public record Declarator(String name, int pointerDepth, List<Integer> arrayLengths) {
}
