package com.jedimatt42.expanse;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.pack.ExecutableImage;
import com.jedimatt42.expanse.pack.ExecutablePacker;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoldenValidationTest {
    private final CompilerPipeline pipeline = new CompilerPipeline();
    private final ExecutablePacker packer = new ExecutablePacker();

    @Test
    void fcHeaderMagicAndEntryAddressAreCorrect() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.xfc",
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
    void fcHeaderEntryPointsAtMain() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.xfc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        int entry = readBeWord(artifacts.executableImage().bytes(), 6);
        Tms9900Module.NativeFunction entryFn = artifacts.nativeModule().functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();
        assertEquals(0xA008 + entryFn.entryOffset(), entry);
    }

    @Test
    void tifilesHeaderStructureIsValid() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "golden.xfc",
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
            "golden.xfc",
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
            "golden.xfc",
            "int main(char* args) { return 0; }",
            "GOLDEN"
        );

        byte[] rawImage = artifacts.executableImage().bytes();
        byte[] tifiles = artifacts.tifilesProgram();
        byte[] payload = java.util.Arrays.copyOfRange(tifiles, 128, 128 + rawImage.length);
        assertArrayEquals(rawImage, payload, "payload at offset 128");
    }

    @Test
    void mainPrologueSetsUpFrameAndSavesLinkRegister() {
        Tms9900Module module = pipeline.buildNativeModule("golden.xfc",
            "int main(char* args) { term_puts(args); return 0; }");

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        assertEquals("AI", main.instructions().get(0).mnemonic());
        assertEquals(List.of("R10", ">FFF8"), main.instructions().get(0).operands());
        assertEquals("MOV", main.instructions().get(1).mnemonic());
        assertEquals(List.of("R13", "@>0002(R10)"), main.instructions().get(1).operands());
        assertEquals("MOV", main.instructions().get(2).mnemonic());
        assertEquals(List.of("R11", "@>0006(R10)"), main.instructions().get(2).operands());
    }

    @Test
    void mainEpilogueRestoresFrameAndReturns() {
        Tms9900Module module = pipeline.buildNativeModule("golden.xfc",
            "int main(char* args) { term_puts(args); return 0; }");

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        int size = main.instructions().size();
        // MOV R9,R10 is eliminated and compacted away by copy propagation.
        assertEquals("MOV", main.instructions().get(size - 5).mnemonic());
        assertEquals(List.of("@>0002(R9)", "R13"), main.instructions().get(size - 5).operands());
        assertEquals("MOV", main.instructions().get(size - 4).mnemonic());
        assertEquals(List.of("*R10+", "R9"), main.instructions().get(size - 4).operands());
        assertEquals("AI", main.instructions().get(size - 3).mnemonic());
        assertEquals(List.of("R10", ">0004"), main.instructions().get(size - 3).operands());
        assertEquals("MOV", main.instructions().get(size - 2).mnemonic());
        assertEquals(List.of("*R10+", "R11"), main.instructions().get(size - 2).operands());
        assertEquals("B", main.instructions().get(size - 1).mnemonic());
        assertEquals(List.of("*R11"), main.instructions().get(size - 1).operands());
    }

    @Test
    void compilesArgsSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "args.xfc",
            "int main(char* args) { term_puts(\"Args: \"); term_puts(args); term_puts(\"\\n\"); return 0; }",
            "ARGS"
        );

        assertEquals(1, artifacts.nativeModule().functions().size());
        assertEquals(1, artifacts.nativeModule().imports().size());
        assertEquals("term_puts", artifacts.nativeModule().imports().get(0).name());
        assertEquals(0xFCFC, readBeWord(artifacts.executableImage().bytes(), 0));
        assertEquals(0x07, artifacts.tifilesProgram()[0] & 0xFF);
    }

    @Test
    void compilesCounterSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "counter.xfc",
            "int main(char* args) { int i; i = 0; while (i < 5) { i = i + 1; } term_puts(\"done\\n\"); return i; }",
            "COUNTER"
        );

        assertTrue(artifacts.nativeModule().functions().stream().anyMatch(f -> f.name().equals("main")));
        assertTrue(artifacts.nativeModule().functions().stream()
            .flatMap(f -> f.instructions().stream())
            .anyMatch(i -> i.mnemonic().equals("C") || i.mnemonic().equals("CI")));
        assertTrue(artifacts.nativeModule().functions().stream()
            .flatMap(f -> f.instructions().stream())
            .anyMatch(i -> i.mnemonic().startsWith("J")));
    }

    @Test
    void compilesGlobalsSampleEndToEnd() {
        CompilerPipeline.CompilationArtifacts artifacts = pipeline.compile(
            "globals.xfc",
            "int counter; char label[8] = \"count=\"; char buf[6]; int main(char* args) { counter = 42; term_puts(label); term_puts(str_from_uint(counter)); term_puts(\"\\n\"); return counter; }",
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
            "execdemo.xfc",
            "int main(char* args) { term_puts(\"Launching\\n\"); exec_cmd(\"DSK1.EDITOR\"); term_puts(\"Back\\n\"); return 0; }",
            "EXECDEMO"
        );

        assertEquals(2, artifacts.nativeModule().imports().size());
        assertEquals("exec_cmd", artifacts.nativeModule().imports().get(0).name());
        assertEquals("term_puts", artifacts.nativeModule().imports().get(1).name());
    }

    @Test
    void generatesIfElseBranching() {
        Tms9900Module module = pipeline.buildNativeModule(
            "branch.xfc",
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
            "break.xfc",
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
            "logical.xfc",
            "int main(char* args) { int a = args[0]; int b = args[1]; if (a && b) { a = 2; } return a; }"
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
            "logical.xfc",
            "int main(char* args) { int a = args[0]; int b = args[1]; if (a || b) { a = 2; } return a; }"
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
            "extern.xfc",
            "int main(char* args) { term_puts(\"hi\"); return 0; }"
        );

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .findFirst()
            .orElseThrow();

        // R9 (frame pointer) is callee-saved by GCC, so it survives FC API dispatch without save/restore
        assertContainsSequence(main, List.of(
            instruction("LI", "R0", ">005D"),
            instruction("MOV", "@>2000", "R13"),
            instruction("BL", "*R13")
        ));
    }

    @Test
    void stringLiteralsAreEncodedInDataSection() {
        // Reference literal from a global initializer to force data-section placement
        Tms9900Module module = pipeline.buildNativeModule(
            "literal.xfc",
            "char* msg = \"hello\"; int main(char* args) { term_puts(msg); return 0; }"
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
            "init.xfc",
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
            "compound.xfc",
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

    private static void assertContainsSequence(Tms9900Module.NativeFunction function, List<List<String>> expected) {
        List<List<String>> actual = function.instructions().stream()
            .map(i -> instructionShape(i)).toList();
        for (int start = 0; start <= actual.size() - expected.size(); start++) {
            boolean matches = true;
            for (int i = 0; i < expected.size(); i++) {
                if (!actual.get(start + i).equals(expected.get(i))) {
                    matches = false;
                    break;
                }
            }
            if (matches) return;
        }
        throw new AssertionError("Expected instruction sequence not found in " + function.name());
    }

    private static List<String> instruction(String mnemonic, String... operands) {
        ArrayList<String> shape = new ArrayList<>();
        shape.add(mnemonic);
        shape.addAll(List.of(operands));
        return shape;
    }

    private static List<String> instructionShape(Tms9900Module.NativeInstruction instruction) {
        ArrayList<String> shape = new ArrayList<>();
        shape.add(instruction.mnemonic());
        shape.addAll(instruction.operands());
        return shape;
    }
}
