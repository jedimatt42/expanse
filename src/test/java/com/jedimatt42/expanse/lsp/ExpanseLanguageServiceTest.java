package com.jedimatt42.expanse.lsp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.sema.XfcConstants;
import org.junit.jupiter.api.Test;

class ExpanseLanguageServiceTest {
  private final ExpanseLanguageService languageService = new ExpanseLanguageService();

  @Test
  void validSourceProducesNoDiagnostics() {
    var diagnostics =
        languageService.diagnostics(
            "file:///hello.xfc", "int main(char* args) { term_puts(\"hi\\n\"); return 0; }");

    assertTrue(diagnostics.isEmpty());
  }

  @Test
  void semanticErrorProducesDiagnosticRange() {
    var diagnostics =
        languageService.diagnostics(
            "file:///bad.xfc", "int main() {\n" + "    missing = 1;\n" + "    return 0;\n" + "}\n");

    assertEquals(1, diagnostics.size());
    ExpanseLanguageService.Diagnostic diagnostic = diagnostics.get(0);
    assertTrue(
        diagnostic.message().contains("undefined identifier 'missing'"), diagnostic.message());
    assertEquals(1, diagnostic.range().start().line());
    assertEquals(4, diagnostic.range().start().character());
    assertEquals(1, diagnostic.severity());
  }

  @Test
  void completionsIncludeLanguageAndApiSymbols() {
    var labels =
        languageService.completions().stream()
            .map(ExpanseLanguageService.CompletionItem::label)
            .toList();

    assertTrue(labels.contains("int"));
    assertTrue(labels.contains("return"));
    assertTrue(labels.contains("term_puts"));
    assertTrue(labels.contains("cru_set"));
    assertTrue(labels.contains("bank"));
    assertTrue(labels.contains("asm"));
  }

  @Test
  void hoverReportsApiSignature() {
    String source = "int main() { term_puts(\"hi\"); return 0; }";

    var hover = languageService.hover(source, 0, source.indexOf("term_puts") + 2);

    assertTrue(hover.isPresent());
    assertTrue(hover.get().contents().contains("term_puts"), hover.get().contents());
  }

  @Test
  void completionsAtReturnsLocalsInScope() {
    String source =
        "int global_var;\n"
            + "int my_function(int param) {\n"
            + "    int local_var;\n"
            + "    int result;\n"
            + "    return result;\n"
            + "}\n";

    var diagnostics = languageService.diagnostics("file:///test.xfc", source);
    assertTrue(diagnostics.isEmpty());

    var idx = languageService.currentIndex();
    assertTrue(idx.isPresent());

    var atPos = idx.get().completionsAt(new ExpanseLanguageService.Position(4, 10));
    var names = atPos.stream().map(SemanticIndex.Declaration::name).toList();

    // Check that function scope exists and contains 'param'
    var allLocals =
        idx.get().allDeclarations().stream()
            .filter(
                d ->
                    d.kind() == SemanticIndex.DeclarationKind.LOCAL
                        || d.kind() == SemanticIndex.DeclarationKind.PARAMETER)
            .map(SemanticIndex.Declaration::name)
            .toList();
    assertTrue(allLocals.contains("param"), "param should be in all declarations: " + allLocals);
    assertTrue(
        allLocals.contains("local_var"), "local_var should be in all declarations: " + allLocals);
    assertTrue(allLocals.contains("result"), "result should be in all declarations: " + allLocals);

    // Now check completionsAt includes them
    assertTrue(names.contains("global_var"), "completionsAt should include global_var: " + names);
    assertTrue(names.contains("my_function"), "completionsAt should include my_function: " + names);
    assertTrue(names.contains("param"), "completionsAt should include param: " + names);
    assertTrue(names.contains("local_var"), "completionsAt should include local_var: " + names);
    assertTrue(names.contains("result"), "completionsAt should include result: " + names);
  }

  @Test
  void contextCompletionsIncludeUserDefinedSymbols() {
    String source =
        "int global_var;\n"
            + "int my_function(int param) {\n"
            + "    int local_var;\n"
            + "    int result;\n"
            + "    return result;\n"
            + "}\n";

    var diagnostics = languageService.diagnostics("file:///test.xfc", source);
    assertTrue(diagnostics.isEmpty());

    var labels =
        languageService.completions(source, 4, 10).stream()
            .map(ExpanseLanguageService.CompletionItem::label)
            .toList();

    assertTrue(labels.contains("global_var"), "completions should include global_var: " + labels);
    assertTrue(labels.contains("my_function"), "completions should include my_function: " + labels);
    assertTrue(labels.contains("param"), "completions should include param: " + labels);
    assertTrue(labels.contains("local_var"), "completions should include local_var: " + labels);
    assertTrue(labels.contains("result"), "completions should include result: " + labels);
  }

