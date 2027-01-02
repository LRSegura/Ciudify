package com.ciudify.experiments.localindex;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs the measurements of P1.1, one process at a time, with exclusive use of the workspace. Each case has a
 * workspace of its own inside the main one, and deletes only that. Each invocation writes a new result file,
 * where every row names its attempt and the outcome of that attempt.
 */
public final class BenchmarkRunner {
    private static final String USAGE = """
            Usage: run-benchmarks.sh PHASE [MEGABYTES...]
              smoke         DENSE and STACKS, 1 MB, one repetition: checks the runner, measures nothing useful
              scales MB...  DENSE and STACKS: generate, read, index with both heaps, cancel
              settings      SQLite settings, 100 MB DENSE
              buffers       read buffer sizes, 100 MB DENSE
              variants      TEMPORAL, PHYSICAL and GIANT, 100 MB
              uncached MB   DENSE, after asking Linux to drop the corpus from the page cache (no privileges needed)""";
    private static final int MAX_MEGABYTES = 1_000;

    /** @param uncached ask Linux to drop the corpus from its cache before the process starts */
    record Step(String heap, String label, String variant, long bytes, String command, List<String> options,
                boolean uncached) {
    }

    /** Steps over one corpus. The first one generates it, and the others need it but not each other. */
    record Case(String variant, long bytes, List<Step> steps) {
        Case(String variant, long bytes) {
            this(variant, bytes, new ArrayList<>());
            step("512m", "default", "generate");
        }

        Case step(String heap, String label, String command, String... options) {
            steps.add(new Step(heap, label, variant, bytes, command, List.of(options), false));
            return this;
        }

        /** The first process compares all rows and repeats every query; the others repeat the build. */
        Case index(int repetitions, String heap, String label, String... options) {
            for (int i = 1; i <= repetitions; i++) {
                List<String> all = new ArrayList<>(List.of("--repetition", Integer.toString(i),
                        "--validate-rows", i == 1 ? "1" : "0", "--query-repetitions", i == 1 ? "5" : "1"));
                all.addAll(List.of(options));
                step(heap, label, "index", all.toArray(String[]::new));
            }
            return this;
        }
    }

    /** Builds the command line of a step. Tests replace it to provoke failures. */
    @FunctionalInterface
    interface Launcher {
        List<String> command(Step step, Path work);
    }

    private final PrivateWorkspace workspace;
    private final Launcher launcher;
    private final Duration timeout;
    private BufferedWriter results;
    private int attempts;
    private boolean failed;
    private volatile boolean stopping;
    private volatile boolean finished;
    private volatile Process active;

    BenchmarkRunner(PrivateWorkspace workspace, Launcher launcher, Duration timeout) {
        this.workspace = workspace;
        this.launcher = launcher;
        this.timeout = timeout;
    }

