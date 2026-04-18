package com.ti994a.compiler.ast;

import java.util.List;

public record Declarator(String name, int pointerDepth, List<Integer> arrayLengths) {
}