  @Test
  void hoverReportsUserFunctionSignature() {
    String source = "int my_function(int param) {\n" + "    return param;\n" + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var hover = languageService.hover(source, 0, 4);
    assertTrue(hover.isPresent(), "hover should be present for my_function");
    String content = hover.get().contents();
    assertTrue(content.contains("my_function"), content);
  }

  @Test
  void hoverReportsLocalVariableType() {
    String source =
        "int main() {\n"
            + "    int my_var;\n"
            + "    my_var = 1;\n"
            + "    return my_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var hover = languageService.hover(source, 3, 11);
    assertTrue(hover.isPresent(), "hover should be present for my_var reference");
    assertTrue(hover.get().contents().contains("int"), hover.get().contents());
  }

  @Test
  void declarationAtReturnsDefinitionForGlobal() {
    String source =
        "int global_var;\n"
            + "int main() {\n"
            + "    global_var = 42;\n"
            + "    return global_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var decl = languageService.declarationAt(source, 2, 4);
    assertTrue(decl.isPresent(), "declarationAt should find global_var");
    assertEquals("global_var", decl.get().name());
    assertEquals(0, decl.get().selectionRange().start().line());
  }

  @Test
  void declarationAtReturnsDefinitionForLocal() {
    String source =
        "int main() {\n"
            + "    int my_var;\n"
            + "    my_var = 1;\n"
            + "    return my_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var decl = languageService.declarationAt(source, 2, 4);
    assertTrue(decl.isPresent(), "declarationAt should find my_var");
    assertEquals("my_var", decl.get().name());
    assertEquals(1, decl.get().selectionRange().start().line());
  }

  @Test
  void declarationAtReturnsNullForMissing() {
    String source = "int main() { return 0; }\n";
    languageService.diagnostics("file:///test.xfc", source);

    var decl = languageService.declarationAt(source, 0, 0);
    assertFalse(decl.isPresent(), "declarationAt should be empty at 'int' keyword");
  }

  @Test
  void semanticIndexProvidesDocumentSymbols() {
    String source =
        "struct Point {\n"
            + "    int x;\n"
            + "    int y;\n"
            + "};\n"
            + "int global_var;\n"
            + "int my_function(int param) {\n"
            + "    int local_var;\n"
            + "    return param + global_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);
    var indexOpt = languageService.currentIndex();
    assertTrue(indexOpt.isPresent(), "semantic index should be present");

    var symbols = indexOpt.get().documentSymbols();
    var names = symbols.stream().map(SemanticIndex.Declaration::name).toList();
    assertTrue(names.contains("Point"), "document symbols should include Point: " + names);
    assertTrue(
        names.contains("global_var"), "document symbols should include global_var: " + names);
    assertTrue(
        names.contains("my_function"), "document symbols should include my_function: " + names);
  }

  @Test
  void findReferencesReturnsAllUsages() {
    String source =
        "int global_var;\n"
            + "int main() {\n"
            + "    global_var = 1;\n"
            + "    int x = global_var;\n"
            + "    return global_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var refs = languageService.findReferences(source, 2, 4);
    assertEquals(3, refs.size(), "should find 3 references to global_var: " + refs);
    assertTrue(
        refs.stream().allMatch(r -> r.declarationName().equals("global_var")),
        "all references should be to global_var");
  }

  @Test
  void findReferencesForFunctionName() {
    String source =
        "int helper(int x) { return x; }\n" + "int main() {\n" + "    return helper(42);\n" + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var refs = languageService.findReferences(source, 0, 4);
    assertFalse(refs.isEmpty(), "should find references to helper");
    assertTrue(refs.stream().allMatch(r -> r.declarationName().equals("helper")));
  }

  @Test
  void findReferencesEmptyOnUnknownSymbol() {
    String source = "int main() { return 0; }\n";
    languageService.diagnostics("file:///test.xfc", source);

    var refs = languageService.findReferences(source, 0, 0);
    assertTrue(refs.isEmpty(), "should be empty for 'int' keyword");
  }

  @Test
  void parseErrorStillProducesDiagnostics() {
    String source = "int main() { bad syntax here }\n";
    var diagnostics = languageService.diagnostics("file:///bad.xfc", source);
    assertFalse(diagnostics.isEmpty(), "should report parse error");
  }

  @Test
  void multipleParseErrorsAccumulated() {
    String source = "int main() {\n" + "    bad1\n" + "    bad2\n" + "    return 0;\n" + "}\n";
    var diagnostics = languageService.diagnostics("file:///bad.xfc", source);
    assertTrue(
        diagnostics.size() >= 2,
        "should accumulate multiple diagnostics, got: " + diagnostics.size());
  }

  @Test
  void prepareRenameReturnsInfoForUserSymbol() {
    String source =
        "int global_var;\n"
            + "int main() {\n"
            + "    global_var = 1;\n"
            + "    return global_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var info = languageService.prepareRename(source, 2, 4);
    assertTrue(info.isPresent(), "prepareRename should find global_var");
    assertEquals("global_var", info.get().name());
  }

