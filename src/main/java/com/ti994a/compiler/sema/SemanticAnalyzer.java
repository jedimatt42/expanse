package com.ti994a.compiler.sema;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ir.ModuleIr;

public final class SemanticAnalyzer {
    public ModuleIr analyze(TranslationUnit translationUnit) {
        return new ModuleIr(translationUnit.declarations().size());
    }
}
