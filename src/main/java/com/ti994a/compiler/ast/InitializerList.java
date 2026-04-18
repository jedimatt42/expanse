package com.ti994a.compiler.ast;

import java.util.List;

public record InitializerList(List<Initializer> initializers) implements Initializer {
}
