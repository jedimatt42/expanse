package com.jedimatt42.expanse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CompilerPipelineTest {
    @Test
    void compilesHelloWorldThroughToTifilesAndRawImage() {
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "hello.xfc",
            "int main(char* args) { term_puts(\"hi\\n\"); return 0; }",
            "HELLO"
        );

        assertTrue(artifacts.nativeModule().functions().size() >= 1);
        assertEquals(1, artifacts.nativeModule().imports().size());
        assertEquals("term_puts", artifacts.nativeModule().imports().get(0).name());
        assertEquals(0xFCFC, ((artifacts.executableImage().bytes()[0] & 0xFF) << 8) | (artifacts.executableImage().bytes()[1] & 0xFF));
        assertEquals(0x07, artifacts.tifilesProgram()[0] & 0xFF);
        assertEquals("TIFILES", new String(artifacts.tifilesProgram(), 1, 7, StandardCharsets.US_ASCII));
        assertTrue(artifacts.tifilesProgram().length > artifacts.executableImage().bytes().length);
    }

    @Test
    void compilesArraysGlobalsAndExtendedArithmetic() {
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "phase3.xfc",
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
            + "void helper(char* args) { term_puts(\"from helper\"); }\n"
            + "int main(char* args) { term_puts(\"from main\"); helper(\"\"); return 0; }\n";

        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "crossbank.xfc",
            source,
            "CROSSBNK",
            Map.of("helper", 1)
        );

        var module = artifacts.nativeModule();
        assertEquals(4, module.samsPageCount(), "2 banks = 4 SAMS pages");

        long mainInBank0 = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .filter(f -> f.bankId() == 0)
            .count();
        long helperInBank1 = module.functions().stream()
            .filter(f -> f.name().equals("helper"))
            .filter(f -> f.bankId() == 1)
            .count();
        assertEquals(1, mainInBank0, "main in bank 0");
        assertEquals(1, helperInBank1, "helper in bank 1");

        long stubCount = module.functions().stream()
            .filter(f -> f.name().startsWith("$$stub"))
            .count();
        assertEquals(1, stubCount, "one trampoline stub for cross-bank call from bank 0 to helper in bank 1");

        assertEquals(2, module.banks().size(), "two banks in output");
        assertEquals(0, module.banks().get(0).bankId());
        assertEquals(1, module.banks().get(1).bankId());

        // Trampoline data is packed into the caller's code bank (bank 0), not in dataBytes
        assertEquals(1, module.trampolineData().size());
        var trampEntry = module.trampolineData().get(0);
        assertEquals("$$td_b0_helper", trampEntry.name());
        assertTrue(trampEntry.address() >= 0xA008, "address in bank 0 code range");
        assertTrue(trampEntry.address() < 0xC000, "address not in data section");
        assertEquals(1, trampEntry.targetBank());
        assertEquals(0, trampEntry.returnBank());
        // helper address = bank1Base(0xA000) + entryOffset(0) = 0xA000
        assertEquals(0xA000, trampEntry.funcAddr());

        // Verify raw bytes in bank 0 at the expected offset
        byte[] bank0 = module.banks().get(0).bytes();
        int trampDataOffset = trampEntry.address() - 0xA008;
        assertEquals(0x00, bank0[trampDataOffset] & 0xFF, "target bank MSB");
        assertEquals(0x01, bank0[trampDataOffset + 1] & 0xFF, "target bank LSB");
        assertEquals(0x00, bank0[trampDataOffset + 2] & 0xFF, "return bank MSB");
        assertEquals(0x00, bank0[trampDataOffset + 3] & 0xFF, "return bank LSB");
        assertEquals(0xA0, bank0[trampDataOffset + 4] & 0xFF, "func addr MSB");
        assertEquals(0x00, bank0[trampDataOffset + 5] & 0xFF, "func addr LSB");
    }

    @Test
    void forcedBankToZeroWithEntryWrapperInZero() {
        String source = ""
            + "int main(char* args) { term_puts(\"hi\"); return 0; }\n";

        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "singlebank.xfc",
            source,
            "SINGLE",
            Map.of("main", 0)
        );

        var module = artifacts.nativeModule();
        assertEquals(2, module.samsPageCount(), "1 bank = 2 SAMS pages");
        assertEquals(1, module.functions().stream()
            .filter(f -> f.name().equals("main") && f.bankId() == 0)
            .count(), "main forced to bank 0");
        // fc_main wrapper no longer exists
    }

    @Test
    void compilesLangtestExample() throws IOException {
        String source = Files.readString(Path.of("examples/langtest.xfc"));
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "langtest.xfc",
            source,
            "LANGTEST"
        );

        var module = artifacts.nativeModule();
        assertTrue(module.functions().size() >= 4, "langtest should have main, check_eq, check_true, print_summary");
        assertTrue(module.functions().stream().anyMatch(f -> f.name().equals("main")));
        // Verify FC header magic
        byte[] image = artifacts.executableImage().bytes();
        assertEquals(0xFCFC, wordAt(image, 0), "FC magic");
    }

    @Test
    void largeDataProducesMultipleDataPagesAndPageSwitchStubs() {
        // 2x 4096 ints = 16384 bytes (4 pages), then a target on page 4
        String source = "int pad1[" + 4096 + "]; int pad2[" + 4096 + "]; "
            + "int target; int main() { return target; }";
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "largedata.xfc",
            source,
            "LARGEDAT"
        );
        var module = artifacts.nativeModule();
        assertTrue(module.dataPages().size() >= 5, "should have 5+ data pages");
        assertEquals(0, module.dataPages().get(0).pageId());
        assertEquals(5, module.dataPages().size(), "exactly 5 data pages for " + module.dataBytes().length + " bytes");

        var targetGlobal = module.globals().stream()
            .filter(g -> g.name().equals("target"))
            .findFirst().orElseThrow();
        assertEquals(4, targetGlobal.dataPageId(), "target is on page 4");

        var mainFunc = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst().orElseThrow();
        assertTrue(mainFunc.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("SBO")),
            "main should enable SAMS mapper via SBO");
        assertTrue(mainFunc.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("SBZ")),
            "main should disable SAMS mapper via SBZ");
    }

    @Test
    void smallDataProducesSingleDataPageAndNoPageSwitchStubs() {
        String source = "int x; int main() { return x; }";
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "smalldata.xfc",
            source,
            "SMALLDAT"
        );
        var module = artifacts.nativeModule();
        assertEquals(1, module.dataPages().size(), "1 data page for small data");
        assertEquals(0, module.globals().get(0).dataPageId(), "global on page 0");

        // Page 0 globals do NOT need page-save prologue;
        // only paged (4+) globals trigger SAMS save/restore.
        var mainFunc = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst().orElseThrow();
        assertTrue(mainFunc.instructions().stream()
            .noneMatch(i -> i.mnemonic().equals("SBO")),
            "page 0 globals should not trigger SAMS mapper save");
        assertTrue(mainFunc.instructions().stream()
            .noneMatch(i -> i.mnemonic().equals("SBZ")),
            "page 0 globals should not trigger SAMS mapper restore");
    }

    @Test
    void backendDataPageErrorReportsFunctionSourceLocation() {
        String source = "int small;\n"
            + "int pad1[4096]; int pad2[4096];\n"
            + "int target;\n"
            + "int main() { return small + target; }\n";

        CompilerDiagnosticException exception = assertThrows(
            CompilerDiagnosticException.class,
            () -> new CompilerPipeline().compile("mixpages.xfc", source, "MIXPAGE")
        );

        assertTrue(exception.getMessage().contains("resident"), exception.getMessage());
        assertTrue(exception.formattedMessage().contains("mixpages.xfc:4:5"), exception.formattedMessage());
        assertTrue(exception.formattedMessage().contains("int main()"), exception.formattedMessage());
    }

    @Test
    void unknownFunctionBankForceThrows() {
        String source = "int main(char* args) { return 0; }";
        boolean threw = false;
        try {
            new CompilerPipeline().compile(
                "unknown.xfc",
                source,
                "UNKNOWN",
                Map.of("nonexistent", 1)
            );
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        assertTrue(threw, "forcing unknown function should throw");
    }

    private static int wordAt(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }
}
