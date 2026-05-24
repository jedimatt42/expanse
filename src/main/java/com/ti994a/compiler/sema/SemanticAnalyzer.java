package com.ti994a.compiler.sema;

import com.ti994a.compiler.api.ApiRegistry;
import com.ti994a.compiler.api.ApiSymbol;
import com.ti994a.compiler.ast.AssignmentExpression;
import com.ti994a.compiler.ast.BinaryExpression;
import com.ti994a.compiler.ast.BooleanLiteralExpression;
import com.ti994a.compiler.ast.BreakStatement;
import com.ti994a.compiler.ast.CallExpression;
import com.ti994a.compiler.ast.CharacterLiteralExpression;
import com.ti994a.compiler.ast.CommaExpression;
import com.ti994a.compiler.ast.CompoundStatement;
import com.ti994a.compiler.ast.ContinueStatement;
import com.ti994a.compiler.ast.Declarator;
import com.ti994a.compiler.ast.Expression;
import com.ti994a.compiler.ast.ExpressionForInitializer;
import com.ti994a.compiler.ast.ExpressionInitializer;
import com.ti994a.compiler.ast.ExpressionStatement;
import com.ti994a.compiler.ast.ExternalDeclaration;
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
import com.ti994a.compiler.ast.Parameter;
import com.ti994a.compiler.ast.PostfixExpression;
import com.ti994a.compiler.ast.ReturnStatement;
import com.ti994a.compiler.ast.Statement;
import com.ti994a.compiler.ast.StringLiteralExpression;
import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ast.TypeName;
import com.ti994a.compiler.ast.UnaryExpression;
import com.ti994a.compiler.ast.VariableDeclaration;
import com.ti994a.compiler.ast.VariableDeclarationForInitializer;
import com.ti994a.compiler.ast.VariableDeclarationStatement;
import com.ti994a.compiler.ast.WhileStatement;
import com.ti994a.compiler.ir.IrLowerer;
import com.ti994a.compiler.ir.ModuleIr;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SemanticAnalyzer {
    private final ApiRegistry apiRegistry = new ApiRegistry();
    private final Map<String, FunctionSymbol> functions = new LinkedHashMap<>();
    private final Map<String, VariableSymbol> globals = new LinkedHashMap<>();
    private final Deque<Map<String, VariableSymbol>> scopes = new ArrayDeque<>();

    private FunctionSymbol currentFunction;
    private int loopDepth;

    public ModuleIr analyze(TranslationUnit translationUnit) {
        functions.clear();
        globals.clear();
        scopes.clear();
        currentFunction = null;
        loopDepth = 0;

        collectTopLevelSymbols(translationUnit);

        for (ExternalDeclaration declaration : translationUnit.declarations()) {
            analyzeExternalDeclaration(declaration);
        }

        return new IrLowerer().lower(translationUnit);
    }

    private void collectTopLevelSymbols(TranslationUnit translationUnit) {
        for (ExternalDeclaration declaration : translationUnit.declarations()) {
            if (declaration instanceof FunctionDeclaration functionDeclaration) {
                FunctionType functionType = buildFunctionType(functionDeclaration.returnType(), functionDeclaration.pointerDepth(), functionDeclaration.parameters());
                validateExternDeclaration(functionDeclaration, functionType);
                declareFunction(functionDeclaration.name(), functionType, false, false);
            } else if (declaration instanceof FunctionDefinition functionDefinition) {
                declareFunction(functionDefinition.name(), buildFunctionType(functionDefinition.returnType(), functionDefinition.pointerDepth(), functionDefinition.parameters()), true, false);
            } else if (declaration instanceof GlobalVariableDeclaration globalVariableDeclaration) {
                declareGlobalVariableDeclaration(globalVariableDeclaration.declaration());
            }
        }
    }

    private void validateExternDeclaration(FunctionDeclaration declaration, FunctionType declaredType) {
        if (!apiRegistry.isKnown(declaration.name())) {
            return;
        }

        ApiSymbol api = apiRegistry.lookup(declaration.name());

        if (api.unsupported()) {
            throw error("FC API '" + declaration.name() + "' uses types not yet supported (structs or function pointers)");
        }

        SemanticType declaredReturn = declaredType.returnType().decayIfNeeded(true);
        SemanticType expectedReturn = parseApiType(api.returnType());
        if (!typesCompatible(declaredReturn, expectedReturn)) {
            throw error("FC API '" + declaration.name() + "' return type mismatch: declared '" + declaredReturn.describe() + "' but expected '" + expectedReturn.describe() + "'");
        }

        if (declaredType.parameters().size() != api.parameterTypes().size()) {
            throw error("FC API '" + declaration.name() + "' expects " + api.parameterTypes().size() + " parameters but declared " + declaredType.parameters().size());
        }

        for (int i = 0; i < api.parameterTypes().size(); i++) {
            SemanticType expected = parseApiType(api.parameterTypes().get(i));
            SemanticType declared = declaredType.parameters().get(i).decayIfNeeded(true);
            if (!typesCompatible(declared, expected)) {
                throw error("FC API '" + declaration.name() + "' parameter " + i + " type mismatch: declared '" + declared.describe() + "' but expected '" + expected.describe() + "'");
            }
        }
    }

    private SemanticType parseApiType(String typeString) {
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
        return new SemanticType(base, pointerDepth, List.of());
    }

    private boolean typesCompatible(SemanticType declared, SemanticType expected) {
        SemanticType d = declared.decayIfNeeded(true);
        SemanticType e = expected.decayIfNeeded(true);
        if (d.pointerDepth != e.pointerDepth) {
            return false;
        }
        if (d.isArray() || e.isArray()) {
            return false;
        }
        if (d.isNumeric() && e.isNumeric()) {
            return true;
        }
        return d.base.equals(e.base);
    }

    private void analyzeExternalDeclaration(ExternalDeclaration declaration) {
        if (declaration instanceof FunctionDefinition functionDefinition) {
            analyzeFunctionDefinition(functionDefinition);
        } else if (declaration instanceof GlobalVariableDeclaration globalVariableDeclaration) {
            analyzeVariableDeclaration(globalVariableDeclaration.declaration(), true);
        }
    }

    private void declareGlobalVariableDeclaration(VariableDeclaration declaration) {
        for (InitDeclarator initDeclarator : declaration.declarators()) {
            SemanticType type = buildVariableType(declaration.type(), initDeclarator.declarator());
            validateVariableType(type, initDeclarator.declarator().name(), "global variable");
            declareGlobal(initDeclarator.declarator().name(), type, false);
        }
    }

    private void analyzeFunctionDefinition(FunctionDefinition definition) {
        FunctionSymbol function = functions.get(definition.name());
        currentFunction = function;
        pushScope();

        for (Parameter parameter : definition.parameters()) {
            SemanticType parameterType = buildVariableType(parameter.type(), parameter.declarator());
            validateVariableType(parameterType, parameter.declarator().name(), "parameter");
            declareLocal(parameter.declarator().name(), parameterType);
        }

        analyzeCompoundStatement(definition.body(), false);

        popScope();
        currentFunction = null;
    }

    private void analyzeCompoundStatement(CompoundStatement compoundStatement, boolean createScope) {
        if (createScope) {
            pushScope();
        }

        for (Statement statement : compoundStatement.statements()) {
            analyzeStatement(statement);
        }

        if (createScope) {
            popScope();
        }
    }

    private void analyzeStatement(Statement statement) {
        if (statement instanceof CompoundStatement compoundStatement) {
            analyzeCompoundStatement(compoundStatement, true);
            return;
        }
        if (statement instanceof IfStatement ifStatement) {
            requireConditionType(analyzeExpression(ifStatement.condition(), true), "if condition");
            analyzeStatement(ifStatement.thenBranch());
            if (ifStatement.elseBranch() != null) {
                analyzeStatement(ifStatement.elseBranch());
            }
            return;
        }
        if (statement instanceof WhileStatement whileStatement) {
            requireConditionType(analyzeExpression(whileStatement.condition(), true), "while condition");
            loopDepth++;
            analyzeStatement(whileStatement.body());
            loopDepth--;
            return;
        }
        if (statement instanceof ForStatement forStatement) {
            pushScope();
            if (forStatement.initializer() instanceof VariableDeclarationForInitializer variableInitializer) {
                analyzeVariableDeclaration(variableInitializer.declaration(), false);
            } else if (forStatement.initializer() instanceof ExpressionForInitializer expressionInitializer) {
                analyzeExpression(expressionInitializer.expression(), true);
            }
            if (forStatement.condition() != null) {
                requireConditionType(analyzeExpression(forStatement.condition(), true), "for condition");
            }
            if (forStatement.update() != null) {
                analyzeExpression(forStatement.update(), true);
            }
            loopDepth++;
            analyzeStatement(forStatement.body());
            loopDepth--;
            popScope();
            return;
        }
        if (statement instanceof ReturnStatement returnStatement) {
            analyzeReturnStatement(returnStatement);
            return;
        }
        if (statement instanceof BreakStatement) {
            if (loopDepth == 0) {
                throw error("break used outside of a loop");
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

    private void analyzeVariableDeclaration(VariableDeclaration declaration, boolean global) {
        for (InitDeclarator initDeclarator : declaration.declarators()) {
            SemanticType type = buildVariableType(declaration.type(), initDeclarator.declarator());
            validateVariableType(type, initDeclarator.declarator().name(), global ? "global variable" : "local variable");

            if (global) {
                // Top-level declaration already reserved in symbol collection.
            } else {
                declareLocal(initDeclarator.declarator().name(), type);
            }

            if (initDeclarator.initializer() != null) {
                analyzeInitializer(type, initDeclarator.initializer());
            }
        }
    }

    private void analyzeInitializer(SemanticType targetType, Initializer initializer) {
        if (initializer instanceof ExpressionInitializer expressionInitializer) {
            ExpressionInfo value = analyzeExpression(expressionInitializer.expression(), true);
            requireAssignable(targetType, value.type(), "initializer");
            return;
        }

        InitializerList initializerList = (InitializerList) initializer;
        if (!targetType.isArray()) {
            throw error("brace initializer requires an array type");
        }

        SemanticType elementType = targetType.elementType();
        for (Initializer nested : initializerList.initializers()) {
            analyzeInitializer(elementType, nested);
        }
    }

    private ExpressionInfo analyzeExpression(Expression expression, boolean decayArrays) {
        if (expression instanceof IdentifierExpression identifierExpression) {
            VariableSymbol variable = resolveVariable(identifierExpression.name());
            if (variable != null) {
                return ExpressionInfo.forVariable(variable.type().decayIfNeeded(decayArrays), !variable.type().isArray(), !decayArrays);
            }

            FunctionSymbol function = functions.get(identifierExpression.name());
            if (function != null) {
                return ExpressionInfo.forFunction(function.type());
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
            return ExpressionInfo.value(new SemanticType("char", 1, List.of()));
        }

        if (expression instanceof BooleanLiteralExpression) {
            return ExpressionInfo.value(SemanticType.scalar("bool"));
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
            ExpressionInfo value = analyzeExpression(assignmentExpression.value(), true);
            if (assignmentExpression.operator().equals("=")) {
                requireAssignable(target.type(), value.type(), "assignment");
            } else {
                requireCompoundAssignment(assignmentExpression.operator(), target.type().decayIfNeeded(true), value.type());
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
            return ExpressionInfo.forVariable(elementType, !elementType.isArray(), true);
        }

        if (expression instanceof PostfixExpression postfixExpression) {
            ExpressionInfo operand = analyzeExpression(postfixExpression.operand(), false);
            if (!operand.assignable()) {
                throw error("'" + postfixExpression.operator() + "' requires an lvalue");
            }
            if (!operand.type().isNumeric()) {
                throw error("'" + postfixExpression.operator() + "' requires a numeric operand");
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
                yield ExpressionInfo.forVariable(dereferenced, !dereferenced.isArray(), true);
            }
            case "++", "--" -> {
                ExpressionInfo operand = analyzeExpression(unaryExpression.operand(), false);
                if (!operand.assignable()) {
                    throw error("prefix '" + unaryExpression.operator() + "' requires an lvalue");
                }
                if (!operand.type().isNumeric()) {
                    throw error("prefix '" + unaryExpression.operator() + "' requires a numeric operand");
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
            case "+", "-" -> ExpressionInfo.value(analyzeAdditiveResult(operator, left.type(), right.type()));
            case "*", "/", "%" -> {
                if (!left.type().isNumeric() || !right.type().isNumeric()) {
                    throw error("operator '" + operator + "' requires numeric operands");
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
            default -> throw error("unsupported binary operator '" + operator + "'");
        };
    }

    private SemanticType analyzeAdditiveResult(String operator, SemanticType left, SemanticType right) {
        if (left.isPointerLike() && right.isNumeric()) {
            return left;
        }
        if (operator.equals("+") && right.isPointerLike() && left.isNumeric()) {
            return right;
        }
        if (left.isNumeric() && right.isNumeric()) {
            return SemanticType.scalar("int");
        }
        throw error("operator '" + operator + "' requires numeric operands or pointer arithmetic");
    }

    private ExpressionInfo analyzeCallExpression(CallExpression callExpression) {
        if (!(callExpression.callee() instanceof IdentifierExpression identifierExpression)) {
            throw error("function calls require an identifier callee in version 1");
        }

        FunctionSymbol function = functions.get(identifierExpression.name());
        if (function == null) {
            throw error("undefined function '" + identifierExpression.name() + "'");
        }

        if (callExpression.arguments().size() != function.type().parameters().size()) {
            throw error("function '" + function.name() + "' expects " + function.type().parameters().size() + " arguments but received " + callExpression.arguments().size());
        }

        for (int i = 0; i < callExpression.arguments().size(); i++) {
            ExpressionInfo argument = analyzeExpression(callExpression.arguments().get(i), true);
            requireAssignable(function.type().parameters().get(i), argument.type(), "argument " + i + " to '" + function.name() + "'");
        }

        return ExpressionInfo.value(function.type().returnType().decayIfNeeded(true));
    }

    private void requireConditionType(ExpressionInfo info, String description) {
        if (!info.type().isScalar()) {
            throw error(description + " must be scalar");
        }
    }

    private void requireAssignable(SemanticType target, SemanticType value, String context) {
        SemanticType assignTarget = target.decayIfNeeded(true);
        if (assignTarget.isArray()) {
            throw error(context + " target may not be an array");
        }
        if (assignTarget.isPointerLike() || value.isPointerLike()) {
            if (!assignTarget.samePointerShape(value.decayIfNeeded(true))) {
                throw error(context + " type mismatch: cannot assign " + value.describe() + " to " + assignTarget.describe());
            }
            return;
        }
        if (!assignTarget.isNumeric() || !value.decayIfNeeded(true).isNumeric()) {
            throw error(context + " requires scalar-compatible types");
        }
    }

    private void requireCompoundAssignment(String operator, SemanticType target, SemanticType value) {
        SemanticType result = switch (operator) {
            case "+=" -> analyzeAdditiveResult("+", target, value);
            case "-=" -> analyzeAdditiveResult("-", target, value);
            case "*=", "/=", "%=" -> {
                if (!target.isNumeric() || !value.decayIfNeeded(true).isNumeric()) {
                    throw error("operator '" + operator + "' requires numeric operands");
                }
                yield SemanticType.scalar("int");
            }
            default -> throw error("unsupported assignment operator '" + operator + "'");
        };
        requireAssignable(target, result, "assignment");
    }

    private void declareFunction(String name, FunctionType type, boolean definition, boolean fromBody) {
        if (globals.containsKey(name)) {
            throw error("top-level name '" + name + "' is already used by a variable");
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
        if (definition && !existing.defined()) {
            functions.put(name, new FunctionSymbol(name, type, true));
        }
    }

    private void declareGlobal(String name, SemanticType type, boolean fromBody) {
        if (functions.containsKey(name)) {
            throw error("top-level name '" + name + "' is already used by a function");
        }
        if (globals.putIfAbsent(name, new VariableSymbol(name, type)) != null) {
            throw error("global variable '" + name + "' is declared more than once");
        }
    }

    private void declareLocal(String name, SemanticType type) {
        Map<String, VariableSymbol> scope = scopes.peek();
        if (scope.putIfAbsent(name, new VariableSymbol(name, type)) != null) {
            throw error("local variable '" + name + "' is declared more than once in the same scope");
        }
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
        if (type.base().equals("void") && type.pointerDepth() == 0) {
            throw error(kind + " '" + name + "' may not have plain void type");
        }
    }

    private SemanticType buildVariableType(TypeName typeName, Declarator declarator) {
        return new SemanticType(typeName.name(), declarator.pointerDepth(), List.copyOf(declarator.arrayLengths()));
    }

    private FunctionType buildFunctionType(TypeName returnType, int pointerDepth, List<Parameter> parameters) {
        List<SemanticType> parameterTypes = new ArrayList<>();
        for (Parameter parameter : parameters) {
            SemanticType parameterType = buildVariableType(parameter.type(), parameter.declarator()).decayIfNeeded(true);
            validateVariableType(parameterType, parameter.declarator().name(), "parameter");
            parameterTypes.add(parameterType);
        }
        return new FunctionType(new SemanticType(returnType.name(), pointerDepth, List.of()), List.copyOf(parameterTypes));
    }

    private SemanticException error(String message) {
        return new SemanticException(message);
    }

    private record VariableSymbol(String name, SemanticType type) {
    }

    private record FunctionSymbol(String name, FunctionType type, boolean defined) {
    }

    private record FunctionType(SemanticType returnType, List<SemanticType> parameters) {
        private boolean compatibleWith(FunctionType other) {
            if (!returnType.samePointerShape(other.returnType) || returnType.isNumeric() != other.returnType.isNumeric()) {
                if (!returnType.describe().equals(other.returnType.describe())) {
                    return false;
                }
            }
            if (parameters.size() != other.parameters.size()) {
                return false;
            }
            for (int i = 0; i < parameters.size(); i++) {
                if (!parameters.get(i).describe().equals(other.parameters.get(i).describe())) {
                    return false;
                }
            }
            return true;
        }
    }

    private record ExpressionInfo(SemanticType type, boolean assignable, boolean addressable, boolean function) {
        private static ExpressionInfo value(SemanticType type) {
            return new ExpressionInfo(type, false, false, false);
        }

        private static ExpressionInfo forVariable(SemanticType type, boolean assignable, boolean addressable) {
            return new ExpressionInfo(type, assignable, addressable, false);
        }

        private static ExpressionInfo forFunction(FunctionType functionType) {
            return new ExpressionInfo(functionType.returnType(), false, false, true);
        }
    }

    private record SemanticType(String base, int pointerDepth, List<Integer> arrayLengths) {
        private static SemanticType scalar(String base) {
            return new SemanticType(base, 0, List.of());
        }

        private SemanticType decayIfNeeded(boolean decayArrays) {
            if (decayArrays && isArray()) {
                return new SemanticType(base, pointerDepth + 1, List.of());
            }
            return this;
        }

        private boolean isArray() {
            return !arrayLengths.isEmpty();
        }

        private boolean isPointerLike() {
            return pointerDepth > 0 || isArray() || base.equals("handle");
        }

        private boolean isPlainVoid() {
            return base.equals("void") && pointerDepth == 0 && !isArray();
        }

        private boolean isNumeric() {
            return pointerDepth == 0 && !isArray() && (base.equals("int") || base.equals("char") || base.equals("bool"));
        }

        private boolean isScalar() {
            return isNumeric() || pointerDepth > 0 || base.equals("handle");
        }

        private SemanticType elementType() {
            if (isArray()) {
                if (arrayLengths.size() == 1) {
                    return new SemanticType(base, pointerDepth, List.of());
                }
                return new SemanticType(base, pointerDepth, arrayLengths.subList(1, arrayLengths.size()));
            }
            if (pointerDepth > 0) {
                return new SemanticType(base, pointerDepth - 1, List.of());
            }
            if (base.equals("handle")) {
                return new SemanticType("char", 0, List.of());
            }
            throw new IllegalStateException("Type is not indexable or dereferenceable");
        }

        private SemanticType addressOf() {
            return new SemanticType(base, pointerDepth + 1, List.of());
        }

        private boolean samePointerShape(SemanticType other) {
            SemanticType left = decayIfNeeded(true);
            SemanticType right = other.decayIfNeeded(true);
            return left.base.equals(right.base) && left.pointerDepth == right.pointerDepth && left.arrayLengths.equals(right.arrayLengths);
        }

        private boolean isComparableWith(SemanticType other) {
            SemanticType left = decayIfNeeded(true);
            SemanticType right = other.decayIfNeeded(true);
            if (left.isNumeric() && right.isNumeric()) {
                return true;
            }
            return left.samePointerShape(right);
        }

        private String describe() {
            StringBuilder builder = new StringBuilder(base);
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
