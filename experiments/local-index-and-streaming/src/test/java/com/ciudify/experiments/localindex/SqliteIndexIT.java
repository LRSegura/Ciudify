package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.IndexSettings.Journal;
import com.ciudify.experiments.localindex.IndexSettings.Secondary;
import com.ciudify.experiments.localindex.IndexSettings.Synchronous;
import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.FragmentReason;
import com.ciudify.experiments.localindex.Metadata.FragmentRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;
import com.ciudify.experiments.localindex.MetadataQueries.Count;
import com.ciudify.experiments.localindex.MetadataQueries.ExceptionStats;
import com.ciudify.experiments.localindex.MetadataQueries.Summary;
import com.ciudify.experiments.localindex.MetadataQueries.TypeCount;
import com.ciudify.experiments.localindex.MetadataQueries.UnknownType;
import com.ciudify.experiments.localindex.RevisionReader.Status;
import com.ciudify.experiments.localindex.Selection.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteIndexIT {
    private static final String A = "example.AException";
    private static final String B = "example.BException";
    private static final long T10 = LocalTimestamp.millis(LocalDateTime.of(2026, 1, 15, 10, 0));
    private static final long T11 = LocalTimestamp.millis(LocalDateTime.of(2026, 1, 15, 11, 0));

    @TempDir
    Path directory;

    private static RevisionReader.Options options() {
        return new RevisionReader.Options(97, Hashing.Mode.GLOBAL_AND_BLOCKS, 256, Encoding.UTF_8, 64 * 1024);
    }

    private AnalysisSession analyze(Path source, IndexSettings settings) throws IOException {
        return AnalysisSession.run(source, ByteSource::file, Fixtures.workspace(), options(), settings, false,
                Checkpoint.NONE);
    }

    private AnalysisSession fixture(String name, IndexSettings settings) throws IOException {
        return analyze(Fixtures.write(directory, name + ".fixture", Fixtures.load(name)), settings);
    }

    private static List<Long> ordinals(MetadataQueries index, Selection selection, Order order, int size) {
        List<Long> found = new ArrayList<>();
        for (long offset = 0; ; offset += size) {
            List<EventRow> page = index.page(selection, order, size, offset, false).value();
            assertTrue(page.size() <= size);
            page.forEach(event -> found.add(event.ordinal()));
            if (page.size() < size) {
                return found;
            }
        }
    }

    // ---------------------------------------------------------------- QF-01, values from Query Engine 15

    @ParameterizedTest
    @EnumSource(Secondary.class)
    void answersFixtureQf01(Secondary secondary) throws IOException {
        try (AnalysisSession session = fixture("qf01-queries", IndexSettings.defaults().withSecondary(secondary))) {
            SqliteIndex index = session.index();
            Selection all = Selection.ALL;

            // CQ-02
            Summary summary = index.summary(false).value();
            assertEquals(8, summary.events());
            assertEquals(1, summary.fragments());
            assertEquals(1, summary.invalidTimestamps());
            assertEquals(Map.of(Severity.TRACE, 0L, Severity.DEBUG, 2L, Severity.INFO, 2L, Severity.WARN, 1L,
                    Severity.ERROR, 2L, Severity.FATAL, 0L, Severity.UNKNOWN, 1L), summary.levels());
            assertEquals(Map.of("INFO", 2L, "ERROR", 2L, "WARNING", 1L, "CUSTOM", 1L, "DEBUG", 2L),
                    summary.rawLevels());

            // CQ-03: the other exceptions of the selected events are part of their statistics.
            Selection errorsOrWarningsWithB = all.levels(Severity.ERROR, Severity.WARN).type(B);
            assertEquals(List.of(2L, 3L), ordinals(index, errorsOrWarningsWithB, Order.SOURCE_ASC, 1));
            ExceptionStats selected = index.exceptionStats(errorsOrWarningsWithB, false).value();
            assertEquals(2, selected.selectedEvents());
            assertEquals(List.of(new TypeCount(A, 2, 2), new TypeCount(B, 2, 3)), selected.types());

            // CQ-04
            assertEquals(List.of(2L, 3L, 5L), ordinals(index, all.type(B), Order.SOURCE_ASC, 2));
            assertEquals(List.of(2L, 3L), ordinals(index, all.type(B, Relation.CAUSED_BY), Order.SOURCE_ASC, 2));
            assertEquals(List.of(3L), ordinals(index, all.type(B, Relation.SUPPRESSED), Order.SOURCE_ASC, 2));

            // CQ-05
            ExceptionStats stats = index.exceptionStats(all, false).value();
            assertEquals(3, stats.eventsWithException());
            assertEquals(6, stats.occurrences());
            assertEquals(List.of(new TypeCount(B, 3, 4), new TypeCount(A, 2, 2)), stats.types());
            assertEquals(Map.of(Relation.PRIMARY, 3L, Relation.CAUSED_BY, 2L, Relation.SUPPRESSED, 1L),
                    stats.relations());

            // CQ-06
            assertEquals(List.of(3L), ordinals(index, all.rawLevels("WARNING"), Order.SOURCE_ASC, 5));
            assertEquals(List.of(3L), ordinals(index, all.levels(Severity.WARN), Order.SOURCE_ASC, 5));
            assertEquals(List.of(), ordinals(index, all.rawLevels("WARN"), Order.SOURCE_ASC, 5));

            // CQ-08
            Selection tenToEleven = all.localTime(T10, T11);
            assertEquals(List.of(2L, 3L, 7L, 8L), ordinals(index, tenToEleven, Order.SOURCE_ASC, 3));
            assertEquals(new Count(4, 1), index.count(tenToEleven, false).value());

            // CQ-09 and CQ-15
            for (int size : new int[] {1, 3, 8, 200}) {
                assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L), ordinals(index, all, Order.SOURCE_ASC, size));
                assertEquals(List.of(8L, 7L, 6L, 5L, 4L, 3L, 2L, 1L), ordinals(index, all, Order.SOURCE_DESC, size));
                assertEquals(List.of(1L, 5L, 2L, 3L, 7L, 8L, 4L, 6L),
                        ordinals(index, all, Order.LOCAL_TIME_ASC, size));
                assertEquals(List.of(4L, 2L, 3L, 7L, 8L, 1L, 5L, 6L),
                        ordinals(index, all, Order.LOCAL_TIME_DESC, size));
            }
            assertEquals(List.of(new FragmentRow(0, 20, 1, 1, FragmentReason.UNASSIGNED_PREFIX)), fragments(index));
        }
    }

    private static List<FragmentRow> fragments(SqliteIndex index) {
        try (Statement statement = index.reader().createStatement();
             var rows = statement.executeQuery("SELECT * FROM fragment ORDER BY start_byte")) {
            List<FragmentRow> found = new ArrayList<>();
            while (rows.next()) {
                found.add(new FragmentRow(rows.getLong(1), rows.getLong(2), rows.getLong(3), rows.getLong(4),
                        FragmentReason.of(rows.getInt(5))));
            }
            return found;
        } catch (SQLException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void distinguishesNoMatchFromRequestsItCannotEvaluate() throws IOException {
        try (AnalysisSession session = fixture("qf01-queries", IndexSettings.defaults())) {
            SqliteIndex index = session.index();
            Selection all = Selection.ALL;
            var noMatch = index.page(all.levels(Severity.FATAL), Order.SOURCE_ASC, 10, 0, false);
            assertNull(noMatch.failure());
            assertEquals(List.of(), noMatch.value());
            assertEquals(Status.COMPLETE_FOR_READ_REVISION, noMatch.coverage());

            assertEquals(Code.UNSUPPORTED_FIELD, index.count(all.correlationId("x"), false).failure());
            assertEquals(Code.INVALID_ARGUMENT, index.count(all.levels(new Severity[0]), false).failure());
            assertEquals(Code.INVALID_ARGUMENT, index.count(all.localTime(T11, T10), false).failure());
            assertEquals(Code.INVALID_ARGUMENT, index.count(all.localTime(null, null), false).failure());
            assertEquals(Code.INVALID_ARGUMENT, index.page(all, Order.SOURCE_ASC, 0, 0, false).failure());
            assertEquals(Code.LIMIT_EXCEEDED, index.page(all, Order.SOURCE_ASC, 201, 0, false).failure());
            assertNull(index.event(0));
            assertNull(index.event(9));
            assertNotNull(index.event(8));
            // A value is always bound, never read as SQL.
            assertEquals(0, index.count(all.rawLevels("INFO' OR '1'='1"), false).value().matched());
        }
    }

    // ---------------------------------------------------------------- SQLite against the reference

    private static List<Selection> selections() {
        List<Selection> selections = new ArrayList<>();
        long from = CorpusGenerator.TIME_ORIGIN + 5_000;
        for (Selection time : List.of(Selection.ALL, Selection.ALL.localTime(from, from + 20_000),
                Selection.ALL.localTime(null, from), Selection.ALL.localTime(from, null))) {
            for (Selection base : List.of(time, time.ordinals(100L, 900L), time.ordinals(null, 50L))) {
                selections.add(base);
                selections.add(base.levels(Severity.ERROR));
                selections.add(base.levels(Severity.ERROR, Severity.WARN, Severity.UNKNOWN));
                selections.add(base.rawLevels("SEVERE", "WARNING"));
                selections.add(base.levels(Severity.INFO).rawLevels("SEVERE"));
                selections.add(base.type(CorpusGenerator.PROBE_TYPE));
                selections.add(base.type(CorpusGenerator.PROBE_TYPE, Relation.CAUSED_BY, Relation.SUPPRESSED));
                selections.add(base.type("example.Absent"));
                selections.add(base.type(null));
                selections.add(base.levels(Severity.ERROR, Severity.WARN).type("java.io.IOException"));
            }
        }
        selections.add(new Selection(null, null, List.of(
                new Selection.ExceptionSelector("java.io.IOException", Set.of(Relation.PRIMARY)),
                new Selection.ExceptionSelector(CorpusGenerator.PROBE_TYPE, null)), null, null, null));
        return selections;
    }

    @ParameterizedTest
    @EnumSource(value = CorpusGenerator.Variant.class, names = {"STACKS", "TEMPORAL", "PHYSICAL"})
    void agreesWithTheReferenceBuiltFromGeneratorMetadata(CorpusGenerator.Variant variant) throws IOException {
        Path source = directory.resolve("corpus.fixture");
        ReferenceIndex reference = new ReferenceIndex();
        CorpusGenerator.generate(source, variant, 11, 250_000, reference);
        int evaluated = 0;
        try (AnalysisSession session = analyze(source, IndexSettings.defaults().withRows(500, 64))) {
            SqliteIndex index = session.index();
            assertEquals(reference.summary(false), index.summary(false));
            for (Selection selection : selections()) {
                assertEquals(reference.count(selection, false), index.count(selection, false), selection::toString);
                assertEquals(reference.exceptionStats(selection, false), index.exceptionStats(selection, false),
                        selection::toString);
                for (Order order : Order.values()) {
                    for (long offset : new long[] {0, 37, 100_000}) {
                        assertEquals(reference.page(selection, order, 37, offset, false),
                                index.page(selection, order, 37, offset, false), () -> order + " " + selection);
                        evaluated++;
                    }
                }
            }
            for (EventRow event : reference.events()) {
                assertEquals(event, index.event(event.ordinal()));
                assertEquals(reference.occurrences(event.ordinal(), 100), index.occurrences(event.ordinal(), 100));
            }
            assertEquals(reference.fragments(), fragments(index));
            for (Order order : Order.values()) {
                List<Long> traversed = ordinals(index, Selection.ALL, order, 200);
                assertEquals(ordinals(reference, Selection.ALL, order, 200), traversed);
                assertEquals(reference.events().size(), Set.copyOf(traversed).size(), "no duplicates or omissions");
            }
        }
        assertEquals(selections().size() * 12, evaluated);
    }

    // ---------------------------------------------------------------- bounded type breakdown

    /**
     * Writes one event for each type, then one without exceptions and two with special cases: a type repeated in
     * one event, and a cause without an interpretable type. Names grow with the index, except the first two,
     * which a locale would order the other way round.
     */
    private Path typesFixture(int types) throws IOException {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < types; i++) {
            String name = i == 0 ? "example.alpha" : i == 1 ? "example.Zeta" : "example.type.T%05d".formatted(i);
            text.append("2026-01-15 10:00:00,000 ").append(i % 2 == 0 ? "ERROR" : "INFO ")
                    .append(" [example.App] (worker) failed\n").append(name).append(": synthetic\n\tat example.App.run(App.java:1)\n");
        }
        String last = "example.type.T%05d".formatted(types - 1);
        text.append("2026-01-15 10:00:01,000 INFO  [example.App] (worker) no exception\n")
                .append("2026-01-15 10:00:02,000 INFO  [example.App] (worker) repeated\n")
                .append(last).append(": synthetic\nCaused by: ").append(last).append(": synthetic\n")
                .append("2026-01-15 10:00:03,000 INFO  [example.App] (worker) unknown\n")
                .append(last).append(": synthetic\nCaused by: not a type name\n");
        return Fixtures.write(directory, "types.fixture", text.toString().getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(ints = {199, 200, 201, 3_000})
    void reportsWhetherTheBreakdownIncludesAllTypes(int types) throws IOException {
        Path source = typesFixture(types);
        ReferenceIndex reference = Fixtures.recognize(Files.readAllBytes(source), 4096);
        try (AnalysisSession session = analyze(source, IndexSettings.defaults())) {
            ExceptionStats stats = session.index().exceptionStats(Selection.ALL, false).value();
            assertEquals(types, stats.identifiedTypes());
            assertEquals(types <= 200, stats.allTypesIncluded());
            assertEquals(Math.min(types, 200), stats.types().size());
            // Totals are exact in both cases, and the unknown type is never listed as a type.
            assertEquals(types + 3, stats.selectedEvents());
            assertEquals(types + 2, stats.eventsWithException());
            assertEquals(types + 4, stats.occurrences());
            assertEquals(new UnknownType(1, 1), stats.unknownType());
            assertEquals(Map.of(Relation.PRIMARY, types + 2L, Relation.CAUSED_BY, 2L), stats.relations());
            // Three events and four occurrences first; then ties by code point, so upper case before lower case.
            assertEquals(new TypeCount("example.type.T%05d".formatted(types - 1), 3, 4), stats.types().get(0));
            assertEquals(new TypeCount("example.Zeta", 1, 1), stats.types().get(1));
            assertEquals(new TypeCount("example.alpha", 1, 1), stats.types().get(2));
            assertEquals(new TypeCount("example.type.T00002", 1, 1), stats.types().get(3));
            long listed = stats.types().stream().mapToLong(TypeCount::occurrences).sum();
            assertEquals(stats.allTypesIncluded(), listed + stats.unknownType().occurrences() == stats.occurrences());

            assertEquals(Status.COMPLETE_FOR_READ_REVISION,
                    session.index().exceptionStats(Selection.ALL, false).coverage());
            for (Selection selection : List.of(Selection.ALL, Selection.ALL.levels(Severity.ERROR),
                    Selection.ALL.levels(Severity.INFO), Selection.ALL.type(null), Selection.ALL.type("example.alpha"),
                    Selection.ALL.ordinals(1L, 51L), Selection.ALL.levels(Severity.FATAL))) {
                assertEquals(reference.exceptionStats(selection, false),
                        session.index().exceptionStats(selection, false), selection::toString);
            }
            assertEquals((types + 1) / 2,
                    session.index().exceptionStats(Selection.ALL.levels(Severity.ERROR), false).value().identifiedTypes());
        }
    }

    @Test
    void aPartialAnalysisDoesNotHideAnIncompleteBreakdown() throws IOException {
        Path source = typesFixture(3_000);
        long size = Files.size(source);
        for (long stop : new long[] {size / 2, size / 50}) {
            try (AnalysisSession session = AnalysisSession.run(source, ByteSource::file, Fixtures.workspace(),
                    options(), IndexSettings.defaults(), true, observed -> {
                        if (observed >= stop) {
                            throw new Checkpoint.Cancelled("test");
                        }
                    })) {
                SqliteIndex index = session.index();
                assertEquals(Code.PARTIAL_ANALYSIS_REQUIRES_ACK, index.exceptionStats(Selection.ALL, false).failure());
                // The reference receives the rows that were stored, and aggregates them on its own.
                ReferenceIndex reference = new ReferenceIndex();
                reference.coverage(Status.CANCELLED);
                long events = index.summary(true).value().events();
                for (long ordinal = 1; ordinal <= events; ordinal++) {
                    index.occurrences(ordinal, 10).forEach(reference::occurrence);
                    reference.event(index.event(ordinal));
                }
                var answer = index.exceptionStats(Selection.ALL, true);
                assertEquals(reference.exceptionStats(Selection.ALL, true), answer);
                assertEquals(Status.CANCELLED, answer.coverage());
                assertEquals(events, answer.value().identifiedTypes());
                assertEquals(stop == size / 50, answer.value().allTypesIncluded());
            }
        }
    }

    @Test
    void secondaryIndexesServeTheIntendedQueries() throws IOException {
        Path source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, CorpusGenerator.Variant.DENSE, 3, 2_000_000, null);
        try (AnalysisSession session = analyze(source, IndexSettings.defaults())) {
            SqliteIndex index = session.index();
            String level = plan(index, SqliteIndex.pageSql(Selection.ALL.levels(Severity.FATAL), Order.SOURCE_ASC, 50, 0));
            assertTrue(level.contains("event_level") && !level.contains("TEMP B-TREE"), level);
            String time = plan(index, SqliteIndex.pageSql(Selection.ALL, Order.LOCAL_TIME_ASC, 50, 0));
            assertTrue(time.contains("event_local_time") && !time.contains("TEMP B-TREE"), time);
            String type = plan(index, SqliteIndex.countSql(Selection.ALL.type(CorpusGenerator.PROBE_TYPE)));
            assertTrue(type.contains("occurrence_type"), type);
        }
        try (AnalysisSession session = analyze(source, IndexSettings.defaults().withSecondary(Secondary.NONE))) {
            String level = plan(session.index(),
                    SqliteIndex.pageSql(Selection.ALL, Order.LOCAL_TIME_ASC, 50, 0));
            assertTrue(level.contains("SCAN") && level.contains("TEMP B-TREE"), level);
        }
    }

    private static String plan(SqliteIndex index, SqliteIndex.Sql sql) throws IOException {
        return String.join(" | ", index.plan(sql));
    }

    // ---------------------------------------------------------------- transactions and resources

    private static EventRow event(long ordinal) {
        return new EventRow(ordinal, ordinal * 10, ordinal * 10 + 10, ordinal, ordinal, Severity.INFO, "INFO", 1L,
                "l", "t", 0);
    }

    private static OccurrenceRow occurrence(long ordinal, int index, Integer parent) {
        return new OccurrenceRow(ordinal, index, A, parent == null ? Relation.PRIMARY : Relation.CAUSED_BY, parent,
                ordinal * 10, ordinal * 10 + 5, ordinal);
    }

    private static String value(SqliteIndex index, String sql) throws SQLException {
        return SqliteDatabase.value(index.writer(), sql);
    }

    @ParameterizedTest
    @EnumSource(Journal.class)
    void commitsAnEventWithItsOccurrencesAndCoverageOrNothing(Journal journal) throws Exception {
        SqliteDatabase.useScratch(Fixtures.workspace().scratchDirectory());
        try (PrivateWorkspace.Session session = Fixtures.workspace().newSession();
             SqliteIndex index = SqliteIndex.create(session.directory(),
                     IndexSettings.defaults().withJournal(journal, Synchronous.FULL).withRows(3, 2), Checkpoint.NONE)) {
            index.occurrence(occurrence(1, 0, null));
            index.occurrence(occurrence(1, 1, 0));
            index.event(event(1));
            assertEquals(1, index.timings().commits);
            index.occurrence(occurrence(2, 0, null));
            index.occurrence(occurrence(2, 1, 0));
            index.occurrence(occurrence(2, 2, 1));
            assertEquals(1, index.timings().commits, "never commits inside an event");
            index.rollback();
            assertEquals("1", value(index, "SELECT COUNT(*) FROM event"));
            assertEquals("2", value(index, "SELECT COUNT(*) FROM occurrence"));
            assertEquals("20/1/2", value(index,
                    "SELECT finalized_bytes || '/' || events || '/' || occurrences FROM coverage"));
            assertNull(value(index, "PRAGMA foreign_key_check"));
            // Coverage continues from the last commit, not from the rows that were rolled back.
            index.occurrence(occurrence(2, 0, null));
            index.occurrence(occurrence(2, 1, 0));
            index.event(event(2));
            assertEquals("30/2/4", value(index,
                    "SELECT finalized_bytes || '/' || events || '/' || occurrences FROM coverage"));
        }
    }

    @Test
    void enforcesForeignKeysOnWriterAndReader() throws Exception {
        SqliteDatabase.useScratch(Fixtures.workspace().scratchDirectory());
        try (PrivateWorkspace.Session session = Fixtures.workspace().newSession();
             SqliteIndex index = SqliteIndex.create(session.directory(), IndexSettings.defaults().withRows(1, 1),
                     Checkpoint.NONE)) {
            assertEquals("1", value(index, "PRAGMA foreign_keys"));
            // An occurrence of event 7 cannot be committed together with event 1.
            index.occurrence(occurrence(7, 0, null));
            assertThrows(IndexException.class, () -> index.event(event(1)));
            index.rollback();
            assertThrows(IndexException.class, () -> index.occurrence(occurrence(1, 1, 0)), "missing parent");
            index.rollback();
        }
        try (AnalysisSession session = fixture("f04-relations", IndexSettings.defaults())) {
            assertEquals("1", SqliteDatabase.value(session.index().reader(), "PRAGMA foreign_keys"));
            assertEquals("ok", SqliteDatabase.value(session.index().reader(), "PRAGMA integrity_check"));
            assertThrows(SQLException.class, () -> {
                try (Statement statement = session.index().reader().createStatement()) {
                    statement.executeUpdate("DELETE FROM event");
                }
            }, "a published snapshot is read-only");
        }
    }

    /** Real SQLITE_FULL from SQLite, provoked with max_page_count: the filesystem is never filled. */
    @ParameterizedTest
    @EnumSource(Journal.class)
    void stopsAtTheDiskBudgetAndDeletesItsFiles(Journal journal) throws IOException {
        Path source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, CorpusGenerator.Variant.DENSE, 5, 3_000_000, null);
        SourceAttributes before = SourceAttributes.capture(source);
        int sessions = Fixtures.workspace().sessions().size();
        IndexException failure = assertThrows(IndexException.class, () -> analyze(source,
                IndexSettings.defaults().withJournal(journal, Synchronous.NORMAL).withRows(5_000, 500)
                        .withBudget(1_000_000)));
        assertEquals(Code.RESOURCE_UNAVAILABLE, failure.code());
        assertEquals(sessions, Fixtures.workspace().sessions().size());
        assertEquals(List.of(), before.differences(SourceAttributes.capture(source),
                SourceAttributes.Policy.WITH_CHANGE_TIME));
    }

    @Test
    void reportsSqliteFullAsAnExhaustedResource() throws Exception {
        SqliteDatabase.useScratch(Fixtures.workspace().scratchDirectory());
        try (PrivateWorkspace.Session session = Fixtures.workspace().newSession();
             SqliteIndex index = SqliteIndex.create(session.directory(),
                     IndexSettings.defaults().withRows(1_000_000, 100).withBudget(100 * 4096), Checkpoint.NONE)) {
            IndexException failure = assertThrows(IndexException.class, () -> {
                for (long ordinal = 1; ordinal < 100_000; ordinal++) {
                    index.event(event(ordinal));
                }
            });
            assertEquals(Code.RESOURCE_UNAVAILABLE, failure.code());
            assertTrue(failure.getMessage().contains("SQLITE_FULL"), failure.getMessage());
            index.rollback();
            assertEquals("0", value(index, "SELECT COUNT(*) FROM event"));
        }
    }

    @ParameterizedTest
    @EnumSource(Journal.class)
    void keepsDatabaseJournalAndScratchFilesPrivate(Journal journal) throws Exception {
        SqliteDatabase.useScratch(Fixtures.workspace().scratchDirectory());
        try (PrivateWorkspace.Session session = Fixtures.workspace().newSession();
             SqliteIndex index = SqliteIndex.create(session.directory(),
                     IndexSettings.defaults().withJournal(journal, Synchronous.NORMAL).withRows(1_000, 1),
                     Checkpoint.NONE)) {
            index.event(event(1));
            List<String> names = new ArrayList<>();
            try (var files = Files.list(session.directory())) {
                for (Path file : files.toList()) {
                    names.add(file.getFileName().toString());
                    assertEquals(PrivateWorkspace.FILE, Files.getPosixFilePermissions(file), file::toString);
                }
            }
            assertTrue(names.contains(journal == Journal.WAL ? "index.sqlite-wal" : "index.sqlite-journal"),
                    names::toString);
            assertEquals(PrivateWorkspace.DIRECTORY, Files.getPosixFilePermissions(session.directory()));
        }
        Path scratch = Fixtures.workspace().scratchDirectory();
        assertEquals(PrivateWorkspace.DIRECTORY, Files.getPosixFilePermissions(scratch));
        try (var files = Files.list(scratch)) {
            assertTrue(files.anyMatch(file -> file.toString().endsWith("sqlitejdbc.so")),
                    "the native library was extracted into the workspace");
        }
    }

    /** SQLite unlinks its sort files at once, so they are observed through this process's descriptors. */
    @Test
    void spillsSortsInsideTheWorkspace() throws Exception {
        Path source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, CorpusGenerator.Variant.DENSE, 9, 4_000_000, null);
        List<String> spilled = new ArrayList<>();
        try (AnalysisSession session = analyze(source, IndexSettings.defaults().withCache(64))) {
            SqliteDatabase.guard(session.index().reader(), observed -> spilled.addAll(temporaryFiles()),
                    session.index().budget());
            try (Statement statement = session.index().reader().createStatement();
                 var rows = statement.executeQuery("SELECT thread, logger, start_byte FROM event"
                         + " ORDER BY thread, logger, start_byte DESC")) {
                assertTrue(rows.next());
                spilled.addAll(temporaryFiles());
            }
        }
        assertTrue(!spilled.isEmpty(), "the query was expected to spill");
        String scratch = Fixtures.workspace().scratchDirectory().toString();
        assertTrue(spilled.stream().allMatch(name -> name.startsWith(scratch)), spilled::toString);
    }

    private static List<String> temporaryFiles() {
        List<String> names = new ArrayList<>();
        try (var descriptors = Files.newDirectoryStream(Path.of("/proc/self/fd"))) {
            for (Path descriptor : descriptors) {
                try {
                    String target = Files.readSymbolicLink(descriptor).toString();
                    if (target.contains("etilqs_")) {
                        names.add(target);
                    }
                } catch (IOException e) {
                    // The descriptor of the listing itself is already closed.
                }
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return names;
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void interruptsALongQueryAndStaysUsable(int allowedCalls) throws IOException {
        Path source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, CorpusGenerator.Variant.DENSE, 5, 3_000_000, null);
        try (AnalysisSession session = analyze(source, IndexSettings.defaults().withSecondary(Secondary.NONE))) {
            SqliteIndex index = session.index();
            int[] calls = {0};
            index.queryCheckpoint(observed -> {
                if (calls[0]++ >= allowedCalls) {
                    throw new Checkpoint.Cancelled("test");
                }
            });
            var cancelled = index.page(Selection.ALL, Order.LOCAL_TIME_DESC, 10, 0, false);
            assertEquals(Code.QUERY_CANCELLED, cancelled.failure());
            assertNull(cancelled.value(), "a cancelled query is not an empty result");
            index.queryCheckpoint(Checkpoint.NONE);
            assertEquals(10, index.page(Selection.ALL, Order.LOCAL_TIME_DESC, 10, 0, false).value().size());
        }
    }
}
