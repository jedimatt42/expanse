package com.jedimatt42.expanse.backend.tms9900;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the raw source text of an {@code @asm} function body into a list of {@link Asm.Statement}s
 * with local label references resolved to label ids allocated by the caller's {@link
 * LabelAllocator}.
 *
 * <p>支持的语法（与 xdt99 化妆相似）：
 *
 * <ul>
 *   <li>语句每行一条；行首可以有 {@code label:}，可后跟一条指令
 *   <li>注释以 {@code ;} 开始，到行末
 *   <li>寄存器操作数：{@code R0..R15}、{@code *Rn}（间接）、{@code *Rn+}（自增）
 *   <li>符号操作数：{@code @name}（解析为该全局 / 函数的绝对地址）
 *   <li>立即数：{@code >XXXX}（十六进制）或十进制整数字面量
 *   <li>索引操作数：{@code @>XXXX(Rn)}（绝对地址 + 索引寄存器）
 *   <li>跳转目标：分支指令的操作数是局部标签名
 *   <li>参数别名：函数签名中声明的参数名可直接当寄存器使用（第 N 个参数 → R(N+1)）
 * </ul>
 *
 * <p>当用户书写跳转 {@code jmp loop} 时，标签 id 由 {@link LabelAllocator} 分配。 同一标签名在分配器中返回同一 id，因此标签定义与引用通过 id
 * 在 {@code FunctionBuilder.finalize} 时统一解析。
 */
public final class AsmTextParser {

  /**
   * Allocates / looks up a label id for a named local label. Repeated calls with the same name must
   * return the same id.
   */
  @FunctionalInterface
  public interface LabelAllocator {
    int labelIdFor(String name);
  }

  /**
   * One element of parsed output: optionally defines a label at this position, optionally emits an
   * instruction. Label-only lines have an empty statement (the caller should skip {@code
   * Asm.empty()} emits — they are no-ops).
   */
  public record ParsedItem(String definedLabel, Asm.Statement statement) {}

  /**
   * Instruction set the body is assembled for. {@code @asm} bodies are TMS9900 code; {@code @gpu}
   * bodies are F18A GPU code, which accepts the F18A extensions and rejects the TMS9900
   * instructions that the GPU does not implement (see {@link F18aGpuIsa}).
   */
  public enum Dialect {
    TMS9900,
    F18A_GPU
  }

  private final String text;
  private final List<String> paramNames;
  private final LabelAllocator labels;
  private final SourceLocation location;
  private final Dialect dialect;
  private int lineNo;

  private AsmTextParser(
      String text,
      List<String> paramNames,
      LabelAllocator labels,
      SourceLocation location,
      Dialect dialect) {
    this.text = text;
    this.paramNames = paramNames;
    this.labels = labels;
    this.location = location;
    this.dialect = dialect;
  }

  public static List<ParsedItem> parse(
      String text, List<String> paramNames, LabelAllocator labels, SourceLocation location) {
    return parse(text, paramNames, labels, location, Dialect.TMS9900);
  }

  public static List<ParsedItem> parse(
      String text,
      List<String> paramNames,
      LabelAllocator labels,
      SourceLocation location,
      Dialect dialect) {
    return new AsmTextParser(text, paramNames, labels, location, dialect).doParse();
  }

  private List<ParsedItem> doParse() {
    List<ParsedItem> items = new ArrayList<>();
    String[] rawLines = text.split("\n");
    for (String rawLine : rawLines) {
      lineNo++;
      String line = stripComment(rawLine).trim();
      if (line.isEmpty()) continue;

      String definedLabel = null;
      int colon = findLabelColon(line);
      if (colon > 0) {
        String labelText = line.substring(0, colon).trim();
        if (!isValidIdentifier(labelText)) {
          throw error("invalid label '" + labelText + "'");
        }
        definedLabel = labelText;
        line = line.substring(colon + 1).trim();
      }
      if (line.isEmpty()) {
        items.add(new ParsedItem(definedLabel, null));
        continue;
      }

      Asm.Statement statement = parseStatement(line);
      items.add(new ParsedItem(definedLabel, statement));
    }
    return items;
  }

  private static String stripComment(String line) {
    int idx = line.indexOf(';');
    return idx >= 0 ? line.substring(0, idx) : line;
  }

