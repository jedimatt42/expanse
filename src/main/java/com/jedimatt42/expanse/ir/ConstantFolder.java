package com.jedimatt42.expanse.ir;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** IR-to-IR transform that folds compile-time constant expressions
 *  and propagates known local constant values into later references.
 *
 *  <p>Folding is a bottom-up pass ({@link #fold(ModuleIr)}) that replaces
 *  constant sub-expressions like {@code 2 + 3} → {@code 5} and applies
 *  algebraic simplifications like {@code x + 0 → x}.
 *
 *  <p>Constant propagation is a top-down pass
 *  ({@link #propagateConstants(ModuleIr)}) that tracks local variables
 *  initialized or assigned to constant values and substitutes the
 *  constant at each reference site.  Because propagation may expose
 *  new foldable expressions, it should be followed by another fold
 *  pass. */
public class ConstantFolder {

    public static ModuleIr fold(ModuleIr module) {
        List<ModuleIr.FunctionIr> folded = new ArrayList<>();
        for (ModuleIr.FunctionIr f : module.functions()) {
            if (f.external() || f.body() == null || f.asmText() != null) {
                folded.add(f);
            } else {
                folded.add(new ModuleIr.FunctionIr(
                    f.name(), f.returnType(), f.parameters(), f.locals(), false, f.bankId(), f.asmText(),
                    foldBlock(f.body()), f.location()));
            }
        }
        return new ModuleIr(module.aggregates(), folded, module.globals());
    }

    private static ModuleIr.BlockIr foldBlock(ModuleIr.BlockIr block) {
        List<ModuleIr.StatementIr> stmts = new ArrayList<>();
        for (ModuleIr.StatementIr stmt : block.statements()) {
            stmts.add(foldStatement(stmt));
        }
        return new ModuleIr.BlockIr(stmts);
    }

    private static ModuleIr.StatementIr foldStatement(ModuleIr.StatementIr stmt) {
        if (stmt instanceof ModuleIr.BlockIr b) {
            return foldBlock(b);
        }
        if (stmt instanceof ModuleIr.IfIr i) {
            ModuleIr.ExpressionIr cond = foldExpression(i.condition());
            ModuleIr.StatementIr thenStmt = foldStatement(i.thenBranch());
            ModuleIr.StatementIr elseStmt = i.elseBranch() != null ? foldStatement(i.elseBranch()) : null;
            return new ModuleIr.IfIr(cond, thenStmt, elseStmt);
        }
        if (stmt instanceof ModuleIr.SwitchIr s) {
            return new ModuleIr.SwitchIr(foldExpression(s.expression()), foldStatement(s.body()));
        }
        if (stmt instanceof ModuleIr.CaseIr c) {
            return new ModuleIr.CaseIr(c.value(), foldStatement(c.statement()));
        }
        if (stmt instanceof ModuleIr.DefaultIr d) {
            return new ModuleIr.DefaultIr(foldStatement(d.statement()));
        }
        if (stmt instanceof ModuleIr.WhileIr w) {
            return new ModuleIr.WhileIr(foldExpression(w.condition()), foldStatement(w.body()));
        }
        if (stmt instanceof ModuleIr.ForIr f) {
            return new ModuleIr.ForIr(
                foldForInitializer(f.initializer()),
                f.condition() != null ? foldExpression(f.condition()) : null,
                f.update() != null ? foldExpression(f.update()) : null,
                foldStatement(f.body()));
        }
        if (stmt instanceof ModuleIr.ReturnIr r) {
            return new ModuleIr.ReturnIr(r.expression() != null ? foldExpression(r.expression()) : null);
        }
        if (stmt instanceof ModuleIr.ExpressionStatementIr es) {
            return new ModuleIr.ExpressionStatementIr(foldExpression(es.expression()));
        }
        if (stmt instanceof ModuleIr.VariableDeclarationStatementIr vds) {
            List<ModuleIr.VariableInitIr> inits = new ArrayList<>();
            for (ModuleIr.VariableInitIr v : vds.declarations()) {
                inits.add(new ModuleIr.VariableInitIr(v.name(), v.type(), foldInitializer(v.initializer())));
            }
            return new ModuleIr.VariableDeclarationStatementIr(inits);
        }
        return stmt;
    }

    private static ModuleIr.ForInitializerIr foldForInitializer(ModuleIr.ForInitializerIr init) {
        if (init instanceof ModuleIr.ExpressionForInitializerIr e) {
            return new ModuleIr.ExpressionForInitializerIr(foldExpression(e.expression()));
        }
        if (init instanceof ModuleIr.VariableDeclarationForInitializerIr vd) {
            List<ModuleIr.VariableInitIr> inits = new ArrayList<>();
            for (ModuleIr.VariableInitIr v : vd.declarations()) {
                inits.add(new ModuleIr.VariableInitIr(v.name(), v.type(), foldInitializer(v.initializer())));
            }
            return new ModuleIr.VariableDeclarationForInitializerIr(inits);
        }
        return init;
    }

    private static ModuleIr.InitializerIr foldInitializer(ModuleIr.InitializerIr init) {
        if (init instanceof ModuleIr.ExpressionInitializerIr e) {
            return new ModuleIr.ExpressionInitializerIr(foldExpression(e.expression()));
        }
        if (init instanceof ModuleIr.InitializerListIr list) {
            List<ModuleIr.InitializerIr> nested = new ArrayList<>();
            for (ModuleIr.InitializerIr i : list.initializers()) {
                nested.add(foldInitializer(i));
            }
            return new ModuleIr.InitializerListIr(nested);
        }
        return init;
    }

    // ---- Expression folding ----

    private static ModuleIr.ExpressionIr foldExpression(ModuleIr.ExpressionIr expr) {
        if (expr instanceof ModuleIr.IntegerLiteralIr) return expr;
        if (expr instanceof ModuleIr.CharacterLiteralIr) return expr;
        if (expr instanceof ModuleIr.BooleanLiteralIr) return expr;
        if (expr instanceof ModuleIr.StringLiteralIr) return expr;
        if (expr instanceof ModuleIr.FloatLiteralIr) return expr;
        if (expr instanceof ModuleIr.ReferenceIr) return expr;
        if (expr instanceof ModuleIr.FuncPtrLiteralIr) return expr;
        if (expr instanceof ModuleIr.SizeofIr) return expr;

        if (expr instanceof ModuleIr.CastIr c) {
            ModuleIr.ExpressionIr foldedOperand = foldExpression(c.expression());
            if (foldedOperand instanceof ModuleIr.IntegerLiteralIr lit
                && c.targetType().name().equals("int") && c.targetType().pointerDepth() == 0) {
                int value = parseNumeric(lit.lexeme());
                return new ModuleIr.IntegerLiteralIr(String.valueOf(value));
            }
            return new ModuleIr.CastIr(c.targetType(), foldedOperand);
        }

        if (expr instanceof ModuleIr.UnaryIr u) {
            ModuleIr.ExpressionIr foldedOperand = foldExpression(u.operand());
            return foldUnary(u.operator(), foldedOperand);
        }

        if (expr instanceof ModuleIr.BinaryIr b) {
            ModuleIr.ExpressionIr foldedLeft = foldExpression(b.left());
            ModuleIr.ExpressionIr foldedRight = foldExpression(b.right());
            return foldBinary(b.operator(), foldedLeft, foldedRight);
        }

        if (expr instanceof ModuleIr.PostfixIr p) {
            return new ModuleIr.PostfixIr(foldExpression(p.operand()), p.operator());
        }

        if (expr instanceof ModuleIr.AssignmentIr a) {
            return new ModuleIr.AssignmentIr(foldExpression(a.target()), a.operator(), foldExpression(a.value()));
        }

        if (expr instanceof ModuleIr.CallIr c) {
            List<ModuleIr.ExpressionIr> args = c.arguments().stream()
                .map(ConstantFolder::foldExpression).toList();
            return new ModuleIr.CallIr(c.functionName(), args);
        }

        if (expr instanceof ModuleIr.IndirectCallIr ic) {
            List<ModuleIr.ExpressionIr> args = ic.arguments().stream()
                .map(ConstantFolder::foldExpression).toList();
            return new ModuleIr.IndirectCallIr(foldExpression(ic.callee()), args);
        }

        if (expr instanceof ModuleIr.IndexIr i) {
            return new ModuleIr.IndexIr(foldExpression(i.target()), foldExpression(i.index()));
        }

        if (expr instanceof ModuleIr.MemberAccessIr m) {
            return new ModuleIr.MemberAccessIr(foldExpression(m.target()), m.member());
        }

        if (expr instanceof ModuleIr.CommaIr cm) {
            List<ModuleIr.ExpressionIr> exprs = cm.expressions().stream()
                .map(ConstantFolder::foldExpression).toList();
            return new ModuleIr.CommaIr(exprs);
        }

        return expr;
    }

    private static ModuleIr.ExpressionIr foldUnary(String operator, ModuleIr.ExpressionIr operand) {
        // Unary plus: +x → x
        if (operator.equals("+")) return operand;

        // Evaluate on constant integer
        if (operand instanceof ModuleIr.IntegerLiteralIr lit) {
            int value = parseNumeric(lit.lexeme());
            int result = switch (operator) {
                case "-" -> -value;
                case "~" -> ~value;
                case "!" -> value == 0 ? 1 : 0;
                default -> value;
            };
            return new ModuleIr.IntegerLiteralIr(String.valueOf(result));
        }

        // Evaluate on boolean
        if (operand instanceof ModuleIr.BooleanLiteralIr bl) {
            if (operator.equals("!")) {
                return new ModuleIr.BooleanLiteralIr(!bl.value());
            }
        }

        return new ModuleIr.UnaryIr(operator, operand);
    }

    private static ModuleIr.ExpressionIr foldBinary(
            String operator,
            ModuleIr.ExpressionIr left,
            ModuleIr.ExpressionIr right) {

        // ---- Identity simplifications (safe: eliminate constant, not the variable) ----
        if (isZero(right) && (operator.equals("+") || operator.equals("-"))) return left;
        if (isZero(left) && operator.equals("+")) return right;
        if (isOne(right) && (operator.equals("*") || operator.equals("/"))) return left;
        if (isOne(left) && operator.equals("*")) return right;
        // x * 0 → 0
        if (operator.equals("*") && (isZero(left) || isZero(right))) {
            return new ModuleIr.IntegerLiteralIr("0");
        }
        // x % 1 → 0
        if (operator.equals("%") && isOne(right)) {
            return new ModuleIr.IntegerLiteralIr("0");
        }

        // 0 && x → 0: safe — short-circuit never evaluates x
        if (isZero(left) && operator.equals("&&")) return left;
        // 1 || x → 1: safe — short-circuit never evaluates x
        if (isNonZero(left) && operator.equals("||")) return left;

        // ---- Pure constant folding (all operands are literals) ----
        Integer leftInt = intValue(left);
        Integer rightInt = intValue(right);

        if (leftInt != null && rightInt != null) {
            int result = evalBinary(operator, leftInt, rightInt);
            return new ModuleIr.IntegerLiteralIr(String.valueOf(result));
        }

        // Fold boolean literals for && and ||
        if (operator.equals("&&") && left instanceof ModuleIr.BooleanLiteralIr bl) {
            return bl.value() ? right : left;
        }
        if (operator.equals("&&") && right instanceof ModuleIr.BooleanLiteralIr bl) {
            return bl.value() ? left : right;
        }
        if (operator.equals("||") && left instanceof ModuleIr.BooleanLiteralIr bl) {
            return bl.value() ? left : right;
        }
        if (operator.equals("||") && right instanceof ModuleIr.BooleanLiteralIr bl) {
            return bl.value() ? left : right;
        }

        return new ModuleIr.BinaryIr(left, operator, right);
    }

    private static int evalBinary(String operator, int left, int right) {
        return switch (operator) {
            case "+" -> left + right;
            case "-" -> left - right;
            case "*" -> left * right;
            case "/" -> right != 0 ? left / right : left;
            case "%" -> right != 0 ? left % right : left;
            case "==" -> left == right ? 1 : 0;
            case "!=" -> left != right ? 1 : 0;
            case "<"  -> left < right ? 1 : 0;
            case "<=" -> left <= right ? 1 : 0;
            case ">"  -> left > right ? 1 : 0;
            case ">=" -> left >= right ? 1 : 0;
            case "&&" -> (left != 0 && right != 0) ? 1 : 0;
            case "||" -> (left != 0 || right != 0) ? 1 : 0;
            case "&" -> left & right;
            case "|" -> left | right;
            case "^" -> left ^ right;
            case "<<" -> left << right;
            case ">>" -> left >> right;
            default -> left;
        };
    }

    // ---- Helpers ----

    private static boolean isZero(ModuleIr.ExpressionIr expr) {
        if (expr instanceof ModuleIr.IntegerLiteralIr lit) {
            try { return Integer.parseInt(lit.lexeme()) == 0; } catch (NumberFormatException e) { return false; }
        }
        if (expr instanceof ModuleIr.BooleanLiteralIr bl) return !bl.value();
        return false;
    }

    private static boolean isOne(ModuleIr.ExpressionIr expr) {
        if (expr instanceof ModuleIr.IntegerLiteralIr lit) {
            try { return Integer.parseInt(lit.lexeme()) == 1; } catch (NumberFormatException e) { return false; }
        }
        if (expr instanceof ModuleIr.BooleanLiteralIr bl) return bl.value();
        return false;
    }

    private static boolean isNonZero(ModuleIr.ExpressionIr expr) {
        if (expr instanceof ModuleIr.BooleanLiteralIr bl) return bl.value();
        return false;
    }

    private static Integer intValue(ModuleIr.ExpressionIr expr) {
        if (expr instanceof ModuleIr.IntegerLiteralIr lit) {
            try { return Integer.parseInt(lit.lexeme()); } catch (NumberFormatException e) { return null; }
        }
        if (expr instanceof ModuleIr.CharacterLiteralIr cl) {
            try { return (int) cl.lexeme().charAt(1); } catch (Exception e) { return null; }
        }
        if (expr instanceof ModuleIr.BooleanLiteralIr bl) return bl.value() ? 1 : 0;
        return null;
    }

    private static int parseNumeric(String lexeme) {
        if (lexeme.startsWith("0x") || lexeme.startsWith("0X")) {
            return Integer.parseInt(lexeme.substring(2), 16);
        }
        return Integer.parseInt(lexeme);
    }

    // ===== Constant propagation =====

    /** Propagate known constant local values into subsequent references.
     *  Tracks local variables initialized or assigned to literal values.
     *  Call after {@link #fold(ModuleIr)} so previously-folded expressions
     *  can also be propagated.  May expose new foldable opportunities. */
    public static ModuleIr propagateConstants(ModuleIr module) {
        List<ModuleIr.FunctionIr> result = new ArrayList<>();
        for (ModuleIr.FunctionIr f : module.functions()) {
            if (f.external() || f.body() == null || f.asmText() != null) {
                result.add(f);
            } else {
                Map<String, ModuleIr.ExpressionIr> constants = new HashMap<>();
                ModuleIr.BlockIr body = propagateBlock(f.body(), constants);
                result.add(new ModuleIr.FunctionIr(
                    f.name(), f.returnType(), f.parameters(), f.locals(), false, f.bankId(), f.asmText(), body, f.location()));
            }
        }
        return new ModuleIr(module.aggregates(), result, module.globals());
    }

    private static ModuleIr.BlockIr propagateBlock(
            ModuleIr.BlockIr block, Map<String, ModuleIr.ExpressionIr> constants) {
        List<ModuleIr.StatementIr> stmts = new ArrayList<>();
        for (ModuleIr.StatementIr stmt : block.statements()) {
            stmts.add(propagateStatement(stmt, constants));
        }
        return new ModuleIr.BlockIr(stmts);
    }

    private static ModuleIr.StatementIr propagateStatement(
            ModuleIr.StatementIr stmt, Map<String, ModuleIr.ExpressionIr> constants) {
        if (stmt instanceof ModuleIr.BlockIr b) {
            return propagateBlock(b, constants);
        }
        if (stmt instanceof ModuleIr.IfIr i) {
            ModuleIr.ExpressionIr cond = propagateExpression(i.condition(), constants);
            Set<String> assignedInCond = new HashSet<>();
            collectAssignedInExpr(cond, assignedInCond);
            for (String v : assignedInCond) constants.remove(v);
            Map<String, ModuleIr.ExpressionIr> saved = new HashMap<>(constants);
            ModuleIr.StatementIr thenStmt = propagateStatement(i.thenBranch(), constants);
            Set<String> modifiedInThen = findModified(constants, saved);
            constants.clear();
            constants.putAll(saved);
            ModuleIr.StatementIr elseStmt = i.elseBranch() != null
                ? propagateStatement(i.elseBranch(), constants) : null;
            Set<String> modifiedInElse = i.elseBranch() != null
                ? findModified(constants, saved) : new HashSet<>();
            constants.clear();
            constants.putAll(saved);
            for (String v : modifiedInThen) constants.remove(v);
            for (String v : modifiedInElse) constants.remove(v);
            return new ModuleIr.IfIr(cond, thenStmt, elseStmt);
        }
        if (stmt instanceof ModuleIr.SwitchIr s) {
            ModuleIr.ExpressionIr expr = propagateExpression(s.expression(), constants);
            Set<String> assignedInExpr = new HashSet<>();
            collectAssignedInExpr(expr, assignedInExpr);
            for (String v : assignedInExpr) constants.remove(v);
            Map<String, ModuleIr.ExpressionIr> saved = new HashMap<>(constants);
            ModuleIr.StatementIr body = propagateStatement(s.body(), constants);
            Set<String> modified = findModified(constants, saved);
            constants.clear();
            constants.putAll(saved);
            for (String v : modified) constants.remove(v);
            return new ModuleIr.SwitchIr(expr, body);
        }
        if (stmt instanceof ModuleIr.CaseIr c) {
            return new ModuleIr.CaseIr(c.value(), propagateStatement(c.statement(), constants));
        }
        if (stmt instanceof ModuleIr.DefaultIr d) {
            return new ModuleIr.DefaultIr(propagateStatement(d.statement(), constants));
        }
        if (stmt instanceof ModuleIr.WhileIr w) {
            Set<String> modifiedInLoop = collectAssignedLocals(w.body());
            collectAssignedInExpr(w.condition(), modifiedInLoop);
            Map<String, ModuleIr.ExpressionIr> saved = new HashMap<>(constants);
            for (String v : modifiedInLoop) constants.remove(v);
            ModuleIr.ExpressionIr cond = propagateExpression(w.condition(), constants);
            ModuleIr.StatementIr body = propagateStatement(w.body(), constants);
            for (String v : modifiedInLoop) saved.remove(v);
            constants.clear();
            constants.putAll(saved);
            return new ModuleIr.WhileIr(cond, body);
        }
        if (stmt instanceof ModuleIr.ForIr f) {
            ModuleIr.ForInitializerIr init = propagateForInitializer(f.initializer(), constants);
            Set<String> modifiedInLoop = new HashSet<>();
            if (f.condition() != null) collectAssignedInExpr(f.condition(), modifiedInLoop);
            if (f.body() != null) modifiedInLoop.addAll(collectAssignedLocals(f.body()));
            if (f.update() != null) collectAssignedInExpr(f.update(), modifiedInLoop);
            Map<String, ModuleIr.ExpressionIr> loopConsts = new HashMap<>(constants);
            for (String v : modifiedInLoop) loopConsts.remove(v);
            ModuleIr.ExpressionIr cond = f.condition() != null
                ? propagateExpression(f.condition(), loopConsts) : null;
            ModuleIr.ExpressionIr update = f.update() != null
                ? propagateExpression(f.update(), loopConsts) : null;
            ModuleIr.StatementIr body = propagateStatement(f.body(), loopConsts);
            for (String v : modifiedInLoop) constants.remove(v);
            return new ModuleIr.ForIr(init, cond, update, body);
        }
        if (stmt instanceof ModuleIr.ReturnIr r) {
            return new ModuleIr.ReturnIr(
                r.expression() != null ? propagateExpression(r.expression(), constants) : null);
        }
        if (stmt instanceof ModuleIr.BreakIr) {
            return stmt;
        }
        if (stmt instanceof ModuleIr.ContinueIr) {
            return stmt;
        }
        if (stmt instanceof ModuleIr.ExpressionStatementIr es) {
            ModuleIr.ExpressionIr expr = propagateExpression(es.expression(), constants);
            if (expr instanceof ModuleIr.AssignmentIr a) {
                if (a.operator().equals("=")
                    && a.target() instanceof ModuleIr.ReferenceIr ref
                    && ref.kind() == ModuleIr.ReferenceKind.LOCAL) {
                    if (isConstantLiteral(a.value())) {
                        constants.put(ref.name(), a.value());
                    } else {
                        constants.remove(ref.name());
                    }
                } else if (a.target() instanceof ModuleIr.ReferenceIr ref
                    && ref.kind() == ModuleIr.ReferenceKind.LOCAL) {
                    constants.remove(ref.name());
                }
            } else if (expr instanceof ModuleIr.UnaryIr u
                && (u.operator().equals("++") || u.operator().equals("--"))
                && u.operand() instanceof ModuleIr.ReferenceIr ref1
                && ref1.kind() == ModuleIr.ReferenceKind.LOCAL) {
                constants.remove(ref1.name());
            } else if (expr instanceof ModuleIr.PostfixIr p
                && (p.operator().equals("++") || p.operator().equals("--"))
                && p.operand() instanceof ModuleIr.ReferenceIr ref2
                && ref2.kind() == ModuleIr.ReferenceKind.LOCAL) {
                constants.remove(ref2.name());
            } else if (expr instanceof ModuleIr.CallIr
                || expr instanceof ModuleIr.IndirectCallIr) {
                constants.clear();
            }
            return new ModuleIr.ExpressionStatementIr(expr);
        }
        if (stmt instanceof ModuleIr.VariableDeclarationStatementIr vds) {
            List<ModuleIr.VariableInitIr> inits = new ArrayList<>();
            for (ModuleIr.VariableInitIr v : vds.declarations()) {
                ModuleIr.InitializerIr init = propagateInitializer(v.initializer(), constants);
                inits.add(new ModuleIr.VariableInitIr(v.name(), v.type(), init));
                if (init instanceof ModuleIr.ExpressionInitializerIr ei
                    && isConstantLiteral(ei.expression())) {
                    constants.put(v.name(), ei.expression());
                }
            }
            return new ModuleIr.VariableDeclarationStatementIr(inits);
        }
        return stmt;
    }

    private static ModuleIr.ForInitializerIr propagateForInitializer(
            ModuleIr.ForInitializerIr init, Map<String, ModuleIr.ExpressionIr> constants) {
        if (init instanceof ModuleIr.ExpressionForInitializerIr e) {
            return new ModuleIr.ExpressionForInitializerIr(
                propagateExpression(e.expression(), constants));
        }
        if (init instanceof ModuleIr.VariableDeclarationForInitializerIr vd) {
            List<ModuleIr.VariableInitIr> inits = new ArrayList<>();
            for (ModuleIr.VariableInitIr v : vd.declarations()) {
                ModuleIr.InitializerIr propInit = propagateInitializer(v.initializer(), constants);
                inits.add(new ModuleIr.VariableInitIr(v.name(), v.type(), propInit));
                if (propInit instanceof ModuleIr.ExpressionInitializerIr ei
                    && isConstantLiteral(ei.expression())) {
                    constants.put(v.name(), ei.expression());
                }
            }
            return new ModuleIr.VariableDeclarationForInitializerIr(inits);
        }
        return init;
    }

    private static ModuleIr.InitializerIr propagateInitializer(
            ModuleIr.InitializerIr init, Map<String, ModuleIr.ExpressionIr> constants) {
        if (init instanceof ModuleIr.ExpressionInitializerIr e) {
            return new ModuleIr.ExpressionInitializerIr(
                propagateExpression(e.expression(), constants));
        }
        if (init instanceof ModuleIr.InitializerListIr list) {
            List<ModuleIr.InitializerIr> nested = new ArrayList<>();
            for (ModuleIr.InitializerIr i : list.initializers()) {
                nested.add(propagateInitializer(i, constants));
            }
            return new ModuleIr.InitializerListIr(nested);
        }
        return init;
    }

    private static ModuleIr.ExpressionIr propagateExpression(
            ModuleIr.ExpressionIr expr, Map<String, ModuleIr.ExpressionIr> constants) {
        if (expr instanceof ModuleIr.ReferenceIr ref) {
            if (ref.kind() == ModuleIr.ReferenceKind.LOCAL
                && constants.containsKey(ref.name())) {
                return constants.get(ref.name());
            }
            return expr;
        }
        if (expr instanceof ModuleIr.IntegerLiteralIr) return expr;
        if (expr instanceof ModuleIr.CharacterLiteralIr) return expr;
        if (expr instanceof ModuleIr.BooleanLiteralIr) return expr;
        if (expr instanceof ModuleIr.StringLiteralIr) return expr;
        if (expr instanceof ModuleIr.FloatLiteralIr) return expr;
        if (expr instanceof ModuleIr.FuncPtrLiteralIr) return expr;
        if (expr instanceof ModuleIr.SizeofIr) return expr;

        if (expr instanceof ModuleIr.UnaryIr u) {
            if (u.operator().equals("++") || u.operator().equals("--") || u.operator().equals("&")) {
                return expr;
            }
            return new ModuleIr.UnaryIr(
                u.operator(), propagateExpression(u.operand(), constants));
        }
        if (expr instanceof ModuleIr.BinaryIr b) {
            return new ModuleIr.BinaryIr(
                propagateExpression(b.left(), constants),
                b.operator(),
                propagateExpression(b.right(), constants));
        }
        if (expr instanceof ModuleIr.PostfixIr p) {
            return expr;
        }
        if (expr instanceof ModuleIr.AssignmentIr a) {
            return new ModuleIr.AssignmentIr(
                a.target(), a.operator(),
                propagateExpression(a.value(), constants));
        }
        if (expr instanceof ModuleIr.CallIr c) {
            List<ModuleIr.ExpressionIr> args = c.arguments().stream()
                .map(e -> propagateExpression(e, constants)).toList();
            return new ModuleIr.CallIr(c.functionName(), args);
        }
        if (expr instanceof ModuleIr.IndirectCallIr ic) {
            List<ModuleIr.ExpressionIr> args = ic.arguments().stream()
                .map(e -> propagateExpression(e, constants)).toList();
            return new ModuleIr.IndirectCallIr(
                propagateExpression(ic.callee(), constants), args);
        }
        if (expr instanceof ModuleIr.CastIr c) {
            return new ModuleIr.CastIr(
                c.targetType(), propagateExpression(c.expression(), constants));
        }
        if (expr instanceof ModuleIr.IndexIr i) {
            return new ModuleIr.IndexIr(
                propagateExpression(i.target(), constants),
                propagateExpression(i.index(), constants));
        }
        if (expr instanceof ModuleIr.MemberAccessIr m) {
            return new ModuleIr.MemberAccessIr(
                propagateExpression(m.target(), constants), m.member());
        }
        if (expr instanceof ModuleIr.CommaIr cm) {
            List<ModuleIr.ExpressionIr> exprs = cm.expressions().stream()
                .map(e -> propagateExpression(e, constants)).toList();
            return new ModuleIr.CommaIr(exprs);
        }
        return expr;
    }

    private static Set<String> collectAssignedLocals(ModuleIr.StatementIr stmt) {
        Set<String> result = new HashSet<>();
        collectAssignedInStatement(stmt, result);
        return result;
    }

    private static void collectAssignedInStatement(
            ModuleIr.StatementIr stmt, Set<String> result) {
        if (stmt instanceof ModuleIr.BlockIr b) {
            for (ModuleIr.StatementIr s : b.statements()) {
                collectAssignedInStatement(s, result);
            }
        } else if (stmt instanceof ModuleIr.IfIr i) {
            collectAssignedInStatement(i.thenBranch(), result);
            if (i.elseBranch() != null) collectAssignedInStatement(i.elseBranch(), result);
        } else if (stmt instanceof ModuleIr.SwitchIr s) {
            collectAssignedInStatement(s.body(), result);
        } else if (stmt instanceof ModuleIr.CaseIr c) {
            collectAssignedInStatement(c.statement(), result);
        } else if (stmt instanceof ModuleIr.DefaultIr d) {
            collectAssignedInStatement(d.statement(), result);
        } else if (stmt instanceof ModuleIr.WhileIr w) {
            collectAssignedInStatement(w.body(), result);
        } else if (stmt instanceof ModuleIr.ForIr f) {
            if (f.body() != null) collectAssignedInStatement(f.body(), result);
            if (f.update() != null) collectAssignedInExpr(f.update(), result);
        } else if (stmt instanceof ModuleIr.ExpressionStatementIr es) {
            collectAssignedInExpr(es.expression(), result);
        } else if (stmt instanceof ModuleIr.VariableDeclarationStatementIr vds) {
            for (ModuleIr.VariableInitIr v : vds.declarations()) {
                result.add(v.name());
            }
        }
    }

    private static void collectAssignedInExpr(
            ModuleIr.ExpressionIr expr, Set<String> result) {
        if (expr instanceof ModuleIr.AssignmentIr a) {
            if (a.target() instanceof ModuleIr.ReferenceIr ref) {
                result.add(ref.name());
            }
            collectAssignedInExpr(a.value(), result);
        } else if (expr instanceof ModuleIr.UnaryIr u) {
            if ((u.operator().equals("++") || u.operator().equals("--"))
                && u.operand() instanceof ModuleIr.ReferenceIr ref) {
                result.add(ref.name());
            }
            collectAssignedInExpr(u.operand(), result);
        } else if (expr instanceof ModuleIr.PostfixIr p) {
            if ((p.operator().equals("++") || p.operator().equals("--"))
                && p.operand() instanceof ModuleIr.ReferenceIr ref) {
                result.add(ref.name());
            }
            collectAssignedInExpr(p.operand(), result);
        } else if (expr instanceof ModuleIr.BinaryIr b) {
            collectAssignedInExpr(b.left(), result);
            collectAssignedInExpr(b.right(), result);
        } else if (expr instanceof ModuleIr.CastIr c) {
            collectAssignedInExpr(c.expression(), result);
        } else if (expr instanceof ModuleIr.CommaIr cm) {
            for (ModuleIr.ExpressionIr e : cm.expressions()) {
                collectAssignedInExpr(e, result);
            }
        } else if (expr instanceof ModuleIr.CallIr c) {
            for (ModuleIr.ExpressionIr a : c.arguments()) {
                collectAssignedInExpr(a, result);
            }
        } else if (expr instanceof ModuleIr.IndirectCallIr ic) {
            collectAssignedInExpr(ic.callee(), result);
            for (ModuleIr.ExpressionIr a : ic.arguments()) {
                collectAssignedInExpr(a, result);
            }
        } else if (expr instanceof ModuleIr.IndexIr i) {
            collectAssignedInExpr(i.target(), result);
            collectAssignedInExpr(i.index(), result);
        } else if (expr instanceof ModuleIr.MemberAccessIr m) {
            collectAssignedInExpr(m.target(), result);
        }
    }

    private static Set<String> findModified(
            Map<String, ModuleIr.ExpressionIr> after,
            Map<String, ModuleIr.ExpressionIr> before) {
        Set<String> modified = new HashSet<>();
        for (Map.Entry<String, ModuleIr.ExpressionIr> e : after.entrySet()) {
            ModuleIr.ExpressionIr beforeVal = before.get(e.getKey());
            if (beforeVal == null || !beforeVal.equals(e.getValue())) {
                modified.add(e.getKey());
            }
        }
        for (String key : before.keySet()) {
            if (!after.containsKey(key)) {
                modified.add(key);
            }
        }
        return modified;
    }

    private static boolean isConstantLiteral(ModuleIr.ExpressionIr expr) {
        return expr instanceof ModuleIr.IntegerLiteralIr
            || expr instanceof ModuleIr.BooleanLiteralIr
            || expr instanceof ModuleIr.CharacterLiteralIr;
    }
}
