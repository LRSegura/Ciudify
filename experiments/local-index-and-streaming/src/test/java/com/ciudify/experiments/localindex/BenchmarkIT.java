package com.ciudify.experiments.localindex;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the measured commands leave behind when they fail. They run inside this process. */
class BenchmarkIT {
    private static final String BYTES = "300000";

    private PrivateWorkspace workspace;
    private Path corpus;
    private Path manifest;

    @BeforeEach
    void generate() throws IOException {
        workspace = Fixtures.workspace();
        corpus = workspace.corpusDirectory().resolve("DENSE-" + BYTES + ".fixture");
        manifest = corpus.resolveSibling(corpus.getFileName() + ".manifest");
        benchmark("generate", row -> { }).run();
    }

    @AfterEach
    void delete() throws IOException {
        Files.delete(corpus);
        Files.delete(manifest);
    }

    private Benchmark benchmark(String command, Consumer<String> output, String... options) {
        Map<String, String> arguments = new HashMap<>(Map.of("work", workspace.root().toString(), "variant", "DENSE",
                "bytes", BYTES));
        if (!command.equals("read")) {
            arguments.put("reserve-bytes", "1000000");
        }
        for (int i = 0; i < options.length; i += 2) {
            arguments.put(options[i], options[i + 1]);
        }
        return new Benchmark(command, arguments, output);
    }

    private String inputs() throws IOException {
        return HexFormat.of().formatHex(Hashing.sha256().digest(Files.readAllBytes(corpus)))
                + HexFormat.of().formatHex(Hashing.sha256().digest(Files.readAllBytes(manifest)));
    }

    /** Runs a command that must fail, with another session in the workspace that must survive. */
    private <T extends Throwable> T fails(Class<T> type, Benchmark benchmark) throws IOException {
        String before = inputs();
        T failure;
        try (PrivateWorkspace.Session other = workspace.newSession()) {
            failure = assertThrows(type, benchmark::run);
            assertEquals(List.of(other.directory()), workspace.sessions());
        }
        assertEquals(before, inputs());
        workspace.acquire().close();
        return failure;
    }

    @Test
    void aResultThatDiffersFromTheManifestFailsAndLeavesNoSession() throws IOException {
        List<String> lines = Files.readAllLines(manifest);
        lines.replaceAll(line -> line.startsWith("count.events=") ? "count.events=1" : line);
        Files.write(manifest, lines);
        List<String> printed = new ArrayList<>();
        IllegalStateException failure = fails(IllegalStateException.class, benchmark("index", printed::add));
        assertTrue(failure.getMessage().startsWith("MISMATCH events"), failure.getMessage());
        assertTrue(printed.stream().anyMatch(row -> row.startsWith("index\ttotal")), "it failed after indexing");
    }

    /** Simulated failure of the output, at a chosen observation. */
    @ParameterizedTest
    @CsvSource({"index, index\ttotal", "index, query\tsummary", "index, evidence\tfirst", "index, cleanup\tcloseAndDelete",
        "cancel, cancel.discard\trequestToResult", "cancel, cancel.keepPartial\trequestToResult",
        "cancel, cancel.keepPartial\tevents"})
    void anyLaterFailureClosesTheSessionAndKeepsItsCause(String command, String metric) throws IOException {
        IllegalStateException injected = new IllegalStateException("injected");
        assertSame(injected, fails(IllegalStateException.class, benchmark(command, row -> {
            if (row.startsWith(metric + "\t")) {
                throw injected;
            }
        })));
    }

    @Test
    void completeCommandsLeaveOnlyTheirInputs() throws IOException {
        String before = inputs();
        List<String> printed = new ArrayList<>();
        benchmark("read", printed::add, "repetitions", "1").run();
        benchmark("index", printed::add, "query-repetitions", "1", "plans", "1").run();
        benchmark("cancel", printed::add).run();
        assertEquals(List.of(), workspace.sessions());
        assertEquals(before, inputs());
        for (String metric : List.of("index\tdiskPeakSampled", "cleanup\tcloseAndDelete", "cancel.discard\tclose",
                "cancel.keepPartial\tclose")) {
            assertTrue(printed.stream().anyMatch(row -> row.startsWith(metric + "\t")), metric);
        }
    }

    @Test
    void generationNeverReplacesAnExistingCorpus() throws IOException {
        fails(IOException.class, benchmark("generate", row -> { }));
    }

    @ParameterizedTest
    @CsvSource({"index, query-repetitions, 0", "index, repetition, -1", "index, batch-rows, 0", "index, cache-kib, 0",
        "index, max-session-bytes, 0", "index, journal, OFF", "index, validate-rows, 2", "index, buffer, 0",
        "index, bytes, 0", "index, unknown, 1", "read, repetitions, 0", "read, mode, unknown", "unknown, bytes, 1"})
    void wrongOptionsAreRefusedBeforeOpeningAnything(String command, String option, String value) {
        assertThrows(IllegalArgumentException.class, () -> benchmark(command, row -> { }, option, value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"index", "cancel"})
    void aProcessHasOneAnalysisAtATime(String command) throws IOException {
        try (AnalysisSession session = AnalysisSession.run(corpus, ByteSource::file, workspace,
                RevisionReader.Options.defaults(), IndexSettings.defaults(), false, Checkpoint.NONE)) {
            assertThrows(IllegalStateException.class, () -> benchmark(command, row -> { }).run());
            assertEquals(List.of(session.directory()), workspace.sessions());
        }
        assertDoesNotThrow(() -> benchmark(command, row -> { }).run());
    }
}
