package com.jedimatt42.expanse.sema;

import com.jedimatt42.expanse.api.ApiRegistry;
import com.jedimatt42.expanse.api.ApiSymbol;
import com.jedimatt42.expanse.ast.AggregateDefinition;
import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.ast.AggregateMember;
import com.jedimatt42.expanse.ast.AssignmentExpression;
import com.jedimatt42.expanse.ast.BinaryExpression;
import com.jedimatt42.expanse.ast.BooleanLiteralExpression;
import com.jedimatt42.expanse.ast.BreakStatement;
import com.jedimatt42.expanse.ast.CallExpression;
import com.jedimatt42.expanse.ast.CaseStatement;
import com.jedimatt42.expanse.ast.CastExpression;
import com.jedimatt42.expanse.ast.CharacterLiteralExpression;
import com.jedimatt42.expanse.ast.CommaExpression;
import com.jedimatt42.expanse.ast.CompoundStatement;
import com.jedimatt42.expanse.ast.ContinueStatement;
import com.jedimatt42.expanse.ast.Declarator;
import com.jedimatt42.expanse.ast.DefaultStatement;
import com.jedimatt42.expanse.ast.EnumConstant;
import com.jedimatt42.expanse.ast.EnumDefinition;
import com.jedimatt42.expanse.ast.Expression;
import com.jedimatt42.expanse.ast.ExpressionForInitializer;
import com.jedimatt42.expanse.ast.ExpressionInitializer;
import com.jedimatt42.expanse.ast.ExpressionStatement;
import com.jedimatt42.expanse.ast.ExternalDeclaration;
import com.jedimatt42.expanse.ast.FloatLiteralExpression;
import com.jedimatt42.expanse.ast.ForStatement;
import com.jedimatt42.expanse.ast.FunctionDefinition;
import com.jedimatt42.expanse.ast.GlobalVariableDeclaration;
import com.jedimatt42.expanse.ast.IdentifierExpression;
import com.jedimatt42.expanse.ast.IfStatement;
import com.jedimatt42.expanse.ast.IndexExpression;
import com.jedimatt42.expanse.ast.InitDeclarator;
import com.jedimatt42.expanse.ast.Initializer;
import com.jedimatt42.expanse.ast.InitializerList;
import com.jedimatt42.expanse.ast.IntegerLiteralExpression;
import com.jedimatt42.expanse.ast.MemberAccessExpression;
import com.jedimatt42.expanse.ast.Parameter;
import com.jedimatt42.expanse.ast.PatternInitializer;
import com.jedimatt42.expanse.ast.PostfixExpression;
import com.jedimatt42.expanse.ast.ReturnStatement;
import com.jedimatt42.expanse.ast.SizeofExpression;
import com.jedimatt42.expanse.ast.SourceMap;
import com.jedimatt42.expanse.ast.Statement;
import com.jedimatt42.expanse.ast.StringLiteralExpression;
import com.jedimatt42.expanse.ast.SwitchStatement;
import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ast.TypeName;
import com.jedimatt42.expanse.ast.TypedefDeclaration;
import com.jedimatt42.expanse.ast.UnaryExpression;
import com.jedimatt42.expanse.ast.VariableDeclaration;
import com.jedimatt42.expanse.ast.VariableDeclarationForInitializer;
import com.jedimatt42.expanse.ast.VariableDeclarationStatement;
import com.jedimatt42.expanse.ast.WhileStatement;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.ir.IrLowerer;
import com.jedimatt42.expanse.ir.ModuleIr;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public final class SemanticAnalyzer {
  private final ApiRegistry apiRegistry = new ApiRegistry();
  private final Map<AggregateKey, AggregateSymbol> aggregates = new LinkedHashMap<>();
  private final Map<String, SemanticType> typeAliases = new LinkedHashMap<>();
  private final Map<String, Integer> enumConstants = new LinkedHashMap<>();
  private final Map<String, FunctionSymbol> functions = new LinkedHashMap<>();
  private final Map<String, VariableSymbol> globals = new LinkedHashMap<>();
  private final Deque<Map<String, VariableSymbol>> scopes = new ArrayDeque<>();
  private final Deque<Object> contextNodes = new ArrayDeque<>();

  private SourceMap sourceMap = SourceMap.empty();
  private XfcConstants.CompileInfo compileInfo = XfcConstants.CompileInfo.now();
  private FunctionSymbol currentFunction;
  private int breakDepth;
  private int loopDepth;

  public ModuleIr analyze(TranslationUnit translationUnit) {
    return analyze(translationUnit, XfcConstants.CompileInfo.now());
  }

  public ModuleIr analyze(TranslationUnit translationUnit, XfcConstants.CompileInfo compileInfo) {
    this.compileInfo = compileInfo;
    aggregates.clear();
    typeAliases.clear();
    enumConstants.clear();
    functions.clear();
    globals.clear();
    scopes.clear();
    contextNodes.clear();
    sourceMap = translationUnit.sourceMap();
    currentFunction = null;
    breakDepth = 0;
    loopDepth = 0;

    collectAggregateHeaders(translationUnit);
    collectTypedefSymbols(translationUnit);
    declareBuiltinEnumConstants();
    collectEnumConstants(translationUnit);
    populateAggregateSymbols(translationUnit);
    validateAggregateValueCycles(translationUnit);
    declareFcApiAggregates();
    declareFcApiFunctions();
    declareBuiltinFunctions();
    collectTopLevelSymbols(translationUnit);

    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      analyzeExternalDeclaration(declaration);
    }

    return new IrLowerer(apiRegistry, compileInfo).lower(translationUnit);
  }

  private void declareFcApiAggregates() {
    SemanticType intTy = SemanticType.scalar("int");
    SemanticType charTy = SemanticType.scalar("char");
    SemanticType uintTy = SemanticType.scalar("int"); // unsigned int → int
    SemanticType charPtr = new SemanticType("char", null, 1, List.of(), null);

    Map<String, SemanticType> m;

    // struct DeviceServiceRoutine { char[8] name; int crubase; unsigned int addr; char unit; int
    // cpuSup; }
    m = new LinkedHashMap<>();
    m.put("name", new SemanticType("char", null, 0, List.of(8), null));
    m.put("crubase", intTy);
    m.put("addr", uintTy);
    m.put("unit", charTy);
    m.put("cpuSup", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "DeviceServiceRoutine"),
        new AggregateSymbol(
            new AggregateKey(AggregateKind.STRUCT, "DeviceServiceRoutine"), Map.copyOf(m)));

    // struct SystemInformation { struct DeviceServiceRoutine* dsrList; struct DeviceServiceRoutine*
    // currentDsr; const char* currentPath; unsigned int vdp_io_buf; int vdp_type; }
    m = new LinkedHashMap<>();
    m.put(
        "dsrList",
        new SemanticType("DeviceServiceRoutine", AggregateKind.STRUCT, 1, List.of(), null));
    m.put(
        "currentDsr",
        new SemanticType("DeviceServiceRoutine", AggregateKind.STRUCT, 1, List.of(), null));
    m.put("currentPath", charPtr);
    m.put("vdp_io_buf", uintTy);
    m.put("vdp_type", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "SystemInformation"),
        new AggregateSymbol(
            new AggregateKey(AggregateKind.STRUCT, "SystemInformation"), Map.copyOf(m)));

    // struct SamsInformation { int next_page; int total_pages; }
    m = new LinkedHashMap<>();
    m.put("next_page", intTy);
    m.put("total_pages", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "SamsInformation"),
        new AggregateSymbol(
            new AggregateKey(AggregateKind.STRUCT, "SamsInformation"), Map.copyOf(m)));

    // struct PAB { unsigned char OpCode; unsigned char Status; unsigned int VDPBuffer;
    //     unsigned char RecordLength; unsigned char CharCount; unsigned int RecordNumber;
    //     unsigned char ScreenOffset; unsigned char NameLength; char* pName; }
    m = new LinkedHashMap<>();
    m.put("OpCode", charTy);
    m.put("Status", charTy);
    m.put("VDPBuffer", uintTy);
    m.put("RecordLength", charTy);
    m.put("CharCount", charTy);
    m.put("RecordNumber", uintTy);
    m.put("ScreenOffset", charTy);
    m.put("NameLength", charTy);
    m.put("pName", charPtr);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "PAB"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "PAB"), Map.copyOf(m)));

    // struct AddInfo { unsigned int buffer; unsigned int first_sector; unsigned char flags;
    //     unsigned char recs_per_sec; unsigned char eof_offset; unsigned char rec_length; unsigned
    // int records; }
    m = new LinkedHashMap<>();
    m.put("buffer", uintTy);
    m.put("first_sector", uintTy);
    m.put("flags", charTy);
    m.put("recs_per_sec", charTy);
    m.put("eof_offset", charTy);
    m.put("rec_length", charTy);
    m.put("records", uintTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "AddInfo"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "AddInfo"), Map.copyOf(m)));

    // struct DirEntry { char[11] name; int type; int sectors; int reclen;
    //     char ts_hour; char ts_min; char ts_second; int ts_year; char ts_month; char ts_day; }
    m = new LinkedHashMap<>();
    m.put("name", new SemanticType("char", null, 0, List.of(11), null));
    m.put("type", intTy);
    m.put("sectors", intTy);
    m.put("reclen", intTy);
    m.put("ts_hour", charTy);
    m.put("ts_min", charTy);
    m.put("ts_second", charTy);
    m.put("ts_year", intTy);
    m.put("ts_month", charTy);
    m.put("ts_day", charTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "DirEntry"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "DirEntry"), Map.copyOf(m)));

    // struct VolInfo { char[11] volname; int total; int available;
    //     char timestamps; struct DeviceServiceRoutine* dsr; }
    m = new LinkedHashMap<>();
    m.put("volname", new SemanticType("char", null, 0, List.of(11), null));
    m.put("total", intTy);
    m.put("available", intTy);
    m.put("timestamps", charTy);
    m.put(
        "dsr", new SemanticType("DeviceServiceRoutine", AggregateKind.STRUCT, 1, List.of(), null));
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "VolInfo"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "VolInfo"), Map.copyOf(m)));

    // struct DateTime { unsigned int year; unsigned char month; unsigned char day;
    //     unsigned char hours; unsigned char minutes; unsigned char seconds; unsigned char pm;
    // unsigned char dayOfWeek; }
    m = new LinkedHashMap<>();
    m.put("year", uintTy);
    m.put("month", charTy);
    m.put("day", charTy);
    m.put("hours", charTy);
    m.put("minutes", charTy);
    m.put("seconds", charTy);
    m.put("pm", charTy);
    m.put("dayOfWeek", charTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "DateTime"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "DateTime"), Map.copyOf(m)));

    // struct LpcPlaybackCtx { char* addr; int remaining; }
    m = new LinkedHashMap<>();
    m.put("addr", charPtr);
    m.put("remaining", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "LpcPlaybackCtx"),
        new AggregateSymbol(
            new AggregateKey(AggregateKind.STRUCT, "LpcPlaybackCtx"), Map.copyOf(m)));

    // struct MouseData { char mx; char my; char buttons; int pointerx; int pointery; }
    m = new LinkedHashMap<>();
    m.put("mx", charTy);
    m.put("my", charTy);
    m.put("buttons", charTy);
    m.put("pointerx", intTy);
    m.put("pointery", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "MouseData"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "MouseData"), Map.copyOf(m)));

    // struct SocketBuffer { unsigned int socket_id; char[256] buffer; int available;
    //     char[256] lastline; int loaded; int tls; }
    m = new LinkedHashMap<>();
    m.put("socket_id", uintTy);
    m.put("buffer", new SemanticType("char", null, 0, List.of(256), null));
    m.put("available", intTy);
    m.put("lastline", new SemanticType("char", null, 0, List.of(256), null));
    m.put("loaded", intTy);
    m.put("tls", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "SocketBuffer"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "SocketBuffer"), Map.copyOf(m)));

    // struct List { char* addr; char* end; char* ceiling; }
    m = new LinkedHashMap<>();
    m.put("addr", charPtr);
    m.put("end", charPtr);
    m.put("ceiling", charPtr);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "List"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "List"), Map.copyOf(m)));

    // struct ListEntry { int length; char data[]; }
    m = new LinkedHashMap<>();
    m.put("length", intTy);
    m.put("data", new SemanticType("char", null, 0, List.of(1), null));
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "ListEntry"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "ListEntry"), Map.copyOf(m)));

    // struct GfxInformation { int isPal; int vdp_type; int mode; int width; int height;
    //     int physical_width; int physical_height; int colors; int color_model;
    //     int sprite_count; int display_page; int draw_page; int page_count;
    //     int capabilities; int image_addr; int pattern_addr; int color_addr;
    //     int sprite_addr; int sprite_pattern_addr; }
    m = new LinkedHashMap<>();
    m.put("isPal", intTy);
    m.put("vdp_type", intTy);
    m.put("mode", intTy);
    m.put("width", intTy);
    m.put("height", intTy);
    m.put("physical_width", intTy);
    m.put("physical_height", intTy);
    m.put("colors", intTy);
    m.put("color_model", intTy);
    m.put("sprite_count", intTy);
    m.put("display_page", intTy);
    m.put("draw_page", intTy);
    m.put("page_count", intTy);
    m.put("capabilities", intTy);
    m.put("image_addr", intTy);
    m.put("pattern_addr", intTy);
    m.put("color_addr", intTy);
    m.put("sprite_addr", intTy);
    m.put("sprite_pattern_addr", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "GfxInformation"),
        new AggregateSymbol(
            new AggregateKey(AggregateKind.STRUCT, "GfxInformation"), Map.copyOf(m)));

    // struct GfxSpriteStatus { int collision; int fifth_sprite; int overflow; }
    m = new LinkedHashMap<>();
    m.put("collision", intTy);
    m.put("fifth_sprite", intTy);
    m.put("overflow", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "GfxSpriteStatus"),
        new AggregateSymbol(
            new AggregateKey(AggregateKind.STRUCT, "GfxSpriteStatus"), Map.copyOf(m)));

    // struct GfxCopy { int source_page; int destination_page; int x1; int y1; int x2;
    //     int y2; int destination_x; int destination_y; int op; }
    m = new LinkedHashMap<>();
    m.put("source_page", intTy);
    m.put("destination_page", intTy);
    m.put("x1", intTy);
    m.put("y1", intTy);
    m.put("x2", intTy);
    m.put("y2", intTy);
    m.put("destination_x", intTy);
    m.put("destination_y", intTy);
    m.put("op", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "GfxCopy"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "GfxCopy"), Map.copyOf(m)));

    // struct F18aGpuInfo { int version; unsigned int free_addr; unsigned int vector_table;
    //     unsigned int user_vector_table; }
    m = new LinkedHashMap<>();
    m.put("version", intTy);
    m.put("free_addr", uintTy);
    m.put("vector_table", uintTy);
    m.put("user_vector_table", uintTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "F18aGpuInfo"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "F18aGpuInfo"), Map.copyOf(m)));

    // struct GpuCall { unsigned char func; unsigned char status;
    //     unsigned int arg[6]; unsigned int result[6]; }
    m = new LinkedHashMap<>();
    m.put("func", charTy);
    m.put("status", charTy);
    m.put("arg", new SemanticType("int", null, 0, List.of(6), null));
    m.put("result", new SemanticType("int", null, 0, List.of(6), null));
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "GpuCall"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "GpuCall"), Map.copyOf(m)));

    // struct tui_widget { int type; int x; int y; int w; int h; char flags;
    //     struct tui_window* parent; struct tui_widget* next; }
    SemanticType tuiWindowPtr =
        new SemanticType("tui_window", AggregateKind.STRUCT, 1, List.of(), null);
    SemanticType tuiWidgetPtr =
        new SemanticType("tui_widget", AggregateKind.STRUCT, 1, List.of(), null);
    m = new LinkedHashMap<>();
    m.put("type", intTy);
    m.put("x", intTy);
    m.put("y", intTy);
    m.put("w", intTy);
    m.put("h", intTy);
    m.put("flags", charTy);
    m.put("parent", tuiWindowPtr);
    m.put("next", tuiWidgetPtr);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "tui_widget"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "tui_widget"), Map.copyOf(m)));

    // struct tui_window { int x; int y; int w; int h; int cx; int cy; int cw; int ch;
    //     int fg; int bg; char border_flags; char title[41];
    //     struct tui_widget* children; struct tui_widget* focus; struct tui_window* next; }
    m = new LinkedHashMap<>();
    m.put("x", intTy);
    m.put("y", intTy);
    m.put("w", intTy);
    m.put("h", intTy);
    m.put("cx", intTy);
    m.put("cy", intTy);
    m.put("cw", intTy);
    m.put("ch", intTy);
    m.put("fg", intTy);
    m.put("bg", intTy);
    m.put("border_flags", charTy);
    m.put("title", new SemanticType("char", null, 0, List.of(41), null));
    m.put("children", tuiWidgetPtr);
    m.put("focus", tuiWidgetPtr);
    m.put("next", tuiWindowPtr);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "tui_window"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "tui_window"), Map.copyOf(m)));

    // struct tui_event { int type; struct tui_widget* widget; int key; int mx; int my;
    //     int buttons; }
    m = new LinkedHashMap<>();
    m.put("type", intTy);
    m.put("widget", tuiWidgetPtr);
    m.put("key", intTy);
    m.put("mx", intTy);
    m.put("my", intTy);
    m.put("buttons", intTy);
    aggregates.putIfAbsent(
        new AggregateKey(AggregateKind.STRUCT, "tui_event"),
        new AggregateSymbol(new AggregateKey(AggregateKind.STRUCT, "tui_event"), Map.copyOf(m)));
  }

  private void declareFcApiFunctions() {
    for (ApiSymbol api : apiRegistry.symbols()) {
      if (api.unsupported()) {
        continue;
      }
      List<SemanticType> paramTypes = new ArrayList<>();
      for (String paramTypeString : api.parameterTypes()) {
        SemanticType ty = parseApiType(paramTypeString);
        paramTypes.add(ty);
        forwardDeclareApiStructs(ty);
      }
      SemanticType returnType = parseApiType(api.returnType());
      forwardDeclareApiStructs(returnType);
      FunctionType functionType = new FunctionType(returnType, List.copyOf(paramTypes));
      functions.put(api.name(), new FunctionSymbol(api.name(), functionType, false));
    }
  }

  private void forwardDeclareApiStructs(SemanticType type) {
    if (type.funcptrReturnType() != null) {
      forwardDeclareApiStructs(type.funcptrReturnType());
    }
    for (SemanticType pt : type.funcptrParamTypes()) {
      forwardDeclareApiStructs(pt);
    }
    AggregateKey key = type.aggregateKey();
    if (key != null && !aggregates.containsKey(key)) {
      aggregates.put(key, new AggregateSymbol(key, new LinkedHashMap<>()));
    }
  }

  private void declareBuiltinFunctions() {
    SemanticType intType = SemanticType.scalar("int");
    SemanticType handleType = new SemanticType("handle", null, 0, List.of(), null);
    SemanticType handlePtrType = new SemanticType("handle", null, 1, List.of(), null);
    SemanticType voidType = SemanticType.scalar("void");

    functions.put(
        "sams_malloc",
        new FunctionSymbol(
            "sams_malloc", new FunctionType(intType, List.of(intType, handlePtrType)), false));
    functions.put(
        "sams_calloc",
        new FunctionSymbol(
            "sams_calloc",
            new FunctionType(intType, List.of(intType, intType, handlePtrType)),
            false));
    functions.put(
        "sams_free",
        new FunctionSymbol("sams_free", new FunctionType(intType, List.of(handlePtrType)), false));

    functions.put(
        "cru_set",
        new FunctionSymbol("cru_set", new FunctionType(voidType, List.of(intType)), false));
    functions.put(
        "cru_clear",
        new FunctionSymbol("cru_clear", new FunctionType(voidType, List.of(intType)), false));
    functions.put(
        "cru_test",
        new FunctionSymbol(
            "cru_test", new FunctionType(SemanticType.scalar("bool"), List.of(intType)), false));
    functions.put(
        "cru_write",
        new FunctionSymbol(
            "cru_write", new FunctionType(voidType, List.of(intType, intType, intType)), false));
    functions.put(
        "cru_read",
        new FunctionSymbol(
            "cru_read", new FunctionType(intType, List.of(intType, intType)), false));

    functions.put(
        "vdp_set_address",
        new FunctionSymbol("vdp_set_address", new FunctionType(voidType, List.of(intType)), false));
    functions.put(
        "vdp_set_address_write",
        new FunctionSymbol(
            "vdp_set_address_write", new FunctionType(voidType, List.of(intType)), false));
    functions.put(
        "vdp_set_register",
        new FunctionSymbol(
            "vdp_set_register",
            new FunctionType(
                voidType, List.of(SemanticType.scalar("char"), SemanticType.scalar("char"))),
            false));
    functions.put(
        "vdp_write_byte",
        new FunctionSymbol(
            "vdp_write_byte",
            new FunctionType(voidType, List.of(SemanticType.scalar("char"))),
            false));
    functions.put(
        "vdp_read_byte",
        new FunctionSymbol(
            "vdp_read_byte", new FunctionType(SemanticType.scalar("char"), List.of()), false));
    functions.put(
        "vdp_status",
        new FunctionSymbol(
            "vdp_status", new FunctionType(SemanticType.scalar("char"), List.of()), false));

    SemanticType charPtrType = new SemanticType("char", null, 1, List.of(), null);
    functions.put(
        "vdp_write_bytes",
        new FunctionSymbol(
            "vdp_write_bytes", new FunctionType(voidType, List.of(intType, charPtrType)), false));
    functions.put(
        "vdp_read_bytes",
        new FunctionSymbol(
            "vdp_read_bytes", new FunctionType(voidType, List.of(intType, charPtrType)), false));
  }

  private void collectAggregateHeaders(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      withNode(
          declaration,
          () -> {
            if (declaration instanceof AggregateDefinition aggregateDefinition) {
              declareAggregateHeader(aggregateDefinition.kind(), aggregateDefinition.name());
            } else if (declaration instanceof TypedefDeclaration typedefDeclaration
                && typedefDeclaration.aggregateDefinition() != null) {
              AggregateDefinition aggregateDefinition = typedefDeclaration.aggregateDefinition();
              declareAggregateHeader(
                  aggregateDefinition.kind(), effectiveAggregateName(typedefDeclaration));
            }
          });
    }
  }

  private void collectTypedefSymbols(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      withNode(
          declaration,
          () -> {
            if (declaration instanceof TypedefDeclaration typedefDeclaration) {
              declareTypedef(typedefDeclaration);
            }
          });
    }
  }

  private void populateAggregateSymbols(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      withNode(
          declaration,
          () -> {
            if (declaration instanceof AggregateDefinition aggregateDefinition) {
              populateAggregateSymbol(
                  aggregateDefinition.kind(),
                  aggregateDefinition.name(),
                  aggregateDefinition.members());
            } else if (declaration instanceof TypedefDeclaration typedefDeclaration
                && typedefDeclaration.aggregateDefinition() != null) {
              AggregateDefinition aggregateDefinition = typedefDeclaration.aggregateDefinition();
              populateAggregateSymbol(
                  aggregateDefinition.kind(),
                  effectiveAggregateName(typedefDeclaration),
                  aggregateDefinition.members());
            }
          });
    }
  }

  private void validateAggregateValueCycles(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      withNode(
          declaration,
          () -> {
            if (declaration instanceof AggregateDefinition aggregateDefinition) {
              AggregateKey key =
                  new AggregateKey(aggregateDefinition.kind(), aggregateDefinition.name());
              validateAggregateValueCycle(key, key, new HashSet<>());
            } else if (declaration instanceof TypedefDeclaration typedefDeclaration
                && typedefDeclaration.aggregateDefinition() != null) {
              AggregateDefinition aggregateDefinition = typedefDeclaration.aggregateDefinition();
              AggregateKey key =
                  new AggregateKey(
                      aggregateDefinition.kind(), effectiveAggregateName(typedefDeclaration));
              validateAggregateValueCycle(key, key, new HashSet<>());
            }
          });
    }
  }

  private void validateAggregateValueCycle(
      AggregateKey root, AggregateKey current, Set<AggregateKey> visiting) {
    AggregateSymbol aggregate = aggregates.get(current);
    if (aggregate == null || !visiting.add(current)) {
      return;
    }
    for (SemanticType memberType : aggregate.members().values()) {
      if (!memberType.isAggregateValue()) {
        continue;
      }
      AggregateKey memberKey = memberType.aggregateKey();
      if (root.equals(memberKey)) {
        throw error(
            root.describe()
                + " contains itself by value through member type "
                + memberKey.describe());
      }
      validateAggregateValueCycle(root, memberKey, visiting);
    }
    visiting.remove(current);
  }

  private void declareBuiltinEnumConstants() {
    for (Map.Entry<String, Integer> entry : VocabConstants.getConstants().entrySet()) {
      String name = entry.getKey();
      if (enumConstants.containsKey(name)) {
        continue;
      }
      if (globals.containsKey(name)) {
        throw error("built-in enum constant '" + name + "' conflicts with global variable");
      }
      if (functions.containsKey(name)) {
        throw error("built-in enum constant '" + name + "' conflicts with function");
      }
      enumConstants.put(name, entry.getValue());
    }
    for (Map.Entry<String, Integer> entry : KscanConstants.getConstants().entrySet()) {
      String name = entry.getKey();
      if (enumConstants.containsKey(name)) {
        continue;
      }
      if (globals.containsKey(name)) {
        throw error("built-in enum constant '" + name + "' conflicts with global variable");
      }
      if (functions.containsKey(name)) {
        throw error("built-in enum constant '" + name + "' conflicts with function");
      }
      enumConstants.put(name, entry.getValue());
    }
    for (Map.Entry<String, Integer> entry : XfcConstants.integerConstants(compileInfo).entrySet()) {
      enumConstants.put(entry.getKey(), entry.getValue());
    }
  }

  private void collectEnumConstants(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      withNode(
          declaration,
          () -> {
            if (declaration instanceof EnumDefinition enumDefinition) {
              declareEnumConstants(enumDefinition);
            }
          });
    }
  }

  private void declareEnumConstants(EnumDefinition enumDefinition) {
    int nextValue = 0;
    for (EnumConstant constant : enumDefinition.constants()) {
      String name = constant.name();
      if (XfcConstants.isBuiltinName(name)) {
        throw error("enum constant '" + name + "' conflicts with built-in constant '" + name + "'");
      }
      if (enumConstants.containsKey(name)) {
        throw error("enum constant '" + name + "' is defined more than once");
      }
      if (globals.containsKey(name)) {
        throw error("enum constant '" + name + "' conflicts with global variable '" + name + "'");
      }
      if (functions.containsKey(name)) {
        throw error("enum constant '" + name + "' conflicts with function '" + name + "'");
      }
      if (constant.value() != null) {
        if (containsSizeofExpression(constant.value())) {
          throw error("enum constant '" + name + "' may not use sizeof");
        }
        if (!isConstantExpression(constant.value())) {
          throw error("enum constant '" + name + "' must have a constant expression value");
        }
        nextValue = evaluateConstantInt(constant.value());
      }
      enumConstants.put(name, nextValue);
      nextValue++;
    }
  }

  private boolean containsSizeofExpression(Expression expression) {
    if (expression instanceof SizeofExpression) {
      return true;
    }
    if (expression instanceof UnaryExpression unary) {
      return containsSizeofExpression(unary.operand());
    }
    if (expression instanceof BinaryExpression binary) {
      return containsSizeofExpression(binary.left()) || containsSizeofExpression(binary.right());
    }
    if (expression instanceof AssignmentExpression assignment) {
      return containsSizeofExpression(assignment.target())
          || containsSizeofExpression(assignment.value());
    }
    if (expression instanceof CallExpression call) {
      return containsSizeofExpression(call.callee())
          || call.arguments().stream().anyMatch(this::containsSizeofExpression);
    }
    if (expression instanceof IndexExpression index) {
      return containsSizeofExpression(index.target()) || containsSizeofExpression(index.index());
    }
    if (expression instanceof MemberAccessExpression member) {
      return containsSizeofExpression(member.target());
    }
    if (expression instanceof CommaExpression comma) {
      return comma.expressions().stream().anyMatch(this::containsSizeofExpression);
    }
    if (expression instanceof CastExpression cast) {
      return containsSizeofExpression(cast.expression());
    }
    if (expression instanceof PostfixExpression postfix) {
      return containsSizeofExpression(postfix.operand());
    }
    return false;
  }

  private boolean isConstantExpression(Expression expression) {
    if (expression instanceof IntegerLiteralExpression
        || expression instanceof CharacterLiteralExpression
        || expression instanceof BooleanLiteralExpression) {
      return true;
    }
    if (expression instanceof IdentifierExpression identifier) {
      return enumConstants.containsKey(identifier.name())
          || XfcConstants.isIntegerConstant(identifier.name());
    }
    if (expression instanceof CastExpression cast) {
      return isConstantExpression(cast.expression());
    }
    if (expression instanceof UnaryExpression unary) {
      if (unary.operator().equals("+")
          || unary.operator().equals("-")
          || unary.operator().equals("!")
          || unary.operator().equals("~")) {
        return isConstantExpression(unary.operand());
      }
      return false;
    }
    if (expression instanceof BinaryExpression binary) {
      return isConstantExpression(binary.left()) && isConstantExpression(binary.right());
    }
    return false;
  }

  private int evaluateConstantInt(Expression expression) {
    if (expression instanceof IntegerLiteralExpression integerLiteral) {
      return parseIntegerLiteral(integerLiteral.lexeme());
    }
    if (expression instanceof CharacterLiteralExpression characterLiteral) {
      return parseCharacterLiteral(characterLiteral.lexeme());
    }
    if (expression instanceof BooleanLiteralExpression booleanLiteral) {
      return booleanLiteral.value() ? 1 : 0;
    }
    if (expression instanceof IdentifierExpression identifier) {
      Integer value = resolveBuiltinIntConstant(identifier);
      if (value != null) {
        return value;
      }
      throw error("unsupported expression in enum constant");
    }
    if (expression instanceof CastExpression cast) {
      return evaluateConstantInt(cast.expression());
    }
    if (expression instanceof UnaryExpression unary) {
      int operand = evaluateConstantInt(unary.operand());
      return switch (unary.operator()) {
        case "+" -> operand;
        case "-" -> -operand;
        case "!" -> operand == 0 ? 1 : 0;
        case "~" -> ~operand;
        default -> throw error("unsupported unary operator in enum constant");
      };
    }
    if (expression instanceof BinaryExpression binary) {
      int left = evaluateConstantInt(binary.left());
      int right = evaluateConstantInt(binary.right());
      return switch (binary.operator()) {
        case "+" -> left + right;
        case "-" -> left - right;
        case "*" -> left * right;
        case "/" -> right == 0 ? 0 : left / right;
        case "%" -> right == 0 ? 0 : left % right;
        case "<" -> left < right ? 1 : 0;
        case "<=" -> left <= right ? 1 : 0;
        case ">" -> left > right ? 1 : 0;
        case ">=" -> left >= right ? 1 : 0;
        case "==" -> left == right ? 1 : 0;
        case "!=" -> left != right ? 1 : 0;
        case "&&" -> left != 0 && right != 0 ? 1 : 0;
        case "||" -> left != 0 || right != 0 ? 1 : 0;
        case "&" -> left & right;
        case "|" -> left | right;
        case "^" -> left ^ right;
        case "<<" -> left << right;
        case ">>" -> left >> right;
        default -> throw error("unsupported binary operator in enum constant");
      };
    }
    throw error("unsupported expression in enum constant");
  }

  private void declareAggregateHeader(AggregateKind kind, String name) {
    AggregateKey key = new AggregateKey(kind, name);
    if (aggregates.putIfAbsent(key, new AggregateSymbol(key, new LinkedHashMap<>())) != null) {
      throw error(key.describe() + " is defined more than once");
    }
  }

  private void populateAggregateSymbol(
      AggregateKind kind, String name, List<AggregateMember> aggregateMembers) {
    AggregateKey key = new AggregateKey(kind, name);
    Map<String, SemanticType> members = new LinkedHashMap<>();
    for (AggregateMember member : aggregateMembers) {
      SemanticType type = buildVariableType(member.type(), member.declarator());
      validateTypeReference(type, "aggregate member '" + member.declarator().name() + "'");
      validateVariableType(type, member.declarator().name(), "aggregate member");
      if (type.isAggregateValue() && key.equals(type.aggregateKey())) {
        throw error(
            "aggregate member '"
                + member.declarator().name()
                + "' may not contain its own aggregate type by value");
      }
      if (members.putIfAbsent(member.declarator().name(), type) != null) {
        throw error(
            key.describe()
                + " member '"
                + member.declarator().name()
                + "' is declared more than once");
      }
    }
    aggregates.put(key, new AggregateSymbol(key, Map.copyOf(members)));
  }

  private void declareTypedef(TypedefDeclaration typedefDeclaration) {
    if (typeAliases.containsKey(typedefDeclaration.name())) {
      throw error("typedef '" + typedefDeclaration.name() + "' is defined more than once");
    }

    TypeName type = typedefDeclaration.type();
    if (typedefDeclaration.aggregateDefinition() != null) {
      AggregateDefinition aggregateDefinition = typedefDeclaration.aggregateDefinition();
      type =
          new TypeName(
              effectiveAggregateName(typedefDeclaration),
              aggregateDefinition.kind(),
              null,
              typedefDeclaration.type().pointerDepth(),
              typedefDeclaration.type().arrayLengths());
    }

    SemanticType resolved = resolveTypeName(type, new HashSet<>());
    validateTypeReference(resolved, "typedef '" + typedefDeclaration.name() + "'");
    typeAliases.put(typedefDeclaration.name(), resolved);
  }

  private String effectiveAggregateName(TypedefDeclaration typedefDeclaration) {
    AggregateDefinition aggregateDefinition = typedefDeclaration.aggregateDefinition();
    return aggregateDefinition.name().isEmpty()
        ? typedefDeclaration.name()
        : aggregateDefinition.name();
  }

  private void collectTopLevelSymbols(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      withNode(
          declaration,
          () -> {
            if (declaration instanceof FunctionDefinition functionDefinition) {
              if (apiRegistry.isKnown(functionDefinition.name())) {
                throw error("FC API '" + functionDefinition.name() + "' may not be redefined");
              }
              validateFunctionParameterCount(
                  functionDefinition.name(), functionDefinition.parameters().size());
              declareFunction(
                  functionDefinition.name(),
                  buildFunctionType(
                      functionDefinition.returnType(),
                      functionDefinition.pointerDepth(),
                      functionDefinition.parameters()),
                  true);
            } else if (declaration instanceof GlobalVariableDeclaration globalVariableDeclaration) {
              declareGlobalVariableDeclaration(globalVariableDeclaration.declaration());
            }
          });
    }
  }

  private SemanticType parseApiType(String typeString) {
    if (typeString.startsWith("funcptr<")) {
      int angleClose = findMatchingAngle(typeString, 7);
      if (angleClose < 0) {
        throw new IllegalStateException("Invalid funcptr type in API signature: " + typeString);
      }
      String inner = typeString.substring(8, angleClose);
      int parenOpen = inner.indexOf('(');
      if (parenOpen < 0) {
        throw new IllegalStateException("Missing parameter list in funcptr type: " + typeString);
      }
      String retTypeStr = inner.substring(0, parenOpen).trim();
      SemanticType retType = parseApiType(retTypeStr);
      String paramsStr = inner.substring(parenOpen + 1, inner.length() - 1).trim();
      List<SemanticType> paramTypes = new ArrayList<>();
      if (!paramsStr.isEmpty()) {
        for (String param : splitApiParams(paramsStr)) {
          paramTypes.add(parseApiType(param.trim()));
        }
      }
      return SemanticType.funcptr(retType, List.copyOf(paramTypes));
    }
    int pointerDepth = 0;
    String base = typeString;
    while (base.endsWith("*")) {
      pointerDepth++;
      base = base.substring(0, base.length() - 1);
    }
    base = base.trim();
    if (base.equals("unsigned")) {
      base = "int";
    }

    AggregateKind kind = null;
    if (base.startsWith("struct ")) {
      kind = AggregateKind.STRUCT;
      base = base.substring(7);
    } else if (base.startsWith("union ")) {
      kind = AggregateKind.UNION;
      base = base.substring(6);
    }

    return new SemanticType(base, kind, pointerDepth, List.of(), null);
  }

  private static List<String> splitApiParams(String paramsStr) {
    List<String> result = new ArrayList<>();
    int depth = 0;
    int start = 0;
    for (int i = 0; i < paramsStr.length(); i++) {
      char c = paramsStr.charAt(i);
      if (c == '<' || c == '(') {
        depth++;
      } else if (c == '>' || c == ')') {
        depth--;
      } else if (c == ',' && depth == 0) {
        result.add(paramsStr.substring(start, i).trim());
        start = i + 1;
      }
    }
    result.add(paramsStr.substring(start).trim());
    return result;
  }

  private static int findMatchingAngle(String s, int openPos) {
    int depth = 1;
    for (int i = openPos + 1; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '<') depth++;
      else if (c == '>') {
        depth--;
        if (depth == 0) return i;
      }
    }
    return -1;
  }

  private void analyzeExternalDeclaration(ExternalDeclaration declaration) {
    withNode(declaration, () -> analyzeExternalDeclarationNode(declaration));
  }

  private void analyzeExternalDeclarationNode(ExternalDeclaration declaration) {
    if (declaration instanceof FunctionDefinition functionDefinition) {
      analyzeFunctionDefinition(functionDefinition);
    } else if (declaration instanceof GlobalVariableDeclaration globalVariableDeclaration) {
      analyzeVariableDeclaration(globalVariableDeclaration.declaration(), true);
    }
  }

  private void declareGlobalVariableDeclaration(VariableDeclaration declaration) {
    for (InitDeclarator initDeclarator : declaration.declarators()) {
      SemanticType type = buildVariableType(declaration.type(), initDeclarator.declarator());
      validateTypeReference(type, "global variable '" + initDeclarator.declarator().name() + "'");
      validateVariableType(type, initDeclarator.declarator().name(), "global variable");
      declareGlobal(initDeclarator.declarator().name(), type);
    }
  }

  private void analyzeFunctionDefinition(FunctionDefinition definition) {
    validateFunctionParameterCount(definition.name(), definition.parameters().size());
    if (definition.gpuText() != null) {
      validateGpuFunctionDefinition(definition);
    }
    FunctionSymbol function = functions.get(definition.name());
    currentFunction = function;
    pushScope();

    for (Parameter parameter : definition.parameters()) {
      SemanticType parameterType =
          buildVariableType(parameter.type(), parameter.declarator()).decayIfNeeded(true);
      validateTypeReference(parameterType, "parameter '" + parameter.declarator().name() + "'");
      validateParameterType(parameterType, parameter.declarator().name());
      declareLocal(parameter.declarator().name(), parameterType, false);
    }

    if (definition.asmText() == null && definition.gpuText() == null) {
      analyzeCompoundStatement(definition.body(), false, null);
    }

    popScope();
    currentFunction = null;
  }

  private void validateGpuFunctionDefinition(FunctionDefinition definition) {
    TypeName returnType = definition.returnType();
    boolean isInt = "int".equals(returnType.name());
    boolean isVoid = "void".equals(returnType.name());
    if ((!isInt && !isVoid) || returnType.pointerDepth() != 0 || definition.pointerDepth() != 0) {
      throw error(
          "@gpu function '"
              + definition.name()
              + "' must return int or void and cannot use pointer return types");
    }
    if (definition.parameters().size() > 6) {
      throw error(
          "@gpu function '"
              + definition.name()
              + "' has "
              + definition.parameters().size()
              + " parameters; the GPU mailbox supports at most 6 arguments");
    }
    for (Parameter parameter : definition.parameters()) {
      SemanticType parameterType =
          buildVariableType(parameter.type(), parameter.declarator()).decayIfNeeded(true);
      boolean gpuScalar =
          parameterType.pointerDepth() == 0
              && parameterType.aggregateKind() == null
              && ("int".equals(parameterType.name())
                  || "char".equals(parameterType.name())
                  || "bool".equals(parameterType.name()));
      if (!gpuScalar) {
        throw error(
            "@gpu function '"
                + definition.name()
                + "' parameter '"
                + parameter.declarator().name()
                + "' must be int, char, or bool; the GPU mailbox passes 16-bit values only");
      }
    }
  }

  private void analyzeCompoundStatement(
      CompoundStatement compoundStatement, boolean createScope, SwitchContext switchContext) {
    if (createScope) {
      pushScope();
    }

    boolean reachable = true;
    for (Statement statement : compoundStatement.statements()) {
      if (!reachable
          && !(statement instanceof CaseStatement || statement instanceof DefaultStatement)) {
        throw error("unreachable statement");
      }
      analyzeStatement(statement, switchContext);
      if (statement instanceof ReturnStatement
          || statement instanceof BreakStatement
          || statement instanceof ContinueStatement) {
        reachable = false;
      } else if (statement instanceof CaseStatement || statement instanceof DefaultStatement) {
        reachable = true;
      }
    }

    if (createScope) {
      popScope();
    }
  }

  private void analyzeStatement(Statement statement, SwitchContext switchContext) {
    withNode(statement, () -> analyzeStatementNode(statement, switchContext));
  }

  private void analyzeStatementNode(Statement statement, SwitchContext switchContext) {
    if (statement instanceof CompoundStatement compoundStatement) {
      analyzeCompoundStatement(compoundStatement, true, switchContext);
      return;
    }
    if (statement instanceof IfStatement ifStatement) {
      requireConditionType(analyzeExpression(ifStatement.condition(), true), "if condition");
      analyzeStatement(ifStatement.thenBranch(), switchContext);
      if (ifStatement.elseBranch() != null) {
        analyzeStatement(ifStatement.elseBranch(), switchContext);
      }
      return;
    }
    if (statement instanceof SwitchStatement switchStatement) {
      ExpressionInfo expression = analyzeExpression(switchStatement.expression(), true);
      if (!expression.type().isNumeric()) {
        throw error("switch expression must be numeric");
      }
      breakDepth++;
      analyzeStatement(switchStatement.body(), new SwitchContext());
      breakDepth--;
      return;
    }
    if (statement instanceof CaseStatement caseStatement) {
      if (switchContext == null) {
        throw error("case used outside of a switch");
      }
      ExpressionInfo value = analyzeExpression(caseStatement.value(), true);
      if (!value.type().isNumeric()) {
        throw error("case value must be an integer constant expression");
      }
      int constant = evaluateCaseValue(caseStatement.value());
      if (!switchContext.caseValues.add(constant)) {
        throw error("duplicate case value " + constant);
      }
      analyzeStatement(caseStatement.statement(), switchContext);
      return;
    }
    if (statement instanceof DefaultStatement defaultStatement) {
      if (switchContext == null) {
        throw error("default used outside of a switch");
      }
      if (switchContext.hasDefault) {
        throw error("switch may contain only one default label");
      }
      switchContext.hasDefault = true;
      analyzeStatement(defaultStatement.statement(), switchContext);
      return;
    }
    if (statement instanceof WhileStatement whileStatement) {
      requireConditionType(analyzeExpression(whileStatement.condition(), true), "while condition");
      breakDepth++;
      loopDepth++;
      analyzeStatement(whileStatement.body(), switchContext);
      loopDepth--;
      breakDepth--;
      return;
    }
    if (statement instanceof ForStatement forStatement) {
      pushScope();
      if (forStatement.initializer()
          instanceof VariableDeclarationForInitializer variableInitializer) {
        analyzeVariableDeclaration(variableInitializer.declaration(), false);
      } else if (forStatement.initializer()
          instanceof ExpressionForInitializer expressionInitializer) {
        analyzeExpression(expressionInitializer.expression(), true);
      }
      if (forStatement.condition() != null) {
        requireConditionType(analyzeExpression(forStatement.condition(), true), "for condition");
      }
      if (forStatement.update() != null) {
        analyzeExpression(forStatement.update(), true);
      }
      breakDepth++;
      loopDepth++;
      analyzeStatement(forStatement.body(), switchContext);
      loopDepth--;
      breakDepth--;
      popScope();
      return;
    }
    if (statement instanceof ReturnStatement returnStatement) {
      analyzeReturnStatement(returnStatement);
      return;
    }
    if (statement instanceof BreakStatement) {
      if (breakDepth == 0) {
        throw error("break used outside of a loop or switch");
      }
      return;
    }
    if (statement instanceof ContinueStatement) {
      if (loopDepth == 0) {
        throw error("continue used outside of a loop");
      }
      return;
    }
    if (statement instanceof ExpressionStatement expressionStatement) {
      if (expressionStatement.expression() != null) {
        analyzeExpression(expressionStatement.expression(), true);
      }
      return;
    }
    if (statement instanceof VariableDeclarationStatement variableDeclarationStatement) {
      analyzeVariableDeclaration(variableDeclarationStatement.declaration(), false);
    }
  }

  private void analyzeReturnStatement(ReturnStatement returnStatement) {
    SemanticType returnType = currentFunction.type().returnType();
    if (returnType.isPlainVoid()) {
      if (returnStatement.expression() != null) {
        throw error("void function may not return a value");
      }
      return;
    }

    if (returnStatement.expression() == null) {
      throw error("non-void function must return a value");
    }

    ExpressionInfo value = analyzeExpression(returnStatement.expression(), true);
    requireAssignable(returnType, value.type(), "return value");
  }

  private int evaluateCaseValue(Expression expression) {
    if (expression instanceof IntegerLiteralExpression integerLiteralExpression) {
      return parseIntegerLiteral(integerLiteralExpression.lexeme());
    }
    if (expression instanceof CharacterLiteralExpression characterLiteralExpression) {
      return parseCharacterLiteral(characterLiteralExpression.lexeme());
    }
    if (expression instanceof BooleanLiteralExpression booleanLiteralExpression) {
      return booleanLiteralExpression.value() ? 1 : 0;
    }
    if (expression instanceof IdentifierExpression identifierExpression) {
      Integer value = resolveBuiltinIntConstant(identifierExpression);
      if (value != null) {
        return value;
      }
      throw error("case value must be an integer constant expression");
    }
    if (expression instanceof SizeofExpression sizeofExpression) {
      SemanticType type = resolveTypeName(sizeofExpression.typeName(), new HashSet<>());
      return typeStorageSize(type);
    }
    if (expression instanceof CastExpression cast) {
      return evaluateCaseValue(cast.expression());
    }
    if (expression instanceof UnaryExpression unaryExpression) {
      int operand = evaluateCaseValue(unaryExpression.operand());
      return switch (unaryExpression.operator()) {
        case "+" -> operand;
        case "-" -> -operand;
        case "!" -> operand == 0 ? 1 : 0;
        case "~" -> ~operand;
        default -> throw error("case value must be an integer constant expression");
      };
    }
    if (expression instanceof BinaryExpression binaryExpression) {
      int left = evaluateCaseValue(binaryExpression.left());
      int right = evaluateCaseValue(binaryExpression.right());
      return switch (binaryExpression.operator()) {
        case "+" -> left + right;
        case "-" -> left - right;
        case "*" -> left * right;
        case "/" -> right == 0 ? 0 : left / right;
        case "%" -> right == 0 ? 0 : left % right;
        case "<" -> left < right ? 1 : 0;
        case "<=" -> left <= right ? 1 : 0;
        case ">" -> left > right ? 1 : 0;
        case ">=" -> left >= right ? 1 : 0;
        case "==" -> left == right ? 1 : 0;
        case "!=" -> left != right ? 1 : 0;
        case "&&" -> left != 0 && right != 0 ? 1 : 0;
        case "||" -> left != 0 || right != 0 ? 1 : 0;
        case "&" -> left & right;
        case "|" -> left | right;
        case "^" -> left ^ right;
        case "<<" -> left << right;
        case ">>" -> left >> right;
        default -> throw error("case value must be an integer constant expression");
      };
    }
    throw error("case value must be an integer constant expression");
  }

  private int parseIntegerLiteral(String lexeme) {
    return lexeme.startsWith("0x") || lexeme.startsWith("0X")
        ? Integer.parseInt(lexeme.substring(2), 16)
        : Integer.parseInt(lexeme, 10);
  }

  private int parseCharacterLiteral(String lexeme) {
    if (lexeme.charAt(1) != '\\') {
      return lexeme.charAt(1);
    }
    return switch (lexeme.charAt(2)) {
      case 'n' -> '\n';
      case 'r' -> '\r';
      case 't' -> '\t';
      case '\\' -> '\\';
      case '\'' -> '\'';
      case '"' -> '"';
      case '0' -> 0;
      default -> lexeme.charAt(2);
    };
  }

  private void analyzeVariableDeclaration(VariableDeclaration declaration, boolean global) {
    for (InitDeclarator initDeclarator : declaration.declarators()) {
      SemanticType type = buildVariableType(declaration.type(), initDeclarator.declarator());
      validateTypeReference(
          type,
          (global ? "global variable '" : "local variable '")
              + initDeclarator.declarator().name()
              + "'");
      validateVariableType(
          type, initDeclarator.declarator().name(), global ? "global variable" : "local variable");

      if (!global) {
        declareLocal(
            initDeclarator.declarator().name(),
            type,
            initDeclarator.initializer() instanceof PatternInitializer);
      }

      if (initDeclarator.initializer() != null) {
        analyzeInitializer(type, initDeclarator.initializer(), global);
      }
    }
  }

  private void analyzeInitializer(
      SemanticType targetType, Initializer initializer, boolean global) {
    withNode(initializer, () -> analyzeInitializerNode(targetType, initializer, global));
  }

  private void analyzeInitializerNode(
      SemanticType targetType, Initializer initializer, boolean global) {
    if (initializer instanceof PatternInitializer) {
      if (!targetType.isArray()) {
        throw error("pattern initializer requires an array type");
      }
      return;
    }

    if (initializer instanceof ExpressionInitializer expressionInitializer) {
      ExpressionInfo value = analyzeExpression(expressionInitializer.expression(), true);
      requireAssignable(targetType, value.type(), "initializer");
      if (global) {
        validateGlobalExpressionInitializer(targetType, expressionInitializer.expression());
      }
      return;
    }

    InitializerList initializerList = (InitializerList) initializer;
    if (!targetType.isArray()) {
      throw error("brace initializer requires an array type");
    }
    if (!global) {
      throw error("non-scalar local initializers are not yet supported");
    }
    if (initializerList.initializers().size() > targetType.arrayLengths().get(0)) {
      throw error("too many initializers for array");
    }

    SemanticType elementType = targetType.elementType();
    for (Initializer nested : initializerList.initializers()) {
      analyzeInitializer(elementType, nested, true);
    }
  }

  private void validateGlobalExpressionInitializer(SemanticType targetType, Expression expression) {
    if (targetType.isArray()) {
      if (isCharArray(targetType)) {
        String literalLexeme = stringInitializerLexeme(expression);
        if (literalLexeme != null) {
          if (decodedStringLength(literalLexeme) > typeStorageSize(targetType)) {
            throw error("string initializer is too large for array");
          }
          return;
        }
      }
      throw error("array initializer requires a brace list or string literal");
    }
    if (typeStorageSize(targetType) > 2) {
      throw error("global initializer width not yet supported");
    }
    if (!isGlobalConstantExpression(expression)) {
      throw error("global initializer must be a compile-time constant");
    }
  }

  private boolean isGlobalConstantExpression(Expression expression) {
    if (expression instanceof IntegerLiteralExpression
        || expression instanceof CharacterLiteralExpression
        || expression instanceof BooleanLiteralExpression
        || expression instanceof StringLiteralExpression
        || expression instanceof SizeofExpression) {
      return true;
    }
    if (expression instanceof IdentifierExpression identifierExpression) {
      if (enumConstants.containsKey(identifierExpression.name())
          || XfcConstants.isIntegerConstant(identifierExpression.name())
          || XfcConstants.isStringConstant(identifierExpression.name())) {
        return true;
      }
      VariableSymbol variable = globals.get(identifierExpression.name());
      if (variable != null) {
        SemanticType type = variable.type();
        return type.isArray() || type.pointerDepth() > 0;
      }
      return functions.containsKey(identifierExpression.name());
    }
    if (expression instanceof UnaryExpression unaryExpression) {
      return switch (unaryExpression.operator()) {
        case "+", "-", "~" -> isGlobalConstantExpression(unaryExpression.operand());
        case "&" -> unaryExpression.operand() instanceof IdentifierExpression;
        default -> false;
      };
    }
    if (expression instanceof BinaryExpression binaryExpression) {
      return switch (binaryExpression.operator()) {
        case "+", "-", "*", "/", "%", "&", "|", "^", "<<", ">>" ->
            isGlobalConstantExpression(binaryExpression.left())
                && isGlobalConstantExpression(binaryExpression.right());
        default -> false;
      };
    }
    return false;
  }

  private boolean isCharArray(SemanticType type) {
    return type.aggregateKind() == null
        && type.name().equals("char")
        && type.pointerDepth() == 0
        && type.isArray();
  }

  private String stringInitializerLexeme(Expression expression) {
    if (expression instanceof StringLiteralExpression stringLiteral) {
      return stringLiteral.lexeme();
    }
    if (expression instanceof IdentifierExpression identifier
        && XfcConstants.isStringConstant(identifier.name())) {
      return XfcConstants.toLiteralLexeme(resolveBuiltinStringConstant(identifier));
    }
    return null;
  }

  private Integer resolveBuiltinIntConstant(IdentifierExpression identifier) {
    Integer value = enumConstants.get(identifier.name());
    if (value != null) {
      return value;
    }
    return XfcConstants.resolveInteger(
        identifier.name(), compileInfo, sourceMap.location(identifier));
  }

  private String resolveBuiltinStringConstant(IdentifierExpression identifier) {
    SourceLocation location = sourceMap.location(identifier);
    if (XfcConstants.CONST_FUNCTION.equals(identifier.name()) && currentFunction == null) {
      throw new SemanticException(location, "XFC_FUNCTION is only valid inside a function");
    }
    String value =
        XfcConstants.resolveString(
            identifier.name(),
            compileInfo,
            location,
            currentFunction == null ? null : currentFunction.name());
    if (value == null) {
      throw new SemanticException(
          location, "cannot resolve built-in constant '" + identifier.name() + "'");
    }
    return value;
  }

  private int decodedStringLength(String lexeme) {
    int length = 0;
    for (int i = 1; i < lexeme.length() - 1; i++) {
      if (lexeme.charAt(i) == '\\') {
        i++;
      }
      length++;
    }
    return length;
  }

  private ExpressionInfo analyzeExpression(Expression expression, boolean decayArrays) {
    return withNode(expression, () -> analyzeExpressionNode(expression, decayArrays));
  }

  private ExpressionInfo analyzeExpressionNode(Expression expression, boolean decayArrays) {
    if (expression instanceof IdentifierExpression identifierExpression) {
      VariableSymbol variable = resolveVariable(identifierExpression.name());
      if (variable != null) {
        return ExpressionInfo.forVariable(
            variable.type().decayIfNeeded(decayArrays),
            isDirectlyAssignable(variable.type()),
            !decayArrays);
      }

      FunctionSymbol function = functions.get(identifierExpression.name());
      if (function != null) {
        return ExpressionInfo.forFunction(function.type());
      }

      if (resolveBuiltinIntConstant(identifierExpression) != null) {
        return ExpressionInfo.value(SemanticType.scalar("int"));
      }

      if (XfcConstants.isStringConstant(identifierExpression.name())) {
        resolveBuiltinStringConstant(identifierExpression);
        return ExpressionInfo.value(new SemanticType("char", null, 1, List.of(), null));
      }

      throw error("undefined identifier '" + identifierExpression.name() + "'");
    }

    if (expression instanceof IntegerLiteralExpression) {
      return ExpressionInfo.value(SemanticType.scalar("int"));
    }

    if (expression instanceof CharacterLiteralExpression) {
      return ExpressionInfo.value(SemanticType.scalar("char"));
    }

    if (expression instanceof StringLiteralExpression) {
      return ExpressionInfo.value(new SemanticType("char", null, 1, List.of(), null));
    }

    if (expression instanceof BooleanLiteralExpression) {
      return ExpressionInfo.value(SemanticType.scalar("bool"));
    }

    if (expression instanceof FloatLiteralExpression) {
      return ExpressionInfo.value(SemanticType.scalar("double"));
    }

    if (expression instanceof UnaryExpression unaryExpression) {
      return analyzeUnaryExpression(unaryExpression);
    }

    if (expression instanceof BinaryExpression binaryExpression) {
      return analyzeBinaryExpression(binaryExpression);
    }

    if (expression instanceof AssignmentExpression assignmentExpression) {
      ExpressionInfo target = analyzeExpression(assignmentExpression.target(), false);
      if (!target.assignable()) {
        throw error("assignment target is not assignable");
      }
      rejectReadOnlyPatternLocalTarget(assignmentExpression.target());
      ExpressionInfo value = analyzeExpression(assignmentExpression.value(), true);
      if (assignmentExpression.operator().equals("=")) {
        requireAssignable(target.type(), value.type(), "assignment");
      } else {
        requireCompoundAssignment(
            assignmentExpression.operator(), target.type().decayIfNeeded(true), value.type());
      }
      return ExpressionInfo.value(target.type().decayIfNeeded(true));
    }

    if (expression instanceof CallExpression callExpression) {
      return analyzeCallExpression(callExpression);
    }

    if (expression instanceof IndexExpression indexExpression) {
      ExpressionInfo target = analyzeExpression(indexExpression.target(), true);
      if (!target.type().isPointerLike()) {
        throw error("index target must be a pointer or array");
      }
      ExpressionInfo index = analyzeExpression(indexExpression.index(), true);
      if (!index.type().isNumeric()) {
        throw error("index expression must be numeric");
      }
      SemanticType elementType = target.type().elementType();
      return ExpressionInfo.forVariable(
          elementType.decayIfNeeded(decayArrays), isDirectlyAssignable(elementType), !decayArrays);
    }

    if (expression instanceof MemberAccessExpression memberAccessExpression) {
      ExpressionInfo target = analyzeExpression(memberAccessExpression.target(), false);
      if (!target.type().isAggregateValue()) {
        throw error("member access target must be a struct or union");
      }
      if (!target.addressable()) {
        throw error("member access target must be addressable");
      }
      AggregateSymbol aggregate = requireAggregate(target.type());
      SemanticType memberType = aggregate.members().get(memberAccessExpression.member());
      if (memberType == null) {
        throw error(
            aggregate.key().describe()
                + " has no member '"
                + memberAccessExpression.member()
                + "'");
      }
      return ExpressionInfo.forVariable(
          memberType.decayIfNeeded(decayArrays), isDirectlyAssignable(memberType), !decayArrays);
    }

    if (expression instanceof PostfixExpression postfixExpression) {
      ExpressionInfo operand = analyzeExpression(postfixExpression.operand(), false);
      if (!operand.assignable()) {
        throw error("'" + postfixExpression.operator() + "' requires an lvalue");
      }
      rejectReadOnlyPatternLocalTarget(postfixExpression.operand());
      if (!operand.type().isNumeric() && !operand.type().isPointerLike()) {
        throw error("'" + postfixExpression.operator() + "' requires a numeric or pointer operand");
      }
      return ExpressionInfo.value(operand.type().decayIfNeeded(true));
    }

    if (expression instanceof CommaExpression commaExpression) {
      ExpressionInfo last = ExpressionInfo.value(SemanticType.scalar("int"));
      for (Expression nested : commaExpression.expressions()) {
        last = analyzeExpression(nested, true);
      }
      return ExpressionInfo.value(last.type());
    }

    if (expression instanceof SizeofExpression sizeofExpression) {
      resolveTypeName(sizeofExpression.typeName(), new HashSet<>());
      return ExpressionInfo.value(SemanticType.scalar("int"));
    }

    if (expression instanceof CastExpression castExpression) {
      SemanticType targetType = resolveTypeName(castExpression.targetType(), new HashSet<>());
      if (targetType.isPlainVoid()) {
        throw error("cannot cast to void");
      }
      if (!targetType.arrayLengths().isEmpty()) {
        throw error("cannot cast to array type");
      }
      analyzeExpression(castExpression.expression(), true);
      return ExpressionInfo.value(targetType);
    }

    throw error("unsupported expression node " + expression.getClass().getSimpleName());
  }

  private ExpressionInfo analyzeUnaryExpression(UnaryExpression unaryExpression) {
    return switch (unaryExpression.operator()) {
      case "-" -> {
        ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), true);
        if (!operand.type().isNumeric()) {
          throw error("unary '-' requires a numeric operand");
        }
        yield ExpressionInfo.value(SemanticType.scalar("int"));
      }
      case "!" -> {
        ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), true);
        if (!operand.type().isScalar()) {
          throw error("unary '!' requires a scalar operand");
        }
        yield ExpressionInfo.value(SemanticType.scalar("bool"));
      }
      case "~" -> {
        ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), true);
        if (!operand.type().isNumeric()) {
          throw error("unary '~' requires a numeric operand");
        }
        yield ExpressionInfo.value(SemanticType.scalar("int"));
      }
      case "&" -> {
        ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), false);
        if (!operand.addressable()) {
          throw error("unary '&' requires an lvalue");
        }
        yield ExpressionInfo.value(operand.type().addressOf());
      }
      case "*" -> {
        ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), true);
        if (!operand.type().isPointerLike()) {
          throw error("unary '*' requires a pointer operand");
        }
        SemanticType dereferenced = operand.type().elementType();
        yield ExpressionInfo.forVariable(dereferenced, isDirectlyAssignable(dereferenced), true);
      }
      case "++", "--" -> {
        ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), false);
        if (!operand.assignable()) {
          throw error("prefix '" + unaryExpression.operator() + "' requires an lvalue");
        }
        rejectReadOnlyPatternLocalTarget(unaryExpression.operand());
        if (!operand.type().isNumeric() && !operand.type().isPointerLike()) {
          throw error(
              "prefix '" + unaryExpression.operator() + "' requires a numeric or pointer operand");
        }
        yield ExpressionInfo.value(operand.type().decayIfNeeded(true));
      }
      default -> throw error("unsupported unary operator '" + unaryExpression.operator() + "'");
    };
  }

  private ExpressionInfo analyzeBinaryExpression(BinaryExpression binaryExpression) {
    ExpressionInfo left = analyzeExpression(binaryExpression.left(), true);
    ExpressionInfo right = analyzeExpression(binaryExpression.right(), true);
    String operator = binaryExpression.operator();

    return switch (operator) {
      case "+", "-" ->
          ExpressionInfo.value(analyzeAdditiveResult(operator, left.type(), right.type()));
      case "*", "/", "%" -> {
        if (!left.type().isNumeric() || !right.type().isNumeric()) {
          throw error("operator '" + operator + "' requires numeric operands");
        }
        if (left.type().name().equals("double") || right.type().name().equals("double")) {
          yield ExpressionInfo.value(SemanticType.scalar("double"));
        }
        yield ExpressionInfo.value(SemanticType.scalar("int"));
      }
      case "<", "<=", ">", ">=", "==", "!=" -> {
        if (!left.type().isComparableWith(right.type())) {
          throw error("operator '" + operator + "' requires comparable operands");
        }
        yield ExpressionInfo.value(SemanticType.scalar("bool"));
      }
      case "&&", "||" -> {
        if (!left.type().isScalar() || !right.type().isScalar()) {
          throw error("logical operator '" + operator + "' requires scalar operands");
        }
        yield ExpressionInfo.value(SemanticType.scalar("bool"));
      }
      case "&", "|", "^", "<<", ">>" -> {
        if (!left.type().isNumeric() || !right.type().isNumeric()) {
          throw error("operator '" + operator + "' requires numeric operands");
        }
        yield ExpressionInfo.value(SemanticType.scalar("int"));
      }
      default -> throw error("unsupported binary operator '" + operator + "'");
    };
  }

  private SemanticType analyzeAdditiveResult(
      String operator, SemanticType left, SemanticType right) {
    if (left.isPointerLike() && right.isNumeric()) {
      return left;
    }
    if (operator.equals("+") && right.isPointerLike() && left.isNumeric()) {
      return right;
    }
    if (left.isNumeric() && right.isNumeric()) {
      if (left.name().equals("double") || right.name().equals("double")) {
        return SemanticType.scalar("double");
      }
      return SemanticType.scalar("int");
    }
    throw error("operator '" + operator + "' requires numeric operands or pointer arithmetic");
  }

  private ExpressionInfo analyzeCallExpression(CallExpression callExpression) {
    if (callExpression.callee() instanceof IdentifierExpression identifierExpression
        && functions.containsKey(identifierExpression.name())) {
      FunctionSymbol function = functions.get(identifierExpression.name());
      if (function == null) {
        throw error("undefined identifier '" + identifierExpression.name() + "'");
      }
      if (callExpression.arguments().size() != function.type().parameters().size()) {
        throw error(
            "function '"
                + function.name()
                + "' expects "
                + function.type().parameters().size()
                + " arguments but received "
                + callExpression.arguments().size());
      }
      validateDirectCallArgumentLimit(function.name(), callExpression.arguments().size());
      for (int i = 0; i < callExpression.arguments().size(); i++) {
        ExpressionInfo argument = analyzeExpression(callExpression.arguments().get(i), true);
        requireAssignable(
            function.type().parameters().get(i),
            argument.type(),
            "argument " + i + " to '" + function.name() + "'");
      }
      validateApiHandleArgumentCount(function.name(), callExpression.arguments());
      validateHeapIntrinsicArguments(function.name(), callExpression.arguments());
      validateCruCall(callExpression);
      validateVdpCall(callExpression);
      return ExpressionInfo.value(function.type().returnType().decayIfNeeded(true));
    }

    ExpressionInfo calleeInfo = analyzeExpression(callExpression.callee(), true);
    if (!calleeInfo.type().isFuncPtr()) {
      throw error("function calls require an identifier callee or a function pointer");
    }

    List<SemanticType> paramTypes = calleeInfo.type().funcptrParamTypes();
    if (callExpression.arguments().size() != paramTypes.size()) {
      throw error(
          "function pointer expects "
              + paramTypes.size()
              + " arguments but received "
              + callExpression.arguments().size());
    }
    if (callExpression.arguments().size() > 7) {
      throw error("function pointer calls with more than 7 arguments are not yet supported");
    }
    for (int i = 0; i < callExpression.arguments().size(); i++) {
      ExpressionInfo argument = analyzeExpression(callExpression.arguments().get(i), true);
      requireAssignable(
          paramTypes.get(i), argument.type(), "argument " + i + " to function pointer");
    }
    return ExpressionInfo.value(calleeInfo.type().funcptrReturnType().decayIfNeeded(true));
  }

  private void validateFunctionParameterCount(String name, int count) {
    if (count > 7) {
      throw error(
          "function '"
              + name
              + "' has "
              + count
              + " parameters; more than 7 parameters are not yet supported");
    }
  }

  private void validateDirectCallArgumentLimit(String name, int count) {
    int maxArguments = apiRegistry.isKnown(name) ? 8 : 7;
    if (count > maxArguments) {
      throw error(
          "calls to '"
              + name
              + "' with more than "
              + maxArguments
              + " arguments are not yet supported");
    }
  }

  private void validateApiHandleArgumentCount(String name, List<Expression> arguments) {
    if (!apiRegistry.isKnown(name)) {
      return;
    }
    int handleArgCount = 0;
    for (Expression argument : arguments) {
      if (analyzeExpression(argument, true).type().isHandle()) {
        handleArgCount++;
      }
    }
    if (handleArgCount > 2) {
      throw error(
          "FC API calls with more than 2 handle arguments are not supported (got "
              + handleArgCount
              + ")");
    }
  }

  private void validateHeapIntrinsicArguments(String name, List<Expression> arguments) {
    if (!isHeapIntrinsic(name)) {
      return;
    }
    for (Expression argument : arguments) {
      if (analyzeExpression(argument, true).type().name().equals("double")) {
        throw error("heap intrinsic double arguments are not supported");
      }
    }
  }

  private boolean isHeapIntrinsic(String name) {
    return name.equals("sams_malloc") || name.equals("sams_calloc") || name.equals("sams_free");
  }

  private void validateCruCall(CallExpression callExpression) {
    String name;
    if (!(callExpression.callee() instanceof IdentifierExpression ident)) {
      return;
    }
    name = ident.name();

    if (name.equals("cru_set") || name.equals("cru_clear") || name.equals("cru_test")) {
      Integer bit = tryGetConstantInt(callExpression.arguments().get(0));
      if (bit != null && (bit < 0 || bit > 4095)) {
        throw error("'" + name + "' bit offset must be 0-4095, got " + bit);
      }
    } else if (name.equals("cru_write") || name.equals("cru_read")) {
      Integer bit = tryGetConstantInt(callExpression.arguments().get(0));
      if (bit != null && (bit < 0 || bit > 4095)) {
        throw error("'" + name + "' bit offset must be 0-4095, got " + bit);
      }
      int count = requireConstantInt(callExpression.arguments().get(1), "CRU bit count");
      if (count < 1 || count > 16) {
        throw error("'" + name + "' count must be 1-16, got " + count);
      }
    }
  }

  private void validateVdpCall(CallExpression callExpression) {
    // VDP built-in functions accept runtime expressions; type checking is handled
    // by the normal function type system. This hook exists for future validation
    // such as range checking register or byte values.
  }

  private Integer tryGetConstantInt(Expression expr) {
    if (expr instanceof IntegerLiteralExpression integerLiteral) {
      return parseIntegerLiteral(integerLiteral.lexeme());
    }
    if (expr instanceof CharacterLiteralExpression characterLiteral) {
      return parseCharacterLiteral(characterLiteral.lexeme());
    }
    if (expr instanceof BooleanLiteralExpression booleanLiteral) {
      return booleanLiteral.value() ? 1 : 0;
    }
    if (expr instanceof IdentifierExpression identifier) {
      Integer value = resolveBuiltinIntConstant(identifier);
      if (value != null) {
        return value;
      }
    }
    return null;
  }

  private int requireConstantInt(Expression expr, String description) {
    Integer value = tryGetConstantInt(expr);
    if (value == null) {
      throw error(description + " must be a compile-time constant");
    }
    return value;
  }

  private void requireConditionType(ExpressionInfo info, String description) {
    if (!info.type().isScalar()) {
      throw error(description + " must be scalar");
    }
  }

  private void requireAssignable(SemanticType target, SemanticType value, String context) {
    SemanticType assignTarget = target.decayIfNeeded(true);
    SemanticType assignValue = value.decayIfNeeded(true);
    if (assignTarget.isArray()) {
      throw error(context + " target may not be an array");
    }
    if (assignTarget.isAggregateValue() || assignValue.isAggregateValue()) {
      throw error(
          context + " type mismatch: aggregate values are not assignable; use a pointer or handle");
    }
    if (assignTarget.isPointerLike() || assignValue.isPointerLike()) {
      if (assignTarget.isVoidPointer() && assignValue.isPointerLike()) {
        return;
      }
      if (assignValue.isVoidPointer() && assignTarget.isPointerLike()) {
        return;
      }
      if (!assignTarget.samePointerShape(assignValue)) {
        throw error(
            context
                + " type mismatch: cannot assign "
                + assignValue.describe()
                + " to "
                + assignTarget.describe());
      }
      return;
    }
    if (!assignTarget.isNumeric() || !assignValue.isNumeric()) {
      throw error(context + " requires scalar-compatible types");
    }
  }

  private void requireCompoundAssignment(String operator, SemanticType target, SemanticType value) {
    SemanticType result =
        switch (operator) {
          case "+=" -> analyzeAdditiveResult("+", target, value);
          case "-=" -> analyzeAdditiveResult("-", target, value);
          case "*=", "/=", "%=" -> {
            if (!target.isNumeric() || !value.decayIfNeeded(true).isNumeric()) {
              throw error("operator '" + operator + "' requires numeric operands");
            }
            if (target.name().equals("double") || value.name().equals("double")) {
              yield SemanticType.scalar("double");
            }
            yield SemanticType.scalar("int");
          }
          case "&=", "|=", "^=", "<<=", ">>=" -> {
            if (!target.isNumeric() || !value.decayIfNeeded(true).isNumeric()) {
              throw error("operator '" + operator + "' requires numeric operands");
            }
            yield SemanticType.scalar("int");
          }
          default -> throw error("unsupported assignment operator '" + operator + "'");
        };
    requireAssignable(target, result, "assignment");
  }

  private void declareFunction(String name, FunctionType type, boolean definition) {
    if (XfcConstants.isBuiltinName(name)) {
      throw error("function '" + name + "' conflicts with built-in constant '" + name + "'");
    }
    if (globals.containsKey(name)) {
      throw error("top-level name '" + name + "' is already used by a variable");
    }
    if (enumConstants.containsKey(name)) {
      throw error("function '" + name + "' conflicts with enum constant '" + name + "'");
    }
    FunctionSymbol existing = functions.get(name);
    if (existing == null) {
      functions.put(name, new FunctionSymbol(name, type, definition));
      return;
    }

    if (!existing.type().compatibleWith(type)) {
      throw error("function declaration for '" + name + "' does not match previous declaration");
    }
    if (definition && existing.defined()) {
      throw error("function '" + name + "' is defined more than once");
    }
    if (definition) {
      functions.put(name, new FunctionSymbol(name, type, true));
    }
  }

  private void declareGlobal(String name, SemanticType type) {
    if (XfcConstants.isBuiltinName(name)) {
      throw error("global variable '" + name + "' conflicts with built-in constant '" + name + "'");
    }
    if (functions.containsKey(name)) {
      throw error("top-level name '" + name + "' is already used by a function");
    }
    if (enumConstants.containsKey(name)) {
      throw error("global variable '" + name + "' conflicts with enum constant '" + name + "'");
    }
    if (globals.putIfAbsent(name, new VariableSymbol(name, type, false)) != null) {
      throw error("global variable '" + name + "' is declared more than once");
    }
  }

  private void declareLocal(String name, SemanticType type, boolean patternInitialized) {
    if (XfcConstants.isBuiltinName(name)) {
      throw error("local variable '" + name + "' conflicts with built-in constant '" + name + "'");
    }
    Map<String, VariableSymbol> scope = scopes.peek();
    if (scope.putIfAbsent(name, new VariableSymbol(name, type, patternInitialized)) != null) {
      throw error("local variable '" + name + "' is declared more than once in the same scope");
    }
  }

  private void rejectReadOnlyPatternLocalTarget(Expression target) {
    Expression patternLocal = findReadOnlyPatternLocalTarget(target);
    if (patternLocal != null) {
      withNode(
          patternLocal,
          () -> {
            throw error("cannot assign to pattern-initialized local (read-only)");
          });
    }
  }

  private Expression findReadOnlyPatternLocalTarget(Expression expression) {
    if (expression instanceof IdentifierExpression identifierExpression) {
      VariableSymbol variable = resolveVariable(identifierExpression.name());
      if (variable != null && variable.patternInitialized()) {
        return expression;
      }
      return null;
    }
    if (expression instanceof IndexExpression indexExpression) {
      return findReadOnlyPatternLocalTarget(indexExpression.target());
    }
    if (expression instanceof MemberAccessExpression memberAccessExpression) {
      return findReadOnlyPatternLocalTarget(memberAccessExpression.target());
    }
    if (expression instanceof UnaryExpression unaryExpression
        && unaryExpression.operator().equals("*")) {
      return findReadOnlyPatternLocalTarget(unaryExpression.operand());
    }
    return null;
  }

  private VariableSymbol resolveVariable(String name) {
    for (Map<String, VariableSymbol> scope : scopes) {
      VariableSymbol local = scope.get(name);
      if (local != null) {
        return local;
      }
    }
    return globals.get(name);
  }

  private void pushScope() {
    scopes.push(new LinkedHashMap<>());
  }

  private void popScope() {
    scopes.pop();
  }

  private void validateVariableType(SemanticType type, String name, String kind) {
    if (type.arrayLengths().stream().anyMatch(length -> length <= 0)) {
      throw error(kind + " '" + name + "' has a non-positive array length");
    }
    if (type.isPlainVoid()) {
      throw error(kind + " '" + name + "' may not have plain void type");
    }
  }

  private void validateParameterType(SemanticType type, String name) {
    validateVariableType(type, name, "parameter");
    if (type.isAggregateValue()) {
      throw error("parameter '" + name + "' may not have aggregate type; use a pointer or handle");
    }
  }

  private void validateReturnType(SemanticType type) {
    if (type.isAggregateValue()) {
      throw error("function return type may not be a struct or union; use a pointer or handle");
    }
  }

  private void validateTypeReference(SemanticType type, String context) {
    if (type.aggregateKey() != null && !aggregates.containsKey(type.aggregateKey())) {
      throw error(context + " references undefined type '" + type.aggregateKey().describe() + "'");
    }
    if (type.handleTarget() != null && !aggregates.containsKey(type.handleTarget())) {
      throw error(
          context + " references undefined handle target '" + type.handleTarget().describe() + "'");
    }
  }

  private SemanticType buildVariableType(TypeName typeName, Declarator declarator) {
    SemanticType base = resolveTypeName(typeName, new HashSet<>());
    return applyDeclarator(base, declarator.pointerDepth(), declarator.arrayLengths());
  }

  private FunctionType buildFunctionType(
      TypeName returnType, int pointerDepth, List<Parameter> parameters) {
    List<SemanticType> parameterTypes = new ArrayList<>();
    for (Parameter parameter : parameters) {
      SemanticType parameterType =
          buildVariableType(parameter.type(), parameter.declarator()).decayIfNeeded(true);
      validateTypeReference(parameterType, "parameter '" + parameter.declarator().name() + "'");
      validateParameterType(parameterType, parameter.declarator().name());
      parameterTypes.add(parameterType);
    }
    SemanticType loweredReturnType =
        applyDeclarator(resolveTypeName(returnType, new HashSet<>()), pointerDepth, List.of());
    validateTypeReference(loweredReturnType, "function return type");
    validateReturnType(loweredReturnType);
    return new FunctionType(loweredReturnType, List.copyOf(parameterTypes));
  }

  private SemanticType resolveTypeName(TypeName typeName, Set<String> resolving) {
    AggregateKey handleTarget = null;
    if (typeName.handleTarget() != null) {
      handleTarget = aggregateKeyForTypeName(typeName.handleTarget());
    }

    SemanticType base;
    if (typeName.isFuncPtr()) {
      SemanticType retType =
          typeName.funcptrReturnType() != null
              ? resolveTypeName(typeName.funcptrReturnType(), resolving)
              : null;
      List<SemanticType> paramTypes =
          typeName.funcptrParamTypes().stream().map(pt -> resolveTypeName(pt, resolving)).toList();
      base = new SemanticType("funcptr", null, 0, List.of(), null, retType, paramTypes);
    } else if (typeName.aggregateKind() != null) {
      base = new SemanticType(typeName.name(), typeName.aggregateKind(), 0, List.of(), null);
    } else if (handleTarget != null) {
      base = new SemanticType(typeName.name(), null, 0, List.of(), handleTarget);
    } else if (isBuiltinTypeName(typeName.name())) {
      base = new SemanticType(typeName.name(), null, 0, List.of(), null);
    } else {
      SemanticType alias = typeAliases.get(typeName.name());
      if (alias == null) {
        throw error("unknown type '" + typeName.name() + "'");
      }
      if (!resolving.add(typeName.name())) {
        throw error("typedef '" + typeName.name() + "' is recursive");
      }
      base = alias;
      resolving.remove(typeName.name());
    }

    return applyDeclarator(base, typeName.pointerDepth(), typeName.arrayLengths());
  }

  private SemanticType applyDeclarator(
      SemanticType base, int pointerDepth, List<Integer> arrayLengths) {
    List<Integer> combinedArrays = new ArrayList<>(base.arrayLengths());
    combinedArrays.addAll(arrayLengths);
    return new SemanticType(
        base.name(),
        base.aggregateKind(),
        base.pointerDepth() + pointerDepth,
        List.copyOf(combinedArrays),
        base.handleTarget(),
        base.funcptrReturnType(),
        base.funcptrParamTypes());
  }

  private AggregateKey aggregateKeyForTypeName(TypeName typeName) {
    if (typeName.aggregateKind() == null) {
      SemanticType alias = typeAliases.get(typeName.name());
      if (alias != null && alias.aggregateKind() != null) {
        return alias.aggregateKey();
      }
      throw error("handle target must be a struct or union");
    }
    return new AggregateKey(typeName.aggregateKind(), typeName.name());
  }

  private boolean isBuiltinTypeName(String name) {
    return name.equals("int")
        || name.equals("char")
        || name.equals("bool")
        || name.equals("void")
        || name.equals("handle")
        || name.equals("double")
        || name.equals("funcptr");
  }

  private int typeStorageSize(SemanticType type) {
    if (!type.arrayLengths().isEmpty()) {
      int count = 1;
      for (Integer extent : type.arrayLengths()) {
        count *= extent;
      }
      return count
          * typeElementSize(
              new SemanticType(
                  type.name(),
                  type.aggregateKind(),
                  type.pointerDepth(),
                  List.of(),
                  type.handleTarget(),
                  type.funcptrReturnType(),
                  type.funcptrParamTypes()));
    }
    return typeElementSize(type);
  }

  private int typeElementSize(SemanticType type) {
    if (type.isAggregateValue()) {
      return aggregateStorageSize(type);
    }
    if (type.isHandle()) {
      return 4;
    }
    if (type.isFuncPtr()) {
      return 4;
    }
    if (type.pointerDepth() > 0) {
      return 2;
    }
    return switch (type.name()) {
      case "char" -> 1;
      case "double" -> 8;
      case "void" -> 0;
      default -> 2;
    };
  }

  private int aggregateStorageSize(SemanticType type) {
    AggregateSymbol aggregate = requireAggregate(type);
    if (type.aggregateKind() == AggregateKind.UNION) {
      int maxSize = 0;
      int maxAlignment = 1;
      for (SemanticType memberType : aggregate.members().values()) {
        int memberSize = typeStorageSize(memberType);
        int memberAlign = typeStorageAlignment(memberType);
        if (memberSize > maxSize) maxSize = memberSize;
        if (memberAlign > maxAlignment) maxAlignment = memberAlign;
      }
      return (maxSize + maxAlignment - 1) / maxAlignment * maxAlignment;
    }
    int offset = 0;
    for (SemanticType memberType : aggregate.members().values()) {
      int align = typeStorageAlignment(memberType);
      offset = (offset + align - 1) / align * align;
      offset += typeStorageSize(memberType);
    }
    int structAlign = 1;
    for (SemanticType memberType : aggregate.members().values()) {
      int align = typeStorageAlignment(memberType);
      if (align > structAlign) structAlign = align;
    }
    return (offset + structAlign - 1) / structAlign * structAlign;
  }

  private int typeStorageAlignment(SemanticType type) {
    if (type.isAggregateValue()) {
      return aggregateStorageAlignment(type);
    }
    if (type.isHandle()) {
      return 2;
    }
    if (type.isFuncPtr()) {
      return 2;
    }
    if (type.pointerDepth() > 0) {
      return 2;
    }
    return switch (type.name()) {
      case "char" -> 1;
      case "double" -> 2;
      default -> 2;
    };
  }

  private int aggregateStorageAlignment(SemanticType type) {
    AggregateSymbol aggregate = requireAggregate(type);
    int maxAlign = 1;
    for (SemanticType memberType : aggregate.members().values()) {
      int align = typeStorageAlignment(memberType);
      if (align > maxAlign) maxAlign = align;
    }
    return maxAlign;
  }

  private boolean isDirectlyAssignable(SemanticType type) {
    return !type.isArray() && !type.isAggregateValue();
  }

  private AggregateSymbol requireAggregate(SemanticType type) {
    AggregateKey key = type.aggregateKey();
    AggregateSymbol aggregate = key == null ? null : aggregates.get(key);
    if (aggregate == null) {
      throw new IllegalStateException("Missing aggregate metadata for " + type.describe());
    }
    return aggregate;
  }

  private SemanticException error(String message) {
    SourceLocation location = currentLocation();
    return location == null
        ? new SemanticException(message)
        : new SemanticException(location, message);
  }

  private SourceLocation currentLocation() {
    for (Object node : contextNodes) {
      SourceLocation location = sourceMap.location(node);
      if (location != null) {
        return location;
      }
    }
    return null;
  }

  private void withNode(Object node, Runnable action) {
    if (node == null) {
      action.run();
      return;
    }
    contextNodes.push(node);
    try {
      action.run();
    } finally {
      contextNodes.pop();
    }
  }

  private <T> T withNode(Object node, Supplier<T> action) {
    if (node == null) {
      return action.get();
    }
    contextNodes.push(node);
    try {
      return action.get();
    } finally {
      contextNodes.pop();
    }
  }

  private record AggregateKey(AggregateKind kind, String name) {
    private String describe() {
      return kind.keyword() + " " + name;
    }
  }

  private record AggregateSymbol(AggregateKey key, Map<String, SemanticType> members) {}

  private record VariableSymbol(String name, SemanticType type, boolean patternInitialized) {}

  private record FunctionSymbol(String name, FunctionType type, boolean defined) {}

  private record FunctionType(SemanticType returnType, List<SemanticType> parameters) {
    private boolean compatibleWith(FunctionType other) {
      if (!returnType.sameExactType(other.returnType)) {
        return false;
      }
      if (parameters.size() != other.parameters.size()) {
        return false;
      }
      for (int i = 0; i < parameters.size(); i++) {
        if (!parameters.get(i).sameExactType(other.parameters.get(i))) {
          return false;
        }
      }
      return true;
    }
  }

  private record ExpressionInfo(
      SemanticType type, boolean assignable, boolean addressable, boolean function) {
    private static ExpressionInfo value(SemanticType type) {
      return new ExpressionInfo(type, false, false, false);
    }

    private static ExpressionInfo forVariable(
        SemanticType type, boolean assignable, boolean addressable) {
      return new ExpressionInfo(type, assignable, addressable, false);
    }

    private static ExpressionInfo forFunction(FunctionType functionType) {
      SemanticType funcptrType =
          SemanticType.funcptr(functionType.returnType(), functionType.parameters());
      return new ExpressionInfo(funcptrType, false, false, true);
    }
  }

  private static final class SwitchContext {
    private final Set<Integer> caseValues = new HashSet<>();
    private boolean hasDefault;
  }

  private record SemanticType(
      String name,
      AggregateKind aggregateKind,
      int pointerDepth,
      List<Integer> arrayLengths,
      AggregateKey handleTarget,
      SemanticType funcptrReturnType,
      List<SemanticType> funcptrParamTypes) {
    public SemanticType(
        String name,
        AggregateKind aggregateKind,
        int pointerDepth,
        List<Integer> arrayLengths,
        AggregateKey handleTarget) {
      this(name, aggregateKind, pointerDepth, arrayLengths, handleTarget, null, List.of());
    }

    private static SemanticType scalar(String name) {
      return new SemanticType(name, null, 0, List.of(), null);
    }

    private static SemanticType funcptr(SemanticType returnType, List<SemanticType> paramTypes) {
      return new SemanticType("funcptr", null, 0, List.of(), null, returnType, paramTypes);
    }

    private SemanticType decayIfNeeded(boolean decayArrays) {
      if (decayArrays && isArray()) {
        return new SemanticType(
            name,
            aggregateKind,
            pointerDepth + 1,
            List.of(),
            handleTarget,
            funcptrReturnType,
            funcptrParamTypes);
      }
      return this;
    }

    private boolean isArray() {
      return !arrayLengths.isEmpty();
    }

    private boolean isHandle() {
      return aggregateKind == null && name.equals("handle");
    }

    private boolean isFuncPtr() {
      return aggregateKind == null && name.equals("funcptr");
    }

    private boolean isPointerLike() {
      return pointerDepth > 0 || isArray() || isHandle() || isFuncPtr();
    }

    private boolean isAggregateValue() {
      return aggregateKind != null && pointerDepth == 0 && !isArray();
    }

    private boolean isPlainVoid() {
      return aggregateKind == null
          && handleTarget == null
          && name.equals("void")
          && pointerDepth == 0
          && !isArray()
          && !isFuncPtr();
    }

    private boolean isVoidPointer() {
      return aggregateKind == null
          && handleTarget == null
          && name.equals("void")
          && pointerDepth == 1
          && !isArray()
          && !isFuncPtr();
    }

    private boolean isNumeric() {
      return aggregateKind == null
          && handleTarget == null
          && pointerDepth == 0
          && !isArray()
          && !isFuncPtr()
          && (name.equals("int")
              || name.equals("char")
              || name.equals("bool")
              || name.equals("double"));
    }

    private boolean isScalar() {
      return isNumeric() || pointerDepth > 0 || isHandle() || isFuncPtr();
    }

    private SemanticType elementType() {
      if (isArray()) {
        if (arrayLengths.size() == 1) {
          return new SemanticType(
              name,
              aggregateKind,
              pointerDepth,
              List.of(),
              handleTarget,
              funcptrReturnType,
              funcptrParamTypes);
        }
        return new SemanticType(
            name,
            aggregateKind,
            pointerDepth,
            arrayLengths.subList(1, arrayLengths.size()),
            handleTarget,
            funcptrReturnType,
            funcptrParamTypes);
      }
      if (pointerDepth > 0) {
        return new SemanticType(
            name,
            aggregateKind,
            pointerDepth - 1,
            List.of(),
            handleTarget,
            funcptrReturnType,
            funcptrParamTypes);
      }
      if (isHandle()) {
        if (handleTarget != null) {
          return new SemanticType(handleTarget.name(), handleTarget.kind(), 0, List.of(), null);
        }
        return new SemanticType("char", null, 0, List.of(), null);
      }
      if (isFuncPtr()) {
        return new SemanticType("void", null, 0, List.of(), null);
      }
      throw new IllegalStateException("Type is not indexable or dereferenceable");
    }

    private SemanticType addressOf() {
      return new SemanticType(
          name,
          aggregateKind,
          pointerDepth + 1,
          List.of(),
          handleTarget,
          funcptrReturnType,
          funcptrParamTypes);
    }

    private AggregateKey aggregateKey() {
      return aggregateKind == null ? null : new AggregateKey(aggregateKind, name);
    }

    private boolean samePointerShape(SemanticType other) {
      SemanticType left = decayIfNeeded(true);
      SemanticType right = other.decayIfNeeded(true);
      return left.pointerDepth == right.pointerDepth
          && left.sameBase(right)
          && left.arrayLengths.equals(right.arrayLengths);
    }

    private boolean sameExactType(SemanticType other) {
      return pointerDepth == other.pointerDepth
          && sameBase(other)
          && arrayLengths.equals(other.arrayLengths);
    }

    private boolean sameBase(SemanticType other) {
      if (aggregateKind != other.aggregateKind) {
        return false;
      }
      if (!name.equals(other.name)) {
        return false;
      }
      if (isHandle()) {
        return handleTarget == null
            || other.handleTarget == null
            || handleTarget.equals(other.handleTarget);
      }
      if (isFuncPtr()) {
        if (other.isFuncPtr()) {
          if (funcptrReturnType == null || other.funcptrReturnType == null) return true;
          if (!funcptrReturnType.sameExactType(other.funcptrReturnType)) return false;
          if (funcptrParamTypes.size() != other.funcptrParamTypes.size()) return false;
          for (int i = 0; i < funcptrParamTypes.size(); i++) {
            if (!funcptrParamTypes.get(i).sameExactType(other.funcptrParamTypes.get(i)))
              return false;
          }
          return true;
        }
        return false;
      }
      return true;
    }

    private boolean isComparableWith(SemanticType other) {
      SemanticType left = decayIfNeeded(true);
      SemanticType right = other.decayIfNeeded(true);
      if (left.isNumeric() && right.isNumeric()) {
        return true;
      }
      // Permit null/address comparisons between a pointer and an integer.
      if ((left.isPointerLike() && right.isNumeric())
          || (right.isPointerLike() && left.isNumeric())) {
        return true;
      }
      return left.samePointerShape(right);
    }

    private String describe() {
      StringBuilder builder = new StringBuilder();
      if (funcptrReturnType != null) {
        builder.append("funcptr<");
        builder.append(funcptrReturnType.describe());
        builder.append("(");
        for (int i = 0; i < funcptrParamTypes.size(); i++) {
          if (i > 0) builder.append(", ");
          builder.append(funcptrParamTypes.get(i).describe());
        }
        builder.append(")>");
      } else if (handleTarget != null) {
        builder.append("handle<").append(handleTarget.describe()).append('>');
      } else if (aggregateKind != null) {
        builder.append(aggregateKind.keyword()).append(' ').append(name);
      } else {
        builder.append(name);
      }
      for (int i = 0; i < pointerDepth; i++) {
        builder.append('*');
      }
      for (Integer length : arrayLengths) {
        builder.append('[').append(length).append(']');
      }
      return builder.toString();
    }
  }
}
