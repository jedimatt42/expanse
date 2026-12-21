package com.jedimatt42.expanse.lsp;

import com.jedimatt42.expanse.api.ApiRegistry;
import com.jedimatt42.expanse.api.ApiSymbol;
import com.jedimatt42.expanse.ast.ExternalDeclaration;
import com.jedimatt42.expanse.ast.FunctionDefinition;
import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.backend.tms9900.AsmTextParser;
import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.LexerException;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.lexer.Token;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.parser.ParserException;
import com.jedimatt42.expanse.sema.BuiltinEnumDefinitions;
import com.jedimatt42.expanse.sema.KscanConstants;
import com.jedimatt42.expanse.sema.SemanticAnalyzer;
import com.jedimatt42.expanse.sema.SemanticException;
import com.jedimatt42.expanse.sema.VocabConstants;
import com.jedimatt42.expanse.sema.XfcConstants;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class ExpanseLanguageService {
  private static final int DIAGNOSTIC_ERROR = 1;
  private static final int COMPLETION_FUNCTION = 3;
  private static final int COMPLETION_VARIABLE = 6;
  private static final int COMPLETION_KEYWORD = 14;
  private static final int COMPLETION_CONSTANT = 21;
  private static final int COMPLETION_TYPE = 25;

  private static final List<String> KEYWORDS =
      List.of(
          "if",
          "else",
          "while",
          "for",
          "return",
          "break",
          "continue",
          "switch",
          "case",
          "default",
          "sizeof",
          "typedef",
          "struct",
          "union",
          "enum",
          "pattern");

  private static final List<String> TYPES =
      List.of("int", "char", "bool", "void", "double", "handle", "funcptr");

  private static final List<BuiltinFunction> BUILTIN_FUNCTIONS =
      List.of(
          new BuiltinFunction("sams_malloc", "int sams_malloc(int size, handle* out)"),
          new BuiltinFunction("sams_calloc", "int sams_calloc(int count, int size, handle* out)"),
          new BuiltinFunction("sams_free", "int sams_free(handle* value)"),
          new BuiltinFunction("cru_set", "void cru_set(int bit)"),
          new BuiltinFunction("cru_clear", "void cru_clear(int bit)"),
          new BuiltinFunction("cru_test", "bool cru_test(int bit)"),
          new BuiltinFunction("cru_write", "void cru_write(int bit, int count, int value)"),
          new BuiltinFunction("cru_read", "int cru_read(int bit, int count)"),
          new BuiltinFunction("vdp_set_address", "void vdp_set_address(int address)"),
          new BuiltinFunction("vdp_set_address_write", "void vdp_set_address_write(int address)"),
          new BuiltinFunction(
              "vdp_set_register", "void vdp_set_register(char register, char value)"),
          new BuiltinFunction("vdp_write_byte", "void vdp_write_byte(char value)"),
          new BuiltinFunction("vdp_read_byte", "char vdp_read_byte()"),
          new BuiltinFunction("vdp_status", "char vdp_status()"),
          new BuiltinFunction("vdp_write_bytes", "void vdp_write_bytes(int address, char* source)"),
          new BuiltinFunction(
              "vdp_read_bytes", "void vdp_read_bytes(int address, char* destination)"));

  private final ApiRegistry apiRegistry = new ApiRegistry();
  private final List<CompletionItem> staticCompletions;
  private final Map<String, String> hoverByWord;
  private SemanticIndex semanticIndex = null;

  public ExpanseLanguageService() {
    LinkedHashMap<String, CompletionItem> completionMap = new LinkedHashMap<>();
    LinkedHashMap<String, String> hoverMap = new LinkedHashMap<>();

    for (String keyword : KEYWORDS) {
      completionMap.put(
          keyword, new CompletionItem(keyword, COMPLETION_KEYWORD, "keyword", keyword));
    }
    completionMap.put(
        "true", new CompletionItem("true", COMPLETION_KEYWORD, "bool literal", "true"));
    completionMap.put(
        "false", new CompletionItem("false", COMPLETION_KEYWORD, "bool literal", "false"));
    completionMap.put(
        "bank",
        new CompletionItem(
            "bank", COMPLETION_KEYWORD, "@bank(N) — place function in SAMS bank N", "bank"));
    completionMap.put(
        "asm",
        new CompletionItem(
            "asm",
            COMPLETION_KEYWORD,
            "@asm — mark function as raw TMS9900 assembly; body is emitted verbatim with no prologue/epilogue",
            "asm"));
    completionMap.put(
        "gpu",
        new CompletionItem(
            "gpu",
            COMPLETION_KEYWORD,
            "@gpu — mark function as F18A GPU assembly; body is linked into the executable's GPU blob",
            "gpu"));

    for (String type : TYPES) {
      completionMap.put(type, new CompletionItem(type, COMPLETION_TYPE, "type", type));
    }

    for (ApiSymbol api : apiRegistry.symbols()) {
      if (api.unsupported()) {
        continue;
      }
      String signature = api.describeSignature();
      completionMap.putIfAbsent(
          api.name(), new CompletionItem(api.name(), COMPLETION_FUNCTION, signature, api.name()));
      hoverMap.put(api.name(), fencedSignature(signature));
    }

    for (BuiltinFunction builtin : BUILTIN_FUNCTIONS) {
      completionMap.putIfAbsent(
          builtin.name(),
          new CompletionItem(
              builtin.name(), COMPLETION_FUNCTION, builtin.signature(), builtin.name()));
      hoverMap.putIfAbsent(builtin.name(), fencedSignature(builtin.signature()));
    }

    for (Map.Entry<String, Integer> entry : KscanConstants.getConstants().entrySet()) {
      addConstant(completionMap, hoverMap, entry.getKey(), entry.getValue(), "KSCAN constant");
    }
    for (Map.Entry<String, Integer> entry : BuiltinEnumDefinitions.getAllConstants().entrySet()) {
      addConstant(
          completionMap,
          hoverMap,
          entry.getKey(),
          entry.getValue(),
          entry.getKey().startsWith("JOY_") ? "joystick value" : "key code");
    }
    for (Map.Entry<String, Integer> entry : VocabConstants.getConstants().entrySet()) {
      addConstant(
          completionMap, hoverMap, entry.getKey(), entry.getValue(), "speech vocabulary constant");
    }
    XfcConstants.CompileInfo compileInfo = XfcConstants.CompileInfo.now();
    for (Map.Entry<String, Integer> entry : XfcConstants.integerConstants(compileInfo).entrySet()) {
      addConstant(
          completionMap, hoverMap, entry.getKey(), entry.getValue(), "Expanse compiler constant");
    }
    addTextConstant(
        completionMap,
        hoverMap,
        XfcConstants.CONST_VERSION,
        "char*",
        "compiler version string (\"" + compileInfo.version() + "\")");
    addTextConstant(
        completionMap,
        hoverMap,
        XfcConstants.CONST_COMPILE_DATE,
        "char*",
        "compile date (\"YYYY-MM-DD\", local time)");
    addTextConstant(
        completionMap,
        hoverMap,
        XfcConstants.CONST_COMPILE_TIME,
        "char*",
        "compile time (\"HH:MM:SS\", local time)");
    addTextConstant(
        completionMap,
        hoverMap,
        XfcConstants.CONST_BUILD_DATE,
        "char*",
        "compiler build date (\"YYYY-MM-DD\")");
    addTextConstant(
        completionMap, hoverMap, XfcConstants.CONST_FILE, "char*", "current source file name");
    addTextConstant(
        completionMap, hoverMap, XfcConstants.CONST_LINE, "int", "current source line number");
    addTextConstant(
        completionMap,
        hoverMap,
        XfcConstants.CONST_FUNCTION,
        "char*",
        "current function name (valid only inside a function)");

    staticCompletions =
        completionMap.values().stream()
            .sorted(Comparator.comparing(CompletionItem::label))
            .toList();
    hoverByWord = Map.copyOf(hoverMap);
  }

  public List<Diagnostic> diagnostics(String uri, String text) {
    semanticIndex = null;
    SourceFile sourceFile = new SourceFile(uri, text);
    List<Token> tokens;
    try {
      tokens = new Lexer().tokenize(sourceFile);
    } catch (LexerException exception) {
      return List.of(toDiagnostic(exception.location(), exception.detail(), text));
    } catch (RuntimeException exception) {
      String message =
          exception.getMessage() == null
              ? exception.getClass().getSimpleName()
              : exception.getMessage();
      return List.of(
          new Diagnostic(
              new Range(new Position(0, 0), new Position(0, 1)),
              DIAGNOSTIC_ERROR,
              message,
              "expanse"));
    }

    List<Diagnostic> diagnostics = new ArrayList<>();
    TranslationUnit translationUnit;
    List<ParserException> parseErrors = new ArrayList<>();
    try {
      translationUnit = new Parser().parse(tokens);
    } catch (ParserException exception) {
      parseErrors.add(exception);
      translationUnit = new Parser().parseWithRecovery(tokens, parseErrors);
      for (ParserException pe : parseErrors) {
        diagnostics.add(toDiagnostic(pe.location(), pe.detail(), text));
      }
    }

    if (translationUnit != null && !translationUnit.declarations().isEmpty()) {
      translationUnit = BuiltinEnumDefinitions.injectInto(translationUnit);
      try {
        new SemanticAnalyzer().analyze(translationUnit);
        semanticIndex = SemanticIndex.build(translationUnit, text);
      } catch (SemanticException exception) {
        diagnostics.add(toDiagnostic(exception.location(), exception.detail(), text));
      } catch (CompilerDiagnosticException exception) {
        diagnostics.add(toDiagnostic(exception.location(), exception.detail(), text));
      } catch (RuntimeException exception) {
        String message =
            exception.getMessage() == null
                ? exception.getClass().getSimpleName()
                : exception.getMessage();
        diagnostics.add(
            new Diagnostic(
                new Range(new Position(0, 0), new Position(0, 1)),
                DIAGNOSTIC_ERROR,
                message,
                "expanse"));
      }

      for (ExternalDeclaration decl : translationUnit.declarations()) {
        if (decl instanceof FunctionDefinition func && func.asmText() != null) {
          try {
            SourceLocation loc = translationUnit.sourceMap().location(func);
            List<String> paramNames =
                func.parameters().stream().map(p -> p.declarator().name()).toList();
            AsmTextParser.parse(func.asmText(), paramNames, name -> 0, loc);
          } catch (CompilerDiagnosticException e) {
            diagnostics.add(toDiagnostic(e.location(), e.detail(), text));
          }
        }
        if (decl instanceof FunctionDefinition func && func.gpuText() != null) {
          try {
            SourceLocation loc = translationUnit.sourceMap().location(func);
            // GPU bodies take no register aliases: arguments arrive through the >3F02-0D
            // mailbox, so parameter names are not resolvable symbols here.
            AsmTextParser.parse(
                func.gpuText(), List.of(), name -> 0, loc, AsmTextParser.Dialect.F18A_GPU);
          } catch (CompilerDiagnosticException e) {
            diagnostics.add(toDiagnostic(e.location(), e.detail(), text));
          }
        }
      }
    }

    return diagnostics;
  }

  public List<CompletionItem> completions() {
    return staticCompletions;
  }

  public List<CompletionItem> completions(String text, int line, int character) {
    LinkedHashMap<String, CompletionItem> result = new LinkedHashMap<>();
    for (CompletionItem item : staticCompletions) {
      result.put(item.label(), item);
    }
    if (semanticIndex != null) {
      Position pos = new Position(line, character);
      for (SemanticIndex.Declaration decl : semanticIndex.completionsAt(pos)) {
        String label = decl.name();
        if (!result.containsKey(label)) {
          int kind = completionKind(decl.kind());
          result.put(label, new CompletionItem(label, kind, decl.typeDescription(), label));
        }
      }
    }
    return List.copyOf(result.values());
  }

  public Optional<Hover> hover(String text, int line, int character) {
    String word = wordAt(text, line, character);
    if (word.isEmpty()) {
      return Optional.empty();
    }
    String content = hoverByWord.get(word);
    if (content != null) {
      return Optional.of(new Hover(content));
    }
    if (semanticIndex != null) {
      Position pos = new Position(line, character);
      Optional<SemanticIndex.Declaration> decl = semanticIndex.declarationByName(word);
      if (decl.isPresent()) {
        return Optional.of(new Hover(fencedSignature(decl.get().typeDescription())));
      }
      Optional<SemanticIndex.Declaration> atPos = semanticIndex.declarationAt(pos);
      if (atPos.isPresent()) {
        return Optional.of(new Hover(fencedSignature(atPos.get().typeDescription())));
      }
    }
    return Optional.empty();
  }

  public Optional<SemanticIndex.Declaration> declarationAt(String text, int line, int character) {
    if (semanticIndex == null) return Optional.empty();
    Position pos = new Position(line, character);
    return semanticIndex.declarationAt(pos);
  }

  public Optional<SemanticIndex> currentIndex() {
    return Optional.ofNullable(semanticIndex);
  }

  public Optional<SemanticIndex.RenameInfo> prepareRename(String text, int line, int character) {
    if (semanticIndex == null) return Optional.empty();
    return semanticIndex.canRename(new Position(line, character));
  }

  public List<Range> renameLocations(String text, int line, int character) {
    if (semanticIndex == null) return List.of();
    String word = wordAt(text, line, character);
    if (word.isEmpty()) return List.of();
    return semanticIndex.renameLocations(word);
  }

  public List<SemanticIndex.Reference> findReferences(String text, int line, int character) {
    if (semanticIndex == null) return List.of();
    Position pos = new Position(line, character);
    String word = wordAt(text, line, character);
    if (word.isEmpty()) return List.of();
    Optional<SemanticIndex.Declaration> decl = semanticIndex.declarationByName(word);
    if (decl.isEmpty()) {
      decl = semanticIndex.declarationAt(pos);
    }
    return decl.map(d -> semanticIndex.referencesTo(d.name())).orElse(List.of());
  }

  private static int completionKind(SemanticIndex.DeclarationKind kind) {
    return switch (kind) {
      case FUNCTION -> COMPLETION_FUNCTION;
      case GLOBAL, LOCAL, PARAMETER, AGGREGATE_MEMBER -> COMPLETION_VARIABLE;
      case TYPEDEF -> COMPLETION_TYPE;
      case ENUM_CONSTANT -> COMPLETION_CONSTANT;
      case AGGREGATE -> COMPLETION_TYPE;
    };
  }

  private static void addConstant(
      Map<String, CompletionItem> completions,
      Map<String, String> hovers,
      String name,
      int value,
      String detail) {
    String valueText = String.format("%s = %d (0x%04X)", detail, value, value & 0xFFFF);
    completions.putIfAbsent(name, new CompletionItem(name, COMPLETION_CONSTANT, valueText, name));
    hovers.putIfAbsent(name, valueText);
  }

  private static void addTextConstant(
      Map<String, CompletionItem> completions,
      Map<String, String> hovers,
      String name,
      String type,
      String detail) {
    String description = type + " " + name + " — " + detail;
    completions.putIfAbsent(name, new CompletionItem(name, COMPLETION_CONSTANT, description, name));
    hovers.putIfAbsent(name, description);
  }

  private static Diagnostic toDiagnostic(SourceLocation location, String message, String text) {
    Range range;
    if (location == null) {
      range = new Range(new Position(0, 0), new Position(0, Math.min(1, text.length())));
    } else {
      Position start = positionAt(location.source().content(), location.offset());
      Position end = positionAt(location.source().content(), location.offset() + location.length());
      if (end.line() == start.line() && end.character() <= start.character()) {
        end = new Position(start.line(), start.character() + 1);
      }
      range = new Range(start, end);
    }
    return new Diagnostic(range, DIAGNOSTIC_ERROR, message, "expanse");
  }

  private static Position positionAt(String text, int requestedOffset) {
    int offset = Math.max(0, Math.min(requestedOffset, text.length()));
    int line = 0;
    int character = 0;
    for (int i = 0; i < offset; i++) {
      char c = text.charAt(i);
      if (c == '\n') {
        line++;
        character = 0;
      } else {
        character++;
      }
    }
    return new Position(line, character);
  }

  private static int offsetAt(String text, int requestedLine, int requestedCharacter) {
    int line = 0;
    int character = 0;
    for (int i = 0; i < text.length(); i++) {
      if (line == requestedLine && character == requestedCharacter) {
        return i;
      }
      char c = text.charAt(i);
      if (c == '\n') {
        if (line == requestedLine) {
          return i;
        }
        line++;
        character = 0;
      } else {
        character++;
      }
    }
    return text.length();
  }

  private static String wordAt(String text, int line, int character) {
    int offset = offsetAt(text, Math.max(0, line), Math.max(0, character));
    if (offset > 0
        && (offset == text.length() || !isIdentifierPart(text.charAt(offset)))
        && isIdentifierPart(text.charAt(offset - 1))) {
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

  private static String fencedSignature(String signature) {
    return "```c\n" + signature + "\n```";
  }

  public record Position(int line, int character) {}

  public record Range(Position start, Position end) {}

  public record Diagnostic(Range range, int severity, String message, String source) {}

  public record CompletionItem(String label, int kind, String detail, String insertText) {}

  public record Hover(String contents) {}

  private record BuiltinFunction(String name, String signature) {}
}
