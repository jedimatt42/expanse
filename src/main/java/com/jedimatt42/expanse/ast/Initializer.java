package com.jedimatt42.expanse.ast;

public sealed interface Initializer
    permits ExpressionInitializer, InitializerList, PatternInitializer {}
