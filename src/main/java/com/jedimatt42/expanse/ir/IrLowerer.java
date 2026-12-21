package com.jedimatt42.expanse.ir;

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
import com.jedimatt42.expanse.sema.XfcConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class IrLowerer {
  private final ApiRegistry apiRegistry;
  private final XfcConstants.CompileInfo compileInfo;
  private final Map<String, ModuleIr.IrType> typeAliases = new LinkedHashMap<>();
  private final Map<AggregateKey, ModuleIr.AggregateTypeIr> aggregates = new LinkedHashMap<>();
  private final Map<String, Integer> enumConstants = new LinkedHashMap<>();
  private final Map<String, ModuleIr.IrType> globals = new LinkedHashMap<>();
  private final Map<String, ModuleIr.FunctionIr> functions = new LinkedHashMap<>();
  private final Deque<Map<String, ReferenceBinding>> scopes = new ArrayDeque<>();

  private SourceMap sourceMap = SourceMap.empty();
  private List<ModuleIr.LocalIr> currentLocals = new ArrayList<>();
  private String currentFunctionName;

  public IrLowerer(ApiRegistry apiRegistry) {
    this(apiRegistry, XfcConstants.CompileInfo.now());
  }

  public IrLowerer(ApiRegistry apiRegistry, XfcConstants.CompileInfo compileInfo) {
    this.apiRegistry = apiRegistry;
    this.compileInfo = compileInfo;
  }

  public ModuleIr lower(TranslationUnit translationUnit) {
    typeAliases.clear();
    aggregates.clear();
    enumConstants.clear();
    globals.clear();
    functions.clear();
    scopes.clear();
    sourceMap = translationUnit.sourceMap();
    currentFunctionName = null;

    collectTypeAliases(translationUnit);
    populateBuiltinEnumConstants();
    collectEnumConstants(translationUnit);
    collectTopLevelNames(translationUnit);
    Set<String> calledFunctions = collectCalledFunctions(translationUnit);

    List<ModuleIr.AggregateTypeIr> loweredAggregates = new ArrayList<>();
    List<ModuleIr.GlobalIr> loweredGlobals = new ArrayList<>();
    Map<String, ModuleIr.FunctionIr> loweredFunctions = new LinkedHashMap<>();

    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      if (declaration instanceof AggregateDefinition aggregateDefinition) {
        ModuleIr.AggregateTypeIr lowered = lowerAggregateDefinition(aggregateDefinition);
        loweredAggregates.add(lowered);
        aggregates.put(new AggregateKey(lowered.kind(), lowered.name()), lowered);
      } else if (declaration instanceof EnumDefinition) {
        // Enum constants are resolved at compile time, no IR needed
      } else if (declaration instanceof TypedefDeclaration typedefDeclaration
          && typedefDeclaration.aggregateDefinition() != null) {
        AggregateDefinition aggregateDef = typedefDeclaration.aggregateDefinition();
        if (aggregateDef.name().isEmpty()) {
          // For anonymous struct/union in typedef, use the typedef name as the aggregate name
          AggregateDefinition namedAggregateDef =
              new AggregateDefinition(
                  aggregateDef.kind(), typedefDeclaration.name(), aggregateDef.members());
          ModuleIr.AggregateTypeIr lowered = lowerAggregateDefinition(namedAggregateDef);
          loweredAggregates.add(lowered);
          aggregates.put(new AggregateKey(lowered.kind(), lowered.name()), lowered);
        } else {
          ModuleIr.AggregateTypeIr lowered = lowerAggregateDefinition(aggregateDef);
          loweredAggregates.add(lowered);
          aggregates.put(new AggregateKey(lowered.kind(), lowered.name()), lowered);
        }
      } else if (declaration instanceof GlobalVariableDeclaration globalVariableDeclaration) {
        loweredGlobals.addAll(lowerGlobalDeclaration(globalVariableDeclaration.declaration()));
      } else if (declaration instanceof FunctionDefinition functionDefinition) {
        loweredFunctions.put(
            functionDefinition.name(), lowerFunctionDefinition(functionDefinition));
      }
    }

    declareFcApiAggregates(loweredAggregates);
    declareFcApiFunctions(loweredFunctions, calledFunctions);
    declareBuiltinFunctions(loweredFunctions, calledFunctions);

    return new ModuleIr(
        List.copyOf(loweredAggregates),
        List.copyOf(loweredFunctions.values()),
        List.copyOf(loweredGlobals));
  }

  private Set<String> collectCalledFunctions(TranslationUnit translationUnit) {
    Set<String> called = new HashSet<>();
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      if (declaration instanceof FunctionDefinition functionDefinition
          && functionDefinition.body() != null) {
        collectCalledFunctions(functionDefinition.body(), called);
      }
    }
    return called;
  }

  private void collectCalledFunctions(CompoundStatement body, Set<String> called) {
    for (Statement stmt : body.statements()) {
      collectCalledFunctions(stmt, called);
    }
  }

  private void collectCalledFunctions(Statement stmt, Set<String> called) {
    if (stmt instanceof CompoundStatement compound) {
      collectCalledFunctions(compound, called);
    } else if (stmt instanceof IfStatement ifStmt) {
      collectCalledFromExpression(ifStmt.condition(), called);
      collectCalledFunctions(ifStmt.thenBranch(), called);
      if (ifStmt.elseBranch() != null) {
        collectCalledFunctions(ifStmt.elseBranch(), called);
      }
    } else if (stmt instanceof WhileStatement whileStmt) {
      collectCalledFromExpression(whileStmt.condition(), called);
      collectCalledFunctions(whileStmt.body(), called);
    } else if (stmt instanceof ForStatement forStmt) {
      if (forStmt.initializer() instanceof ExpressionForInitializer exprInit) {
        collectCalledFromExpression(exprInit.expression(), called);
      }
      if (forStmt.condition() != null) {
        collectCalledFromExpression(forStmt.condition(), called);
      }
      if (forStmt.update() != null) {
        collectCalledFromExpression(forStmt.update(), called);
      }
      collectCalledFunctions(forStmt.body(), called);
    } else if (stmt instanceof SwitchStatement switchStmt) {
      collectCalledFromExpression(switchStmt.expression(), called);
      collectCalledFunctions(switchStmt.body(), called);
    } else if (stmt instanceof CaseStatement caseStmt) {
      collectCalledFromExpression(caseStmt.value(), called);
      collectCalledFunctions(caseStmt.statement(), called);
    } else if (stmt instanceof DefaultStatement defaultStmt) {
      collectCalledFunctions(defaultStmt.statement(), called);
    } else if (stmt instanceof ReturnStatement returnStmt) {
      if (returnStmt.expression() != null) {
        collectCalledFromExpression(returnStmt.expression(), called);
      }
    } else if (stmt instanceof ExpressionStatement exprStmt) {
      if (exprStmt.expression() != null) {
        collectCalledFromExpression(exprStmt.expression(), called);
      }
    } else if (stmt instanceof VariableDeclarationStatement varDecl) {
      for (InitDeclarator initDeclarator : varDecl.declaration().declarators()) {
        if (initDeclarator.initializer() != null) {
          collectCalledFromInitializer(initDeclarator.initializer(), called);
        }
      }
    }
  }

  private void collectCalledFromExpression(Expression expr, Set<String> called) {
    if (expr instanceof CallExpression callExpr) {
      if (callExpr.callee() instanceof IdentifierExpression ident) {
        called.add(ident.name());
      }
      for (Expression arg : callExpr.arguments()) {
        collectCalledFromExpression(arg, called);
      }
    } else if (expr instanceof BinaryExpression binary) {
      collectCalledFromExpression(binary.left(), called);
      collectCalledFromExpression(binary.right(), called);
    } else if (expr instanceof UnaryExpression unary) {
      collectCalledFromExpression(unary.operand(), called);
    } else if (expr instanceof AssignmentExpression assign) {
      collectCalledFromExpression(assign.target(), called);
      collectCalledFromExpression(assign.value(), called);
    } else if (expr instanceof IndexExpression index) {
      collectCalledFromExpression(index.target(), called);
      collectCalledFromExpression(index.index(), called);
    } else if (expr instanceof MemberAccessExpression member) {
      collectCalledFromExpression(member.target(), called);
    } else if (expr instanceof PostfixExpression postfix) {
      collectCalledFromExpression(postfix.operand(), called);
    } else if (expr instanceof CommaExpression comma) {
      for (Expression e : comma.expressions()) {
        collectCalledFromExpression(e, called);
      }
    } else if (expr instanceof CastExpression cast) {
      collectCalledFromExpression(cast.expression(), called);
    }
  }

  private void collectCalledFromInitializer(Initializer init, Set<String> called) {
    if (init instanceof ExpressionInitializer exprInit) {
      collectCalledFromExpression(exprInit.expression(), called);
    } else if (init instanceof InitializerList list) {
      for (Initializer nested : list.initializers()) {
        collectCalledFromInitializer(nested, called);
      }
    }
  }

  private void declareFcApiAggregates(List<ModuleIr.AggregateTypeIr> loweredAggregates) {
    var I = new ModuleIr.IrType("int", 0, List.of());
    var C = new ModuleIr.IrType("char", 0, List.of());
    var CP = new ModuleIr.IrType("char", 1, List.of());
    var DSRP =
        new ModuleIr.IrType("DeviceServiceRoutine", AggregateKind.STRUCT, 1, List.of(), null);
    var C8 = new ModuleIr.IrType("char", 0, List.of(8));
    var C11 = new ModuleIr.IrType("char", 0, List.of(11));
    var C256 = new ModuleIr.IrType("char", 0, List.of(256));

    List<ModuleIr.AggregateMemberIr> mem;
    var AK = AggregateKind.STRUCT;

    // struct DeviceServiceRoutine
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("name", C8),
            new ModuleIr.AggregateMemberIr("crubase", I),
            new ModuleIr.AggregateMemberIr("addr", I),
            new ModuleIr.AggregateMemberIr("unit", C),
            new ModuleIr.AggregateMemberIr("cpuSup", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "DeviceServiceRoutine", mem));

    // struct SystemInformation
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("dsrList", DSRP),
            new ModuleIr.AggregateMemberIr("currentDsr", DSRP),
            new ModuleIr.AggregateMemberIr("currentPath", CP),
            new ModuleIr.AggregateMemberIr("vdp_io_buf", I),
            new ModuleIr.AggregateMemberIr("vdp_type", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "SystemInformation", mem));

    // struct SamsInformation
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("next_page", I),
            new ModuleIr.AggregateMemberIr("total_pages", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "SamsInformation", mem));

    // struct PAB
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("OpCode", C),
            new ModuleIr.AggregateMemberIr("Status", C),
            new ModuleIr.AggregateMemberIr("VDPBuffer", I),
            new ModuleIr.AggregateMemberIr("RecordLength", C),
            new ModuleIr.AggregateMemberIr("CharCount", C),
            new ModuleIr.AggregateMemberIr("RecordNumber", I),
            new ModuleIr.AggregateMemberIr("ScreenOffset", C),
            new ModuleIr.AggregateMemberIr("NameLength", C),
            new ModuleIr.AggregateMemberIr("pName", CP));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "PAB", mem));

    // struct AddInfo
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("buffer", I),
            new ModuleIr.AggregateMemberIr("first_sector", I),
            new ModuleIr.AggregateMemberIr("flags", C),
            new ModuleIr.AggregateMemberIr("recs_per_sec", C),
            new ModuleIr.AggregateMemberIr("eof_offset", C),
            new ModuleIr.AggregateMemberIr("rec_length", C),
            new ModuleIr.AggregateMemberIr("records", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "AddInfo", mem));

    // struct DirEntry
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("name", C11),
            new ModuleIr.AggregateMemberIr("type", I),
            new ModuleIr.AggregateMemberIr("sectors", I),
            new ModuleIr.AggregateMemberIr("reclen", I),
            new ModuleIr.AggregateMemberIr("ts_hour", C),
            new ModuleIr.AggregateMemberIr("ts_min", C),
            new ModuleIr.AggregateMemberIr("ts_second", C),
            new ModuleIr.AggregateMemberIr("ts_year", I),
            new ModuleIr.AggregateMemberIr("ts_month", C),
            new ModuleIr.AggregateMemberIr("ts_day", C));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "DirEntry", mem));

    // struct VolInfo
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("volname", C11),
            new ModuleIr.AggregateMemberIr("total", I),
            new ModuleIr.AggregateMemberIr("available", I),
            new ModuleIr.AggregateMemberIr("timestamps", C),
            new ModuleIr.AggregateMemberIr("dsr", DSRP));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "VolInfo", mem));

    // struct DateTime
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("year", I),
            new ModuleIr.AggregateMemberIr("month", C),
            new ModuleIr.AggregateMemberIr("day", C),
            new ModuleIr.AggregateMemberIr("hours", C),
            new ModuleIr.AggregateMemberIr("minutes", C),
            new ModuleIr.AggregateMemberIr("seconds", C),
            new ModuleIr.AggregateMemberIr("pm", C),
            new ModuleIr.AggregateMemberIr("dayOfWeek", C));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "DateTime", mem));

    // struct LpcPlaybackCtx
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("addr", CP),
            new ModuleIr.AggregateMemberIr("remaining", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "LpcPlaybackCtx", mem));

    // struct MouseData
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("mx", C),
            new ModuleIr.AggregateMemberIr("my", C),
            new ModuleIr.AggregateMemberIr("buttons", C),
            new ModuleIr.AggregateMemberIr("pointerx", I),
            new ModuleIr.AggregateMemberIr("pointery", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "MouseData", mem));

    // struct SocketBuffer
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("socket_id", I),
            new ModuleIr.AggregateMemberIr("buffer", C256),
            new ModuleIr.AggregateMemberIr("available", I),
            new ModuleIr.AggregateMemberIr("lastline", C256),
            new ModuleIr.AggregateMemberIr("loaded", I),
            new ModuleIr.AggregateMemberIr("tls", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "SocketBuffer", mem));

    // struct List
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("addr", CP),
            new ModuleIr.AggregateMemberIr("end", CP),
            new ModuleIr.AggregateMemberIr("ceiling", CP));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "List", mem));

    // struct ListEntry
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("length", I),
            new ModuleIr.AggregateMemberIr("data", new ModuleIr.IrType("char", 0, List.of(1))));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "ListEntry", mem));

    // struct GfxInformation
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("isPal", I),
            new ModuleIr.AggregateMemberIr("vdp_type", I),
            new ModuleIr.AggregateMemberIr("mode", I),
            new ModuleIr.AggregateMemberIr("width", I),
            new ModuleIr.AggregateMemberIr("height", I),
            new ModuleIr.AggregateMemberIr("physical_width", I),
            new ModuleIr.AggregateMemberIr("physical_height", I),
            new ModuleIr.AggregateMemberIr("colors", I),
            new ModuleIr.AggregateMemberIr("color_model", I),
            new ModuleIr.AggregateMemberIr("sprite_count", I),
            new ModuleIr.AggregateMemberIr("display_page", I),
            new ModuleIr.AggregateMemberIr("draw_page", I),
            new ModuleIr.AggregateMemberIr("page_count", I),
            new ModuleIr.AggregateMemberIr("capabilities", I),
            new ModuleIr.AggregateMemberIr("image_addr", I),
            new ModuleIr.AggregateMemberIr("pattern_addr", I),
            new ModuleIr.AggregateMemberIr("color_addr", I),
            new ModuleIr.AggregateMemberIr("sprite_addr", I),
            new ModuleIr.AggregateMemberIr("sprite_pattern_addr", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "GfxInformation", mem));

    // struct GfxSpriteStatus
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("collision", I),
            new ModuleIr.AggregateMemberIr("fifth_sprite", I),
            new ModuleIr.AggregateMemberIr("overflow", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "GfxSpriteStatus", mem));

    // struct GfxCopy
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("source_page", I),
            new ModuleIr.AggregateMemberIr("destination_page", I),
            new ModuleIr.AggregateMemberIr("x1", I),
            new ModuleIr.AggregateMemberIr("y1", I),
            new ModuleIr.AggregateMemberIr("x2", I),
            new ModuleIr.AggregateMemberIr("y2", I),
            new ModuleIr.AggregateMemberIr("destination_x", I),
            new ModuleIr.AggregateMemberIr("destination_y", I),
            new ModuleIr.AggregateMemberIr("op", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "GfxCopy", mem));

    // struct F18aGpuInfo
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("version", I),
            new ModuleIr.AggregateMemberIr("free_addr", I),
            new ModuleIr.AggregateMemberIr("vector_table", I),
            new ModuleIr.AggregateMemberIr("user_vector_table", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "F18aGpuInfo", mem));

    // struct GpuCall
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("func", C),
            new ModuleIr.AggregateMemberIr("status", C),
            new ModuleIr.AggregateMemberIr("arg", new ModuleIr.IrType("int", 0, List.of(6))),
            new ModuleIr.AggregateMemberIr("result", new ModuleIr.IrType("int", 0, List.of(6))));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "GpuCall", mem));

    var tuiWindowPtr = new ModuleIr.IrType("tui_window", AggregateKind.STRUCT, 1, List.of(), null);
    var tuiWidgetPtr = new ModuleIr.IrType("tui_widget", AggregateKind.STRUCT, 1, List.of(), null);

    // struct tui_widget
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("type", I),
            new ModuleIr.AggregateMemberIr("x", I),
            new ModuleIr.AggregateMemberIr("y", I),
            new ModuleIr.AggregateMemberIr("w", I),
            new ModuleIr.AggregateMemberIr("h", I),
            new ModuleIr.AggregateMemberIr("flags", C),
            new ModuleIr.AggregateMemberIr("parent", tuiWindowPtr),
            new ModuleIr.AggregateMemberIr("next", tuiWidgetPtr));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "tui_widget", mem));

    // struct tui_window
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("x", I),
            new ModuleIr.AggregateMemberIr("y", I),
            new ModuleIr.AggregateMemberIr("w", I),
            new ModuleIr.AggregateMemberIr("h", I),
            new ModuleIr.AggregateMemberIr("cx", I),
            new ModuleIr.AggregateMemberIr("cy", I),
            new ModuleIr.AggregateMemberIr("cw", I),
            new ModuleIr.AggregateMemberIr("ch", I),
            new ModuleIr.AggregateMemberIr("fg", I),
            new ModuleIr.AggregateMemberIr("bg", I),
            new ModuleIr.AggregateMemberIr("border_flags", C),
            new ModuleIr.AggregateMemberIr("title", new ModuleIr.IrType("char", 0, List.of(41))),
            new ModuleIr.AggregateMemberIr("children", tuiWidgetPtr),
            new ModuleIr.AggregateMemberIr("focus", tuiWidgetPtr),
            new ModuleIr.AggregateMemberIr("next", tuiWindowPtr));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "tui_window", mem));

    // struct tui_event
    mem =
        List.of(
            new ModuleIr.AggregateMemberIr("type", I),
            new ModuleIr.AggregateMemberIr("widget", tuiWidgetPtr),
            new ModuleIr.AggregateMemberIr("key", I),
            new ModuleIr.AggregateMemberIr("mx", I),
            new ModuleIr.AggregateMemberIr("my", I),
            new ModuleIr.AggregateMemberIr("buttons", I));
    addAgg(loweredAggregates, new ModuleIr.AggregateTypeIr(AK, "tui_event", mem));
  }

  private void addAgg(List<ModuleIr.AggregateTypeIr> list, ModuleIr.AggregateTypeIr agg) {
    aggregates.put(new AggregateKey(agg.kind(), agg.name()), agg);
    list.add(agg);
  }

  private void declareFcApiFunctions(
      Map<String, ModuleIr.FunctionIr> loweredFunctions, Set<String> calledFunctions) {
    for (ApiSymbol api : apiRegistry.symbols()) {
      if (api.unsupported()) {
        continue;
      }
      if (loweredFunctions.containsKey(api.name())) {
        continue;
      }
      if (!calledFunctions.contains(api.name())) {
        continue;
      }
      List<ModuleIr.ParameterIr> parameters = new ArrayList<>();
      for (String paramTypeString : api.parameterTypes()) {
        ModuleIr.IrType paramType = parseApiIrType(paramTypeString);
        parameters.add(new ModuleIr.ParameterIr("", paramType));
      }
      ModuleIr.IrType returnType = parseApiIrType(api.returnType());
      ModuleIr.FunctionIr functionIr =
          new ModuleIr.FunctionIr(
              api.name(), returnType, List.copyOf(parameters), List.of(), true, null);
      loweredFunctions.put(api.name(), functionIr);
    }
  }

  private void declareBuiltinFunctions(
      Map<String, ModuleIr.FunctionIr> loweredFunctions, Set<String> calledFunctions) {
    String[] builtins = {"sams_malloc", "sams_calloc", "sams_free"};
    for (String name : builtins) {
      if (loweredFunctions.containsKey(name)) {
        continue;
      }
      if (!calledFunctions.contains(name)) {
        continue;
      }
      ModuleIr.IrType intType = new ModuleIr.IrType("int", null, 0, List.of(), null);
      ModuleIr.IrType handleType = new ModuleIr.IrType("handle", null, 0, List.of(), null);
      ModuleIr.IrType handlePtrType = new ModuleIr.IrType("handle", null, 1, List.of(), null);

      List<ModuleIr.ParameterIr> parameters;
      ModuleIr.IrType returnType;
      if (name.equals("sams_malloc")) {
        parameters =
            List.of(
                new ModuleIr.ParameterIr("", intType), new ModuleIr.ParameterIr("", handlePtrType));
        returnType = intType;
      } else if (name.equals("sams_calloc")) {
        parameters =
            List.of(
                new ModuleIr.ParameterIr("", intType),
                new ModuleIr.ParameterIr("", intType),
                new ModuleIr.ParameterIr("", handlePtrType));
        returnType = intType;
      } else {
        parameters = List.of(new ModuleIr.ParameterIr("", handlePtrType));
        returnType = intType;
      }

      ModuleIr.FunctionIr functionIr =
          new ModuleIr.FunctionIr(name, returnType, parameters, List.of(), true, null);
      loweredFunctions.put(name, functionIr);
    }

    String[] cruBuiltins = {"cru_set", "cru_clear", "cru_test", "cru_write", "cru_read"};
    for (String name : cruBuiltins) {
      if (loweredFunctions.containsKey(name)) {
        continue;
      }
      if (!calledFunctions.contains(name)) {
        continue;
      }
      ModuleIr.IrType intType = new ModuleIr.IrType("int", null, 0, List.of(), null);
      ModuleIr.IrType boolType = new ModuleIr.IrType("bool", null, 0, List.of(), null);
      ModuleIr.IrType voidType = new ModuleIr.IrType("void", null, 0, List.of(), null);

      List<ModuleIr.ParameterIr> parameters;
      ModuleIr.IrType returnType;
      if (name.equals("cru_set") || name.equals("cru_clear")) {
        parameters = List.of(new ModuleIr.ParameterIr("", intType));
        returnType = voidType;
      } else if (name.equals("cru_test")) {
        parameters = List.of(new ModuleIr.ParameterIr("", intType));
        returnType = boolType;
      } else if (name.equals("cru_write")) {
        parameters =
            List.of(
                new ModuleIr.ParameterIr("", intType),
                new ModuleIr.ParameterIr("", intType),
                new ModuleIr.ParameterIr("", intType));
        returnType = voidType;
      } else {
        parameters =
            List.of(new ModuleIr.ParameterIr("", intType), new ModuleIr.ParameterIr("", intType));
        returnType = intType;
      }

      ModuleIr.FunctionIr functionIr =
          new ModuleIr.FunctionIr(name, returnType, parameters, List.of(), true, null);
      loweredFunctions.put(name, functionIr);
    }

    String[] vdpBuiltins = {
      "vdp_set_address",
      "vdp_set_address_write",
      "vdp_write_byte",
      "vdp_read_byte",
      "vdp_status",
      "vdp_set_register",
      "vdp_write_bytes",
      "vdp_read_bytes"
    };
    for (String name : vdpBuiltins) {
      if (loweredFunctions.containsKey(name)) {
        continue;
      }
      if (!calledFunctions.contains(name)) {
        continue;
      }
      ModuleIr.IrType intType = new ModuleIr.IrType("int", null, 0, List.of(), null);
      ModuleIr.IrType voidType = new ModuleIr.IrType("void", null, 0, List.of(), null);
      ModuleIr.IrType charPtrType = new ModuleIr.IrType("char", null, 1, List.of(), null);

      List<ModuleIr.ParameterIr> parameters;
      ModuleIr.IrType returnType;
      if (name.equals("vdp_write_bytes") || name.equals("vdp_read_bytes")) {
        parameters =
            List.of(
                new ModuleIr.ParameterIr("", intType), new ModuleIr.ParameterIr("", charPtrType));
        returnType = voidType;
      } else if (name.equals("vdp_set_register")) {
        ModuleIr.IrType charType = new ModuleIr.IrType("char", null, 0, List.of(), null);
        parameters =
            List.of(new ModuleIr.ParameterIr("", charType), new ModuleIr.ParameterIr("", charType));
        returnType = voidType;
      } else if (name.equals("vdp_read_byte") || name.equals("vdp_status")) {
        ModuleIr.IrType charType = new ModuleIr.IrType("char", null, 0, List.of(), null);
        parameters = List.of();
        returnType = charType;
      } else if (name.equals("vdp_write_byte")) {
        ModuleIr.IrType charType = new ModuleIr.IrType("char", null, 0, List.of(), null);
        parameters = List.of(new ModuleIr.ParameterIr("", charType));
        returnType = voidType;
      } else {
        parameters = List.of(new ModuleIr.ParameterIr("", intType));
        returnType = voidType;
      }

      ModuleIr.FunctionIr functionIr =
          new ModuleIr.FunctionIr(name, returnType, parameters, List.of(), true, null);
      loweredFunctions.put(name, functionIr);
    }

    ModuleIr.IrType doubleType = new ModuleIr.IrType("double", null, 0, List.of(), null);
    ModuleIr.IrType intType = new ModuleIr.IrType("int", null, 0, List.of(), null);

    String[] floatBuiltins = {
      "__adddf3",
      "__subdf3",
      "__muldf3",
      "__divdf3",
      "__eqdf2",
      "d_compare",
      "__floatsidf",
      "__fixdfsi"
    };
    for (String name : floatBuiltins) {
      if (loweredFunctions.containsKey(name)) {
        continue;
      }
      if (!calledFunctions.contains(name)) {
        continue;
      }

      List<ModuleIr.ParameterIr> parameters;
      ModuleIr.IrType returnType;
      if (name.equals("__floatsidf")) {
        parameters = List.of(new ModuleIr.ParameterIr("", intType));
        returnType = doubleType;
      } else if (name.equals("__fixdfsi")) {
        parameters = List.of(new ModuleIr.ParameterIr("", doubleType));
        returnType = intType;
      } else if (name.equals("__eqdf2") || name.equals("d_compare")) {
        parameters =
            List.of(
                new ModuleIr.ParameterIr("", doubleType), new ModuleIr.ParameterIr("", doubleType));
        returnType = intType;
      } else {
        parameters =
            List.of(
                new ModuleIr.ParameterIr("", doubleType), new ModuleIr.ParameterIr("", doubleType));
        returnType = doubleType;
      }

      ModuleIr.FunctionIr functionIr =
          new ModuleIr.FunctionIr(name, returnType, parameters, List.of(), true, null);
      loweredFunctions.put(name, functionIr);
    }
  }

  private ModuleIr.IrType parseApiIrType(String typeString) {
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
      ModuleIr.IrType retType = parseApiIrType(retTypeStr);
      String paramsStr = inner.substring(parenOpen + 1, inner.length() - 1).trim();
      List<ModuleIr.IrType> paramTypes = new ArrayList<>();
      if (!paramsStr.isEmpty()) {
        for (String param : splitApiParams(paramsStr)) {
          paramTypes.add(parseApiIrType(param.trim()));
        }
      }
      return new ModuleIr.IrType("funcptr", null, 0, List.of(), null, retType, paramTypes);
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

    return new ModuleIr.IrType(base, kind, pointerDepth, List.of(), null);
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

  private void collectTopLevelNames(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      if (declaration instanceof GlobalVariableDeclaration globalVariableDeclaration) {
        VariableDeclaration variableDeclaration = globalVariableDeclaration.declaration();
        for (InitDeclarator initDeclarator : variableDeclaration.declarators()) {
          globals.put(
              initDeclarator.declarator().name(),
              toIrType(variableDeclaration.type(), initDeclarator.declarator()));
        }
        continue;
      }

      if (declaration instanceof FunctionDefinition functionDefinition) {
        functions.put(functionDefinition.name(), lowerFunctionHeader(functionDefinition));
      }
    }
  }

  private void collectTypeAliases(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      if (declaration instanceof TypedefDeclaration typedefDeclaration) {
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
        typeAliases.put(typedefDeclaration.name(), resolveTypeName(type, new HashSet<>()));
      }
    }
  }

  private void populateBuiltinEnumConstants() {
    enumConstants.putAll(com.jedimatt42.expanse.sema.VocabConstants.getConstants());
    enumConstants.putAll(com.jedimatt42.expanse.sema.KscanConstants.getConstants());
    enumConstants.putAll(XfcConstants.integerConstants(compileInfo));
  }

  private void collectEnumConstants(TranslationUnit translationUnit) {
    for (ExternalDeclaration declaration : translationUnit.declarations()) {
      if (declaration instanceof EnumDefinition enumDefinition) {
        int nextValue = 0;
        for (EnumConstant constant : enumDefinition.constants()) {
          if (constant.value() != null) {
            nextValue = evaluateConstantExpression(constant.value());
          }
          enumConstants.put(constant.name(), nextValue);
          nextValue++;
        }
      }
    }
  }

  private int evaluateConstantExpression(Expression expression) {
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
      throw new IllegalStateException(
          "undefined identifier in enum constant: " + identifier.name());
    }
    if (expression instanceof SizeofExpression sizeofExpression) {
      return irTypeStorageSize(toIrType(sizeofExpression.typeName(), 0));
    }
    if (expression instanceof CastExpression cast) {
      return evaluateConstantExpression(cast.expression());
    }
    if (expression instanceof UnaryExpression unary) {
      int operand = evaluateConstantExpression(unary.operand());
      return switch (unary.operator()) {
        case "+" -> operand;
        case "-" -> -operand;
        case "!" -> operand == 0 ? 1 : 0;
        case "~" -> ~operand;
        default -> throw new IllegalStateException("unsupported unary operator in enum constant");
      };
    }
    if (expression instanceof BinaryExpression binary) {
      int left = evaluateConstantExpression(binary.left());
      int right = evaluateConstantExpression(binary.right());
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
        default -> throw new IllegalStateException("unsupported binary operator in enum constant");
      };
    }
    throw new IllegalStateException(
        "unsupported expression in enum constant: " + expression.getClass().getSimpleName());
  }

  private String effectiveAggregateName(TypedefDeclaration typedefDeclaration) {
    AggregateDefinition aggregateDefinition = typedefDeclaration.aggregateDefinition();
    return aggregateDefinition.name().isEmpty()
        ? typedefDeclaration.name()
        : aggregateDefinition.name();
  }

  private ModuleIr.AggregateTypeIr lowerAggregateDefinition(AggregateDefinition definition) {
    List<ModuleIr.AggregateMemberIr> members = new ArrayList<>();
    for (AggregateMember member : definition.members()) {
      members.add(
          new ModuleIr.AggregateMemberIr(
              member.declarator().name(), toIrType(member.type(), member.declarator())));
    }
    return new ModuleIr.AggregateTypeIr(definition.kind(), definition.name(), List.copyOf(members));
  }

  private List<ModuleIr.GlobalIr> lowerGlobalDeclaration(VariableDeclaration declaration) {
    List<ModuleIr.GlobalIr> lowered = new ArrayList<>();
    for (InitDeclarator initDeclarator : declaration.declarators()) {
      ModuleIr.IrType type = toIrType(declaration.type(), initDeclarator.declarator());
      ModuleIr.InitializerIr initializer =
          initDeclarator.initializer() == null
              ? null
              : lowerInitializer(initDeclarator.initializer());
      lowered.add(
          new ModuleIr.GlobalIr(
              initDeclarator.declarator().name(),
              type,
              initializer,
              false,
              locationOf(initDeclarator)));
    }
    return List.copyOf(lowered);
  }

  private ModuleIr.FunctionIr lowerFunctionDefinition(FunctionDefinition definition) {
    ArrayList<ModuleIr.LocalIr> locals = new ArrayList<>();
    currentLocals = locals;
    scopes.clear();
    pushScope();

    List<ModuleIr.ParameterIr> parameters = lowerParameters(definition.parameters());
    for (ModuleIr.ParameterIr parameter : parameters) {
      scopes
          .peek()
          .put(
              parameter.name(),
              new ReferenceBinding(ModuleIr.ReferenceKind.PARAMETER, parameter.type()));
    }

    String previousFunctionName = currentFunctionName;
    currentFunctionName = definition.name();
    ModuleIr.BlockIr body =
        definition.asmText() != null || definition.gpuText() != null
            ? null
            : lowerBlock(definition.body(), false);
    currentFunctionName = previousFunctionName;

    popScope();
    currentLocals = new ArrayList<>();

    return new ModuleIr.FunctionIr(
        definition.name(),
        toIrType(definition.returnType(), definition.pointerDepth()),
        parameters,
        List.copyOf(locals),
        false,
        definition.bankId(),
        definition.asmText(),
        definition.gpuText(),
        body,
        locationOf(definition));
  }

  private ModuleIr.FunctionIr lowerFunctionHeader(FunctionDefinition definition) {
    return new ModuleIr.FunctionIr(
        definition.name(),
        toIrType(definition.returnType(), definition.pointerDepth()),
        lowerParameters(definition.parameters()),
        List.of(),
        false,
        definition.bankId(),
        definition.asmText(),
        definition.gpuText(),
        null,
        locationOf(definition));
  }

  private SourceLocation locationOf(Object node) {
    return sourceMap.location(node);
  }

  private List<ModuleIr.ParameterIr> lowerParameters(List<Parameter> parameters) {
    List<ModuleIr.ParameterIr> lowered = new ArrayList<>();
    for (Parameter parameter : parameters) {
      ModuleIr.IrType type = toIrType(parameter.type(), parameter.declarator());
      if (!type.arrayLengths().isEmpty()) {
        type =
            new ModuleIr.IrType(
                type.name(),
                type.aggregateKind(),
                type.pointerDepth() + 1,
                List.of(),
                type.handleTarget());
      }
      lowered.add(new ModuleIr.ParameterIr(parameter.declarator().name(), type));
    }
    return List.copyOf(lowered);
  }

  private ModuleIr.BlockIr lowerBlock(CompoundStatement compoundStatement, boolean createScope) {
    if (createScope) {
      pushScope();
    }

    List<ModuleIr.StatementIr> statements = new ArrayList<>();
    for (Statement statement : compoundStatement.statements()) {
      statements.add(lowerStatement(statement));
    }

    if (createScope) {
      popScope();
    }
    return new ModuleIr.BlockIr(List.copyOf(statements));
  }

  private ModuleIr.StatementIr lowerStatement(Statement statement) {
    if (statement instanceof CompoundStatement compoundStatement) {
      return lowerBlock(compoundStatement, true);
    }
    if (statement instanceof IfStatement ifStatement) {
      return new ModuleIr.IfIr(
          lowerExpression(ifStatement.condition()),
          lowerStatement(ifStatement.thenBranch()),
          ifStatement.elseBranch() == null ? null : lowerStatement(ifStatement.elseBranch()));
    }
    if (statement instanceof SwitchStatement switchStatement) {
      return new ModuleIr.SwitchIr(
          lowerExpression(switchStatement.expression()), lowerStatement(switchStatement.body()));
    }
    if (statement instanceof CaseStatement caseStatement) {
      return new ModuleIr.CaseIr(
          lowerCaseValue(caseStatement.value()), lowerStatement(caseStatement.statement()));
    }
    if (statement instanceof DefaultStatement defaultStatement) {
      return new ModuleIr.DefaultIr(lowerStatement(defaultStatement.statement()));
    }
    if (statement instanceof WhileStatement whileStatement) {
      return new ModuleIr.WhileIr(
          lowerExpression(whileStatement.condition()), lowerStatement(whileStatement.body()));
    }
    if (statement instanceof ForStatement forStatement) {
      pushScope();
      ModuleIr.ForInitializerIr initializer = lowerForInitializer(forStatement);
      ModuleIr.ExpressionIr condition =
          forStatement.condition() == null ? null : lowerExpression(forStatement.condition());
      ModuleIr.ExpressionIr update =
          forStatement.update() == null ? null : lowerExpression(forStatement.update());
      ModuleIr.StatementIr body = lowerStatement(forStatement.body());
      popScope();
      return new ModuleIr.ForIr(initializer, condition, update, body);
    }
    if (statement instanceof ReturnStatement returnStatement) {
      return new ModuleIr.ReturnIr(
          returnStatement.expression() == null
              ? null
              : lowerExpression(returnStatement.expression()));
    }
    if (statement instanceof BreakStatement) {
      return new ModuleIr.BreakIr();
    }
    if (statement instanceof ContinueStatement) {
      return new ModuleIr.ContinueIr();
    }
    if (statement instanceof ExpressionStatement expressionStatement) {
      return new ModuleIr.ExpressionStatementIr(
          expressionStatement.expression() == null
              ? null
              : lowerExpression(expressionStatement.expression()));
    }

    VariableDeclarationStatement declarationStatement = (VariableDeclarationStatement) statement;
    return new ModuleIr.VariableDeclarationStatementIr(
        lowerLocalVariableDeclaration(declarationStatement.declaration()));
  }

  private ModuleIr.ForInitializerIr lowerForInitializer(ForStatement forStatement) {
    if (forStatement.initializer() instanceof ExpressionForInitializer expressionInitializer) {
      return new ModuleIr.ExpressionForInitializerIr(
          lowerExpression(expressionInitializer.expression()));
    }
    if (forStatement.initializer()
        instanceof VariableDeclarationForInitializer variableInitializer) {
      return new ModuleIr.VariableDeclarationForInitializerIr(
          lowerLocalVariableDeclaration(variableInitializer.declaration()));
    }
    return null;
  }

  private List<ModuleIr.VariableInitIr> lowerLocalVariableDeclaration(
      VariableDeclaration declaration) {
    List<ModuleIr.VariableInitIr> lowered = new ArrayList<>();
    for (InitDeclarator initDeclarator : declaration.declarators()) {
      ModuleIr.IrType type = toIrType(declaration.type(), initDeclarator.declarator());
      declareLocal(initDeclarator.declarator().name(), type);
      ModuleIr.InitializerIr initializer =
          initDeclarator.initializer() == null
              ? null
              : lowerInitializer(initDeclarator.initializer());
      lowered.add(
          new ModuleIr.VariableInitIr(initDeclarator.declarator().name(), type, initializer));
    }
    return List.copyOf(lowered);
  }

  private ModuleIr.InitializerIr lowerInitializer(Initializer initializer) {
    if (initializer instanceof PatternInitializer patternInitializer) {
      return new ModuleIr.PatternInitializerIr(patternInitializer.data());
    }

    if (initializer instanceof ExpressionInitializer expressionInitializer) {
      return new ModuleIr.ExpressionInitializerIr(
          lowerExpression(expressionInitializer.expression()));
    }

    InitializerList initializerList = (InitializerList) initializer;
    List<ModuleIr.InitializerIr> lowered = new ArrayList<>();
    for (Initializer nested : initializerList.initializers()) {
      lowered.add(lowerInitializer(nested));
    }
    return new ModuleIr.InitializerListIr(List.copyOf(lowered));
  }

  private ModuleIr.ExpressionIr lowerExpression(Expression expression) {
    if (expression instanceof IdentifierExpression identifierExpression) {
      ReferenceBinding local = resolveReference(identifierExpression.name());
      if (local != null) {
        return new ModuleIr.ReferenceIr(identifierExpression.name(), local.kind(), local.type());
      }
      if (globals.containsKey(identifierExpression.name())) {
        return new ModuleIr.ReferenceIr(
            identifierExpression.name(),
            ModuleIr.ReferenceKind.GLOBAL,
            globals.get(identifierExpression.name()));
      }
      if (functions.containsKey(identifierExpression.name())) {
        ModuleIr.FunctionIr function = functions.get(identifierExpression.name());
        ModuleIr.IrType funcptrType = funcPtrTypeFor(function);
        return new ModuleIr.ReferenceIr(
            identifierExpression.name(), ModuleIr.ReferenceKind.FUNCTION, funcptrType);
      }
      Integer builtinInt = resolveBuiltinIntConstant(identifierExpression);
      if (builtinInt != null) {
        return new ModuleIr.IntegerLiteralIr(String.valueOf(builtinInt));
      }
      if (XfcConstants.isStringConstant(identifierExpression.name())) {
        return new ModuleIr.StringLiteralIr(
            XfcConstants.toLiteralLexeme(resolveBuiltinStringConstant(identifierExpression)));
      }
      throw new IllegalStateException(
          "Unresolved identifier during IR lowering: " + identifierExpression.name());
    }
    if (expression instanceof IntegerLiteralExpression integerLiteralExpression) {
      return new ModuleIr.IntegerLiteralIr(integerLiteralExpression.lexeme());
    }
    if (expression instanceof CharacterLiteralExpression characterLiteralExpression) {
      return new ModuleIr.CharacterLiteralIr(characterLiteralExpression.lexeme());
    }
    if (expression instanceof StringLiteralExpression stringLiteralExpression) {
      return new ModuleIr.StringLiteralIr(stringLiteralExpression.lexeme());
    }
    if (expression instanceof BooleanLiteralExpression booleanLiteralExpression) {
      return new ModuleIr.BooleanLiteralIr(booleanLiteralExpression.value());
    }
    if (expression instanceof FloatLiteralExpression floatLiteralExpression) {
      return new ModuleIr.FloatLiteralIr(floatLiteralExpression.lexeme());
    }
    if (expression instanceof UnaryExpression unaryExpression) {
      return new ModuleIr.UnaryIr(
          unaryExpression.operator(), lowerExpression(unaryExpression.operand()));
    }
    if (expression instanceof BinaryExpression binaryExpression) {
      return new ModuleIr.BinaryIr(
          lowerExpression(binaryExpression.left()),
          binaryExpression.operator(),
          lowerExpression(binaryExpression.right()));
    }
    if (expression instanceof AssignmentExpression assignmentExpression) {
      return new ModuleIr.AssignmentIr(
          lowerExpression(assignmentExpression.target()),
          assignmentExpression.operator(),
          lowerExpression(assignmentExpression.value()));
    }
    if (expression instanceof CallExpression callExpression) {
      List<ModuleIr.ExpressionIr> arguments = new ArrayList<>();
      for (Expression argument : callExpression.arguments()) {
        arguments.add(lowerExpression(argument));
      }
      if (callExpression.callee() instanceof IdentifierExpression ident
          && (functions.containsKey(ident.name()) || isKnownFunctionName(ident.name()))) {
        return new ModuleIr.CallIr(ident.name(), List.copyOf(arguments));
      }
      return new ModuleIr.IndirectCallIr(
          lowerExpression(callExpression.callee()), List.copyOf(arguments));
    }
    if (expression instanceof IndexExpression indexExpression) {
      return new ModuleIr.IndexIr(
          lowerExpression(indexExpression.target()), lowerExpression(indexExpression.index()));
    }
    if (expression instanceof MemberAccessExpression memberAccessExpression) {
      return new ModuleIr.MemberAccessIr(
          lowerExpression(memberAccessExpression.target()), memberAccessExpression.member());
    }
    if (expression instanceof PostfixExpression postfixExpression) {
      return new ModuleIr.PostfixIr(
          lowerExpression(postfixExpression.operand()), postfixExpression.operator());
    }

    if (expression instanceof SizeofExpression sizeofExpression) {
      return new ModuleIr.SizeofIr(toIrType(sizeofExpression.typeName(), 0));
    }

    if (expression instanceof CastExpression castExpression) {
      return new ModuleIr.CastIr(
          toIrType(castExpression.targetType(), 0), lowerExpression(castExpression.expression()));
    }

    CommaExpression commaExpression = (CommaExpression) expression;
    List<ModuleIr.ExpressionIr> expressions = new ArrayList<>();
    for (Expression nested : commaExpression.expressions()) {
      expressions.add(lowerExpression(nested));
    }
    return new ModuleIr.CommaIr(List.copyOf(expressions));
  }

  private int lowerCaseValue(Expression expression) {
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
      throw new IllegalStateException(
          "unsupported case constant expression: " + identifierExpression.name());
    }
    if (expression instanceof SizeofExpression sizeofExpression) {
      return irTypeStorageSize(toIrType(sizeofExpression.typeName(), 0));
    }
    if (expression instanceof CastExpression cast) {
      return lowerCaseValue(cast.expression());
    }
    if (expression instanceof UnaryExpression unaryExpression) {
      int value = lowerCaseValue(unaryExpression.operand());
      return switch (unaryExpression.operator()) {
        case "+" -> value;
        case "-" -> -value;
        case "!" -> value == 0 ? 1 : 0;
        case "~" -> ~value;
        default ->
            throw new IllegalStateException(
                "unsupported case constant operator " + unaryExpression.operator());
      };
    }
    if (expression instanceof BinaryExpression binaryExpression) {
      int left = lowerCaseValue(binaryExpression.left());
      int right = lowerCaseValue(binaryExpression.right());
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
        default ->
            throw new IllegalStateException(
                "unsupported case constant operator " + binaryExpression.operator());
      };
    }
    throw new IllegalStateException(
        "unsupported case constant expression " + expression.getClass().getSimpleName());
  }

  private Integer resolveBuiltinIntConstant(IdentifierExpression identifier) {
    Integer value = enumConstants.get(identifier.name());
    if (value != null) {
      return value;
    }
    return XfcConstants.resolveInteger(identifier.name(), compileInfo, locationOf(identifier));
  }

  private String resolveBuiltinStringConstant(IdentifierExpression identifier) {
    String value =
        XfcConstants.resolveString(
            identifier.name(), compileInfo, locationOf(identifier), currentFunctionName);
    if (value == null) {
      throw new IllegalStateException("Unresolved built-in string constant: " + identifier.name());
    }
    return value;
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

  private ModuleIr.IrType toIrType(TypeName typeName, int pointerDepth) {
    return applyDeclarator(resolveTypeName(typeName, new HashSet<>()), pointerDepth, List.of());
  }

  private ModuleIr.IrType toIrType(TypeName typeName, Declarator declarator) {
    return applyDeclarator(
        resolveTypeName(typeName, new HashSet<>()),
        declarator.pointerDepth(),
        declarator.arrayLengths());
  }

  private ModuleIr.IrType resolveTypeName(TypeName typeName, Set<String> resolving) {
    ModuleIr.IrType base;
    if (typeName.isFuncPtr()) {
      ModuleIr.IrType retType =
          typeName.funcptrReturnType() != null
              ? resolveTypeName(typeName.funcptrReturnType(), resolving)
              : null;
      List<ModuleIr.IrType> paramTypes =
          typeName.funcptrParamTypes().stream().map(pt -> resolveTypeName(pt, resolving)).toList();
      base = new ModuleIr.IrType("funcptr", null, 0, List.of(), null, retType, paramTypes);
    } else if (typeName.aggregateKind() != null) {
      base = new ModuleIr.IrType(typeName.name(), typeName.aggregateKind(), 0, List.of(), null);
    } else if (typeName.handleTarget() != null) {
      base =
          new ModuleIr.IrType(
              typeName.name(),
              null,
              0,
              List.of(),
              resolveTypeName(typeName.handleTarget(), resolving));
    } else if (isBuiltinTypeName(typeName.name())) {
      base = new ModuleIr.IrType(typeName.name(), null, 0, List.of(), null);
    } else {
      ModuleIr.IrType alias = typeAliases.get(typeName.name());
      if (alias == null) {
        throw new IllegalStateException("unknown type during IR lowering: " + typeName.name());
      }
      if (!resolving.add(typeName.name())) {
        throw new IllegalStateException("recursive typedef during IR lowering: " + typeName.name());
      }
      base = alias;
      resolving.remove(typeName.name());
    }
    return applyDeclarator(base, typeName.pointerDepth(), typeName.arrayLengths());
  }

  private ModuleIr.IrType applyDeclarator(
      ModuleIr.IrType base, int pointerDepth, List<Integer> arrayLengths) {
    List<Integer> combinedArrays = new ArrayList<>(base.arrayLengths());
    combinedArrays.addAll(arrayLengths);
    return new ModuleIr.IrType(
        base.name(),
        base.aggregateKind(),
        base.pointerDepth() + pointerDepth,
        List.copyOf(combinedArrays),
        base.handleTarget(),
        base.funcptrReturnType(),
        base.funcptrParamTypes());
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

  private int irTypeStorageSize(ModuleIr.IrType type) {
    if (!type.arrayLengths().isEmpty()) {
      int count = 1;
      for (Integer extent : type.arrayLengths()) {
        count *= extent;
      }
      return count
          * irTypeElementSize(
              new ModuleIr.IrType(
                  type.name(),
                  type.aggregateKind(),
                  type.pointerDepth(),
                  List.of(),
                  type.handleTarget(),
                  type.funcptrReturnType(),
                  type.funcptrParamTypes()));
    }
    return irTypeElementSize(type);
  }

  private int irTypeElementSize(ModuleIr.IrType type) {
    if (type.aggregateKind() != null) {
      return irAggregateSize(type);
    }
    if (type.name().equals("handle")
        && type.pointerDepth() == 0
        && type.arrayLengths().isEmpty()
        && type.aggregateKind() == null) {
      return 4;
    }
    if (type.name().equals("funcptr")
        && type.pointerDepth() == 0
        && type.arrayLengths().isEmpty()
        && type.aggregateKind() == null) {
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

  private int irAggregateSize(ModuleIr.IrType type) {
    ModuleIr.AggregateTypeIr agg =
        aggregates.get(new AggregateKey(type.aggregateKind(), type.name()));
    if (agg == null) {
      throw new IllegalStateException("Missing aggregate metadata for " + type.name());
    }
    if (type.aggregateKind() == AggregateKind.UNION) {
      int maxSize = 0;
      int maxAlignment = 1;
      for (ModuleIr.AggregateMemberIr member : agg.members()) {
        int memberSize = irTypeStorageSize(member.type());
        int memberAlign = irTypeAlignment(member.type());
        if (memberSize > maxSize) maxSize = memberSize;
        if (memberAlign > maxAlignment) maxAlignment = memberAlign;
      }
      return (maxSize + maxAlignment - 1) / maxAlignment * maxAlignment;
    }
    int offset = 0;
    for (ModuleIr.AggregateMemberIr member : agg.members()) {
      int align = irTypeAlignment(member.type());
      offset = (offset + align - 1) / align * align;
      offset += irTypeStorageSize(member.type());
    }
    int structAlign = 1;
    for (ModuleIr.AggregateMemberIr member : agg.members()) {
      int align = irTypeAlignment(member.type());
      if (align > structAlign) structAlign = align;
    }
    return (offset + structAlign - 1) / structAlign * structAlign;
  }

  private int irTypeAlignment(ModuleIr.IrType type) {
    if (type.aggregateKind() != null) {
      return irAggregateAlignment(type);
    }
    if (type.name().equals("handle")
        && type.pointerDepth() == 0
        && type.arrayLengths().isEmpty()
        && type.aggregateKind() == null) {
      return 2;
    }
    if (type.name().equals("funcptr")
        && type.pointerDepth() == 0
        && type.arrayLengths().isEmpty()
        && type.aggregateKind() == null) {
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

  private int irAggregateAlignment(ModuleIr.IrType type) {
    ModuleIr.AggregateTypeIr agg =
        aggregates.get(new AggregateKey(type.aggregateKind(), type.name()));
    if (agg == null) {
      throw new IllegalStateException("Missing aggregate metadata for " + type.name());
    }
    int maxAlign = 1;
    for (ModuleIr.AggregateMemberIr member : agg.members()) {
      int align = irTypeAlignment(member.type());
      if (align > maxAlign) maxAlign = align;
    }
    return maxAlign;
  }

  private boolean isKnownFunctionName(String name) {
    if (apiRegistry.isKnown(name)) {
      return true;
    }
    return name.equals("sams_malloc")
        || name.equals("sams_calloc")
        || name.equals("sams_free")
        || name.equals("cru_set")
        || name.equals("cru_clear")
        || name.equals("cru_test")
        || name.equals("cru_write")
        || name.equals("cru_read")
        || name.equals("vdp_set_address")
        || name.equals("vdp_set_address_write")
        || name.equals("vdp_set_register")
        || name.equals("vdp_write_byte")
        || name.equals("vdp_read_byte")
        || name.equals("vdp_status")
        || name.equals("vdp_write_bytes")
        || name.equals("vdp_read_bytes");
  }

  private ModuleIr.IrType funcPtrTypeFor(ModuleIr.FunctionIr function) {
    List<ModuleIr.IrType> paramTypes =
        function.parameters().stream().map(ModuleIr.ParameterIr::type).toList();
    return new ModuleIr.IrType(
        "funcptr", null, 0, List.of(), null, function.returnType(), paramTypes);
  }

  private void declareLocal(String name, ModuleIr.IrType type) {
    scopes.peek().put(name, new ReferenceBinding(ModuleIr.ReferenceKind.LOCAL, type));
    currentLocals.add(new ModuleIr.LocalIr(name, type));
  }

  private ReferenceBinding resolveReference(String name) {
    for (Map<String, ReferenceBinding> scope : scopes) {
      ReferenceBinding binding = scope.get(name);
      if (binding != null) {
        return binding;
      }
    }
    return null;
  }

  private void pushScope() {
    scopes.push(new LinkedHashMap<>());
  }

  private void popScope() {
    scopes.pop();
  }

  private record ReferenceBinding(ModuleIr.ReferenceKind kind, ModuleIr.IrType type) {}

  private record AggregateKey(AggregateKind kind, String name) {}
}
