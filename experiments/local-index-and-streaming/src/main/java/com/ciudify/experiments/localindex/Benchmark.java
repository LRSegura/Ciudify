package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.EvidenceReader.Evidence;
import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.MetadataQueries.Answer;
import com.ciudify.experiments.localindex.MetadataQueries.ExceptionStats;
import com.ciudify.experiments.localindex.MetadataQueries.Summary;
import com.ciudify.experiments.localindex.MetadataQueries.TypeCount;
import com.ciudify.experiments.localindex.Selection.Order;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Standalone measurements of P1.1. Each command is one process with exclusive use of its workspace. It prints
 * tab-separated observations (stage, metric, repetition, value, unit) and fails when a result differs from the
 * manifest. {@link BenchmarkRunner} starts these processes and decides which observations count.
 */
public final class Benchmark {
    /** Value of an observation that could not be made. It is never replaced by zero. */
    static final String UNAVAILABLE = "unavailable";
    private static final int PAGE = 50;
    private static final int EVIDENCE_BYTES = 8 << 20;
    private static final Map<String, Set<String>> COMMANDS = Map.of(
            "generate", Set.of("work", "variant", "bytes", "seed", "reserve-bytes"),
            "read", Set.of("work", "variant", "bytes", "buffer", "repetitions", "mode"),
            "index", Set.of("work", "variant", "bytes", "buffer", "repetition", "query-repetitions", "validate-rows",
                    "plans", "journal", "synchronous", "cache-kib", "transaction-rows", "batch-rows", "secondary",
                    "max-session-bytes", "reserve-bytes"),
            "cancel", Set.of("work", "variant", "bytes", "buffer", "journal", "synchronous", "cache-kib",
                    "transaction-rows", "batch-rows", "secondary", "max-session-bytes", "reserve-bytes"),
            "summarize", Set.of("results"),
            "clean", Set.of("work", "results"));

    private final String command;
    private final Map<String, String> arguments;
    private final Consumer<String> output;
    private PrivateWorkspace workspace;

    /** Checks every option before anything is opened or created. */
    Benchmark(String command, Map<String, String> arguments, Consumer<String> output) {
        this.command = command;
        this.arguments = arguments;
        this.output = output;
        Set<String> allowed = COMMANDS.get(command);
        if (allowed == null || !allowed.containsAll(arguments.keySet())) {
            throw new IllegalArgumentException("Unknown command or option");
        }
        switch (command) {
            case "summarize" -> required("results");
            case "clean" -> {
                required("work");
                if (!Set.of("keep", "delete").contains(arguments.getOrDefault("results", "keep"))) {
                    throw new IllegalArgumentException("--results must be keep or delete");
                }
            }
            default -> {
                required("work");
                variant();
                for (String name : List.of("bytes", "reserve-bytes", "buffer", "repetition", "repetitions",
                        "query-repetitions")) {
                    if (arguments.containsKey(name) && Long.parseLong(arguments.get(name)) <= 0) {
                        throw new IllegalArgumentException("--" + name + " must be positive");
                    }
                }
                required("bytes");
                options();
                settings();
                flag("validate-rows", true);
                flag("plans", false);
                Long.parseLong(arguments.getOrDefault("seed", "0"));
                if (arguments.containsKey("mode") && !modes().containsKey(arguments.get("mode"))) {
                    throw new IllegalArgumentException("Unknown --mode");
                }
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0 || args.length % 2 == 0) {
            throw new IllegalArgumentException(
                    "Usage: generate|read|index|cancel|summarize|clean [--name value]... See the README");
        }
        Map<String, String> arguments = new HashMap<>();
        for (int i = 1; i < args.length; i += 2) {
            arguments.put(args[i].replaceFirst("^--", ""), args[i + 1]);
        }
        new Benchmark(args[0], arguments, System.out::println).run();
    }

    void run() throws IOException {
        if (command.equals("summarize")) {
            ResultSummary.of(Files.readAllLines(Path.of(required("results")))).forEach(output);
            return;
        }
        workspace = PrivateWorkspace.open(Path.of(required("work")));
        if (command.equals("clean")) {
            if (arguments.getOrDefault("results", "keep").equals("delete")) {
                workspace.delete();
            } else {
                workspace.clean();
            }
            return;
        }
        try (Closeable lock = workspace.acquire()) {
            switch (command) {
                case "generate" -> generate();
                case "read" -> read();
                case "index" -> index();
                default -> cancel();
            }
        }
    }

    private String required(String name) {
        String value = arguments.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Missing --" + name);
        }
        return value;
    }

