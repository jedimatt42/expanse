package com.ti994a.compiler.bytecode;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.pack.ExecutableImage;
import com.ti994a.compiler.pack.ExecutablePacker;
import com.ti994a.compiler.pack.RuntimeImage;
import com.ti994a.compiler.parser.Parser;
import com.ti994a.compiler.sema.SemanticAnalyzer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class BytecodeSerializerTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();
    private final BytecodeGenerator generator = new BytecodeGenerator();
    private final BytecodeSerializer serializer = new BytecodeSerializer();

    @Test
    void serializesHeaderSectionsAndGlobalInitializer() {
        BytecodeModule module = generate(
            "extern int fc_tputs(char* msg); "
                + "int counter = 1; "
                + "int main() { fc_tputs(\"hi\"); return counter; }"
        );

        byte[] bytes = serializer.serialize(module);

        assertEquals("TVM1", new String(Arrays.copyOfRange(bytes, 0, 4), StandardCharsets.US_ASCII));
        assertEquals(1, readU16(bytes, 0x04));
        assertEquals(1, readU16(bytes, 0x08));
        assertEquals(1, readU16(bytes, 0x0A));
        assertEquals(1, readU16(bytes, 0x0C));
        assertEquals(0, readU16(bytes, 0x30));

        int functionTableOffset = readU32(bytes, 0x1C);
        int importTableOffset = readU32(bytes, 0x20);
        int globalTableOffset = readU32(bytes, 0x24);
        int codeOffset = readU32(bytes, 0x28);
        int literalOffset = readU32(bytes, 0x2C);

        assertEquals(0x34, functionTableOffset);
        assertTrue(importTableOffset > functionTableOffset);
        assertTrue(globalTableOffset > importTableOffset);
        assertTrue(codeOffset > globalTableOffset);
        assertTrue(literalOffset > codeOffset);

        assertEquals(0, readU16(bytes, globalTableOffset));
        assertEquals(1, readU16(bytes, globalTableOffset + 0x02));
        assertEquals(0x0002, readU16(bytes, globalTableOffset + 0x04));
        assertEquals(0, readU16(bytes, globalTableOffset + 0x06));
        assertEquals(0, readU32(bytes, globalTableOffset + 0x08));
        assertEquals(2, readU32(bytes, globalTableOffset + 0x0C));
        int initializerSize = readU32(bytes, globalTableOffset + 0x14);
        assertEquals(8, initializerSize);
        assertEquals(0x01, bytes[globalTableOffset + 0x18] & 0xFF);
        assertEquals(3, readU32(bytes, globalTableOffset + 0x19));

        String literalSection = new String(Arrays.copyOfRange(bytes, literalOffset, bytes.length), StandardCharsets.ISO_8859_1);
        assertTrue(literalSection.contains("hi\0"));
        assertTrue(literalSection.contains("fc_tputs\0"));
        assertTrue(literalSection.contains("counter\0"));
    }

    @Test
    void rewritesGlobalOperandsDuringSerializationAndPackerUsesSerializer() {
        BytecodeModule module = generate("int first; char second; int main() { return second; }");

        byte[] serialized = serializer.serialize(module);
        int codeOffset = readU32(serialized, 0x28);
        int codeSize = readU32(serialized, 0x10);
        byte[] code = Arrays.copyOfRange(serialized, codeOffset, codeOffset + codeSize);

        assertArrayEquals(new byte[] {
            (byte) Opcode.LOAD_GLOBAL_U8.code(), 0x02, 0x00,
            (byte) Opcode.RET_VAL.code()
        }, code);

        ExecutableImage image = new ExecutablePacker(new RuntimeImage(new byte[] {0x7F}, 0, 0, true)).pack(module);
        assertEquals(0xFCFC, ((image.bytes()[0] & 0xFF) << 8) | (image.bytes()[1] & 0xFF));
        assertArrayEquals(serialized, Arrays.copyOfRange(image.bytes(), 9, image.bytes().length));
    }

    private BytecodeModule generate(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.tc", source)));
        ModuleIr ir = analyzer.analyze(unit);
        return generator.generate(ir);
    }

    private static int readU16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    private static int readU32(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
            | ((bytes[offset + 1] & 0xFF) << 8)
            | ((bytes[offset + 2] & 0xFF) << 16)
            | ((bytes[offset + 3] & 0xFF) << 24);
    }
}