    /** Exit codes: 0 when every process completed, 1 when something failed or was refused, 2 for a wrong request. */
    public static void main(String[] args) {
        int status = 1;
        BenchmarkRunner runner = null;
        try {
            if (args.length < 3 || !args[0].equals("--work") || args[1].isEmpty()) {
                throw new IllegalArgumentException("A phase is required");
            }
            List<Case> cases = plan(args[2], List.of(args).subList(3, args.length));
            runner = new BenchmarkRunner(PrivateWorkspace.open(Path.of(args[1])),
                    BenchmarkRunner::java, Duration.ofMinutes(15));
            Thread main = Thread.currentThread();
            BenchmarkRunner started = runner;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> started.stop(main)));
            status = runner.run(args[2], cases) ? 0 : 1;
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage() + System.lineSeparator() + USAGE);
            status = 2;
        } catch (IOException e) {
            System.err.println("Stopped: " + e.getMessage());
            for (Throwable suppressed : e.getSuppressed()) {
                System.err.println("Also: " + suppressed.getMessage());
            }
        }
        if (runner == null || !runner.stopping) {
            System.exit(status);
        }
        // After a signal the JVM is already ending, and its exit code is the one of the signal.
    }

    private static List<String> java(Step step, Path work) {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx" + step.heap(),
                "-XX:+UseG1GC", "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"),
                Benchmark.class.getName(), step.command(), "--work", work.toString(),
                "--variant", step.variant(), "--bytes", Long.toString(step.bytes())));
        command.addAll(step.options());
        return command;
    }

    // ---------------------------------------------------------------- phases

    static List<Case> plan(String phase, List<String> sizes) {
        List<Long> bytes = new ArrayList<>();
        for (String size : sizes) {
            if (!size.matches("[1-9]\\d{0,3}") || Integer.parseInt(size) > MAX_MEGABYTES) {
                throw new IllegalArgumentException("Sizes are whole megabytes from 1 to " + MAX_MEGABYTES);
            }
            bytes.add(Integer.parseInt(size) * 1_000_000L);
        }
        boolean sized = List.of("scales", "uncached").contains(phase);
        if (sized ? bytes.isEmpty() || phase.equals("uncached") && bytes.size() > 1 : !bytes.isEmpty()) {
            throw new IllegalArgumentException("Wrong number of sizes for this phase");
        }
        long medium = 100_000_000;
        return switch (phase) {
            case "smoke" -> smoke();
            case "scales" -> bytes.stream().flatMap(size -> List.of("DENSE", "STACKS").stream()
                    .map(variant -> scale(variant, size))).toList();
            case "settings" -> List.of(settings(new Case("DENSE", medium)));
            case "buffers" -> {
                Case all = new Case("DENSE", medium);
                for (int buffer : new int[] {65_536, 262_144, 1_048_576, 4_194_304}) {
                    all.step("512m", "buffer-" + buffer, "read", "--buffer", Integer.toString(buffer));
                }
                yield List.of(all);
            }
            case "variants" -> List.of("TEMPORAL", "PHYSICAL", "GIANT").stream()
                    .map(variant -> new Case(variant, medium).index(3, "512m", "default")).toList();
            case "uncached" -> List.of(uncached(bytes.getFirst()));
            default -> throw new IllegalArgumentException("Unknown phase");
        };
    }

    private static List<Case> smoke() {
        List<Case> cases = new ArrayList<>();
        // A small corpus does not need the reserve of the large ones.
        String[] reserve = {"--reserve-bytes", "1000000000"};
        for (String variant : List.of("DENSE", "STACKS")) {
            Case small = new Case(variant, 1_000_000, new ArrayList<>());
            cases.add(small.step("512m", "smoke", "generate", reserve)
                    .step("512m", "smoke", "read", "--repetitions", "1")
                    .step("512m", "smoke", "index", "--query-repetitions", "1", reserve[0], reserve[1])
                    .step("512m", "smoke", "cancel", reserve));
        }
        return cases;
    }

    private static Case scale(String variant, long bytes) {
        int repetitions = bytes >= 500_000_000 ? 3 : 5;
        return new Case(variant, bytes)
                .step("512m", "default", "read", "--repetitions", Integer.toString(repetitions))
                .index(repetitions, "512m", "default", "--plans", "1")
                .index(repetitions, "2g", "default")
                .step("512m", "default", "cancel");
    }

    private static Case settings(Case all) {
        return all.index(3, "512m", "wal-normal")
                .index(3, "512m", "wal-full", "--synchronous", "FULL")
                .index(3, "512m", "delete-full", "--journal", "DELETE", "--synchronous", "FULL")
                .index(3, "512m", "truncate-normal", "--journal", "TRUNCATE", "--synchronous", "NORMAL")
                .index(3, "512m", "no-secondary", "--secondary", "NONE", "--plans", "1")
                .index(3, "512m", "cache-2MiB", "--cache-kib", "2048")
                .index(3, "512m", "cache-128MiB", "--cache-kib", "131072")
                .index(3, "512m", "tx-5000", "--transaction-rows", "5000")
                .index(3, "512m", "tx-500000", "--transaction-rows", "500000")
                .index(3, "512m", "batch-100", "--batch-rows", "100")
                .index(3, "512m", "batch-10000", "--batch-rows", "10000");
    }

    private static Case uncached(long bytes) {
        Case all = new Case("DENSE", bytes);
        for (int i = 1; i <= 3; i++) {
            all.steps().add(new Step("512m", "uncached", "DENSE", bytes, "read",
                    List.of("--repetitions", "1", "--mode", "raw+NONE"), true));
            all.steps().add(new Step("512m", "uncached", "DENSE", bytes, "index",
                    List.of("--repetition", Integer.toString(i), "--validate-rows", "0", "--query-repetitions", "1"),
                    true));
        }
        return all;
    }

    // ---------------------------------------------------------------- execution

    /** Returns false when any process did not complete. A cleanup failure stops everything. */
    boolean run(String phase, List<Case> cases) throws IOException {
        try (Closeable lock = workspace.acquire()) {
            Path file = workspace.newResultFile(phase);
            try (BufferedWriter writer = Files.newBufferedWriter(file, StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS)) {
                results = writer;
                write(ResultSummary.HEADER);
                for (Case one : cases) {
                    PrivateWorkspace own = workspace.newRun();
                    try (Closeable cleanup = own::delete) {
                        run(one, own);
                    }
                }
            }
            System.out.println("Results: results/" + file.getFileName());
        } finally {
            finished = true;
        }
        return !failed;
    }

    private void run(Case one, PrivateWorkspace own) throws IOException {
        boolean corpus = true;
        for (Step step : one.steps()) {
            attempts++;
            ResultSummary.Outcome outcome;
            if (!corpus || stopping) {
                outcome = ResultSummary.Outcome.SKIPPED;
                row(step, outcome, "run\t" + step.command() + "\t1\t-\t" + ResultSummary.EXIT);
            } else {
                outcome = execute(step, own);
            }
            failed |= outcome != ResultSummary.Outcome.COMPLETED;
            corpus &= !step.command().equals("generate") || outcome == ResultSummary.Outcome.COMPLETED;
            System.out.println(attempts + " " + step.variant() + " " + step.bytes() + " " + step.heap() + " "
                    + step.label() + " " + step.command() + " -> " + outcome);
        }
    }

    private ResultSummary.Outcome execute(Step step, PrivateWorkspace own) throws IOException {
        Path out = PrivateWorkspace.createPrivateFile(own.root().resolve("attempt-" + attempts + ".out"));
        Path err = PrivateWorkspace.createPrivateFile(own.root().resolve("attempt-" + attempts + ".err"));
        String exit = "";
        if (step.uncached()) {
            String corpus = own.corpusDirectory().resolve(step.variant() + "-" + step.bytes() + ".fixture").toString();
            exit = process(List.of("sync", corpus), out, err);
            if (exit.equals("0")) {
                exit = process(List.of("dd", "if=" + corpus, "iflag=nocache", "count=0", "status=none"), out, err);
            }
        }
        if (exit.isEmpty() || exit.equals("0")) {
            exit = process(launcher.command(step, own.root()), out, err);
        }
        List<String> observations = new ArrayList<>();
        boolean readable = true;
        for (String line : new String(Files.readAllBytes(out), StandardCharsets.UTF_8).split("\n")) {
            if (line.split("\t", -1).length == 5) {
                observations.add(line);
            } else {
                readable &= line.isEmpty();
            }
        }
        ResultSummary.Outcome outcome = exit.equals("0") && readable ? ResultSummary.Outcome.COMPLETED
                : exit.equals("timeout") ? ResultSummary.Outcome.TIMEOUT : ResultSummary.Outcome.FAILED;
        for (String observation : observations) {
            row(step, outcome, observation);
        }
        if (outcome != ResultSummary.Outcome.COMPLETED) {
            row(step, outcome, "run\treason\t1\t" + reason(err) + "\ttext");
        }
        row(step, outcome, "run\t" + step.command() + "\t1\t" + exit + "\t" + ResultSummary.EXIT);
        return outcome;
    }

    /** Returns the exit code, or "timeout". The process has always ended when this returns. */
    private String process(List<String> command, Path out, Path err) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command)
                .redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()))
                .redirectOutput(ProcessBuilder.Redirect.appendTo(out.toFile()))
                .redirectError(ProcessBuilder.Redirect.appendTo(err.toFile()));
        builder.environment().putAll(Map.of("LC_ALL", "C"));
        Process process = builder.start();
        active = process;
        try {
            if (stopping) {
                process.destroyForcibly();
            }
            boolean ended = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return ended ? Integer.toString(process.exitValue()) : "timeout";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while a benchmark was running", e);
        } finally {
            end(process);
            active = null;
        }
    }

    private static void end(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        boolean interrupted = Thread.interrupted();
        while (process.isAlive()) {
            try {
                process.waitFor();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** First line of the error, without the location of the workspace. The rest is not kept. */
    private String reason(Path err) throws IOException {
        String text = new String(Files.readAllBytes(err), StandardCharsets.UTF_8);
        String first = text.lines().filter(line -> line.startsWith("Exception in thread")).findFirst()
                .orElse(text.lines().findFirst().orElse("-"));
        String clean = first.replaceFirst("^Exception in thread \"[^\"]*\" ", "")
                .replace(workspace.root().toString(), "<workspace>").replaceAll("(^|[\\s:'\"=])/\\S*", "$1<path>")
                .replaceAll("\\s+", " ").strip();
        return clean.isEmpty() ? "-" : clean.substring(0, Math.min(200, clean.length()));
    }

    private void row(Step step, ResultSummary.Outcome outcome, String observation) throws IOException {
        write(attempts + "\t" + outcome + "\t" + step.variant() + "\t" + step.bytes() + "\t" + step.heap() + "\t"
                + step.label() + "\t" + observation);
    }

    /** Flushed row by row: an abrupt end loses at most the attempt in progress. */
    private void write(String line) throws IOException {
        results.write(line);
        results.write('\n');
        results.flush();
    }

    /** After a signal: ends the active process and lets the main thread delete what this run created. */
    private void stop(Thread main) {
        if (finished) {
            return;
        }
        stopping = true;
        Process process = active;
        if (process != null) {
            process.destroyForcibly();
        }
        try {
            main.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
