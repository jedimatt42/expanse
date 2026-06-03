package com.jedimatt42.expanse.ast;

import java.util.List;

public record InitializerList(List<Initializer> initializers) implements Initializer {
}
