package com.jedimatt42.expanse.backend.tms9900;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class Tms9900ModuleDumper {
    public String dump(Tms9900Module module) {
        StringBuilder out = new StringBuilder();
        out.append("module entryOffset=")
            .append(String.format("0x%04X", module.entryOffset()))
            .append(" samsPageCount=")
            .append(module.samsPageCount())
            .append('\n');

        out.append("banks\n");
        if (module.banks().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (int i = 0; i < module.banks().size(); i++) {
                Tms9900Module.BankText bank = module.banks().get(i);
                int baseAddr = module.bankBaseAddress(bank.bankId());
                out.append("  bank")
                    .append(bank.bankId())
                    .append(" size=")
                    .append(bank.bytes().length)
                    .append(" base=")
                    .append(String.format("0x%04X", baseAddr))
                    .append('\n');
            }
        }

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
                    .append(literal.isCodePage() ? " bank=" + literal.codePageBankId() + " (code)" : " (data)")
                    .append(' ')
                    .append(literal.lexeme())
                    .append('\n');
            }
        }

        out.append("data symbols\n");
        if (module.trampolineData().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (Tms9900Module.TrampolineDataEntry entry : module.trampolineData()) {
                out.append("  ")
                    .append(entry.name())
                    .append(" address=")
                    .append(String.format("0x%04X", entry.address()))
                    .append(" target_bank=")
                    .append(entry.targetBank())
                    .append(" return_bank=")
                    .append(entry.returnBank())
                    .append(" func_addr=")
                    .append(String.format("0x%04X", entry.funcAddr()))
                    .append('\n');
            }
        }

        out.append("functions\n");
        if (module.functions().isEmpty()) {
            out.append("  (none)\n");
        } else {
            for (Tms9900Module.NativeFunction function : module.functions()) {
                int baseAddr = module.bankBaseAddress(function.bankId());
                out.append("  ")
                    .append(function.name())
                    .append(" params=")
                    .append(function.parameterCount())
                    .append(" locals=")
                    .append(function.localCount())
                    .append(" bank=")
                    .append(function.bankId())
                    .append(" entry=")
                    .append(String.format("0x%04X", baseAddr + function.entryOffset()))
                    .append('\n');
                List<Map.Entry<Integer, String>> sortedLabels = new ArrayList<>(function.labels().entrySet());
                sortedLabels.sort(Comparator.comparingInt(Map.Entry::getKey));
                int labelIdx = 0;
                for (Tms9900Module.NativeInstruction instruction : function.instructions()) {
                    while (labelIdx < sortedLabels.size() && sortedLabels.get(labelIdx).getKey() <= instruction.offset()) {
                        out.append("                    ")
                            .append(sortedLabels.get(labelIdx).getValue())
                            .append(":\n");
                        labelIdx++;
                    }
                    String wordsStr = instruction.words().stream()
                        .map(word -> String.format("%04X", word))
                        .collect(Collectors.joining(" "));
                    out.append("    ")
                        .append(String.format("%04X", baseAddr + function.entryOffset() + instruction.offset()))
                        .append(": ")
                        .append(String.format("%-14s", wordsStr))
                        .append("  ")
                        .append(String.format("%-5s", instruction.mnemonic()));
                    if (!instruction.operands().isEmpty()) {
                        out.append(String.join(", ", instruction.operands()));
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