  /**
   * Returns the index of the {@code ':'} that ends a leading label, or -1 if none. A label is the
   * first whitespace-delimited identifier followed by {@code ':'}. We must NOT confuse {@code ':'}
   * inside operands (none of our mnemonics use it).
   */
  private static int findLabelColon(String line) {
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == ':') return i;
      if (Character.isWhitespace(c)) return -1;
    }
    return -1;
  }

  private Asm.Statement parseStatement(String line) {
    String[] parts = splitMnemonicAndOperands(line);
    String mnemonic = parts[0].toUpperCase(Locale.ROOT);
    String[] operandStrs = parts.length > 1 ? parts[1].split(",") : new String[0];
    List<String> operands = new ArrayList<>();
    for (String op : operandStrs) {
      String trimmed = op.trim();
      if (!trimmed.isEmpty()) operands.add(trimmed);
    }
    return encode(mnemonic, operands, line);
  }

  /**
   * Splits a line into [mnemonic, rest-of-line]. The mnemonic is the first whitespace-delimited
   * token; the remainder is the operand string.
   */
  private static String[] splitMnemonicAndOperands(String line) {
    int i = 0;
    while (i < line.length() && !Character.isWhitespace(line.charAt(i))) i++;
    String mnem = line.substring(0, i);
    while (i < line.length() && Character.isWhitespace(line.charAt(i))) i++;
    return new String[] {mnem, line.substring(i)};
  }

  private Asm.Statement encode(String mnem, List<String> operands, String line) {
    Tms9900Assembler.Mnemonic m = lookup(mnem);
    switch (m.format()) {
      case GENERAL_ADDRESS_PAIR:
        {
          requireOperands(mnem, operands, 2, line);
          return dual(m, operand(operands.get(0)), operand(operands.get(1)));
        }
      case RELATIVE_BRANCH:
        {
          requireOperands(mnem, operands, 1, line);
          String target = operands.get(0);
          if (!isValidIdentifier(target)) {
            throw error("branch target '" + target + "' is not a valid label");
          }
          int labelId = labels.labelIdFor(target);
          return branch(m, labelId);
        }
      case CRU_BIT:
        {
          requireOperands(mnem, operands, 1, line);
          int bit = parseInt(operands.get(0));
          return cruBit(m, bit);
        }
      case SOURCE_AND_REGISTER:
      case SOURCE_AND_REGISTER_FIELD:
        {
          requireOperands(mnem, operands, 2, line);
          Tms9900Assembler.Operand source = operand(operands.get(0));
          if (m == Tms9900Assembler.Mnemonic.XOP && !isRegisterForm(operands.get(1))) {
            // XOP src,n: n is the 0-15 immediate field, not a register.
            return sourceRegister(m, source, parseInt(operands.get(1)));
          }
          int reg = parseRegister(operands.get(1));
          return sourceRegister(m, source, reg);
        }
      case CRU_MULTI_BIT:
        {
          requireOperands(mnem, operands, 2, line);
          Tms9900Assembler.Operand source = operand(operands.get(0));
          int count = parseInt(operands.get(1));
          return cruCount(m, source, count);
        }
      case SHIFT:
        {
          requireOperands(mnem, operands, 2, line);
          int reg = parseRegister(operands.get(0));
          int count = parseInt(operands.get(1));
          return shift(m, reg, count);
        }
      case SINGLE_GENERAL_ADDRESS:
        {
          requireOperands(mnem, operands, 1, line);
          return single(m, operand(operands.get(0)));
        }
      case CONTROL:
        {
          requireOperands(mnem, operands, 0, line);
          return noOperand(m);
        }
      case REGISTER_IMMEDIATE:
        {
          requireOperands(mnem, operands, 2, line);
          int reg = parseRegister(operands.get(0));
          String second = operands.get(1);
          String symbol = null;
          if (second.startsWith("@>")) {
            // @>XXXX as an immediate — the address value itself (e.g. LI R0,@>FF00).
            return registerImmediate(m, reg, parseHex(second.substring(2).trim()));
          }
          if (second.startsWith("@")) {
            String sym = second.substring(1).trim();
            if (sym.isEmpty() || !isValidIdentifier(sym)) {
              throw error("invalid symbol operand '" + second + "'");
            }
            symbol = sym;
          } else if (isValidIdentifier(second) && !isRegisterForm(second)) {
            symbol = second;
          }
          if (symbol != null) {
            if (m != Tms9900Assembler.Mnemonic.LI) {
              throw error(
                  "only LI supports a symbol immediate (got " + mnem + ", '" + second + "')");
            }
            return Asm.li(reg, symbol);
          }
          int value = parseInt(second);
          return registerImmediate(m, reg, value);
        }
      case REGISTER_ONLY:
        {
          requireOperands(mnem, operands, 1, line);
          int reg = parseRegister(operands.get(0));
          return registerOnly(m, reg);
        }
      case IMMEDIATE_ONLY:
        {
          requireOperands(mnem, operands, 1, line);
          int value = parseInt(operands.get(0));
          return immediateOnly(m, value);
        }
      default:
        throw error("unsupported mnemonic format for " + mnem);
    }
  }

  private Tms9900Assembler.Mnemonic lookup(String mnem) {
    if (dialect == Dialect.F18A_GPU) {
      Tms9900Assembler.Mnemonic alias = F18aGpuIsa.alias(mnem);
      if (alias != null) {
        return alias;
      }
      String reason = F18aGpuIsa.rejectionReason(mnem);
      if (reason != null) {
        throw error("'" + mnem + "' is not valid in @gpu bodies: " + reason);
      }
    } else {
      String reason = Tms9900Isa.rejectionReason(mnem);
      if (reason != null) {
        throw error("'" + mnem + "' is not valid in @asm bodies: " + reason);
      }
    }
    Tms9900Assembler.Mnemonic m;
    try {
      m = Tms9900Assembler.Mnemonic.valueOf(mnem);
    } catch (IllegalArgumentException e) {
      if (dialect == Dialect.TMS9900 && F18aGpuIsa.alias(mnem) != null) {
        throw error("'" + mnem + "' is an F18A GPU instruction, valid only in @gpu bodies");
      }
      throw error("unknown mnemonic '" + mnem + "'");
    }
    if (m.isF18aExtension() && dialect == Dialect.TMS9900) {
      throw error("'" + mnem + "' is an F18A GPU instruction, valid only in @gpu bodies");
    }
    return m;
  }

  private void requireOperands(String mnem, List<String> operands, int expected, String line) {
    if (operands.size() != expected) {
      throw error(
          mnem
              + " expects "
              + expected
              + " operand"
              + (expected == 1 ? "" : "s")
              + ", got "
              + operands.size()
              + ": '"
              + line
              + "'");
    }
  }

  /**
   * Parses an operand token. Returns one of the {@link Tms9900Assembler.Operand} variants:
   * RegisterOperand, IndirectOperand, AutoIncrementOperand, SymbolOperand, AbsoluteOperand, or
   * IndexedOperand. Parameter-name aliases resolve to {@code R(1)}..{@code R(N)} via the known
   * parameter list.
   */
  private Tms9900Assembler.Operand operand(String token) {
    if (token.startsWith("*")) {
      String rest = token.substring(1);
      boolean auto = rest.endsWith("+");
      if (auto) rest = rest.substring(0, rest.length() - 1);
      int reg = parseRegister(rest.startsWith("*") ? rest.substring(1) : rest);
      return auto ? Tms9900Assembler.autoIncrement(reg) : Tms9900Assembler.indirect(reg);
    }
    if (token.startsWith("@")) {
      String rest = token.substring(1);
      int paren = rest.indexOf('(');
      if (paren < 0) {
        if (rest.startsWith(">")) {
          // Bare @>XXXX — a literal absolute address (e.g. @>3F01 mailbox access).
          return Tms9900Assembler.absolute(parseHex(rest.substring(1)));
        }
        if (!isValidIdentifier(rest)) {
          throw error("invalid symbol operand '" + token + "'");
        }
        return Tms9900Assembler.symbol(rest);
      }
      int close = rest.indexOf(')', paren);
      if (close < 0 || close != rest.length() - 1) {
        throw error("malformed indexed operand '" + token + "'");
      }
      String addressText = rest.substring(0, paren).trim();
      String regText = rest.substring(paren + 1, close).trim();
      int offset;
      if (addressText.isEmpty() || !addressText.startsWith(">")) {
        throw error("only @>XXXX(Rn) indexed form is supported (got '" + token + "')");
      }
      offset = parseHex(addressText.substring(1));
      int reg = parseRegister(regText);
      return Tms9900Assembler.indexed(offset, reg);
    }
    // Rn — register direct
    if (isRegisterForm(token)) {
      return Tms9900Assembler.register(parseRegister(token));
    }
    // bare identifier — parameter alias?
    for (int i = 0; i < paramNames.size(); i++) {
      String pName = paramNames.get(i);
      if (pName != null && pName.equals(token)) {
        return Tms9900Assembler.register(Math.min(15, REG_RESULT + i));
      }
    }
    throw error("invalid operand '" + token + "'");
  }

  private static boolean isRegisterForm(String token) {
    if (token.length() < 2 || token.charAt(0) != 'R' && token.charAt(0) != 'r') return false;
    for (int i = 1; i < token.length(); i++) {
      if (!Character.isDigit(token.charAt(i))) return false;
    }
    return true;
  }

  private int parseRegister(String token) {
    if (!isRegisterForm(token)) {
      // Allow a declared parameter name to act as a register alias:
      // param `N` (declaration order 0-based) maps to incoming arg register
      // R(1 + N), per the v1 ABI.
      for (int i = 0; i < paramNames.size(); i++) {
        String pName = paramNames.get(i);
        if (pName != null && pName.equals(token)) {
          int reg = Math.min(15, REG_RESULT + i);
          return reg;
        }
      }
      throw error("expected register operand, got '" + token + "'");
    }
    try {
      int reg = Integer.parseInt(token.substring(1));
      if (reg < 0 || reg > 15) {
        throw error("register out of range: R" + reg);
      }
      return reg;
    } catch (NumberFormatException e) {
      throw error("invalid register '" + token + "'");
    }
  }

  private int parseInt(String token) {
    if (token.isEmpty()) throw error("missing integer operand");
    if (token.startsWith(">")) {
      return (short) parseHex(token.substring(1)) & 0xFFFF;
    }
    try {
      return Integer.parseInt(token) & 0xFFFF;
    } catch (NumberFormatException e) {
      throw error("invalid integer '" + token + "'");
    }
  }

  private static int parseHex(String digits) {
    try {
      return Integer.parseInt(digits, 16) & 0xFFFF;
    } catch (NumberFormatException e) {
      throw new CompilerDiagnosticException(null, "@asm: invalid hex literal '>" + digits + "'");
    }
  }

  private static boolean isValidIdentifier(String s) {
    if (s == null || s.isEmpty()) return false;
    if (!Character.isJavaIdentifierStart(s.charAt(0))) return false;
    for (int i = 1; i < s.length(); i++) {
      if (!Character.isJavaIdentifierPart(s.charAt(i))) return false;
    }
    // rule out pure register-looking names ("R5")
    if (isRegisterForm(s)) return false;
    return true;
  }

  private CompilerDiagnosticException error(String message) {
    String where = location == null ? "@asm" : location.describe();
    return new CompilerDiagnosticException(location, where + ":" + lineNo + ": " + message);
  }

  // ---- Encoders (private mirrors of Asm.* factories so we can dispatch
  //      generically by Mnemonic without exposing internal helpers) ----

  private Asm.Statement dual(
      Tms9900Assembler.Mnemonic m, Tms9900Assembler.Operand src, Tms9900Assembler.Operand dst) {
    return switch (m) {
      case A -> Asm.a(src, dst);
      case AB -> Asm.ab(src, dst);
      case S -> Asm.s(src, dst);
      case SB -> Asm.sb(src, dst);
      case C -> Asm.c(src, dst);
      case CB -> Asm.cb(src, dst);
      case MOV -> Asm.mov(src, dst);
      case MOVB -> Asm.movb(src, dst);
      case SOC -> Asm.soc(src, dst);
      case SOCB -> Asm.socb(src, dst);
      case SZC -> Asm.szc(src, dst);
      case SZCB -> Asm.szcb(src, dst);
      default -> throw error(m + " is not a dual-operand instruction");
    };
  }

  private Asm.Statement branch(Tms9900Assembler.Mnemonic m, int labelId) {
    return switch (m) {
      case JMP -> Asm.jmp(labelId);
      case JEQ -> Asm.jeq(labelId);
      case JNE -> Asm.jne(labelId);
      case JLT -> Asm.jlt(labelId);
      case JLE -> Asm.jle(labelId);
      case JGT -> Asm.jgt(labelId);
      case JHE -> Asm.jhe(labelId);
      case JH -> Asm.jh(labelId);
      case JNC -> Asm.jnc(labelId);
      case JNO -> Asm.jno(labelId);
      case JOC -> Asm.joc(labelId);
      case JOP -> Asm.jop(labelId);
      default -> throw error(m + " is not a branch instruction");
    };
  }

  private Asm.Statement cruBit(Tms9900Assembler.Mnemonic m, int bit) {
    return switch (m) {
      case SBO -> Asm.sbo(bit);
      case SBZ -> Asm.sbz(bit);
      case TB -> Asm.tb(bit);
      default -> throw error(m + " is not a CRU bit instruction");
    };
  }

  private Asm.Statement sourceRegister(
      Tms9900Assembler.Mnemonic m, Tms9900Assembler.Operand src, int reg) {
    return switch (m) {
      case COC -> Asm.coc(src, reg);
      case CZC -> Asm.czc(src, reg);
      case XOR -> Asm.xor(src, reg);
      case DIV -> Asm.div(src, reg);
      case MPY -> Asm.mpy(src, reg);
      case XOP -> Asm.xop(src, reg);
      default -> throw error(m + " is not a source/register instruction");
    };
  }

  private Asm.Statement cruCount(
      Tms9900Assembler.Mnemonic m, Tms9900Assembler.Operand src, int count) {
    return switch (m) {
      case LDCR -> Asm.ldcr(src, count);
      case STCR -> Asm.stcr(src, count);
      default -> throw error(m + " is not a CRU multi-bit instruction");
    };
  }

  private Asm.Statement shift(Tms9900Assembler.Mnemonic m, int reg, int count) {
    return switch (m) {
      case SRA -> Asm.sra(reg, count);
      case SRL -> Asm.srl(reg, count);
      case SLA -> Asm.sla(reg, count);
      case SRC -> Asm.src(reg, count);
      case SLC -> Asm.slc(reg, count);
      default -> throw error(m + " is not a shift instruction");
    };
  }

  private Asm.Statement single(Tms9900Assembler.Mnemonic m, Tms9900Assembler.Operand operand) {
    return switch (m) {
      case ABS -> Asm.abs(operand);
      case NEG -> Asm.neg(operand);
      case DEC -> Asm.dec(operand);
      case DECT -> Asm.dect(operand);
      case INC -> Asm.inc(operand);
      case INCT -> Asm.inct(operand);
      case B -> Asm.b(operand);
      case BL -> Asm.bl(operand);
      case BLWP -> Asm.blwp(operand);
      case X -> Asm.x(operand);
      case SWPB -> Asm.swpb(operand);
      case INV -> Asm.inv(operand);
      case CLR -> Asm.clr(operand);
      case SETO -> Asm.seto(operand);
      case CALL -> Asm.call(operand);
      case PUSH -> Asm.push(operand);
      case POP -> Asm.pop(operand);
      default -> throw error(m + " is not a single-operand instruction");
    };
  }

  private Asm.Statement noOperand(Tms9900Assembler.Mnemonic m) {
    return switch (m) {
      case RTWP -> Asm.rtwp();
      case IDLE -> Asm.idle();
      case RSET -> Asm.rset();
      case LREX -> Asm.lrex();
      case RET -> Asm.ret();
      default -> throw error(m + " is not a no-operand instruction");
    };
  }

  private Asm.Statement registerImmediate(Tms9900Assembler.Mnemonic m, int reg, int value) {
    return switch (m) {
      case LI -> Asm.li(reg, value);
      case AI -> Asm.ai(reg, value);
      case CI -> Asm.ci(reg, value);
      case ANDI -> Asm.andi(reg, value);
      case ORI -> Asm.ori(reg, value);
      default -> throw error(m + " is not a register-immediate instruction");
    };
  }

  private Asm.Statement registerOnly(Tms9900Assembler.Mnemonic m, int reg) {
    return switch (m) {
      case STST -> Asm.stst(reg);
      case STWP -> Asm.stwp(reg);
      default -> throw error(m + " is not a register-only instruction");
    };
  }

  private Asm.Statement immediateOnly(Tms9900Assembler.Mnemonic m, int value) {
    return switch (m) {
      case LIMI -> Asm.limi(value);
      case LWPI -> Asm.lwpi(value);
      default -> throw error(m + " is not an immediate-only instruction");
    };
  }

  private static final int REG_RESULT = 1;
}
