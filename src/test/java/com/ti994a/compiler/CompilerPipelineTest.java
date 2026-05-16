package com.ti994a.compiler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CompilerPipelineTest {
    @Test
    void compilesHelloWorldThroughToTifilesAndRawImage() {
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "hello.tc",
            "extern void fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\\n\"); return 0; }",
            "HELLO"
        );

        assertTrue(artifacts.nativeModule().functions().size() >= 2);
        assertEquals(1, artifacts.nativeModule().imports().size());
        assertEquals("fc_tputs", artifacts.nativeModule().imports().get(0).name());
        assertEquals(0xFCFC, ((artifacts.executableImage().bytes()[0] & 0xFF) << 8) | (artifacts.executableImage().bytes()[1] & 0xFF));
        assertEquals(0x07, artifacts.tifilesProgram()[0] & 0xFF);
        assertEquals("TIFILES", new String(artifacts.tifilesProgram(), 1, 7, StandardCharsets.US_ASCII));
        assertTrue(artifacts.tifilesProgram().length > artifacts.executableImage().bytes().length);
    }

    @Test
    void compilesArraysGlobalsAndExtendedArithmetic() {
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "phase3.tc",
            "int numbers[3] = {1, 2, 3}; char message[6] = \"hello\"; int main(char* args) { int values[2]; values[0] = numbers[1] * 3; return (values[0] / 2) % 5; }",
            "PHASE3"
        );

        assertTrue(artifacts.nativeModule().globals().size() >= 2);
        assertTrue(artifacts.nativeModule().functions().stream().anyMatch(function -> function.name().equals("main")));
        assertTrue(artifacts.nativeModule().functions().stream().flatMap(function -> function.instructions().stream()).anyMatch(instruction -> instruction.mnemonic().equals("MPY")));
        assertTrue(artifacts.nativeModule().functions().stream().flatMap(function -> function.instructions().stream()).anyMatch(instruction -> instruction.mnemonic().equals("DIV")));
    }

    @Test
    void forcedBankAssignmentCreatesCrossBankTrampolineStubs() {
        String source = ""
            + "extern void fc_tputs(char* msg);\n"
            + "void helper(char* args) { fc_tputs(\"from helper\"); }\n"
            + "int main(char* args) { fc_tputs(\"from main\"); helper(\"\"); return 0; }\n";

        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "crossbank.tc",
            source,
            "CROSSBNK",
            Map.of("helper", 1)
        );

        var module = artifacts.nativeModule();
        assertEquals(4, module.samsPageCount(), "2 banks = 4 SAMS pages");

        long mainInBank0 = module.functions().stream()
            .filter(f -> f.name().equals("main") || f.name().equals("fc_main"))
            .filter(f -> f.bankId() == 0)
            .count();
        long helperInBank1 = module.functions().stream()
            .filter(f -> f.name().equals("helper"))
            .filter(f -> f.bankId() == 1)
            .count();
        assertEquals(2, mainInBank0, "main and fc_main in bank 0");
        assertEquals(1, helperInBank1, "helper in bank 1");

        long stubCount = module.functions().stream()
            .filter(f -> f.name().startsWith("$$stub"))
            .count();
        assertEquals(1, stubCount, "one trampoline stub for cross-bank call from bank 0 to helper in bank 1");

        long trampDataSize = 3 * 2;
        assertTrue(module.dataBytes().length >= trampDataSize, "data section has room for trampoline data");

        assertEquals(2, module.banks().size(), "two banks in output");
        assertEquals(0, module.banks().get(0).bankId());
        assertEquals(1, module.banks().get(1).bankId());

        // Validate trampoline data content:
        // after literals ("from helper\0"=12 + "from main\0"=10 + "\0"=1 = 23 bytes),
        // the 3-word entry for (caller=0, target=helper) starts at offset 23
        byte[] data = module.dataBytes();
        int trampOff = 23;
        assertEquals(0x00, data[trampOff] & 0xFF, "target bank MSB");
        assertEquals(0x01, data[trampOff + 1] & 0xFF, "target bank LSB");
        assertEquals(0x00, data[trampOff + 2] & 0xFF, "return bank MSB");
        assertEquals(0x00, data[trampOff + 3] & 0xFF, "return bank LSB");
        // helper address = bank1Base(0xA000) + entryOffset(0) = 0xA000
        assertEquals(0xA0, data[trampOff + 4] & 0xFF, "func addr MSB");
        assertEquals(0x00, data[trampOff + 5] & 0xFF, "func addr LSB");
    }

    @Test
    void forcedBankToZeroWithEntryWrapperInZero() {
        String source = ""
            + "extern void fc_tputs(char* msg);\n"
            + "int main(char* args) { fc_tputs(\"hi\"); return 0; }\n";

        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "singlebank.tc",
            source,
            "SINGLE",
            Map.of("main", 0)
        );

        var module = artifacts.nativeModule();
        assertEquals(2, module.samsPageCount(), "1 bank = 2 SAMS pages");
        assertEquals(1, module.functions().stream()
            .filter(f -> f.name().equals("main") && f.bankId() == 0)
            .count(), "main forced to bank 0");
        assertEquals(1, module.functions().stream()
            .filter(f -> f.name().equals("fc_main") && f.bankId() == 0)
            .count(), "fc_main in bank 0");
    }

    @Test
    void unknownFunctionBankForceThrows() {
        String source = "int main(char* args) { return 0; }";
        boolean threw = false;
        try {
            new CompilerPipeline().compile(
                "unknown.tc",
                source,
                "UNKNOWN",
                Map.of("nonexistent", 1)
            );
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        assertTrue(threw, "forcing unknown function should throw");
    }
}