    private int integer(String name, int byDefault) {
        return Integer.parseInt(arguments.getOrDefault(name, Integer.toString(byDefault)));
    }

    private boolean flag(String name, boolean byDefault) {
        return switch (arguments.getOrDefault(name, byDefault ? "1" : "0")) {
            case "1" -> true;
            case "0" -> false;
            default -> throw new IllegalArgumentException("--" + name + " must be 0 or 1");
        };
    }

    /** Free space that no benchmark may touch. It is separate from the budget of the session. */
    private long reserve() {
        return Long.parseLong(arguments.getOrDefault("reserve-bytes", "10000000000"));
    }

    private CorpusGenerator.Variant variant() {
        return CorpusGenerator.Variant.valueOf(required("variant"));
    }

    private Path corpus() {
        return workspace.corpusDirectory().resolve(variant() + "-" + required("bytes") + ".fixture");
    }

    private Path manifestFile() {
        return corpus().resolveSibling(corpus().getFileName() + ".manifest");
    }

    private RevisionReader.Options options() {
        return RevisionReader.Options.defaults().withBuffer(
                integer("buffer", RevisionReader.DEFAULT_BUFFER_BYTES));
    }

    private IndexSettings settings() {
        IndexSettings d = IndexSettings.defaults();
        return new IndexSettings(
                IndexSettings.Journal.valueOf(arguments.getOrDefault("journal", d.journal().name())),
                IndexSettings.Synchronous.valueOf(arguments.getOrDefault("synchronous", d.synchronous().name())),
                integer("cache-kib", d.cacheKiB()), integer("transaction-rows", d.transactionRows()),
                integer("batch-rows", d.batchRows()),
                IndexSettings.Secondary.valueOf(arguments.getOrDefault("secondary", d.secondary().name())),
                Long.parseLong(arguments.getOrDefault("max-session-bytes", Long.toString(d.maxSessionBytes()))));
    }

    // ---------------------------------------------------------------- output

    private void report(String stage, String metric, int repetition, Object value, String unit) {
        output.accept(stage + "\t" + metric + "\t" + repetition + "\t" + value + "\t" + unit);
    }

    private void bytes(String stage, String metric, int repetition, OptionalLong value) {
        report(stage, metric, repetition, value.isPresent() ? value.getAsLong() : UNAVAILABLE, "bytes");
    }

    private void millis(String stage, String metric, int repetition, long nanos) {
        report(stage, metric, repetition, String.format(Locale.ROOT, "%.3f", nanos / 1e6), "ms");
    }

    private void memory(String stage, int repetition, ResourceSampler sampler) {
        report(stage, "heapPeakSampled", repetition, sampler.heapPeak(), "bytes");
        bytes(stage, "rssPeak", repetition, sampler.rssPeak());
    }

