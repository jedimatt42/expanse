package com.jedimatt42.expanse.parser;

import com.jedimatt42.expanse.ast.AggregateDefinition;
import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.ast.AggregateMember;
import com.jedimatt42.expanse.ast.AssignmentExpression;
import com.jedimatt42.expanse.ast.BinaryExpression;
import com.jedimatt42.expanse.ast.BooleanLiteralExpression;
import com.jedimatt42.expanse.ast.BreakStatement;
import com.jedimatt42.expanse.ast.CallExpression;
import com.jedimatt42.expanse.ast.CastExpression;
import com.jedimatt42.expanse.ast.CaseStatement;
import com.jedimatt42.expanse.ast.CharacterLiteralExpression;
import com.jedimatt42.expanse.ast.CommaExpression;
import com.jedimatt42.expanse.ast.CompoundStatement;
import com.jedimatt42.expanse.ast.ContinueStatement;
import com.jedimatt42.expanse.ast.DefaultStatement;
import com.jedimatt42.expanse.ast.Declarator;
import com.jedimatt42.expanse.ast.EnumConstant;
import com.jedimatt42.expanse.ast.EnumDefinition;
import com.jedimatt42.expanse.ast.Expression;
import com.jedimatt42.expanse.ast.ExpressionForInitializer;
import com.jedimatt42.expanse.ast.ExpressionInitializer;
import com.jedimatt42.expanse.ast.ExpressionStatement;
import com.jedimatt42.expanse.ast.ExternalDeclaration;
import com.jedimatt42.expanse.ast.FloatLiteralExpression;
import com.jedimatt42.expanse.ast.ForInitializer;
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
import com.jedimatt42.expanse.ast.PatternInitializer;
import com.jedimatt42.expanse.ast.MemberAccessExpression;
import com.jedimatt42.expanse.ast.Parameter;
import com.jedimatt42.expanse.ast.PostfixExpression;
import com.jedimatt42.expanse.ast.ReturnStatement;
import com.jedimatt42.expanse.ast.Statement;
import com.jedimatt42.expanse.ast.StringLiteralExpression;
import com.jedimatt42.expanse.ast.SourceMap;
import com.jedimatt42.expanse.ast.SizeofExpression;
import com.jedimatt42.expanse.ast.SwitchStatement;
import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ast.TypeName;
import com.jedimatt42.expanse.ast.UnaryExpression;
import com.jedimatt42.expanse.ast.VariableDeclaration;
import com.jedimatt42.expanse.ast.VariableDeclarationForInitializer;
import com.jedimatt42.expanse.ast.VariableDeclarationStatement;
import com.jedimatt42.expanse.ast.WhileStatement;
import com.jedimatt42.expanse.ast.TypedefDeclaration;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.lexer.Token;
import com.jedimatt42.expanse.lexer.TokenType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class Parser {
    private List<Token> tokens = List.of();
    private final Set<String> typedefNames = new HashSet<>();
    private final IdentityHashMap<Object, SourceLocation> sourceLocations = new IdentityHashMap<>();
    private int current;

    public TranslationUnit parse(List<Token> tokens) {
        this.tokens = tokens;
        this.current = 0;
        this.typedefNames.clear();
        this.sourceLocations.clear();

        List<ExternalDeclaration> declarations = new ArrayList<>();
        while (!isAtEnd()) {
            declarations.add(parseExternalDeclaration());
        }
        return new TranslationUnit(List.copyOf(declarations), new SourceMap(sourceLocations));
    }

    public TranslationUnit parseWithRecovery(List<Token> tokens, List<ParserException> errors) {
        this.tokens = tokens;
        this.current = 0;
        this.typedefNames.clear();
        this.sourceLocations.clear();

        List<ExternalDeclaration> declarations = new ArrayList<>();
        while (!isAtEnd()) {
            try {
                declarations.add(parseExternalDeclarationWithRecovery(errors));
            } catch (ParserException e) {
                errors.add(e);
                skipToNextDeclaration();
            }
        }
        return new TranslationUnit(List.copyOf(declarations), new SourceMap(sourceLocations));
    }

    private ExternalDeclaration parseExternalDeclarationWithRecovery(List<ParserException> errors) {
        if (matchKeyword("typedef")) {
            return parseTypedefDeclaration();
        }
        if (isEnumDefinitionStart()) {
            return parseEnumDefinition();
        }
        if (isAggregateDefinitionStart()) {
            return parseAggregateDefinition();
        }

        Annotations annotations = parseAnnotations();
        Token start = peek();
        TypeName type = parseTypeName();
        int pointerDepth = parsePointerDepth();
        Token nameToken = expectIdentifier("expected declarator name");
        String name = nameToken.lexeme();

        if (matchSymbol("(")) {
            List<Parameter> parameters = parseParameterList();
            expectSymbol(")", "expected ')' after parameter list");
            if (matchSymbol("{")) {
                if (annotations.asm()) {
                    String asmText = captureAsmBody(previous());
                    return at(new FunctionDefinition(type, name, pointerDepth, parameters, annotations.bankId(), asmText, null), nameToken);
                }
                CompoundStatement body = parseBodyWithRecovery(errors);
                return at(new FunctionDefinition(type, name, pointerDepth, parameters, annotations.bankId(), null, body), nameToken);
            }
            throw error(peek(), "function declaration without body is not supported");
        }

        if (annotations.bankId() != null || annotations.asm()) {
            throw error(nameToken, "@bank/@asm are only valid on function definitions");
        }

        List<InitDeclarator> declarators = new ArrayList<>();
        declarators.add(parseCompletedInitDeclarator(nameToken, pointerDepth));
        while (matchSymbol(",")) {
            declarators.add(parseInitDeclarator());
        }
        if (!checkSymbol(";")) {
            errors.add(error(peek(), "expected ';' after global declaration"));
            skipToNextStatement();
        } else {
            advance();
        }
        return at(new GlobalVariableDeclaration(at(new VariableDeclaration(type, List.copyOf(declarators)), start)), start);
    }

    private CompoundStatement parseBodyWithRecovery(List<ParserException> errors) {
        Token start = previous();
        List<Statement> statements = new ArrayList<>();
        while (!checkSymbol("}") && !isAtEnd()) {
            try {
                statements.add(parseStatement());
            } catch (ParserException e) {
                errors.add(e);
                skipToNextStatement();
            }
        }
        if (!checkSymbol("}")) {
            errors.add(error(peek(), "expected '}' after compound statement"));
            return at(new CompoundStatement(List.copyOf(statements)), start);
        }
        advance();
        return at(new CompoundStatement(List.copyOf(statements)), start);
    }

    private void skipToNextDeclaration() {
        while (!isAtEnd()) {
            Token t = peek();
            if (t.type() == TokenType.KEYWORD) {
                String kw = t.lexeme();
                if (kw.equals("typedef") || kw.equals("enum") || kw.equals("struct") || kw.equals("union")
                    || kw.equals("int") || kw.equals("char") || kw.equals("bool") || kw.equals("void")
                    || kw.equals("double") || kw.equals("handle") || kw.equals("funcptr")
                    || kw.equals("if") || kw.equals("while") || kw.equals("for") || kw.equals("switch")
                    || kw.equals("return") || kw.equals("break") || kw.equals("continue")) {
                    return;
                }
            }
            if (t.type() == TokenType.IDENTIFIER && peek(1).type() == TokenType.IDENTIFIER) {
                return;
            }
            if (t.type() == TokenType.SYMBOL && t.lexeme().equals("}")) {
                return;
            }
            if (t.type() == TokenType.EOF) {
                return;
            }
            advance();
        }
    }

    private ExternalDeclaration parseExternalDeclaration() {
        if (matchKeyword("typedef")) {
            return parseTypedefDeclaration();
        }

        if (isEnumDefinitionStart()) {
            return parseEnumDefinition();
        }

        if (isAggregateDefinitionStart()) {
            return parseAggregateDefinition();
        }

        Annotations annotations = parseAnnotations();

        Token start = peek();
        TypeName type = parseTypeName();
        int pointerDepth = parsePointerDepth();
        Token nameToken = expectIdentifier("expected declarator name");
        String name = nameToken.lexeme();

        if (matchSymbol("(")) {
            List<Parameter> parameters = parseParameterList();
            expectSymbol(")", "expected ')' after parameter list");

            if (matchSymbol("{")) {
                if (annotations.asm()) {
                    String asmText = captureAsmBody(previous());
                    return at(new FunctionDefinition(type, name, pointerDepth, parameters, annotations.bankId(), asmText, null), nameToken);
                }
                CompoundStatement body = parseCompoundStatementAfterOpenBrace();
                return at(new FunctionDefinition(type, name, pointerDepth, parameters, annotations.bankId(), null, body), nameToken);
            }

            throw error(peek(), "function declaration without body is not supported");
        }

        if (annotations.bankId() != null || annotations.asm()) {
            throw error(nameToken, "@bank/@asm are only valid on function definitions");
        }

        List<InitDeclarator> declarators = new ArrayList<>();
        declarators.add(parseCompletedInitDeclarator(nameToken, pointerDepth));
        while (matchSymbol(",")) {
            declarators.add(parseInitDeclarator());
        }
        expectSymbol(";", "expected ';' after global declaration");
        return at(new GlobalVariableDeclaration(at(new VariableDeclaration(type, List.copyOf(declarators)), start)), start);
    }

    private Annotations parseAnnotations() {
        Integer bankId = null;
        boolean asm = false;
        boolean seenBank = false;
        boolean seenAsm = false;
        while (matchSymbol("@")) {
            Token nameToken = expectIdentifier("expected annotation name after '@'");
            String annotName = nameToken.lexeme();
            if (annotName.equals("bank")) {
                if (seenBank) throw error(nameToken, "@bank declared more than once");
                seenBank = true;
                expectSymbol("(", "expected '(' after bank ID");
                Token idToken = expect(TokenType.INTEGER, "expected integer bank ID");
                bankId = Integer.parseInt(idToken.lexeme());
                expectSymbol(")", "expected ')' after bank ID");
            } else if (annotName.equals("asm")) {
                if (seenAsm) throw error(nameToken, "@asm declared more than once");
                seenAsm = true;
                asm = true;
            } else {
                throw error(nameToken, "unknown annotation '@" + annotName + "'");
            }
        }
        return new Annotations(bankId, asm);
    }

    /** Captures raw source text between matching braces after `openBrace` was consumed.
     *  Mirrors the technique used by {@link #parsePatternInitializer()}: read directly
     *  from the source content character by character, then fast-forward the token
     *  cursor past the matching close brace. */
    private String captureAsmBody(Token openBrace) {
        String content = openBrace.source().content();
        int braceDepth = 1;
        int cursor = openBrace.offset() + 1;
        while (cursor < content.length() && braceDepth > 0) {
            char c = content.charAt(cursor);
            if (c == '{') braceDepth++;
            else if (c == '}') braceDepth--;
            cursor++;
        }
        if (braceDepth > 0) {
            throw error(openBrace, "unterminated @asm body");
        }
        String body = content.substring(openBrace.offset() + 1, cursor - 1);

        while (!isAtEnd() && !(peek().type() == TokenType.SYMBOL && peek().lexeme().equals("}"))) {
            advance();
        }
        if (!isAtEnd()) {
            advance();
        }
        return body;
    }

    private record Annotations(Integer bankId, boolean asm) {
    }

    private TypedefDeclaration parseTypedefDeclaration() {
        Token start = previous();
        TypedefType typedefType = parseTypedefTypeSpecifier();
        int pointerDepth = parsePointerDepth();
        String name = expectIdentifier("expected typedef name").lexeme();
        List<Integer> arrayLengths = parseArraySuffixes();
        TypeName finalType = new TypeName(
            typedefType.type().name(),
            typedefType.type().aggregateKind(),
            typedefType.type().handleTarget(),
            typedefType.type().pointerDepth() + pointerDepth,
            arrayLengths,
            typedefType.type().funcptrReturnType(),
            typedefType.type().funcptrParamTypes()
        );

        expectSymbol(";", "expected ';' after typedef declaration");
        typedefNames.add(name);
        return at(new TypedefDeclaration(finalType, name, typedefType.aggregateDefinition()), start);
    }

    private TypedefType parseTypedefTypeSpecifier() {
        if (isAggregateKeyword(peek())) {
            AggregateKind kind = parseAggregateKindKeyword();
            String name = "";
            if (peek().type() == TokenType.IDENTIFIER) {
                name = expectIdentifier("expected aggregate name").lexeme();
            }

            if (matchSymbol("{")) {
                Token openBrace = previous();
                List<AggregateMember> members = new ArrayList<>();
                while (!checkSymbol("}")) {
                    TypeName memberType = parseTypeName();
                    members.addAll(parseAggregateMembers(memberType));
                }
                expectSymbol("}", "expected '}' after struct/union member list");
                AggregateDefinition aggregateDefinition = at(new AggregateDefinition(kind, name, List.copyOf(members)), openBrace);
                return new TypedefType(TypeName.aggregate(kind, name), aggregateDefinition);
            }

            if (name.isEmpty()) {
                throw error(peek(), "expected aggregate name or definition");
            }
            return new TypedefType(TypeName.aggregate(kind, name), null);
        }

        return new TypedefType(parseTypeName(), null);
    }

    private AggregateDefinition parseAggregateDefinition() {
        Token start = peek();
        AggregateKind kind = parseAggregateKindKeyword();
        String name = expectIdentifier("expected aggregate name").lexeme();
        expectSymbol("{", "expected '{' after aggregate name");

        List<AggregateMember> members = new ArrayList<>();
        while (!checkSymbol("}")) {
            TypeName type = parseTypeName();
            members.addAll(parseAggregateMembers(type));
        }

        expectSymbol("}", "expected '}' after aggregate definition");
        expectSymbol(";", "expected ';' after aggregate definition");
        return at(new AggregateDefinition(kind, name, List.copyOf(members)), start);
    }

    private EnumDefinition parseEnumDefinition() {
        Token start = peek();
        matchKeyword("enum");
        String name = expectIdentifier("expected enum name").lexeme();
        expectSymbol("{", "expected '{' after enum name");

        List<EnumConstant> constants = new ArrayList<>();
        int nextValue = 0;
        while (!checkSymbol("}")) {
            Token constantToken = expectIdentifier("expected enum constant name");
            String constantName = constantToken.lexeme();
            Expression value = null;
            if (matchSymbol("=")) {
                value = parseAssignmentExpression();
            }
            constants.add(at(new EnumConstant(constantName, value), constantToken));
            if (!checkSymbol("}")) {
                expectSymbol(",", "expected ',' or '}' in enum definition");
            }
        }

        expectSymbol("}", "expected '}' after enum constant list");
        expectSymbol(";", "expected ';' after enum definition");
        return at(new EnumDefinition(name, List.copyOf(constants)), start);
    }

    private boolean isEnumDefinitionStart() {
        return isEnumKeyword(peek())
            && peek(1).type() == TokenType.IDENTIFIER
            && isSymbol(peek(2), "{");
    }

    private boolean isEnumKeyword(Token token) {
        return token.type() == TokenType.KEYWORD && token.lexeme().equals("enum");
    }

    private List<AggregateMember> parseAggregateMembers(TypeName type) {
        List<AggregateMember> members = new ArrayList<>();
        Declarator first = parseDeclarator();
        members.add(at(new AggregateMember(type, first), locationOf(first)));
        while (matchSymbol(",")) {
            Declarator declarator = parseDeclarator();
            members.add(at(new AggregateMember(type, declarator), locationOf(declarator)));
        }
        expectSymbol(";", "expected ';' after aggregate member declaration");
        return List.copyOf(members);
    }

    private TypeName parseTypeName() {
        Token token = peek();
        if (token.type() == TokenType.IDENTIFIER) {
            // Could be a typedef name or a variable name (in function parameters, etc.)
            // We'll treat it as a type name and let semantic analysis resolve typedefs
            advance();
            return new TypeName(token.lexeme(), null, null, 0, List.of());
        }

        if (token.type() != TokenType.KEYWORD) {
            throw error(token, "expected type specifier");
        }

        if (token.lexeme().equals("handle")) {
            advance();
            if (!matchSymbol("<")) {
                return TypeName.handle();
            }
            TypeName target = parseAggregateTypeName();
            expectSymbol(">", "expected '>' after handle target type");
            return TypeName.handle(target);
        }

        if (token.lexeme().equals("funcptr")) {
            advance();
            if (!matchSymbol("<")) {
                return TypeName.funcptr(TypeName.scalar("void"), List.of());
            }
            TypeName returnType = parseTypeName();
            int retPointerDepth = parsePointerDepth();
            List<Integer> retArrayLengths = parseArraySuffixes();
            TypeName resolvedReturnType = new TypeName(
                returnType.name(), returnType.aggregateKind(), returnType.handleTarget(),
                returnType.pointerDepth() + retPointerDepth, retArrayLengths,
                returnType.funcptrReturnType(), returnType.funcptrParamTypes()
            );
            expectSymbol("(", "expected '(' after funcptr return type");
            List<TypeName> paramTypes = new ArrayList<>();
            if (!isSymbol(peek(), ")")) {
                do {
                    TypeName pt = parseTypeName();
                    int ptPointerDepth = parsePointerDepth();
                    List<Integer> ptArrayLengths = parseArraySuffixes();
                    paramTypes.add(new TypeName(
                        pt.name(), pt.aggregateKind(), pt.handleTarget(),
                        pt.pointerDepth() + ptPointerDepth, ptArrayLengths,
                        pt.funcptrReturnType(), pt.funcptrParamTypes()
                    ));
                } while (matchSymbol(","));
            }
            expectSymbol(")", "expected ')' after funcptr parameter types");
            expectSymbol(">", "expected '>' after funcptr parameter list");
            return TypeName.funcptr(resolvedReturnType, List.copyOf(paramTypes));
        }

        if (token.lexeme().equals("struct") || token.lexeme().equals("union")) {
            return parseAggregateTypeName();
        }

        advance();
        if (isTypeKeyword(token.lexeme())) {
             return new TypeName(token.lexeme(), null, null, 0, List.of());
        }
        throw error(token, "expected type specifier");
    }

    private int parsePointerDepth() {
        int depth = 0;
        while (matchSymbol("*")) {
            depth++;
        }
        return depth;
    }

    private InitDeclarator parseInitDeclarator() {
        Declarator declarator = parseDeclarator();
        Initializer initializer = null;
        if (matchSymbol("=")) {
            initializer = parseInitializer();
        }
        return at(new InitDeclarator(declarator, initializer), locationOf(declarator));
    }

    private InitDeclarator parseCompletedInitDeclarator(Token nameToken, int pointerDepth) {
        List<Integer> arrayLengths = parseArraySuffixes();
        Initializer initializer = null;
        if (matchSymbol("=")) {
            initializer = parseInitializer();
        }
        Declarator declarator = at(new Declarator(nameToken.lexeme(), pointerDepth, List.copyOf(arrayLengths)), nameToken);
        return at(new InitDeclarator(declarator, initializer), nameToken);
    }

    private Declarator parseDeclarator() {
        int pointerDepth = parsePointerDepth();
        Token nameToken = expectIdentifier("expected declarator name");
        return at(new Declarator(nameToken.lexeme(), pointerDepth, List.copyOf(parseArraySuffixes())), nameToken);
    }

    private List<Integer> parseArraySuffixes() {
        List<Integer> lengths = new ArrayList<>();
        while (matchSymbol("[")) {
            Token integerToken = expect(TokenType.INTEGER, "expected array length literal");
            lengths.add(parseIntegerLiteral(integerToken));
            expectSymbol("]", "expected ']' after array length");
        }
        return lengths;
    }

    private Initializer parseInitializer() {
        if (matchKeyword("pattern")) {
            return parsePatternInitializer();
        }

        if (matchSymbol("{")) {
            Token start = previous();
            List<Initializer> initializers = new ArrayList<>();
            if (!checkSymbol("}")) {
                do {
                    initializers.add(parseInitializer());
                } while (matchSymbol(","));
            }
            expectSymbol("}", "expected '}' after initializer list");
            return at(new InitializerList(List.copyOf(initializers)), start);
        }

        Expression expression = parseAssignmentExpression();
        return at(new ExpressionInitializer(expression), locationOf(expression));
    }

    private Initializer parsePatternInitializer() {
        Token openBrace = expectSymbol("{", "expected '{' after pattern");

        String content = openBrace.source().content();
        int braceDepth = 1;
        int cursor = openBrace.offset() + 1;
        while (cursor < content.length() && braceDepth > 0) {
            char c = content.charAt(cursor);
            if (c == '{') braceDepth++;
            else if (c == '}') braceDepth--;
            cursor++;
        }
        if (braceDepth > 0) {
            throw error(openBrace, "unterminated pattern literal");
        }

        String patternContent = content.substring(openBrace.offset() + 1, cursor - 1);

        while (!isAtEnd() && !(peek().type() == TokenType.SYMBOL && peek().lexeme().equals("}"))) {
            advance();
        }
        if (!isAtEnd()) {
            advance();
        }

        List<String> rows = new ArrayList<>();
        String[] lines = patternContent.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            for (int i = 0; i < trimmed.length(); i++) {
                char c = trimmed.charAt(i);
                if (c != '.' && c != 'X') {
                    throw error(openBrace, "pattern rows may only contain '.' and 'X' characters");
                }
            }
            rows.add(trimmed);
        }

        if (rows.isEmpty()) {
            throw error(openBrace, "pattern must contain at least one row");
        }

        int width = rows.get(0).length();
        if (width != 8 && width != 16) {
            throw error(openBrace, "pattern row width must be 8 or 16, got " + width);
        }

        for (int i = 1; i < rows.size(); i++) {
            if (rows.get(i).length() != width) {
                throw error(openBrace, "inconsistent pattern row width at row " + (i + 1));
            }
        }

        byte[] data = computePatternBytes(rows, width);
        return at(new PatternInitializer(data), openBrace);
    }

    private static byte[] computePatternBytes(List<String> rows, int width) {
        if (width == 8) {
            byte[] data = new byte[rows.size()];
            for (int r = 0; r < rows.size(); r++) {
                data[r] = rowToByte(rows.get(r), 0);
            }
            return data;
        }

        byte[] data = new byte[32];
        for (int r = 0; r < rows.size() && r < 16; r++) {
            String row = rows.get(r);
            if (r < 8) {
                data[r] = rowToByte(row, 0);
                data[8 + r] = rowToByte(row, 8);
            } else {
                data[16 + (r - 8)] = rowToByte(row, 0);
                data[24 + (r - 8)] = rowToByte(row, 8);
            }
        }
        return data;
    }

    private static byte rowToByte(String row, int startCol) {
        byte b = 0;
        int end = Math.min(startCol + 8, row.length());
        for (int i = startCol; i < end; i++) {
            if (row.charAt(i) == 'X') {
                b |= (byte) (1 << (7 - (i - startCol)));
            }
        }
        return b;
    }

    private List<Parameter> parseParameterList() {
        if (checkSymbol(")")) {
            return List.of();
        }

        List<Parameter> parameters = new ArrayList<>();
        do {
            TypeName type = parseTypeName();
            Declarator declarator = parseDeclarator();
            parameters.add(at(new Parameter(type, declarator), locationOf(declarator)));
        } while (matchSymbol(","));
        return List.copyOf(parameters);
    }

    private Statement parseStatement() {
        if (matchSymbol("{")) {
            return parseCompoundStatementAfterOpenBrace(previous());
        }
        if (matchKeyword("if")) {
            return parseIfStatement(previous());
        }
        if (matchKeyword("while")) {
            return parseWhileStatement(previous());
        }
        if (matchKeyword("switch")) {
            return parseSwitchStatement(previous());
        }
        if (matchKeyword("case")) {
            return parseCaseStatement(previous());
        }
        if (matchKeyword("default")) {
            return parseDefaultStatement(previous());
        }
        if (matchKeyword("for")) {
            return parseForStatement(previous());
        }
        if (matchKeyword("return")) {
            return parseReturnStatement(previous());
        }
        if (matchKeyword("break")) {
            Token start = previous();
            expectSymbol(";", "expected ';' after break");
            return at(new BreakStatement(), start);
        }
        if (matchKeyword("continue")) {
            Token start = previous();
            expectSymbol(";", "expected ';' after continue");
            return at(new ContinueStatement(), start);
        }
        if (isTypeSpecifier(peek())) {
            Token start = peek();
            return at(new VariableDeclarationStatement(parseVariableDeclaration("expected ';' after variable declaration")), start);
        }
        return parseExpressionStatement();
    }

    private CompoundStatement parseCompoundStatementAfterOpenBrace() {
        return parseCompoundStatementAfterOpenBrace(previous());
    }

    private CompoundStatement parseCompoundStatementAfterOpenBrace(Token start) {
        List<Statement> statements = new ArrayList<>();
        while (!checkSymbol("}") && !isAtEnd()) {
            statements.add(parseStatement());
        }
        expectSymbol("}", "expected '}' after compound statement");
        return at(new CompoundStatement(List.copyOf(statements)), start);
    }

    private void skipToNextStatement() {
        int depth = 0;
        while (!isAtEnd()) {
            Token t = peek();
            if (t.type() == TokenType.SYMBOL) {
                if (t.lexeme().equals(";")) {
                    advance();
                    return;
                }
                if (t.lexeme().equals("}")) {
                    if (depth == 0) return;
                    depth--;
                }
                if (t.lexeme().equals("{")) {
                    depth++;
                }
            }
            if (t.type() == TokenType.KEYWORD && depth == 0) {
                String kw = t.lexeme();
                if (kw.equals("if") || kw.equals("while") || kw.equals("for") || kw.equals("switch")
                    || kw.equals("return") || kw.equals("break") || kw.equals("continue")
                    || kw.equals("case") || kw.equals("default")) {
                    return;
                }
            }
            if (t.type() == TokenType.EOF) return;
            advance();
        }
    }

    private Statement parseIfStatement(Token start) {
        expectSymbol("(", "expected '(' after if");
        Expression condition = parseExpression();
        expectSymbol(")", "expected ')' after if condition");
        Statement thenBranch = parseStatement();
        Statement elseBranch = matchKeyword("else") ? parseStatement() : null;
        return at(new IfStatement(condition, thenBranch, elseBranch), start);
    }

    private Statement parseWhileStatement(Token start) {
        expectSymbol("(", "expected '(' after while");
        Expression condition = parseExpression();
        expectSymbol(")", "expected ')' after while condition");
        return at(new WhileStatement(condition, parseStatement()), start);
    }

    private Statement parseSwitchStatement(Token start) {
        expectSymbol("(", "expected '(' after switch");
        Expression expression = parseExpression();
        expectSymbol(")", "expected ')' after switch expression");
        return at(new SwitchStatement(expression, parseStatement()), start);
    }

    private Statement parseCaseStatement(Token start) {
        Expression value = parseExpression();
        expectSymbol(":", "expected ':' after case value");
        return at(new CaseStatement(value, parseStatement()), start);
    }

    private Statement parseDefaultStatement(Token start) {
        expectSymbol(":", "expected ':' after default");
        return at(new DefaultStatement(parseStatement()), start);
    }

    private Statement parseForStatement(Token start) {
        expectSymbol("(", "expected '(' after for");

        ForInitializer initializer = null;
        if (!checkSymbol(";")) {
            if (isTypeSpecifier(peek())) {
                Token initializerStart = peek();
                initializer = at(new VariableDeclarationForInitializer(parseVariableDeclaration("expected ';' after for initializer")), initializerStart);
            } else {
                Expression expression = parseExpression();
                expectSymbol(";", "expected ';' after for initializer expression");
                initializer = at(new ExpressionForInitializer(expression), locationOf(expression));
            }
        } else {
            advance();
        }

        Expression condition = null;
        if (!checkSymbol(";")) {
            condition = parseExpression();
        }
        expectSymbol(";", "expected ';' after for condition");

        Expression update = null;
        if (!checkSymbol(")")) {
            update = parseExpression();
        }
        expectSymbol(")", "expected ')' after for clauses");

        return at(new ForStatement(initializer, condition, update, parseStatement()), start);
    }

    private Statement parseReturnStatement(Token start) {
        Expression expression = null;
        if (!checkSymbol(";")) {
            expression = parseExpression();
        }
        expectSymbol(";", "expected ';' after return statement");
        return at(new ReturnStatement(expression), start);
    }

    private Statement parseExpressionStatement() {
        Token start = peek();
        Expression expression = null;
        if (!checkSymbol(";")) {
            expression = parseExpression();
        }
        expectSymbol(";", "expected ';' after expression");
        return at(new ExpressionStatement(expression), expression != null ? locationOf(expression) : SourceLocation.from(start));
    }

    private VariableDeclaration parseVariableDeclaration(String semicolonMessage) {
        Token start = peek();
        TypeName type = parseTypeName();
        List<InitDeclarator> declarators = new ArrayList<>();
        declarators.add(parseInitDeclarator());
        while (matchSymbol(",")) {
            declarators.add(parseInitDeclarator());
        }
        expectSymbol(";", semicolonMessage);
        return at(new VariableDeclaration(type, List.copyOf(declarators)), start);
    }

    private Expression parseExpression() {
        List<Expression> expressions = new ArrayList<>();
        expressions.add(parseAssignmentExpression());
        Token commaToken = null;
        while (matchSymbol(",")) {
            if (commaToken == null) {
                commaToken = previous();
            }
            expressions.add(parseAssignmentExpression());
        }
        if (expressions.size() == 1) {
            return expressions.get(0);
        }
        return at(new CommaExpression(List.copyOf(expressions)), commaToken);
    }

    private Expression parseAssignmentExpression() {
        Expression left = parseLogicalOrExpression();
        if (matchSymbol("=", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<=", ">>=")) {
            Token operatorToken = previous();
            return at(new AssignmentExpression(left, operatorToken.lexeme(), parseAssignmentExpression()), operatorToken);
        }
        return left;
    }

    private Expression parseLogicalOrExpression() {
        return parseLeftAssociative(this::parseLogicalAndExpression, "||");
    }

    private Expression parseLogicalAndExpression() {
        return parseLeftAssociative(this::parseBitwiseOrExpression, "&&");
    }

    private Expression parseBitwiseOrExpression() {
        return parseLeftAssociative(this::parseBitwiseXorExpression, "|");
    }

    private Expression parseBitwiseXorExpression() {
        return parseLeftAssociative(this::parseBitwiseAndExpression, "^");
    }

    private Expression parseBitwiseAndExpression() {
        return parseLeftAssociative(this::parseEqualityExpression, "&");
    }

    private Expression parseEqualityExpression() {
        return parseLeftAssociative(this::parseRelationalExpression, "==", "!=");
    }

    private Expression parseRelationalExpression() {
        return parseLeftAssociative(this::parseShiftExpression, "<", "<=", ">", ">=");
    }

    private Expression parseShiftExpression() {
        return parseLeftAssociative(this::parseAdditiveExpression, "<<", ">>");
    }

    private Expression parseAdditiveExpression() {
        return parseLeftAssociative(this::parseMultiplicativeExpression, "+", "-");
    }

    private Expression parseMultiplicativeExpression() {
        return parseLeftAssociative(this::parseUnaryExpression, "*", "/", "%");
    }

    private Expression parseUnaryExpression() {
        if (matchKeyword("sizeof")) {
            Token start = previous();
            expectSymbol("(", "expected '(' after 'sizeof'");
            TypeName baseType = parseTypeName();
            int pointerDepth = parsePointerDepth();
            List<Integer> arrayLengths = parseArraySuffixes();
            expectSymbol(")", "expected ')' after sizeof type");
            TypeName typeName = new TypeName(baseType.name(), baseType.aggregateKind(), baseType.handleTarget(), baseType.pointerDepth() + pointerDepth, arrayLengths, baseType.funcptrReturnType(), baseType.funcptrParamTypes());
            return at(new SizeofExpression(typeName), start);
        }
        if (isSymbol(peek(), "(") && looksLikeCast()) {
            Token start = advance(); // consume '('
            TypeName baseType = parseTypeName();
            int pointerDepth = parsePointerDepth();
            List<Integer> arrayLengths = parseArraySuffixes();
            expectSymbol(")", "expected ')' after cast type");
            TypeName typeName = new TypeName(baseType.name(), baseType.aggregateKind(), baseType.handleTarget(), baseType.pointerDepth() + pointerDepth, arrayLengths, baseType.funcptrReturnType(), baseType.funcptrParamTypes());
            Expression expression = parseUnaryExpression();
            return at(new CastExpression(typeName, expression), start);
        }
        if (matchSymbol("++", "--", "-", "!", "~", "&", "*")) {
            Token operatorToken = previous();
            return at(new UnaryExpression(operatorToken.lexeme(), parseUnaryExpression()), operatorToken);
        }
        return parsePostfixExpression();
    }

    private boolean looksLikeCast() {
        if (!isSymbol(peek(), "(")) {
            return false;
        }
        int offset = 1;
        Token token = peek(offset);
        if (!isTypeSpecifier(token)) {
            return false;
        }
        offset++;
        if (token.type() == TokenType.IDENTIFIER) {
            return isSymbol(peek(offset), ")");
        }
        if (token.lexeme().equals("struct") || token.lexeme().equals("union")) {
            offset++;
            if (peek(offset).type() != TokenType.IDENTIFIER) {
                return false;
            }
            offset++;
        }
        if (token.lexeme().equals("handle")) {
            if (!isSymbol(peek(offset), "<")) {
                return isSymbol(peek(offset), ")");
            }
            offset++;
            if (!isTypeSpecifier(peek(offset))) {
                return false;
            }
            offset++;
            if (peek(offset - 2).type() == TokenType.IDENTIFIER || peek(offset - 2).lexeme().equals("struct") || peek(offset - 2).lexeme().equals("union")) {
                offset++;
            }
            if (!isSymbol(peek(offset), ">")) {
                return false;
            }
            offset++;
        }
        if (token.lexeme().equals("funcptr")) {
            if (!isSymbol(peek(offset), "<")) {
                return isSymbol(peek(offset), ")");
            }
            offset++;
            if (!isTypeSpecifier(peek(offset))) {
                return false;
            }
            offset++;
            int saveOffset = offset;
            if (isSymbol(peek(offset), "(")) {
                offset++;
                while (isTypeSpecifier(peek(offset))) {
                    offset++;
                    if (isSymbol(peek(offset), ")")) {
                        offset++;
                        break;
                    }
                    if (isSymbol(peek(offset), ",")) {
                        offset++;
                    }
                }
            }
            if (!isSymbol(peek(offset), ">")) {
                offset = saveOffset;
            }
            offset++;
        }
        while (isSymbol(peek(offset), "*")) {
            offset++;
        }
        while (isSymbol(peek(offset), "[")) {
            offset++;
            if (peek(offset).type() != TokenType.INTEGER) {
                return false;
            }
            offset++;
            if (!isSymbol(peek(offset), "]")) {
                return false;
            }
            offset++;
        }
        return isSymbol(peek(offset), ")");
    }

    private Expression parsePostfixExpression() {
        Expression expression = parsePrimaryExpression();
        while (true) {
            if (matchSymbol("[")) {
                Token start = previous();
                Expression index = parseExpression();
                expectSymbol("]", "expected ']' after index expression");
                expression = at(new IndexExpression(expression, index), start);
                continue;
            }
            if (matchSymbol("(")) {
                Token start = previous();
                List<Expression> arguments = new ArrayList<>();
                if (!checkSymbol(")")) {
                    do {
                        arguments.add(parseAssignmentExpression());
                    } while (matchSymbol(","));
                }
                expectSymbol(")", "expected ')' after argument list");
                expression = at(new CallExpression(expression, List.copyOf(arguments)), start);
                continue;
            }
            if (matchSymbol(".")) {
                Token start = previous();
                expression = at(new MemberAccessExpression(expression, expectIdentifier("expected member name").lexeme()), start);
                continue;
            }
            if (matchSymbol("->")) {
                Token start = previous();
                String member = expectIdentifier("expected member name").lexeme();
                expression = at(new MemberAccessExpression(at(new UnaryExpression("*", expression), start), member), start);
                continue;
            }
            if (matchSymbol("++", "--")) {
                Token operatorToken = previous();
                expression = at(new PostfixExpression(expression, operatorToken.lexeme()), operatorToken);
                continue;
            }
            break;
        }
        return expression;
    }

    private Expression parsePrimaryExpression() {
        Token token = advance();
        if (token.type() == TokenType.IDENTIFIER) {
            return at(new IdentifierExpression(token.lexeme()), token);
        }
        if (token.type() == TokenType.INTEGER) {
            return at(new IntegerLiteralExpression(token.lexeme()), token);
        }
        if (token.type() == TokenType.FLOAT) {
            return at(new FloatLiteralExpression(token.lexeme()), token);
        }
        if (token.type() == TokenType.STRING) {
            return at(new StringLiteralExpression(token.lexeme()), token);
        }
        if (token.type() == TokenType.CHARACTER) {
            return at(new CharacterLiteralExpression(token.lexeme()), token);
        }
        if (token.type() == TokenType.KEYWORD && token.lexeme().equals("true")) {
            return at(new BooleanLiteralExpression(true), token);
        }
        if (token.type() == TokenType.KEYWORD && token.lexeme().equals("false")) {
            return at(new BooleanLiteralExpression(false), token);
        }
        if (isSymbol(token, "(")) {
            Expression expression = parseExpression();
            expectSymbol(")", "expected ')' after grouped expression");
            return expression;
        }
        throw error(token, "expected primary expression");
    }

    private Expression parseLeftAssociative(ExpressionParser operandParser, String... operators) {
        Expression expression = operandParser.parse();
        while (matchSymbol(operators)) {
            Token operatorToken = previous();
            expression = at(new BinaryExpression(expression, operatorToken.lexeme(), operandParser.parse()), operatorToken);
        }
        return expression;
    }

    private boolean matchKeyword(String keyword) {
        if (peek().type() == TokenType.KEYWORD && peek().lexeme().equals(keyword)) {
            advance();
            return true;
        }
        return false;
    }

    private boolean matchSymbol(String... symbols) {
        Token token = peek();
        if (token.type() != TokenType.SYMBOL) {
            return false;
        }
        for (String symbol : symbols) {
            if (token.lexeme().equals(symbol)) {
                advance();
                return true;
            }
        }
        return false;
    }

    private boolean checkSymbol(String symbol) {
        return isSymbol(peek(), symbol);
    }

    private Token expectSymbol(String symbol, String message) {
        if (matchSymbol(symbol)) {
            return previous();
        }
        throw error(peek(), message);
    }

    private Token expectIdentifier(String message) {
        return expect(TokenType.IDENTIFIER, message);
    }

    private Token expect(TokenType tokenType, String message) {
        Token token = advance();
        if (token.type() == tokenType) {
            return token;
        }
        throw error(token, message);
    }

    private boolean isTypeSpecifier(Token token) {
        if (token.type() == TokenType.IDENTIFIER) {
            return typedefNames.contains(token.lexeme());
        }
        return token.type() == TokenType.KEYWORD
        && (isTypeKeyword(token.lexeme())
        || token.lexeme().equals("handle")
        || token.lexeme().equals("funcptr")
        || token.lexeme().equals("struct")
        || token.lexeme().equals("union"));
    }

    private boolean isTypeKeyword(String lexeme) {
        return lexeme.equals("int") || lexeme.equals("char") || lexeme.equals("bool") || lexeme.equals("void") || lexeme.equals("double");
    }

    private boolean isSymbol(Token token, String symbol) {
        return token.type() == TokenType.SYMBOL && token.lexeme().equals(symbol);
    }

    private AggregateKind parseAggregateKindKeyword() {
        Token token = advance();
        if (token.type() == TokenType.KEYWORD) {
            if (token.lexeme().equals("struct")) {
                return AggregateKind.STRUCT;
            }
            if (token.lexeme().equals("union")) {
                return AggregateKind.UNION;
            }
        }
        throw error(token, "expected aggregate kind");
    }

    private TypeName parseAggregateTypeName() {
        AggregateKind kind = parseAggregateKindKeyword();
        return TypeName.aggregate(kind, expectIdentifier("expected aggregate name").lexeme());
    }

    private boolean isAggregateDefinitionStart() {
        return isAggregateKeyword(peek())
            && peek(1).type() == TokenType.IDENTIFIER
            && isSymbol(peek(2), "{");
    }

    private boolean isAggregateKeyword(Token token) {
        return token.type() == TokenType.KEYWORD
            && (token.lexeme().equals("struct") || token.lexeme().equals("union"));
    }

    private int parseIntegerLiteral(Token token) {
        try {
            if (token.lexeme().startsWith("0x") || token.lexeme().startsWith("0X")) {
                return Integer.parseInt(token.lexeme().substring(2), 16);
            }
            return Integer.parseInt(token.lexeme(), 10);
        } catch (NumberFormatException exception) {
            throw error(token, "array length is out of range");
        }
    }

    private Token advance() {
        Token token = peek();
        if (current < tokens.size() - 1) {
            current++;
        }
        return token;
    }

    private boolean isAtEnd() {
        return peek().type() == TokenType.EOF;
    }

    private Token peek() {
        return tokens.get(current);
    }

    private Token peek(int offset) {
        int index = current + offset;
        if (index >= tokens.size()) {
            return tokens.get(tokens.size() - 1);
        }
        return tokens.get(index);
    }

    private Token previous() {
        return tokens.get(current - 1);
    }

    private ParserException error(Token token, String message) {
        return new ParserException(SourceLocation.from(token), message + " near " + describeToken(token));
    }

    private <T> T at(T node, Token token) {
        return at(node, SourceLocation.from(token));
    }

    private <T> T at(T node, SourceLocation location) {
        if (node != null && location != null) {
            sourceLocations.put(node, location);
        }
        return node;
    }

    private SourceLocation locationOf(Object node) {
        return node == null ? null : sourceLocations.get(node);
    }

    private String describeToken(Token token) {
        if (token.type() == TokenType.EOF) {
            return "end of file";
        }
        return "'" + token.lexeme() + "'";
    }

    @FunctionalInterface
    private interface ExpressionParser {
        Expression parse();
    }

    private record TypedefType(TypeName type, AggregateDefinition aggregateDefinition) {
    }
}
