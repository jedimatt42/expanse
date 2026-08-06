package com.jedimatt42.expanse.lsp;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class LspServerTest {
  @Test
  void initializeReturnsCapabilities() throws Exception {
    String input =
        frame("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}")
            + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":1"), response);
    assertTrue(response.contains("\"hoverProvider\":true"), response);
    assertTrue(response.contains("\"completionProvider\""), response);
    assertTrue(response.contains("\"definitionProvider\":true"), response);
    assertTrue(response.contains("\"documentSymbolProvider\":true"), response);
  }

  @Test
  void didOpenPublishesDiagnostics() throws Exception {
    String document = "int main() { missing = 1; return 0; }";
    String input =
        frame(
                "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{\"textDocument\":{\"uri\":\"file:///bad.xfc\",\"languageId\":\"expanse\",\"version\":1,\"text\":\""
                    + escape(document)
                    + "\"}}}")
            + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("textDocument/publishDiagnostics"), response);
    assertTrue(response.contains("undefined identifier"), response);
    assertTrue(response.contains("missing"), response);
  }

  @Test
  void shutdownResponseIncludesNullResult() throws Exception {
    String input =
        frame("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"shutdown\",\"params\":null}")
            + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":2"), response);
    assertTrue(response.contains("\"result\":null"), response);
  }

  @Test
  void goToDefinitionReturnsLocation() throws Exception {
    String source = "int global_var;\nint main() { global_var = 1; return 0; }\n";
    String didOpen =
        "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\",\"languageId\":\"expanse\",\"version\":1,\"text\":\""
            + escape(source)
            + "\"}}}";
    String definition =
        "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"textDocument/definition\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\"},\"position\":{\"line\":1,\"character\":13}}}";
    String input =
        frame(didOpen) + frame(definition) + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":3"), response);
    assertTrue(response.contains("\"line\":0"), "definition should be at line 0: " + response);
  }

  @Test
  void findReferencesReturnsLocations() throws Exception {
    String source = "int global_var;\nint main() { global_var = 1; return 0; }\n";
    String didOpen =
        "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\",\"languageId\":\"expanse\",\"version\":1,\"text\":\""
            + escape(source)
            + "\"}}}";
    String refs =
        "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"textDocument/references\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\"},\"position\":{\"line\":1,\"character\":13},\"context\":{\"includeDeclaration\":true}}}";
    String input =
        frame(didOpen) + frame(refs) + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":4"), response);
    assertTrue(
        response.contains("\"line\":0"),
        "references should include declaration at line 0: " + response);
    assertTrue(
        response.contains("\"line\":1"), "references should include usage at line 1: " + response);
  }

  @Test
  void initializeReturnsReferencesCapability() throws Exception {
    String input =
        frame("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}")
            + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"referencesProvider\":true"), response);
  }

  @Test
  void prepareRenameReturnsRangeAndPlaceholder() throws Exception {
    String source = "int global_var;\nint main() { global_var = 1; return 0; }\n";
    String didOpen =
        "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\",\"languageId\":\"expanse\",\"version\":1,\"text\":\""
            + escape(source)
            + "\"}}}";
    String prepare =
        "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"textDocument/prepareRename\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\"},\"position\":{\"line\":1,\"character\":13}}}";
    String input =
        frame(didOpen) + frame(prepare) + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":6"), response);
    assertTrue(
        response.contains("global_var"), "prepareRename should include symbol name: " + response);
    assertTrue(
        response.contains("placeholder"), "prepareRename should include placeholder: " + response);
  }

  @Test
  void renameReturnsWorkspaceEdit() throws Exception {
    String source = "int global_var;\nint main() { global_var = 1; return 0; }\n";
    String didOpen =
        "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\",\"languageId\":\"expanse\",\"version\":1,\"text\":\""
            + escape(source)
            + "\"}}}";
    String rename =
        "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"textDocument/rename\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\"},\"position\":{\"line\":1,\"character\":13},\"newName\":\"renamed_var\"}}";
    String input =
        frame(didOpen) + frame(rename) + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":7"), response);
    assertTrue(
        response.contains("renamed_var"), "rename edit should include new name: " + response);
    assertTrue(
        response.contains("changes"),
        "rename should return WorkspaceEdit with changes: " + response);
  }

  @Test
  void initializeReturnsRenameCapability() throws Exception {
    String input =
        frame("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}")
            + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(
        response.contains("\"renameProvider\""), "should advertise renameProvider: " + response);
    assertTrue(
        response.contains("\"prepareProvider\":true"),
        "should advertise prepareProvider: " + response);
  }

  @Test
  void documentSymbolsReturnsList() throws Exception {
    String source = "int global_var;\nint my_fn() { return 0; }\n";
    String didOpen =
        "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\",\"languageId\":\"expanse\",\"version\":1,\"text\":\""
            + escape(source)
            + "\"}}}";
    String symbols =
        "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"textDocument/documentSymbol\",\"params\":{\"textDocument\":{\"uri\":\"file:///test.xfc\"}}}";
    String input =
        frame(didOpen) + frame(symbols) + frame("{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new LspServer(
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
            out,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new ExpanseLanguageService())
        .run();

    String response = out.toString(StandardCharsets.UTF_8);
    assertTrue(response.contains("\"id\":5"), response);
    assertTrue(response.contains("global_var"), "symbols should include global_var: " + response);
    assertTrue(response.contains("my_fn"), "symbols should include my_fn: " + response);
  }

  private static String frame(String json) {
    int length = json.getBytes(StandardCharsets.UTF_8).length;
    return "Content-Length: " + length + "\r\n\r\n" + json;
  }

  private static String escape(String text) {
    return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
  }
}
