package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.BenchmarkRunner.Case;
import com.ciudify.experiments.localindex.BenchmarkRunner.Launcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The launcher script as a user runs it, and the runner with small shell commands in place of benchmarks. */
class BenchmarkRunnerIT {
    @TempDir
    Path directory;

    // ---------------------------------------------------------------- the real script

    private Process script(Path work, String... arguments) throws IOException {
        String driver = List.of(System.getProperty("java.class.path").split(":")).stream()
                .filter(entry -> entry.contains("sqlite-jdbc")).findFirst().orElseThrow();
        List<String> command = new java.util.ArrayList<>(List.of("bash",
                Path.of("run-benchmarks.sh").toAbsolutePath().toString()));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(directory.resolve("script.log").toFile());
        builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
        builder.environment().put("P11_SQLITE_JAR", driver);
        builder.environment().put("P11_WORK", work.toString());
        return builder.start();
    }

    private int exit(Process process) throws Exception {
        assertTrue(process.waitFor(90, TimeUnit.SECONDS));
        return process.exitValue();
    }

    @Test
    void refusesAnUnmarkedDirectoryWithoutTouchingIt() throws Exception {
        Path foreign = Files.createDirectories(directory.resolve("foreign"),
                PosixFilePermissions.asFileAttribute(PrivateWorkspace.DIRECTORY));
        Files.createDirectories(foreign.resolve("corpus"));
        Files.createDirectories(foreign.resolve("results"));
        for (String name : List.of("corpus/DENSE-1000000.fixture", "corpus/DENSE-1000000.fixture.manifest",
                "corpus/DENSE-100000.fixture", "results/last.tsv", "results/smoke.tsv", "results/scales.tsv")) {
            Fixtures.write(foreign, name, name.getBytes());
        }
        List<String> before = PrivateWorkspaceIT.snapshot(foreign);
        assertEquals(1, exit(script(foreign, "smoke")));
        assertEquals(1, exit(script(foreign, "scales", "1")));
        assertEquals(before, PrivateWorkspaceIT.snapshot(foreign));
    }

    @Test
    void refusesAWrongRequestBeforeCreatingAnything() throws Exception {
        Path work = directory.resolve("work");
        for (String[] arguments : new String[][] {{}, {"unknown"}, {"scales"}, {"scales", "0"}, {"scales", "1 ; x"},
                {"scales", "1001"}, {"settings", "1"}, {"uncached", "1", "2"}}) {
            assertEquals(2, exit(script(work, arguments)), () -> String.join(" ", arguments));
        }
        assertFalse(Files.exists(work));
    }

    /** Real processes, real index: 8 attempts over 1 MB. */
    @Test
    void completesASmallRunAndKeepsOnlyItsResults() throws Exception {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        Path corpus = Fixtures.write(workspace.corpusDirectory(), "DENSE-1000000.fixture", new byte[] {1});
        Path manifest = Fixtures.write(workspace.corpusDirectory(), "DENSE-1000000.fixture.manifest", new byte[] {2});
        Path historical = Fixtures.write(workspace.root().resolve("results"), "scales.tsv", new byte[] {3});
        List<String> before = PrivateWorkspaceIT.snapshot(workspace.corpusDirectory());

        assertEquals(0, exit(script(workspace.root(), "smoke")), Files.readString(directory.resolve("script.log")));

        assertEquals(before, PrivateWorkspaceIT.snapshot(workspace.corpusDirectory()));
        assertTrue(Files.exists(corpus) && Files.exists(manifest));
        assertEquals(1, Files.size(historical));
        assertEquals(List.of(), workspace.runs());
        assertEquals(List.of(), workspace.sessions());
        List<String> rows = results(workspace);
        List<String> summary = ResultSummary.of(rows);
        assertEquals("# attempts\t{COMPLETED=8}", summary.getLast());
        for (String metric : List.of("index\ttotal", "index\tdiskPeakSampled", "cancel.discard\trequestToResult",
                "evidence\tfirst", "read\traw+GLOBAL")) {
            assertEquals(2, summary.stream().filter(row -> row.contains("\t" + metric + "\t")).count(), metric);
        }
    }

    @Test
    void aSignalEndsTheRunAndDeletesItsFiles() throws Exception {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        Process script = script(workspace.root(), "smoke");
        for (int i = 0; i < 1_000 && workspace.runs().isEmpty(); i++) {
            Thread.sleep(10);
        }
        assertEquals(1, workspace.runs().size());
        // While it is active, another run is refused and nothing can be cleaned.
        assertThrows(IOException.class, workspace::acquire);
        assertThrows(IOException.class, workspace::clean);
        script.destroy();
        assertNotEquals(0, exit(script));
        assertEquals(List.of(), workspace.runs());
        workspace.acquire().close();
    }

    // ---------------------------------------------------------------- simulated processes

    private static Case twoReads(String variant) {
        return new Case(variant, 1_000).step("512m", "default", "read").step("512m", "default", "cancel");
    }

    private static List<String> shell(String text) {
        return List.of("sh", "-c", text);
    }

    private static String observation(String row) {
        return "printf '" + row.replace(" ", "\\t") + "\\n'; ";
    }

