package com.jedimatt42.expanse.backend.tms9900;

/**
 * Minimal TMS9900 interpreter for executing compiled test programs.
 *
 * <p>Implements the word-sized subset emitted for integer code. Registers live in a workspace in
 * memory, as on hardware, so every operand is an address. Interrupts, CRU, and byte operations are
 * not modeled; unsupported opcodes fail the test rather than being guessed at.
 */
final class Tms9900Simulator {
  static final int WORKSPACE = 0x8100;
  static final int STACK_TOP = 0x8400;
  static final int HALT = 0x8F00;
  static final int FC_DEREF_DISPATCH = 0x2036;
  private static final int DEREF_ROUTINE = 0x9000;
  private static final int MOV_INDIRECT_R1_TO_R1 = 0xC051;
  private static final int B_R11 = 0x045B;
  private static final int GARBAGE = 0xBEEF;
  private static final int MAX_STEPS = 5_000_000;

  private final Tms9900Module module;
  private final byte[] memory = new byte[0x10000];
  private int pc;
  private boolean logicalGreater;
  private boolean arithmeticGreater;
  private boolean equal;
  private boolean carry;
  private boolean overflow;
  private int steps;

  Tms9900Simulator(Tms9900Module module) {
    this.module = module;
    for (Tms9900Module.BankText bank : module.banks()) {
      System.arraycopy(
          bank.bytes(),
          0,
          memory,
          Tms9900Module.bankBaseAddress(bank.bankId()),
          bank.bytes().length);
    }
    byte[] data = module.dataBytes();
    System.arraycopy(data, 0, memory, Tms9900Module.DATA_BASE_ADDRESS, data.length);
    // Stand-in for the FC handle dereference routine: R1 is the address of a handle slot, and the
    // routine returns the pointer stored in that slot (MOV *R1,R1; B *R11).
    setWord(FC_DEREF_DISPATCH, DEREF_ROUTINE);
    setWord(DEREF_ROUTINE, MOV_INDIRECT_R1_TO_R1);
    setWord(DEREF_ROUTINE + 2, B_R11);
  }

  /**
   * Calls a compiled function with word arguments in R1, R2, ... and returns R1. Registers start
   * with a recognizable garbage value so reads of never-written registers are visible.
   */
  int call(String functionName, int... args) {
    Tms9900Module.NativeFunction function = function(functionName);
    for (int reg = 0; reg < 16; reg++) {
      setRegister(reg, GARBAGE);
    }
    for (int i = 0; i < args.length; i++) {
      setRegister(i + 1, args[i]);
    }
    setRegister(10, STACK_TOP);
    setRegister(11, HALT);
    pc = Tms9900Module.bankBaseAddress(function.bankId()) + function.entryOffset();
    steps = 0;
    while (pc != HALT) {
      if (++steps > MAX_STEPS) {
        throw new AssertionError("simulation of " + functionName + " did not return");
      }
      step();
    }
    return register(1);
  }

  int readGlobal(String name, int index) {
    return word(globalAddress(name) + 2 * index);
  }

  void writeGlobal(String name, int index, int value) {
    setWord(globalAddress(name) + 2 * index, value);
  }

  int globalAddress(String name) {
    for (Tms9900Module.NativeGlobal global : module.globals()) {
      if (global.name().equals(name)) {
        return Tms9900Module.DATA_BASE_ADDRESS + global.storageOffset();
      }
    }
    throw new AssertionError("no global named " + name);
  }

  private Tms9900Module.NativeFunction function(String name) {
    return module.functions().stream()
        .filter(function -> function.name().equals(name))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no function named " + name));
  }

  private void step() {
    int instruction = fetch();
    if (instruction >= 0x4000) {
      formatOne(instruction);
    } else if ((instruction & 0xF000) == 0x1000) {
      jump(instruction);
    } else if ((instruction & 0xE000) == 0x2000) {
      formatNine(instruction);
    } else if ((instruction & 0xFC00) == 0x0400) {
      singleOperand(instruction);
    } else if ((instruction & 0xFC00) == 0x0800) {
      shift(instruction);
    } else if (instruction >= 0x0200 && instruction < 0x0400) {
      immediate(instruction);
    } else {
      throw unsupported(instruction);
    }
  }

