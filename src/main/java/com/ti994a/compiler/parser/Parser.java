package com.ti994a.compiler.parser;

import com.ti994a.compiler.ast.AggregateDefinition;
import com.ti994a.compiler.ast.AggregateKind;
import com.ti994a.compiler.ast.AggregateMember;
import com.ti994a.compiler.ast.AssignmentExpression;
import com.ti994a.compiler.ast.BinaryExpression;
import com.ti994a.compiler.ast.BooleanLiteralExpression;
import com.ti994a.compiler.ast.BreakStatement;
import com.ti994a.compiler.ast.CallExpression;
import com.ti994a.compiler.ast.CastExpression;
import com.ti994a.compiler.ast.CaseStatement;
import com.ti994a.compiler.ast.CharacterLiteralExpression;
import com.ti994a.compiler.ast.CommaExpression;
import com.ti994a.compiler.ast.CompoundStatement;
import com.ti994a.compiler.ast.ContinueStatement;
import com.ti994a.compiler.ast.DefaultStatement;
import com.ti994a.compiler.ast.Declarator;
import com.ti994a.compiler.ast.EnumConstant;
import com.ti994a.compiler.ast.EnumDefinition;
import com.ti994a.compiler.ast.Expression;
import com.ti994a.compiler.ast.ExpressionForInitializer;
import com.ti994a.compiler.ast.ExpressionInitializer;
import com.ti994a.compiler.ast.ExpressionStatement;
import com.ti994a.compiler.ast.ExternalDeclaration;
import com.ti994a.compiler.ast.ForInitializer;
import com.ti994a.compiler.ast.ForStatement;
import com.ti994a.compiler.ast.FunctionDeclaration;
import com.ti994a.compiler.ast.FunctionDefinition;
import com.ti994a.compiler.ast.GlobalVariableDeclaration;
import com.ti994a.compiler.ast.IdentifierExpression;
import com.ti994a.compiler.ast.IfStatement;
import com.ti994a.compiler.ast.IndexExpression;
import com.ti994a.compiler.ast.InitDeclarator;
import com.ti994a.compiler.ast.Initializer;
import com.ti994a.compiler.ast.InitializerList;
import com.ti994a.compiler.ast.IntegerLiteralExpression;
import com.ti994a.compiler.ast.MemberAccessExpression;
import com.ti994a.compiler.ast.Parameter;
import com.ti994a.compiler.ast.PostfixExpression;
import com.ti994a.compiler.ast.ReturnStatement;
import com.ti994a.compiler.ast.Statement;
import com.ti994a.compiler.ast.StringLiteralExpression;
import com.ti994a.compiler.ast.SizeofExpression;
import com.ti994a.compiler.ast.SwitchStatement;
import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ast.TypeName;
import com.ti994a.compiler.ast.UnaryExpression;
import com.ti994a.compiler.ast.VariableDeclaration;
import com.ti994a.compiler.ast.VariableDeclarationForInitializer;
import com.ti994a.compiler.ast.VariableDeclarationStatement;
import com.ti994a.compiler.ast.WhileStatement;
import com.ti994a.compiler.ast.TypedefDeclaration;
import com.ti994a.compiler.lexer.Token;
import com.ti994a.compiler.lexer.TokenType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Parser {
    private List<Token> tokens = List.of();
    private final Set<String> typedefNames = new HashSet<>();
    private int current;

    public TranslationUnit parse(List<Token> tokens) {
        this.tokens = tokens;
        this.current = 0;
        this.typedefNames.clear();

        List<ExternalDeclaration> declarations = new ArrayList<>();
        while (!isAtEnd()) {
            declarations.add(parseExternalDeclaration());
        }
        return new TranslationUnit(List.copyOf(declarations));
    }

    private ExternalDeclaration parseExternalDeclaration() {
        if (matchKeyword("typedef")) {
            return parseTypedefDeclaration();
        }

        if (isEnumDefinitionStart()) {
            return parseEnumDefinition();
        }

        boolean isExtern = matchKeyword("extern");
        if (!isExtern && isAggregateDefinitionStart()) {
            return parseAggregateDefinition();
        }

        TypeName type = parseTypeName();
        int pointerDepth = parsePointerDepth();
        String name = expectIdentifier("expected declarator name").lexeme();

        if (matchSymbol("(")) {
            List<Parameter> parameters = parseParameterList();
            expectSymbol(")", "expected ')' after parameter list");

            if (matchSymbol("{")) {
                if (isExtern) {
                    throw error(previous(), "extern function definition is not supported");
                }
                CompoundStatement body = parseCompoundStatementAfterOpenBrace();
                return new FunctionDefinition(type, name, pointerDepth, parameters, body);
            }

            expectSymbol(";", "expected ';' after function declaration");
            return new FunctionDeclaration(type, name, pointerDepth, parameters, isExtern);
        }

        List<InitDeclarator> declarators = new ArrayList<>();
        declarators.add(parseCompletedInitDeclarator(name, pointerDepth));
        while (matchSymbol(",")) {
            declarators.add(parseInitDeclarator());
        }
        expectSymbol(";", "expected ';' after global declaration");
        return new GlobalVariableDeclaration(new VariableDeclaration(type, List.copyOf(declarators), isExtern));
    }

    private TypedefDeclaration parseTypedefDeclaration() {
        TypedefType typedefType = parseTypedefTypeSpecifier();
        int pointerDepth = parsePointerDepth();
        String name = expectIdentifier("expected typedef name").lexeme();
        List<Integer> arrayLengths = parseArraySuffixes();
        TypeName finalType = new TypeName(
            typedefType.type().name(),
            typedefType.type().aggregateKind(),
            typedefType.type().handleTarget(),
            typedefType.type().pointerDepth() + pointerDepth,
            arrayLengths
        );

        expectSymbol(";", "expected ';' after typedef declaration");
        typedefNames.add(name);
        return new TypedefDeclaration(finalType, name, typedefType.aggregateDefinition());
    }

    private TypedefType parseTypedefTypeSpecifier() {
        if (isAggregateKeyword(peek())) {
            AggregateKind kind = parseAggregateKindKeyword();
            String name = "";
            if (peek().type() == TokenType.IDENTIFIER) {
                name = expectIdentifier("expected aggregate name").lexeme();
            }

            if (matchSymbol("{")) {
                List<AggregateMember> members = new ArrayList<>();
                while (!checkSymbol("}")) {
                    TypeName memberType = parseTypeName();
                    members.addAll(parseAggregateMembers(memberType));
                }
                expectSymbol("}", "expected '}' after struct/union member list");
                AggregateDefinition aggregateDefinition = new AggregateDefinition(kind, name, List.copyOf(members));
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
        return new AggregateDefinition(kind, name, List.copyOf(members));
    }

    private EnumDefinition parseEnumDefinition() {
        matchKeyword("enum");
        String name = expectIdentifier("expected enum name").lexeme();
        expectSymbol("{", "expected '{' after enum name");

        List<EnumConstant> constants = new ArrayList<>();
        int nextValue = 0;
        while (!checkSymbol("}")) {
            String constantName = expectIdentifier("expected enum constant name").lexeme();
            Expression value = null;
            if (matchSymbol("=")) {
                value = parseAssignmentExpression();
            }
            constants.add(new EnumConstant(constantName, value));
            if (!checkSymbol("}")) {
                expectSymbol(",", "expected ',' or '}' in enum definition");
            }
        }

        expectSymbol("}", "expected '}' after enum constant list");
        expectSymbol(";", "expected ';' after enum definition");
        return new EnumDefinition(name, List.copyOf(constants));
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
        members.add(new AggregateMember(type, parseDeclarator()));
        while (matchSymbol(",")) {
            members.add(new AggregateMember(type, parseDeclarator()));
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
        return new InitDeclarator(declarator, initializer);
    }

    private InitDeclarator parseCompletedInitDeclarator(String name, int pointerDepth) {
        List<Integer> arrayLengths = parseArraySuffixes();
        Initializer initializer = null;
        if (matchSymbol("=")) {
            initializer = parseInitializer();
        }
        return new InitDeclarator(new Declarator(name, pointerDepth, List.copyOf(arrayLengths)), initializer);
    }

    private Declarator parseDeclarator() {
        int pointerDepth = parsePointerDepth();
        String name = expectIdentifier("expected declarator name").lexeme();
        return new Declarator(name, pointerDepth, List.copyOf(parseArraySuffixes()));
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
        if (matchSymbol("{")) {
            List<Initializer> initializers = new ArrayList<>();
            if (!checkSymbol("}")) {
                do {
                    initializers.add(parseInitializer());
                } while (matchSymbol(","));
            }
            expectSymbol("}", "expected '}' after initializer list");
            return new InitializerList(List.copyOf(initializers));
        }

        return new ExpressionInitializer(parseAssignmentExpression());
    }

    private List<Parameter> parseParameterList() {
        if (checkSymbol(")")) {
            return List.of();
        }

        List<Parameter> parameters = new ArrayList<>();
        do {
            TypeName type = parseTypeName();
            parameters.add(new Parameter(type, parseDeclarator()));
        } while (matchSymbol(","));
        return List.copyOf(parameters);
    }

    private Statement parseStatement() {
        if (matchSymbol("{")) {
            return parseCompoundStatementAfterOpenBrace();
        }
        if (matchKeyword("if")) {
            return parseIfStatement();
        }
        if (matchKeyword("while")) {
            return parseWhileStatement();
        }
        if (matchKeyword("switch")) {
            return parseSwitchStatement();
        }
        if (matchKeyword("case")) {
            return parseCaseStatement();
        }
        if (matchKeyword("default")) {
            return parseDefaultStatement();
        }
        if (matchKeyword("for")) {
            return parseForStatement();
        }
        if (matchKeyword("return")) {
            return parseReturnStatement();
        }
        if (matchKeyword("break")) {
            expectSymbol(";", "expected ';' after break");
            return new BreakStatement();
        }
        if (matchKeyword("continue")) {
            expectSymbol(";", "expected ';' after continue");
            return new ContinueStatement();
        }
        if (isTypeSpecifier(peek())) {
            return new VariableDeclarationStatement(parseVariableDeclaration(false, "expected ';' after variable declaration"));
        }
        return parseExpressionStatement();
    }

    private CompoundStatement parseCompoundStatementAfterOpenBrace() {
        List<Statement> statements = new ArrayList<>();
        while (!checkSymbol("}") && !isAtEnd()) {
            statements.add(parseStatement());
        }
        expectSymbol("}", "expected '}' after compound statement");
        return new CompoundStatement(List.copyOf(statements));
    }

    private Statement parseIfStatement() {
        expectSymbol("(", "expected '(' after if");
        Expression condition = parseExpression();
        expectSymbol(")", "expected ')' after if condition");
        Statement thenBranch = parseStatement();
        Statement elseBranch = matchKeyword("else") ? parseStatement() : null;
        return new IfStatement(condition, thenBranch, elseBranch);
    }

    private Statement parseWhileStatement() {
        expectSymbol("(", "expected '(' after while");
        Expression condition = parseExpression();
        expectSymbol(")", "expected ')' after while condition");
        return new WhileStatement(condition, parseStatement());
    }

    private Statement parseSwitchStatement() {
        expectSymbol("(", "expected '(' after switch");
        Expression expression = parseExpression();
        expectSymbol(")", "expected ')' after switch expression");
        return new SwitchStatement(expression, parseStatement());
    }

    private Statement parseCaseStatement() {
        Expression value = parseExpression();
        expectSymbol(":", "expected ':' after case value");
        return new CaseStatement(value, parseStatement());
    }

    private Statement parseDefaultStatement() {
        expectSymbol(":", "expected ':' after default");
        return new DefaultStatement(parseStatement());
    }

    private Statement parseForStatement() {
        expectSymbol("(", "expected '(' after for");

        ForInitializer initializer = null;
        if (!checkSymbol(";")) {
            if (isTypeSpecifier(peek())) {
                initializer = new VariableDeclarationForInitializer(parseVariableDeclaration(false, "expected ';' after for initializer"));
            } else {
                Expression expression = parseExpression();
                expectSymbol(";", "expected ';' after for initializer expression");
                initializer = new ExpressionForInitializer(expression);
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

        return new ForStatement(initializer, condition, update, parseStatement());
    }

    private Statement parseReturnStatement() {
        Expression expression = null;
        if (!checkSymbol(";")) {
            expression = parseExpression();
        }
        expectSymbol(";", "expected ';' after return statement");
        return new ReturnStatement(expression);
    }

    private Statement parseExpressionStatement() {
        Expression expression = null;
        if (!checkSymbol(";")) {
            expression = parseExpression();
        }
        expectSymbol(";", "expected ';' after expression");
        return new ExpressionStatement(expression);
    }

    private VariableDeclaration parseVariableDeclaration(boolean isExtern, String semicolonMessage) {
        TypeName type = parseTypeName();
        List<InitDeclarator> declarators = new ArrayList<>();
        declarators.add(parseInitDeclarator());
        while (matchSymbol(",")) {
            declarators.add(parseInitDeclarator());
        }
        expectSymbol(";", semicolonMessage);
        return new VariableDeclaration(type, List.copyOf(declarators), isExtern);
    }

    private Expression parseExpression() {
        List<Expression> expressions = new ArrayList<>();
        expressions.add(parseAssignmentExpression());
        while (matchSymbol(",")) {
            expressions.add(parseAssignmentExpression());
        }
        if (expressions.size() == 1) {
            return expressions.get(0);
        }
        return new CommaExpression(List.copyOf(expressions));
    }

    private Expression parseAssignmentExpression() {
        Expression left = parseLogicalOrExpression();
        if (matchSymbol("=", "+=", "-=", "*=", "/=", "%=")) {
            String operator = previous().lexeme();
            return new AssignmentExpression(left, operator, parseAssignmentExpression());
        }
        return left;
    }

    private Expression parseLogicalOrExpression() {
        return parseLeftAssociative(this::parseLogicalAndExpression, "||");
    }

    private Expression parseLogicalAndExpression() {
        return parseLeftAssociative(this::parseEqualityExpression, "&&");
    }

    private Expression parseEqualityExpression() {
        return parseLeftAssociative(this::parseRelationalExpression, "==", "!=");
    }

    private Expression parseRelationalExpression() {
        return parseLeftAssociative(this::parseAdditiveExpression, "<", "<=", ">", ">=");
    }

    private Expression parseAdditiveExpression() {
        return parseLeftAssociative(this::parseMultiplicativeExpression, "+", "-");
    }

    private Expression parseMultiplicativeExpression() {
        return parseLeftAssociative(this::parseUnaryExpression, "*", "/", "%");
    }

    private Expression parseUnaryExpression() {
        if (matchKeyword("sizeof")) {
            expectSymbol("(", "expected '(' after 'sizeof'");
            TypeName baseType = parseTypeName();
            int pointerDepth = parsePointerDepth();
            List<Integer> arrayLengths = parseArraySuffixes();
            expectSymbol(")", "expected ')' after sizeof type");
            TypeName typeName = new TypeName(baseType.name(), baseType.aggregateKind(), baseType.handleTarget(), baseType.pointerDepth() + pointerDepth, arrayLengths);
            return new SizeofExpression(typeName);
        }
        if (isSymbol(peek(), "(") && looksLikeCast()) {
            advance(); // consume '('
            TypeName baseType = parseTypeName();
            int pointerDepth = parsePointerDepth();
            List<Integer> arrayLengths = parseArraySuffixes();
            expectSymbol(")", "expected ')' after cast type");
            TypeName typeName = new TypeName(baseType.name(), baseType.aggregateKind(), baseType.handleTarget(), baseType.pointerDepth() + pointerDepth, arrayLengths);
            Expression expression = parseUnaryExpression();
            return new CastExpression(typeName, expression);
        }
        if (matchSymbol("++", "--", "-", "!", "&", "*")) {
            return new UnaryExpression(previous().lexeme(), parseUnaryExpression());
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
                Expression index = parseExpression();
                expectSymbol("]", "expected ']' after index expression");
                expression = new IndexExpression(expression, index);
                continue;
            }
            if (matchSymbol("(")) {
                List<Expression> arguments = new ArrayList<>();
                if (!checkSymbol(")")) {
                    do {
                        arguments.add(parseAssignmentExpression());
                    } while (matchSymbol(","));
                }
                expectSymbol(")", "expected ')' after argument list");
                expression = new CallExpression(expression, List.copyOf(arguments));
                continue;
            }
            if (matchSymbol(".")) {
                expression = new MemberAccessExpression(expression, expectIdentifier("expected member name").lexeme());
                continue;
            }
            if (matchSymbol("->")) {
                String member = expectIdentifier("expected member name").lexeme();
                expression = new MemberAccessExpression(new UnaryExpression("*", expression), member);
                continue;
            }
            if (matchSymbol("++", "--")) {
                expression = new PostfixExpression(expression, previous().lexeme());
                continue;
            }
            break;
        }
        return expression;
    }

    private Expression parsePrimaryExpression() {
        Token token = advance();
        if (token.type() == TokenType.IDENTIFIER) {
            return new IdentifierExpression(token.lexeme());
        }
        if (token.type() == TokenType.INTEGER) {
            return new IntegerLiteralExpression(token.lexeme());
        }
        if (token.type() == TokenType.STRING) {
            return new StringLiteralExpression(token.lexeme());
        }
        if (token.type() == TokenType.CHARACTER) {
            return new CharacterLiteralExpression(token.lexeme());
        }
        if (token.type() == TokenType.KEYWORD && token.lexeme().equals("true")) {
            return new BooleanLiteralExpression(true);
        }
        if (token.type() == TokenType.KEYWORD && token.lexeme().equals("false")) {
            return new BooleanLiteralExpression(false);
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
            String operator = previous().lexeme();
            expression = new BinaryExpression(expression, operator, operandParser.parse());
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
            || token.lexeme().equals("struct")
            || token.lexeme().equals("union"));
    }

    private boolean isTypeKeyword(String lexeme) {
        return lexeme.equals("int") || lexeme.equals("char") || lexeme.equals("bool") || lexeme.equals("void");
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
        return new ParserException("token@" + token.offset() + ": " + message + " near '" + token.lexeme() + "'");
    }

    @FunctionalInterface
    private interface ExpressionParser {
        Expression parse();
    }

    private record TypedefType(TypeName type, AggregateDefinition aggregateDefinition) {
    }
}
