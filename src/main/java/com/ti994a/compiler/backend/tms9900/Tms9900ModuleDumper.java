package com.ti994a.compiler.backend.tms9900;

import java.util.stream.Collectors;

public final class Tms9900ModuleDumper {
    public String dump(Tms9900Module module) {
        StringBuilder out = new StringBuilder();
        out.append("module entryOffset=")
            .append(String.format("0x%04X", module.entryOffset()))
            .append(" textBytes=")
            .append(module.textBytes().length)
            .append(" dataBytes=")
            .append(module.dataBytes().length)
            .append('\n');

        out.append("imports\n");
        if (module.imports().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (int i = 0; i < module.imports().size(); i++) {
                Tms9900Module.NativeImport importEntry = module.imports().get(i);
                out.append("  [")
                    .append(i)
                    .append("] ")
                    .append(importEntry.name())
                    .append(" ordinal=")
                    .append(importEntry.ordinal())
                    .append(" params=")
                    .append(importEntry.parameterCount())
                    .append('\n');
            }
        }

        out.append("globals\n");
        if (module.globals().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (Tms9900Module.NativeGlobal global : module.globals()) {
                out.append("  ")
                    .append(global.name())
                    .append(" offset=")
                    .append(String.format("0x%04X", global.storageOffset()))
                    .append(" size=")
                    .append(global.storageSize())
                    .append(global.external() ? " external" : "")
                    .append('\n');
            }
        }

        out.append("literals\n");
        if (module.stringLiterals().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (int i = 0; i < module.stringLiterals().size(); i++) {
                Tms9900Module.StringLiteral literal = module.stringLiterals().get(i);
                out.append("  [")
                    .append(i)
                    .append("] offset=")
                    .append(String.format("0x%04X", literal.offset()))
                    .append(' ')
                    .append(literal.lexeme())
                    .append('\n');
            }
        }

        out.append("functions\n");
        if (module.functions().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (Tms9900Module.NativeFunction function : module.functions()) {
                out.append("  ")
                    .append(function.name())
                    .append(" params=")
                    .append(function.parameterCount())
                    .append(" locals=")
                    .append(function.localCount())
                    .append(" entry=")
                    .append(String.format("0x%04X", function.entryOffset()))
                    .append('\n');
                for (Tms9900Module.NativeInstruction instruction : function.instructions()) {
                    out.append("    ")
                        .append(String.format("%04X", 0xA008 + function.entryOffset() + instruction.offset()))
                        .append(": ")
                        .append(instruction.words().stream().map(word -> String.format("%04X", word)).collect(Collectors.joining(" ")))
                        .append("  ")
                        .append(instruction.mnemonic());
                    if (!instruction.operands().isEmpty()) {
                        out.append(' ').append(String.join(", ", instruction.operands()));
                    }
                    if (instruction.comment() != null && !instruction.comment().isEmpty()) {
                        out.append(" ; ").append(instruction.comment());
                    }
                    out.append('\n');
                }
            }
        }

        return out.toString();
    }
}
