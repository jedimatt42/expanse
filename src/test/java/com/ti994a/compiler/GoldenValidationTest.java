package com.ti994a.compiler;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ti994a.compiler.backend.tms9900.Tms9900Module;
import com.ti994a.compiler.pack.ExecutableImage;
import com.ti994a.compiler.pack.ExecutablePacker;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoldenValidationTest {
    private final CompilerPipeline pipeline = new CompilerPipeline();
    private final ExecutablePacker packer = new ExecutablePacker();

    @Test
    void fcHeaderMagicAndEntryAddressAreCorrect() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.fc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        byte[] image = artifacts.executableImage().bytes();
        assertEquals(0xFCFC, readBeWord(image, 0), "FC magic");
        assertEquals(2, readBeWord(image, 2), "SAMS page count (=2 pages, 1 bank)");
        assertEquals(0xFCFC, readBeWord(image, 4), "screen-safe flag");
        assertEquals(0xA008, readBeWord(image, 6), "entry address");
    }

    @Test
    void fcHeaderEntryPointsAtStartupStub() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.fc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        int entry = readBeWord(artifacts.executableImage().bytes(), 6);
        Tms9900Module.NativeFunction entryFn = artifacts.nativeModule().functions().stream()
            .filter(f -> f.name().equals("fc_main"))
            .findFirst()
            .orElseThrow();
        assertEquals(0xA008 + entryFn.entryOffset(), entry);
    }

    @Test
    void tifilesHeaderStructureIsValid() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.fc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        byte[] tifiles = artifacts.tifilesProgram();
        assertEquals(0x07, tifiles[0] & 0xFF, "version byte");
        assertEquals("TIFILES", new String(tifiles, 1, 7, StandardCharsets.US_ASCII), "filename marker");
        assertEquals(0x01, tifiles[0x0A] & 0xFF, "file type PROGRAM");
        assertEquals(0x00, tifiles[0x0B] & 0xFF, "reserved");
        assertEquals("GOLDEN    ", new String(tifiles, 0x10, 10, StandardCharsets.US_ASCII), "TI filename");
    }

    @Test
    void tifilesSectorCountAndEofOffsetAreCorrect() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.fc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        byte[] rawImage = artifacts.executableImage().bytes();
        byte[] tifiles = artifacts.tifilesProgram();
        int expectedSectors = (rawImage.length + 255) / 256;
        int expectedEof = rawImage.length % 256;
        if (expectedEof == 0) expectedEof = 0;

        assertEquals(expectedSectors, readBeWord(tifiles, 8), "sector count");
        assertEquals(expectedEof, tifiles[0x0C] & 0xFF, "EOF offset");
    }

    @Test
    void tifilesPayloadStartsAtOffset128() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.fc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        byte[] rawImage = artifacts.executableImage().bytes();
        byte[] tifiles = artifacts.tifilesProgram();
        byte[] payload = java.util.Arrays.copyOfRange(tifiles, 128, 128 + rawImage.length);
        assertArrayEquals(rawImage, payload, "payload at offset 128");
    }

    @Test
    void startupStubSavesRegistersInDocumentedOrder() {
        Tms9900Module module = pipeline.buildNativeModule("golden.fc", "int main(char* args) { return 0; }");

        Tms9900Module.NativeFunction entry = module.functions().stream()
            .filter(f -> f.name().equals("fc_main"))
            .findFirst()
            .orElseThrow();

        List<String> prologue = entry.instructions().stream()
            .limit(ENTRY_SAVED_REGISTERS.length * 2)
            .map(i -> i.mnemonic() + " " + String.join(",", i.operands()))
            .toList();

        for (int i = 0; i < ENTRY_SAVED_REGISTERS.length; i++) {
            int reg = ENTRY_SAVED_REGISTERS[i];
            assertEquals("AI R10,>FFFE", prologue.get(i * 2));
            assertEquals("MOV R" + reg + ",*R10", prologue.get(i * 2 + 1));
        }
    }

    @Test
    void startupStubCallsMainAndRestoresRegisters() {
        Tms9900Module module = pipeline.buildNativeModule("golden.fc", "int main(char* args) { return 0; }");

        Tms9900Module.NativeFunction entry = module.functions().stream()
            .filter(f -> f.name().equals("fc_main"))
            .findFirst()
            .orElseThrow();

        int callIndex = -1;
        for (int i = 0; i < entry.instructions().size(); i++) {
            if (entry.instructions().get(i).mnemonic().equals("BL")) {
                callIndex = i;
                break;
            }
        }
        assertTrue(callIndex >= 0, "should have a BL instruction");
        assertEquals(List.of("@main"), entry.instructions().get(callIndex).operands());

        int restoreStart = callIndex + 1;
        for (int i = 0; i < ENTRY_SAVED_REGISTERS.length; i++) {
            int reg = ENTRY_SAVED_REGISTERS[ENTRY_SAVED_REGISTERS.length - 1 - i];
            Tms9900Module.NativeInstruction inst = entry.instructions().get(restoreStart + i);
            assertEquals("MOV", inst.mnemonic());
            assertEquals(List.of("*R10+", "R" + reg), inst.operands());
        }

        Tms9900Module.NativeInstruction finalInst = entry.instructions().get(entry.instructions().size() - 1);
        assertEquals("B", finalInst.mnemonic());
        assertEquals(List.of("*R11"), finalInst.operands());
    }

    @Test
    void mainPrologueSetsUpFrameAndSavesLinkRegister() {
        Tms9900Module module = pipeline.buildNativeModule("golden.fc", "int main(char* args) { return 0; }");

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        assertEquals("AI", main.instructions().get(0).mnemonic());
        assertEquals(List.of("R10", ">FFFE"), main.instructions().get(0).operands());
        assertEquals("MOV", main.instructions().get(1).mnemonic());
        assertEquals(List.of("R11", "*R10"), main.instructions().get(1).operands());
    }

    @Test
    void mainEpilogueRestoresFrameAndReturns() {
        Tms9900Module module = pipeline.buildNativeModule("golden.fc", "int main(char* args) { return 0; }");

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        int size = main.instructions().size();
        assertEquals("AI", main.instructions().get(size - 4).mnemonic());
        assertEquals("MOV", main.instructions().get(size - 3).mnemonic());
        assertEquals(List.of("R9", "R8"), main.instructions().get(size - 3).operands());
        assertEquals("MOV", main.instructions().get(size - 2).mnemonic());
        assertEquals(List.of("*R10+", "R11"), main.instructions().get(size - 2).operands());
        assertEquals("B", main.instructions().get(size - 1).mnemonic());
        assertEquals(List.of("*R11"), main.instructions().get(size - 1).operands());
    }

    @Test
    void compilesArgsSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "args.fc",
            "extern void fc_tputs(char* msg); int main(char* args) { fc_tputs(\"Args: \"); fc_tputs(args); fc_tputs(\"\\n\"); return 0; }",
            "ARGS"
        );

        assertEquals(2, artifacts.nativeModule().functions().size());
        assertEquals(1, artifacts.nativeModule().imports().size());
        assertEquals("fc_tputs", artifacts.nativeModule().imports().get(0).name());
        assertEquals(0xFCFC, readBeWord(artifacts.executableImage().bytes(), 0));
        assertEquals(0x07, artifacts.tifilesProgram()[0] & 0xFF);
    }

    @Test
    void compilesCounterSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "counter.fc",
            "extern void fc_tputs(char* msg); int main(char* args) { int i; i = 0; while (i < 5) { i = i + 1; } fc_tputs(\"done\\n\"); return i; }",
            "COUNTER"
        );

        assertTrue(artifacts.nativeModule().functions().stream().anyMatch(f -> f.name().equals("main")));
        assertTrue(artifacts.nativeModule().functions().stream()
            .flatMap(f -> f.instructions().stream())
            .anyMatch(i -> i.mnemonic().equals("CI")));
        assertTrue(artifacts.nativeModule().functions().stream()
            .flatMap(f -> f.instructions().stream())
            .anyMatch(i -> i.mnemonic().startsWith("J")));
    }

    @Test
    void compilesGlobalsSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "globals.fc",
            "extern void fc_tputs(char* msg); extern char* fc_uint2str(int value); int counter; char label[8] = \"count=\"; char buf[6]; int main(char* args) { counter = 42; fc_tputs(label); fc_tputs(fc_uint2str(counter)); fc_tputs(\"\\n\"); return counter; }",
            "GLOBALS"
        );

        assertEquals(2, artifacts.nativeModule().imports().size());
        assertTrue(artifacts.nativeModule().globals().stream().anyMatch(g -> g.name().equals("counter")));
        assertTrue(artifacts.nativeModule().globals().stream().anyMatch(g -> g.name().equals("label")));
        assertTrue(artifacts.nativeModule().globals().stream().anyMatch(g -> g.name().equals("buf")));
        int labelOffset = artifacts.nativeModule().globals().stream()
            .filter(g -> g.name().equals("label"))
            .findFirst()
            .orElseThrow()
            .storageOffset();
        byte[] data = artifacts.nativeModule().dataBytes();
        assertEquals('c', (char) (data[labelOffset] & 0xFF));
        assertEquals('=', (char) (data[labelOffset + 5] & 0xFF));
    }

    @Test
    void compilesExecdemoSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "execdemo.fc",
            "extern void fc_tputs(char* msg); extern int fc_exec(char* path); int main(char* args) { fc_tputs(\"Launching\\n\"); fc_exec(\"DSK1.EDITOR\"); fc_tputs(\"Back\\n\"); return 0; }",
            "EXECDEMO"
        );

        assertEquals(2, artifacts.nativeModule().imports().size());
        assertEquals("fc_tputs", artifacts.nativeModule().imports().get(0).name());
        assertEquals("fc_exec", artifacts.nativeModule().imports().get(1).name());
    }

    @Test
    void generatesIfElseBranching() {
        Tms9900Module module = pipeline.buildNativeModule(
            "branch.fc",
            "int main(char* args) { int x = 1; if (x) { x = 2; } else { x = 3; } return x; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        long branchCount = main.instructions().stream()
            .filter(i -> i.mnemonic().startsWith("J"))
            .count();
        assertTrue(branchCount >= 2, "if/else should generate at least 2 branch instructions");
    }

    @Test
    void generatesForLoopWithBreak() {
        Tms9900Module module = pipeline.buildNativeModule(
            "break.fc",
            "int main(char* args) { int i; for (i = 0; i < 10; i = i + 1) { if (i == 5) { break; } } return i; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("JMP")));
    }

    @Test
    void generatesLogicalAndShortCircuit() {
        Tms9900Module module = pipeline.buildNativeModule(
            "logical.fc",
            "int main(char* args) { int a = 1; int b = 0; if (a && b) { a = 2; } return a; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        long branchCount = main.instructions().stream()
            .filter(i -> i.mnemonic().startsWith("J"))
            .count();
        assertTrue(branchCount >= 3, "&& short-circuit should generate multiple branches");
    }

    @Test
    void generatesLogicalOrShortCircuit() {
        Tms9900Module module = pipeline.buildNativeModule(
            "logical.fc",
            "int main(char* args) { int a = 0; int b = 1; if (a || b) { a = 2; } return a; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        long branchCount = main.instructions().stream()
            .filter(i -> i.mnemonic().startsWith("J"))
            .count();
        assertTrue(branchCount >= 3, "|| short-circuit should generate multiple branches");
    }

    @Test
    void externalCallSavesAndRestoresRegisters() {
        Tms9900Module module = pipeline.buildNativeModule(
            "extern.fc",
            "extern void fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\"); return 0; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        long pushCount = main.instructions().stream()
            .filter(i -> i.mnemonic().equals("AI") && i.operands().contains(">FFFE"))
            .count();
        long popCount = main.instructions().stream()
            .filter(i -> i.mnemonic().equals("MOV") && i.operands().contains("*R10+"))
            .count();
        assertTrue(pushCount >= 4, "external call should save registers");
        assertTrue(popCount >= 4, "external call should restore registers");
    }

    @Test
    void stringLiteralsAreEncodedInDataSection() {
        Tms9900Module module = pipeline.buildNativeModule(
            "literal.fc",
            "extern void fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hello\"); return 0; }"
        );

        assertEquals(1, module.stringLiterals().size());
        assertEquals("hello", module.stringLiterals().get(0).decoded());
        byte[] data = module.dataBytes();
        int literalOffset = module.stringLiterals().get(0).offset();
        assertEquals('h', (char) (data[literalOffset] & 0xFF));
        assertEquals('e', (char) (data[literalOffset + 1] & 0xFF));
        assertEquals('l', (char) (data[literalOffset + 2] & 0xFF));
        assertEquals('l', (char) (data[literalOffset + 3] & 0xFF));
        assertEquals('o', (char) (data[literalOffset + 4] & 0xFF));
        assertEquals(0, data[literalOffset + 5] & 0xFF);
    }

    @Test
    void globalDataBytesMatchInitializers() {
        Tms9900Module module = pipeline.buildNativeModule(
            "init.fc",
            "int a[3] = {10, 20, 30}; char s[4] = \"abc\"; int main(char* args) { return a[0]; }"
        );

        byte[] data = module.dataBytes();
        assertEquals(0x00, data[0]);
        assertEquals(0x0A, data[1]);
        assertEquals(0x00, data[2]);
        assertEquals(0x14, data[3]);
        assertEquals(0x00, data[4]);
        assertEquals(0x1E, data[5]);
        assertEquals('a', (char) (data[6] & 0xFF));
        assertEquals('b', (char) (data[7] & 0xFF));
        assertEquals('c', (char) (data[8] & 0xFF));
        assertEquals(0x00, data[9]);
    }

    @Test
    void compoundAssignmentGeneratesCorrectSequence() {
        Tms9900Module module = pipeline.buildNativeModule(
            "compound.fc",
            "int main(char* args) { int x = 5; x += 3; return x; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("A")));
    }

    private static int readBeWord(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    private static final int[] ENTRY_SAVED_REGISTERS = {11, 9, 8, 7, 6, 5, 4, 3, 2};
}
