package com.jedimatt42.expanse.ir;

import java.util.ArrayList;
import java.util.List;

/** IR-to-IR transform that folds compile-time constant expressions.
 *  Recursively walks each function body and replaces constant sub-expressions
 *  with their computed values.  Also applies safe algebraic simplifications
 *  such as {@code x + 0 → x} and {@code 1 * x → x}. */
public class ConstantFolder {

    public static ModuleIr fold(ModuleIr module) {
        List<ModuleIr.FunctionIr> folded = new ArrayList<>();
        for (ModuleIr.FunctionIr f : module.functions()) {
            if (f.external() || f.body() == null) {
                folded.add(f);
            } else {
                folded.add(new ModuleIr.FunctionIr(
                    f.name(), f.returnType(), f.parameters(), f.locals(), false,
                    foldBlock(f.body())));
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
}
