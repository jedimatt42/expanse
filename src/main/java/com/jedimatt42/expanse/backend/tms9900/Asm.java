package com.jedimatt42.expanse.backend.tms9900;

import java.util.List;

public final class Asm {
  private static final Tms9900Assembler ASSEMBLER = new Tms9900Assembler();

  private Asm() {}

  public static Statement a(Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.A, source, destination);
  }

  public static Statement ab(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.AB, source, destination);
  }

  public static Statement s(Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.S, source, destination);
  }

  public static Statement sb(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.SB, source, destination);
  }

  public static Statement c(Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.C, source, destination);
  }

  public static Statement cb(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.CB, source, destination);
  }

  public static Statement mov(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    if (source instanceof Tms9900Assembler.RegisterOperand srcReg
        && destination instanceof Tms9900Assembler.RegisterOperand dstReg
        && srcReg.register() == dstReg.register()) {
      return empty();
    }
    return dual(Tms9900Assembler.Mnemonic.MOV, source, destination);
  }

  public static Statement empty() {
    return new Statement(
        "NOP", List.of(), new Tms9900Assembler.EncodedInstruction(List.of(), List.of()));
  }

  public static Statement movb(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.MOVB, source, destination);
  }

  public static Statement soc(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.SOC, source, destination);
  }

  public static Statement socb(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.SOCB, source, destination);
  }

  public static Statement szc(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.SZC, source, destination);
  }

  public static Statement szcb(
      Tms9900Assembler.Operand source, Tms9900Assembler.Operand destination) {
    return dual(Tms9900Assembler.Mnemonic.SZCB, source, destination);
  }

  public static Statement jeq(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JEQ, labelId);
  }

  public static Statement jgt(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JGT, labelId);
  }

  public static Statement jhe(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JHE, labelId);
  }

  public static Statement jh(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JH, labelId);
  }

  public static Statement jl(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JL, labelId);
  }

  public static Statement jle(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JLE, labelId);
  }

  public static Statement jlt(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JLT, labelId);
  }

  public static Statement jmp(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JMP, labelId);
  }

  public static Statement jnc(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JNC, labelId);
  }

  public static Statement jne(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JNE, labelId);
  }

  public static Statement jno(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JNO, labelId);
  }

  public static Statement jop(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JOP, labelId);
  }

  public static Statement joc(int labelId) {
    return branch(Tms9900Assembler.Mnemonic.JOC, labelId);
  }

  public static Statement sbo(int bitOffset) {
    return cruBit(Tms9900Assembler.Mnemonic.SBO, bitOffset);
  }

  public static Statement sbz(int bitOffset) {
    return cruBit(Tms9900Assembler.Mnemonic.SBZ, bitOffset);
  }

  public static Statement tb(int bitOffset) {
    return cruBit(Tms9900Assembler.Mnemonic.TB, bitOffset);
  }

  public static Statement coc(Tms9900Assembler.Operand source, int register) {
    return sourceRegister(Tms9900Assembler.Mnemonic.COC, source, register);
  }

  public static Statement czc(Tms9900Assembler.Operand source, int register) {
    return sourceRegister(Tms9900Assembler.Mnemonic.CZC, source, register);
  }

  public static Statement xor(Tms9900Assembler.Operand source, int register) {
    return sourceRegister(Tms9900Assembler.Mnemonic.XOR, source, register);
  }

  public static Statement ldcr(Tms9900Assembler.Operand source, int count) {
    return cruCount(Tms9900Assembler.Mnemonic.LDCR, source, count);
  }

  public static Statement stcr(Tms9900Assembler.Operand source, int count) {
    return cruCount(Tms9900Assembler.Mnemonic.STCR, source, count);
  }

  public static Statement sra(int register, int count) {
    return shift(Tms9900Assembler.Mnemonic.SRA, register, count);
  }

  public static Statement srl(int register, int count) {
    return shift(Tms9900Assembler.Mnemonic.SRL, register, count);
  }

  public static Statement sla(int register, int count) {
    return shift(Tms9900Assembler.Mnemonic.SLA, register, count);
  }

  /** F18A GPU shift-left-circular (not a TMS9900 instruction). */
  public static Statement slc(int register, int count) {
    return shift(Tms9900Assembler.Mnemonic.SLC, register, count);
  }

  public static Statement src(int register, int count) {
    return shift(Tms9900Assembler.Mnemonic.SRC, register, count);
  }

  public static Statement abs(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.ABS, operand);
  }

  public static Statement dec(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.DEC, operand);
  }

  public static Statement dect(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.DECT, operand);
  }

  public static Statement inc(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.INC, operand);
  }

  public static Statement inct(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.INCT, operand);
  }

  public static Statement neg(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.NEG, operand);
  }

  public static Statement b(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.B, operand);
  }

  /** F18A GPU call: pushes the PC on the R15 stack, then branches. */
  public static Statement call(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.CALL, operand);
  }

  /** F18A GPU push of a word onto the R15 stack. */
  public static Statement push(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.PUSH, operand);
  }

  /** F18A GPU pop of a word from the R15 stack. */
  public static Statement pop(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.POP, operand);
  }

  public static Statement bl(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.BL, operand);
  }

  public static Statement blwp(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.BLWP, operand);
  }

  public static Statement x(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.X, operand);
  }

  public static Statement swpb(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.SWPB, operand);
  }

  public static Statement inv(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.INV, operand);
  }

  public static Statement clr(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.CLR, operand);
  }

  public static Statement seto(Tms9900Assembler.Operand operand) {
    return single(Tms9900Assembler.Mnemonic.SETO, operand);
  }

  public static Statement rtwp() {
    return noOperand(Tms9900Assembler.Mnemonic.RTWP);
  }

  /** F18A GPU return: pops the PC from the R15 stack. */
  public static Statement ret() {
    return noOperand(Tms9900Assembler.Mnemonic.RET);
  }

  public static Statement idle() {
    return noOperand(Tms9900Assembler.Mnemonic.IDLE);
  }

  public static Statement rset() {
    return noOperand(Tms9900Assembler.Mnemonic.RSET);
  }

  public static Statement lrex() {
    return noOperand(Tms9900Assembler.Mnemonic.LREX);
  }

  public static Statement ai(int register, int value) {
    int v = value & 0xFFFF;
    if (v == 0xFFFE) {
      return dect(Tms9900Assembler.register(register));
    }
    if (v == 0x0001) {
      return inc(Tms9900Assembler.register(register));
    }
    if (v == 0xFFFF) {
      return dec(Tms9900Assembler.register(register));
    }
    if (v == 0x0002) {
      return inct(Tms9900Assembler.register(register));
    }
    return registerImmediate(Tms9900Assembler.Mnemonic.AI, register, value, null);
  }

  public static Statement ci(int register, int value) {
    return registerImmediate(Tms9900Assembler.Mnemonic.CI, register, value, null);
  }

  public static Statement li(int register, int value) {
    if (value == 0) {
      return clr(Tms9900Assembler.register(register));
    }
    return registerImmediate(Tms9900Assembler.Mnemonic.LI, register, value, null);
  }

  public static Statement li(int register, String symbol) {
    return registerImmediate(Tms9900Assembler.Mnemonic.LI, register, 0, symbol);
  }

  public static Statement andi(int register, int value) {
    return registerImmediate(Tms9900Assembler.Mnemonic.ANDI, register, value, null);
  }

  public static Statement ori(int register, int value) {
    return registerImmediate(Tms9900Assembler.Mnemonic.ORI, register, value, null);
  }

  public static Statement stst(int register) {
    return registerOnly(Tms9900Assembler.Mnemonic.STST, register);
  }

  public static Statement stwp(int register) {
    return registerOnly(Tms9900Assembler.Mnemonic.STWP, register);
  }

  public static Statement limi(int value) {
    return immediateOnly(Tms9900Assembler.Mnemonic.LIMI, value, null);
  }

  public static Statement lwpi(int value) {
    return immediateOnly(Tms9900Assembler.Mnemonic.LWPI, value, null);
  }

  public static Statement div(Tms9900Assembler.Operand source, int register) {
    return sourceRegister(Tms9900Assembler.Mnemonic.DIV, source, register);
  }

  public static Statement mpy(Tms9900Assembler.Operand source, int register) {
    return sourceRegister(Tms9900Assembler.Mnemonic.MPY, source, register);
  }

  public static Statement xop(Tms9900Assembler.Operand source, int register) {
    return sourceRegister(Tms9900Assembler.Mnemonic.XOP, source, register);
  }

  public static Tms9900Assembler.RegisterOperand r(int register) {
    return Tms9900Assembler.register(register);
  }

  public static Tms9900Assembler.IndirectOperand ind(int register) {
    return Tms9900Assembler.indirect(register);
  }

  public static Tms9900Assembler.AutoIncrementOperand auto(int register) {
    return Tms9900Assembler.autoIncrement(register);
  }

  public static Tms9900Assembler.SymbolOperand sym(String symbol) {
    return Tms9900Assembler.symbol(symbol);
  }

  public static Tms9900Assembler.AbsoluteOperand absAddr(int address) {
    return Tms9900Assembler.absolute(address);
  }

  public static Tms9900Assembler.IndexedOperand idx(int offset, int register) {
    return Tms9900Assembler.indexed(offset, register);
  }

  private static Statement dual(
      Tms9900Assembler.Mnemonic mnemonic,
      Tms9900Assembler.Operand source,
      Tms9900Assembler.Operand destination) {
    source = optimizeOperand(source);
    destination = optimizeOperand(destination);
    return new Statement(
        mnemonic.name(),
        List.of(source.render(), destination.render()),
        ASSEMBLER.encodeGeneralAddressPair(mnemonic, source, destination));
  }

  private static Statement single(
      Tms9900Assembler.Mnemonic mnemonic, Tms9900Assembler.Operand operand) {
    operand = optimizeOperand(operand);
    return new Statement(
        mnemonic.name(),
        List.of(operand.render()),
        ASSEMBLER.encodeSingleGeneralAddress(mnemonic, operand));
  }

  private static Statement branch(Tms9900Assembler.Mnemonic mnemonic, int labelId) {
    return new Statement(
        mnemonic.name(), List.of("L" + labelId), ASSEMBLER.encodeBranch(mnemonic, labelId));
  }

  private static Statement cruBit(Tms9900Assembler.Mnemonic mnemonic, int bitOffset) {
    return new Statement(
        mnemonic.name(),
        List.of(Integer.toString(bitOffset)),
        ASSEMBLER.encodeCruBit(mnemonic, bitOffset));
  }

  private static Statement sourceRegister(
      Tms9900Assembler.Mnemonic mnemonic, Tms9900Assembler.Operand source, int register) {
    source = optimizeOperand(source);
    return new Statement(
        mnemonic.name(),
        List.of(source.render(), "R" + register),
        ASSEMBLER.encodeSourceRegister(mnemonic, source, register));
  }

  private static Statement cruCount(
      Tms9900Assembler.Mnemonic mnemonic, Tms9900Assembler.Operand source, int count) {
    source = optimizeOperand(source);
    return new Statement(
        mnemonic.name(),
        List.of(source.render(), Integer.toString(count)),
        ASSEMBLER.encodeCruCount(mnemonic, source, count));
  }

  private static Statement shift(Tms9900Assembler.Mnemonic mnemonic, int register, int count) {
    return new Statement(
        mnemonic.name(),
        List.of("R" + register, Integer.toString(count)),
        ASSEMBLER.encodeShift(mnemonic, register, count));
  }

  private static Tms9900Assembler.Operand optimizeOperand(Tms9900Assembler.Operand operand) {
    if (operand instanceof Tms9900Assembler.IndexedOperand idx && idx.offset() == 0) {
      return Tms9900Assembler.indirect(idx.register());
    }
    return operand;
  }

  private static Statement registerImmediate(
      Tms9900Assembler.Mnemonic mnemonic, int register, int value, String symbol) {
    return new Statement(
        mnemonic.name(),
        List.of("R" + register, symbol == null ? String.format(">%04X", value & 0xFFFF) : symbol),
        ASSEMBLER.encodeRegisterImmediate(mnemonic, register, value, symbol));
  }

  private static Statement registerOnly(Tms9900Assembler.Mnemonic mnemonic, int register) {
    return new Statement(
        mnemonic.name(), List.of("R" + register), ASSEMBLER.encodeRegister(mnemonic, register));
  }

  private static Statement immediateOnly(
      Tms9900Assembler.Mnemonic mnemonic, int value, String symbol) {
    return new Statement(
        mnemonic.name(),
        List.of(symbol == null ? String.format(">%04X", value & 0xFFFF) : symbol),
        ASSEMBLER.encodeImmediate(mnemonic, value, symbol));
  }

  private static Statement noOperand(Tms9900Assembler.Mnemonic mnemonic) {
    return new Statement(mnemonic.name(), List.of(), ASSEMBLER.encodeNoOperand(mnemonic));
  }

  public record Statement(
      String mnemonic, List<String> operands, Tms9900Assembler.EncodedInstruction encoded) {
    public Statement {
      operands = List.copyOf(operands);
    }
  }
}
