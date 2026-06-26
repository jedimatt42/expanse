package com.jedimatt42.expanse.lsp;

import com.jedimatt42.expanse.ast.AggregateDefinition;
import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.ast.AggregateMember;
import com.jedimatt42.expanse.ast.BreakStatement;
import com.jedimatt42.expanse.ast.CaseStatement;
import com.jedimatt42.expanse.ast.ContinueStatement;
import com.jedimatt42.expanse.ast.CompoundStatement;
import com.jedimatt42.expanse.ast.Declarator;
import com.jedimatt42.expanse.ast.DefaultStatement;
import com.jedimatt42.expanse.ast.EnumConstant;
import com.jedimatt42.expanse.ast.EnumDefinition;
import com.jedimatt42.expanse.ast.Expression;
import com.jedimatt42.expanse.ast.ExpressionForInitializer;
import com.jedimatt42.expanse.ast.ExpressionStatement;
import com.jedimatt42.expanse.ast.ExternalDeclaration;
import com.jedimatt42.expanse.ast.ForStatement;
import com.jedimatt42.expanse.ast.FunctionDefinition;
import com.jedimatt42.expanse.ast.GlobalVariableDeclaration;
import com.jedimatt42.expanse.ast.IdentifierExpression;
import com.jedimatt42.expanse.ast.IfStatement;
import com.jedimatt42.expanse.ast.InitDeclarator;
import com.jedimatt42.expanse.ast.Initializer;
import com.jedimatt42.expanse.ast.InitializerList;
import com.jedimatt42.expanse.ast.Parameter;
import com.jedimatt42.expanse.ast.PatternInitializer;
import com.jedimatt42.expanse.ast.ReturnStatement;
import com.jedimatt42.expanse.ast.SourceMap;
import com.jedimatt42.expanse.ast.Statement;
import com.jedimatt42.expanse.ast.SwitchStatement;
import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ast.TypeName;
import com.jedimatt42.expanse.ast.TypedefDeclaration;
import com.jedimatt42.expanse.ast.VariableDeclaration;
import com.jedimatt42.expanse.ast.VariableDeclarationForInitializer;
import com.jedimatt42.expanse.ast.VariableDeclarationStatement;
import com.jedimatt42.expanse.ast.WhileStatement;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class SemanticIndex {

    public enum DeclarationKind {
        FUNCTION, GLOBAL, LOCAL, PARAMETER, TYPEDEF,
        ENUM_CONSTANT, AGGREGATE, AGGREGATE_MEMBER
    }

    public record Declaration(
        String name,
        DeclarationKind kind,
        String typeDescription,
        ExpanseLanguageService.Range range,
        ExpanseLanguageService.Range selectionRange
    ) {}

    public record Reference(
        ExpanseLanguageService.Range range,
        String declarationName
    ) {}

    private final String text;
    private final List<Declaration> declarations;
    private final List<Reference> references;
    private final Map<String, List<Declaration>> declarationsByName;
    private final Map<String, List<Reference>> referencesByDeclarationName;
    private final Map<String, List<Integer>> scopeRanges;

    private SemanticIndex(
        String text,
        List<Declaration> declarations,
        List<Reference> references,
        Map<String, List<Integer>> scopeRanges
    ) {
        this.text = text;
        this.declarations = List.copyOf(declarations);
        this.references = List.copyOf(references);
        this.scopeRanges = scopeRanges;

        Map<String, List<Declaration>> byName = new LinkedHashMap<>();
        for (Declaration d : declarations) {
            byName.computeIfAbsent(d.name(), k -> new ArrayList<>()).add(d);
        }
        this.declarationsByName = new LinkedHashMap<>();
        byName.forEach((k, v) -> this.declarationsByName.put(k, List.copyOf(v)));

        Map<String, List<Reference>> byDecl = new LinkedHashMap<>();
        for (Reference r : references) {
            byDecl.computeIfAbsent(r.declarationName(), k -> new ArrayList<>()).add(r);
        }
        this.referencesByDeclarationName = new LinkedHashMap<>();
        byDecl.forEach((k, v) -> this.referencesByDeclarationName.put(k, List.copyOf(v)));
    }

    public List<Declaration> allDeclarations() {
        return declarations;
    }

    public List<Reference> allReferences() {
        return references;
    }

    public Optional<Declaration> declarationAt(ExpanseLanguageService.Position position) {
        int offset = offsetAt(position);
        for (Reference ref : references) {
            if (rangeContains(ref.range(), position)) {
                List<Declaration> decls = declarationsByName.get(ref.declarationName());
                if (decls != null && !decls.isEmpty()) {
                    return Optional.of(decls.get(0));
                }
            }
        }
        for (Declaration decl : declarations) {
            if (rangeContains(decl.selectionRange(), position)) {
                return Optional.of(decl);
            }
        }
        return Optional.empty();
    }

    public Optional<Declaration> declarationByName(String name) {
        List<Declaration> decls = declarationsByName.get(name);
        if (decls == null || decls.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(decls.get(0));
    }

    public List<Reference> referencesTo(String name) {
        return referencesByDeclarationName.getOrDefault(name, List.of());
    }

    public List<ExpanseLanguageService.Range> renameLocations(String name) {
        List<ExpanseLanguageService.Range> locations = new ArrayList<>();
        List<Declaration> decls = declarationsByName.get(name);
        if (decls != null) {
            for (Declaration d : decls) {
                locations.add(d.selectionRange());
            }
        }
        for (Reference ref : referencesByDeclarationName.getOrDefault(name, List.of())) {
            locations.add(ref.range());
        }
        return locations;
    }

    public record RenameInfo(String name, ExpanseLanguageService.Range range) {
    }

    public Optional<RenameInfo> canRename(ExpanseLanguageService.Position position) {
        String word = wordAt(position);
        if (word.isEmpty()) return Optional.empty();
        if (isBuiltinName(word)) return Optional.empty();
        List<Declaration> decls = declarationsByName.get(word);
        if (decls != null && !decls.isEmpty()) {
            return Optional.of(new RenameInfo(word, decls.get(0).selectionRange()));
        }
        for (Reference ref : references) {
            if (rangeContains(ref.range(), position)) {
                decls = declarationsByName.get(ref.declarationName());
                if (decls != null && !decls.isEmpty()) {
                    return Optional.of(new RenameInfo(ref.declarationName(), ref.range()));
                }
            }
        }
        return Optional.empty();
    }

    private String wordAt(ExpanseLanguageService.Position position) {
        int offset = offsetAt(position);
        if (offset < 0 || offset >= text.length()) return "";
        if (!isIdentifierPart(text.charAt(offset))) {
            if (offset > 0 && isIdentifierPart(text.charAt(offset - 1))) {
                offset--;
            } else {
                return "";
            }
        }
        int start = offset;
        while (start > 0 && isIdentifierPart(text.charAt(start - 1))) start--;
        int end = offset;
        while (end < text.length() && isIdentifierPart(text.charAt(end))) end++;
        return text.substring(start, end);
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static boolean isBuiltinName(String name) {
        return name.equals("int") || name.equals("char") || name.equals("bool") || name.equals("void")
            || name.equals("double") || name.equals("handle") || name.equals("funcptr");
    }

    public List<Declaration> completionsAt(ExpanseLanguageService.Position position) {
        int pos = offsetAt(position);
        Map<String, Declaration> result = new LinkedHashMap<>();
        for (Declaration d : declarations) {
            if (d.kind() == DeclarationKind.LOCAL || d.kind() == DeclarationKind.PARAMETER) {
                if (isInScope(d.name(), pos)) {
                    result.put(d.name(), d);
                }
            } else {
                result.put(d.name(), d);
            }
        }
        return List.copyOf(result.values());
    }

    public List<Declaration> documentSymbols() {
        List<Declaration> symbols = new ArrayList<>();
        for (Declaration d : declarations) {
            if (d.kind() == DeclarationKind.FUNCTION
                || d.kind() == DeclarationKind.GLOBAL
                || d.kind() == DeclarationKind.AGGREGATE
                || d.kind() == DeclarationKind.TYPEDEF
                || d.kind() == DeclarationKind.ENUM_CONSTANT) {
                symbols.add(d);
            }
        }
        return symbols;
    }

    private boolean isInScope(String name, int position) {
        List<Integer> ranges = scopeRanges.get(name);
        if (ranges == null) return false;
        for (int i = 0; i < ranges.size(); i += 2) {
            int declOffset = ranges.get(i);
            int endOffset = ranges.get(i + 1);
            if (position >= declOffset && position < endOffset) {
                return true;
            }
        }
        return false;
    }

    private static boolean rangeContains(ExpanseLanguageService.Range range, ExpanseLanguageService.Position position) {
        if (positionIsBefore(position, range.start())) return false;
        if (positionIsBefore(range.end(), position)) return false;
        return true;
    }

    private static boolean positionIsBefore(ExpanseLanguageService.Position a, ExpanseLanguageService.Position b) {
        return a.line() < b.line() || (a.line() == b.line() && a.character() < b.character());
    }

    private int offsetAt(ExpanseLanguageService.Position pos) {
        int line = 0;
        int character = 0;
        for (int i = 0; i < text.length(); i++) {
            if (line == pos.line() && character == pos.character()) {
                return i;
            }
            if (text.charAt(i) == '\n') {
                line++;
                character = 0;
            } else {
                character++;
            }
        }
        return text.length();
    }

    public static SemanticIndex build(TranslationUnit translationUnit, String text) {
        Builder builder = new Builder(translationUnit, text);
        return builder.build();
    }

    private static final class Builder {
        private final TranslationUnit unit;
        private final String text;
        private final SourceMap sourceMap;
        private final List<Declaration> declarations = new ArrayList<>();
        private final List<Reference> references = new ArrayList<>();
        private final Map<String, List<Integer>> scopeRanges = new LinkedHashMap<>();

        private final Deque<List<String>> scopeNames = new ArrayDeque<>();
        private final Deque<Integer> scopeEnds = new ArrayDeque<>();

        Builder(TranslationUnit unit, String text) {
            this.unit = unit;
            this.text = text;
            this.sourceMap = unit.sourceMap();
        }

        SemanticIndex build() {
            pushScope(0, text.length());
            for (ExternalDeclaration decl : unit.declarations()) {
                visitExternalDeclaration(decl);
            }
            popScope();
            return new SemanticIndex(text, declarations, references, scopeRanges);
        }

        private void visitExternalDeclaration(ExternalDeclaration decl) {
            if (decl instanceof FunctionDefinition func) {
                visitFunctionDefinition(func);
            } else if (decl instanceof GlobalVariableDeclaration gvd) {
                visitGlobalVariableDeclaration(gvd.declaration());
            } else if (decl instanceof AggregateDefinition agg) {
                visitAggregateDefinition(agg);
            } else if (decl instanceof EnumDefinition ed) {
                visitEnumDefinition(ed);
            } else if (decl instanceof TypedefDeclaration td) {
                visitTypedefDeclaration(td);
            }
        }

        private void visitFunctionDefinition(FunctionDefinition func) {
            SourceLocation loc = sourceMap.location(func);
            if (loc == null) return;
            ExpanseLanguageService.Range range = toRange(loc);
            ExpanseLanguageService.Range nameRange = nameRange(func.name(), range);

            String returnDesc = typeDescription(func.returnType(), func.pointerDepth(), List.of());
            StringBuilder sig = new StringBuilder(returnDesc).append(" ").append(func.name()).append("(");
            for (int i = 0; i < func.parameters().size(); i++) {
                if (i > 0) sig.append(", ");
                Parameter p = func.parameters().get(i);
                sig.append(typeDescription(p.type(), p.declarator()));
            }
            sig.append(")");

            declarations.add(new Declaration(func.name(), DeclarationKind.FUNCTION, sig.toString(), range, nameRange));

            int funcStartOffset = offsetOfPosition(nameRange.start());
            int funcEndOffset = text.length();
            if (func.body() != null) {
                int bodyStart = findOpenBrace(funcStartOffset);
                if (bodyStart >= 0) {
                    funcEndOffset = findMatchingBrace(bodyStart);
                }
            }
            if (funcEndOffset < 0) funcEndOffset = text.length();

            pushScope(funcStartOffset, funcEndOffset);
            for (Parameter p : func.parameters()) {
                visitParameter(p);
            }
            if (func.body() != null) {
                visitCompoundStatement(func.body(), false);
            }
            popScope();
        }

        private void visitParameter(Parameter param) {
            SourceLocation loc = sourceMap.location(param);
            if (loc == null) return;
            ExpanseLanguageService.Range range = toRange(loc);
            ExpanseLanguageService.Range nameRange = nameRange(param.declarator().name(), range);
            String desc = typeDescription(param.type(), param.declarator());
            String name = param.declarator().name();
            declarations.add(new Declaration(name, DeclarationKind.PARAMETER, desc, range, nameRange));
            addToCurrentScope(name);
        }

        private void visitGlobalVariableDeclaration(VariableDeclaration vd) {
            for (InitDeclarator id : vd.declarators()) {
                SourceLocation loc = sourceMap.location(id);
                if (loc == null) loc = sourceMap.location(vd);
                if (loc == null) continue;
                ExpanseLanguageService.Range range = toRange(loc);
                ExpanseLanguageService.Range nameRange = nameRange(id.declarator().name(), range);
                String desc = typeDescription(vd.type(), id.declarator());
                declarations.add(new Declaration(id.declarator().name(), DeclarationKind.GLOBAL, desc, range, nameRange));
            }
        }

        private void visitAggregateDefinition(AggregateDefinition agg) {
            SourceLocation loc = sourceMap.location(agg);
            if (loc == null) return;
            ExpanseLanguageService.Range range = toRange(loc);
            ExpanseLanguageService.Range nameRange = nameRange(agg.name(), range);
            declarations.add(new Declaration(agg.name(), DeclarationKind.AGGREGATE, agg.kind().keyword() + " " + agg.name(), range, nameRange));

            for (AggregateMember member : agg.members()) {
                SourceLocation mLoc = sourceMap.location(member);
                if (mLoc == null) continue;
                ExpanseLanguageService.Range mRange = toRange(mLoc);
                ExpanseLanguageService.Range mNameRange = nameRange(member.declarator().name(), mRange);
                String desc = typeDescription(member.type(), member.declarator());
                declarations.add(new Declaration(member.declarator().name(), DeclarationKind.AGGREGATE_MEMBER, desc, mRange, mNameRange));
            }
        }

        private void visitEnumDefinition(EnumDefinition ed) {
            SourceLocation loc = sourceMap.location(ed);
            if (loc == null) return;
            ExpanseLanguageService.Range range = toRange(loc);
            if (!ed.name().isEmpty()) {
                ExpanseLanguageService.Range nameRange = nameRange(ed.name(), range);
                declarations.add(new Declaration(ed.name(), DeclarationKind.AGGREGATE, "enum " + ed.name(), range, nameRange));
            }
            for (EnumConstant ec : ed.constants()) {
                SourceLocation eLoc = sourceMap.location(ec);
                if (eLoc == null) continue;
                ExpanseLanguageService.Range eRange = toRange(eLoc);
                ExpanseLanguageService.Range eNameRange = nameRange(ec.name(), eRange);
                declarations.add(new Declaration(ec.name(), DeclarationKind.ENUM_CONSTANT, "int", eRange, eNameRange));
            }
        }

        private void visitTypedefDeclaration(TypedefDeclaration td) {
            SourceLocation loc = sourceMap.location(td);
            if (loc == null) return;
            ExpanseLanguageService.Range range = toRange(loc);
            ExpanseLanguageService.Range nameRange = nameRange(td.name(), range);
            String desc = typeDescription(td.type(), 0, List.of());
            declarations.add(new Declaration(td.name(), DeclarationKind.TYPEDEF, desc, range, nameRange));
        }

        private void visitCompoundStatement(CompoundStatement cs, boolean createScope) {
            if (createScope) {
                SourceLocation loc = sourceMap.location(cs);
                int startOffset = loc != null ? loc.offset() : 0;
                int endOffset = findMatchingBrace(startOffset);
                if (endOffset < 0) endOffset = text.length();
                pushScope(startOffset, endOffset);
            }
            for (Statement stmt : cs.statements()) {
                visitStatement(stmt);
            }
            if (createScope) {
                popScope();
            }
        }

        private void visitStatement(Statement stmt) {
            if (stmt instanceof CompoundStatement cs) {
                visitCompoundStatement(cs, true);
            } else if (stmt instanceof IfStatement ifStmt) {
                visitExpression(ifStmt.condition());
                if (ifStmt.thenBranch() != null) visitStatement(ifStmt.thenBranch());
                if (ifStmt.elseBranch() != null) visitStatement(ifStmt.elseBranch());
            } else if (stmt instanceof WhileStatement whileStmt) {
                visitExpression(whileStmt.condition());
                visitStatement(whileStmt.body());
            } else if (stmt instanceof ForStatement forStmt) {
                SourceLocation loc = sourceMap.location(forStmt);
                int startOffset = loc != null ? loc.offset() : 0;
                int endOffset = text.length();
                if (forStmt.body() != null) {
                    int openBrace = findOpenBrace(offsetOfPosition(nameRangeOf(forStmt, "for").start()));
                    endOffset = findMatchingBrace(openBrace);
                    if (endOffset < 0) endOffset = text.length();
                }
                pushScope(startOffset, endOffset);
                if (forStmt.initializer() instanceof VariableDeclarationForInitializer vdi) {
                    visitVariableDeclaration(vdi.declaration(), false);
                } else if (forStmt.initializer() instanceof ExpressionForInitializer ei) {
                    if (ei.expression() != null) visitExpression(ei.expression());
                }
                if (forStmt.condition() != null) visitExpression(forStmt.condition());
                if (forStmt.update() != null) visitExpression(forStmt.update());
                if (forStmt.body() != null) visitStatement(forStmt.body());
                popScope();
            } else if (stmt instanceof ReturnStatement rs) {
                if (rs.expression() != null) visitExpression(rs.expression());
            } else if (stmt instanceof ExpressionStatement es) {
                if (es.expression() != null) visitExpression(es.expression());
            } else if (stmt instanceof VariableDeclarationStatement vds) {
                visitVariableDeclaration(vds.declaration(), false);
            } else if (stmt instanceof SwitchStatement ss) {
                visitExpression(ss.expression());
                visitStatement(ss.body());
            } else if (stmt instanceof CaseStatement cs) {
                visitExpression(cs.value());
                if (cs.statement() != null) visitStatement(cs.statement());
            } else if (stmt instanceof DefaultStatement ds) {
                if (ds.statement() != null) visitStatement(ds.statement());
            }
        }

        private ExpanseLanguageService.Range nameRangeOf(Statement stmt, String name) {
            return nameRange(name, toRange(sourceMap.location(stmt)));
        }

        private void visitVariableDeclaration(VariableDeclaration vd, boolean global) {
            for (InitDeclarator id : vd.declarators()) {
                if (!global) {
                    SourceLocation loc = sourceMap.location(id);
                    if (loc == null) loc = sourceMap.location(vd);
                    if (loc == null) continue;
                    ExpanseLanguageService.Range range = toRange(loc);
                    ExpanseLanguageService.Range nameRange = nameRange(id.declarator().name(), range);
                    String desc = typeDescription(vd.type(), id.declarator());
                    String name = id.declarator().name();
                    declarations.add(new Declaration(name, DeclarationKind.LOCAL, desc, range, nameRange));
                    addToCurrentScope(name);
                }
                if (id.initializer() != null) {
                    visitInitializer(id.initializer());
                }
            }
        }

        private void visitInitializer(Initializer init) {
            if (init instanceof com.jedimatt42.expanse.ast.ExpressionInitializer ei) {
                visitExpression(ei.expression());
            } else if (init instanceof InitializerList il) {
                for (Initializer nested : il.initializers()) {
                    visitInitializer(nested);
                }
            }
        }

        private void visitExpression(Expression expr) {
            if (expr instanceof IdentifierExpression ident) {
                SourceLocation loc = sourceMap.location(ident);
                if (loc != null) {
                    ExpanseLanguageService.Range range = toRange(loc);
                    String resolved = resolveIdentifier(ident.name());
                    references.add(new Reference(range, resolved != null ? resolved : ident.name()));
                }
            } else if (expr instanceof com.jedimatt42.expanse.ast.CallExpression call) {
                if (call.callee() instanceof IdentifierExpression ident) {
                    SourceLocation loc = sourceMap.location(ident);
                    if (loc != null) {
                        ExpanseLanguageService.Range range = toRange(loc);
                        String resolved = resolveIdentifier(ident.name());
                        references.add(new Reference(range, resolved != null ? resolved : ident.name()));
                    }
                } else {
                    visitExpression(call.callee());
                }
                for (Expression arg : call.arguments()) {
                    visitExpression(arg);
                }
            } else if (expr instanceof com.jedimatt42.expanse.ast.BinaryExpression be) {
                visitExpression(be.left());
                visitExpression(be.right());
            } else if (expr instanceof com.jedimatt42.expanse.ast.UnaryExpression ue) {
                visitExpression(ue.operand());
            } else if (expr instanceof com.jedimatt42.expanse.ast.AssignmentExpression ae) {
                visitExpression(ae.target());
                visitExpression(ae.value());
            } else if (expr instanceof com.jedimatt42.expanse.ast.IndexExpression ie) {
                visitExpression(ie.target());
                visitExpression(ie.index());
            } else if (expr instanceof com.jedimatt42.expanse.ast.MemberAccessExpression mae) {
                visitExpression(mae.target());
            } else if (expr instanceof com.jedimatt42.expanse.ast.PostfixExpression pe) {
                visitExpression(pe.operand());
            } else if (expr instanceof com.jedimatt42.expanse.ast.CommaExpression ce) {
                for (Expression e : ce.expressions()) {
                    visitExpression(e);
                }
            } else if (expr instanceof com.jedimatt42.expanse.ast.CastExpression ce) {
                visitExpression(ce.expression());
            }
        }

        private String resolveIdentifier(String name) {
            for (List<String> names : scopeNames) {
                if (names.contains(name)) return name;
            }
            for (Declaration d : declarations) {
                if (d.name().equals(name)) return name;
            }
            return null;
        }

        private int findOpenBrace(int fromOffset) {
            for (int i = fromOffset; i < text.length(); i++) {
                if (text.charAt(i) == '{') return i;
            }
            return -1;
        }

        private int findMatchingBrace(int openBraceOffset) {
            if (openBraceOffset < 0 || openBraceOffset >= text.length() || text.charAt(openBraceOffset) != '{') {
                return -1;
            }
            int depth = 1;
            for (int i = openBraceOffset + 1; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) return i + 1;
                }
            }
            return -1;
        }

        private void pushScope(int startOffset, int endOffset) {
            scopeNames.push(new ArrayList<>());
            scopeEnds.push(endOffset);
        }

        private void popScope() {
            scopeEnds.pop();
            scopeNames.pop();
        }

        private void addToCurrentScope(String name) {
            if (!scopeNames.isEmpty()) {
                scopeNames.peek().add(name);
            }
            int endOffset = scopeEnds.isEmpty() ? text.length() : scopeEnds.peek();
            int declOffset = findDeclarationOffset(name);
            scopeRanges.computeIfAbsent(name, k -> new ArrayList<>())
                .addAll(List.of(declOffset, endOffset));
        }

        private int findDeclarationOffset(String name) {
            for (Declaration d : declarations) {
                if (d.name().equals(name)) {
                    return offsetOfPosition(d.selectionRange().start());
                }
            }
            return 0;
        }

        private int offsetOfPosition(ExpanseLanguageService.Position pos) {
            int line = 0;
            int character = 0;
            for (int i = 0; i < text.length(); i++) {
                if (line == pos.line() && character == pos.character()) {
                    return i;
                }
                if (text.charAt(i) == '\n') {
                    line++;
                    character = 0;
                } else {
                    character++;
                }
            }
            return text.length();
        }

        private ExpanseLanguageService.Range nameRange(String name, ExpanseLanguageService.Range parentRange) {
            int startOffset = offsetOfPosition(parentRange.start());
            String content = text.substring(startOffset);
            int idx = content.indexOf(name);
            if (idx >= 0) {
                ExpanseLanguageService.Position start = offsetToPosition(startOffset + idx);
                ExpanseLanguageService.Position end = offsetToPosition(startOffset + idx + name.length());
                return new ExpanseLanguageService.Range(start, end);
            }
            return parentRange;
        }

        private ExpanseLanguageService.Range toRange(SourceLocation loc) {
            ExpanseLanguageService.Position start = offsetToPosition(loc.offset());
            ExpanseLanguageService.Position end = offsetToPosition(loc.offset() + loc.length());
            if (end.line() == start.line() && end.character() <= start.character()) {
                end = new ExpanseLanguageService.Position(start.line(), start.character() + 1);
            }
            return new ExpanseLanguageService.Range(start, end);
        }

        private ExpanseLanguageService.Position offsetToPosition(int requestedOffset) {
            int off = Math.max(0, Math.min(requestedOffset, text.length()));
            int line = 0;
            int character = 0;
            for (int i = 0; i < off; i++) {
                if (text.charAt(i) == '\n') {
                    line++;
                    character = 0;
                } else {
                    character++;
                }
            }
            return new ExpanseLanguageService.Position(line, character);
        }

        private static String typeDescription(TypeName type, Declarator declarator) {
            return typeDescription(type, declarator.pointerDepth(), declarator.arrayLengths());
        }

        private static String typeDescription(TypeName type, int extraPointerDepth, List<Integer> extraArrays) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < type.pointerDepth() + extraPointerDepth; i++) {
                sb.append('*');
            }
            if (type.funcptrReturnType() != null) {
                sb.append("funcptr<");
                sb.append(typeDescription(type.funcptrReturnType(), 0, List.of()));
                sb.append("(");
                for (int i = 0; i < type.funcptrParamTypes().size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(typeDescription(type.funcptrParamTypes().get(i), 0, List.of()));
                }
                sb.append(")>");
            } else if (type.handleTarget() != null) {
                sb.append("handle<");
                sb.append(typeDescription(type.handleTarget(), 0, List.of()));
                sb.append(">");
            } else if (type.aggregateKind() != null) {
                sb.append(type.aggregateKind().keyword()).append(" ").append(type.name());
            } else {
                sb.append(type.name());
            }
            List<Integer> allArrays = new ArrayList<>(type.arrayLengths());
            allArrays.addAll(extraArrays);
            for (int len : allArrays) {
                sb.append("[").append(len).append("]");
            }
            return sb.toString();
        }
    }
}
