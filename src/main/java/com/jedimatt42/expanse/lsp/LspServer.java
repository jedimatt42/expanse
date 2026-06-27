package com.jedimatt42.expanse.lsp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jedimatt42.expanse.cli.Version;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LspServer {
    private static final int PARSE_ERROR = -32700;
    private static final int INVALID_REQUEST = -32600;
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INTERNAL_ERROR = -32603;

    private final BufferedInputStream input;
    private final OutputStream output;
    private final PrintStream error;
    private final ExpanseLanguageService languageService;
    private final Gson gson = new GsonBuilder().serializeNulls().create();
    private final Map<String, Document> documents = new LinkedHashMap<>();

    private boolean shutdownRequested;
    private boolean exitRequested;

    public LspServer(InputStream input, OutputStream output, PrintStream error, ExpanseLanguageService languageService) {
        this.input = new BufferedInputStream(input);
        this.output = output;
        this.error = error;
        this.languageService = languageService;
    }

    public void run() throws IOException {
        while (!exitRequested) {
            String payload = readPayload();
            if (payload == null) {
                return;
            }
            handlePayload(payload);
        }
    }

    private void handlePayload(String payload) throws IOException {
        JsonElement id = JsonNull.INSTANCE;
        try {
            JsonElement parsed = JsonParser.parseString(payload);
            if (!parsed.isJsonObject()) {
                sendError(JsonNull.INSTANCE, INVALID_REQUEST, "expected JSON-RPC object");
                return;
            }

            JsonObject message = parsed.getAsJsonObject();
            id = message.has("id") ? message.get("id") : JsonNull.INSTANCE;
            String method = stringMember(message, "method");
            if (method == null) {
                if (!id.isJsonNull()) {
                    sendError(id, INVALID_REQUEST, "missing method");
                }
                return;
            }

            JsonObject params = objectMember(message, "params");
            if (id.isJsonNull()) {
                handleNotification(method, params);
            } else {
                handleRequest(id, method, params);
            }
        } catch (RuntimeException exception) {
            if (id == null || id.isJsonNull()) {
                sendError(JsonNull.INSTANCE, PARSE_ERROR, exception.getMessage());
            } else {
                sendError(id, INTERNAL_ERROR, exception.getMessage());
            }
        }
    }

    private void handleRequest(JsonElement id, String method, JsonObject params) throws IOException {
        switch (method) {
            case "initialize" -> sendResponse(id, initializeResult());
            case "shutdown" -> {
                shutdownRequested = true;
                sendResponse(id, JsonNull.INSTANCE);
            }
            case "textDocument/completion" -> sendResponse(id, completionResult(params));
            case "textDocument/hover" -> sendResponse(id, hoverResult(params));
            case "textDocument/definition" -> sendResponse(id, definitionResult(params));
            case "textDocument/documentSymbol" -> sendResponse(id, documentSymbolResult(params));
            case "textDocument/references" -> sendResponse(id, referencesResult(params));
            case "textDocument/prepareRename" -> sendResponse(id, prepareRenameResult(params));
            case "textDocument/rename" -> sendResponse(id, renameResult(params));
            default -> sendError(id, METHOD_NOT_FOUND, "method not found: " + method);
        }
    }

    private void handleNotification(String method, JsonObject params) throws IOException {
        switch (method) {
            case "initialized" -> {
            }
            case "exit" -> exitRequested = true;
            case "textDocument/didOpen" -> didOpen(params);
            case "textDocument/didChange" -> didChange(params);
            case "textDocument/didSave" -> didSave(params);
            case "textDocument/didClose" -> didClose(params);
            default -> error.println("language server ignored notification: " + method);
        }
    }

    private JsonObject initializeResult() {
        JsonObject sync = new JsonObject();
        sync.addProperty("openClose", true);
        sync.addProperty("change", 1);
        sync.addProperty("save", true);

        JsonArray triggers = new JsonArray();
        triggers.add("_");
        triggers.add(".");
        triggers.add("@");
        JsonObject completionProvider = new JsonObject();
        completionProvider.addProperty("resolveProvider", false);
        completionProvider.add("triggerCharacters", triggers);

        JsonObject capabilities = new JsonObject();
        capabilities.add("textDocumentSync", sync);
        capabilities.add("completionProvider", completionProvider);
        capabilities.addProperty("hoverProvider", true);
        capabilities.addProperty("definitionProvider", true);
        capabilities.addProperty("documentSymbolProvider", true);
        capabilities.addProperty("referencesProvider", true);
        JsonObject renameProvider = new JsonObject();
        renameProvider.addProperty("prepareProvider", true);
        capabilities.add("renameProvider", renameProvider);

        JsonObject serverInfo = new JsonObject();
        serverInfo.addProperty("name", "expanse");
        serverInfo.addProperty("version", Version.VERSION);

        JsonObject result = new JsonObject();
        result.add("capabilities", capabilities);
        result.add("serverInfo", serverInfo);
        return result;
    }

    private JsonArray completionResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonObject position = objectMember(params, "position");
        JsonArray items = new JsonArray();
        List<ExpanseLanguageService.CompletionItem> completions;
        if (textDocument != null && position != null) {
            String uri = stringMember(textDocument, "uri");
            Document document = documents.get(uri);
            if (document != null) {
                int line = intMember(position, "line", 0);
                int character = intMember(position, "character", 0);
                completions = languageService.completions(document.text(), line, character);
            } else {
                completions = languageService.completions();
            }
        } else {
            completions = languageService.completions();
        }
        for (ExpanseLanguageService.CompletionItem item : completions) {
            JsonObject json = new JsonObject();
            json.addProperty("label", item.label());
            json.addProperty("kind", item.kind());
            json.addProperty("detail", item.detail());
            json.addProperty("insertText", item.insertText());
            items.add(json);
        }
        return items;
    }

    private JsonElement hoverResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonObject position = objectMember(params, "position");
        if (textDocument == null || position == null) {
            return JsonNull.INSTANCE;
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document == null) {
            return JsonNull.INSTANCE;
        }
        int line = intMember(position, "line", 0);
        int character = intMember(position, "character", 0);
        return languageService.hover(document.text(), line, character)
            .<JsonElement>map(hover -> {
                JsonObject contents = new JsonObject();
                contents.addProperty("kind", "markdown");
                contents.addProperty("value", hover.contents());

                JsonObject result = new JsonObject();
                result.add("contents", contents);
                return result;
            })
            .orElse(JsonNull.INSTANCE);
    }

    private JsonElement definitionResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonObject position = objectMember(params, "position");
        if (textDocument == null || position == null) {
            return JsonNull.INSTANCE;
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document == null) {
            return JsonNull.INSTANCE;
        }
        int line = intMember(position, "line", 0);
        int character = intMember(position, "character", 0);
        return languageService.declarationAt(document.text(), line, character)
            .<JsonElement>map(decl -> {
                JsonObject result = new JsonObject();
                result.addProperty("uri", uri);
                result.add("range", rangeToJson(decl.selectionRange()));
                return result;
            })
            .orElse(JsonNull.INSTANCE);
    }

    private JsonElement documentSymbolResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        if (textDocument == null) {
            return new JsonArray();
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document == null) {
            return new JsonArray();
        }
        java.util.Optional<SemanticIndex> index = languageService.currentIndex();
        if (index.isEmpty()) {
            return new JsonArray();
        }
        JsonArray symbols = new JsonArray();
        for (SemanticIndex.Declaration decl : index.get().documentSymbols()) {
            JsonObject sym = new JsonObject();
            sym.addProperty("name", decl.name());
            sym.addProperty("kind", symbolKind(decl.kind()));
            sym.add("range", rangeToJson(decl.range()));
            sym.add("selectionRange", rangeToJson(decl.selectionRange()));
            symbols.add(sym);
        }
        return symbols;
    }

    private JsonElement referencesResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonObject position = objectMember(params, "position");
        if (textDocument == null || position == null) {
            return new JsonArray();
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document == null) {
            return new JsonArray();
        }
        int line = intMember(position, "line", 0);
        int character = intMember(position, "character", 0);

        boolean includeDeclaration = true;
        JsonObject context = objectMember(params, "context");
        if (context != null && context.has("includeDeclaration") && !context.get("includeDeclaration").isJsonNull()) {
            includeDeclaration = context.get("includeDeclaration").getAsBoolean();
        }

        List<SemanticIndex.Reference> refs = languageService.findReferences(document.text(), line, character);
        JsonArray locations = new JsonArray();
        java.util.Optional<SemanticIndex> index = languageService.currentIndex();

        String word = wordAt(document.text(), line, character);
        if (includeDeclaration && !word.isEmpty() && index.isPresent()) {
            java.util.Optional<SemanticIndex.Declaration> decl = index.get().declarationByName(word);
            if (decl.isEmpty()) {
                ExpanseLanguageService.Position pos = new ExpanseLanguageService.Position(line, character);
                decl = index.get().declarationAt(pos);
            }
            if (decl.isPresent()) {
                JsonObject loc = new JsonObject();
                loc.addProperty("uri", uri);
                loc.add("range", rangeToJson(decl.get().selectionRange()));
                locations.add(loc);
            }
        }

        for (SemanticIndex.Reference ref : refs) {
            JsonObject loc = new JsonObject();
            loc.addProperty("uri", uri);
            loc.add("range", rangeToJson(ref.range()));
            locations.add(loc);
        }
        return locations;
    }

    private static String wordAt(String text, int line, int character) {
        int offset = offsetAt(text, line, character);

        if (offset > 0 && (offset == text.length() || !isIdentifierPart(text.charAt(offset))) && isIdentifierPart(text.charAt(offset - 1))) {
            offset--;
        }
        if (offset >= text.length() || !isIdentifierPart(text.charAt(offset))) {
            return "";
        }
        int start = offset;
        while (start > 0 && isIdentifierPart(text.charAt(start - 1))) {
            start--;
        }
        int end = offset;
        while (end < text.length() && isIdentifierPart(text.charAt(end))) {
            end++;
        }
        return text.substring(start, end);
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static int offsetAt(String text, int line, int character) {
        int l = 0;
        int c = 0;
        for (int i = 0; i < text.length(); i++) {
            if (l == line && c == character) {
                return i;
            }
            if (text.charAt(i) == '\n') {
                l++;
                c = 0;
            } else {
                c++;
            }
        }
        return text.length();
    }

    private JsonElement prepareRenameResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonObject position = objectMember(params, "position");
        if (textDocument == null || position == null) {
            return JsonNull.INSTANCE;
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document == null) {
            return JsonNull.INSTANCE;
        }
        int line = intMember(position, "line", 0);
        int character = intMember(position, "character", 0);
        return languageService.prepareRename(document.text(), line, character)
            .<JsonElement>map(info -> {
                JsonObject result = new JsonObject();
                result.add("range", rangeToJson(info.range()));
                result.addProperty("placeholder", info.name());
                return result;
            })
            .orElse(JsonNull.INSTANCE);
    }

    private JsonElement renameResult(JsonObject params) {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonObject position = objectMember(params, "position");
        String newName = stringMember(params, "newName");
        if (textDocument == null || position == null || newName == null) {
            return JsonNull.INSTANCE;
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document == null) {
            return JsonNull.INSTANCE;
        }
        int line = intMember(position, "line", 0);
        int character = intMember(position, "character", 0);

        List<ExpanseLanguageService.Range> locations = languageService.renameLocations(document.text(), line, character);
        if (locations.isEmpty()) {
            return JsonNull.INSTANCE;
        }

        JsonArray edits = new JsonArray();
        for (ExpanseLanguageService.Range range : locations) {
            JsonObject edit = new JsonObject();
            edit.add("range", rangeToJson(range));
            edit.addProperty("newText", newName);
            edits.add(edit);
        }

        JsonObject changes = new JsonObject();
        changes.add(uri, edits);

        JsonObject result = new JsonObject();
        result.add("changes", changes);
        return result;
    }

    private static int symbolKind(SemanticIndex.DeclarationKind kind) {
        return switch (kind) {
            case FUNCTION -> 12;
            case GLOBAL -> 13;
            case AGGREGATE -> 23;
            case TYPEDEF -> 11;
            case ENUM_CONSTANT -> 22;
            default -> 13;
        };
    }

    private void didOpen(JsonObject params) throws IOException {
        JsonObject textDocument = objectMember(params, "textDocument");
        if (textDocument == null) {
            return;
        }
        String uri = stringMember(textDocument, "uri");
        String text = stringMember(textDocument, "text");
        int version = intMember(textDocument, "version", 0);
        if (uri == null || text == null) {
            return;
        }
        documents.put(uri, new Document(uri, version, text));
        publishDiagnostics(uri, text);
    }

    private void didChange(JsonObject params) throws IOException {
        JsonObject textDocument = objectMember(params, "textDocument");
        JsonArray changes = arrayMember(params, "contentChanges");
        if (textDocument == null || changes == null || changes.isEmpty()) {
            return;
        }
        String uri = stringMember(textDocument, "uri");
        int version = intMember(textDocument, "version", 0);
        JsonObject latestChange = changes.get(changes.size() - 1).getAsJsonObject();
        String text = stringMember(latestChange, "text");
        if (uri == null || text == null) {
            return;
        }
        documents.put(uri, new Document(uri, version, text));
        publishDiagnostics(uri, text);
    }

    private void didSave(JsonObject params) throws IOException {
        JsonObject textDocument = objectMember(params, "textDocument");
        if (textDocument == null) {
            return;
        }
        String uri = stringMember(textDocument, "uri");
        Document document = documents.get(uri);
        if (document != null) {
            publishDiagnostics(uri, document.text());
        }
    }

    private void didClose(JsonObject params) throws IOException {
        JsonObject textDocument = objectMember(params, "textDocument");
        if (textDocument == null) {
            return;
        }
        String uri = stringMember(textDocument, "uri");
        if (uri == null) {
            return;
        }
        documents.remove(uri);
        sendPublishDiagnostics(uri, List.of());
    }

    private void publishDiagnostics(String uri, String text) throws IOException {
        sendPublishDiagnostics(uri, languageService.diagnostics(uri, text));
    }

    private void sendPublishDiagnostics(String uri, List<ExpanseLanguageService.Diagnostic> diagnostics) throws IOException {
        JsonObject params = new JsonObject();
        params.addProperty("uri", uri);
        JsonArray diagnosticArray = new JsonArray();
        for (ExpanseLanguageService.Diagnostic diagnostic : diagnostics) {
            diagnosticArray.add(diagnosticToJson(diagnostic));
        }
        params.add("diagnostics", diagnosticArray);
        sendNotification("textDocument/publishDiagnostics", params);
    }

    private static JsonObject diagnosticToJson(ExpanseLanguageService.Diagnostic diagnostic) {
        JsonObject json = new JsonObject();
        json.add("range", rangeToJson(diagnostic.range()));
        json.addProperty("severity", diagnostic.severity());
        json.addProperty("source", diagnostic.source());
        json.addProperty("message", diagnostic.message());
        return json;
    }

    private static JsonObject rangeToJson(ExpanseLanguageService.Range range) {
        JsonObject json = new JsonObject();
        json.add("start", positionToJson(range.start()));
        json.add("end", positionToJson(range.end()));
        return json;
    }

    private static JsonObject positionToJson(ExpanseLanguageService.Position position) {
        JsonObject json = new JsonObject();
        json.addProperty("line", position.line());
        json.addProperty("character", position.character());
        return json;
    }

    private void sendResponse(JsonElement id, JsonElement result) throws IOException {
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id);
        response.add("result", result == null ? JsonNull.INSTANCE : result);
        writeMessage(response);
    }

    private void sendError(JsonElement id, int code, String message) throws IOException {
        JsonObject errorObject = new JsonObject();
        errorObject.addProperty("code", code);
        errorObject.addProperty("message", message == null ? "unknown error" : message);

        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id == null ? JsonNull.INSTANCE : id);
        response.add("error", errorObject);
        writeMessage(response);
    }

    private void sendNotification(String method, JsonObject params) throws IOException {
        JsonObject notification = new JsonObject();
        notification.addProperty("jsonrpc", "2.0");
        notification.addProperty("method", method);
        notification.add("params", params);
        writeMessage(notification);
    }

    private void writeMessage(JsonObject message) throws IOException {
        byte[] body = gson.toJson(message).getBytes(StandardCharsets.UTF_8);
        byte[] header = ("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        synchronized (output) {
            output.write(header);
            output.write(body);
            output.flush();
        }
    }

    private String readPayload() throws IOException {
        int contentLength = -1;
        while (true) {
            String line = readAsciiLine();
            if (line == null) {
                return null;
            }
            if (line.isEmpty()) {
                break;
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = line.substring(0, colon).trim();
            String value = line.substring(colon + 1).trim();
            if (name.equalsIgnoreCase("Content-Length")) {
                contentLength = Integer.parseInt(value);
            }
        }

        if (contentLength < 0) {
            throw new IOException("missing Content-Length header");
        }

        byte[] body = input.readNBytes(contentLength);
        if (body.length != contentLength) {
            throw new EOFException("unexpected end of LSP message body");
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private String readAsciiLine() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        while (true) {
            int b = input.read();
            if (b == -1) {
                if (buffer.size() == 0) {
                    return null;
                }
                break;
            }
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                buffer.write(b);
            }
        }
        return buffer.toString(StandardCharsets.US_ASCII);
    }

    private static JsonObject objectMember(JsonObject object, String name) {
        if (object == null || !object.has(name) || !object.get(name).isJsonObject()) {
            return null;
        }
        return object.getAsJsonObject(name);
    }

    private static JsonArray arrayMember(JsonObject object, String name) {
        if (object == null || !object.has(name) || !object.get(name).isJsonArray()) {
            return null;
        }
        return object.getAsJsonArray(name);
    }

    private static String stringMember(JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) {
            return null;
        }
        return object.get(name).getAsString();
    }

    private static int intMember(JsonObject object, String name, int defaultValue) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) {
            return defaultValue;
        }
        return object.get(name).getAsInt();
    }

    private record Document(String uri, int version, String text) {
    }
}