    private static void check(String what, Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new IllegalStateException("MISMATCH " + what + ": expected " + expected + ", observed " + actual);
        }
    }

    // ---------------------------------------------------------------- commands

    private void generate() throws IOException {
        long bytes = Long.parseLong(required("bytes"));
        for (Path file : List.of(corpus(), manifestFile())) {
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("The corpus or its manifest already exists");
            }
        }
        workspace.requireSpace(bytes, reserve());
        long start = System.nanoTime();
        Manifest manifest = CorpusGenerator.generate(corpus(), variant(), Long.parseLong(
                arguments.getOrDefault("seed", "20270101")), bytes, null);
        millis("generate", "elapsed", 1, System.nanoTime() - start);
        manifest.write(manifestFile());
        check("size", bytes, Files.size(corpus()));
        for (String count : List.of("events", "lines", "occurrences", "events.withException", "fragments",
                "events.withoutTime")) {
            report("generate", count, 1, manifest.count(count), "count");
        }
        report("generate", "sha256", 1, manifest.value("corpus.sha256"), "hex");
    }

    private Map<String, RevisionReader.Options> modes() {
        Map<String, RevisionReader.Options> modes = new TreeMap<>();
        int buffer = integer("buffer", RevisionReader.DEFAULT_BUFFER_BYTES);
        for (Hashing.Mode mode : Hashing.Mode.values()) {
            modes.put("raw+" + mode, new RevisionReader.Options(buffer, mode, Hashing.DEFAULT_BLOCK_BYTES, null,
                    RevisionReader.DEFAULT_PREFIX_BYTES));
        }
        modes.put("strictLines+NONE", new RevisionReader.Options(buffer, Hashing.Mode.NONE,
                Hashing.DEFAULT_BLOCK_BYTES, Encoding.UTF_8, RevisionReader.DEFAULT_PREFIX_BYTES));
        return modes;
    }

    /** Raw reads, each digest option and line scanning, interleaved so that drift affects all of them. */
    private void read() throws IOException {
        Manifest manifest = Manifest.read(manifestFile());
        int repetitions = integer("repetitions", 5);
        Map<String, RevisionReader.Options> modes = modes();
        if (arguments.containsKey("mode")) {
            modes.keySet().retainAll(List.of(required("mode")));
        }
        try (ResourceSampler sampler = new ResourceSampler(workspace.scratchDirectory())) {
            for (int repetition = 1; repetition <= repetitions; repetition++) {
                for (Map.Entry<String, RevisionReader.Options> mode : modes.entrySet()) {
                    sampler.reset(null);
                    OptionalLong stored = sampler.storageBytesRead();
                    long start = System.nanoTime();
                    RevisionReader.Result result = RevisionReader.read(corpus(), mode.getValue(),
                            (n, s, e, t, o, l, x) -> { }, Checkpoint.NONE);
                    millis("read", mode.getKey(), repetition, System.nanoTime() - start);
                    bytes("read." + mode.getKey(), "storageBytesRead", repetition,
                            ResourceSampler.difference(stored, sampler.storageBytesRead()));
                    check("status", RevisionReader.Status.COMPLETE_FOR_READ_REVISION, result.status());
                    if (result.sha256() != null) {
                        check("sha256", manifest.value("corpus.sha256"), HexFormat.of().formatHex(result.sha256()));
                    }
                    if (mode.getValue().encoding() != null) {
                        check("lines", manifest.count("lines"), result.lines());
                    }
                    memory("read." + mode.getKey(), repetition, sampler);
                }
            }
        }
    }

    private void index() throws IOException {
        Manifest manifest = Manifest.read(manifestFile());
        int repetition = integer("repetition", 1);
        long size = Files.size(corpus());
        // Conservative estimate for the index, its WAL and the sort files of the secondary indexes.
        workspace.requireSpace(3 * size, reserve());
        try (ResourceSampler sampler = new ResourceSampler(workspace.scratchDirectory())) {
            sampler.reset(workspace.root());
            OptionalLong stored = sampler.storageBytesRead();
            long start = System.nanoTime();
            try (AnalysisSession session = AnalysisSession.run(corpus(), ByteSource::file, workspace, options(),
                    settings(), false, Checkpoint.deadline(600_000_000_000L))) {
                long end = System.nanoTime();
                bytes("index", "storageBytesRead", repetition,
                        ResourceSampler.difference(stored, sampler.storageBytesRead()));
                build(session, repetition, start, end, sampler);
                SqliteIndex index = session.index();

                sampler.reset(null);
                report("open", "heapAfterGc", repetition, Runtime.getRuntime().totalMemory()
                        - Runtime.getRuntime().freeMemory(), "bytes");
                if (flag("validate-rows", true)) {
                    long validation = System.nanoTime();
                    check("stored rows", manifest.rows(), index.contentDigest());
                    millis("validate", "allRows", repetition, System.nanoTime() - validation);
                }

                sampler.reset(workspace.root());
                queries(index, manifest);
                disk("query", repetition, sampler);
                // Since the session started, building included.
                millis("query", "budgetLongestGap", repetition, index.budget().longestGapNanos());
                memory("query", repetition, sampler);
                if (flag("plans", false)) {
                    plans(index);
                }
                sampler.reset(null);
                evidence(session, manifest);
                memory("evidence", repetition, sampler);

                // Closed here to measure it. After a failure above, the try statement closes it.
                long closing = System.nanoTime();
                session.close();
                millis("cleanup", "closeAndDelete", repetition, System.nanoTime() - closing);
                check("session deleted", false, Files.exists(session.directory()));
            }
        }
    }

    private void build(AnalysisSession session, int repetition, long start, long end, ResourceSampler sampler) {
        check("read status", RevisionReader.Status.COMPLETE_FOR_READ_REVISION, session.revision().status());
        SqliteIndex.Timings t = session.index().timings();
        millis("index", "total", repetition, end - start);
        millis("index", "firstCommit", repetition, t.firstCommitAt - start);
        millis("index", "readHashRecognize", repetition,
                end - start - t.insertNanos - t.commitNanos - t.publishNanos);
        millis("index", "insert", repetition, t.insertNanos);
        millis("index", "commit", repetition, t.commitNanos);
        millis("index", "secondaryIndexes", repetition, t.secondaryNanos);
        millis("index", "publish", repetition, t.publishNanos);
        report("index", "commits", repetition, t.commits, "count");
        report("index", "databaseBytes", repetition, t.finalFileBytes, "bytes");
        report("index", "budgetPeakObserved", repetition, session.index().budget().totalPeak(), "bytes");
        millis("index", "budgetLongestGap", repetition, session.index().budget().longestGapNanos());
        disk("index", repetition, sampler);
        memory("index", repetition, sampler);
    }

    /** The third peak is the largest simultaneous sum; adding the first two would overstate it. */
    private void disk(String stage, int repetition, ResourceSampler sampler) {
        bytes(stage, "filesPeakSampled", repetition, sampler.filesPeak());
        bytes(stage, "sortFilesPeakSampled", repetition, sampler.sortPeak());
        bytes(stage, "diskPeakSampled", repetition, sampler.diskPeak());
    }

    private static <T> T value(Answer<T> answer) {
        if (answer.failure() != null) {
            throw new IllegalStateException("Query failed: " + answer.failure());
        }
        return answer.value();
    }

    private int queryRepetitions() {
        return integer("query-repetitions", 5);
    }

    private <T> T timed(String name, Supplier<Answer<T>> query) {
        T result = null;
        for (int repetition = 1; repetition <= queryRepetitions(); repetition++) {
            long start = System.nanoTime();
            result = value(query.get());
            millis("query", name, repetition, System.nanoTime() - start);
        }
        return result;
    }

    private static final Selection ERRORS = Selection.ALL.levels(Severity.ERROR);
    private static final Selection PROBE = Selection.ALL.levels(Severity.ERROR, Severity.WARN)
            .type(CorpusGenerator.PROBE_TYPE);
    private static final Selection WINDOW = Selection.ALL.localTime(Manifest.WINDOW_FROM, Manifest.WINDOW_TO);

    private void queries(SqliteIndex index, Manifest m) {
        long events = m.count("events");
        Summary summary = timed("summary", () -> index.summary(false));
        check("events", events, summary.events());
        check("raw levels", m.counts("raw."), new TreeMap<>(summary.rawLevels()));
        summary.levels().forEach((level, count) -> check("level " + level, m.count("level." + level), count));
        check("fragments", m.count("fragments"), summary.fragments());
        check("unknown time", m.count("events.withoutTime"), summary.invalidTimestamps());

        ExceptionStats stats = timed("exceptionStats.all", () -> index.exceptionStats(Selection.ALL, false));
        check("occurrences", m.count("occurrences"), stats.occurrences());
        check("events with exception", m.count("events.withException"), stats.eventsWithException());
        for (TypeCount type : stats.types()) {
            check("events of type", m.count("type.events." + type.type()), type.events());
            check("occurrences of type", m.count("type.occurrences." + type.type()), type.occurrences());
        }
        // The generator always names a type. Only a breakdown that includes all of them must have them all.
        long types = m.counts("type.events.").size();
        check("types", types, stats.identifiedTypes());
        check("all types included", types <= MetadataQueries.MAX_TYPES, stats.allTypesIncluded());
        check("types in the breakdown", Math.min(types, MetadataQueries.MAX_TYPES), (long) stats.types().size());
        check("unknown types", new MetadataQueries.UnknownType(0, 0), stats.unknownType());
        stats.relations().forEach((relation, count) -> check("relation", m.relation(relation), count));
        timed("exceptionStats.error", () -> index.exceptionStats(ERRORS, false));

        long errors = timed("count.error", () -> index.count(ERRORS, false)).matched();
        check("errors", m.count("level.ERROR"), errors);
        check("probe", m.count("probe.levelAndType"),
                timed("count.levelAndType", () -> index.count(PROBE, false)).matched());
        check("window", m.count("probe.window"), timed("count.window", () -> index.count(WINDOW, false)).matched());

        timed("page.source.first", () -> index.page(Selection.ALL, Order.SOURCE_ASC, PAGE, 0, false));
        timed("page.error.first", () -> index.page(ERRORS, Order.SOURCE_ASC, PAGE, 0, false));
        long far = Math.max(0, errors - PAGE);
        List<EventRow> last = timed("page.error.last", () -> index.page(ERRORS, Order.SOURCE_ASC, PAGE, far, false));
        check("last page", Math.min(PAGE, errors), (long) last.size());
        List<EventRow> probe = timed("page.levelAndType.first",
                () -> index.page(PROBE, Order.SOURCE_ASC, PAGE, 0, false));
        check("first probe event", m.count("probe.levelAndType.first"), probe.getFirst().ordinal());
        List<EventRow> reversed = value(index.page(PROBE, Order.SOURCE_DESC, 1, 0, false));
        check("last probe event", m.count("probe.levelAndType.last"), reversed.getFirst().ordinal());
        timed("page.window.first", () -> index.page(WINDOW, Order.LOCAL_TIME_ASC, PAGE, 0, false));
        timed("page.time.first", () -> index.page(Selection.ALL, Order.LOCAL_TIME_ASC, PAGE, 0, false));
        timed("page.time.middle", () -> index.page(Selection.ALL, Order.LOCAL_TIME_ASC, PAGE, events / 2, false));
        timed("page.timeDesc.first", () -> index.page(Selection.ALL, Order.LOCAL_TIME_DESC, PAGE, 0, false));
        for (int repetition = 1; repetition <= queryRepetitions(); repetition++) {
            long ordinal = events - repetition * (events / 10);
            long start = System.nanoTime();
            check("ordinal", ordinal, index.event(ordinal).ordinal());
            millis("query", "event.byOrdinal", repetition, System.nanoTime() - start);
        }
    }

    private void plans(SqliteIndex index) throws IOException {
        Map<String, SqliteIndex.Sql> queries = new TreeMap<>();
        queries.put("count.error", SqliteIndex.countSql(ERRORS));
        queries.put("count.levelAndType", SqliteIndex.countSql(PROBE));
        queries.put("count.window", SqliteIndex.countSql(WINDOW));
        queries.put("types.all", SqliteIndex.typesSql(Selection.ALL));
        queries.put("types.error", SqliteIndex.typesSql(ERRORS));
        queries.put("typeTotals.all", SqliteIndex.typeTotalsSql(Selection.ALL));
        queries.put("page.error", SqliteIndex.pageSql(ERRORS, Order.SOURCE_ASC, PAGE, 0));
        queries.put("page.levelAndType", SqliteIndex.pageSql(PROBE, Order.SOURCE_ASC, PAGE, 0));
        queries.put("page.window", SqliteIndex.pageSql(WINDOW, Order.LOCAL_TIME_ASC, PAGE, 0));
        queries.put("page.time", SqliteIndex.pageSql(Selection.ALL, Order.LOCAL_TIME_ASC, PAGE, 0));
        queries.put("page.timeDesc", SqliteIndex.pageSql(Selection.ALL, Order.LOCAL_TIME_DESC, PAGE, 0));
        for (Map.Entry<String, SqliteIndex.Sql> query : queries.entrySet()) {
            report("plan", query.getKey(), 1, String.join(" | ", index.plan(query.getValue())), "text");
        }
    }

    /** Every sample of the manifest, in file order, checked against the digest the generator recorded. */
    private void evidence(AnalysisSession session, Manifest manifest) {
        EvidenceReader reader = new EvidenceReader(corpus(), session.revision(),
                SourceAttributes.Policy.WITH_CHANGE_TIME, EVIDENCE_BYTES);
        for (int repetition = 1; repetition <= queryRepetitions(); repetition++) {
            List<Manifest.Sample> samples = manifest.samples();
            for (int i = 0; i < samples.size(); i++) {
                Manifest.Sample sample = samples.get(i);
                long start = System.nanoTime();
                EventRow event = session.index().event(sample.ordinal());
                Evidence evidence = reader.read(event.startByte(), event.endByte());
                long elapsed = System.nanoTime() - start;
                if (!evidence.verified()) {
                    throw new IllegalStateException("Evidence failed: " + evidence.code());
                }
                check("evidence", sample.sha256(),
                        HexFormat.of().formatHex(Hashing.sha256().digest(evidence.bytes())));
                String where = sample.crossesBlock() ? "crossing" : i == 0 ? "first"
                        : i == samples.size() - 1 ? "last" : "inner";
                millis("evidence", where, repetition, elapsed);
                if (repetition == 1) {
                    report("evidence", where + ".blocks", i + 1, evidence.blocksVerified(), "count");
                    report("evidence", where + ".bytesRead", i + 1, evidence.bytesRead(), "bytes");
                }
            }
        }
    }

    /** Requests cancellation at three depths and measures until every resource is released. */
    private void cancel() throws IOException {
        long size = Files.size(corpus());
        workspace.requireSpace(3 * size, reserve());
        SourceAttributes before = SourceAttributes.capture(corpus());
        for (boolean keepPartial : new boolean[] {false, true}) {
            int repetition = 0;
            for (double fraction : new double[] {0.25, 0.5, 0.75}) {
                cancel(keepPartial, ++repetition, (long) (size * fraction));
            }
        }
        check("source unchanged", List.of(),
                before.differences(SourceAttributes.capture(corpus()), SourceAttributes.Policy.WITH_CHANGE_TIME));
    }

    private void cancel(boolean keepPartial, int repetition, long threshold) throws IOException {
        long[] requested = {0};
        long start = System.nanoTime();
        try (AnalysisSession session = AnalysisSession.run(corpus(), ByteSource::file, workspace, options(),
                settings(), keepPartial, observed -> {
                    if (requested[0] != 0 && observed != 0) {
                        throw new Checkpoint.Cancelled("requested");
                    }
                    if (observed >= threshold) {
                        // Requested just after a checkpoint: the whole next unit of work still runs.
                        requested[0] = System.nanoTime();
                    }
                })) {
            long end = System.nanoTime();
            String stage = keepPartial ? "cancel.keepPartial" : "cancel.discard";
            check("status", RevisionReader.Status.CANCELLED, session.revision().status());
            millis(stage, "requestToResult", repetition, end - requested[0]);
            millis(stage, "analysisBeforeRequest", repetition, requested[0] - start);
            report(stage, "finalizedBytes", repetition, session.revision().finalizedBytes(), "bytes");
            report(stage, "verifiableBytes", repetition, session.revision().blocks().coveredBytes(), "bytes");
            if (keepPartial) {
                report(stage, "events", repetition, value(session.index().summary(true)).events(), "count");
            }
            long closing = System.nanoTime();
            session.close();
            millis(stage, "close", repetition, System.nanoTime() - closing);
            check("session deleted", false, Files.exists(session.directory()));
        }
    }
}