  private void formatOne(int instruction) {
    if ((instruction & 0x1000) != 0) {
      throw unsupported(instruction);
    }
    int sourceAddress = resolve((instruction >> 4) & 3, instruction & 0xF);
    int destinationAddress = resolve((instruction >> 10) & 3, (instruction >> 6) & 0xF);
    int source = word(sourceAddress);
    int destination = word(destinationAddress);
    switch (instruction & 0xE000) {
      case 0x4000 -> {
        int result = destination & ~source;
        setWord(destinationAddress, result);
        setResultFlags(result);
      }
      case 0x6000 -> {
        int result = destination - source;
        setWord(destinationAddress, result);
        carry = unsigned(destination) >= unsigned(source);
        overflow = ((destination ^ source) & (destination ^ result) & 0x8000) != 0;
        setResultFlags(result);
      }
      case 0x8000 -> compare(source, destination);
      case 0xA000 -> {
        int result = destination + source;
        setWord(destinationAddress, result);
        carry = unsigned(destination) + unsigned(source) > 0xFFFF;
        overflow = ((destination ^ result) & (source ^ result) & 0x8000) != 0;
        setResultFlags(result);
      }
      case 0xC000 -> {
        setWord(destinationAddress, source);
        setResultFlags(source);
      }
      case 0xE000 -> {
        int result = destination | source;
        setWord(destinationAddress, result);
        setResultFlags(result);
      }
      default -> throw unsupported(instruction);
    }
  }

  private void singleOperand(int instruction) {
    int opcode = instruction & 0xFFC0;
    int address = resolve((instruction >> 4) & 3, instruction & 0xF);
    int value = word(address);
    switch (opcode) {
      case 0x0440 -> pc = address;
      case 0x0680 -> {
        setRegister(11, pc);
        pc = address;
      }
      case 0x04C0 -> setWord(address, 0);
      case 0x0500 -> {
        int result = -value;
        setWord(address, result);
        setResultFlags(result);
      }
      case 0x0540 -> {
        int result = ~value;
        setWord(address, result);
        setResultFlags(result);
      }
      case 0x0580 -> {
        int result = value + 1;
        setWord(address, result);
        carry = unsigned(value) + 1 > 0xFFFF;
        setResultFlags(result);
      }
      case 0x05C0 -> {
        int result = value + 2;
        setWord(address, result);
        carry = unsigned(value) + 2 > 0xFFFF;
        setResultFlags(result);
      }
      case 0x0600 -> {
        int result = value - 1;
        setWord(address, result);
        carry = unsigned(value) >= 1;
        setResultFlags(result);
      }
      case 0x0640 -> {
        int result = value - 2;
        setWord(address, result);
        carry = unsigned(value) >= 2;
        setResultFlags(result);
      }
      case 0x06C0 -> setWord(address, ((value & 0xFF) << 8) | ((value >> 8) & 0xFF));
      case 0x0700 -> setWord(address, 0xFFFF);
      case 0x0740 -> {
        int result = (short) value < 0 ? -value : value;
        setWord(address, result);
        setResultFlags(result);
      }
      default -> throw unsupported(instruction);
    }
  }

  private void shift(int instruction) {
    int opcode = instruction & 0xFF00;
    int count = (instruction >> 4) & 0xF;
    int reg = instruction & 0xF;
    if (count == 0) {
      count = register(0) & 0xF;
    }
    if (count == 0) {
      count = 16;
    }
    int value = register(reg) & 0xFFFF;
    int result =
        switch (opcode) {
          case 0x0800 -> (short) value >> count;
          case 0x0900 -> value >>> count;
          case 0x0A00 -> value << count;
          case 0x0B00 -> (value >>> count) | (value << (16 - count));
          default -> throw unsupported(instruction);
        };
    result &= 0xFFFF;
    setRegister(reg, result);
    int lastBitOut = opcode == 0x0A00 ? 16 - count : count - 1;
    carry = ((value >> lastBitOut) & 1) != 0;
    setResultFlags(result);
  }

