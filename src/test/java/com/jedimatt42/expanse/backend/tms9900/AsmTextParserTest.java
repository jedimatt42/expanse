package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AsmTextParserTest {

    /** Simple allocator that hands out sequential label ids and remembers
     *  the name→id assignment so repeated lookups for the same name return
     *  the same id. */
    private static final class CountingAllocator implements AsmTextParser.LabelAllocator {
        private final Map<String, Integer> ids = new HashMap<>();
        private int next;

        @Override
        public int labelIdFor(String name) {
            return ids.computeIfAbsent(name, k -> next++);
        }

        int idOf(String name) { return ids.getOrDefault(name, -1); }
    }

    private List<AsmTextParser.ParsedItem> parseWithFreshAllocator(String text, List<String> params) {
        return AsmTextParser.parse(text, params, new CountingAllocator(), null);
    }

    @Test
    void parsesSimpleAddBody() {
        String body = "A R2, R1\nB *R11\n";
        List<AsmTextParser.ParsedItem> items = parseWithFreshAllocator(body, List.of("a", "b"));
        assertEquals(2, items.size());
        assertEquals("A", items.get(0).statement().mnemonic());
        assertEquals("B", items.get(1).statement().mnemonic());
    }

    @Test
    void paramNameAliasResolvesToIncomingRegister() {
        // `b` is the second parameter → R2; `a` is the first → R1.
        // Encoding `A R2, R1` and `A b, a` should produce identical words.
        String byReg = "A R2, R1\n";
        String byName = "A b, a\n";
        List<AsmTextParser.ParsedItem> regItems = parseWithFreshAllocator(byReg, List.of("a", "b"));
        List<AsmTextParser.ParsedItem> nameItems = parseWithFreshAllocator(byName, List.of("a", "b"));
        assertEquals(wordsOf(regItems.get(0).statement()), wordsOf(nameItems.get(0).statement()),
            "param alias `b` should encode identically to R2");
    }

    @Test
    void commentsAndBlankLinesAreSkipped() {
        String body = "; this is a comment\n\n   ; another\nA R2, R1   ; trailing\nB *R11\n";
        List<AsmTextParser.ParsedItem> items = parseWithFreshAllocator(body, List.of());
        assertEquals(2, items.size());
    }

    @Test
    void labelDefinitionsAndBranchesRoundTrip() {
        // The label `loop` is defined after the branch — a forward branch.
        // We need the allocator to return the *same* id for both, so a
        // single allocator instance must be shared across the parse call.
        CountingAllocator allocator = new CountingAllocator();
        String body = "loop: A R2, R1\nJNE loop\nB *R11\n";
        List<AsmTextParser.ParsedItem> items =
            AsmTextParser.parse(body, List.of(), allocator, null);

        assertEquals(3, items.size(), "label+A line, JNE line, B line");
        assertEquals("loop", items.get(0).definedLabel(), "first item defines `loop`");
        assertEquals("JNE", items.get(1).statement().mnemonic());
        assertEquals("B", items.get(2).statement().mnemonic());
        int loopId = allocator.idOf("loop");
        assertTrue(loopId >= 0, "loop label was allocated");

        // The JNE statement must carry a RELATIVE_BYTE patch targeted at loop's id.
        boolean hasLoopPatch = items.get(1).statement().encoded().patches().stream()
            .anyMatch(p -> p.kind() == Tms9900Assembler.PatchKind.RELATIVE_BYTE
                && p.labelId() == loopId);
        assertTrue(hasLoopPatch, "JNE loop must carry a RELATIVE_BYTE patch on loop's id");
    }

    @Test
    void symbolOperandReferencesGlobalByName() {
        // `MOV @counter, R1` should produce an ABSOLUTE patch on the symbol `counter`
        // for resolution at finalize time.
        String body = "MOV @counter, R1\nB *R11\n";
        List<AsmTextParser.ParsedItem> items = parseWithFreshAllocator(body, List.of());
        Asm.Statement load = items.get(0).statement();
        assertEquals("MOV", load.mnemonic());
        boolean hasCounterPatch = load.encoded().patches().stream()
            .anyMatch(p -> p.kind() == Tms9900Assembler.PatchKind.ABSOLUTE
                && "counter".equals(p.symbol()));
        assertTrue(hasCounterPatch, "MOV @counter, R1 must emit an ABSOLUTE patch on `counter`");
    }

    @Test
    void liSymbolFormEmitsAbsolutePatch() {
        String body = "LI R1, counter\nB *R11\n";
        List<AsmTextParser.ParsedItem> items = parseWithFreshAllocator(body, List.of());
        Asm.Statement li = items.get(0).statement();
        assertEquals("LI", li.mnemonic());
        assertTrue(li.encoded().patches().stream()
            .anyMatch(p -> p.kind() == Tms9900Assembler.PatchKind.ABSOLUTE
                && "counter".equals(p.symbol())));
    }

    @Test
    void rejectsUnknownMnemonic() {
        CompilerDiagnosticException e = assertThrows(CompilerDiagnosticException.class,
            () -> parseWithFreshAllocator("FOO R1, R2\n", List.of()));
        assertTrue(e.getMessage().contains("unknown mnemonic"), e.getMessage());
    }

    @Test
    void rejectsWrongOperandCount() {
        CompilerDiagnosticException e = assertThrows(CompilerDiagnosticException.class,
            () -> parseWithFreshAllocator("MOV R1\n", List.of()));
        assertTrue(e.getMessage().contains("MOV expects 2 operands"), e.getMessage());
    }

    @Test
    void rejectsRegisterOutOfRange() {
        CompilerDiagnosticException e = assertThrows(CompilerDiagnosticException.class,
            () -> parseWithFreshAllocator("MOV R99, R1\n", List.of()));
        assertTrue(e.getMessage().contains("register out of range"), e.getMessage());
    }

    @Test
    void rejectsHexIndexedSymbolOperand() {
        // `@foo(R5)` (symbol+index) is currently unsupported — only
        // numeric `@>XXXX(Rn)` works.
        CompilerDiagnosticException e = assertThrows(CompilerDiagnosticException.class,
            () -> parseWithFreshAllocator("MOV @foo(R5), R1\n", List.of()));
        assertTrue(e.getMessage().contains("only @>XXXX(Rn) indexed form is supported"), e.getMessage());
    }

    private static List<Integer> wordsOf(Asm.Statement s) {
        return new ArrayList<>(s.encoded().words());
    }
}