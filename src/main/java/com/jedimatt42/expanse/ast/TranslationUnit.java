package com.jedimatt42.expanse.ast;

import java.util.List;

public record TranslationUnit(List<ExternalDeclaration> declarations, SourceMap sourceMap) {
    public TranslationUnit(List<ExternalDeclaration> declarations) {
        this(declarations, SourceMap.empty());
    }
}