    private static List<String> results(PrivateWorkspace workspace) throws IOException {
        try (var files = Files.list(workspace.root().resolve("results"))) {
            return Files.readAllLines(files.filter(file -> file.getFileName().toString().contains("-")).findFirst()
                    .orElseThrow());
        }
    }

    private static List<String> outcomes(List<String> rows) {
        return rows.stream().filter(row -> row.endsWith("\texit")).map(row -> row.split("\t"))
                .map(f -> f[2] + " " + f[7] + " " + f[9] + " " + f[1]).toList();
    }

    private static boolean run(PrivateWorkspace workspace, Launcher launcher, Case... cases) throws IOException {
        return new BenchmarkRunner(workspace, launcher, Duration.ofMillis(800)).run("test", List.of(cases));
    }

    @Test
    void aFailedGeneratorStopsItsCaseAndNotTheOthers() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        Path executed = directory.resolve("executed");
        assertFalse(run(workspace, (step, work) -> shell("echo " + step.variant() + "-" + step.command() + " >> '"
                + executed + "'; touch '" + work + "/corpus/DENSE-1000.fixture'; "
                + (step.variant().equals("DENSE") ? "echo 'Cannot open " + work + "/corpus/x' >&2; exit 3" : "exit 0")),
                twoReads("DENSE"), twoReads("STACKS")));
        assertEquals(List.of("DENSE-generate", "STACKS-generate", "STACKS-read", "STACKS-cancel"),
                Files.readAllLines(executed));
        List<String> rows = results(workspace);
        assertEquals(List.of("DENSE generate 3 FAILED", "DENSE read - SKIPPED", "DENSE cancel - SKIPPED",
                "STACKS generate 0 COMPLETED", "STACKS read 0 COMPLETED", "STACKS cancel 0 COMPLETED"), outcomes(rows));
        assertTrue(rows.stream().anyMatch(row -> row.contains("Cannot open <workspace>")), rows::toString);
        assertTrue(rows.stream().noneMatch(row -> row.contains(directory.toString())));
        assertEquals(List.of(), workspace.runs());
    }

    @Test
    void failedAndTimedOutAttemptsDoNotEnterTheMedians() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        int[] call = {0};
        assertFalse(run(workspace, (step, work) -> shell(observation("index total 1 " + 10 * ++call[0] + " ms")
                + switch (call[0]) {
                    case 3 -> "exit 7";
                    case 4 -> "sleep 30";
                    case 5 -> "echo 'not an observation'";
                    default -> observation("index rssPeak 1 unavailable bytes");
                }), new Case("DENSE", 1_000).step("512m", "default", "index").step("512m", "default", "index")
                .step("512m", "default", "index").step("512m", "default", "index").step("512m", "default", "index")));
        List<String> rows = results(workspace);
        assertEquals(List.of("DENSE generate 0 COMPLETED", "DENSE index 0 COMPLETED", "DENSE index 7 FAILED",
                "DENSE index timeout TIMEOUT", "DENSE index 0 FAILED", "DENSE index 0 COMPLETED"), outcomes(rows));
        // The numbers of the failed attempts are kept, with their outcome.
        assertEquals(List.of("COMPLETED 10", "COMPLETED 20", "FAILED 30", "TIMEOUT 40", "FAILED 50", "COMPLETED 60"),
                rows.stream().filter(row -> row.contains("\ttotal\t")).map(row -> row.split("\t"))
                        .map(f -> f[1] + " " + f[9]).toList());
        List<String> summary = ResultSummary.of(rows);
        assertTrue(summary.contains("DENSE\t1000\t512m\tdefault\tindex\ttotal\tms\t3\t20.000\t10.000\t60.000\t0"),
                summary::toString);
        assertTrue(summary.contains("DENSE\t1000\t512m\tdefault\tindex\trssPeak\tbytes\t0\t-\t-\t-\t3"),
                summary::toString);
        assertTrue(summary.contains("# attempts\t{COMPLETED=3, FAILED=2, TIMEOUT=1}"), summary::toString);
    }

    @Test
    void refusesAConflictingRunAndReportsACleanupFailure() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        try (Closeable other = workspace.acquire()) {
            assertThrows(IOException.class, () -> run(workspace, (step, work) -> shell("exit 0"), twoReads("DENSE")));
            try (var files = Files.list(workspace.root().resolve("results"))) {
                assertEquals(0, files.count());
            }
        }
        // Something unknown inside the run is not deleted, and the remaining cases do not start.
        Path executed = directory.resolve("executed");
        assertThrows(IOException.class, () -> run(workspace, (step, work) -> shell("echo " + step.variant() + " >> '"
                + executed + "'; touch '" + work + "/corpus/unknown.txt'"), twoReads("DENSE"), twoReads("STACKS")));
        assertEquals(List.of("DENSE", "DENSE", "DENSE"), Files.readAllLines(executed));
        assertTrue(Files.exists(workspace.runs().getFirst().resolve("corpus/unknown.txt")));
    }

    @Test
    void neverReopensAResultFile() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        Path first = workspace.newResultFile("scales");
        Files.writeString(first, "kept", StandardOpenOption.WRITE);
        assertNotEquals(first, workspace.newResultFile("scales"));
        assertEquals("kept", Files.readString(first));
        assertEquals(PrivateWorkspace.FILE, Files.getPosixFilePermissions(first));
    }
}
