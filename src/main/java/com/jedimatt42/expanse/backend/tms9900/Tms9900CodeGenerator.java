package com.jedimatt42.expanse.backend.tms9900;

import com.jedimatt42.expanse.api.ApiRegistry;
import com.jedimatt42.expanse.backend.tms9900.PeepholeOptimizer;
import com.jedimatt42.expanse.api.ApiSymbol;
import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.ir.ModuleIr;
import com.jedimatt42.expanse.ir.ModuleIr.AggregateTypeIr;
import com.jedimatt42.expanse.ir.ModuleIr.AssignmentIr;
import com.jedimatt42.expanse.ir.ModuleIr.BinaryIr;
import com.jedimatt42.expanse.ir.ModuleIr.BlockIr;
import com.jedimatt42.expanse.ir.ModuleIr.BooleanLiteralIr;
import com.jedimatt42.expanse.ir.ModuleIr.BreakIr;
import com.jedimatt42.expanse.ir.ModuleIr.CallIr;
import com.jedimatt42.expanse.ir.ModuleIr.CastIr;
import com.jedimatt42.expanse.ir.ModuleIr.CaseIr;
import com.jedimatt42.expanse.ir.ModuleIr.CharacterLiteralIr;
import com.jedimatt42.expanse.ir.ModuleIr.CommaIr;
import com.jedimatt42.expanse.ir.ModuleIr.ContinueIr;
import com.jedimatt42.expanse.ir.ModuleIr.DefaultIr;
import com.jedimatt42.expanse.ir.ModuleIr.ExpressionForInitializerIr;
import com.jedimatt42.expanse.ir.ModuleIr.ExpressionInitializerIr;
import com.jedimatt42.expanse.ir.ModuleIr.ExpressionIr;
import com.jedimatt42.expanse.ir.ModuleIr.ExpressionStatementIr;
import com.jedimatt42.expanse.ir.ModuleIr.FloatLiteralIr;
import com.jedimatt42.expanse.ir.ModuleIr.ForIr;
import com.jedimatt42.expanse.ir.ModuleIr.ForInitializerIr;
import com.jedimatt42.expanse.ir.ModuleIr.FunctionIr;
import com.jedimatt42.expanse.ir.ModuleIr.GlobalIr;
import com.jedimatt42.expanse.ir.ModuleIr.FuncPtrLiteralIr;
import com.jedimatt42.expanse.ir.ModuleIr.IfIr;
import com.jedimatt42.expanse.ir.ModuleIr.IndexIr;
import com.jedimatt42.expanse.ir.ModuleIr.IndirectCallIr;
import com.jedimatt42.expanse.ir.ModuleIr.InitializerIr;
import com.jedimatt42.expanse.ir.ModuleIr.PostfixIr;
import com.jedimatt42.expanse.ir.ModuleIr.InitializerListIr;
import com.jedimatt42.expanse.ir.ModuleIr.IntegerLiteralIr;
import com.jedimatt42.expanse.ir.ModuleIr.PatternInitializerIr;
import com.jedimatt42.expanse.ir.ModuleIr.IrType;
import com.jedimatt42.expanse.ir.ModuleIr.LocalIr;
import com.jedimatt42.expanse.ir.ModuleIr.MemberAccessIr;
import com.jedimatt42.expanse.ir.ModuleIr.ParameterIr;
import com.jedimatt42.expanse.ir.ModuleIr.ReferenceIr;
import com.jedimatt42.expanse.ir.ModuleIr.ReferenceKind;
import com.jedimatt42.expanse.ir.ModuleIr.ReturnIr;
import com.jedimatt42.expanse.ir.ModuleIr.SwitchIr;
import com.jedimatt42.expanse.ir.ModuleIr.StatementIr;
import com.jedimatt42.expanse.ir.ModuleIr.StringLiteralIr;
import com.jedimatt42.expanse.ir.ModuleIr.SizeofIr;
import com.jedimatt42.expanse.ir.ModuleIr.UnaryIr;
import com.jedimatt42.expanse.ir.ModuleIr.VariableDeclarationForInitializerIr;
import com.jedimatt42.expanse.ir.ModuleIr.VariableDeclarationStatementIr;
import com.jedimatt42.expanse.ir.ModuleIr.VariableInitIr;
import com.jedimatt42.expanse.ir.ModuleIr.WhileIr;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Tms9900CodeGenerator {
    private static final int PAYLOAD_BASE_ADDRESS = 0xA008;
    private static final int FC_API_DISPATCH = 0x2000;
    private static final int FC_SAMS_TRAMPDATA = 0x2002;
    private static final int FC_SAMS_TRAMPOLINE = 0x2004;
    private static final int FC_CC_DEREF_HANDLE_DISPATCH = 0x2036;
    private static final int FC_CC_MALLOC_DISPATCH = 0x2038;
    private static final int FC_CC_FREE_DISPATCH = 0x203A;
    private static final int FC_CC_CALLOC_DISPATCH = 0x203C;
    private static final int PROC_INFO_PTR = 0x2006;
    private static final int SAMS_CRU_BASE = 0x1E00;
    private static final int SAMS_MAPPER_BOT = 0x4014;
    private static final int SAMS_MAPPER_TOP = 0x4016;
    private static final int ADAPTER_STUB_SIZE = 64;
    private static final int SAMS_BANK_SIZE = 0x2000;
    private static final int FC_HEADER_SIZE = 8;
    private static final int BANK0_TRAMPOLINE_RESERVE = 96;
    private static final int SAMS_CRU_GLOBAL_WINDOW = 0x4014;
    private static final int SAMS_CRU_BITS = 8;
    private static final int DATA_PAGE_SIZE = 0x1000;
    private static final int RESIDENT_DATA_PAGE_COUNT = 4;
    private static final IrType INT_TYPE = new IrType("int", 0, List.of());
    private static final IrType BOOL_TYPE = new IrType("bool", 0, List.of());

    // Tracking for code-page literal placement (Phase 14a)
    private final Map<String, Set<String>> literalFunctionUsers = new HashMap<>();
    private final Set<String> literalReferencedByGlobalInit = new HashSet<>();

    // Tracking for code-page pattern data (Phase 14b)
    private final Map<String, byte[]> codePagePatternEncoded = new LinkedHashMap<>();
    private final Map<String, String> codePagePatternOwner = new LinkedHashMap<>();
    private static final IrType CHAR_TYPE = new IrType("char", 0, List.of());
    private static final IrType DOUBLE_TYPE = new IrType("double", 0, List.of());

    private static final int REG_ORDINAL = 0;
    private static final int REG_RESULT = 1;
    private static final int REG_WORK = 2;
    private static final int REG_TEMP = 3;
    private static final int REG_FRAME = 9;
    private static final int REG_SCRATCH = 8;
    private static final int REG_STACK = 10;
    private static final int REG_RETURN = 11;
    private static final int REG_SAMS = 12;
    private static final int REG_FC_DISPATCH = 13;
    private static final int REG_WORK2 = 14;
    private static final int REG_WORK3 = 15;
    private final ApiRegistry apiRegistry = new ApiRegistry();
    private final Map<AggregateKey, AggregateLayoutInfo> aggregateLayouts = new HashMap<>();
    private final Set<AggregateKey> aggregateLayoutInProgress = new HashSet<>();
    private Map<AggregateKey, AggregateTypeIr> aggregateTypes = Map.of();

    public Tms9900Module generate(ModuleIr module) {
        Map<String, Integer> forcedBanks = new LinkedHashMap<>();
        for (FunctionIr fn : module.functions()) {
            if (fn.bankId() != null) {
                forcedBanks.put(fn.name(), fn.bankId());
            }
        }
        return generateWithForcedBanks(module, forcedBanks);
    }

    private static CompilerDiagnosticException diagnostic(SourceLocation location, String message) {
        return new CompilerDiagnosticException(location, message);
    }

    private Tms9900Module generateWithForcedBanks(ModuleIr module, Map<String, Integer> forcedBanks) {
        aggregateTypes = new LinkedHashMap<>();
        aggregateLayouts.clear();
        aggregateLayoutInProgress.clear();
        for (AggregateTypeIr aggregate : module.aggregates()) {
            aggregateTypes.put(new AggregateKey(aggregate.kind(), aggregate.name()), aggregate);
        }

        Map<String, Tms9900Module.NativeImport> importsByName = new LinkedHashMap<>();
        Map<String, FunctionIr> functionsByName = new LinkedHashMap<>();
        Map<String, GlobalIr> globalsByName = new LinkedHashMap<>();
        Map<String, FunctionIr> internalFunctions = new LinkedHashMap<>();
        LiteralPool literalPool = new LiteralPool();

        literalFunctionUsers.clear();
        literalReferencedByGlobalInit.clear();
        codePagePatternEncoded.clear();
        codePagePatternOwner.clear();

        for (FunctionIr function : module.functions()) {
            functionsByName.put(function.name(), function);
            if (function.external()) {
                if (apiRegistry.isKnown(function.name())) {
                    importsByName.put(
                        function.name(),
                        new Tms9900Module.NativeImport(
                            function.name(),
                            apiRegistry.lookup(function.name()).ordinal(),
                            function.parameters().size()
                        )
                    );
                }
            } else {
                internalFunctions.put(function.name(), function);
                if (function.body() != null) {
                    scanBlockForLiterals(function.body(), literalPool, function.name());
                }
            }
        }

        for (GlobalIr global : module.globals()) {
            globalsByName.put(global.name(), global);
            scanGlobalInitializerForLiterals(global, literalPool);
        }

        // Classify literals: code-page candidates are single-function + not global-init-referenced
        Set<String> codePageLiteralSymbols = new HashSet<>();
        for (LiteralPool.Entry entry : literalPool.entries()) {
            String sym = literalSymbol(entry.lexeme());
            if (!literalReferencedByGlobalInit.contains(sym)
                && literalFunctionUsers.getOrDefault(sym, Set.of()).size() == 1) {
                codePageLiteralSymbols.add(sym);
            }
        }
        // Map: code-page literal symbol → owner function name (single user)
        Map<String, String> codePageLiteralOwner = new HashMap<>();
        for (String sym : codePageLiteralSymbols) {
            codePageLiteralOwner.put(sym, literalFunctionUsers.get(sym).iterator().next());
        }

        // Compute flat data layout and partition into data pages
        // Code-page literals (Phase 14a) are EXCLUDED from the data section
        List<LiteralLayout> literalLayouts = new ArrayList<>();
        int literalBytesLength = 0;
        for (LiteralPool.Entry entry : literalPool.entries()) {
            String sym = literalSymbol(entry.lexeme());
            if (codePageLiteralSymbols.contains(sym)) {
                continue;
            }
            literalLayouts.add(new LiteralLayout(
                sym, literalBytesLength, entry.encodedLength(),
                entry.lexeme(), entry.decoded()
            ));
            literalBytesLength += entry.encodedLength();
        }
        byte[] literalBytes = new byte[literalBytesLength];
        int literalOffset = 0;
        for (LiteralPool.Entry entry : literalPool.entries()) {
            String sym = literalSymbol(entry.lexeme());
            if (codePageLiteralSymbols.contains(sym)) {
                continue;
            }
            byte[] encoded = entry.encodedBytes();
            System.arraycopy(encoded, 0, literalBytes, literalOffset, encoded.length);
            literalOffset += encoded.length;
        }

        Map<String, int[]> floatLiterals = collectFloatLiterals(module);
        int floatLiteralOffset = align(literalBytesLength, 2);
        Map<String, Integer> floatLiteralOffsets = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> entry : floatLiterals.entrySet()) {
            floatLiteralOffsets.put(entry.getKey(), floatLiteralOffset);
            floatLiteralOffset += 8;
        }
        int floatLiteralSize = floatLiteralOffset - align(literalBytes.length, 2);

        List<GlobalLayout> globals = new ArrayList<>();
        int globalOffset = floatLiteralOffset;
        for (GlobalIr global : module.globals()) {
            if (global.external()) {
                globals.add(new GlobalLayout(global, -1, 0));
                continue;
            }
            int storageSize = storageSize(global.type());
            globalOffset = align(globalOffset, storageAlignment(global.type()));
            globals.add(new GlobalLayout(global, globalOffset, storageSize));
            globalOffset += storageSize;
        }

        int dataTotalSize = globalOffset;

        // Reserve 4 bytes per referenced funcptr function for data constants
        // {bank, address} used by emitFuncPtrLiteral to avoid stack push/pop interleaving
        Set<String> funcPtrRefs = collectFuncPtrReferences(module);
        int funcPtrDataOffset = align(dataTotalSize, 2);
        Map<String, Integer> funcPtrDataAddrs = new LinkedHashMap<>();
        for (String funcName : funcPtrRefs) {
            funcPtrDataAddrs.put(funcName, Tms9900Module.DATA_BASE_ADDRESS + funcPtrDataOffset);
            funcPtrDataOffset += 4;
        }
        dataTotalSize = funcPtrDataOffset;

        // Detect functions passed as callbacks to FC API funcptr parameters
        Set<String> needsAdapter = collectAdapterNeeds(module, importsByName);
        Map<String, Integer> adapterAddrs = new LinkedHashMap<>();
        if (!needsAdapter.isEmpty()) {
            int adapterBaseOffset = align(dataTotalSize, 2);
            int adapterEndOffset = adapterBaseOffset;
            // Ensure adapters are in data page 1+ (0xD000+) by padding to
            int minDataForAdapters = DATA_PAGE_SIZE + ADAPTER_STUB_SIZE * 4;
            if (adapterEndOffset < minDataForAdapters) {
                adapterEndOffset = minDataForAdapters;
            }
            for (String funcName : needsAdapter) {
                adapterAddrs.put(funcName, Tms9900Module.DATA_BASE_ADDRESS + adapterEndOffset);
                adapterEndOffset += ADAPTER_STUB_SIZE;
            }
            dataTotalSize = adapterEndOffset;
        }

        // Map: symbol name → data page ID
        Map<String, Integer> symbolDataPages = new HashMap<>();

        // Partition data into pages
        List<DataPageAssignment> dataPages = partitionDataPages(
            literalLayouts, globals, dataTotalSize, literalBytes.length, symbolDataPages
        );
        for (Map.Entry<String, Integer> entry : floatLiteralOffsets.entrySet()) {
            symbolDataPages.put(entry.getKey(), entry.getValue() / DATA_PAGE_SIZE);
        }

        // Determine per-function data page usage and primary page
        Map<String, FunctionDataPageInfo> functionPageInfo = new HashMap<>();
        for (FunctionIr function : internalFunctions.values()) {
            Set<Integer> referencedPages = scanFunctionDataPages(
                function, symbolDataPages, literalPool
            );
            boolean hasResident = referencedPages.stream().anyMatch(p -> p < RESIDENT_DATA_PAGE_COUNT && p >= 0);
            boolean hasPaged = referencedPages.stream().anyMatch(p -> p >= RESIDENT_DATA_PAGE_COUNT);
            if (hasResident && hasPaged) {
                throw diagnostic(function.location(),
                    "functions accessing both resident (pages 0-3) and paged (pages 4+) globals "
                        + "are not yet supported (referenced pages: " + referencedPages + ")");
            }
            int primaryPage = referencedPages.stream()
                .filter(p -> p >= RESIDENT_DATA_PAGE_COUNT)
                .findFirst().orElse(-1);
            functionPageInfo.put(function.name(),
                new FunctionDataPageInfo(referencedPages, primaryPage, false));
        }

        List<FunctionBuilder> allBuilders = new ArrayList<>();
        for (FunctionIr function : internalFunctions.values()) {
            FunctionDataPageInfo pageInfo = functionPageInfo.get(function.name());
            allBuilders.add(lowerFunction(function, importsByName, functionsByName, globalsByName, symbolDataPages, pageInfo, adapterAddrs));
        }

        allBuilders = splitOversizedFunctions(allBuilders);

        // Compute per-function code-page literal sizes for bank packing (Phase 14a, 14b)
        Map<String, Integer> functionCodePageLiteralSizes = new HashMap<>();
        Map<String, byte[]> codePageLiteralEncoded = new HashMap<>();
        for (LiteralPool.Entry entry : literalPool.entries()) {
            String sym = literalSymbol(entry.lexeme());
            if (codePageLiteralSymbols.contains(sym)) {
                String owner = codePageLiteralOwner.get(sym);
                byte[] encoded = entry.encodedBytes();
                codePageLiteralEncoded.put(sym, encoded);
                functionCodePageLiteralSizes.merge(owner, encoded.length, Integer::sum);
            }
        }
        for (Map.Entry<String, byte[]> entry : codePagePatternEncoded.entrySet()) {
            String owner = codePagePatternOwner.get(entry.getKey());
            functionCodePageLiteralSizes.merge(owner, entry.getValue().length, Integer::sum);
        }

        Map<String, Integer> functionBankMap = assignBanks(allBuilders, forcedBanks, functionCodePageLiteralSizes);

        TrampolineData trampolineData = new TrampolineData();
        for (FunctionBuilder builder : allBuilders) {
            int callerBank = functionBankMap.getOrDefault(builder.name, 0);
            for (int i = 0; i < builder.patches.size(); i++) {
                Patch p = builder.patches.get(i);
                if (p.kind != Tms9900Assembler.PatchKind.ABSOLUTE || p.symbol == null) {
                    continue;
                }
                Integer calleeBank = functionBankMap.get(p.symbol);
                if (calleeBank != null && calleeBank != callerBank) {
                    trampolineData.addTarget(p.symbol, callerBank);
                    String trampName = trampolineData.stubName(callerBank, p.symbol);
                    builder.patches.set(i, new Patch(p.kind, p.wordIndex, trampName, p.labelId));
                }
            }
        }

        List<FunctionBuilder> stubBuilders = new ArrayList<>();
        for (TrampolineEntry entry : trampolineData.allEntries()) {
            FunctionBuilder stub = createTrampolineStub(
                trampolineData.stubName(entry.callerBank(), entry.targetName()),
                trampolineData.dataSymbol(entry.callerBank(), entry.targetName()),
                entry.targetName().contains("$$cont")
            );
            stubBuilders.add(stub);
            functionBankMap.put(stub.name, entry.callerBank());
        }
        allBuilders.addAll(stubBuilders);

        Map<Integer, List<FunctionBuilder>> bankedFunctions = new HashMap<>();
        for (FunctionBuilder builder : allBuilders) {
            int bankId = functionBankMap.getOrDefault(builder.name, 0);
            bankedFunctions.computeIfAbsent(bankId, k -> new ArrayList<>()).add(builder);
        }
        for (Map.Entry<Integer, List<FunctionBuilder>> entry : bankedFunctions.entrySet()) {
            int bankId = entry.getKey();
            int offset = 0;
            for (FunctionBuilder builder : entry.getValue()) {
                builder.entryOffset = offset;
                offset += builder.byteLength();
            }
        }

        int maxBankId = functionBankMap.values().stream().max(Integer::compareTo).orElse(0);
        int codePageCount = (maxBankId + 1) * 2;
        int dataBaseSamsPage = codePageCount;

        // Compute symbol addresses using page-relative offsets for pages 4+
        Map<String, Integer> symbolAddresses = new LinkedHashMap<>();
        for (FunctionBuilder builder : allBuilders) {
            int bankId = functionBankMap.getOrDefault(builder.name, 0);
            int base = Tms9900Module.bankBaseAddress(bankId);
            symbolAddresses.put(builder.name, base + builder.entryOffset);
            symbolAddresses.put("$$fptrBank_" + builder.name, bankId);
            symbolAddresses.put("$$retBank_" + builder.name, bankId);
        }

        // Add float runtime function symbols (branch table stubs, always resident)
        Map<String, Integer> floatRuntimeAddresses = Map.of(
            "__adddf3", 0x2010,
            "__subdf3", 0x2014,
            "__muldf3", 0x2018,
            "__divdf3", 0x201C,
            "d_compare", 0x2020,
            "__eqdf2", 0x2024,
            "__floatsidf", 0x2028,
            "__fixdfsi", 0x202C
        );
        for (Map.Entry<String, Integer> entry : floatRuntimeAddresses.entrySet()) {
            symbolAddresses.put(entry.getKey(), entry.getValue());
        }

        List<Tms9900Module.StringLiteral> stringLiterals = new ArrayList<>();
        for (LiteralLayout ll : literalLayouts) {
            int pageId = symbolDataPages.getOrDefault(ll.symbol(), -1);
            int offsetInData = ll.dataPageOffset();
            int address;
            if (pageId >= RESIDENT_DATA_PAGE_COUNT) {
                address = Tms9900Module.DATA_BASE_ADDRESS + (offsetInData % DATA_PAGE_SIZE);
            } else {
                address = Tms9900Module.DATA_BASE_ADDRESS + offsetInData;
            }
            symbolAddresses.put(ll.symbol(), address);
            stringLiterals.add(new Tms9900Module.StringLiteral(
                offsetInData, ll.lexeme(), ll.decoded(), pageId, -1
            ));
        }

        for (GlobalLayout layout : globals) {
            if (layout.global.external()) {
                continue;
            }
            int pageId = symbolDataPages.getOrDefault(layout.global.name(), -1);
            int address;
            if (pageId >= RESIDENT_DATA_PAGE_COUNT) {
                address = Tms9900Module.DATA_BASE_ADDRESS + (layout.storageOffset % DATA_PAGE_SIZE);
            } else {
                address = Tms9900Module.DATA_BASE_ADDRESS + layout.storageOffset;
            }
            symbolAddresses.put(layout.global.name(), address);
        }

        for (Map.Entry<String, Integer> entry : floatLiteralOffsets.entrySet()) {
            int offsetInData = entry.getValue();
            int pageId = offsetInData / DATA_PAGE_SIZE;
            int address;
            if (pageId >= RESIDENT_DATA_PAGE_COUNT) {
                address = Tms9900Module.DATA_BASE_ADDRESS + (offsetInData % DATA_PAGE_SIZE);
            } else {
                address = Tms9900Module.DATA_BASE_ADDRESS + offsetInData;
            }
            symbolAddresses.put(entry.getKey(), address);
        }

        List<TrampolineEntry> trampEntries = trampolineData.allEntries();
        Map<Integer, List<TrampolineEntry>> trampEntriesByBank = new LinkedHashMap<>();
        for (TrampolineEntry entry : trampEntries) {
            trampEntriesByBank.computeIfAbsent(entry.callerBank(), k -> new ArrayList<>()).add(entry);
        }

        Map<Integer, Integer> trampDataBaseOffsets = new HashMap<>();
        Map<Integer, Map<String, Integer>> codePageLiteralBankOffsets = new HashMap<>();
        Map<Integer, Map<String, Integer>> codePagePatternBankOffsets = new HashMap<>();
        for (int bankId = 0; bankId <= maxBankId; bankId++) {
            List<FunctionBuilder> builders = bankedFunctions.getOrDefault(bankId, List.of());
            int totalFuncBytes = builders.stream().mapToInt(FunctionBuilder::byteLength).sum();
            int trampDataBaseOffset = align(totalFuncBytes, 2);
            trampDataBaseOffsets.put(bankId, trampDataBaseOffset);

            int trampDataSize = trampEntriesByBank.getOrDefault(bankId, List.of()).size() * 6;
            int limit = bankId == 0 ? SAMS_BANK_SIZE - FC_HEADER_SIZE : SAMS_BANK_SIZE;

            // Compute code-page literal + pattern space for this bank and set symbol addresses (Phase 14a, 14b)
            int codePageLiteralTotal = 0;
            Map<String, Integer> bankLiteralOffsets = new LinkedHashMap<>();
            for (String sym : codePageLiteralSymbols) {
                String owner = codePageLiteralOwner.get(sym);
                int literalBank = functionBankMap.getOrDefault(owner, 0);
                if (literalBank == bankId) {
                    int litOff = trampDataBaseOffset + trampDataSize + codePageLiteralTotal;
                    bankLiteralOffsets.put(sym, litOff);
                    int address = Tms9900Module.bankBaseAddress(bankId) + litOff;
                    symbolAddresses.put(sym, address);
                    codePageLiteralTotal += codePageLiteralEncoded.get(sym).length;
                }
            }
            codePageLiteralBankOffsets.put(bankId, bankLiteralOffsets);
            int codePageAndPatternTotal = codePageLiteralTotal;

            // Phase 14b: add pattern data offsets after code-page literals
            Map<String, Integer> bankPatternOffsets = new LinkedHashMap<>();
            for (Map.Entry<String, byte[]> entry : codePagePatternEncoded.entrySet()) {
                String sym = entry.getKey();
                String owner = codePagePatternOwner.get(sym);
                int patBank = functionBankMap.getOrDefault(owner, 0);
                if (patBank == bankId) {
                    int patOff = trampDataBaseOffset + trampDataSize + codePageAndPatternTotal;
                    bankPatternOffsets.put(sym, patOff);
                    int address = Tms9900Module.bankBaseAddress(bankId) + patOff;
                    symbolAddresses.put(sym, address);
                    codePageAndPatternTotal += entry.getValue().length;
                }
            }
            codePagePatternBankOffsets.put(bankId, bankPatternOffsets);

            if (totalFuncBytes + trampDataSize + codePageAndPatternTotal > limit) {
                SourceLocation bankLocation = bankedFunctions.getOrDefault(bankId, List.of()).stream()
                    .map(builder -> builder.location)
                    .filter(location -> location != null)
                    .findFirst()
                    .orElse(null);
                throw diagnostic(bankLocation, "bank " + bankId + " overflow: " + totalFuncBytes + " bytes of code + " + trampDataSize + " bytes of trampoline data + " + codePageAndPatternTotal + " bytes of code-page literals/patterns exceeds " + limit);
            }

            List<TrampolineEntry> bankEntries = trampEntriesByBank.getOrDefault(bankId, List.of());
            int entryIndex = 0;
            for (TrampolineEntry entry : bankEntries) {
                int dataAddr = Tms9900Module.bankBaseAddress(bankId) + trampDataBaseOffset + entryIndex * 6;
                symbolAddresses.put(trampolineData.dataSymbol(entry.callerBank(), entry.targetName()), dataAddr);
                entryIndex++;
            }
        }

        byte[] dataBytes = new byte[dataTotalSize];
        System.arraycopy(literalBytes, 0, dataBytes, 0, literalBytes.length);

        int dataOffset = align(literalBytes.length, 2);
        for (Map.Entry<String, int[]> entry : floatLiterals.entrySet()) {
            int off = floatLiteralOffsets.get(entry.getKey());
            int[] words = entry.getValue();
            dataBytes[off] = (byte) ((words[0] >>> 8) & 0xFF);
            dataBytes[off + 1] = (byte) (words[0] & 0xFF);
            dataBytes[off + 2] = (byte) ((words[1] >>> 8) & 0xFF);
            dataBytes[off + 3] = (byte) (words[1] & 0xFF);
            dataBytes[off + 4] = (byte) ((words[2] >>> 8) & 0xFF);
            dataBytes[off + 5] = (byte) (words[2] & 0xFF);
            dataBytes[off + 6] = (byte) ((words[3] >>> 8) & 0xFF);
            dataBytes[off + 7] = (byte) (words[3] & 0xFF);
        }

        for (GlobalLayout layout : globals) {
            if (layout.global.external()) {
                continue;
            }
            byte[] initializerBytes = lowerGlobalInitializer(
                layout.global, layout.storageSize, symbolAddresses
            );
            System.arraycopy(initializerBytes, 0, dataBytes, layout.storageOffset, initializerBytes.length);
        }

        // Write funcptr data constants for referenced functions
        for (String funcName : funcPtrRefs) {
            if (!internalFunctions.containsKey(funcName)) continue;
            int bankId = functionBankMap.getOrDefault(funcName, 0);
            int funcAddr = symbolAddresses.getOrDefault(funcName, 0);
            int offset = funcPtrDataAddrs.get(funcName) - Tms9900Module.DATA_BASE_ADDRESS;
            writeWord(dataBytes, offset, bankId);
            writeWord(dataBytes, offset + 2, funcAddr);
            symbolAddresses.put("$$fptr_data_" + funcName, funcPtrDataAddrs.get(funcName));
        }

        // Emit callback adapter stubs in data section
        if (!needsAdapter.isEmpty()) {
            for (String funcName : needsAdapter) {
                Integer bankId = functionBankMap.get(funcName);
                Integer funcAddr = symbolAddresses.get(funcName);
                if (bankId == null || funcAddr == null) continue;
                byte[] stub = buildCallbackAdapter(funcName, bankId, funcAddr, functionBankMap, symbolAddresses);
                int offset = adapterAddrs.get(funcName) - Tms9900Module.DATA_BASE_ADDRESS;
                System.arraycopy(stub, 0, dataBytes, offset, stub.length);
                symbolAddresses.put("$$cb_adapter_" + funcName, adapterAddrs.get(funcName));
            }
        }

        // Add SAMS page number symbols for data page switching (must be before finalize loop)
        List<Tms9900Module.DataPageInfo> dataPageInfos = new ArrayList<>();
        for (DataPageAssignment dpa : dataPages) {
            int samsPageNumber = dataBaseSamsPage + dpa.pageId;
            symbolAddresses.put(dataPageSamsSymbol(dpa.pageId), samsPageNumber);
            dataPageInfos.add(new Tms9900Module.DataPageInfo(
                dpa.pageId, samsPageNumber, dpa.byteOffset, dpa.size
            ));
        }

        List<Tms9900Module.NativeFunction> nativeFunctions = new ArrayList<>();
        List<Tms9900Module.BankText> banks = new ArrayList<>();

        for (int bankId = 0; bankId <= maxBankId; bankId++) {
            int funcBytesTotal = bankedFunctions.getOrDefault(bankId, List.of()).stream()
                .mapToInt(FunctionBuilder::byteLength).sum();
            int trampDataBaseOffset = trampDataBaseOffsets.get(bankId);
            int trampDataSize = trampEntriesByBank.getOrDefault(bankId, List.of()).size() * 6;
            Map<String, Integer> bankLitOffsets = codePageLiteralBankOffsets.getOrDefault(bankId, Map.of());
            int bankLitTotal = 0;
            for (Map.Entry<String, Integer> e : bankLitOffsets.entrySet()) {
                bankLitTotal += codePageLiteralEncoded.get(e.getKey()).length;
            }
            Map<String, Integer> bankPatOffsets = codePagePatternBankOffsets.getOrDefault(bankId, Map.of());
            int bankPatTotal = 0;
            for (Map.Entry<String, Integer> e : bankPatOffsets.entrySet()) {
                bankPatTotal += codePagePatternEncoded.get(e.getKey()).length;
            }
            byte[] bankBytes = new byte[funcBytesTotal + trampDataSize + bankLitTotal + bankPatTotal];
            int bankOffset = 0;
            for (FunctionBuilder builder : bankedFunctions.getOrDefault(bankId, List.of())) {
                FinalizedFunction finalized = builder.finalize(symbolAddresses);
                System.arraycopy(finalized.bytes(), 0, bankBytes, bankOffset, finalized.bytes().length);
                nativeFunctions.add(new Tms9900Module.NativeFunction(
                    builder.name,
                    builder.parameterCount,
                    builder.localCount,
                    bankId,
                    builder.entryOffset,
                    finalized.instructions(),
                    finalized.labels()
                ));
                bankOffset += finalized.bytes().length;
            }
            List<TrampolineEntry> bankEntries = trampEntriesByBank.getOrDefault(bankId, List.of());
            int entryIndex = 0;
            for (TrampolineEntry entry : bankEntries) {
                int dataOff = trampDataBaseOffset + entryIndex * 6;
                int targetBank = functionBankMap.get(entry.targetName());
                int callerBank = entry.callerBank();
                Integer funcAddr = symbolAddresses.get(entry.targetName());
                writeWord(bankBytes, dataOff, targetBank);
                writeWord(bankBytes, dataOff + 2, callerBank);
                writeWord(bankBytes, dataOff + 4, funcAddr != null ? funcAddr : 0);
                entryIndex++;
            }
            // Write code-page literal bytes, assign addresses, and add to metadata (Phase 14a)
            for (Map.Entry<String, Integer> e : bankLitOffsets.entrySet()) {
                String sym = e.getKey();
                int litOff = e.getValue();
                byte[] encoded = codePageLiteralEncoded.get(sym);
                System.arraycopy(encoded, 0, bankBytes, litOff, encoded.length);
                int address = Tms9900Module.bankBaseAddress(bankId) + litOff;
                symbolAddresses.put(sym, address);
                // Find the LiteralPool.Entry to build metadata
                for (LiteralPool.Entry entry : literalPool.entries()) {
                    if (literalSymbol(entry.lexeme()).equals(sym)) {
                        stringLiterals.add(new Tms9900Module.StringLiteral(
                            litOff, entry.lexeme(), entry.decoded(), -1, bankId
                        ));
                        break;
                    }
                }
            }
            // Write code-page pattern bytes (Phase 14b)
            for (Map.Entry<String, Integer> e : bankPatOffsets.entrySet()) {
                String sym = e.getKey();
                int patOff = e.getValue();
                byte[] encoded = codePagePatternEncoded.get(sym);
                System.arraycopy(encoded, 0, bankBytes, patOff, encoded.length);
                int address = Tms9900Module.bankBaseAddress(bankId) + patOff;
                symbolAddresses.put(sym, address);
            }
            banks.add(new Tms9900Module.BankText(bankId, bankBytes));
        }

        List<Tms9900Module.NativeGlobal> nativeGlobals = globals.stream()
            .map(layout -> {
                int pageId = layout.global.external() ? -1
                    : symbolDataPages.getOrDefault(layout.global.name(), -1);
                return new Tms9900Module.NativeGlobal(
                    layout.global.name(),
                    layout.storageOffset,
                    layout.storageSize,
                    layout.global.external(),
                    pageId
                );
            })
            .toList();

        List<Tms9900Module.TrampolineDataEntry> trampolineDataEntries = new ArrayList<>();
        for (Map.Entry<Integer, List<TrampolineEntry>> bankEntry : trampEntriesByBank.entrySet()) {
            int bankId = bankEntry.getKey();
            List<TrampolineEntry> entries = bankEntry.getValue();
            int trampDataBaseOffset = trampDataBaseOffsets.get(bankId);
            int entryIndex = 0;
            for (TrampolineEntry te : entries) {
                int dataAddr = Tms9900Module.bankBaseAddress(bankId) + trampDataBaseOffset + entryIndex * 6;
                String sym = trampolineData.dataSymbol(te.callerBank(), te.targetName());
                int targetBank = functionBankMap.get(te.targetName());
                Integer funcAddr = symbolAddresses.get(te.targetName());
                trampolineDataEntries.add(new Tms9900Module.TrampolineDataEntry(
                    sym, dataAddr,
                    targetBank,
                    te.callerBank(),
                    funcAddr != null ? funcAddr : 0
                ));
                entryIndex++;
            }
        }

        int entryOffset = 0;
        for (FunctionBuilder builder : allBuilders) {
            if (builder.name.equals("main")) {
                entryOffset = builder.entryOffset;
                break;
            }
        }

        return new Tms9900Module(
            entryOffset,
            codePageCount,
            nativeFunctions,
            List.copyOf(importsByName.values()),
            nativeGlobals,
            stringLiterals,
            banks,
            dataBytes,
            trampolineDataEntries,
            dataPageInfos
        );
    }

    private List<DataPageAssignment> partitionDataPages(
        List<LiteralLayout> literalLayouts,
        List<GlobalLayout> globals,
        int dataTotalSize,
        int literalBytesLength,
        Map<String, Integer> symbolDataPages
    ) {
        List<DataPageAssignment> result = new ArrayList<>();
        int pageCount = (dataTotalSize + DATA_PAGE_SIZE - 1) / DATA_PAGE_SIZE;

        for (int pageId = 0; pageId < pageCount; pageId++) {
            int pageStart = pageId * DATA_PAGE_SIZE;
            int pageEnd = Math.min(pageStart + DATA_PAGE_SIZE, dataTotalSize);
            int pageSize = pageEnd - pageStart;
            result.add(new DataPageAssignment(pageId, pageStart, pageSize));
        }

        for (LiteralLayout ll : literalLayouts) {
            int pageId = ll.dataPageOffset / DATA_PAGE_SIZE;
            symbolDataPages.put(ll.symbol, pageId);
        }
        for (GlobalLayout gl : globals) {
            if (gl.storageOffset >= 0) {
                int pageId = gl.storageOffset / DATA_PAGE_SIZE;
                symbolDataPages.put(gl.global.name(), pageId);
            }
        }

        return result;
    }

    private Set<Integer> scanFunctionDataPages(
        FunctionIr function,
        Map<String, Integer> symbolDataPages,
        LiteralPool literalPool
    ) {
        Set<Integer> pages = new LinkedHashSet<>();
        if (function.body() == null) {
            return pages;
        }
        DataPageScanVisitor visitor = new DataPageScanVisitor(symbolDataPages, literalPool, pages);
        visitor.scanBlock(function.body());
        return pages;
    }

    private static final class DataPageScanVisitor {
        private final Map<String, Integer> symbolDataPages;
        private final LiteralPool literalPool;
        private final Set<Integer> pages;

        private DataPageScanVisitor(Map<String, Integer> symbolDataPages, LiteralPool literalPool, Set<Integer> pages) {
            this.symbolDataPages = symbolDataPages;
            this.literalPool = literalPool;
            this.pages = pages;
        }

        private void scanBlock(BlockIr block) {
            for (StatementIr stmt : block.statements()) {
                scanStatement(stmt);
            }
        }

        private void scanStatement(StatementIr stmt) {
            if (stmt instanceof BlockIr b) { scanBlock(b); return; }
            if (stmt instanceof IfIr i) {
                scanExpression(i.condition());
                scanStatement(i.thenBranch());
                if (i.elseBranch() != null) scanStatement(i.elseBranch());
                return;
            }
            if (stmt instanceof WhileIr w) {
                scanExpression(w.condition());
                scanStatement(w.body());
                return;
            }
            if (stmt instanceof ForIr f) {
                scanForInitializer(f.initializer());
                if (f.condition() != null) scanExpression(f.condition());
                if (f.update() != null) scanExpression(f.update());
                scanStatement(f.body());
                return;
            }
            if (stmt instanceof ReturnIr r) {
                if (r.expression() != null) scanExpression(r.expression());
                return;
            }
            if (stmt instanceof ExpressionStatementIr es) {
                if (es.expression() != null) scanExpression(es.expression());
                return;
            }
            if (stmt instanceof VariableDeclarationStatementIr vds) {
                for (VariableInitIr v : vds.declarations()) {
                    scanInitializer(v.initializer());
                }
            }
        }

        private void scanForInitializer(ForInitializerIr init) {
            if (init instanceof ExpressionForInitializerIr e) {
                scanExpression(e.expression());
            } else if (init instanceof VariableDeclarationForInitializerIr vd) {
                for (VariableInitIr v : vd.declarations()) {
                    scanInitializer(v.initializer());
                }
            }
        }

        private void scanInitializer(InitializerIr init) {
            if (init instanceof ExpressionInitializerIr e) {
                scanExpression(e.expression());
            } else if (init instanceof InitializerListIr list) {
                for (InitializerIr nested : list.initializers()) {
                    scanInitializer(nested);
                }
            } else if (init instanceof PatternInitializerIr) {
                // No expressions to scan
            }
        }

        private void scanExpression(ExpressionIr expr) {
            if (expr instanceof ReferenceIr ref) {
                Integer pageId = symbolDataPages.get(ref.name());
                if (pageId != null) {
                    pages.add(pageId);
                }
                return;
            }
            if (expr instanceof StringLiteralIr sl) {
                String sym = literalSymbol(sl.lexeme());
                Integer pageId = symbolDataPages.get(sym);
                if (pageId != null) {
                    pages.add(pageId);
                }
                return;
            }
            if (expr instanceof FloatLiteralIr fl) {
                String sym = "$float_" + fl.lexeme().replace('.', '_').replace('-', 'n');
                Integer pageId = symbolDataPages.get(sym);
                if (pageId != null) {
                    pages.add(pageId);
                }
                return;
            }
            if (expr instanceof UnaryIr u) { scanExpression(u.operand()); return; }
            if (expr instanceof BinaryIr b) { scanExpression(b.left()); scanExpression(b.right()); return; }
            if (expr instanceof AssignmentIr a) { scanExpression(a.target()); scanExpression(a.value()); return; }
            if (expr instanceof CallIr c) { for (ExpressionIr arg : c.arguments()) scanExpression(arg); return; }
            if (expr instanceof IndexIr i) { scanExpression(i.target()); scanExpression(i.index()); return; }
            if (expr instanceof CommaIr cm) { for (ExpressionIr e : cm.expressions()) scanExpression(e); return; }
            if (expr instanceof PostfixIr p) { scanExpression(p.operand()); return; }
        }
    }

    private record FunctionDataPageInfo(Set<Integer> referencedPages, int primaryPage, boolean needsPageSave) {
        FunctionDataPageInfo {
            needsPageSave = referencedPages.stream().anyMatch(p -> p >= RESIDENT_DATA_PAGE_COUNT);
        }
    }

    private record LiteralLayout(String symbol, int dataPageOffset, int encodedLength, String lexeme, String decoded) {
    }

    private Map<String, Integer> assignBanks(
        List<FunctionBuilder> builders,
        Map<String, Integer> forcedBanks,
        Map<String, Integer> functionCodePageLiteralSizes
    ) {
        List<Integer> bankSizes = new ArrayList<>();
        bankSizes.add(0);

        Map<String, Integer> result = new LinkedHashMap<>();

        for (Map.Entry<String, Integer> forced : forcedBanks.entrySet()) {
            String name = forced.getKey();
            int targetBank = forced.getValue();
            if (targetBank < 0) {
                throw new IllegalArgumentException("Bank ID must be non-negative");
            }
            FunctionBuilder builder = builders.stream()
                .filter(b -> b.name.equals(name))
                .findFirst().orElse(null);
            if (builder == null) {
                throw new IllegalArgumentException("Cannot force unknown function " + name + " to bank " + targetBank);
            }
            while (bankSizes.size() <= targetBank) {
                bankSizes.add(0);
            }
            int limit = targetBank == 0 ? SAMS_BANK_SIZE - FC_HEADER_SIZE - BANK0_TRAMPOLINE_RESERVE : SAMS_BANK_SIZE;
            int augmentedSize = builder.byteLength() + functionCodePageLiteralSizes.getOrDefault(name, 0);
            if (bankSizes.get(targetBank) + augmentedSize > limit) {
                throw diagnostic(builder.location, "function " + name + " (code=" + builder.byteLength() + " + literals=" + functionCodePageLiteralSizes.getOrDefault(name, 0) + " bytes) does not fit in bank " + targetBank);
            }
            bankSizes.set(targetBank, bankSizes.get(targetBank) + augmentedSize);
            result.put(name, targetBank);
        }

        List<SizeEntry> entries = new ArrayList<>();
        for (FunctionBuilder b : builders) {
            if (!result.containsKey(b.name)) {
                int augmentedSize = b.byteLength() + functionCodePageLiteralSizes.getOrDefault(b.name, 0);
                entries.add(new SizeEntry(b.name, augmentedSize));
            }
        }

        // Place main first in bank 0 so it's the entry point at offset 0xA008.
        // Use the full bank 0 code capacity (without trampoline reserve) since
        // splitOversizedFunctions already limits each piece to fit, and the
        // trampoline data fit is validated separately.
        SizeEntry mainEntry = null;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name.equals("main")) {
                mainEntry = entries.remove(i);
                break;
            }
        }
        if (mainEntry != null) {
            int limit = SAMS_BANK_SIZE - FC_HEADER_SIZE;
            if (bankSizes.get(0) + mainEntry.size > limit) {
                FunctionBuilder mainBuilder = builders.stream().filter(b -> b.name.equals("main")).findFirst().orElse(null);
                throw diagnostic(mainBuilder == null ? null : mainBuilder.location, "main function too large for bank 0");
            }
            bankSizes.set(0, bankSizes.get(0) + mainEntry.size);
            result.put(mainEntry.name, 0);
        }

        entries.sort(Comparator.comparingInt((SizeEntry e) -> e.size).reversed());

        for (SizeEntry entry : entries) {
            boolean placed = false;
            for (int i = 0; i < bankSizes.size(); i++) {
                int limit = i == 0 ? SAMS_BANK_SIZE - FC_HEADER_SIZE - BANK0_TRAMPOLINE_RESERVE : SAMS_BANK_SIZE;
                if (bankSizes.get(i) + entry.size <= limit) {
                    bankSizes.set(i, bankSizes.get(i) + entry.size);
                    result.put(entry.name, i);
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                bankSizes.add(entry.size);
                result.put(entry.name, bankSizes.size() - 1);
            }
        }
        return result;
    }

    private FunctionBuilder createTrampolineStub(String stubName, String trampDataSymbol, boolean isContinuation) {
        FunctionBuilder stub = new FunctionBuilder(stubName, 0, 0, null);
        if (!isContinuation) {
            stub.emit(Asm.ai(REG_STACK, -2), null);
            stub.emit(Asm.mov(Asm.r(REG_RETURN), Asm.ind(REG_STACK)), null);
        }
        stub.emit(Asm.li(REG_SAMS, trampDataSymbol), null);
        stub.emit(Asm.mov(Asm.r(REG_SAMS), Asm.absAddr(FC_SAMS_TRAMPDATA)), null);
        stub.emit(Asm.mov(Asm.absAddr(FC_SAMS_TRAMPOLINE), Asm.r(REG_SAMS)), null);
        if (isContinuation) {
            stub.emit(Asm.b(Asm.ind(REG_SAMS)), null);
        } else {
            stub.emit(Asm.bl(Asm.ind(REG_SAMS)), null);
            stub.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(REG_RETURN)), null);
            stub.emit(Asm.b(Asm.ind(REG_RETURN)), null);
        }
        return stub;
    }

    private static void writeWord(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) ((value >>> 8) & 0xFF);
        bytes[offset + 1] = (byte) (value & 0xFF);
    }

    private static final int MAX_FUNCTION_PIECE_SIZE = SAMS_BANK_SIZE - FC_HEADER_SIZE - 4 - 48; // 8132 bytes (reserves room for trampoline stub + data, worst case ~2 stubs)

    private List<FunctionBuilder> splitOversizedFunctions(List<FunctionBuilder> builders) {
        List<FunctionBuilder> result = new ArrayList<>();
        for (FunctionBuilder builder : builders) {
            if (builder.byteLength() <= MAX_FUNCTION_PIECE_SIZE) {
                result.add(builder);
            } else {
                result.addAll(splitFunctionIntoPieces(builder));
            }
        }
        return result;
    }

    private List<FunctionBuilder> splitFunctionIntoPieces(FunctionBuilder builder) {
        List<FunctionBuilder> pieces = new ArrayList<>();
        String baseName = builder.name;
        int totalWords = builder.words.size();
        int wordCursor = 0;
        int pieceIndex = 0;
        int maxHeadWords = MAX_FUNCTION_PIECE_SIZE / 2;

        while (wordCursor < totalWords) {
            boolean isLast = (totalWords - wordCursor) * 2 <= MAX_FUNCTION_PIECE_SIZE;
            int splitWord = isLast ? totalWords
                : findSplitWordIndex(builder, wordCursor, Math.min(wordCursor + maxHeadWords - 2, totalWords));
            int wordsInThisPiece = splitWord - wordCursor;
            int pieceSize = wordsInThisPiece * 2;

            String pieceName = pieceIndex == 0
                ? baseName
                : baseName + "$$cont" + (pieceIndex - 1);

            FunctionBuilder piece = new FunctionBuilder(pieceName, builder.parameterCount, builder.localCount, builder.location);
            piece.nextLabelId = builder.nextLabelId;

            int entryWordOffset = 0;
            if (pieceIndex > 0) {
                // The FC SAMS trampoline allocates 10 bytes on the stack before BLing
                // into the target piece. Continuations never return through that
                // trampoline frame, so they must discard it on entry.
                piece.emit(Asm.ai(REG_STACK, 10), "fix_stack_for_trampoline");
                entryWordOffset = 2;
            }

            for (int i = wordCursor; i < wordCursor + wordsInThisPiece; i++) {
                piece.words.add(builder.words.get(i));
            }
            for (Patch p : builder.patches) {
                if (p.wordIndex >= wordCursor && p.wordIndex < wordCursor + wordsInThisPiece) {
                    piece.patches.add(new Patch(p.kind, p.wordIndex - wordCursor + entryWordOffset, p.symbol, p.labelId));
                }
            }
            for (InstructionSeed is : builder.instructions) {
                int seedStartWord = is.offset / 2;
                int seedEndWord = seedStartWord + is.wordCount;
                if (seedStartWord >= wordCursor && seedEndWord <= wordCursor + wordsInThisPiece) {
                    piece.instructions.add(new InstructionSeed(
                        is.offset - (wordCursor * 2) + (entryWordOffset * 2), is.wordCount, is.mnemonic, is.operands, is.comment));
                }
            }
            for (var e : builder.labels.entrySet()) {
                int labelWord = e.getValue() / 2;
                if (labelWord >= wordCursor && labelWord < wordCursor + wordsInThisPiece) {
                    piece.labels.put(e.getKey(), e.getValue() - (wordCursor * 2) + (entryWordOffset * 2));
                }
            }

            if (!isLast) {
                String nextName = baseName + "$$cont" + pieceIndex;
                piece.emit(Asm.bl(Asm.sym(nextName)), "split_jump_to_cont");
            }

            pieces.add(piece);
            wordCursor += wordsInThisPiece;
            pieceIndex++;
        }
        return pieces;
    }

    private int findSplitWordIndex(FunctionBuilder builder, int startWord, int maxEndWord) {
        int splitWord = maxEndWord;

        while (splitWord > startWord) {
            int splitByte = splitWord * 2;
            boolean valid = true;

            Set<Integer> headLabels = new HashSet<>();
            Set<Integer> tailLabels = new HashSet<>();
            for (var e : builder.labels.entrySet()) {
                int labelWord = e.getValue() / 2;
                if (labelWord >= startWord && labelWord < splitWord) {
                    headLabels.add(e.getKey());
                } else if (labelWord >= splitWord && labelWord < maxEndWord) {
                    tailLabels.add(e.getKey());
                }
            }

            for (Patch p : builder.patches) {
                if (p.wordIndex < startWord || p.wordIndex >= maxEndWord) {
                    continue;
                }
                if (p.kind == Tms9900Assembler.PatchKind.RELATIVE_BYTE) {
                    if (p.wordIndex >= startWord && p.wordIndex < splitWord && tailLabels.contains(p.labelId)) {
                        valid = false;
                        break;
                    }
                    if (p.wordIndex >= splitWord && p.wordIndex < maxEndWord && headLabels.contains(p.labelId)) {
                        valid = false;
                        break;
                    }
                }
            }

            if (valid) {
                boolean atInstructionBoundary = true;
                for (InstructionSeed is : builder.instructions) {
                    int seedStartWord = is.offset / 2;
                    int seedEndWord = seedStartWord + is.wordCount;
                    if (seedStartWord < splitWord && splitWord < seedEndWord) {
                        atInstructionBoundary = false;
                        break;
                    }
                }
                if (atInstructionBoundary) {
                    return splitWord;
                }
            }
            splitWord--;
        }
        throw diagnostic(builder.location, "cannot find valid split point in function " + builder.name
            + " (size=" + builder.byteLength() + " bytes)");
    }

    private FunctionBuilder lowerFunction(
        FunctionIr function,
        Map<String, Tms9900Module.NativeImport> importsByName,
        Map<String, FunctionIr> functionsByName,
        Map<String, GlobalIr> globalsByName,
        Map<String, Integer> symbolDataPages,
        FunctionDataPageInfo pageInfo,
        Map<String, Integer> adapterAddrs
    ) {
        if (function.parameters().size() > 7) {
            throw diagnostic(function.location(), "functions with more than 7 parameters are not yet supported");
        }

        FunctionBuilder builder = new FunctionBuilder(function.name(), function.parameters().size(), function.locals().size(), function.location());
        if (function.asmText() != null) {
            emitAsmBody(builder, function);
            return builder;
        }
        FunctionEmitter emitter = new FunctionEmitter(function, builder, importsByName, functionsByName, globalsByName, symbolDataPages, pageInfo, adapterAddrs);
        emitter.emitFunction();
        return builder;
    }

    /** Emits a @asm-annotated function body verbatim. No prologue, no epilogue;
     *  the body is fully responsible for setting up its frame and returning
     *  (typically via {@code B *R11}). Parameter names become aliases for the
     *  incoming argument registers (R1..R7 in declaration order). Symbols
     *  referenced via {@code @name} resolve to globals / functions / literals
     *  through the existing FunctionBuilder patch machinery at finalize time. */
    private void emitAsmBody(FunctionBuilder builder, FunctionIr function) {
        List<String> paramNames = new ArrayList<>();
        for (ParameterIr p : function.parameters()) {
            paramNames.add(p.name());
        }
        Map<String, Label> labels = new LinkedHashMap<>();
        AsmTextParser.LabelAllocator allocator = name -> asmLabel(builder, labels, name).id();
        List<AsmTextParser.ParsedItem> items = AsmTextParser.parse(function.asmText(), paramNames, allocator, function.location());
        for (AsmTextParser.ParsedItem item : items) {
            if (item.definedLabel() != null) {
                builder.mark(asmLabel(builder, labels, item.definedLabel()));
            }
            if (item.statement() != null) {
                builder.emit(item.statement(), null);
            }
        }
    }

    private static Label asmLabel(FunctionBuilder builder, Map<String, Label> labels, String name) {
        Label lbl = labels.get(name);
        if (lbl == null) {
            lbl = builder.label();
            labels.put(name, lbl);
        }
        return lbl;
    }

    private Map<String, int[]> collectFloatLiterals(ModuleIr module) {
        Map<String, int[]> result = new LinkedHashMap<>();
        for (FunctionIr function : module.functions()) {
            if (!function.external() && function.body() != null) {
                collectFloatLiteralsFromBlock(function.body(), result);
            }
        }
        return result;
    }

    private void collectFloatLiteralsFromBlock(BlockIr block, Map<String, int[]> result) {
        for (StatementIr statement : block.statements()) {
            collectFloatLiteralsFromStatement(statement, result);
        }
    }

    private void collectFloatLiteralsFromStatement(StatementIr statement, Map<String, int[]> result) {
        if (statement instanceof BlockIr block) {
            collectFloatLiteralsFromBlock(block, result);
        } else if (statement instanceof IfIr ifIr) {
            collectFloatLiteralsFromExpression(ifIr.condition(), result);
            collectFloatLiteralsFromStatement(ifIr.thenBranch(), result);
            if (ifIr.elseBranch() != null) {
                collectFloatLiteralsFromStatement(ifIr.elseBranch(), result);
            }
        } else if (statement instanceof WhileIr whileIr) {
            collectFloatLiteralsFromExpression(whileIr.condition(), result);
            collectFloatLiteralsFromStatement(whileIr.body(), result);
        } else if (statement instanceof ForIr forIr) {
            if (forIr.initializer() instanceof ExpressionForInitializerIr exprInit) {
                collectFloatLiteralsFromExpression(exprInit.expression(), result);
            } else if (forIr.initializer() instanceof VariableDeclarationForInitializerIr varInit) {
                collectFloatLiteralsFromVarInitForLoop(varInit, result);
            }
            if (forIr.condition() != null) {
                collectFloatLiteralsFromExpression(forIr.condition(), result);
            }
            if (forIr.update() != null) {
                collectFloatLiteralsFromExpression(forIr.update(), result);
            }
            collectFloatLiteralsFromStatement(forIr.body(), result);
        } else if (statement instanceof ReturnIr returnIr && returnIr.expression() != null) {
            collectFloatLiteralsFromExpression(returnIr.expression(), result);
        } else if (statement instanceof ExpressionStatementIr exprStmt && exprStmt.expression() != null) {
            collectFloatLiteralsFromExpression(exprStmt.expression(), result);
        } else if (statement instanceof VariableDeclarationStatementIr varStmt) {
            collectFloatLiteralsFromVarInit(varStmt, result);
        } else if (statement instanceof SwitchIr switchIr) {
            collectFloatLiteralsFromExpression(switchIr.expression(), result);
            collectFloatLiteralsFromStatement(switchIr.body(), result);
        }
    }

    private void collectFloatLiteralsFromVarInit(VariableDeclarationStatementIr varStmt, Map<String, int[]> result) {
        for (VariableInitIr var : varStmt.declarations()) {
            if (var.initializer() instanceof ExpressionInitializerIr exprInit) {
                collectFloatLiteralsFromExpression(exprInit.expression(), result);
            }
        }
    }

    private void collectFloatLiteralsFromVarInitForLoop(VariableDeclarationForInitializerIr varInit, Map<String, int[]> result) {
        for (VariableInitIr var : varInit.declarations()) {
            if (var.initializer() instanceof ExpressionInitializerIr exprInit) {
                collectFloatLiteralsFromExpression(exprInit.expression(), result);
            }
        }
    }

    private void collectFloatLiteralsFromExpression(ExpressionIr expr, Map<String, int[]> result) {
        if (expr instanceof FloatLiteralIr floatLit) {
            String lexeme = floatLit.lexeme();
            String symbol = "$float_" + lexeme.replace('.', '_').replace('-', 'n');
            if (!result.containsKey(symbol)) {
                result.put(symbol, tiRealWords(lexeme));
            }
        } else if (expr instanceof BinaryIr binary) {
            collectFloatLiteralsFromExpression(binary.left(), result);
            collectFloatLiteralsFromExpression(binary.right(), result);
        } else if (expr instanceof UnaryIr unary) {
            collectFloatLiteralsFromExpression(unary.operand(), result);
        } else if (expr instanceof AssignmentIr assign) {
            collectFloatLiteralsFromExpression(assign.target(), result);
            collectFloatLiteralsFromExpression(assign.value(), result);
        } else if (expr instanceof CallIr call) {
            for (ExpressionIr arg : call.arguments()) {
                collectFloatLiteralsFromExpression(arg, result);
            }
        } else if (expr instanceof CommaIr comma) {
            for (ExpressionIr e : comma.expressions()) {
                collectFloatLiteralsFromExpression(e, result);
            }
        } else if (expr instanceof CastIr cast) {
            collectFloatLiteralsFromExpression(cast.expression(), result);
        } else if (expr instanceof IndexIr index) {
            collectFloatLiteralsFromExpression(index.target(), result);
            collectFloatLiteralsFromExpression(index.index(), result);
        } else if (expr instanceof MemberAccessIr member) {
            collectFloatLiteralsFromExpression(member.target(), result);
        } else if (expr instanceof PostfixIr postfix) {
            collectFloatLiteralsFromExpression(postfix.operand(), result);
        }
    }

    private static int[] tiRealWords(String lexeme) {
        int[] bytes = tiRealBytes(lexeme);
        return new int[] {
            (bytes[0] << 8) | bytes[1],
            (bytes[2] << 8) | bytes[3],
            (bytes[4] << 8) | bytes[5],
            (bytes[6] << 8) | bytes[7]
        };
    }

    private static int[] tiRealBytes(String lexeme) {
        String s = lexeme;
        int index = 0;
        int negPos = 1;
        if (index < s.length() && s.charAt(index) == '-') {
            negPos = -1;
            index++;
        }

        int[] digits = new int[14];
        int pos = 0;
        int dp;
        boolean havePositiveDigit = false;

        while (index < s.length() && Character.isDigit(s.charAt(index)) && pos < digits.length) {
            int n = s.charAt(index) - '0';
            if (n >= 1) havePositiveDigit = true;
            if (havePositiveDigit) {
                digits[pos++] = n;
            }
            index++;
        }

        if (index < s.length() && s.charAt(index) == '.') {
            index++;
        }
        dp = pos;

        while (index < s.length() && Character.isDigit(s.charAt(index)) && pos < digits.length) {
            int n = s.charAt(index) - '0';
            if (n >= 1) havePositiveDigit = true;
            if (havePositiveDigit) {
                digits[pos++] = n;
            } else {
                dp--;
            }
            index++;
        }

        int expSign = 1;
        int exp10 = 0;
        boolean haveExpDigit = false;
        if (index < s.length() && (s.charAt(index) == 'e' || s.charAt(index) == 'E')) {
            index++;
            if (index < s.length() && s.charAt(index) == '-') {
                expSign = -1;
                index++;
            } else if (index < s.length() && s.charAt(index) == '+') {
                index++;
            }
            while (index < s.length() && Character.isDigit(s.charAt(index))) {
                exp10 = exp10 * 10 + (s.charAt(index) - '0');
                haveExpDigit = true;
                index++;
            }
        }
        if (haveExpDigit) {
            dp += exp10 * expSign;
        }

        int exponent = 0;
        if (havePositiveDigit) {
            exponent = 0x3F + dp / 2;
            if (dp > 0 && (dp % 2) != 0) {
                exponent++;
            }
            if ((dp % 2) != 0) {
                for (int i = digits.length - 1; i > 0; i--) {
                    digits[i] = digits[i - 1];
                }
                digits[0] = 0;
            }
        }

        int[] result = new int[8];
        if (!havePositiveDigit) {
            return result;
        }

        if (negPos == -1) {
            exponent++;
        }
        result[0] = (exponent * negPos) & 0xFF;
        result[1] = ((digits[0] * 10 + digits[1]) * negPos) & 0xFF;
        int out = 2;
        for (int i = 2; i < digits.length; i += 2) {
            result[out++] = digits[i] * 10 + digits[i + 1];
        }
        return result;
    }

    private void scanBlockForLiterals(BlockIr block, LiteralPool literals, String currentFunction) {
        for (StatementIr statement : block.statements()) {
            scanStatementForLiterals(statement, literals, currentFunction);
        }
    }

    private void scanStatementForLiterals(StatementIr statement, LiteralPool literals, String currentFunction) {
        if (statement instanceof BlockIr block) {
            scanBlockForLiterals(block, literals, currentFunction);
        } else if (statement instanceof IfIr ifIr) {
            scanExpressionForLiterals(ifIr.condition(), literals, currentFunction);
            scanStatementForLiterals(ifIr.thenBranch(), literals, currentFunction);
            if (ifIr.elseBranch() != null) {
                scanStatementForLiterals(ifIr.elseBranch(), literals, currentFunction);
            }
        } else if (statement instanceof WhileIr whileIr) {
            scanExpressionForLiterals(whileIr.condition(), literals, currentFunction);
            scanStatementForLiterals(whileIr.body(), literals, currentFunction);
        } else if (statement instanceof ForIr forIr) {
            scanForInitializerForLiterals(forIr.initializer(), literals, currentFunction);
            if (forIr.condition() != null) {
                scanExpressionForLiterals(forIr.condition(), literals, currentFunction);
            }
            if (forIr.update() != null) {
                scanExpressionForLiterals(forIr.update(), literals, currentFunction);
            }
            scanStatementForLiterals(forIr.body(), literals, currentFunction);
        } else if (statement instanceof ReturnIr returnIr) {
            if (returnIr.expression() != null) {
                scanExpressionForLiterals(returnIr.expression(), literals, currentFunction);
            }
        } else if (statement instanceof ExpressionStatementIr expressionStatement) {
            if (expressionStatement.expression() != null) {
                scanExpressionForLiterals(expressionStatement.expression(), literals, currentFunction);
            }
        } else if (statement instanceof VariableDeclarationStatementIr declarationStatement) {
            for (VariableInitIr declaration : declarationStatement.declarations()) {
                scanInitializerForLiterals(declaration.initializer(), literals, currentFunction);
            }
        }
    }

    private void scanForInitializerForLiterals(ForInitializerIr initializer, LiteralPool literals, String currentFunction) {
        if (initializer instanceof ExpressionForInitializerIr expressionInitializer) {
            scanExpressionForLiterals(expressionInitializer.expression(), literals, currentFunction);
        } else if (initializer instanceof VariableDeclarationForInitializerIr declarationInitializer) {
            for (VariableInitIr declaration : declarationInitializer.declarations()) {
                scanInitializerForLiterals(declaration.initializer(), literals, currentFunction);
            }
        }
    }

    private void scanInitializerForLiterals(InitializerIr initializer, LiteralPool literals, String currentFunction) {
        if (initializer == null) {
            return;
        }
        if (initializer instanceof ExpressionInitializerIr expressionInitializer) {
            scanExpressionForLiterals(expressionInitializer.expression(), literals, currentFunction);
        } else if (initializer instanceof InitializerListIr listInitializer) {
            for (InitializerIr nested : listInitializer.initializers()) {
                scanInitializerForLiterals(nested, literals, currentFunction);
            }
        } else if (initializer instanceof PatternInitializerIr) {
            // No literals to scan
        }
    }

    private void scanGlobalInitializerForLiterals(GlobalIr global, LiteralPool literals) {
        if (global.initializer() instanceof ExpressionInitializerIr expressionInitializer
            && expressionInitializer.expression() instanceof StringLiteralIr
            && isCharArray(global.type())) {
            return;
        }
        scanInitializerForLiterals(global.initializer(), literals, null);
    }

    private void scanExpressionForLiterals(ExpressionIr expression, LiteralPool literals, String currentFunction) {
        if (expression instanceof StringLiteralIr stringLiteral) {
            String sym = literals.intern(stringLiteral.lexeme()).symbol();
            if (currentFunction != null) {
                literalFunctionUsers.computeIfAbsent(sym, k -> new HashSet<>()).add(currentFunction);
            } else {
                literalReferencedByGlobalInit.add(sym);
            }
        } else if (expression instanceof UnaryIr unary) {
            scanExpressionForLiterals(unary.operand(), literals, currentFunction);
        } else if (expression instanceof BinaryIr binary) {
            scanExpressionForLiterals(binary.left(), literals, currentFunction);
            scanExpressionForLiterals(binary.right(), literals, currentFunction);
        } else if (expression instanceof AssignmentIr assignment) {
            scanExpressionForLiterals(assignment.target(), literals, currentFunction);
            scanExpressionForLiterals(assignment.value(), literals, currentFunction);
        } else if (expression instanceof CallIr call) {
            for (ExpressionIr argument : call.arguments()) {
                scanExpressionForLiterals(argument, literals, currentFunction);
            }
        } else if (expression instanceof IndexIr index) {
            scanExpressionForLiterals(index.target(), literals, currentFunction);
            scanExpressionForLiterals(index.index(), literals, currentFunction);
        } else if (expression instanceof MemberAccessIr memberAccess) {
            scanExpressionForLiterals(memberAccess.target(), literals, currentFunction);
        } else if (expression instanceof CommaIr comma) {
            for (ExpressionIr nested : comma.expressions()) {
                scanExpressionForLiterals(nested, literals, currentFunction);
            }
        } else if (expression instanceof PostfixIr postfix) {
            scanExpressionForLiterals(postfix.operand(), literals, currentFunction);
        }
    }

    private byte[] lowerGlobalInitializer(GlobalIr global, int storageSize, Map<String, Integer> symbolAddresses) {
        byte[] bytes = new byte[storageSize];
        if (global.initializer() == null) {
            return bytes;
        }
        writeGlobalInitializer(global.type(), global.initializer(), bytes, 0, symbolAddresses);
        return bytes;
    }

    private void writeGlobalInitializer(
        IrType targetType,
        InitializerIr initializer,
        byte[] bytes,
        int offset,
        Map<String, Integer> symbolAddresses
    ) {
        if (initializer instanceof PatternInitializerIr patternInitializer) {
            byte[] data = patternInitializer.data();
            int copyLen = Math.min(data.length, storageSize(targetType));
            System.arraycopy(data, 0, bytes, offset, copyLen);
            return;
        }

        if (initializer instanceof ExpressionInitializerIr expressionInitializer) {
            if (isArray(targetType)) {
                if (isCharArray(targetType) && expressionInitializer.expression() instanceof StringLiteralIr stringLiteral) {
                    byte[] encoded = decodeStringLiteral(stringLiteral.lexeme()).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                    if (encoded.length > storageSize(targetType)) {
                        throw new UnsupportedOperationException("String initializer is too large for array");
                    }
                    System.arraycopy(encoded, 0, bytes, offset, encoded.length);
                    if (encoded.length < storageSize(targetType)) {
                        bytes[offset + encoded.length] = 0;
                    }
                    return;
                }
                throw new UnsupportedOperationException("Array initializer requires a brace list or string literal");
            }
            writeScalar(bytes, offset, targetType, evaluateConstantExpression(expressionInitializer.expression(), symbolAddresses));
            return;
        }

        if (!isArray(targetType)) {
            throw new UnsupportedOperationException("Brace initializer requires an array type");
        }

        InitializerListIr initializerList = (InitializerListIr) initializer;
        IrType elementType = elementType(targetType);
        int elementCount = targetType.arrayLengths().get(0);
        if (initializerList.initializers().size() > elementCount) {
            throw new UnsupportedOperationException("Too many initializers for array");
        }
        int elementSize = storageSize(elementType);
        for (int i = 0; i < initializerList.initializers().size(); i++) {
            writeGlobalInitializer(elementType, initializerList.initializers().get(i), bytes, offset + (i * elementSize), symbolAddresses);
        }
    }

    private int evaluateConstantExpression(ExpressionIr expression, Map<String, Integer> symbolAddresses) {
        if (expression instanceof IntegerLiteralIr integerLiteral) {
            return parseNumeric(integerLiteral.lexeme());
        }
        if (expression instanceof CharacterLiteralIr characterLiteral) {
            return parseCharacter(characterLiteral.lexeme());
        }
        if (expression instanceof BooleanLiteralIr booleanLiteral) {
            return booleanLiteral.value() ? 1 : 0;
        }
        if (expression instanceof StringLiteralIr stringLiteral) {
            return symbolAddresses.get(literalSymbol(stringLiteral.lexeme()));
        }
        if (expression instanceof ReferenceIr reference) {
            Integer symbolAddress = symbolAddresses.get(reference.name());
            if (symbolAddress == null) {
                throw new UnsupportedOperationException("Unsupported global initializer reference " + reference.name());
            }
            if (reference.kind() == ReferenceKind.FUNCTION || isArray(reference.type()) || reference.type().pointerDepth() > 0) {
                return symbolAddress;
            }
            throw new UnsupportedOperationException("Scalar global references are not constant initializers");
        }
        if (expression instanceof UnaryIr unary) {
            return switch (unary.operator()) {
                case "+" -> evaluateConstantExpression(unary.operand(), symbolAddresses);
                case "-" -> -evaluateConstantExpression(unary.operand(), symbolAddresses);
                case "~" -> ~evaluateConstantExpression(unary.operand(), symbolAddresses);
                case "&" -> evaluateAddressConstant(unary.operand(), symbolAddresses);
                default -> throw new UnsupportedOperationException("Unsupported constant unary operator " + unary.operator());
            };
        }
        if (expression instanceof BinaryIr binary) {
            int left = evaluateConstantExpression(binary.left(), symbolAddresses);
            int right = evaluateConstantExpression(binary.right(), symbolAddresses);
            return switch (binary.operator()) {
                case "+" -> left + right;
                case "-" -> left - right;
                case "*" -> left * right;
                case "/" -> right == 0 ? 0 : left / right;
                case "%" -> right == 0 ? 0 : left % right;
                case "&" -> left & right;
                case "|" -> left | right;
                case "^" -> left ^ right;
                case "<<" -> left << right;
                case ">>" -> left >> right;
                default -> throw new UnsupportedOperationException("Unsupported global initializer binary operator " + binary.operator());
            };
        }
        if (expression instanceof PostfixIr) {
            throw new UnsupportedOperationException("Increment/decrement operators are not valid in global initializers");
        }
        if (expression instanceof SizeofIr sizeofIr) {
            return storageSize(sizeofIr.sizeofType());
        }
        throw new UnsupportedOperationException("Unsupported global initializer expression");
    }

    private int evaluateAddressConstant(ExpressionIr expression, Map<String, Integer> symbolAddresses) {
        if (expression instanceof ReferenceIr reference) {
            Integer symbolAddress = symbolAddresses.get(reference.name());
            if (symbolAddress == null) {
                throw new UnsupportedOperationException("Unsupported address constant " + reference.name());
            }
            return symbolAddress;
        }
        throw new UnsupportedOperationException("Unsupported address constant expression");
    }

    private void writeScalar(byte[] bytes, int offset, IrType type, int value) {
        int width = storageSize(type);
        if (width == 1) {
            bytes[offset] = (byte) (value & 0xFF);
            return;
        }
        if (width == 2) {
            bytes[offset] = (byte) ((value >>> 8) & 0xFF);
            bytes[offset + 1] = (byte) (value & 0xFF);
            return;
        }
        throw new UnsupportedOperationException("Global initializer width not yet supported");
    }

    private int storageSize(IrType type) {
        if (!type.arrayLengths().isEmpty()) {
            int count = 1;
            for (Integer extent : type.arrayLengths()) {
                count *= extent;
            }
            return count * elementSize(new IrType(type.name(), type.aggregateKind(), type.pointerDepth(), List.of(), type.handleTarget(), type.funcptrReturnType(), type.funcptrParamTypes()));
        }
        return elementSize(type);
    }

    private boolean isHandle(IrType type) {
        return type.pointerDepth() == 0 && !isArray(type) && type.aggregateKind() == null && type.name().equals("handle");
    }

    private boolean isFuncPtr(IrType type) {
        return type.pointerDepth() == 0 && !isArray(type) && type.aggregateKind() == null && type.name().equals("funcptr");
    }

    private boolean isDouble(IrType type) {
        return type.pointerDepth() == 0 && !isArray(type) && type.aggregateKind() == null && type.name().equals("double");
    }

    private static int heapIntrinsicDispatch(String name) {
        return switch (name) {
            case "sams_malloc" -> FC_CC_MALLOC_DISPATCH;
            case "sams_calloc" -> FC_CC_CALLOC_DISPATCH;
            case "sams_free" -> FC_CC_FREE_DISPATCH;
            default -> -1;
        };
    }

    private int elementSize(IrType type) {
        if (isAggregateValue(type)) {
            return aggregateLayout(type).size();
        }
        if (isHandle(type)) {
            return 4;
        }
        if (isFuncPtr(type)) {
            return 4;
        }
        if (type.pointerDepth() > 0) {
            return 2;
        }
        return switch (type.name()) {
            case "char" -> 1;
            case "double" -> 8;
            case "void" -> 0;
            default -> 2;
        };
    }

    private int storageAlignment(IrType type) {
        if (!type.arrayLengths().isEmpty()) {
            return storageAlignment(elementType(type));
        }
        if (isAggregateValue(type)) {
            return aggregateLayout(type).alignment();
        }
        return elementSize(type) >= 2 ? 2 : 1;
    }

    private static int align(int value, int alignment) {
        if (alignment <= 1) {
            return value;
        }
        int mask = alignment - 1;
        return (value + mask) & ~mask;
    }

    private boolean isArray(IrType type) {
        return !type.arrayLengths().isEmpty();
    }

    private boolean isCharArray(IrType type) {
        return isArray(type) && type.pointerDepth() == 0 && type.aggregateKind() == null && type.name().equals("char");
    }

    private boolean isNumeric(IrType type) {
        return type.aggregateKind() == null
            && type.handleTarget() == null
            && type.pointerDepth() == 0
            && !isArray(type)
            && (type.name().equals("int") || type.name().equals("char") || type.name().equals("bool") || type.name().equals("double"));
    }

    private boolean isPointerLike(IrType type) {
        return type.pointerDepth() > 0 || isArray(type) || isHandle(type) || isFuncPtr(type);
    }

    private boolean isAggregateValue(IrType type) {
        return type.aggregateKind() != null && type.pointerDepth() == 0 && !isArray(type);
    }

    private boolean isByteSized(IrType type) {
        return !isArray(type) && !isAggregateValue(type) && type.pointerDepth() == 0 && type.aggregateKind() == null && type.name().equals("char");
    }

    private IrType decayIfNeeded(IrType type) {
        if (!isArray(type)) {
            return type;
        }
        return new IrType(type.name(), type.aggregateKind(), type.pointerDepth() + 1, List.of(), type.handleTarget(), type.funcptrReturnType(), type.funcptrParamTypes());
    }

    private IrType elementType(IrType type) {
        if (isArray(type)) {
            if (type.arrayLengths().size() == 1) {
                return new IrType(type.name(), type.aggregateKind(), type.pointerDepth(), List.of(), type.handleTarget(), type.funcptrReturnType(), type.funcptrParamTypes());
            }
            return new IrType(type.name(), type.aggregateKind(), type.pointerDepth(), type.arrayLengths().subList(1, type.arrayLengths().size()), type.handleTarget(), type.funcptrReturnType(), type.funcptrParamTypes());
        }
        if (type.pointerDepth() > 0) {
            return new IrType(type.name(), type.aggregateKind(), type.pointerDepth() - 1, List.of(), type.handleTarget(), type.funcptrReturnType(), type.funcptrParamTypes());
        }
        if (isHandle(type)) {
            if (type.handleTarget() != null) {
                return type.handleTarget();
            }
            return new IrType("char", 0, List.of());
        }
        throw new IllegalStateException("Type is not indexable");
    }

    private IrType addressOf(IrType type) {
        return new IrType(type.name(), type.aggregateKind(), type.pointerDepth() + 1, List.of(), type.handleTarget(), type.funcptrReturnType(), type.funcptrParamTypes());
    }

    private static int parseNumeric(String lexeme) {
        if (lexeme.startsWith("0x") || lexeme.startsWith("0X")) {
            return Integer.parseInt(lexeme.substring(2), 16);
        }
        return Integer.parseInt(lexeme);
    }

    private static int parseCharacter(String lexeme) {
        if (lexeme.length() == 3) {
            return lexeme.charAt(1);
        }
        char escaped = lexeme.charAt(2);
        return switch (escaped) {
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case '\\' -> '\\';
            case '\'' -> '\'';
            case '0' -> 0;
            default -> escaped;
        };
    }

    private static String decodeStringLiteral(String lexeme) {
        StringBuilder decoded = new StringBuilder();
        for (int i = 1; i < lexeme.length() - 1; i++) {
            char c = lexeme.charAt(i);
            if (c == '\\') {
                char escaped = lexeme.charAt(++i);
                decoded.append(switch (escaped) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    case 't' -> '\t';
                    case '\\' -> '\\';
                    case '\'' -> '\'';
                    case '"' -> '"';
                    case '0' -> '\0';
                    default -> escaped;
                });
            } else {
                decoded.append(c);
            }
        }
        return decoded.toString();
    }

    private static String literalSymbol(String lexeme) {
        return "$lit$" + Integer.toHexString(lexeme.hashCode());
    }

    private static String patternSymbol(String varName) {
        return "$pat$" + varName;
    }

    private static String dataPageSamsSymbol(int dataPageId) {
        return "$$samsPage_" + dataPageId;
    }

    private boolean returnsAddressAsValue(IrType type) {
        return isArray(type) || isHandle(type) || isFuncPtr(type);
    }

    private IrType memberType(IrType aggregateType, String member) {
        AggregateMemberLayout memberLayout = aggregateLayout(aggregateType).membersByName().get(member);
        if (memberLayout == null) {
            throw new IllegalStateException("Unknown member '" + member + "' on " + aggregateType.describe());
        }
        return memberLayout.type();
    }

    private int memberOffset(IrType aggregateType, String member) {
        AggregateMemberLayout memberLayout = aggregateLayout(aggregateType).membersByName().get(member);
        if (memberLayout == null) {
            throw new IllegalStateException("Unknown member '" + member + "' on " + aggregateType.describe());
        }
        return memberLayout.offset();
    }

    private AggregateLayoutInfo aggregateLayout(IrType type) {
        if (type.aggregateKind() == null) {
            throw new IllegalStateException("Type is not an aggregate: " + type.describe());
        }
        AggregateKey key = new AggregateKey(type.aggregateKind(), type.name());
        AggregateLayoutInfo cached = aggregateLayouts.get(key);
        if (cached != null) {
            return cached;
        }
        if (!aggregateLayoutInProgress.add(key)) {
            throw new UnsupportedOperationException("Recursive aggregate layout is not supported for " + key.describe());
        }

        AggregateTypeIr aggregate = aggregateTypes.get(key);
        if (aggregate == null) {
            throw new IllegalStateException("Unknown aggregate type " + key.describe());
        }

        int alignment = 1;
        int size = 0;
        int runningOffset = 0;
        Map<String, AggregateMemberLayout> membersByName = new LinkedHashMap<>();
        for (ModuleIr.AggregateMemberIr member : aggregate.members()) {
            int memberAlignment = storageAlignment(member.type());
            int memberSize = storageSize(member.type());
            alignment = Math.max(alignment, memberAlignment);

            int memberOffset;
            if (aggregate.kind() == AggregateKind.STRUCT) {
                runningOffset = align(runningOffset, memberAlignment);
                memberOffset = runningOffset;
                runningOffset += memberSize;
                size = runningOffset;
            } else {
                memberOffset = 0;
                size = Math.max(size, memberSize);
            }

            membersByName.put(member.name(), new AggregateMemberLayout(member.name(), member.type(), memberOffset));
        }

        size = align(size, alignment);
        AggregateLayoutInfo layout = new AggregateLayoutInfo(key, size, alignment, Map.copyOf(membersByName));
        aggregateLayouts.put(key, layout);
        aggregateLayoutInProgress.remove(key);
        return layout;
    }

    private final class FunctionEmitter {
        private final FunctionIr function;
        private final FunctionBuilder builder;
        private final Map<String, Tms9900Module.NativeImport> importsByName;
        private final Map<String, FunctionIr> functionsByName;
        private final Map<String, GlobalIr> globalsByName;
        private final Map<String, Integer> symbolDataPages;
        private final Map<String, Integer> adapterAddrs;
        private final Map<String, Integer> parameterOffsets = new LinkedHashMap<>();
        private final Map<String, Integer> localOffsets = new LinkedHashMap<>();
        private final Map<String, Integer> variableRegisters = new LinkedHashMap<>();
        private final Map<String, Integer> constantLocalValues = new HashMap<>();
        private final Set<String> addressTakenVars = new HashSet<>();
        private final Set<String> patternLocalNames = new HashSet<>();
        private final Deque<Label> breakStack = new ArrayDeque<>();
        private final Deque<Label> continueStack = new ArrayDeque<>();
        private final Deque<SwitchDispatch> switchStack = new ArrayDeque<>();
        private final int frameSize;
        private final int pageSaveFrameOffset;
        private final int primaryDataPageId;
        private final boolean needsPageSave;
        private final boolean isLeaf;
        private final Set<String> referencedParams;
        private final Set<Integer> calleeSavedUsed = new LinkedHashSet<>();
        private final Map<Integer, Integer> calleeSavedOffsets = new LinkedHashMap<>();
        private int calleeSavedDepth14;
        private boolean fcDispatchLoaded;
        private static final int[] REG_ALLOC_POOL = {4, 5, 6, 7, 3};
        private int currentMappedPage;

        private FunctionEmitter(
            FunctionIr function,
            FunctionBuilder builder,
            Map<String, Tms9900Module.NativeImport> importsByName,
            Map<String, FunctionIr> functionsByName,
            Map<String, GlobalIr> globalsByName,
            Map<String, Integer> symbolDataPages,
            FunctionDataPageInfo pageInfo,
            Map<String, Integer> adapterAddrs
        ) {
            this.function = function;
            this.builder = builder;
            this.importsByName = importsByName;
            this.functionsByName = functionsByName;
            this.globalsByName = globalsByName;
            this.symbolDataPages = symbolDataPages;
            this.adapterAddrs = adapterAddrs;
            this.primaryDataPageId = pageInfo.primaryPage();
            this.needsPageSave = pageInfo.needsPageSave();
            this.currentMappedPage = needsPageSave
                ? (primaryDataPageId >= RESIDENT_DATA_PAGE_COUNT ? primaryDataPageId : 0)
                : 0;

            this.isLeaf = !containsCalls(function.body());
            this.referencedParams = collectReferencedParams(function.body());
            collectConstantLocalValues(function.body());

            if (needsPageSave) {
                useCalleeSaved(REG_SAMS);
            }
            if (containsBinaryNeedingTemp(function.body())) {
                useCalleeSaved(REG_WORK2);
            }
            if (containsFcApiCalls(function.body())) {
                useCalleeSaved(REG_FC_DISPATCH);
            }

            // Compute frame layout — only allocate space for referenced parameters
            int savedRegsSize = calleeSavedUsed.size() * 2;
            int offset = 2 + savedRegsSize;
            for (ParameterIr parameter : function.parameters()) {
                if (referencedParams.contains(parameter.name())) {
                    IrType parameterType = parameterStorageType(parameter.type());
                    offset = align(offset, storageAlignment(parameterType));
                    parameterOffsets.put(parameter.name(), offset);
                    offset += storageSize(parameterType);
                } else {
                    parameterOffsets.put(parameter.name(), -1);
                }
            }
            for (LocalIr local : function.locals()) {
                offset = align(offset, storageAlignment(local.type()));
                localOffsets.put(local.name(), offset);
                offset += storageSize(local.type());
            }
            int baseFrameSize = Math.max(2, align(offset, 2));
            if (needsPageSave) {
                this.frameSize = baseFrameSize + 2;
                this.pageSaveFrameOffset = this.frameSize - 2;
            } else {
                this.frameSize = baseFrameSize;
                this.pageSaveFrameOffset = -1;
            }

            int fpOffset = 2;
            for (int reg : calleeSavedUsed.stream().sorted().toList()) {
                calleeSavedOffsets.put(reg, fpOffset);
                fpOffset += 2;
            }

            // ---- Register allocation for locals and parameters ----
            // Only in leaf functions (no calls): no spill/restore overhead needed
            if (isLeaf) {
                collectAddressTakenVars(function.body());
                int nextRegSlot = 0;
                for (ParameterIr parameter : function.parameters()) {
                    if (!referencedParams.contains(parameter.name())) continue;
                    if (addressTakenVars.contains(parameter.name())) continue;
                    if (!isRegisterAllocCandidate(parameter.type())) continue;
                    if (nextRegSlot < REG_ALLOC_POOL.length) {
                        variableRegisters.put(parameter.name(), REG_ALLOC_POOL[nextRegSlot++]);
                    }
                }
                for (LocalIr local : function.locals()) {
                    if (addressTakenVars.contains(local.name())) continue;
                    if (!isRegisterAllocCandidate(local.type())) continue;
                    if (nextRegSlot < REG_ALLOC_POOL.length) {
                        variableRegisters.put(local.name(), REG_ALLOC_POOL[nextRegSlot++]);
                    }
                }
            }
        }

        private void collectConstantLocalValues(BlockIr body) {
            collectConstantLocalDeclarations(body);
            removeReassignedLocalConstants(body);
        }

        private void collectConstantLocalDeclarations(StatementIr statement) {
            if (statement instanceof BlockIr block) {
                for (StatementIr nested : block.statements()) {
                    collectConstantLocalDeclarations(nested);
                }
                return;
            }
            if (statement instanceof VariableDeclarationStatementIr declarationStatement) {
                for (VariableInitIr declaration : declarationStatement.declarations()) {
                    if (declaration.initializer() instanceof ExpressionInitializerIr expressionInitializer) {
                        Integer value = constantInteger(expressionInitializer.expression());
                        if (value != null) {
                            constantLocalValues.put(declaration.name(), value);
                        }
                    }
                }
                return;
            }
            if (statement instanceof IfIr ifIr) {
                collectConstantLocalDeclarations(ifIr.thenBranch());
                if (ifIr.elseBranch() != null) collectConstantLocalDeclarations(ifIr.elseBranch());
                return;
            }
            if (statement instanceof WhileIr whileIr) { collectConstantLocalDeclarations(whileIr.body()); return; }
            if (statement instanceof ForIr forIr) { collectConstantLocalDeclarations(forIr.body()); return; }
            if (statement instanceof SwitchIr switchIr) { collectConstantLocalDeclarations(switchIr.body()); return; }
            if (statement instanceof CaseIr caseIr) { collectConstantLocalDeclarations(caseIr.statement()); return; }
            if (statement instanceof DefaultIr defaultIr) { collectConstantLocalDeclarations(defaultIr.statement()); }
        }

        private void removeReassignedLocalConstants(StatementIr statement) {
            if (statement instanceof BlockIr block) {
                for (StatementIr nested : block.statements()) {
                    removeReassignedLocalConstants(nested);
                }
                return;
            }
            if (statement instanceof IfIr ifIr) {
                removeReassignedLocalConstants(ifIr.thenBranch());
                if (ifIr.elseBranch() != null) removeReassignedLocalConstants(ifIr.elseBranch());
                removeReassignedLocalConstants(ifIr.condition());
                return;
            }
            if (statement instanceof WhileIr whileIr) {
                removeReassignedLocalConstants(whileIr.condition());
                removeReassignedLocalConstants(whileIr.body());
                return;
            }
            if (statement instanceof ForIr forIr) {
                if (forIr.condition() != null) removeReassignedLocalConstants(forIr.condition());
                if (forIr.update() != null) removeReassignedLocalConstants(forIr.update());
                removeReassignedLocalConstants(forIr.body());
                return;
            }
            if (statement instanceof SwitchIr switchIr) {
                removeReassignedLocalConstants(switchIr.expression());
                removeReassignedLocalConstants(switchIr.body());
                return;
            }
            if (statement instanceof CaseIr caseIr) { removeReassignedLocalConstants(caseIr.statement()); return; }
            if (statement instanceof DefaultIr defaultIr) { removeReassignedLocalConstants(defaultIr.statement()); return; }
            if (statement instanceof ReturnIr returnIr && returnIr.expression() != null) {
                removeReassignedLocalConstants(returnIr.expression());
                return;
            }
            if (statement instanceof ExpressionStatementIr expressionStatement && expressionStatement.expression() != null) {
                removeReassignedLocalConstants(expressionStatement.expression());
                return;
            }
            if (statement instanceof VariableDeclarationStatementIr declarationStatement) {
                for (VariableInitIr declaration : declarationStatement.declarations()) {
                    if (declaration.initializer() instanceof ExpressionInitializerIr expressionInitializer) {
                        removeReassignedLocalConstants(expressionInitializer.expression());
                    }
                }
            }
        }

        private void removeReassignedLocalConstants(ExpressionIr expression) {
            if (expression instanceof AssignmentIr assignment) {
                if (assignment.target() instanceof ReferenceIr ref && ref.kind() == ReferenceKind.LOCAL) {
                    constantLocalValues.remove(ref.name());
                }
                removeReassignedLocalConstants(assignment.target());
                removeReassignedLocalConstants(assignment.value());
                return;
            }
            if (expression instanceof UnaryIr unary) {
                if (unary.operator().equals("&")
                    && unary.operand() instanceof ReferenceIr ref && ref.kind() == ReferenceKind.LOCAL) {
                    constantLocalValues.remove(ref.name());
                }
                if ((unary.operator().equals("++") || unary.operator().equals("--"))
                    && unary.operand() instanceof ReferenceIr ref && ref.kind() == ReferenceKind.LOCAL) {
                    constantLocalValues.remove(ref.name());
                }
                removeReassignedLocalConstants(unary.operand());
                return;
            }
            if (expression instanceof PostfixIr postfix) {
                if (postfix.operand() instanceof ReferenceIr ref && ref.kind() == ReferenceKind.LOCAL) {
                    constantLocalValues.remove(ref.name());
                }
                removeReassignedLocalConstants(postfix.operand());
                return;
            }
            if (expression instanceof BinaryIr binary) {
                removeReassignedLocalConstants(binary.left());
                removeReassignedLocalConstants(binary.right());
                return;
            }
            if (expression instanceof CastIr cast) { removeReassignedLocalConstants(cast.expression()); return; }
            if (expression instanceof IndexIr index) {
                removeReassignedLocalConstants(index.target());
                removeReassignedLocalConstants(index.index());
                return;
            }
            if (expression instanceof MemberAccessIr memberAccess) { removeReassignedLocalConstants(memberAccess.target()); return; }
            if (expression instanceof CallIr call) {
                for (ExpressionIr arg : call.arguments()) removeReassignedLocalConstants(arg);
                return;
            }
            if (expression instanceof IndirectCallIr indirectCall) {
                removeReassignedLocalConstants(indirectCall.callee());
                for (ExpressionIr arg : indirectCall.arguments()) removeReassignedLocalConstants(arg);
                return;
            }
            if (expression instanceof CommaIr comma) {
                for (ExpressionIr nested : comma.expressions()) removeReassignedLocalConstants(nested);
            }
        }

        private boolean isRegisterAllocCandidate(IrType type) {
            return type.pointerDepth() == 0 && type.arrayLengths().isEmpty()
                && type.aggregateKind() == null && type.handleTarget() == null
                && type.funcptrReturnType() == null
                && (type.name().equals("int") || type.name().equals("char")
                    || type.name().equals("bool"))
                || (type.pointerDepth() > 0 && !isArray(type));
        }

        private void collectAddressTakenVars(BlockIr body) {
            for (StatementIr stmt : body.statements()) {
                collectAddressTakenInStatement(stmt);
            }
        }

        private void collectAddressTakenInStatement(StatementIr stmt) {
            if (stmt instanceof BlockIr b) { for (StatementIr s : b.statements()) collectAddressTakenInStatement(s); return; }
            if (stmt instanceof IfIr i) { collectAddressTakenInExpr(i.condition()); collectAddressTakenInStatement(i.thenBranch()); if (i.elseBranch() != null) collectAddressTakenInStatement(i.elseBranch()); return; }
            if (stmt instanceof SwitchIr s) { collectAddressTakenInExpr(s.expression()); collectAddressTakenInStatement(s.body()); return; }
            if (stmt instanceof CaseIr c) { collectAddressTakenInStatement(c.statement()); return; }
            if (stmt instanceof DefaultIr d) { collectAddressTakenInStatement(d.statement()); return; }
            if (stmt instanceof WhileIr w) { collectAddressTakenInExpr(w.condition()); collectAddressTakenInStatement(w.body()); return; }
            if (stmt instanceof ForIr f) { if (f.condition() != null) collectAddressTakenInExpr(f.condition()); if (f.update() != null) collectAddressTakenInExpr(f.update()); collectAddressTakenInStatement(f.body()); return; }
            if (stmt instanceof ReturnIr r) { if (r.expression() != null) collectAddressTakenInExpr(r.expression()); return; }
            if (stmt instanceof ExpressionStatementIr es) { collectAddressTakenInExpr(es.expression()); return; }
            if (stmt instanceof VariableDeclarationStatementIr vds) {
                for (VariableInitIr v : vds.declarations()) {
                    if (v.initializer() instanceof ExpressionInitializerIr ei) collectAddressTakenInExpr(ei.expression());
                }
            }
        }

        private void collectAddressTakenInExpr(ExpressionIr expr) {
            if (expr instanceof UnaryIr u && u.operator().equals("&") && u.operand() instanceof ReferenceIr ref) {
                addressTakenVars.add(ref.name());
                return;
            }
            if (expr instanceof UnaryIr u) { collectAddressTakenInExpr(u.operand()); return; }
            if (expr instanceof BinaryIr b) { collectAddressTakenInExpr(b.left()); collectAddressTakenInExpr(b.right()); return; }
            if (expr instanceof PostfixIr p) { collectAddressTakenInExpr(p.operand()); return; }
            if (expr instanceof AssignmentIr a) { collectAddressTakenInExpr(a.target()); collectAddressTakenInExpr(a.value()); return; }
            if (expr instanceof CastIr c) { collectAddressTakenInExpr(c.expression()); return; }
            if (expr instanceof IndexIr i) { collectAddressTakenInExpr(i.target()); collectAddressTakenInExpr(i.index()); return; }
            if (expr instanceof MemberAccessIr m) { collectAddressTakenInExpr(m.target()); return; }
            if (expr instanceof CallIr c) { for (ExpressionIr a : c.arguments()) collectAddressTakenInExpr(a); return; }
            if (expr instanceof IndirectCallIr ic) { collectAddressTakenInExpr(ic.callee()); for (ExpressionIr a : ic.arguments()) collectAddressTakenInExpr(a); return; }
            if (expr instanceof CommaIr cm) { for (ExpressionIr e : cm.expressions()) collectAddressTakenInExpr(e); return; }
        }

        private boolean containsCalls(BlockIr body) {
            for (StatementIr stmt : body.statements()) {
                if (statementContainsCalls(stmt)) return true;
            }
            return false;
        }

        private boolean statementContainsCalls(StatementIr stmt) {
            if (stmt instanceof BlockIr b) {
                return containsCalls(b);
            }
            if (stmt instanceof IfIr i) {
                return expressionContainsCalls(i.condition())
                    || statementContainsCalls(i.thenBranch())
                    || (i.elseBranch() != null && statementContainsCalls(i.elseBranch()));
            }
            if (stmt instanceof SwitchIr s) {
                return expressionContainsCalls(s.expression())
                    || statementContainsCalls(s.body());
            }
            if (stmt instanceof CaseIr c) {
                return statementContainsCalls(c.statement());
            }
            if (stmt instanceof DefaultIr d) {
                return statementContainsCalls(d.statement());
            }
            if (stmt instanceof WhileIr w) {
                return expressionContainsCalls(w.condition())
                    || statementContainsCalls(w.body());
            }
            if (stmt instanceof ForIr f) {
                return (f.condition() != null && expressionContainsCalls(f.condition()))
                    || (f.update() != null && expressionContainsCalls(f.update()))
                    || statementContainsCalls(f.body());
            }
            if (stmt instanceof ReturnIr r) {
                return r.expression() != null && expressionContainsCalls(r.expression());
            }
            if (stmt instanceof ExpressionStatementIr es) {
                return expressionContainsCalls(es.expression());
            }
            if (stmt instanceof VariableDeclarationStatementIr vds) {
                for (VariableInitIr v : vds.declarations()) {
                    if (initializerContainsCalls(v.initializer())) return true;
                }
            }
            return false;
        }

        private boolean expressionContainsCalls(ExpressionIr expr) {
            if (expr instanceof CallIr || expr instanceof IndirectCallIr) return true;
            if (expr instanceof UnaryIr u) return expressionContainsCalls(u.operand());
            if (expr instanceof PostfixIr p) return expressionContainsCalls(p.operand());
            if (expr instanceof BinaryIr b) {
                IrType leftType = valueType(b.left());
                IrType rightType = valueType(b.right());
                if (isDouble(leftType) || isDouble(rightType)) return true;
                return expressionContainsCalls(b.left()) || expressionContainsCalls(b.right());
            }
            if (expr instanceof AssignmentIr a) return expressionContainsCalls(a.target()) || expressionContainsCalls(a.value());
            if (expr instanceof IndexIr i) return expressionContainsCalls(i.target()) || expressionContainsCalls(i.index());
            if (expr instanceof MemberAccessIr m) return expressionContainsCalls(m.target());
            if (expr instanceof CommaIr cm) {
                for (ExpressionIr e : cm.expressions()) {
                    if (expressionContainsCalls(e)) return true;
                }
            }
            if (expr instanceof CastIr c) {
                if (!isDouble(valueType(c.expression())) && isDouble(c.targetType())) return true;
                return expressionContainsCalls(c.expression());
            }
            return false;
        }

        private boolean initializerContainsCalls(InitializerIr init) {
            if (init instanceof ExpressionInitializerIr e) return expressionContainsCalls(e.expression());
            if (init instanceof InitializerListIr list) {
                for (InitializerIr nested : list.initializers()) {
                    if (initializerContainsCalls(nested)) return true;
                }
            }
            return false;
        }

        private static boolean containsBinaryNeedingTemp(BlockIr body) {
            for (StatementIr stmt : body.statements()) {
                if (statementNeedsBinaryTemp(stmt)) return true;
            }
            return false;
        }

        private static boolean statementNeedsBinaryTemp(StatementIr stmt) {
            if (stmt instanceof BlockIr b) {
                return containsBinaryNeedingTemp(b);
            }
            if (stmt instanceof IfIr i) {
                return expressionNeedsBinaryTemp(i.condition())
                    || statementNeedsBinaryTemp(i.thenBranch())
                    || (i.elseBranch() != null && statementNeedsBinaryTemp(i.elseBranch()));
            }
            if (stmt instanceof SwitchIr s) {
                return expressionNeedsBinaryTemp(s.expression())
                    || statementNeedsBinaryTemp(s.body());
            }
            if (stmt instanceof CaseIr c) {
                return statementNeedsBinaryTemp(c.statement());
            }
            if (stmt instanceof DefaultIr d) {
                return statementNeedsBinaryTemp(d.statement());
            }
            if (stmt instanceof WhileIr w) {
                return expressionNeedsBinaryTemp(w.condition())
                    || statementNeedsBinaryTemp(w.body());
            }
            if (stmt instanceof ForIr f) {
                return (f.condition() != null && expressionNeedsBinaryTemp(f.condition()))
                    || (f.update() != null && expressionNeedsBinaryTemp(f.update()))
                    || statementNeedsBinaryTemp(f.body());
            }
            if (stmt instanceof ReturnIr r) {
                return r.expression() != null && expressionNeedsBinaryTemp(r.expression());
            }
            if (stmt instanceof ExpressionStatementIr es) {
                return expressionNeedsBinaryTemp(es.expression());
            }
            if (stmt instanceof VariableDeclarationStatementIr vds) {
                for (VariableInitIr v : vds.declarations()) {
                    if (initializerNeedsBinaryTemp(v.initializer())) return true;
                }
            }
            return false;
        }

        private static boolean expressionNeedsBinaryTemp(ExpressionIr expr) {
            if (expr instanceof BinaryIr b) {
                return binaryNeedsTemp(b)
                    || expressionNeedsBinaryTemp(b.left())
                    || expressionNeedsBinaryTemp(b.right());
            }
            if (expr instanceof UnaryIr u) return expressionNeedsBinaryTemp(u.operand());
            if (expr instanceof PostfixIr p) return expressionNeedsBinaryTemp(p.operand());
            if (expr instanceof AssignmentIr a) return expressionNeedsBinaryTemp(a.target()) || expressionNeedsBinaryTemp(a.value());
            if (expr instanceof IndexIr i) return expressionNeedsBinaryTemp(i.target()) || expressionNeedsBinaryTemp(i.index());
            if (expr instanceof MemberAccessIr m) return expressionNeedsBinaryTemp(m.target());
            if (expr instanceof CommaIr cm) {
                for (ExpressionIr e : cm.expressions()) {
                    if (expressionNeedsBinaryTemp(e)) return true;
                }
            }
            if (expr instanceof CastIr c) return expressionNeedsBinaryTemp(c.expression());
            if (expr instanceof CallIr call) {
                for (ExpressionIr arg : call.arguments()) {
                    if (expressionNeedsBinaryTemp(arg)) return true;
                }
            }
            if (expr instanceof IndirectCallIr ic) {
                if (expressionNeedsBinaryTemp(ic.callee())) return true;
                for (ExpressionIr arg : ic.arguments()) {
                    if (expressionNeedsBinaryTemp(arg)) return true;
                }
            }
            return false;
        }

        private static boolean initializerNeedsBinaryTemp(InitializerIr init) {
            if (init instanceof ExpressionInitializerIr e) return expressionNeedsBinaryTemp(e.expression());
            if (init instanceof InitializerListIr list) {
                for (InitializerIr nested : list.initializers()) {
                    if (initializerNeedsBinaryTemp(nested)) return true;
                }
            }
            return false;
        }

        private boolean containsFcApiCalls(BlockIr body) {
            for (StatementIr stmt : body.statements()) {
                if (statementContainsFcApiCall(stmt)) return true;
            }
            return false;
        }

        private boolean statementContainsFcApiCall(StatementIr stmt) {
            if (stmt instanceof BlockIr b) return containsFcApiCalls(b);
            if (stmt instanceof IfIr i) {
                return expressionContainsFcApiCall(i.condition())
                    || statementContainsFcApiCall(i.thenBranch())
                    || (i.elseBranch() != null && statementContainsFcApiCall(i.elseBranch()));
            }
            if (stmt instanceof SwitchIr s) {
                return expressionContainsFcApiCall(s.expression())
                    || statementContainsFcApiCall(s.body());
            }
            if (stmt instanceof CaseIr c) return statementContainsFcApiCall(c.statement());
            if (stmt instanceof DefaultIr d) return statementContainsFcApiCall(d.statement());
            if (stmt instanceof WhileIr w) {
                return expressionContainsFcApiCall(w.condition())
                    || statementContainsFcApiCall(w.body());
            }
            if (stmt instanceof ForIr f) {
                return (f.condition() != null && expressionContainsFcApiCall(f.condition()))
                    || (f.update() != null && expressionContainsFcApiCall(f.update()))
                    || statementContainsFcApiCall(f.body());
            }
            if (stmt instanceof ReturnIr r) {
                return r.expression() != null && expressionContainsFcApiCall(r.expression());
            }
            if (stmt instanceof ExpressionStatementIr es) {
                return expressionContainsFcApiCall(es.expression());
            }
            if (stmt instanceof VariableDeclarationStatementIr vds) {
                for (VariableInitIr v : vds.declarations()) {
                    if (initializerContainsFcApiCall(v.initializer())) return true;
                }
            }
            return false;
        }

        private boolean expressionContainsFcApiCall(ExpressionIr expr) {
            if (expr instanceof CallIr call) {
                if (importsByName.containsKey(call.functionName())) return true;
                for (ExpressionIr arg : call.arguments()) {
                    if (expressionContainsFcApiCall(arg)) return true;
                }
                return false;
            }
            if (expr instanceof IndirectCallIr ic) {
                if (expressionContainsFcApiCall(ic.callee())) return true;
                for (ExpressionIr arg : ic.arguments()) {
                    if (expressionContainsFcApiCall(arg)) return true;
                }
                return false;
            }
            if (expr instanceof UnaryIr u) return expressionContainsFcApiCall(u.operand());
            if (expr instanceof PostfixIr p) return expressionContainsFcApiCall(p.operand());
            if (expr instanceof BinaryIr b) return expressionContainsFcApiCall(b.left()) || expressionContainsFcApiCall(b.right());
            if (expr instanceof AssignmentIr a) return expressionContainsFcApiCall(a.target()) || expressionContainsFcApiCall(a.value());
            if (expr instanceof IndexIr i) return expressionContainsFcApiCall(i.target()) || expressionContainsFcApiCall(i.index());
            if (expr instanceof MemberAccessIr m) return expressionContainsFcApiCall(m.target());
            if (expr instanceof CommaIr cm) {
                for (ExpressionIr e : cm.expressions()) {
                    if (expressionContainsFcApiCall(e)) return true;
                }
            }
            if (expr instanceof CastIr c) return expressionContainsFcApiCall(c.expression());
            return false;
        }

        private boolean initializerContainsFcApiCall(InitializerIr init) {
            if (init instanceof ExpressionInitializerIr e) return expressionContainsFcApiCall(e.expression());
            if (init instanceof InitializerListIr list) {
                for (InitializerIr nested : list.initializers()) {
                    if (initializerContainsFcApiCall(nested)) return true;
                }
            }
            return false;
        }

        /** True if this binary expression will use the R14 temp register.
         *  Logical ops (&&/||), shifts (<< / >>), and strength-reduced
         *  mul/div/mod by power-of-two constants bypass R14 entirely. */
        private static boolean binaryNeedsTemp(BinaryIr binary) {
            String op = binary.operator();
            if (op.equals("&&") || op.equals("||") || op.equals("<<") || op.equals(">>"))
                return false;
            if (op.equals("&") && (staticMaskedExpression(binary, 0x00FF) || staticMaskedExpression(binary, 0xFF00))) {
                return false;
            }
            if (staticHighByteExpression(binary)) {
                return false;
            }
            if (op.equals("*")) {
                Integer rightConst = extractIntegerLiteral(binary.right());
                if (rightConst != null && isPowerOfTwo(rightConst)) return false;
                Integer leftConst = extractIntegerLiteral(binary.left());
                if (leftConst != null && isPowerOfTwo(leftConst)) return false;
            }
            if (op.equals("/") || op.equals("%")) {
                Integer rightConst = extractIntegerLiteral(binary.right());
                if (rightConst != null && isPowerOfTwo(rightConst) && rightConst > 1)
                    return false;
            }
            if (staticDirectRegisterExpression(binary.left())
                && staticDirectRegisterExpression(binary.right())) {
                return false;
            }
            return true;
        }

        private static boolean staticDirectRegisterExpression(ExpressionIr expression) {
            if (expression instanceof IntegerLiteralIr || expression instanceof CharacterLiteralIr
                || expression instanceof BooleanLiteralIr || expression instanceof StringLiteralIr) {
                return true;
            }
            if (expression instanceof ReferenceIr ref) {
                return (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)
                    && staticSingleWordScalar(ref.type());
            }
            return false;
        }

        private static boolean staticSingleWordScalar(IrType type) {
            return type.aggregateKind() == null
                && type.handleTarget() == null
                && type.funcptrReturnType() == null
                && type.arrayLengths().isEmpty()
                && !type.name().equals("double");
        }

        private static boolean staticHighByteExpression(BinaryIr binary) {
            if (binary.operator().equals("|")) {
                Integer leftConst = extractIntegerLiteral(binary.left());
                if (leftConst != null && (leftConst & 0xFF00) == 0 && staticHighByteExtract(binary.right())) {
                    return true;
                }
                Integer rightConst = extractIntegerLiteral(binary.right());
                return rightConst != null && (rightConst & 0xFF00) == 0 && staticHighByteExtract(binary.left());
            }
            return staticHighByteExtract(binary);
        }

        private static boolean staticHighByteExtract(ExpressionIr expression) {
            if (expression instanceof BinaryIr shift && shift.operator().equals(">>")) {
                Integer shiftAmount = extractIntegerLiteral(shift.right());
                return shiftAmount != null && shiftAmount == 8
                    && shift.left() instanceof BinaryIr mask
                    && staticMaskedExpression(mask, 0xFF00);
            }
            if (expression instanceof BinaryIr divide && divide.operator().equals("/")) {
                Integer divisor = extractIntegerLiteral(divide.right());
                return divisor != null && divisor == 256;
            }
            return false;
        }

        private static boolean staticMaskedExpression(BinaryIr binary, int mask) {
            if (!binary.operator().equals("&")) {
                return false;
            }
            Integer leftConst = extractIntegerLiteral(binary.left());
            if (leftConst != null && (leftConst & 0xFFFF) == mask) {
                return true;
            }
            Integer rightConst = extractIntegerLiteral(binary.right());
            return rightConst != null && (rightConst & 0xFFFF) == mask;
        }

        private static <T> Set<String> collectReferencedParams(BlockIr body) {
            Set<String> params = new LinkedHashSet<>();
            scanBlockForParamRefs(body, params);
            return params;
        }

        private static void scanBlockForParamRefs(BlockIr body, Set<String> params) {
            for (StatementIr stmt : body.statements()) {
                scanStatementForParamRefs(stmt, params);
            }
        }

        private static void scanStatementForParamRefs(StatementIr stmt, Set<String> params) {
            if (stmt instanceof BlockIr b) { scanBlockForParamRefs(b, params); return; }
            if (stmt instanceof IfIr i) {
                scanExpressionForParamRefs(i.condition(), params);
                scanStatementForParamRefs(i.thenBranch(), params);
                if (i.elseBranch() != null) scanStatementForParamRefs(i.elseBranch(), params);
                return;
            }
            if (stmt instanceof SwitchIr s) {
                scanExpressionForParamRefs(s.expression(), params);
                scanStatementForParamRefs(s.body(), params);
                return;
            }
            if (stmt instanceof CaseIr c) { scanStatementForParamRefs(c.statement(), params); return; }
            if (stmt instanceof DefaultIr d) { scanStatementForParamRefs(d.statement(), params); return; }
            if (stmt instanceof WhileIr w) {
                scanExpressionForParamRefs(w.condition(), params);
                scanStatementForParamRefs(w.body(), params);
                return;
            }
            if (stmt instanceof ForIr f) {
                if (f.condition() != null) scanExpressionForParamRefs(f.condition(), params);
                if (f.update() != null) scanExpressionForParamRefs(f.update(), params);
                scanStatementForParamRefs(f.body(), params);
                return;
            }
            if (stmt instanceof ReturnIr r) {
                if (r.expression() != null) scanExpressionForParamRefs(r.expression(), params);
                return;
            }
            if (stmt instanceof ExpressionStatementIr es) {
                if (es.expression() != null) scanExpressionForParamRefs(es.expression(), params);
                return;
            }
            if (stmt instanceof VariableDeclarationStatementIr vds) {
                for (VariableInitIr v : vds.declarations()) {
                    scanInitializerForParamRefs(v.initializer(), params);
                }
            }
        }

        private static void scanExpressionForParamRefs(ExpressionIr expr, Set<String> params) {
            if (expr instanceof ReferenceIr ref && ref.kind() == ReferenceKind.PARAMETER) {
                params.add(ref.name());
                return;
            }
            if (expr instanceof UnaryIr u) { scanExpressionForParamRefs(u.operand(), params); return; }
            if (expr instanceof PostfixIr p) { scanExpressionForParamRefs(p.operand(), params); return; }
            if (expr instanceof BinaryIr b) {
                scanExpressionForParamRefs(b.left(), params);
                scanExpressionForParamRefs(b.right(), params);
                return;
            }
            if (expr instanceof AssignmentIr a) {
                scanExpressionForParamRefs(a.target(), params);
                scanExpressionForParamRefs(a.value(), params);
                return;
            }
            if (expr instanceof CallIr c) {
                for (ExpressionIr arg : c.arguments()) scanExpressionForParamRefs(arg, params);
                return;
            }
            if (expr instanceof IndirectCallIr ic) {
                scanExpressionForParamRefs(ic.callee(), params);
                for (ExpressionIr arg : ic.arguments()) scanExpressionForParamRefs(arg, params);
                return;
            }
            if (expr instanceof IndexIr i) {
                scanExpressionForParamRefs(i.target(), params);
                scanExpressionForParamRefs(i.index(), params);
                return;
            }
            if (expr instanceof MemberAccessIr m) { scanExpressionForParamRefs(m.target(), params); return; }
            if (expr instanceof CommaIr cm) {
                for (ExpressionIr e : cm.expressions()) scanExpressionForParamRefs(e, params);
                return;
            }
            if (expr instanceof CastIr c) { scanExpressionForParamRefs(c.expression(), params); return; }
        }

        private static void scanInitializerForParamRefs(InitializerIr init, Set<String> params) {
            if (init instanceof ExpressionInitializerIr e) {
                scanExpressionForParamRefs(e.expression(), params);
            } else if (init instanceof InitializerListIr list) {
                for (InitializerIr nested : list.initializers()) {
                    scanInitializerForParamRefs(nested, params);
                }
            } else if (init instanceof PatternInitializerIr) {
                // No parameter references in pattern data
            }
        }

        private void useCalleeSaved(int reg) {
            if (reg >= 12 && reg <= 15) {
                calleeSavedUsed.add(reg);
            }
        }

        private void emitFunction() {
            emitPrologue();
            emitBlock(function.body());
            if (isVoid(function.returnType()) && !endsWithReturn(function.body())) {
                emitEpilogue();
            }
        }

        private static boolean endsWithReturn(BlockIr block) {
            var stmts = block.statements();
            return !stmts.isEmpty() && stmts.get(stmts.size() - 1) instanceof ReturnIr;
        }

        private boolean hasFrame() {
            // A frame is needed if any parameter requires stack storage, any locals exist,
            // page save is needed, or callee-saved registers must be preserved
            if (isLeaf && !needsPageSave && calleeSavedUsed.isEmpty()
                && function.locals().isEmpty()) {
                boolean allRegParams = true;
                for (ParameterIr p : function.parameters()) {
                    if (referencedParams.contains(p.name())
                        && !variableRegisters.containsKey(p.name())) {
                        allRegParams = false;
                        break;
                    }
                }
                if (allRegParams) return false;
            }
            for (ParameterIr p : function.parameters()) {
                if (referencedParams.contains(p.name())) return true;
            }
            return !function.locals().isEmpty() || needsPageSave || !calleeSavedUsed.isEmpty();
        }

        private void emitPrologue() {
            if (isLeaf && !hasFrame()) {
                // Leaf function with no frame, no locals, no page save, no callee-saved regs:
                // emit register-allocated parameter moves from incoming to scratch registers
                int slot = 0;
                for (ParameterIr parameter : function.parameters()) {
                    if (!referencedParams.contains(parameter.name())) { slot++; continue; }
                    Integer reg = variableRegisters.get(parameter.name());
                    if (reg != null && slot < 7) {
                        int incomingReg = argSlotToRegister(slot);
                        if (incomingReg != reg) {
                            builder.emit(Asm.mov(Asm.r(incomingReg), Asm.r(reg)), null);
                        }
                        slot++;
                    } else {
                        slot++;
                    }
                }
                return;
            }

            if (isLeaf) {
                // Leaf function with frame: save R8 (frame pointer) but not R11
                builder.emit(Asm.ai(REG_STACK, -frameSize), null);
                for (int reg : calleeSavedUsed.stream().sorted().toList()) {
                    builder.emit(Asm.mov(Asm.r(reg),
                        Asm.idx(calleeSavedOffsets.get(reg), REG_STACK)), null);
                }
                builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.ind(REG_STACK)), null);
                builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_FRAME)), null);
            } else {
                // Non-leaf function: save extra callee-saved regs, R11, and R8
                builder.emit(Asm.ai(REG_STACK, -(frameSize + 2)), null);
                for (int reg : calleeSavedUsed.stream().sorted().toList()) {
                    builder.emit(Asm.mov(Asm.r(reg),
                        Asm.idx(calleeSavedOffsets.get(reg), REG_STACK)), null);
                }
                builder.emit(Asm.mov(Asm.r(REG_RETURN), Asm.idx(frameSize, REG_STACK)), null);
                builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.ind(REG_STACK)), null);
                builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_FRAME)), null);
            }

            int slot = 0;
            int stackWordsUsed = 0;
            for (ParameterIr parameter : function.parameters()) {
                if (!referencedParams.contains(parameter.name())) {
                    slot++;
                    continue;
                }
                Integer reg = variableRegisters.get(parameter.name());
                if (reg != null && slot < 7) {
                    int incomingReg = argSlotToRegister(slot);
                    if (incomingReg != reg) {
                        builder.emit(Asm.mov(Asm.r(incomingReg), Asm.r(reg)), null);
                    }
                    slot++;
                    continue;
                }
                IrType parameterType = parameterStorageType(parameter.type());
                if (isDouble(parameterType)) {
                    if (slot < 7) {
                        loadDoublePointerToFrame(parameterOffsets.get(parameter.name()), argSlotToRegister(slot));
                        slot++;
                    } else {
                        loadDoublePointerFromStackToFrame(parameterOffsets.get(parameter.name()), stackWordsUsed);
                        stackWordsUsed++;
                        slot++;
                    }
                } else {
                    if (slot < 7) {
                        emitStoreToFrame(parameterType, argSlotToRegister(slot), parameterOffsets.get(parameter.name()));
                        slot++;
                    } else {
                        loadWordFromStackToFrame(parameterOffsets.get(parameter.name()), stackWordsUsed);
                        stackWordsUsed++;
                        slot++;
                    }
                }
            }
            // Load register-allocated locals from frame to registers
            for (LocalIr local : function.locals()) {
                Integer reg = variableRegisters.get(local.name());
                if (reg != null) {
                    int offset = localOffsets.get(local.name());
                    loadFromFrameIntoReg(local.type(), offset, reg);
                }
            }
            if (pageSaveFrameOffset >= 0) {
                int switchPageId = primaryDataPageId >= RESIDENT_DATA_PAGE_COUNT
                    ? primaryDataPageId : 0;
                // Read/write SAMS data-window page register via memory-mapped I/O.
                // Enable SAMS mapper via CRU, then access 16-bit register at 0x4014.
                // Lower nibble holds the data-window page number; preserve upper 12 bits.
                builder.emit(Asm.li(REG_SAMS, SAMS_CRU_BASE), "sams_cru_base");
                builder.emit(Asm.sbo(0), "enable_sams_mapper");
                builder.emit(Asm.mov(Asm.absAddr(SAMS_MAPPER_BOT), Asm.r(REG_RESULT)), "save_current_page");
                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.idx(pageSaveFrameOffset, REG_FRAME)), null);
                builder.emit(Asm.andi(REG_RESULT, 0xFFF0), "clear_lower_nibble");
                builder.emit(Asm.li(REG_WORK, dataPageSamsSymbol(switchPageId)), "switch_to_primary_page");
                builder.emit(Asm.soc(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.absAddr(SAMS_MAPPER_BOT)), null);
                builder.emit(Asm.sbz(0), "disable_sams_mapper");
            }
        }

        private void loadDoublePointerToFrame(int frameOffset, int pointerRegister) {
            builder.emit(Asm.mov(Asm.ind(pointerRegister), Asm.idx(frameOffset, REG_FRAME)), null);
            builder.emit(Asm.mov(Asm.idx(2, pointerRegister), Asm.idx(frameOffset + 2, REG_FRAME)), null);
            builder.emit(Asm.mov(Asm.idx(4, pointerRegister), Asm.idx(frameOffset + 4, REG_FRAME)), null);
            builder.emit(Asm.mov(Asm.idx(6, pointerRegister), Asm.idx(frameOffset + 6, REG_FRAME)), null);
        }

        /** Load a stack-passed double parameter pointer, then copy the pointed-to value into the frame.
         *  Stack-passed params start above this frame and the saved return address. */
        private void loadDoublePointerFromStackToFrame(int frameOffset, int stackWordsBefore) {
            int baseOffset = frameSize + 2 + stackWordsBefore * 2;
            builder.emit(Asm.mov(Asm.idx(baseOffset, REG_FRAME), Asm.r(REG_SCRATCH)), null);
            loadDoublePointerToFrame(frameOffset, REG_SCRATCH);
        }

        private void loadWordFromStackToFrame(int frameOffset, int stackWordsBefore) {
            int baseOffset = frameSize + 2 + stackWordsBefore * 2;
            builder.emit(Asm.mov(Asm.idx(baseOffset, REG_FRAME), Asm.idx(frameOffset, REG_FRAME)), null);
        }

        private void emitEpilogue() {
            if (isLeaf && !hasFrame()) {
                // Leaf function with no frame: just return via R11 (never clobbered)
                builder.emit(Asm.b(Asm.ind(REG_RETURN)), null);
                return;
            }

            if (pageSaveFrameOffset >= 0) {
                builder.emit(Asm.mov(Asm.idx(pageSaveFrameOffset, REG_FRAME), Asm.r(REG_SCRATCH)), "restore_page");
                builder.emit(Asm.li(REG_SAMS, SAMS_CRU_BASE), "sams_cru_base");
                builder.emit(Asm.sbo(0), "enable_sams_mapper");
                builder.emit(Asm.mov(Asm.r(REG_SCRATCH), Asm.absAddr(SAMS_MAPPER_BOT)), null);
                builder.emit(Asm.sbz(0), "disable_sams_mapper");
            }
            var restoreRegs = calleeSavedOffsets.keySet().stream()
                .sorted(Comparator.reverseOrder()).toList();
            for (int reg : restoreRegs) {
                builder.emit(Asm.mov(
                    Asm.idx(calleeSavedOffsets.get(reg), REG_FRAME), Asm.r(reg)), null);
            }
            builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.r(REG_STACK)), null);
            builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(REG_FRAME)), null);
            if (frameSize > 2) {
                builder.emit(Asm.ai(REG_STACK, frameSize - 2), null);
            }
            if (!isLeaf) {
                // Non-leaf function: restore R11 (saved in prologue)
                builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(REG_RETURN)), null);
            }
            builder.emit(Asm.b(Asm.ind(REG_RETURN)), null);
        }

        private void emitBlock(BlockIr block) {
            for (StatementIr statement : block.statements()) {
                emitStatement(statement);
            }
        }

        private void emitStatement(StatementIr statement) {
            if (statement instanceof BlockIr block) {
                emitBlock(block);
                return;
            }
            if (statement instanceof IfIr ifIr) {
                Label elseLabel = builder.label();
                Label endLabel = builder.label();
                emitBranchIfZero(ifIr.condition(), elseLabel);
                emitStatement(ifIr.thenBranch());
                if (ifIr.elseBranch() != null) {
                    builder.emit(Asm.jmp(endLabel.id()), null);
                    builder.mark(elseLabel);
                    emitStatement(ifIr.elseBranch());
                    builder.mark(endLabel);
                } else {
                    builder.mark(elseLabel);
                }
                return;
            }
            if (statement instanceof SwitchIr switchIr) {
                emitSwitch(switchIr);
                return;
            }
            if (statement instanceof CaseIr caseIr) {
                builder.mark(switchStack.peek().caseLabels().get(caseIr.value()));
                emitStatement(caseIr.statement());
                return;
            }
            if (statement instanceof DefaultIr defaultIr) {
                if (switchStack.peek().defaultLabel() != null) {
                    builder.mark(switchStack.peek().defaultLabel());
                }
                emitStatement(defaultIr.statement());
                return;
            }
            if (statement instanceof WhileIr whileIr) {
                if (tryEmitInvertedPostDecrementWhile(whileIr)) {
                    return;
                }
                Label start = builder.label();
                Label end = builder.label();
                continueStack.push(start);
                breakStack.push(end);
                builder.mark(start);
                emitBranchIfZero(whileIr.condition(), end);
                emitStatement(whileIr.body());
                builder.emit(Asm.jmp(start.id()), null);
                builder.mark(end);
                breakStack.pop();
                continueStack.pop();
                return;
            }
            if (statement instanceof ForIr forIr) {
                Label start = builder.label();
                Label update = builder.label();
                Label end = builder.label();
                emitForInitializer(forIr.initializer());
                continueStack.push(update);
                breakStack.push(end);
                builder.mark(start);
                if (forIr.condition() != null) {
                    emitBranchIfZero(forIr.condition(), end);
                }
                emitStatement(forIr.body());
                builder.mark(update);
                if (forIr.update() != null) {
                    emitExpression(forIr.update());
                }
                builder.emit(Asm.jmp(start.id()), null);
                builder.mark(end);
                breakStack.pop();
                continueStack.pop();
                return;
            }
            if (statement instanceof ReturnIr returnIr) {
                if (returnIr.expression() != null) {
                    emitExpression(returnIr.expression());
                }
                emitEpilogue();
                return;
            }
            if (statement instanceof BreakIr) {
                builder.emit(Asm.jmp(breakStack.peek().id()), null);
                return;
            }
            if (statement instanceof ContinueIr) {
                builder.emit(Asm.jmp(continueStack.peek().id()), null);
                return;
            }
            if (statement instanceof ExpressionStatementIr expressionStatement) {
                if (expressionStatement.expression() != null) {
                    if (expressionStatement.expression() instanceof AssignmentIr assignment
                        && tryEmitVdpAddressWriteAssignment(assignment)) {
                        return;
                    }
                    emitExpression(expressionStatement.expression());
                }
                return;
            }

            VariableDeclarationStatementIr declarationStatement = (VariableDeclarationStatementIr) statement;
            for (VariableInitIr declaration : declarationStatement.declarations()) {
                if (declaration.initializer() instanceof ExpressionInitializerIr expressionInitializer) {
                    emitExpression(expressionInitializer.expression());
                    storeLValue(new ReferenceIr(declaration.name(), ReferenceKind.LOCAL, declaration.type()), declaration.type());
                } else if (declaration.initializer() instanceof PatternInitializerIr patternInitializer) {
                    // Phase 14b: emit pattern data in code bank, treat variable as const address
                    String sym = patternSymbol(declaration.name());
                    codePagePatternEncoded.put(sym, patternInitializer.data());
                    codePagePatternOwner.put(sym, function.name());
                    patternLocalNames.add(declaration.name());
                } else if (declaration.initializer() != null) {
                    throw new UnsupportedOperationException("Non-scalar local initializers are not yet supported");
                }
            }
        }

        private void emitSwitch(SwitchIr switchIr) {
            Label end = builder.label();
            SwitchDispatch dispatch = collectSwitchDispatch(switchIr.body());

            emitExpression(switchIr.expression());
            for (Map.Entry<Integer, Label> entry : dispatch.caseLabels().entrySet()) {
                builder.emit(Asm.ci(REG_RESULT, entry.getKey()), null);
                builder.emit(Asm.jeq(entry.getValue().id()), null);
            }
            builder.emit(Asm.jmp((dispatch.defaultLabel() == null ? end : dispatch.defaultLabel()).id()), null);

            breakStack.push(end);
            switchStack.push(dispatch);
            emitStatement(switchIr.body());
            switchStack.pop();
            breakStack.pop();
            builder.mark(end);
        }

        private SwitchDispatch collectSwitchDispatch(StatementIr statement) {
            LinkedHashMap<Integer, Label> caseLabels = new LinkedHashMap<>();
            DefaultLabelHolder defaultLabelHolder = new DefaultLabelHolder();
            collectSwitchLabels(statement, caseLabels, defaultLabelHolder);
            return new SwitchDispatch(Map.copyOf(caseLabels), defaultLabelHolder.label);
        }

        private void collectSwitchLabels(StatementIr statement, Map<Integer, Label> caseLabels, DefaultLabelHolder defaultLabelHolder) {
            if (statement instanceof BlockIr block) {
                for (StatementIr nested : block.statements()) {
                    collectSwitchLabels(nested, caseLabels, defaultLabelHolder);
                }
                return;
            }
            if (statement instanceof IfIr ifIr) {
                collectSwitchLabels(ifIr.thenBranch(), caseLabels, defaultLabelHolder);
                if (ifIr.elseBranch() != null) {
                    collectSwitchLabels(ifIr.elseBranch(), caseLabels, defaultLabelHolder);
                }
                return;
            }
            if (statement instanceof WhileIr whileIr) {
                collectSwitchLabels(whileIr.body(), caseLabels, defaultLabelHolder);
                return;
            }
            if (statement instanceof ForIr forIr) {
                collectSwitchLabels(forIr.body(), caseLabels, defaultLabelHolder);
                return;
            }
            if (statement instanceof CaseIr caseIr) {
                caseLabels.put(caseIr.value(), builder.label());
                collectSwitchLabels(caseIr.statement(), caseLabels, defaultLabelHolder);
                return;
            }
            if (statement instanceof DefaultIr defaultIr) {
                defaultLabelHolder.label = builder.label();
                collectSwitchLabels(defaultIr.statement(), caseLabels, defaultLabelHolder);
                return;
            }
            if (statement instanceof SwitchIr) {
                return;
            }
        }

        private void emitForInitializer(ForInitializerIr initializer) {
            if (initializer instanceof ExpressionForInitializerIr expressionInitializer) {
                emitExpression(expressionInitializer.expression());
            } else if (initializer instanceof VariableDeclarationForInitializerIr declarationInitializer) {
                for (VariableInitIr declaration : declarationInitializer.declarations()) {
                    if (declaration.initializer() instanceof ExpressionInitializerIr expressionInitializer) {
                        emitExpression(expressionInitializer.expression());
                        storeLValue(new ReferenceIr(declaration.name(), ReferenceKind.LOCAL, declaration.type()), declaration.type());
                    } else if (declaration.initializer() instanceof PatternInitializerIr patternInitializer) {
                        String sym = patternSymbol(declaration.name());
                        codePagePatternEncoded.put(sym, patternInitializer.data());
                        codePagePatternOwner.put(sym, function.name());
                        patternLocalNames.add(declaration.name());
                    } else if (declaration.initializer() != null) {
                        throw new UnsupportedOperationException("Non-scalar local initializers are not yet supported");
                    }
                }
            }
        }

        private boolean tryEmitInvertedPostDecrementWhile(WhileIr whileIr) {
            PostfixIr postDec = matchPostDecrementGreaterThanZero(whileIr.condition());
            if (postDec == null) {
                return false;
            }

            Label body = builder.label();
            Label test = builder.label();
            Label end = builder.label();

            continueStack.push(test);
            breakStack.push(end);

            emitExpression(postDec);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jle(end.id()), "while postdec guard");

            builder.mark(body);
            emitStatement(whileIr.body());
            builder.mark(test);
            emitExpression(postDec);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jgt(body.id()), "while postdec backedge");
            builder.mark(end);

            breakStack.pop();
            continueStack.pop();
            return true;
        }

        private PostfixIr matchPostDecrementGreaterThanZero(ExpressionIr condition) {
            if (!(condition instanceof BinaryIr binary) || !binary.operator().equals(">")) {
                return null;
            }
            Integer right = extractIntegerLiteral(binary.right());
            if (right == null || right != 0) {
                return null;
            }
            if (binary.left() instanceof PostfixIr postDec
                && postDec.operator().equals("--")
                && postDec.operand() instanceof ReferenceIr) {
                return postDec;
            }
            return null;
        }

        private void emitBranchIfZero(ExpressionIr condition, Label falseLabel) {
            if (condition instanceof UnaryIr u && u.operator().equals("!")) {
                emitBranchIfNonZero(u.operand(), falseLabel);
                return;
            }
            // When the condition is a comparison expression, branch directly on
            // the comparison result instead of materializing a boolean and re-checking.
            if (condition instanceof BinaryIr binary && isComparisonOperator(binary.operator())) {
                IrType leftType = valueType(binary.left());
                IrType rightType = valueType(binary.right());
                if (!isDouble(leftType) && !isDouble(rightType)) {
                    // If the left operand is a register-allocated local/param, load directly
                    // to R2 instead of going through R1 -> stack -> R2.
                    ExpressionIr left = binary.left();
                    if (left instanceof ReferenceIr ref
                        && (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)) {
                        Integer reg = variableRegisters.get(ref.name());
                        if (reg != null) {
                            builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_WORK)), "left->R2");
                        } else {
                            int offset = ref.kind() == ReferenceKind.LOCAL
                                ? localOffsets.get(ref.name())
                                : parameterOffsets.get(ref.name());
                            IrType storageType = ref.kind() == ReferenceKind.PARAMETER
                                ? parameterStorageType(ref.type()) : ref.type();
                            loadFromFrameIntoReg(storageType, offset, REG_WORK);
                        }
                        emitExpression(binary.right());
                        builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                    } else {
                        emitExpression(binary.left());
                        pushResult();
                        emitExpression(binary.right());
                        popInto(REG_WORK);
                        builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                    }
                    invertAndBranch(binary.operator(), falseLabel);
                    return;
                }
            }
            // Default: materialize the expression result and check for zero.
            emitExpression(condition);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jeq(falseLabel.id()), null);
        }

        private static boolean isComparisonOperator(String op) {
            return op.equals("==") || op.equals("!=") || op.equals("<")
                || op.equals("<=") || op.equals(">") || op.equals(">=");
        }

        /** After C R1(left), R2(right) which computes R2 - R1, branch to falseLabel
         *  when the comparison is false (= when the condition should skip the true body).
         *
         *  C sets: JGT if R2 > R1 (=left < right), JLT if R2 < R1 (=left > right),
         *  JEQ if equal.  For single-condition operators the inverted check needs
         *  two instructions when the true condition is the only single-TMS9900 flag
         *  (i.e. for `<` and `>` the false condition covers two flag states). */
        private void invertAndBranch(String operator, Label falseLabel) {
            switch (operator) {
                case "==" -> builder.emit(Asm.jne(falseLabel.id()), null);
                case "!=" -> builder.emit(Asm.jeq(falseLabel.id()), null);
                // left < right is TRUE when JGT.  FALSE = JLT (left > right) OR JEQ (left == right).
                case "<"  -> {
                    builder.emit(Asm.jlt(falseLabel.id()), null);
                    builder.emit(Asm.jeq(falseLabel.id()), null);
                }
                // left <= right is FALSE when left > right = JLT.
                case "<=" -> builder.emit(Asm.jlt(falseLabel.id()), null);
                // left > right is TRUE when JLT.  FALSE = JGT (left < right) OR JEQ (left == right).
                case ">"  -> {
                    builder.emit(Asm.jgt(falseLabel.id()), null);
                    builder.emit(Asm.jeq(falseLabel.id()), null);
                }
                // left >= right is FALSE when left < right = JGT.
                case ">=" -> builder.emit(Asm.jgt(falseLabel.id()), null);
            }
        }

        private void emitBranchIfNonZero(ExpressionIr condition, Label trueLabel) {
            if (condition instanceof UnaryIr u && u.operator().equals("!")) {
                emitBranchIfZero(u.operand(), trueLabel);
                return;
            }
            if (condition instanceof BinaryIr binary && isComparisonOperator(binary.operator())) {
                IrType leftType = valueType(binary.left());
                IrType rightType = valueType(binary.right());
                if (!isDouble(leftType) && !isDouble(rightType)) {
                    ExpressionIr left = binary.left();
                    if (left instanceof ReferenceIr ref
                        && (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)) {
                        Integer reg = variableRegisters.get(ref.name());
                        if (reg != null) {
                            builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_WORK)), "left->R2");
                        } else {
                            int offset = ref.kind() == ReferenceKind.LOCAL
                                ? localOffsets.get(ref.name())
                                : parameterOffsets.get(ref.name());
                            IrType storageType = ref.kind() == ReferenceKind.PARAMETER
                                ? parameterStorageType(ref.type()) : ref.type();
                            loadFromFrameIntoReg(storageType, offset, REG_WORK);
                        }
                        emitExpression(binary.right());
                        builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                    } else {
                        emitExpression(binary.left());
                        pushResult();
                        emitExpression(binary.right());
                        popInto(REG_WORK);
                        builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                    }
                    branchIfTrue(binary.operator(), trueLabel);
                    return;
                }
            }
            emitExpression(condition);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jne(trueLabel.id()), null);
        }

        private void branchIfTrue(String operator, Label trueLabel) {
            switch (operator) {
                case "==" -> builder.emit(Asm.jeq(trueLabel.id()), null);
                case "!=" -> builder.emit(Asm.jne(trueLabel.id()), null);
                case "<"  -> builder.emit(Asm.jgt(trueLabel.id()), null);
                case "<=" -> {
                    builder.emit(Asm.jgt(trueLabel.id()), null);
                    builder.emit(Asm.jeq(trueLabel.id()), null);
                }
                case ">"  -> builder.emit(Asm.jlt(trueLabel.id()), null);
                case ">=" -> {
                    builder.emit(Asm.jlt(trueLabel.id()), null);
                    builder.emit(Asm.jeq(trueLabel.id()), null);
                }
            }
        }

        private void emitExpression(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                emitReferenceValue(reference);
                return;
            }
            if (expression instanceof IntegerLiteralIr integerLiteral) {
                builder.emit(Asm.li(REG_RESULT, parseNumeric(integerLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof CharacterLiteralIr characterLiteral) {
                builder.emit(Asm.li(REG_RESULT, parseCharacter(characterLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof BooleanLiteralIr booleanLiteral) {
                builder.emit(Asm.li(REG_RESULT, booleanLiteral.value() ? 1 : 0), null);
                return;
            }
            if (expression instanceof FloatLiteralIr floatLiteral) {
                emitFloatLiteral(floatLiteral);
                return;
            }
            if (expression instanceof StringLiteralIr stringLiteral) {
                builder.emit(Asm.li(REG_RESULT, literalSymbol(stringLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof UnaryIr unary) {
                emitUnary(unary);
                return;
            }
            if (expression instanceof BinaryIr binary) {
                emitBinary(binary);
                return;
            }
            if (expression instanceof AssignmentIr assignment) {
                emitAssignment(assignment);
                return;
            }
            if (expression instanceof CallIr call) {
                emitCall(call);
                return;
            }
            if (expression instanceof IndirectCallIr indirectCall) {
                emitIndirectCall(indirectCall);
                return;
            }
            if (expression instanceof FuncPtrLiteralIr funcPtrLiteral) {
                emitFuncPtrLiteral(funcPtrLiteral);
                return;
            }
            if (expression instanceof CommaIr comma) {
                for (ExpressionIr nested : comma.expressions()) {
                    emitExpression(nested);
                }
                return;
            }
            if (expression instanceof IndexIr index) {
                emitIndexedValue(index);
                return;
            }
            if (expression instanceof MemberAccessIr memberAccess) {
                emitMemberValue(memberAccess);
                return;
            }
        if (expression instanceof PostfixIr postfix) {
            IrType rawType = lvalueType(postfix.operand());
            ExpressionIr operand = postfix.operand();
            if (operand instanceof ReferenceIr ref && (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)) {
                Integer reg = variableRegisters.get(ref.name());
                if (reg != null) {
                    pushRegister(reg);
                    if (isPointerLike(rawType)) {
                        int increment = storageSize(elementType(rawType));
                        builder.emit(Asm.ai(reg,
                            postfix.operator().equals("++") ? increment : -increment), null);
                    } else if (postfix.operator().equals("++")) {
                        builder.emit(Asm.inc(Asm.r(reg)), null);
                    } else {
                        builder.emit(Asm.dec(Asm.r(reg)), null);
                    }
                    popInto(REG_RESULT);
                    return;
                }
                IrType storageType = ref.kind() == ReferenceKind.PARAMETER ? parameterStorageType(ref.type()) : ref.type();
                int offset = ref.kind() == ReferenceKind.LOCAL ? localOffsets.get(ref.name()) : parameterOffsets.get(ref.name());
                loadFromFrame(storageType, offset);
                pushResult();
                if (isPointerLike(rawType)) {
                    int increment = storageSize(elementType(rawType));
                    builder.emit(Asm.ai(REG_RESULT,
                        postfix.operator().equals("++") ? increment : -increment), null);
                } else if (postfix.operator().equals("++")) {
                    builder.emit(Asm.inc(Asm.r(REG_RESULT)), null);
                } else {
                    builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                }
                emitStoreToFrame(storageType, REG_RESULT, offset);
                popInto(REG_RESULT);
                return;
            }
            emitAddress(operand);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            emitLoadFromAddress(rawType, REG_SCRATCH, REG_RESULT);
            pushResult();
            if (isPointerLike(rawType)) {
                int increment = storageSize(elementType(rawType));
                builder.emit(Asm.ai(REG_RESULT,
                    postfix.operator().equals("++") ? increment : -increment), null);
            } else {
                if (postfix.operator().equals("++")) {
                    builder.emit(Asm.inc(Asm.r(REG_RESULT)), null);
                } else {
                    builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                }
            }
            emitStoreToAddress(rawType, REG_SCRATCH, REG_RESULT);
            popInto(REG_RESULT);
            return;
        }
            if (expression instanceof SizeofIr sizeofIr) {
                builder.emit(Asm.li(REG_RESULT, storageSize(sizeofIr.sizeofType())), null);
                return;
            }
            if (expression instanceof CastIr castIr) {
                emitExpression(castIr.expression());
                emitCast(valueType(castIr.expression()), castIr.targetType());
                return;
            }
            throw new UnsupportedOperationException("Unsupported expression " + expression.getClass().getSimpleName());
        }

        private void emitUnary(UnaryIr unary) {
            switch (unary.operator()) {
                case "+" -> emitExpression(unary.operand());
                case "-" -> {
                    IrType operandType = valueType(unary.operand());
                    emitExpression(unary.operand());
                    if (isDouble(operandType)) {
                        emitNegateDouble();
                    } else {
                        builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
                    }
                }
                case "!" -> {
                    emitExpression(unary.operand());
                    Label trueLabel = builder.label();
                    Label endLabel = builder.label();
                    builder.emit(Asm.ci(REG_RESULT, 0), null);
                    builder.emit(Asm.jeq(trueLabel.id()), null);
                    builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.jmp(endLabel.id()), null);
                    builder.mark(trueLabel);
                    builder.emit(Asm.li(REG_RESULT, 1), null);
                    builder.mark(endLabel);
                }
                case "~" -> {
                    emitExpression(unary.operand());
                    builder.emit(Asm.inv(Asm.r(REG_RESULT)), null);
                }
                case "&" -> emitAddress(unary.operand());
                case "*" -> {
                    IrType rawType = lvalueType(unary);
                    IrType operandType = valueType(unary.operand());
                    if (isHandle(operandType)) {
                        emitAddress(unary.operand());
                        builder.emit(Asm.mov(Asm.absAddr(FC_CC_DEREF_HANDLE_DISPATCH), Asm.r(REG_WORK)), null);
                        builder.emit(Asm.bl(Asm.ind(REG_WORK)), "handle deref");
                        if (!returnsAddressAsValue(rawType)) {
                            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                            emitLoadFromAddress(rawType, REG_SCRATCH, REG_RESULT);
                        }
                        return;
                    }
                    emitExpression(unary.operand());
                    if (!returnsAddressAsValue(rawType)) {
                        builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                        emitLoadFromAddress(rawType, REG_SCRATCH, REG_RESULT);
                    }
                }
            case "++", "--" -> {
                IrType rawType = lvalueType(unary.operand());
                ExpressionIr operand = unary.operand();
                if (operand instanceof ReferenceIr ref && (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)) {
                    Integer reg = variableRegisters.get(ref.name());
                    if (reg != null) {
                        if (isPointerLike(rawType)) {
                            int increment = storageSize(elementType(rawType));
                            builder.emit(Asm.ai(reg,
                                unary.operator().equals("++") ? increment : -increment), null);
                        } else if (unary.operator().equals("++")) {
                            builder.emit(Asm.inc(Asm.r(reg)), null);
                        } else {
                            builder.emit(Asm.dec(Asm.r(reg)), null);
                        }
                        builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_RESULT)), null);
                        break;
                    }
                    IrType storageType = ref.kind() == ReferenceKind.PARAMETER ? parameterStorageType(ref.type()) : ref.type();
                    int offset = ref.kind() == ReferenceKind.LOCAL ? localOffsets.get(ref.name()) : parameterOffsets.get(ref.name());
                    loadFromFrame(storageType, offset);
                    if (isPointerLike(rawType)) {
                        int increment = storageSize(elementType(rawType));
                        builder.emit(Asm.ai(REG_RESULT,
                            unary.operator().equals("++") ? increment : -increment), null);
                    } else if (unary.operator().equals("++")) {
                        builder.emit(Asm.inc(Asm.r(REG_RESULT)), null);
                    } else {
                        builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                    }
                    emitStoreToFrame(storageType, REG_RESULT, offset);
                    break;
                }
                emitAddress(operand);
                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                emitLoadFromAddress(rawType, REG_SCRATCH, REG_RESULT);
                if (isPointerLike(rawType)) {
                    int increment = storageSize(elementType(rawType));
                    if (increment == 1) {
                        if (unary.operator().equals("++")) {
                            builder.emit(Asm.inc(Asm.r(REG_RESULT)), null);
                        } else {
                            builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                        }
                    } else {
                        builder.emit(Asm.ai(REG_RESULT,
                            unary.operator().equals("++") ? increment : -increment), null);
                    }
                } else {
                    if (unary.operator().equals("++")) {
                        builder.emit(Asm.inc(Asm.r(REG_RESULT)), null);
                    } else {
                        builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                    }
                }
                emitStoreToAddress(rawType, REG_SCRATCH, REG_RESULT);
            }
                default -> throw new UnsupportedOperationException("Unsupported unary operator " + unary.operator());
            }
        }

        private void emitBinary(BinaryIr binary) {
            if (binary.operator().equals("&&") || binary.operator().equals("||")) {
                emitLogicalBinary(binary);
                return;
            }

            IrType leftType = valueType(binary.left());
            IrType rightType = valueType(binary.right());

            if (isDouble(leftType) || isDouble(rightType)) {
                emitFloatBinary(binary, leftType, rightType);
                return;
            }

            if (tryEmitByteExtractBinary(binary)) {
                return;
            }

            if (tryEmitStrengthReducedBinary(binary, leftType, rightType)) {
                return;
            }

            if (tryEmitShiftBinary(binary)) {
                return;
            }

            if (canEmitDirectRegisterExpression(binary.left())
                && canEmitDirectRegisterExpression(binary.right())) {
                if (binary.operator().equals("-")) {
                    emitDirectRegisterExpression(binary.left(), REG_RESULT);
                    emitDirectRegisterExpression(binary.right(), REG_WORK);
                    builder.emit(Asm.s(Asm.r(REG_WORK), Asm.r(REG_RESULT)), "left-right");
                } else {
                    emitDirectRegisterExpression(binary.left(), REG_WORK);
                    emitDirectRegisterExpression(binary.right(), REG_RESULT);
                    emitBinaryOperation(binary.operator(), leftType, rightType);
                }
                return;
            }

            if (calleeSavedDepth14 == 0 && calleeSavedUsed.contains(REG_WORK2)) {
                calleeSavedDepth14 = 1;
                ExpressionIr left = binary.left();
                if (left instanceof ReferenceIr ref
                    && (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)) {
                    Integer reg = variableRegisters.get(ref.name());
                    if (reg != null) {
                        builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_WORK2)), "left->R14");
                    } else {
                        int offset = ref.kind() == ReferenceKind.LOCAL
                            ? localOffsets.get(ref.name())
                            : parameterOffsets.get(ref.name());
                        IrType storageType = ref.kind() == ReferenceKind.PARAMETER
                            ? parameterStorageType(ref.type()) : ref.type();
                        loadFromFrameIntoReg(storageType, offset, REG_WORK2);
                    }
                } else if (left instanceof IntegerLiteralIr lit) {
                    builder.emit(Asm.li(REG_WORK2, parseNumeric(lit.lexeme())), "left->R14");
                } else if (left instanceof BooleanLiteralIr bool) {
                    builder.emit(Asm.li(REG_WORK2, bool.value() ? 1 : 0), "left->R14");
                } else {
                    emitExpression(left);
                    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK2)), "left->R14");
                }
            } else if (calleeSavedDepth14 == 0) {
                calleeSavedDepth14 = 1;
                emitExpression(binary.left());
                pushResult();
            } else {
                calleeSavedDepth14++;
                emitExpression(binary.left());
                pushResult();
            }
            emitExpression(binary.right());
            if (calleeSavedDepth14 == 1) {
                calleeSavedDepth14 = 0;
                if (calleeSavedUsed.contains(REG_WORK2)) {
                    builder.emit(Asm.mov(Asm.r(REG_WORK2), Asm.r(REG_WORK)), "R14->R2");
                } else {
                    popInto(REG_WORK);
                }
            } else {
                calleeSavedDepth14--;
                popInto(REG_WORK);
            }
            emitBinaryOperation(binary.operator(), leftType, rightType);
        }

        private boolean canEmitDirectRegisterExpression(ExpressionIr expression) {
            if (expression instanceof IntegerLiteralIr || expression instanceof CharacterLiteralIr
                || expression instanceof BooleanLiteralIr || expression instanceof StringLiteralIr) {
                return true;
            }
            if (expression instanceof ReferenceIr ref) {
                if (ref.kind() != ReferenceKind.LOCAL && ref.kind() != ReferenceKind.PARAMETER) {
                    return false;
                }
                IrType type = ref.kind() == ReferenceKind.PARAMETER
                    ? parameterStorageType(ref.type()) : ref.type();
                return isSingleWordDirectRegisterType(type);
            }
            return false;
        }

        private boolean isSingleWordDirectRegisterType(IrType type) {
            return !isDouble(type)
                && !isHandle(type)
                && !isFuncPtr(type)
                && type.aggregateKind() == null
                && type.arrayLengths().isEmpty();
        }

        private void emitDirectRegisterExpression(ExpressionIr expression, int targetRegister) {
            if (expression instanceof IntegerLiteralIr integerLiteral) {
                builder.emit(Asm.li(targetRegister, parseNumeric(integerLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof CharacterLiteralIr characterLiteral) {
                builder.emit(Asm.li(targetRegister, parseCharacter(characterLiteral.lexeme())), null);
                return;
            }
            if (expression instanceof BooleanLiteralIr booleanLiteral) {
                builder.emit(Asm.li(targetRegister, booleanLiteral.value() ? 1 : 0), null);
                return;
            }
            if (expression instanceof StringLiteralIr stringLiteral) {
                builder.emit(Asm.li(targetRegister, literalSymbol(stringLiteral.lexeme())), null);
                return;
            }
            ReferenceIr reference = (ReferenceIr) expression;
            Integer allocatedRegister = variableRegisters.get(reference.name());
            if (allocatedRegister != null) {
                builder.emit(Asm.mov(Asm.r(allocatedRegister), Asm.r(targetRegister)), null);
                return;
            }
            if (reference.kind() == ReferenceKind.LOCAL) {
                loadFromFrameIntoReg(reference.type(), localOffsets.get(reference.name()), targetRegister);
            } else {
                loadFromFrameIntoReg(parameterStorageType(reference.type()), parameterOffsets.get(reference.name()), targetRegister);
            }
        }

        private void emitLogicalBinary(BinaryIr binary) {
            Label shortCircuit = builder.label();
            Label endLabel = builder.label();

            emitExpression(binary.left());
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            if (binary.operator().equals("&&")) {
                builder.emit(Asm.jeq(shortCircuit.id()), null);
            } else {
                builder.emit(Asm.jne(shortCircuit.id()), null);
            }

            emitExpression(binary.right());
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            if (binary.operator().equals("&&")) {
                builder.emit(Asm.jeq(shortCircuit.id()), null);
                builder.emit(Asm.li(REG_RESULT, 1), null);
            } else {
                builder.emit(Asm.jne(shortCircuit.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
            }
            builder.emit(Asm.jmp(endLabel.id()), null);

            builder.mark(shortCircuit);
            if (binary.operator().equals("&&")) {
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
            } else {
                builder.emit(Asm.li(REG_RESULT, 1), null);
            }
            builder.mark(endLabel);
        }

        private void emitBinaryOperation(String operator, IrType leftType, IrType rightType) {
            switch (operator) {
                case "+" -> emitAddOrSubtract(true, leftType, rightType);
                case "-" -> emitAddOrSubtract(false, leftType, rightType);
                case "*" -> emitMultiply();
                case "/" -> emitDivisionOrModulo(false);
                case "%" -> emitDivisionOrModulo(true);
                case "==" -> emitComparisonResult(Asm::jeq, null);
                case "!=" -> emitComparisonResult(Asm::jne, null);
                case "<" -> emitComparisonResult(Asm::jgt, null);
                case "<=" -> emitComparisonResult(Asm::jlt, Asm::jmp);
                case ">" -> emitComparisonResult(Asm::jlt, null);
                case ">=" -> emitComparisonResult(Asm::jgt, Asm::jmp);
                case "&" -> {
                    builder.emit(Asm.inv(Asm.r(REG_WORK)), null);
                    builder.emit(Asm.szc(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                }
                case "|" -> builder.emit(Asm.soc(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                case "^" -> builder.emit(Asm.xor(Asm.r(REG_WORK), REG_RESULT), null);
                case "<<" -> {
                    Label done = builder.label();
                    Label loop = builder.label();
                    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_TEMP)), null);
                    builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.ci(REG_TEMP, 0), null);
                    builder.emit(Asm.jle(done.id()), null);
                    builder.mark(loop);
                    builder.emit(Asm.sla(REG_RESULT, 1), null);
                    builder.emit(Asm.dec(Asm.r(REG_TEMP)), null);
                    builder.emit(Asm.jne(loop.id()), null);
                    builder.mark(done);
                }
                case ">>" -> {
                    Label done = builder.label();
                    Label loop = builder.label();
                    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_TEMP)), null);
                    builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.ci(REG_TEMP, 0), null);
                    builder.emit(Asm.jle(done.id()), null);
                    builder.mark(loop);
                    builder.emit(Asm.sra(REG_RESULT, 1), null);
                    builder.emit(Asm.dec(Asm.r(REG_TEMP)), null);
                    builder.emit(Asm.jne(loop.id()), null);
                    builder.mark(done);
                }
                default -> throw new UnsupportedOperationException("Unsupported binary operator " + operator);
            }
        }

        private boolean tryEmitByteExtractBinary(BinaryIr binary) {
            if (binary.operator().equals("&")) {
                ExpressionIr lowSource = matchMaskedExpression(binary, 0x00FF);
                if (lowSource != null) {
                    emitExpression(lowSource);
                    builder.emit(Asm.andi(REG_RESULT, 0x00FF), "low byte extract");
                    return true;
                }
                return false;
            }

            ByteExtractPattern highExtract = matchHighByteExpression(binary);
            if (highExtract == null) {
                return false;
            }
            emitExpression(highExtract.source());
            builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "high byte extract");
            builder.emit(Asm.andi(REG_RESULT, 0x00FF), null);
            if (highExtract.orValue() != 0) {
                builder.emit(Asm.ori(REG_RESULT, highExtract.orValue()), null);
            }
            return true;
        }

        private boolean tryEmitVdpAddressWriteAssignment(AssignmentIr assignment) {
            if (!assignment.operator().equals("=") || !isByteSized(lvalueType(assignment.target()))) {
                return false;
            }
            if (!isConstantDerefTarget(assignment.target(), 0x8C02)) {
                return false;
            }

            ExpressionIr lowSource = matchLowByteExpression(assignment.value());
            if (lowSource != null) {
                emitExpression(lowSource);
                builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "VDPWA fused LSB");
                builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write LSB");
                return true;
            }

            ByteExtractPattern highExtract = matchHighByteExpression(assignment.value());
            if (highExtract != null) {
                emitExpression(highExtract.source());
                if (highExtract.orValue() != 0) {
                    builder.emit(Asm.ori(REG_RESULT, highExtract.orValue() << 8), "VDPWA high-byte OR");
                }
                builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write MSB");
                return true;
            }

            return false;
        }

        private boolean isConstantDerefTarget(ExpressionIr target, int address) {
            if (target instanceof UnaryIr unary && unary.operator().equals("*")) {
                Integer actual = constantInteger(unary.operand());
                if (actual == null && unary.operand() instanceof ReferenceIr ref && ref.kind() == ReferenceKind.LOCAL) {
                    actual = constantLocalValues.get(ref.name());
                }
                return actual != null && (actual & 0xFFFF) == address;
            }
            return false;
        }

        private ByteExtractPattern matchHighByteExpression(ExpressionIr expression) {
            if (expression instanceof BinaryIr binary && binary.operator().equals("|")) {
                Integer leftConst = extractIntegerLiteral(binary.left());
                if (leftConst != null && (leftConst & 0xFF00) == 0) {
                    ExpressionIr highSource = matchHighByteExtract(binary.right());
                    return highSource == null ? null : new ByteExtractPattern(highSource, leftConst & 0x00FF);
                }
                Integer rightConst = extractIntegerLiteral(binary.right());
                if (rightConst != null && (rightConst & 0xFF00) == 0) {
                    ExpressionIr highSource = matchHighByteExtract(binary.left());
                    return highSource == null ? null : new ByteExtractPattern(highSource, rightConst & 0x00FF);
                }
                return null;
            }

            ExpressionIr highSource = matchHighByteExtract(expression);
            return highSource == null ? null : new ByteExtractPattern(highSource, 0);
        }

        private ExpressionIr matchHighByteExtract(ExpressionIr expression) {
            if (expression instanceof BinaryIr shift && shift.operator().equals(">>")) {
                Integer shiftAmount = extractIntegerLiteral(shift.right());
                if (shiftAmount != null && shiftAmount == 8 && shift.left() instanceof BinaryIr mask) {
                    return matchMaskedExpression(mask, 0xFF00);
                }
            }
            if (expression instanceof BinaryIr divide && divide.operator().equals("/")) {
                Integer divisor = extractIntegerLiteral(divide.right());
                if (divisor != null && divisor == 256) {
                    return divide.left();
                }
            }
            return null;
        }

        private ExpressionIr matchLowByteExpression(ExpressionIr expression) {
            if (expression instanceof BinaryIr binary && binary.operator().equals("&")) {
                return matchMaskedExpression(binary, 0x00FF);
            }
            return null;
        }

        private ExpressionIr matchMaskedExpression(BinaryIr binary, int mask) {
            if (!binary.operator().equals("&")) {
                return null;
            }
            Integer leftConst = extractIntegerLiteral(binary.left());
            if (leftConst != null && (leftConst & 0xFFFF) == mask) {
                return binary.right();
            }
            Integer rightConst = extractIntegerLiteral(binary.right());
            if (rightConst != null && (rightConst & 0xFFFF) == mask) {
                return binary.left();
            }
            return null;
        }

        private Integer constantInteger(ExpressionIr expression) {
            if (expression instanceof IntegerLiteralIr literal) {
                return parseNumeric(literal.lexeme());
            }
            if (expression instanceof CharacterLiteralIr literal) {
                return parseCharacter(literal.lexeme());
            }
            if (expression instanceof BooleanLiteralIr bool) {
                return bool.value() ? 1 : 0;
            }
            if (expression instanceof CastIr cast) {
                return constantInteger(cast.expression());
            }
            return null;
        }

        private record ByteExtractPattern(ExpressionIr source, int orValue) {}

        // ---- Strength reduction: mul/div/mod by powers of two ----

        private boolean tryEmitStrengthReducedBinary(BinaryIr binary, IrType leftType, IrType rightType) {
            String op = binary.operator();

            if (op.equals("*")) {
                Integer rightConst = extractIntegerLiteral(binary.right());
                if (rightConst != null && isPowerOfTwo(rightConst)) {
                    emitExpression(binary.left());
                    builder.emit(Asm.sla(REG_RESULT, log2(rightConst)), null);
                    return true;
                }
                Integer leftConst = extractIntegerLiteral(binary.left());
                if (leftConst != null && isPowerOfTwo(leftConst)) {
                    emitExpression(binary.right());
                    builder.emit(Asm.sla(REG_RESULT, log2(leftConst)), null);
                    return true;
                }
                return false;
            }

            if (op.equals("/") || op.equals("%")) {
                Integer rightConst = extractIntegerLiteral(binary.right());
                if (rightConst != null && isPowerOfTwo(rightConst) && rightConst > 1) {
                    emitExpression(binary.left());
                    boolean isUnsigned = leftType.name().equals("char") || leftType.name().equals("bool");
                    int shift = log2(rightConst);
                    if (op.equals("/")) {
                        if (isUnsigned) {
                            builder.emit(Asm.srl(REG_RESULT, shift), null);
                        } else {
                            emitSignedDivideByPowerOfTwo(shift);
                        }
                    } else {
                        int mask = rightConst - 1;
                        if (isUnsigned) {
                            builder.emit(Asm.andi(REG_RESULT, mask), null);
                        } else {
                            emitSignedModuloByPowerOfTwo(shift, mask);
                        }
                    }
                    return true;
                }
                return false;
            }

            if (op.equals("&") || op.equals("|")) {
                Integer rightConst = extractIntegerLiteral(binary.right());
                Integer leftConst = extractIntegerLiteral(binary.left());
                if (rightConst == null && leftConst == null) {
                    return false;
                }
                if (rightConst != null && leftConst != null) {
                    return false;
                }
                int mask = (rightConst != null ? rightConst : leftConst) & 0xFFFF;
                if (op.equals("&")) {
                    if (mask == 0xFFFF) {
                        emitExpression(rightConst != null ? binary.left() : binary.right());
                        return true;
                    }
                    if (mask == 0x0000) {
                        builder.emit(Asm.clr(Asm.r(REG_RESULT)), "and zero");
                        return true;
                    }
                    emitExpression(rightConst != null ? binary.left() : binary.right());
                    builder.emit(Asm.andi(REG_RESULT, mask), "and immediate");
                } else {
                    if (mask == 0x0000) {
                        emitExpression(rightConst != null ? binary.left() : binary.right());
                        return true;
                    }
                    if (mask == 0xFFFF) {
                        builder.emit(Asm.seto(Asm.r(REG_RESULT)), "or ones");
                        return true;
                    }
                    emitExpression(rightConst != null ? binary.left() : binary.right());
                    builder.emit(Asm.ori(REG_RESULT, mask), "or immediate");
                }
                return true;
            }

            return false;
        }

        private boolean tryEmitShiftBinary(BinaryIr binary) {
            String op = binary.operator();
            if (!op.equals("<<") && !op.equals(">>")) {
                return false;
            }

            Integer shift = extractIntegerLiteral(binary.right());
            if (shift != null) {
                emitExpression(binary.left());
                if (shift > 0) {
                    if (op.equals("<<")) {
                        builder.emit(Asm.sla(REG_RESULT, shift), null);
                    } else {
                        builder.emit(Asm.sra(REG_RESULT, shift), null);
                    }
                }
                return true;
            }

            emitExpression(binary.left());
            pushResult();
            emitExpression(binary.right());
            popInto(REG_WORK);
            Label loop = builder.label();
            Label done = builder.label();
            builder.emit(Asm.ci(REG_WORK, 0), null);
            builder.emit(Asm.jle(done.id()), null);
            builder.mark(loop);
            if (op.equals("<<")) {
                builder.emit(Asm.sla(REG_RESULT, 1), null);
            } else {
                builder.emit(Asm.sra(REG_RESULT, 1), null);
            }
            builder.emit(Asm.dec(Asm.r(REG_WORK)), null);
            builder.emit(Asm.jne(loop.id()), null);
            builder.mark(done);
            return true;
        }

        private void emitSignedDivideByPowerOfTwo(int shift) {
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
            builder.emit(Asm.sra(REG_WORK, 15), null);
            int mask = (1 << shift) - 1;
            builder.emit(Asm.andi(REG_WORK, mask), null);
            builder.emit(Asm.a(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.sra(REG_RESULT, shift), null);
        }

        private void emitSignedModuloByPowerOfTwo(int shift, int mask) {
            Label done = builder.label();
            Label negative = builder.label();
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
            builder.emit(Asm.andi(REG_RESULT, mask), null);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jeq(done.id()), null);
            builder.emit(Asm.ci(REG_WORK, 0), null);
            builder.emit(Asm.jlt(negative.id()), null);
            builder.emit(Asm.jmp(done.id()), null);
            builder.mark(negative);
            builder.emit(Asm.ai(REG_RESULT, -(1 << shift)), null);
            builder.mark(done);
        }

        private static Integer extractIntegerLiteral(ExpressionIr expr) {
            if (expr instanceof IntegerLiteralIr lit) {
                try {
                    return parseNumeric(lit.lexeme());
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            return null;
        }

        private static boolean isPowerOfTwo(int n) {
            return n > 0 && (n & (n - 1)) == 0;
        }

        private static int log2(int n) {
            return 31 - Integer.numberOfLeadingZeros(n);
        }

        private void emitFloatBinary(BinaryIr binary, IrType leftType, IrType rightType) {
            String operator = binary.operator();
            switch (operator) {
                case "+", "-", "*", "/" -> emitFloatArithmetic(binary, leftType, rightType);
                case "==", "!=", "<", "<=", ">", ">=" -> emitFloatComparison(binary, leftType, rightType);
                default -> throw new UnsupportedOperationException("Unsupported float binary operator " + operator);
            }
        }

        private void emitFloatArithmetic(BinaryIr binary, IrType leftType, IrType rightType) {
            String runtimeFunc = switch (binary.operator()) {
                case "+" -> "__adddf3";
                case "-" -> "__subdf3";
                case "*" -> "__muldf3";
                case "/" -> "__divdf3";
                default -> throw new UnsupportedOperationException();
            };

            pushRegister(REG_FRAME);
            emitExpression(binary.right());
            pushDoubleTemp(rightType);
            emitExpression(binary.left());
            pushDoubleTemp(leftType);

            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_WORK)), null);
            builder.emit(Asm.ai(REG_WORK, 8), null);
            builder.emit(Asm.bl(Asm.sym(runtimeFunc)), runtimeFunc);
            builder.emit(Asm.ai(REG_STACK, 16), "drop double args");
            popInto(REG_FRAME);
        }

        private void emitFloatComparison(BinaryIr binary, IrType leftType, IrType rightType) {
            pushRegister(REG_FRAME);
            emitExpression(binary.right());
            pushDoubleTemp(rightType);
            emitExpression(binary.left());
            pushDoubleTemp(leftType);

            String runtimeFunc = binary.operator().equals("==") || binary.operator().equals("!=")
                ? "__eqdf2"
                : "d_compare";
            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_WORK)), null);
            builder.emit(Asm.ai(REG_WORK, 8), null);
            builder.emit(Asm.bl(Asm.sym(runtimeFunc)), runtimeFunc);
            builder.emit(Asm.ai(REG_STACK, 16), "drop double args");
            popInto(REG_FRAME);

            if (binary.operator().equals("==")) {
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                Label eqLabel = builder.label();
                Label endLabel = builder.label();
                builder.emit(Asm.jeq(eqLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(eqLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(endLabel);
            } else if (binary.operator().equals("!=")) {
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                Label neLabel = builder.label();
                Label endLabel = builder.label();
                builder.emit(Asm.jne(neLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(neLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(endLabel);
            } else if (binary.operator().equals("<")) {
                Label ltLabel = builder.label();
                Label endLabel = builder.label();
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                builder.emit(Asm.jlt(ltLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(ltLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(endLabel);
            } else if (binary.operator().equals("<=")) {
                Label leLabel = builder.label();
                Label endLabel = builder.label();
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                builder.emit(Asm.jlt(leLabel.id()), null);
                builder.emit(Asm.jeq(leLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(leLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(endLabel);
            } else if (binary.operator().equals(">")) {
                Label gtLabel = builder.label();
                Label endLabel = builder.label();
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                builder.emit(Asm.jgt(gtLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(gtLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(endLabel);
            } else if (binary.operator().equals(">=")) {
                Label geLabel = builder.label();
                Label endLabel = builder.label();
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                builder.emit(Asm.jgt(geLabel.id()), null);
                builder.emit(Asm.jeq(geLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(geLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(endLabel);
            }
        }

        private void emitFloatLiteral(FloatLiteralIr floatLiteral) {
            String lexeme = floatLiteral.lexeme();
            String symbol = "$float_" + lexeme.replace('.', '_').replace('-', 'n');
            builder.emit(Asm.li(REG_SCRATCH, symbol), null);
            builder.emit(Asm.mov(Asm.ind(REG_SCRATCH), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.mov(Asm.idx(2, REG_SCRATCH), Asm.r(REG_RESULT + 1)), null);
            builder.emit(Asm.mov(Asm.idx(4, REG_SCRATCH), Asm.r(REG_RESULT + 2)), null);
            builder.emit(Asm.mov(Asm.idx(6, REG_SCRATCH), Asm.r(REG_RESULT + 3)), null);
        }

        private void pushDoubleResult(IrType type) {
            if (isDouble(type)) {
                pushRegister(REG_RESULT);
                pushRegister(REG_RESULT + 1);
                pushRegister(REG_RESULT + 2);
                pushRegister(REG_RESULT + 3);
            } else {
                emitIntToDouble(REG_RESULT);
                pushRegister(REG_RESULT);
                pushRegister(REG_RESULT + 1);
                pushRegister(REG_RESULT + 2);
                pushRegister(REG_RESULT + 3);
            }
        }

        private void pushDoubleTemp(IrType type) {
            if (!isDouble(type)) {
                emitIntToDouble(REG_RESULT);
            }
            pushRegister(REG_RESULT + 3);
            pushRegister(REG_RESULT + 2);
            pushRegister(REG_RESULT + 1);
            pushRegister(REG_RESULT);
        }

        private void popDoubleInto(int baseRegister) {
            popInto(baseRegister + 3);
            popInto(baseRegister + 2);
            popInto(baseRegister + 1);
            popInto(baseRegister);
        }

        private void emitIntToDouble(int intRegister) {
            pushRegister(REG_FRAME);
            builder.emit(Asm.mov(Asm.r(intRegister), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.bl(Asm.sym("__floatsidf")), "__floatsidf");
            popInto(REG_FRAME);
        }

        private void emitDoubleToInt() {
            Label positive = builder.label();
            Label afterSign = builder.label();
            Label zero = builder.label();
            Label applySign = builder.label();
            Label negativeResult = builder.label();
            Label done = builder.label();

            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(5)), null);
            builder.emit(Asm.sra(5, 8), null);
            builder.emit(Asm.ci(5, 0), null);
            builder.emit(Asm.jeq(zero.id()), null);
            builder.emit(Asm.jgt(positive.id()), null);

            builder.emit(Asm.neg(Asm.r(5)), null);
            builder.emit(Asm.ai(5, -65), null);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(6)), null);
            builder.emit(Asm.andi(6, 0x00FF), null);
            builder.emit(Asm.neg(Asm.r(6)), null);
            builder.emit(Asm.andi(6, 0x00FF), null);
            builder.emit(Asm.li(14, 1), null);
            builder.emit(Asm.jmp(afterSign.id()), null);

            builder.mark(positive);
            builder.emit(Asm.ai(5, -64), null);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(6)), null);
            builder.emit(Asm.andi(6, 0x00FF), null);
            builder.emit(Asm.clr(Asm.r(14)), null);

            builder.mark(afterSign);
            builder.emit(Asm.ci(5, 0), null);
            builder.emit(Asm.jlt(zero.id()), null);
            builder.emit(Asm.jeq(applySign.id()), null);

            emitAppendTiRealDigit(REG_WORK, true);
            builder.emit(Asm.ci(5, 1), null);
            builder.emit(Asm.jeq(applySign.id()), null);
            emitAppendTiRealDigit(REG_WORK, false);
            builder.emit(Asm.ci(5, 2), null);
            builder.emit(Asm.jeq(applySign.id()), null);
            emitAppendTiRealDigit(REG_TEMP, true);
            builder.emit(Asm.ci(5, 3), null);
            builder.emit(Asm.jeq(applySign.id()), null);
            emitAppendTiRealDigit(REG_TEMP, false);
            builder.emit(Asm.ci(5, 4), null);
            builder.emit(Asm.jeq(applySign.id()), null);
            emitAppendTiRealDigit(4, true);
            builder.emit(Asm.ci(5, 5), null);
            builder.emit(Asm.jeq(applySign.id()), null);
            emitAppendTiRealDigit(4, false);

            builder.mark(applySign);
            builder.emit(Asm.ci(14, 0), null);
            builder.emit(Asm.jne(negativeResult.id()), null);
            builder.emit(Asm.mov(Asm.r(6), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.jmp(done.id()), null);

            builder.mark(negativeResult);
            builder.emit(Asm.neg(Asm.r(6)), null);
            builder.emit(Asm.mov(Asm.r(6), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.jmp(done.id()), null);

            builder.mark(zero);
            builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);

            builder.mark(done);
        }

        private void emitAppendTiRealDigit(int wordRegister, boolean highByte) {
            if (highByte) {
                builder.emit(Asm.mov(Asm.r(wordRegister), Asm.r(7)), null);
                builder.emit(Asm.sra(7, 8), null);
            } else {
                builder.emit(Asm.mov(Asm.r(wordRegister), Asm.r(7)), null);
                builder.emit(Asm.andi(7, 0x00FF), null);
            }
            builder.emit(Asm.mov(Asm.r(6), Asm.r(REG_ORDINAL)), null);
            builder.emit(Asm.sla(6, 6), null);
            builder.emit(Asm.mov(Asm.r(REG_ORDINAL), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.sla(REG_SCRATCH, 5), null);
            builder.emit(Asm.a(Asm.r(REG_SCRATCH), Asm.r(6)), null);
            builder.emit(Asm.mov(Asm.r(REG_ORDINAL), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.sla(REG_SCRATCH, 2), null);
            builder.emit(Asm.a(Asm.r(REG_SCRATCH), Asm.r(6)), null);
            builder.emit(Asm.a(Asm.r(7), Asm.r(6)), null);
        }

        private void emitNegateDouble() {
            Label negative = builder.label();
            Label done = builder.label();

            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(5)), null);
            builder.emit(Asm.sra(5, 8), null);
            builder.emit(Asm.ci(5, 0), null);
            builder.emit(Asm.jeq(done.id()), null);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(6)), null);
            builder.emit(Asm.andi(6, 0x00FF), null);
            builder.emit(Asm.ci(5, 0), null);
            builder.emit(Asm.jlt(negative.id()), null);

            builder.emit(Asm.inc(Asm.r(5)), null);
            builder.emit(Asm.neg(Asm.r(5)), null);
            builder.emit(Asm.neg(Asm.r(6)), null);
            builder.emit(Asm.andi(6, 0x00FF), null);
            builder.emit(Asm.sla(5, 8), null);
            builder.emit(Asm.mov(Asm.r(5), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.soc(Asm.r(6), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.jmp(done.id()), null);

            builder.mark(negative);
            builder.emit(Asm.neg(Asm.r(5)), null);
            builder.emit(Asm.dec(Asm.r(5)), null);
            builder.emit(Asm.neg(Asm.r(6)), null);
            builder.emit(Asm.andi(6, 0x00FF), null);
            builder.emit(Asm.sla(5, 8), null);
            builder.emit(Asm.mov(Asm.r(5), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.soc(Asm.r(6), Asm.r(REG_RESULT)), null);

            builder.mark(done);
        }

        private void emitAddOrSubtract(boolean addition, IrType leftType, IrType rightType) {
            if (isPointerLike(leftType) && isNumeric(rightType)) {
                emitMultiplyRegisterByConstant(REG_RESULT, storageSize(elementType(leftType)));
                if (addition) {
                    builder.emit(Asm.a(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                } else {
                    builder.emit(Asm.s(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                }
                builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                return;
            }
            if (addition && isNumeric(leftType) && isPointerLike(rightType)) {
                emitMultiplyRegisterByConstant(REG_WORK, storageSize(elementType(rightType)));
                builder.emit(Asm.a(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                return;
            }
            if (addition) {
                builder.emit(Asm.a(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
            } else {
                builder.emit(Asm.s(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
            }
        }

        private void emitMultiplyRegisterByConstant(int register, int factor) {
            if (factor <= 1) {
                return;
            }
            if (isPowerOfTwo(factor)) {
                builder.emit(Asm.sla(register, log2(factor)), null);
                return;
            }
            builder.emit(Asm.mov(Asm.r(register), Asm.r(REG_SCRATCH)), null);
            for (int i = 1; i < factor; i++) {
                builder.emit(Asm.a(Asm.r(REG_SCRATCH), Asm.r(register)), null);
            }
        }

        private void emitMultiply() {
            Label leftNegative = builder.label();
            Label rightCheck = builder.label();
            Label rightNegative = builder.label();
            Label multiply = builder.label();
            Label finish = builder.label();

            builder.emit(Asm.clr(Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.ci(REG_WORK, 0), null);
            builder.emit(Asm.jlt(leftNegative.id()), null);
            builder.emit(Asm.jmp(rightCheck.id()), null);
            builder.mark(leftNegative);
            builder.emit(Asm.neg(Asm.r(REG_WORK)), null);
            builder.emit(Asm.inc(Asm.r(REG_SCRATCH)), null);
            builder.mark(rightCheck);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jlt(rightNegative.id()), null);
            builder.emit(Asm.jmp(multiply.id()), null);
            builder.mark(rightNegative);
            builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
            builder.emit(Asm.inc(Asm.r(REG_SCRATCH)), null);
            builder.mark(multiply);
            builder.emit(Asm.andi(REG_SCRATCH, 1), null);
            builder.emit(Asm.mpy(Asm.r(REG_RESULT), REG_WORK), null);
            builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.ci(REG_SCRATCH, 0), null);
            builder.emit(Asm.jeq(finish.id()), null);
            builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
            builder.mark(finish);
        }

        private void emitDivisionOrModulo(boolean modulo) {
            Label dividendNegative = builder.label();
            Label divisorCheck = builder.label();
            Label divisorNegative = builder.label();
            Label divide = builder.label();
            Label zeroDivisor = builder.label();
            Label applySign = builder.label();
            Label finish = builder.label();

            builder.emit(Asm.clr(Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.clr(Asm.r(REG_TEMP)), null);
            builder.emit(Asm.ci(REG_WORK, 0), null);
            builder.emit(Asm.jlt(dividendNegative.id()), null);
            builder.emit(Asm.jmp(divisorCheck.id()), null);
            builder.mark(dividendNegative);
            builder.emit(Asm.neg(Asm.r(REG_WORK)), null);
            builder.emit(Asm.inc(Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.li(REG_TEMP, 1), null);
            builder.mark(divisorCheck);
            builder.emit(Asm.ci(REG_RESULT, 0), null);
            builder.emit(Asm.jeq(zeroDivisor.id()), null);
            builder.emit(Asm.jlt(divisorNegative.id()), null);
            builder.emit(Asm.jmp(divide.id()), null);
            builder.mark(divisorNegative);
            builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
            builder.emit(Asm.inc(Asm.r(REG_SCRATCH)), null);
            builder.mark(divide);
            builder.emit(Asm.andi(REG_SCRATCH, 1), null);
            pushRegister(REG_SCRATCH);
            pushRegister(REG_TEMP);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
            builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_TEMP)), null);
            builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.r(REG_WORK)), null);
            builder.emit(Asm.div(Asm.r(REG_SCRATCH), REG_RESULT), null);
            popInto(REG_TEMP);
            popInto(REG_SCRATCH);
            builder.emit(Asm.jmp(applySign.id()), null);

            builder.mark(zeroDivisor);
            builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
            builder.emit(Asm.clr(Asm.r(REG_WORK)), null);

            builder.mark(applySign);
            if (modulo) {
                builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                builder.emit(Asm.ci(REG_TEMP, 0), null);
                builder.emit(Asm.jeq(finish.id()), null);
                builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
            } else {
                builder.emit(Asm.ci(REG_SCRATCH, 0), null);
                builder.emit(Asm.jeq(finish.id()), null);
                builder.emit(Asm.neg(Asm.r(REG_RESULT)), null);
            }
            builder.mark(finish);
        }

        private void emitComparisonResult(
            java.util.function.IntFunction<Asm.Statement> trueBranch,
            java.util.function.IntFunction<Asm.Statement> falseBranch
        ) {
            Label trueLabel = builder.label();
            Label endLabel = builder.label();
            builder.emit(Asm.c(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
            if (falseBranch == null) {
                builder.emit(trueBranch.apply(trueLabel.id()), null);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.jmp(endLabel.id()), null);
                builder.mark(trueLabel);
                builder.emit(Asm.li(REG_RESULT, 1), null);
            } else {
                Label falseLabel = builder.label();
                builder.emit(trueBranch.apply(falseLabel.id()), null);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.emit(falseBranch.apply(endLabel.id()), null);
                builder.mark(falseLabel);
                builder.emit(Asm.clr(Asm.r(REG_RESULT)), null);
            }
            builder.mark(endLabel);
        }

        private boolean isPatternLocalTarget(ExpressionIr expr) {
            if (expr instanceof ReferenceIr ref && ref.kind() == ReferenceKind.LOCAL) {
                return patternLocalNames.contains(ref.name());
            }
            if (expr instanceof IndexIr idx) {
                return isPatternLocalTarget(idx.target());
            }
            if (expr instanceof MemberAccessIr ma) {
                return isPatternLocalTarget(ma.target());
            }
            if (expr instanceof UnaryIr unary && unary.operator().equals("*")) {
                return isPatternLocalTarget(unary.operand());
            }
            return false;
        }

        private void emitAssignment(AssignmentIr assignment) {
            IrType targetType = lvalueType(assignment.target());
            if (isPatternLocalTarget(assignment.target())) {
                throw new UnsupportedOperationException("Cannot assign to pattern-initialized local (read-only)");
            }
            if (isFuncPtr(targetType)) {
                emitAddress(assignment.target());
                pushResult();
                emitExpression(assignment.value());
                builder.emit(Asm.mov(Asm.ind(REG_STACK), Asm.r(REG_WORK)), "funcptr dest");
                builder.emit(Asm.mov(Asm.ind(REG_RESULT), Asm.r(REG_TEMP)), "funcptr load w0");
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.ind(REG_WORK)), "funcptr store w0");
                builder.emit(Asm.mov(Asm.idx(2, REG_RESULT), Asm.r(REG_TEMP)), "funcptr load w1");
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.idx(2, REG_WORK)), "funcptr store w1");
                builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(REG_TEMP)), "funcptr free");
                return;
            }
            if (isHandle(targetType)) {
                emitAddress(assignment.target());
                pushResult();
                emitExpression(assignment.value());
                popInto(REG_WORK);
                builder.emit(Asm.mov(Asm.ind(REG_RESULT), Asm.r(REG_TEMP)), null);
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.ind(REG_WORK)), null);
                builder.emit(Asm.mov(Asm.idx(2, REG_RESULT), Asm.r(REG_TEMP)), null);
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.idx(2, REG_WORK)), null);
                return;
            }
            if (isDouble(targetType)) {
                emitAddress(assignment.target());

                if (assignment.operator().equals("=")) {
                    pushResult();
                    emitExpression(assignment.value());
                    popInto(REG_SCRATCH);
                    emitStoreToAddress(targetType, REG_SCRATCH, REG_RESULT);
                    return;
                }

                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                pushRegister(REG_FRAME);
                pushRegister(REG_SCRATCH);
                emitLoadFromAddress(targetType, REG_SCRATCH, REG_RESULT);
                pushDoubleTemp(targetType);

                emitExpression(assignment.value());
                pushDoubleTemp(valueType(assignment.value()));

                String runtimeFunc = switch (assignment.operator().substring(0, assignment.operator().length() - 1)) {
                    case "+" -> "__adddf3";
                    case "-" -> "__subdf3";
                    case "*" -> "__muldf3";
                    case "/" -> "__divdf3";
                    default -> throw new UnsupportedOperationException();
                };
                builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_WORK)), null);
                builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_RESULT)), null);
                builder.emit(Asm.ai(REG_RESULT, 8), null);
                builder.emit(Asm.bl(Asm.sym(runtimeFunc)), runtimeFunc);
                builder.emit(Asm.ai(REG_STACK, 16), "drop double args");

                popInto(REG_SCRATCH);
                emitStoreToAddress(targetType, REG_SCRATCH, REG_RESULT);
                popInto(REG_FRAME);
                return;
            }
            if (assignment.operator().equals("=")
                && assignment.target() instanceof ReferenceIr ref
                && ref.kind() == ReferenceKind.LOCAL
                && patternLocalNames.contains(ref.name())) {
                throw new UnsupportedOperationException("Cannot assign to pattern-initialized local '" + ref.name() + "' (read-only)");
            }
            if (assignment.operator().equals("=")
                && assignment.target() instanceof ReferenceIr ref
                && (ref.kind() == ReferenceKind.LOCAL || ref.kind() == ReferenceKind.PARAMETER)) {
                Integer dstReg = variableRegisters.get(ref.name());
                // If the value is also a register-allocated variable, move directly.
                if (assignment.value() instanceof ReferenceIr valueRef) {
                    Integer srcReg = variableRegisters.get(valueRef.name());
                    if (srcReg != null && dstReg != null) {
                        builder.emit(Asm.mov(Asm.r(srcReg), Asm.r(dstReg)), null);
                        return;
                    }
                }
                emitExpression(assignment.value());
                if (dstReg != null) {
                    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(dstReg)), null);
                    return;
                }
                IrType storageType = ref.kind() == ReferenceKind.PARAMETER ? parameterStorageType(ref.type()) : ref.type();
                int offset = ref.kind() == ReferenceKind.LOCAL ? localOffsets.get(ref.name()) : parameterOffsets.get(ref.name());
                emitStoreToFrame(storageType, REG_RESULT, offset);
                return;
            }

            emitAddress(assignment.target());
            pushResult();

            if (assignment.operator().equals("=")) {
                emitExpression(assignment.value());
                popInto(REG_SCRATCH);
                emitStoreToAddress(targetType, REG_SCRATCH, REG_RESULT);
                return;
            }

            emitExpression(assignment.value());
            popInto(REG_SCRATCH);
            pushRegister(REG_SCRATCH);
            pushResult();
            emitLoadFromAddress(targetType, REG_SCRATCH, REG_RESULT);
            popInto(REG_WORK);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
            builder.emit(Asm.mov(Asm.r(REG_SCRATCH), Asm.r(REG_WORK)), null);
            emitBinaryOperation(assignment.operator().substring(0, assignment.operator().length() - 1), decayIfNeeded(targetType), valueType(assignment.value()));
            popInto(REG_SCRATCH);
            emitStoreToAddress(targetType, REG_SCRATCH, REG_RESULT);
        }

        private boolean isFuncPtrFuncRef(ExpressionIr expr) {
            return expr instanceof ReferenceIr r && r.kind() == ReferenceKind.FUNCTION
                && isFuncPtr(r.type());
        }

        private String funcRefName(ReferenceIr ref) {
            return ref.name();
        }

        /** Map a sequential argument slot to a physical register.
         *  With R9 as frame pointer, R8 is free for arg slot 7.
         *  Slots 0-7 → R1-R8. */
        private int argSlotToRegister(int slot) {
            return REG_RESULT + slot;
        }

        private boolean tryEmitDirectRegisterArguments(List<ExpressionIr> arguments, int maxRegisterArguments) {
            if (arguments.size() > maxRegisterArguments) {
                return false;
            }
            for (ExpressionIr argument : arguments) {
                if (!canEmitDirectRegisterExpression(argument)) {
                    return false;
                }
            }
            for (int i = 0; i < arguments.size(); i++) {
                emitDirectRegisterExpression(arguments.get(i), argSlotToRegister(i));
            }
            return true;
        }

        private void spillRegisterVars() {
            for (LocalIr local : function.locals()) {
                Integer reg = variableRegisters.get(local.name());
                if (reg != null) {
                    emitStoreToFrame(local.type(), reg, localOffsets.get(local.name()));
                }
            }
            for (ParameterIr param : function.parameters()) {
                Integer reg = variableRegisters.get(param.name());
                if (reg != null) {
                    emitStoreToFrame(parameterStorageType(param.type()), reg, parameterOffsets.get(param.name()));
                }
            }
        }

        private void restoreRegisterVars() {
            for (LocalIr local : function.locals()) {
                Integer reg = variableRegisters.get(local.name());
                if (reg != null) {
                    loadFromFrameIntoReg(local.type(), localOffsets.get(local.name()), reg);
                }
            }
            for (ParameterIr param : function.parameters()) {
                Integer reg = variableRegisters.get(param.name());
                if (reg != null) {
                    loadFromFrameIntoReg(parameterStorageType(param.type()), parameterOffsets.get(param.name()), reg);
                }
            }
        }

        private void emitCall(CallIr call) {
            Tms9900Module.NativeImport importEntry = importsByName.get(call.functionName());
            int maxArguments = importEntry != null ? 8 : 7;
            if (call.arguments().size() > maxArguments) {
                throw new UnsupportedOperationException("Calls with more than " + maxArguments + " arguments are not yet supported");
            }

            if (importEntry != null) {
                List<String> apiParamTypes = List.of();
                try {
                    ApiSymbol api = apiRegistry.lookup(call.functionName());
                    apiParamTypes = api.parameterTypes();
                } catch (IllegalArgumentException e) {
                    // Not found in API registry, use empty list
                }
                int handleArgCount = 0;
                for (ExpressionIr arg : call.arguments()) {
                    if (isHandle(valueType(arg))) handleArgCount++;
                }
                if (handleArgCount > 2) {
                    throw new UnsupportedOperationException("FC API calls with more than 2 handle arguments are not supported (got " + handleArgCount + ")");
                }
                boolean hasDoubleArg = false;
                for (ExpressionIr arg : call.arguments()) {
                    if (isDouble(valueType(arg))) {
                        hasDoubleArg = true;
                        break;
                    }
                }
                if (hasDoubleArg) {
                    // Double args are passed by pointer (FCMD/GCC ABI).
                    // Stage all args on stack, load pointers/values into registers,
                    // and clean up the staging area after the call.
                    int stagedBytes = 0;
                    for (int i = call.arguments().size() - 1; i >= 0; i--) {
                        ExpressionIr arg = call.arguments().get(i);
                        boolean isCallback = i < apiParamTypes.size() && apiParamTypes.get(i).startsWith("funcptr<")
                            && (arg instanceof FuncPtrLiteralIr || isFuncPtrFuncRef(arg));
                        if (isCallback) {
                            String funcName = arg instanceof FuncPtrLiteralIr fpl
                                ? fpl.functionName() : funcRefName((ReferenceIr)arg);
                            Integer addr = adapterAddrs.get(funcName);
                            if (addr != null) {
                                builder.emit(Asm.li(REG_RESULT, addr), "cb_adapter_" + funcName);
                            } else {
                                emitExpression(arg);
                            }
                            pushResult();
                            stagedBytes += 2;
                        } else if (isHandle(valueType(arg))) {
                            emitAddress(arg);
                            builder.emit(Asm.mov(Asm.absAddr(FC_CC_DEREF_HANDLE_DISPATCH), Asm.r(REG_WORK)), null);
                            builder.emit(Asm.bl(Asm.ind(REG_WORK)), "handle deref arg");
                            pushResult();
                            stagedBytes += 2;
                        } else {
                            emitExpression(arg);
                            if (isDouble(valueType(arg))) {
                                pushDoubleTemp(valueType(arg));
                                stagedBytes += 8;
                            } else {
                                pushResult();
                                stagedBytes += 2;
                            }
                        }
                    }
                    int storageOffset = 0;
                    for (int i = 0; i < Math.min(call.arguments().size(), 7); i++) {
                        IrType argType = valueType(call.arguments().get(i));
                        int argRegister = argSlotToRegister(i);
                        if (isDouble(argType)) {
                            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(argRegister)), null);
                            if (storageOffset != 0) {
                                builder.emit(Asm.ai(argRegister, storageOffset), null);
                            }
                            storageOffset += 8;
                        } else {
                            builder.emit(Asm.mov(storageOffset == 0
                                ? Asm.ind(REG_STACK)
                                : Asm.idx(storageOffset, REG_STACK), Asm.r(argRegister)), null);
                            storageOffset += 2;
                        }
                    }
                    boolean hasEighthArg = call.arguments().size() == 8;
                    int dispatchReg;
                    if (hasEighthArg) {
                        builder.emit(Asm.mov(Asm.idx(storageOffset, REG_STACK), Asm.r(REG_SCRATCH)), "fc_api arg8");
                        dispatchReg = REG_FRAME;
                        pushRegister(REG_FRAME);
                    } else {
                        dispatchReg = REG_FC_DISPATCH;
                    }
                    spillRegisterVars();
                    builder.emit(Asm.li(REG_ORDINAL, importEntry.ordinal()), null);
                    if (hasEighthArg || !fcDispatchLoaded) {
                        builder.emit(Asm.mov(Asm.absAddr(FC_API_DISPATCH), Asm.r(dispatchReg)), "fc_api dispatch pointer");
                        if (!hasEighthArg) fcDispatchLoaded = true;
                    }
                    builder.emit(Asm.bl(Asm.ind(dispatchReg)), "fc_api");
                    if (hasEighthArg) {
                        popInto(REG_FRAME);
                    }
                    restoreRegisterVars();
                    if (stagedBytes > 0) {
                        builder.emit(Asm.ai(REG_STACK, stagedBytes), "drop call args");
                    }
                } else {
                    int argc = call.arguments().size();
                    boolean directArguments = tryEmitDirectRegisterArguments(call.arguments(), 7);
                    if (!directArguments && argc > 1) {
                        for (int i = argc - 1; i >= 0; i--) {
                            ExpressionIr arg = call.arguments().get(i);
                            if (i < apiParamTypes.size() && apiParamTypes.get(i).startsWith("funcptr<")
                                && (arg instanceof FuncPtrLiteralIr || isFuncPtrFuncRef(arg))) {
                                String funcName = arg instanceof FuncPtrLiteralIr fpl
                                    ? fpl.functionName() : funcRefName((ReferenceIr)arg);
                                Integer addr = adapterAddrs.get(funcName);
                                if (addr != null) {
                                    builder.emit(Asm.li(REG_RESULT, addr), "cb_adapter_" + funcName);
                                } else {
                                    emitExpression(arg);
                                }
                            } else if (isHandle(valueType(arg))) {
                                emitAddress(arg);
                                builder.emit(Asm.mov(Asm.absAddr(FC_CC_DEREF_HANDLE_DISPATCH), Asm.r(REG_WORK)), null);
                                builder.emit(Asm.bl(Asm.ind(REG_WORK)), "handle deref arg");
                            } else {
                                emitExpression(arg);
                            }
                            pushResult();
                        }
                        int registerArguments = Math.min(argc, 7);
                        for (int i = 0; i < registerArguments; i++) {
                            popInto(argSlotToRegister(i));
                        }
                    } else if (!directArguments && argc == 1) {
                        ExpressionIr arg = call.arguments().get(0);
                        if (0 < apiParamTypes.size() && apiParamTypes.get(0).startsWith("funcptr<")
                            && (arg instanceof FuncPtrLiteralIr || isFuncPtrFuncRef(arg))) {
                            String funcName = arg instanceof FuncPtrLiteralIr fpl
                                ? fpl.functionName() : funcRefName((ReferenceIr)arg);
                            Integer addr = adapterAddrs.get(funcName);
                            if (addr != null) {
                                builder.emit(Asm.li(REG_RESULT, addr), "cb_adapter_" + funcName);
                            } else {
                                emitExpression(arg);
                            }
                        } else if (isHandle(valueType(arg))) {
                            emitAddress(arg);
                            builder.emit(Asm.mov(Asm.absAddr(FC_CC_DEREF_HANDLE_DISPATCH), Asm.r(REG_WORK)), null);
                            builder.emit(Asm.bl(Asm.ind(REG_WORK)), "handle deref arg");
                        } else {
                            emitExpression(arg);
                        }
                    }
                    int dispatchReg;
                    if (call.arguments().size() == 8) {
                        popInto(REG_SCRATCH);
                        dispatchReg = REG_FRAME;
                        pushRegister(REG_FRAME);
                    } else {
                        dispatchReg = REG_FC_DISPATCH;
                    }
                    spillRegisterVars();
                    builder.emit(Asm.li(REG_ORDINAL, importEntry.ordinal()), null);
                    if (call.arguments().size() == 8 || !fcDispatchLoaded) {
                        builder.emit(Asm.mov(Asm.absAddr(FC_API_DISPATCH), Asm.r(dispatchReg)), "fc_api dispatch pointer");
                        if (call.arguments().size() != 8) fcDispatchLoaded = true;
                    }
                    builder.emit(Asm.bl(Asm.ind(dispatchReg)), "fc_api");
                    if (call.arguments().size() == 8) {
                        popInto(REG_FRAME);
                    }
                    restoreRegisterVars();
                }
                return;
            }

            if (isCruFunction(call.functionName())) {
                emitCruCall(call);
                return;
            }

            if (isVdpFunction(call.functionName())) {
                emitVdpCall(call);
                return;
            }

            int heapDispatch = heapIntrinsicDispatch(call.functionName());
            if (heapDispatch >= 0) {
                int argc = call.arguments().size();
                boolean directArguments = tryEmitDirectRegisterArguments(call.arguments(), 7);
                if (!directArguments && argc > 1) {
                    for (int i = argc - 1; i >= 0; i--) {
                        ExpressionIr arg = call.arguments().get(i);
                        if (isDouble(valueType(arg))) {
                            throw new UnsupportedOperationException("Heap intrinsic double arguments are not supported");
                        }
                        emitExpression(arg);
                        pushResult();
                    }
                    for (int i = 0; i < argc; i++) {
                        popInto(argSlotToRegister(i));
                    }
                } else if (!directArguments && argc == 1) {
                    ExpressionIr arg = call.arguments().get(0);
                    if (isDouble(valueType(arg))) {
                        throw new UnsupportedOperationException("Heap intrinsic double arguments are not supported");
                    }
                    emitExpression(arg);
                }
                spillRegisterVars();
                builder.emit(Asm.mov(Asm.absAddr(heapDispatch), Asm.r(REG_SCRATCH)), "heap dispatch " + call.functionName());
                builder.emit(Asm.bl(Asm.ind(REG_SCRATCH)), call.functionName());
                restoreRegisterVars();
                return;
            }

            boolean hasDoubleArgument = false;
            for (ExpressionIr arg : call.arguments()) {
                if (isDouble(valueType(arg))) {
                    hasDoubleArgument = true;
                    break;
                }
            }

            FunctionIr target = functionsByName.get(call.functionName());
            if (target == null) {
                throw new IllegalArgumentException("Unknown function " + call.functionName());
            }

            if (!hasDoubleArgument) {
                int argc = call.arguments().size();
                boolean directArguments = tryEmitDirectRegisterArguments(call.arguments(), 7);
                if (!directArguments && argc > 1) {
                    for (int i = argc - 1; i >= 0; i--) {
                        emitExpression(call.arguments().get(i));
                        pushResult();
                    }
                    for (int i = 0; i < argc; i++) {
                        popInto(argSlotToRegister(i));
                    }
                } else if (!directArguments && argc == 1) {
                    emitExpression(call.arguments().get(0));
                }
                if (target.external()) {
                    spillRegisterVars();
                    builder.emit(Asm.bl(Asm.sym(call.functionName())), call.functionName());
                    restoreRegisterVars();
                    return;
                }
                spillRegisterVars();
                builder.emit(Asm.bl(Asm.sym(call.functionName())), null);
                restoreRegisterVars();
                return;
            }

            int stagedBytes = 0;
            for (int i = call.arguments().size() - 1; i >= 0; i--) {
                ExpressionIr arg = call.arguments().get(i);
                emitExpression(arg);
                if (isDouble(valueType(arg))) {
                    pushDoubleTemp(valueType(arg));
                    stagedBytes += 8;
                } else {
                    pushResult();
                    stagedBytes += 2;
                }
            }

            int slot = 0;
            int storageOffset = 0;
            for (ExpressionIr arg : call.arguments()) {
                IrType argType = valueType(arg);
                if (slot >= 7) {
                    throw new UnsupportedOperationException("Calls with stack-passed arguments are not yet supported");
                }
                int argRegister = argSlotToRegister(slot);
                if (isDouble(argType)) {
                    builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(argRegister)), null);
                    if (storageOffset != 0) {
                        builder.emit(Asm.ai(argRegister, storageOffset), null);
                    }
                    storageOffset += 8;
                } else {
                    builder.emit(Asm.mov(storageOffset == 0
                        ? Asm.ind(REG_STACK)
                        : Asm.idx(storageOffset, REG_STACK), Asm.r(argRegister)), null);
                    storageOffset += 2;
                }
                slot++;
            }

            if (target.external()) {
                builder.emit(Asm.bl(Asm.sym(call.functionName())), call.functionName());
                if (stagedBytes > 0) {
                    builder.emit(Asm.ai(REG_STACK, stagedBytes), "drop call args");
                }
                return;
            }
            builder.emit(Asm.bl(Asm.sym(call.functionName())), null);
            if (stagedBytes > 0) {
                builder.emit(Asm.ai(REG_STACK, stagedBytes), "drop call args");
            }
        }

        private void emitIndirectCall(IndirectCallIr indirectCall) {
            for (int i = indirectCall.arguments().size() - 1; i >= 0; i--) {
                emitExpression(indirectCall.arguments().get(i));
                pushResult();
            }
            for (int i = 0; i < indirectCall.arguments().size(); i++) {
                popInto(argSlotToRegister(i));
            }
            int argCount = indirectCall.arguments().size();
            if (argCount > 0) {
                pushRegister(REG_RESULT);
            }
            emitExpression(indirectCall.callee());
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK)), "save funcptr ref addr");
            builder.emit(Asm.mov(Asm.ind(REG_WORK), Asm.r(REG_RESULT)), "load funcptr base");
            if (indirectCall.callee() instanceof ReferenceIr ref && ref.kind() == ReferenceKind.PARAMETER) {
                builder.emit(Asm.mov(Asm.ind(REG_RESULT), Asm.r(REG_WORK)), "param deref bank");
                builder.emit(Asm.mov(Asm.idx(2, REG_RESULT), Asm.r(REG_SCRATCH)), "param deref addr");
                builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
            } else {
                builder.emit(Asm.mov(Asm.ind(REG_WORK), Asm.r(REG_RESULT)), "data bank");
                builder.emit(Asm.mov(Asm.idx(2, REG_WORK), Asm.r(REG_SCRATCH)), "data addr");
            }
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_TEMP)), "save bank");
            if (argCount > 0) {
                popInto(REG_RESULT);
            }
            spillRegisterVars();
            builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.r(REG_WORK)), "bank to work");
            emitTrampolineIndirectCall(REG_WORK, REG_SCRATCH);
            restoreRegisterVars();
        }

        private void emitFuncPtrLiteral(FuncPtrLiteralIr literal) {
            String dataSym = "$$fptr_data_" + literal.functionName();
            builder.emit(Asm.li(REG_RESULT, dataSym), "funcptr data addr");
        }

        private void emitTrampolineIndirectCall(int bankReg, int addrReg) {
            String retBankSym = "$$retBank_" + function.name();
            builder.emit(Asm.ai(REG_STACK, -6), null);
            builder.emit(Asm.mov(Asm.r(bankReg), Asm.ind(REG_STACK)), "target bank");
            builder.emit(Asm.mov(Asm.r(addrReg), Asm.idx(4, REG_STACK)), "func addr");
            builder.emit(Asm.li(REG_TEMP, retBankSym), null);
            builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.idx(2, REG_STACK)), "return bank");
            builder.emit(Asm.ai(REG_STACK, -2), null);
            builder.emit(Asm.mov(Asm.r(REG_RETURN), Asm.ind(REG_STACK)), null);
            builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.ai(REG_SCRATCH, 2), null);
            builder.emit(Asm.mov(Asm.r(REG_SCRATCH), Asm.absAddr(FC_SAMS_TRAMPDATA)), null);
            builder.emit(Asm.mov(Asm.absAddr(FC_SAMS_TRAMPOLINE), Asm.r(REG_SCRATCH)), null);
            builder.emit(Asm.bl(Asm.ind(REG_SCRATCH)), "indirect call via trampoline");
            builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(REG_RETURN)), null);
            builder.emit(Asm.ai(REG_STACK, 6), null);
        }

        private void emitReferenceValue(ReferenceIr reference) {
            if (returnsAddressAsValue(reference.type())) {
                if (reference.kind() == ReferenceKind.FUNCTION && isFuncPtr(reference.type())) {
                    emitFuncPtrLiteral(new FuncPtrLiteralIr(reference.name()));
                    return;
                }
                emitAddress(reference);
                return;
            }
            if (reference.kind() == ReferenceKind.FUNCTION) {
                emitAddress(reference);
                return;
            }
            if (reference.kind() == ReferenceKind.LOCAL) {
                Integer reg = variableRegisters.get(reference.name());
                if (reg != null) {
                    builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_RESULT)), null);
                    return;
                }
                loadFromFrame(reference.type(), localOffsets.get(reference.name()));
                return;
            }
            if (reference.kind() == ReferenceKind.PARAMETER) {
                Integer reg = variableRegisters.get(reference.name());
                if (reg != null) {
                    builder.emit(Asm.mov(Asm.r(reg), Asm.r(REG_RESULT)), null);
                    return;
                }
                loadFromFrame(parameterStorageType(reference.type()), parameterOffsets.get(reference.name()));
                return;
            }
            if (reference.kind() == ReferenceKind.GLOBAL) {
                int dataPage = globalDataPage(reference.name());
                if (dataPage >= RESIDENT_DATA_PAGE_COUNT && dataPage != currentMappedPage) {
                    emitAddress(reference);
                    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                    emitLoadFromAddress(reference.type(), REG_SCRATCH, REG_RESULT);
                } else if (isByteSized(reference.type())) {
                    builder.emit(Asm.movb(Asm.sym(reference.name()), Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.srl(REG_RESULT, 8), null);
                } else if (isDouble(reference.type())) {
                    emitAddress(reference);
                    builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                    emitLoadFromAddress(reference.type(), REG_SCRATCH, REG_RESULT);
                } else {
                    builder.emit(Asm.mov(Asm.sym(reference.name()), Asm.r(REG_RESULT)), null);
                }
                return;
            }
            emitAddress(reference);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            emitLoadFromAddress(reference.type(), REG_SCRATCH, REG_RESULT);
        }

        private void emitIndexedValue(IndexIr index) {
            IrType rawType = lvalueType(index);
            emitAddress(index);
            if (returnsAddressAsValue(rawType)) {
                return;
            }
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            emitLoadFromAddress(rawType, REG_SCRATCH, REG_RESULT);
        }

        private void emitMemberValue(MemberAccessIr memberAccess) {
            IrType rawType = lvalueType(memberAccess);
            emitAddress(memberAccess);
            if (returnsAddressAsValue(rawType)) {
                return;
            }
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            emitLoadFromAddress(rawType, REG_SCRATCH, REG_RESULT);
        }

        private void storeLValue(ExpressionIr target, IrType type) {
            if (isHandle(type)) {
                pushResult();
                emitAddress(target);
                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                popInto(REG_RESULT);
                builder.emit(Asm.mov(Asm.ind(REG_RESULT), Asm.r(REG_TEMP)), null);
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.ind(REG_WORK)), null);
                builder.emit(Asm.mov(Asm.idx(2, REG_RESULT), Asm.r(REG_TEMP)), null);
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.idx(2, REG_WORK)), null);
                return;
            }
            if (isFuncPtr(type)) {
                pushResult();
                emitAddress(target);
                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
                popInto(REG_RESULT);
                builder.emit(Asm.mov(Asm.ind(REG_RESULT), Asm.r(REG_TEMP)), "funcptr load w0");
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.ind(REG_WORK)), "funcptr store w0");
                builder.emit(Asm.mov(Asm.idx(2, REG_RESULT), Asm.r(REG_TEMP)), "funcptr load w1");
                builder.emit(Asm.mov(Asm.r(REG_TEMP), Asm.idx(2, REG_WORK)), "funcptr store w1");
                return;
            }
            if (isDouble(type)) {
                pushDoubleResult(type);
                emitAddress(target);
                builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
                popDoubleInto(REG_RESULT);
                emitStoreToAddress(type, REG_SCRATCH, REG_RESULT);
                return;
            }
            if (target instanceof ReferenceIr ref) {
                if (ref.kind() == ReferenceKind.LOCAL) {
                    if (patternLocalNames.contains(ref.name())) {
                        throw new UnsupportedOperationException("Cannot assign to pattern-initialized local '" + ref.name() + "' (read-only)");
                    }
                    Integer reg = variableRegisters.get(ref.name());
                    if (reg != null) {
                        builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(reg)), null);
                        return;
                    }
                    emitStoreToFrame(type, REG_RESULT, localOffsets.get(ref.name()));
                    return;
                }
                if (ref.kind() == ReferenceKind.PARAMETER) {
                    Integer reg = variableRegisters.get(ref.name());
                    if (reg != null) {
                        builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(reg)), null);
                        return;
                    }
                    emitStoreToFrame(parameterStorageType(ref.type()), REG_RESULT, parameterOffsets.get(ref.name()));
                    return;
                }
            }
            pushResult();
            emitAddress(target);
            builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.r(REG_SCRATCH)), null);
            popInto(REG_RESULT);
            emitStoreToAddress(type, REG_SCRATCH, REG_RESULT);
        }

        private void emitAddress(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                emitReferenceAddress(reference);
                return;
            }
            if (expression instanceof UnaryIr unary && unary.operator().equals("*")) {
                if (isHandle(valueType(unary.operand()))) {
                    emitAddress(unary.operand());
                    builder.emit(Asm.mov(Asm.absAddr(FC_CC_DEREF_HANDLE_DISPATCH), Asm.r(REG_WORK)), null);
                    builder.emit(Asm.bl(Asm.ind(REG_WORK)), "handle deref addr");
                    return;
                }
                emitExpression(unary.operand());
                return;
            }
            if (expression instanceof IndexIr index) {
                emitIndexedAddress(index);
                return;
            }
            if (expression instanceof MemberAccessIr memberAccess) {
                emitMemberAddress(memberAccess);
                return;
            }
            throw new UnsupportedOperationException("Expression is not addressable");
        }

        private void emitMemberAddress(MemberAccessIr memberAccess) {
            emitAddress(memberAccess.target());
            int offset = memberOffset(lvalueType(memberAccess.target()), memberAccess.member());
            if (offset != 0) {
                builder.emit(Asm.ai(REG_RESULT, offset), null);
            }
        }

        private void emitReferenceAddress(ReferenceIr reference) {
            switch (reference.kind()) {
                case LOCAL -> {
                    if (patternLocalNames.contains(reference.name())) {
                        builder.emit(Asm.li(REG_RESULT, patternSymbol(reference.name())), null);
                    } else {
                        builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.r(REG_RESULT)), null);
                        builder.emit(Asm.ai(REG_RESULT, localOffsets.get(reference.name())), null);
                    }
                }
                case PARAMETER -> {
                    builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.ai(REG_RESULT, parameterOffsets.get(reference.name())), null);
                }
                case GLOBAL -> {
                    int dataPage = globalDataPage(reference.name());
                    if (dataPage >= RESIDENT_DATA_PAGE_COUNT && dataPage != currentMappedPage) {
                        builder.emit(Asm.li(REG_SAMS, SAMS_CRU_BASE), "sams_cru_switch");
                        builder.emit(Asm.sbo(0), "enable_sams_mapper");
                        builder.emit(Asm.mov(Asm.absAddr(SAMS_MAPPER_BOT), Asm.r(REG_RESULT)), "read_current_page");
                        builder.emit(Asm.andi(REG_RESULT, 0xFFF0), null);
                        builder.emit(Asm.li(REG_WORK, dataPageSamsSymbol(dataPage)), "switch_to_page_" + dataPage);
                        builder.emit(Asm.soc(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
                        builder.emit(Asm.mov(Asm.r(REG_RESULT), Asm.absAddr(SAMS_MAPPER_BOT)), null);
                        builder.emit(Asm.sbz(0), "disable_sams_mapper");
                        currentMappedPage = dataPage;
                    }
                    builder.emit(Asm.li(REG_RESULT, reference.name()), null);
                }
                case FUNCTION -> builder.emit(Asm.li(REG_RESULT, reference.name()), null);
            }
        }

        private int globalDataPage(String name) {
            Integer pageId = symbolDataPages.get(name);
            return pageId != null ? pageId : -1;
        }

        private void emitIndexedAddress(IndexIr index) {
            IrType targetType = valueType(index.target());
            emitExpression(index.target());
            pushResult();
            emitExpression(index.index());
            popInto(REG_WORK);
            emitMultiplyRegisterByConstant(REG_RESULT, storageSize(elementType(targetType)));
            builder.emit(Asm.a(Asm.r(REG_RESULT), Asm.r(REG_WORK)), null);
            builder.emit(Asm.mov(Asm.r(REG_WORK), Asm.r(REG_RESULT)), null);
        }

        private void emitLoadFromAddress(IrType type, int addressRegister, int destinationRegister) {
            if (isByteSized(type)) {
                builder.emit(Asm.movb(Asm.ind(addressRegister), Asm.r(destinationRegister)), null);
                builder.emit(Asm.srl(destinationRegister, 8), null);
                return;
            }
            if (isDouble(type)) {
                builder.emit(Asm.mov(Asm.ind(addressRegister), Asm.r(destinationRegister)), null);
                builder.emit(Asm.mov(Asm.idx(2, addressRegister), Asm.r(destinationRegister + 1)), null);
                builder.emit(Asm.mov(Asm.idx(4, addressRegister), Asm.r(destinationRegister + 2)), null);
                builder.emit(Asm.mov(Asm.idx(6, addressRegister), Asm.r(destinationRegister + 3)), null);
                return;
            }
            builder.emit(Asm.mov(Asm.ind(addressRegister), Asm.r(destinationRegister)), null);
        }

        private void emitStoreToAddress(IrType type, int addressRegister, int sourceRegister) {
            if (isByteSized(type)) {
                builder.emit(Asm.swpb(Asm.r(sourceRegister)), null);
                builder.emit(Asm.movb(Asm.r(sourceRegister), Asm.ind(addressRegister)), null);
                builder.emit(Asm.swpb(Asm.r(sourceRegister)), null);
                return;
            }
            if (isDouble(type)) {
                builder.emit(Asm.mov(Asm.r(sourceRegister), Asm.ind(addressRegister)), null);
                builder.emit(Asm.mov(Asm.r(sourceRegister + 1), Asm.idx(2, addressRegister)), null);
                builder.emit(Asm.mov(Asm.r(sourceRegister + 2), Asm.idx(4, addressRegister)), null);
                builder.emit(Asm.mov(Asm.r(sourceRegister + 3), Asm.idx(6, addressRegister)), null);
                return;
            }
            builder.emit(Asm.mov(Asm.r(sourceRegister), Asm.ind(addressRegister)), null);
        }

        private void emitStoreToFrame(IrType type, int sourceRegister, int frameOffset) {
            if (isByteSized(type)) {
                builder.emit(Asm.movb(Asm.r(sourceRegister), Asm.idx(frameOffset, REG_FRAME)), null);
                return;
            }
            if (isDouble(type)) {
                builder.emit(Asm.mov(Asm.r(sourceRegister), Asm.idx(frameOffset, REG_FRAME)), null);
                builder.emit(Asm.mov(Asm.r(sourceRegister + 1), Asm.idx(frameOffset + 2, REG_FRAME)), null);
                builder.emit(Asm.mov(Asm.r(sourceRegister + 2), Asm.idx(frameOffset + 4, REG_FRAME)), null);
                builder.emit(Asm.mov(Asm.r(sourceRegister + 3), Asm.idx(frameOffset + 6, REG_FRAME)), null);
                return;
            }
            builder.emit(Asm.mov(Asm.r(sourceRegister), Asm.idx(frameOffset, REG_FRAME)), null);
        }

        private void loadFromFrame(IrType type, int frameOffset) {
            if (isByteSized(type)) {
                builder.emit(Asm.movb(Asm.idx(frameOffset, REG_FRAME), Asm.r(REG_RESULT)), null);
                builder.emit(Asm.srl(REG_RESULT, 8), null);
                return;
            }
            if (isDouble(type)) {
                builder.emit(Asm.mov(Asm.idx(frameOffset, REG_FRAME), Asm.r(REG_RESULT)), null);
                builder.emit(Asm.mov(Asm.idx(frameOffset + 2, REG_FRAME), Asm.r(REG_RESULT + 1)), null);
                builder.emit(Asm.mov(Asm.idx(frameOffset + 4, REG_FRAME), Asm.r(REG_RESULT + 2)), null);
                builder.emit(Asm.mov(Asm.idx(frameOffset + 6, REG_FRAME), Asm.r(REG_RESULT + 3)), null);
                return;
            }
            builder.emit(Asm.mov(Asm.idx(frameOffset, REG_FRAME), Asm.r(REG_RESULT)), null);
        }

        private void loadFromFrameIntoReg(IrType type, int frameOffset, int targetReg) {
            if (isByteSized(type)) {
                builder.emit(Asm.movb(Asm.idx(frameOffset, REG_FRAME), Asm.r(targetReg)), null);
                builder.emit(Asm.srl(targetReg, 8), null);
                return;
            }
            if (isDouble(type)) {
                builder.emit(Asm.mov(Asm.idx(frameOffset, REG_FRAME), Asm.r(targetReg)), null);
                builder.emit(Asm.mov(Asm.idx(frameOffset + 2, REG_FRAME), Asm.r(targetReg + 1)), null);
                builder.emit(Asm.mov(Asm.idx(frameOffset + 4, REG_FRAME), Asm.r(targetReg + 2)), null);
                builder.emit(Asm.mov(Asm.idx(frameOffset + 6, REG_FRAME), Asm.r(targetReg + 3)), null);
                return;
            }
            builder.emit(Asm.mov(Asm.idx(frameOffset, REG_FRAME), Asm.r(targetReg)), null);
        }

        private void emitCast(IrType fromType, IrType toType) {
            if (fromType.name().equals(toType.name()) && fromType.pointerDepth() == toType.pointerDepth() && fromType.arrayLengths().equals(toType.arrayLengths())) {
                return;
            }
            if (isByteSized(fromType) && !isByteSized(toType) && toType.pointerDepth() == 0) {
                if (toType.name().equals("bool")) {
                    Label nonzero = builder.label();
                    Label end = builder.label();
                    builder.emit(Asm.ci(REG_RESULT, 0), null);
                    builder.emit(Asm.jne(nonzero.id()), null);
                    builder.emit(Asm.li(REG_RESULT, 0), null);
                    builder.emit(Asm.jmp(end.id()), null);
                    builder.mark(nonzero);
                    builder.emit(Asm.li(REG_RESULT, 1), null);
                    builder.mark(end);
                }
                return;
            }
            if (!isByteSized(fromType) && isByteSized(toType) && fromType.pointerDepth() == 0) {
                builder.emit(Asm.swpb(Asm.r(REG_RESULT)), null);
                builder.emit(Asm.srl(REG_RESULT, 8), null);
                return;
            }
            if (!isByteSized(fromType) && !isByteSized(toType) && toType.name().equals("bool") && toType.pointerDepth() == 0) {
                Label nonzero = builder.label();
                Label end = builder.label();
                builder.emit(Asm.ci(REG_RESULT, 0), null);
                builder.emit(Asm.jne(nonzero.id()), null);
                builder.emit(Asm.li(REG_RESULT, 0), null);
                builder.emit(Asm.jmp(end.id()), null);
                builder.mark(nonzero);
                builder.emit(Asm.li(REG_RESULT, 1), null);
                builder.mark(end);
                return;
            }
            if (fromType.name().equals("int") && isDouble(toType)) {
                emitIntToDouble(REG_RESULT);
                return;
            }
            if (isDouble(fromType) && toType.name().equals("int")) {
                emitDoubleToInt();
                return;
            }
        }

        private IrType valueType(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                return reference.kind() == ReferenceKind.PARAMETER ? parameterStorageType(reference.type()) : decayIfNeeded(reference.type());
            }
            if (expression instanceof IntegerLiteralIr) {
                return INT_TYPE;
            }
            if (expression instanceof CharacterLiteralIr) {
                return CHAR_TYPE;
            }
            if (expression instanceof BooleanLiteralIr) {
                return BOOL_TYPE;
            }
            if (expression instanceof FloatLiteralIr) {
                return DOUBLE_TYPE;
            }
            if (expression instanceof StringLiteralIr) {
                return new IrType("char", 1, List.of());
            }
            if (expression instanceof UnaryIr unary) {
                return switch (unary.operator()) {
                    case "+" -> valueType(unary.operand());
                    case "-" -> isDouble(valueType(unary.operand())) ? DOUBLE_TYPE : INT_TYPE;
                    case "!", "++", "--", "~" -> valueType(unary.operand());
                    case "&" -> addressOf(lvalueType(unary.operand()));
                    case "*" -> decayIfNeeded(lvalueType(unary));
                    default -> throw new UnsupportedOperationException("Unsupported unary operator " + unary.operator());
                };
            }
            if (expression instanceof BinaryIr binary) {
                IrType left = valueType(binary.left());
                IrType right = valueType(binary.right());
                return switch (binary.operator()) {
                    case "+" -> isPointerLike(left) && isNumeric(right) ? left : isPointerLike(right) && isNumeric(left) ? right : isDouble(left) || isDouble(right) ? DOUBLE_TYPE : INT_TYPE;
                    case "-" -> isPointerLike(left) && isNumeric(right) ? left : isDouble(left) || isDouble(right) ? DOUBLE_TYPE : INT_TYPE;
                    case "*", "/", "%" -> isDouble(left) || isDouble(right) ? DOUBLE_TYPE : INT_TYPE;
                    case "<", "<=", ">", ">=", "==", "!=", "&&", "||" -> BOOL_TYPE;
                    case "&", "|", "^", "<<", ">>" -> INT_TYPE;
                    default -> throw new UnsupportedOperationException("Unsupported binary operator " + binary.operator());
                };
            }
            if (expression instanceof AssignmentIr assignment) {
                return decayIfNeeded(lvalueType(assignment.target()));
            }
            if (expression instanceof CallIr call) {
                FunctionIr calledFunction = functionsByName.get(call.functionName());
                if (calledFunction == null) {
                    throw new IllegalArgumentException("Unknown function " + call.functionName());
                }
                return decayIfNeeded(calledFunction.returnType());
            }
            if (expression instanceof IndirectCallIr indirectCall) {
                IrType calleeType = valueType(indirectCall.callee());
                if (isFuncPtr(calleeType)) {
                    return calleeType.funcptrReturnType() != null ? calleeType.funcptrReturnType() : INT_TYPE;
                }
                return INT_TYPE;
            }
            if (expression instanceof IndexIr index) {
                return decayIfNeeded(lvalueType(index));
            }
            if (expression instanceof MemberAccessIr memberAccess) {
                return decayIfNeeded(lvalueType(memberAccess));
            }
            if (expression instanceof PostfixIr postfix) {
                return decayIfNeeded(lvalueType(postfix.operand()));
            }
            if (expression instanceof CommaIr comma) {
                return valueType(comma.expressions().get(comma.expressions().size() - 1));
            }
            if (expression instanceof SizeofIr) {
                return INT_TYPE;
            }
            if (expression instanceof CastIr castIr) {
                return castIr.targetType();
            }
            if (expression instanceof FuncPtrLiteralIr) {
                return new IrType("funcptr", null, 0, List.of(), null, null, List.of());
            }
            throw new UnsupportedOperationException("Cannot infer expression type");
        }

        private IrType lvalueType(ExpressionIr expression) {
            if (expression instanceof ReferenceIr reference) {
                if (reference.kind() == ReferenceKind.FUNCTION) {
                    throw new UnsupportedOperationException("Function references are not assignable");
                }
                return reference.kind() == ReferenceKind.PARAMETER ? parameterStorageType(reference.type()) : reference.type();
            }
            if (expression instanceof UnaryIr unary && unary.operator().equals("*")) {
                return elementType(valueType(unary.operand()));
            }
            if (expression instanceof IndexIr index) {
                return elementType(valueType(index.target()));
            }
            if (expression instanceof MemberAccessIr memberAccess) {
                return memberType(lvalueType(memberAccess.target()), memberAccess.member());
            }
            throw new UnsupportedOperationException("Expression is not an lvalue");
        }

        private IrType parameterStorageType(IrType type) {
            return decayIfNeeded(type);
        }

        private void pushResult() {
            pushRegister(REG_RESULT);
        }

        private void pushRegister(int register) {
            builder.emit(Asm.ai(REG_STACK, -2), null);
            builder.emit(Asm.mov(Asm.r(register), Asm.ind(REG_STACK)), null);
        }

        private void popInto(int register) {
            builder.emit(Asm.mov(Asm.auto(REG_STACK), Asm.r(register)), null);
        }

        private boolean isVoid(IrType type) {
            return type.pointerDepth() == 0 && type.arrayLengths().isEmpty() && type.aggregateKind() == null && type.handleTarget() == null && type.name().equals("void");
        }

        private static boolean isCruFunction(String name) {
            return name.equals("cru_set") || name.equals("cru_clear") || name.equals("cru_test")
                || name.equals("cru_write") || name.equals("cru_read");
        }

        private static boolean isVdpFunction(String name) {
            return name.equals("vdp_set_address") || name.equals("vdp_set_address_write")
                || name.equals("vdp_set_register") || name.equals("vdp_write_byte")
                || name.equals("vdp_read_byte") || name.equals("vdp_status")
                || name.equals("vdp_write_bytes") || name.equals("vdp_read_bytes");
        }

        private void emitCruCall(CallIr call) {
            switch (call.functionName()) {
                case "cru_set" -> {
                    int bit = extractConstantInt(call.arguments().get(0));
                    emitCruWithR12Setup(bit, () -> builder.emit(Asm.sbo(bit & 0x1FF), "cru_set " + bit));
                }
                case "cru_clear" -> {
                    int bit = extractConstantInt(call.arguments().get(0));
                    emitCruWithR12Setup(bit, () -> builder.emit(Asm.sbz(bit & 0x1FF), "cru_clear " + bit));
                }
                case "cru_test" -> {
                    int bit = extractConstantInt(call.arguments().get(0));
                    Label zeroLabel = builder.label();
                    Label doneLabel = builder.label();
                    emitCruWithR12Setup(bit, () -> {
                        builder.emit(Asm.tb(bit & 0x1FF), "cru_test " + bit);
                        builder.emit(Asm.jeq(zeroLabel.id()), null);
                        builder.emit(Asm.li(REG_RESULT, 1), null);
                        builder.emit(Asm.jmp(doneLabel.id()), null);
                        builder.mark(zeroLabel);
                        builder.emit(Asm.li(REG_RESULT, 0), null);
                        builder.mark(doneLabel);
                    });
                }
                case "cru_write" -> {
                    int bit = extractConstantInt(call.arguments().get(0));
                    int count = extractConstantInt(call.arguments().get(1));
                    emitExpression(call.arguments().get(2));
                    emitCruWithR12Setup(bit, () -> builder.emit(Asm.ldcr(Asm.r(REG_RESULT), count), "cru_write bit=" + bit + " count=" + count));
                }
                case "cru_read" -> {
                    int bit = extractConstantInt(call.arguments().get(0));
                    int count = extractConstantInt(call.arguments().get(1));
                    emitCruWithR12Setup(bit, () -> builder.emit(Asm.stcr(Asm.r(REG_RESULT), count), "cru_read bit=" + bit + " count=" + count));
                }
            }
        }

        private void emitVdpCall(CallIr call) {
            switch (call.functionName()) {
                case "vdp_set_address" -> {
                    emitExpression(call.arguments().get(0));
                    builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "swap for VDP addr LSB");
                    builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write LSB");
                    builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "swap back");
                    builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write MSB");
                }
                case "vdp_set_address_write" -> {
                    emitExpression(call.arguments().get(0));
                    builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "swap for VDP addr LSB");
                    builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write LSB");
                    builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "swap back");
                    builder.emit(Asm.ori(REG_RESULT, 0x4000), "add VDP write flag");
                    builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write MSB|0x40");
                }
                case "vdp_set_register" -> {
                    emitExpression(call.arguments().get(0));
                    pushResult();
                    emitExpression(call.arguments().get(1));
                    builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "move val to high byte");
                    builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C02)), "VDPWA write value");
                    popInto(REG_TEMP);
                    builder.emit(Asm.swpb(Asm.r(REG_TEMP)), "move reg# to high byte");
                    builder.emit(Asm.ori(REG_TEMP, 0x8000), "add VDP register flag 0x80");
                    builder.emit(Asm.movb(Asm.r(REG_TEMP), Asm.absAddr(0x8C02)), "VDPWA write reg|0x80");
                }
                case "vdp_write_byte" -> {
                    emitExpression(call.arguments().get(0));
                    builder.emit(Asm.swpb(Asm.r(REG_RESULT)), "move val to high byte");
                    builder.emit(Asm.movb(Asm.r(REG_RESULT), Asm.absAddr(0x8C00)), "VDPWD write data");
                }
                case "vdp_read_byte" -> {
                    builder.emit(Asm.movb(Asm.absAddr(0x8800), Asm.r(REG_RESULT)), "VDPRD read byte");
                    builder.emit(Asm.srl(REG_RESULT, 8), "promote high byte to int");
                }
                case "vdp_status" -> {
                    builder.emit(Asm.movb(Asm.absAddr(0x8802), Asm.r(REG_RESULT)), "VDP status register read");
                    builder.emit(Asm.srl(REG_RESULT, 8), "promote high byte to int");
                }
                case "vdp_write_bytes" -> {
                    Label loop = builder.label();
                    emitExpression(call.arguments().get(1));
                    pushResult();
                    emitExpression(call.arguments().get(0));
                    popInto(REG_WORK);
                    builder.mark(loop);
                    builder.emit(Asm.movb(Asm.auto(REG_WORK), Asm.absAddr(0x8C00)), "VDPWD write byte");
                    builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.jne(loop.id()), null);
                }
                case "vdp_read_bytes" -> {
                    Label loop = builder.label();
                    emitExpression(call.arguments().get(1));
                    pushResult();
                    emitExpression(call.arguments().get(0));
                    popInto(REG_WORK);
                    builder.mark(loop);
                    builder.emit(Asm.movb(Asm.absAddr(0x8800), Asm.r(REG_TEMP)), "VDPRD read byte");
                    builder.emit(Asm.movb(Asm.r(REG_TEMP), Asm.auto(REG_WORK)), "store byte");
                    builder.emit(Asm.dec(Asm.r(REG_RESULT)), null);
                    builder.emit(Asm.jne(loop.id()), null);
                }
            }
        }

        private void emitCruWithR12Setup(int bit, Runnable cruInstruction) {
            int cruBase = bit & ~0x1FF;
            if (cruBase == 0) {
                cruInstruction.run();
            } else {
                pushRegister(12);
                builder.emit(Asm.li(12, cruBase), "set CRU base for bit " + bit);
                cruInstruction.run();
                popInto(12);
            }
        }

        private int extractConstantInt(ExpressionIr expr) {
            if (expr instanceof IntegerLiteralIr literal) {
                String lexeme = literal.lexeme();
                if (lexeme.startsWith("0x") || lexeme.startsWith("0X")) {
                    return Integer.parseInt(lexeme.substring(2), 16);
                }
                return Integer.parseInt(lexeme);
            }
            if (expr instanceof BooleanLiteralIr bool) {
                return bool.value() ? 1 : 0;
            }
            throw new IllegalArgumentException("CRU function requires compile-time constant argument");
        }
    }

    private static final class FunctionBuilder {
        private final String name;
        private final int parameterCount;
        private final int localCount;
        private final SourceLocation location;
        private final List<Integer> words = new ArrayList<>();
        private final List<Patch> patches = new ArrayList<>();
        private final List<InstructionSeed> instructions = new ArrayList<>();
        private final Map<Integer, Integer> labels = new LinkedHashMap<>();

        private int nextLabelId;
        private int entryOffset;
        private boolean optimized;

        private FunctionBuilder(String name, int parameterCount, int localCount, SourceLocation location) {
            this.name = name;
            this.parameterCount = parameterCount;
            this.localCount = localCount;
            this.location = location;
        }

        private int byteLength() {
            optimize();
            return words.size() * 2;
        }

        private Label label() {
            return new Label(nextLabelId++);
        }

        private void mark(Label label) {
            labels.put(label.id, words.size() * 2);
        }

        private void emit(Asm.Statement statement, String comment) {
            if (statement.encoded().words().isEmpty()) {
                return;
            }
            optimized = false;
            int start = words.size();
            appendEncoded(start, statement.encoded());
            instructions.add(new InstructionSeed(start * 2, words.size() - start, statement.mnemonic(), statement.operands(), comment));
        }

        private void optimize() {
            if (optimized) {
                return;
            }
            PeepholeOptimizer.optimize(words, instructions, labels, patches);
            optimized = true;
        }

        private void appendEncoded(int start, Tms9900Assembler.EncodedInstruction encoded) {
            words.addAll(encoded.words());
            for (Tms9900Assembler.Patch patch : encoded.patches()) {
                patches.add(new Patch(patch.kind(), start + patch.wordOffset(), patch.symbol(), patch.labelId()));
            }
        }

        private record LongBranchFixup(int wordIndex, int targetAddress, String mnemonic) {}

        private FinalizedFunction finalize(Map<String, Integer> symbolAddresses) {
            optimize();

            int[] resolved = words.stream().mapToInt(Integer::intValue).toArray();
            int baseAddress = symbolAddresses.getOrDefault(name, 0xA008);

            // Find the mnemonic for each word (for branch expansion decisions)
            int[] wordMnemonicIndex = new int[words.size()];
            java.util.Arrays.fill(wordMnemonicIndex, -1);
            String[] instructionMnemonics = new String[instructions.size()];
            int[] instructionWordStarts = new int[instructions.size()];
            int[] instructionWordCounts = new int[instructions.size()];
            int idx = 0;
            for (InstructionSeed seed : instructions) {
                int firstWord = seed.offset / 2;
                instructionMnemonics[idx] = seed.mnemonic;
                instructionWordStarts[idx] = firstWord;
                instructionWordCounts[idx] = seed.wordCount;
                for (int w = 0; w < seed.wordCount; w++) {
                    if (firstWord + w < wordMnemonicIndex.length) {
                        wordMnemonicIndex[firstWord + w] = idx;
                    }
                }
                idx++;
            }

            // First pass: resolve absolute patches and identify out-of-range branches
            List<LongBranchFixup> fixups = new ArrayList<>();
            for (Patch patch : patches) {
                if (patch.kind == Tms9900Assembler.PatchKind.ABSOLUTE) {
                    Integer address = symbolAddresses.get(patch.symbol);
                    if (address == null) {
                        throw new IllegalStateException("Unknown symbol " + patch.symbol);
                    }
                    resolved[patch.wordIndex] = address & 0xFFFF;
                } else {
                    Integer labelOffset = labels.get(patch.labelId);
                    if (labelOffset == null) {
                        throw new IllegalStateException("Unresolved label L" + patch.labelId + " in " + name);
                    }
                    int instructionAddress = baseAddress + (patch.wordIndex * 2);
                    int targetAddress = baseAddress + labelOffset;
                    int displacement = (targetAddress - (instructionAddress + 2)) / 2;
                    if (displacement < -128 || displacement > 127) {
                        int mnemIdx = wordMnemonicIndex[patch.wordIndex];
                        String mnem = mnemIdx >= 0 ? instructionMnemonics[mnemIdx] : "JMP";
                        fixups.add(new LongBranchFixup(patch.wordIndex, targetAddress, mnem));
                    } else {
                        resolved[patch.wordIndex] = (resolved[patch.wordIndex] & 0xFF00) | (displacement & 0xFF);
                    }
                }
            }

            // Second pass: expand out-of-range branches, building a new resolved array
            int[] expanded;
            List<Integer> expandedList = new ArrayList<>();
            int wordCursor = 0;
            for (LongBranchFixup fixup : fixups) {
                // Copy words up to this fixup
                while (wordCursor < fixup.wordIndex) {
                    expandedList.add(resolved[wordCursor]);
                    wordCursor++;
                }
                // Skip the old branch word
                wordCursor++;
                // Insert expanded instruction
                int bOpcode = 0x0460; // B @ (symbolic, register 0)
                switch (fixup.mnemonic) {
                    case "JMP" -> {
                        // B @target (2 words)
                        expandedList.add(bOpcode);
                        expandedList.add(fixup.targetAddress & 0xFFFF);
                    }
                    default -> {
                        // Inverted conditional +2 then B @target (3 words)
                        int invertedOpcode = switch (fixup.mnemonic) {
                            case "JEQ" -> 0x1600; // JNE
                            case "JNE" -> 0x1300; // JEQ
                            case "JLT" -> 0x1400; // JHE
                            case "JGT" -> 0x1200; // JLE
                            case "JLE" -> 0x1500; // JGT
                            case "JHE" -> 0x1100; // JLT
                            default -> throw new IllegalStateException("Cannot invert branch mnemonic " + fixup.mnemonic);
                        };
                        expandedList.add(invertedOpcode | 2); // skip 1 word (B @ is 2 words)
                        expandedList.add(bOpcode);
                        expandedList.add(fixup.targetAddress & 0xFFFF);
                    }
                }
            }
            // Copy remaining words
            while (wordCursor < resolved.length) {
                expandedList.add(resolved[wordCursor]);
                wordCursor++;
            }
            expanded = expandedList.stream().mapToInt(Integer::intValue).toArray();

            byte[] bytes = new byte[expanded.length * 2];
            for (int i = 0; i < expanded.length; i++) {
                bytes[i * 2] = (byte) ((expanded[i] >>> 8) & 0xFF);
                bytes[(i * 2) + 1] = (byte) (expanded[i] & 0xFF);
            }

            List<Tms9900Module.NativeInstruction> finalizedInstructions = new ArrayList<>();
            // Recompute instruction offsets accounting for expansions
            for (int i = 0; i < instructionMnemonics.length; i++) {
                int oldStart = instructionWordStarts[i];
                int oldCount = instructionWordCounts[i];
                int shift = 0;
                for (LongBranchFixup f : fixups) {
                    if (f.wordIndex < oldStart) {
                        shift += f.mnemonic.equals("JMP") ? 1 : 2;
                    }
                }
                int newStart = oldStart + shift;
                List<Integer> instrWords = new ArrayList<>();
                for (int w = 0; w < oldCount; w++) {
                    int newIdx = newStart + w;
                    if (newIdx < expanded.length) {
                        instrWords.add(expanded[newIdx] & 0xFFFF);
                    }
                }
                finalizedInstructions.add(new Tms9900Module.NativeInstruction(
                    newStart * 2, instrWords, instructionMnemonics[i],
                    i < instructions.size() ? instructions.get(i).operands : List.of(),
                    i < instructions.size() ? instructions.get(i).comment : null));
            }

            // Compute label positions in expanded output
            Map<Integer, String> expandedLabels = new LinkedHashMap<>();
            for (var e : labels.entrySet()) {
                int labelByteOffset = e.getValue();
                int labelWord = labelByteOffset / 2;
                int shift = 0;
                for (LongBranchFixup f : fixups) {
                    if (f.wordIndex < labelWord) {
                        shift += f.mnemonic.equals("JMP") ? 1 : 2;
                    }
                }
                int newOffset = (labelWord + shift) * 2;
                expandedLabels.put(newOffset, "L" + e.getKey());
            }
            return new FinalizedFunction(bytes, finalizedInstructions, expandedLabels);
        }

        private static String formatImmediate(int value, String symbol) {
            if (symbol != null) {
                return symbol;
            }
            return String.format(">%04X", value & 0xFFFF);
        }
    }

    record InstructionSeed(int offset, int wordCount, String mnemonic, List<String> operands, String comment) {
    }

    record Patch(Tms9900Assembler.PatchKind kind, int wordIndex, String symbol, int labelId) {
    }

    private record Label(int id) {
    }

    private static final class DefaultLabelHolder {
        private Label label;
    }

    private record SwitchDispatch(Map<Integer, Label> caseLabels, Label defaultLabel) {
    }

    private record GlobalLayout(GlobalIr global, int storageOffset, int storageSize) {
    }

    private record FinalizedFunction(byte[] bytes, List<Tms9900Module.NativeInstruction> instructions, Map<Integer, String> labels) {
    }

    private record SizeEntry(String name, int size) {
    }

    private record DataPageAssignment(int pageId, int byteOffset, int size) {
    }

    private record AggregateKey(AggregateKind kind, String name) {
        private String describe() {
            return kind.keyword() + " " + name;
        }
    }

    private record AggregateMemberLayout(String name, IrType type, int offset) {
    }

    private record AggregateLayoutInfo(
        AggregateKey key,
        int size,
        int alignment,
        Map<String, AggregateMemberLayout> membersByName
    ) {
    }

    private Set<String> collectFuncPtrReferences(ModuleIr module) {
        Set<String> result = new LinkedHashSet<>();
        for (FunctionIr func : module.functions()) {
            if (func.external() || func.body() == null) continue;
            scanFuncPtrInBlock(func.body(), result);
        }
        return result;
    }

    private void scanFuncPtrInBlock(BlockIr block, Set<String> result) {
        for (StatementIr s : block.statements()) {
            scanFuncPtrInStatement(s, result);
        }
    }

    private void scanFuncPtrInStatement(StatementIr s, Set<String> result) {
        if (s instanceof ExpressionStatementIr es) {
            scanFuncPtrInExpr(es.expression(), result);
        } else if (s instanceof ReturnIr r && r.expression() != null) {
            scanFuncPtrInExpr(r.expression(), result);
        } else if (s instanceof VariableDeclarationStatementIr vd) {
            for (VariableInitIr init : vd.declarations()) {
                if (init.initializer() instanceof ExpressionInitializerIr ei) {
                    scanFuncPtrInExpr(ei.expression(), result);
                }
            }
        } else if (s instanceof BlockIr b) {
            scanFuncPtrInBlock(b, result);
        } else if (s instanceof IfIr i) {
            scanFuncPtrInExpr(i.condition(), result);
            scanFuncPtrInStatement(i.thenBranch(), result);
            if (i.elseBranch() != null) scanFuncPtrInStatement(i.elseBranch(), result);
        } else if (s instanceof WhileIr w) {
            scanFuncPtrInExpr(w.condition(), result);
            scanFuncPtrInStatement(w.body(), result);
        } else if (s instanceof ForIr f) {
            if (f.condition() != null) scanFuncPtrInExpr(f.condition(), result);
            if (f.update() != null) scanFuncPtrInExpr(f.update(), result);
            scanFuncPtrInStatement(f.body(), result);
        } else if (s instanceof SwitchIr sw) {
            scanFuncPtrInExpr(sw.expression(), result);
            scanFuncPtrInStatement(sw.body(), result);
        }
    }

    private void scanFuncPtrInExpr(ExpressionIr expr, Set<String> result) {
        if (expr instanceof FuncPtrLiteralIr fpl) {
            result.add(fpl.functionName());
        } else if (expr instanceof ReferenceIr ref && ref.kind() == ReferenceKind.FUNCTION) {
            result.add(ref.name());
        } else if (expr instanceof CallIr c) {
            for (ExpressionIr a : c.arguments()) scanFuncPtrInExpr(a, result);
        } else if (expr instanceof IndirectCallIr ic) {
            scanFuncPtrInExpr(ic.callee(), result);
            for (ExpressionIr a : ic.arguments()) scanFuncPtrInExpr(a, result);
        } else if (expr instanceof UnaryIr u) {
            scanFuncPtrInExpr(u.operand(), result);
        } else if (expr instanceof BinaryIr b) {
            scanFuncPtrInExpr(b.left(), result);
            scanFuncPtrInExpr(b.right(), result);
        } else if (expr instanceof AssignmentIr a) {
            scanFuncPtrInExpr(a.target(), result);
            scanFuncPtrInExpr(a.value(), result);
        } else if (expr instanceof CommaIr cm) {
            for (ExpressionIr e : cm.expressions()) scanFuncPtrInExpr(e, result);
        } else if (expr instanceof CastIr cs) {
            scanFuncPtrInExpr(cs.expression(), result);
        } else if (expr instanceof IndexIr ix) {
            scanFuncPtrInExpr(ix.target(), result);
            scanFuncPtrInExpr(ix.index(), result);
        } else if (expr instanceof MemberAccessIr ma) {
            scanFuncPtrInExpr(ma.target(), result);
        } else if (expr instanceof PostfixIr pf) {
            scanFuncPtrInExpr(pf.operand(), result);
        }
    }

    private Set<String> collectAdapterNeeds(ModuleIr module, Map<String, Tms9900Module.NativeImport> importsByName) {
        Set<String> result = new LinkedHashSet<>();
        for (FunctionIr func : module.functions()) {
            if (func.external() || func.body() == null) continue;
            scanAdapterNeedsInBlock(func, importsByName, result);
        }
        return result;
    }

    private void scanAdapterNeedsInBlock(FunctionIr func, Map<String, Tms9900Module.NativeImport> importsByName, Set<String> result) {
        for (StatementIr s : func.body().statements()) {
            scanAdapterNeedsInStatement(s, func.name(), importsByName, result);
        }
    }

    private void scanAdapterNeedsInStatement(StatementIr s, String currentFunc, Map<String, Tms9900Module.NativeImport> importsByName, Set<String> result) {
        if (s instanceof ExpressionStatementIr es) {
            scanAdapterNeedsInExpr(es.expression(), currentFunc, importsByName, result);
        } else if (s instanceof ReturnIr r && r.expression() != null) {
            scanAdapterNeedsInExpr(r.expression(), currentFunc, importsByName, result);
        } else if (s instanceof VariableDeclarationStatementIr vd) {
            for (VariableInitIr init : vd.declarations()) {
                if (init.initializer() instanceof ExpressionInitializerIr ei) {
                    scanAdapterNeedsInExpr(ei.expression(), currentFunc, importsByName, result);
                }
            }
        } else if (s instanceof BlockIr b) {
            for (StatementIr ns : b.statements()) scanAdapterNeedsInStatement(ns, currentFunc, importsByName, result);
        } else if (s instanceof IfIr i) {
            scanAdapterNeedsInExpr(i.condition(), currentFunc, importsByName, result);
            scanAdapterNeedsInStatement(i.thenBranch(), currentFunc, importsByName, result);
            if (i.elseBranch() != null) scanAdapterNeedsInStatement(i.elseBranch(), currentFunc, importsByName, result);
        } else if (s instanceof WhileIr w) {
            scanAdapterNeedsInExpr(w.condition(), currentFunc, importsByName, result);
            scanAdapterNeedsInStatement(w.body(), currentFunc, importsByName, result);
        } else if (s instanceof ForIr f) {
            if (f.condition() != null) scanAdapterNeedsInExpr(f.condition(), currentFunc, importsByName, result);
            if (f.update() != null) scanAdapterNeedsInExpr(f.update(), currentFunc, importsByName, result);
            scanAdapterNeedsInStatement(f.body(), currentFunc, importsByName, result);
        } else if (s instanceof SwitchIr sw) {
            scanAdapterNeedsInExpr(sw.expression(), currentFunc, importsByName, result);
            scanAdapterNeedsInStatement(sw.body(), currentFunc, importsByName, result);
        }
    }

    private void scanAdapterNeedsInExpr(ExpressionIr expr, String currentFunc, Map<String, Tms9900Module.NativeImport> importsByName, Set<String> result) {
        if (expr instanceof CallIr call && importsByName.containsKey(call.functionName())) {
            Tms9900Module.NativeImport imp = importsByName.get(call.functionName());
            try {
                ApiSymbol api = apiRegistry.lookup(call.functionName());
                List<String> paramTypes = api.parameterTypes();
                for (int i = 0; i < Math.min(call.arguments().size(), paramTypes.size()); i++) {
                    if (paramTypes.get(i).startsWith("funcptr<")) {
                        ExpressionIr arg = call.arguments().get(i);
                        if (arg instanceof ReferenceIr ref && ref.kind() == ReferenceKind.FUNCTION) {
                            result.add(ref.name());
                        } else if (arg instanceof FuncPtrLiteralIr fpl) {
                            result.add(fpl.functionName());
                        }
                    }
                }
            } catch (IllegalArgumentException e) {
                // API not found, skip
            }
        } else if (expr instanceof IndirectCallIr ic) {
            scanAdapterNeedsInExpr(ic.callee(), currentFunc, importsByName, result);
            for (ExpressionIr a : ic.arguments()) scanAdapterNeedsInExpr(a, currentFunc, importsByName, result);
        } else if (expr instanceof UnaryIr u) {
            scanAdapterNeedsInExpr(u.operand(), currentFunc, importsByName, result);
        } else if (expr instanceof BinaryIr b) {
            scanAdapterNeedsInExpr(b.left(), currentFunc, importsByName, result);
            scanAdapterNeedsInExpr(b.right(), currentFunc, importsByName, result);
        } else if (expr instanceof AssignmentIr a) {
            scanAdapterNeedsInExpr(a.target(), currentFunc, importsByName, result);
            scanAdapterNeedsInExpr(a.value(), currentFunc, importsByName, result);
        } else if (expr instanceof CommaIr cm) {
            for (ExpressionIr e : cm.expressions()) scanAdapterNeedsInExpr(e, currentFunc, importsByName, result);
        } else if (expr instanceof CastIr cs) {
            scanAdapterNeedsInExpr(cs.expression(), currentFunc, importsByName, result);
        } else if (expr instanceof IndexIr ix) {
            scanAdapterNeedsInExpr(ix.target(), currentFunc, importsByName, result);
            scanAdapterNeedsInExpr(ix.index(), currentFunc, importsByName, result);
        } else if (expr instanceof MemberAccessIr ma) {
            scanAdapterNeedsInExpr(ma.target(), currentFunc, importsByName, result);
        } else if (expr instanceof PostfixIr pf) {
            scanAdapterNeedsInExpr(pf.operand(), currentFunc, importsByName, result);
        }
    }

    private void addEncoded(List<Integer> words, Tms9900Assembler.EncodedInstruction enc) {
        if (!enc.patches().isEmpty()) {
            throw new IllegalStateException("Unresolved symbol: " + enc.patches().get(0).symbol());
        }
        words.addAll(enc.words());
    }

    private byte[] buildCallbackAdapter(String funcName, int bankId, int funcAddr,
        Map<String, Integer> bankMap, Map<String, Integer> addrMap) {
        Tms9900Assembler asm = new Tms9900Assembler();
        List<Integer> words = new ArrayList<>();

        addEncoded(words, asm.encodeSingleGeneralAddress(Tms9900Assembler.Mnemonic.DECT, Asm.r(REG_STACK)));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.r(REG_RETURN), Asm.ind(REG_STACK)));

        addEncoded(words, asm.encodeRegisterImmediate(Tms9900Assembler.Mnemonic.LI, REG_SAMS, SAMS_CRU_BASE, null));
        addEncoded(words, asm.encodeCruBit(Tms9900Assembler.Mnemonic.SBO, 0));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.absAddr(SAMS_MAPPER_BOT), Asm.r(REG_RESULT)));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.absAddr(SAMS_MAPPER_TOP), Asm.r(REG_WORK)));
        addEncoded(words, asm.encodeCruBit(Tms9900Assembler.Mnemonic.SBZ, 0));

        addEncoded(words, asm.encodeRegisterImmediate(Tms9900Assembler.Mnemonic.AI, REG_STACK, -4, null));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.r(REG_RESULT), Asm.ind(REG_STACK)));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.r(REG_WORK), Asm.idx(2, REG_STACK)));

        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.absAddr(PROC_INFO_PTR), Asm.r(REG_SAMS)));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.ind(REG_SAMS), Asm.r(REG_RESULT)));
        addEncoded(words, asm.encodeRegisterImmediate(Tms9900Assembler.Mnemonic.AI, REG_RESULT, bankId * 2, null));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.r(REG_RESULT), Asm.r(REG_WORK)));
        addEncoded(words, asm.encodeSingleGeneralAddress(Tms9900Assembler.Mnemonic.INC, Asm.r(REG_WORK)));

        addEncoded(words, asm.encodeRegisterImmediate(Tms9900Assembler.Mnemonic.LI, REG_SAMS, SAMS_CRU_BASE, null));
        addEncoded(words, asm.encodeCruBit(Tms9900Assembler.Mnemonic.SBO, 0));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.r(REG_RESULT), Asm.absAddr(SAMS_MAPPER_BOT)));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.r(REG_WORK), Asm.absAddr(SAMS_MAPPER_TOP)));
        addEncoded(words, asm.encodeCruBit(Tms9900Assembler.Mnemonic.SBZ, 0));

        addEncoded(words, asm.encodeSingleGeneralAddress(Tms9900Assembler.Mnemonic.BL,
            Asm.absAddr(funcAddr)));

        addEncoded(words, asm.encodeRegisterImmediate(Tms9900Assembler.Mnemonic.LI, REG_SAMS, SAMS_CRU_BASE, null));
        addEncoded(words, asm.encodeCruBit(Tms9900Assembler.Mnemonic.SBO, 0));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.ind(REG_STACK), Asm.absAddr(SAMS_MAPPER_BOT)));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.idx(2, REG_STACK), Asm.absAddr(SAMS_MAPPER_TOP)));
        addEncoded(words, asm.encodeCruBit(Tms9900Assembler.Mnemonic.SBZ, 0));

        addEncoded(words, asm.encodeRegisterImmediate(Tms9900Assembler.Mnemonic.AI, REG_STACK, 4, null));
        addEncoded(words, asm.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV,
            Asm.auto(REG_STACK), Asm.r(REG_RETURN)));
        addEncoded(words, asm.encodeSingleGeneralAddress(Tms9900Assembler.Mnemonic.B,
            Asm.ind(REG_RETURN)));

        byte[] bytes = new byte[ADAPTER_STUB_SIZE];
        for (int i = 0; i < words.size() && i * 2 < bytes.length; i++) {
            bytes[i * 2] = (byte) ((words.get(i) >>> 8) & 0xFF);
            bytes[i * 2 + 1] = (byte) (words.get(i) & 0xFF);
        }
        return bytes;
    }

    private static final class TrampolineData {
        private final Map<String, Set<Integer>> targetToCallerBanks = new LinkedHashMap<>();

        private void addTarget(String targetName, int callerBank) {
            targetToCallerBanks.computeIfAbsent(targetName, k -> new LinkedHashSet<>()).add(callerBank);
        }

        private String stubName(int callerBank, String targetName) {
            return "$$stub_b" + callerBank + "_" + targetName;
        }

        private String dataSymbol(int callerBank, String targetName) {
            return "$$td_b" + callerBank + "_" + targetName;
        }

        private List<TrampolineEntry> allEntries() {
            List<TrampolineEntry> result = new ArrayList<>();
            for (Map.Entry<String, Set<Integer>> e : targetToCallerBanks.entrySet()) {
                for (int bankId : e.getValue()) {
                    result.add(new TrampolineEntry(bankId, e.getKey()));
                }
            }
            return result;
        }
    }

    private record TrampolineEntry(int callerBank, String targetName) {
    }

    private static final class LiteralPool {
        private final Map<String, Entry> entriesByLexeme = new LinkedHashMap<>();

        private Entry intern(String lexeme) {
            return entriesByLexeme.computeIfAbsent(lexeme, key -> new Entry(literalSymbol(key), key, decodeStringLiteral(key)));
        }

        private List<Entry> entries() {
            return List.copyOf(entriesByLexeme.values());
        }

        private byte[] toBytes() {
            int total = entriesByLexeme.values().stream().mapToInt(Entry::encodedLength).sum();
            byte[] bytes = new byte[total];
            int offset = 0;
            for (Entry entry : entriesByLexeme.values()) {
                byte[] encoded = entry.encodedBytes();
                System.arraycopy(encoded, 0, bytes, offset, encoded.length);
                offset += encoded.length;
            }
            return bytes;
        }

        private record Entry(String symbol, String lexeme, String decoded) {
            private int encodedLength() {
                return decoded.getBytes(java.nio.charset.StandardCharsets.US_ASCII).length + 1;
            }

            private byte[] encodedBytes() {
                byte[] text = decoded.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                byte[] bytes = Arrays.copyOf(text, text.length + 1);
                bytes[bytes.length - 1] = 0;
                return bytes;
            }
        }
    }
}