  private void immediate(int instruction) {
    int opcode = instruction & 0xFFE0;
    int reg = instruction & 0xF;
    switch (opcode) {
      case 0x02A0 -> setRegister(reg, WORKSPACE);
      case 0x02C0 -> setRegister(reg, status());
      case 0x0300 -> fetch();
      case 0x0200, 0x0220, 0x0240, 0x0260, 0x0280 -> {
        int immediate = fetch();
        int value = register(reg);
        switch (opcode) {
          case 0x0200 -> {
            setRegister(reg, immediate);
            setResultFlags(immediate);
          }
          case 0x0220 -> {
            int result = value + immediate;
            setRegister(reg, result);
            carry = unsigned(value) + unsigned(immediate) > 0xFFFF;
            overflow = ((value ^ result) & (immediate ^ result) & 0x8000) != 0;
            setResultFlags(result);
          }
          case 0x0240 -> {
            int result = value & immediate;
            setRegister(reg, result);
            setResultFlags(result);
          }
          case 0x0260 -> {
            int result = value | immediate;
            setRegister(reg, result);
            setResultFlags(result);
          }
          case 0x0280 -> compare(value, immediate);
          default -> throw unsupported(instruction);
        }
      }
      default -> throw unsupported(instruction);
    }
  }

  private void jump(int instruction) {
    int displacement = (byte) instruction;
    boolean taken =
        switch (instruction & 0xFF00) {
          case 0x1000 -> true;
          case 0x1100 -> !arithmeticGreater && !equal;
          case 0x1200 -> !logicalGreater || equal;
          case 0x1300 -> equal;
          case 0x1400 -> logicalGreater || equal;
          case 0x1500 -> arithmeticGreater;
          case 0x1600 -> !equal;
          case 0x1700 -> !carry;
          case 0x1800 -> carry;
          case 0x1900 -> !overflow;
          case 0x1A00 -> !logicalGreater && !equal;
          case 0x1B00 -> logicalGreater && !equal;
          default -> throw unsupported(instruction);
        };
    if (taken) {
      pc = (pc + 2 * displacement) & 0xFFFF;
    }
  }

  private void formatNine(int instruction) {
    int reg = (instruction >> 6) & 0xF;
    int source = word(resolve((instruction >> 4) & 3, instruction & 0xF));
    switch (instruction & 0xFC00) {
      case 0x2800 -> {
        int result = register(reg) ^ source;
        setRegister(reg, result);
        setResultFlags(result);
      }
      case 0x3800 -> {
        // Unsigned 16x16 multiply: the 32-bit product is written to the pair Rd:Rd+1.
        int product = unsigned(register(reg)) * unsigned(source);
        setRegister(reg, product >>> 16);
        setRegister(reg + 1, product);
      }
      default -> throw unsupported(instruction);
    }
  }

  private int resolve(int mode, int reg) {
    return switch (mode) {
      case 0 -> WORKSPACE + 2 * reg;
      case 1 -> word(WORKSPACE + 2 * reg);
      case 2 -> {
        int address = fetch();
        if (reg != 0) {
          address += register(reg);
        }
        yield address & 0xFFFF;
      }
      default -> {
        int address = register(reg);
        setRegister(reg, address + 2);
        yield address;
      }
    };
  }

  private void compare(int source, int destination) {
    logicalGreater = unsigned(source) > unsigned(destination);
    arithmeticGreater = (short) source > (short) destination;
    equal = (source & 0xFFFF) == (destination & 0xFFFF);
  }

  private void setResultFlags(int value) {
    value &= 0xFFFF;
    logicalGreater = value != 0;
    arithmeticGreater = (short) value > 0;
    equal = value == 0;
  }

  private int status() {
    int status = 0;
    if (logicalGreater) status |= 0x8000;
    if (arithmeticGreater) status |= 0x4000;
    if (equal) status |= 0x2000;
    if (carry) status |= 0x1000;
    if (overflow) status |= 0x0800;
    return status;
  }

  private int fetch() {
    int value = word(pc);
    pc = (pc + 2) & 0xFFFF;
    return value;
  }

  private int register(int reg) {
    return word(WORKSPACE + 2 * reg);
  }

  private void setRegister(int reg, int value) {
    setWord(WORKSPACE + 2 * reg, value);
  }

  private int word(int address) {
    int a = address & 0xFFFE;
    return ((memory[a] & 0xFF) << 8) | (memory[a + 1] & 0xFF);
  }

  private void setWord(int address, int value) {
    int a = address & 0xFFFE;
    memory[a] = (byte) (value >> 8);
    memory[a + 1] = (byte) value;
  }

  private static int unsigned(int value) {
    return value & 0xFFFF;
  }

  private AssertionError unsupported(int instruction) {
    return new AssertionError(
        String.format(
            "unsupported TMS9900 instruction >%04X at >%04X",
            instruction & 0xFFFF, (pc - 2) & 0xFFFF));
  }
}