  @Test
  void prepareRenameReturnsEmptyForBuiltin() {
    String source = "int main() { return 0; }\n";
    languageService.diagnostics("file:///test.xfc", source);

    var info = languageService.prepareRename(source, 0, 0);
    assertTrue(info.isEmpty(), "prepareRename should be empty for 'int' keyword");
  }

  @Test
  void renameLocationsReturnsDeclarationAndReferences() {
    String source =
        "int global_var;\n"
            + "int main() {\n"
            + "    global_var = 1;\n"
            + "    return global_var;\n"
            + "}\n";

    languageService.diagnostics("file:///test.xfc", source);

    var locations = languageService.renameLocations(source, 2, 4);
    assertEquals(3, locations.size(), "should find declaration + 2 references");
  }

  @Test
  void lexicalAndParseErrorsAccumulated() {
    String source = "int main() { @@@ bad syntax }\n";
    var diagnostics = languageService.diagnostics("file:///bad.xfc", source);
    assertFalse(diagnostics.isEmpty(), "should report errors");
  }

  @Test
  void asmBodyWithUnknownMnemonicProducesDiagnostic() {
    String source =
        "@asm int bad() { FOO R1, R2 B *R11 }\nint main(char* args) { bad(); return 0; }\n";
    var diagnostics = languageService.diagnostics("file:///bad.xfc", source);
    assertFalse(diagnostics.isEmpty(), "should report unknown mnemonic");
    assertTrue(
        diagnostics.stream().anyMatch(d -> d.message().contains("unknown mnemonic 'FOO'")),
        "should flag FOO as unknown: "
            + diagnostics.stream().map(ExpanseLanguageService.Diagnostic::message).toList());
  }

  @Test
  void asmBodyWithValidCodeProducesNoDiagnostic() {
    String source =
        "@asm int add(int a, int b) { A R2, R1\n B *R11 }\nint main(char* args) { add(1, 2); return 0; }\n";
    var diagnostics = languageService.diagnostics("file:///good.xfc", source);
    assertTrue(diagnostics.isEmpty(), "valid @asm should produce no diagnostics: " + diagnostics);
  }

  @Test
  void compilerProvidedConstantsAreCompletedAndAccepted() {
    var labels =
        languageService.completions().stream()
            .map(ExpanseLanguageService.CompletionItem::label)
            .toList();
    assertTrue(labels.containsAll(XfcConstants.ALL_NAMES));

    String source =
        "int main() {\n"
            + "    char* version = XFC_VERSION;\n"
            + "    char* file = XFC_FILE;\n"
            + "    char* function = XFC_FUNCTION;\n"
            + "    return XFC_LINE + XFC_VERSION_MAJOR;\n"
            + "}\n";
    var diagnostics = languageService.diagnostics("file:///constants.xfc", source);
    assertTrue(diagnostics.isEmpty(), "valid constants should produce no diagnostics");

    String versionLine = source.split("\n")[1];
    var hover = languageService.hover(source, 1, versionLine.indexOf("XFC_VERSION") + 2);
    assertTrue(hover.isPresent());
    assertTrue(hover.get().contents().contains("XFC_VERSION"));
  }

  @Test
  void gpuCompletionIsOffered() {
    var labels =
        languageService.completions().stream()
            .map(ExpanseLanguageService.CompletionItem::label)
            .toList();

    assertTrue(labels.contains("gpu"));
  }

  @Test
  void gpuBodyWithUnknownMnemonicProducesDiagnostic() {
    String source = "@gpu int bad() { FOO R1 }\nint main(char* args) { bad(); return 0; }\n";
    var diagnostics = languageService.diagnostics("file:///bad.xfc", source);
    assertTrue(
        diagnostics.stream().anyMatch(d -> d.message().contains("unknown mnemonic 'FOO'")),
        "should flag FOO as unknown in a @gpu body: "
            + diagnostics.stream().map(ExpanseLanguageService.Diagnostic::message).toList());
  }

  @Test
  void gpuBodyWithTms9900OnlyInstructionProducesDiagnostic() {
    String source = "@gpu int bad() { BLWP @>0000 }\nint main(char* args) { bad(); return 0; }\n";
    var diagnostics = languageService.diagnostics("file:///bad.xfc", source);
    assertTrue(
        diagnostics.stream()
            .anyMatch(d -> d.message().contains("'BLWP' is not valid in @gpu bodies")),
        "BLWP should be flagged in a @gpu body: "
            + diagnostics.stream().map(ExpanseLanguageService.Diagnostic::message).toList());
  }

  @Test
  void gpuBodyWithValidCodeProducesNoDiagnostic() {
    String source =
        "@gpu int add() { MOV @>3F02, R1 ; first arg\n A @>3F04, R1\n MOVB R1, @>3F20 }\n"
            + "int main(char* args) { add(); return 0; }\n";
    var diagnostics = languageService.diagnostics("file:///good.xfc", source);
    assertTrue(diagnostics.isEmpty(), "valid @gpu should produce no diagnostics: " + diagnostics);
  }
}
