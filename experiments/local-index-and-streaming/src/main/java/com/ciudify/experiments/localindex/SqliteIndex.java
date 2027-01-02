package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.FragmentReason;
import com.ciudify.experiments.localindex.Metadata.FragmentRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Experimental metadata index: one private database per session, so rows need no session column. A single
 * writer loads it, publish() freezes it, and only then a read-only connection answers queries.
 */
public final class SqliteIndex implements Metadata.Sink, MetadataQueries, Closeable {
    private static final String EVENT_COLUMNS = "e.ordinal, e.start_byte, e.end_byte, e.start_line, e.end_line,"
            + " e.level, e.raw_level, e.local_ms, e.logger, e.thread, e.quality";
    private static final String[] SCHEMA = {
        """
        CREATE TABLE revision (
          id INTEGER PRIMARY KEY CHECK (id = 1),
          status TEXT NOT NULL, code TEXT, encoding TEXT NOT NULL, bom_bytes INTEGER NOT NULL,
          source_bytes INTEGER NOT NULL, observed_bytes INTEGER NOT NULL, lines INTEGER NOT NULL,
          block_bytes INTEGER NOT NULL, verifiable_bytes INTEGER NOT NULL, sha256 BLOB
        ) STRICT""",
        """
        CREATE TABLE coverage (
          id INTEGER PRIMARY KEY CHECK (id = 1),
          finalized_bytes INTEGER NOT NULL, finalized_lines INTEGER NOT NULL,
          events INTEGER NOT NULL, occurrences INTEGER NOT NULL, fragments INTEGER NOT NULL
        ) STRICT""",
        """
        CREATE TABLE event (
          ordinal INTEGER PRIMARY KEY,
          start_byte INTEGER NOT NULL, end_byte INTEGER NOT NULL,
          start_line INTEGER NOT NULL, end_line INTEGER NOT NULL,
          level INTEGER NOT NULL, raw_level TEXT NOT NULL,
          time_unknown INTEGER NOT NULL, local_ms INTEGER,
          logger TEXT, thread TEXT, quality INTEGER NOT NULL
        ) STRICT""",
        // The owner of an occurrence is written after it, when the event is finalized: the check is
        // deferred to the commit, and a transaction never ends inside an event.
        """
        CREATE TABLE occurrence (
          event_ordinal INTEGER NOT NULL REFERENCES event(ordinal) DEFERRABLE INITIALLY DEFERRED,
          occurrence_index INTEGER NOT NULL,
          type TEXT, relation INTEGER NOT NULL, parent_index INTEGER,
          start_byte INTEGER NOT NULL, end_byte INTEGER NOT NULL, line INTEGER NOT NULL,
          PRIMARY KEY (event_ordinal, occurrence_index),
          FOREIGN KEY (event_ordinal, parent_index) REFERENCES occurrence(event_ordinal, occurrence_index)
        ) STRICT, WITHOUT ROWID""",
        """
        CREATE TABLE fragment (
          start_byte INTEGER PRIMARY KEY, end_byte INTEGER NOT NULL,
          start_line INTEGER NOT NULL, end_line INTEGER NOT NULL, reason INTEGER NOT NULL
        ) STRICT""",
        """
        CREATE TABLE block_digest (
          block INTEGER PRIMARY KEY, start_byte INTEGER NOT NULL, end_byte INTEGER NOT NULL,
          sha256 BLOB NOT NULL, revision_id INTEGER NOT NULL REFERENCES revision(id)
        ) STRICT"""
    };
    /** Every index entry already ends with the rowid, which is the ordinal; repeating it would waste space. */
    private static final String[] COMPOSITE_INDEXES = {
        "CREATE INDEX event_level ON event(level)",
        "CREATE INDEX event_local_time ON event(time_unknown, local_ms)",
        "CREATE INDEX occurrence_type ON occurrence(type, event_ordinal, relation)"
    };

    private final Path directory;
    private final Path file;
    private final IndexSettings settings;
    private final Checkpoint checkpoint;
    private final DiskBudget budget;
    private Connection writer;
    private PreparedStatement insertEvent;
    private PreparedStatement insertOccurrence;
    private PreparedStatement insertFragment;
    private PreparedStatement updateCoverage;
    private int eventBatch;
    private int occurrenceBatch;
    private int fragmentBatch;
    private int transactionRows;
    private long events;
    private long occurrences;
    private long fragments;
    private long finalizedBytes;
    private long finalizedLines;
    private long[] committed = new long[5];
    private final Timings timings = new Timings();
    private Connection reader;
    private RevisionReader.Status coverage;

    /** Accumulated cost of the write path. */
    public static final class Timings {
        long insertNanos;
        long commitNanos;
        long secondaryNanos;
        long publishNanos;
        long commits;
        long finalFileBytes;
        long firstCommitAt;
    }

    private SqliteIndex(Path directory, IndexSettings settings, Checkpoint checkpoint, DiskBudget.Probe probe) {
        this.directory = directory;
        this.file = directory.resolve(SqliteDatabase.FILE_NAME);
        this.settings = settings;
        this.checkpoint = checkpoint;
        this.budget = new DiskBudget(directory, settings.maxSessionBytes(), probe);
    }

    static SqliteIndex create(Path directory, IndexSettings settings, Checkpoint checkpoint) throws IOException {
        return create(directory, settings, checkpoint, SqliteDatabase.probe());
    }

    static SqliteIndex create(Path directory, IndexSettings settings, Checkpoint checkpoint,
                              DiskBudget.Probe probe) throws IOException {
        SqliteIndex index = new SqliteIndex(directory, settings, checkpoint, probe);
        // SQLite would create the file with the process umask; journal, WAL and SHM copy this mode.
        PrivateWorkspace.createPrivateFile(index.file);
        try {
            index.openWriter();
            return index;
        } catch (SQLException e) {
            index.close();
            throw IndexException.of(e);
        }
    }

    private void openWriter() throws SQLException {
        writer = SqliteDatabase.openWriter(file, settings);
        try (Statement statement = writer.createStatement()) {
            for (String ddl : SCHEMA) {
                statement.execute(ddl);
            }
            statement.execute("INSERT INTO coverage VALUES (1, 0, 0, 0, 0, 0)");
        }
        writer.setAutoCommit(false);
        insertEvent = writer.prepareStatement("INSERT INTO event VALUES (?,?,?,?,?,?,?,?,?,?,?,?)");
        insertOccurrence = writer.prepareStatement("INSERT INTO occurrence VALUES (?,?,?,?,?,?,?,?)");
        insertFragment = writer.prepareStatement("INSERT INTO fragment VALUES (?,?,?,?,?)");
        updateCoverage = writer.prepareStatement("UPDATE coverage SET finalized_bytes = ?, finalized_lines = ?,"
                + " events = ?, occurrences = ?, fragments = ? WHERE id = 1");
    }

    public Timings timings() {
        return timings;
    }

    @Override
    public void occurrence(OccurrenceRow row) throws IOException {
        try {
            insertOccurrence.setLong(1, row.eventOrdinal());
            insertOccurrence.setInt(2, row.index());
            insertOccurrence.setString(3, row.type());
            insertOccurrence.setInt(4, row.relation().ordinal());
            if (row.parent() == null) {
                insertOccurrence.setNull(5, Types.INTEGER);
            } else {
                insertOccurrence.setInt(5, row.parent());
            }
            insertOccurrence.setLong(6, row.startByte());
            insertOccurrence.setLong(7, row.endByte());
            insertOccurrence.setLong(8, row.line());
            insertOccurrence.addBatch();
            occurrences++;
            transactionRows++;
            if (++occurrenceBatch >= settings.batchRows()) {
                flush();
            }
        } catch (SQLException e) {
            throw IndexException.of(e);
        }
    }

    @Override
    public void event(EventRow row) throws IOException {
        try {
            insertEvent.setLong(1, row.ordinal());
            insertEvent.setLong(2, row.startByte());
            insertEvent.setLong(3, row.endByte());
            insertEvent.setLong(4, row.startLine());
            insertEvent.setLong(5, row.endLine());
            insertEvent.setInt(6, row.level().ordinal());
            insertEvent.setString(7, row.rawLevel());
            insertEvent.setInt(8, row.localMillis() == null ? 1 : 0);
            if (row.localMillis() == null) {
                insertEvent.setNull(9, Types.INTEGER);
            } else {
                insertEvent.setLong(9, row.localMillis());
            }
            insertEvent.setString(10, row.logger());
            insertEvent.setString(11, row.thread());
            insertEvent.setInt(12, row.quality());
            insertEvent.addBatch();
            events++;
            eventBatch++;
            segmentFinalized(row.endByte(), row.endLine());
        } catch (SQLException e) {
            throw IndexException.of(e);
        }
    }

    @Override
    public void fragment(FragmentRow row) throws IOException {
        try {
            insertFragment.setLong(1, row.startByte());
            insertFragment.setLong(2, row.endByte());
            insertFragment.setLong(3, row.startLine());
            insertFragment.setLong(4, row.endLine());
            insertFragment.setInt(5, row.reason().ordinal());
            insertFragment.addBatch();
            fragments++;
            fragmentBatch++;
            segmentFinalized(row.endByte(), row.endLine());
        } catch (SQLException e) {
            throw IndexException.of(e);
        }
    }

    private void segmentFinalized(long endByte, long endLine) throws SQLException, IOException {
        finalizedBytes = endByte;
        finalizedLines = endLine;
        transactionRows++;
        if (eventBatch >= settings.batchRows() || fragmentBatch >= settings.batchRows()) {
            flush();
        }
        if (transactionRows >= settings.transactionRows()) {
            commit();
        }
    }

    private void flush() throws SQLException {
        long start = System.nanoTime();
        if (eventBatch > 0) {
            insertEvent.executeBatch();
            eventBatch = 0;
        }
        if (occurrenceBatch > 0) {
            insertOccurrence.executeBatch();
            occurrenceBatch = 0;
        }
        if (fragmentBatch > 0) {
            insertFragment.executeBatch();
            fragmentBatch = 0;
        }
        timings.insertNanos += System.nanoTime() - start;
    }

    /** Commits finalized segments together with the coverage that describes them. */
    private void commit() throws SQLException, IOException {
        flush();
        long start = System.nanoTime();
        long[] covered = {finalizedBytes, finalizedLines, events, occurrences, fragments};
        for (int i = 0; i < covered.length; i++) {
            updateCoverage.setLong(i + 1, covered[i]);
        }
        updateCoverage.executeUpdate();
        writer.commit();
        committed = covered;
        long end = System.nanoTime();
        timings.commitNanos += end - start;
        timings.commits++;
        if (timings.firstCommitAt == 0) {
            timings.firstCommitAt = end;
        }
        transactionRows = 0;
        budget.check();
    }

    DiskBudget budget() {
        return budget;
    }

    /** An interrupted statement was stopped by the budget or by a checkpoint; only the first one says so. */
    private IndexException failure(SQLException e, Code interrupted) {
        IndexException exhausted = budget.exhausted();
        if (exhausted == null) {
            return IndexException.of(e, interrupted);
        }
        exhausted.addSuppressed(e);
        return exhausted;
    }

    /**
     * Freezes the index with the outcome of the read. For a partial read, only segments finalized before
     * the stop are present. An occurrence of a segment that was still open has no owner and is removed.
     */
    void publish(RevisionReader.Result revision, Encoding encoding) throws IOException {
        long start = System.nanoTime();
        try {
            flush();
            discardOpenSegment();
            writeRevision(revision, encoding);
            commit();
            writer.setAutoCommit(true);
            long secondary = System.nanoTime();
            SqliteDatabase.guard(writer, checkpoint, budget);
            try (Statement statement = writer.createStatement()) {
                if (settings.secondary() == IndexSettings.Secondary.COMPOSITE) {
                    for (String ddl : COMPOSITE_INDEXES) {
                        budget.statementStarts();
                        statement.execute(ddl);
                        budget.statementAnswers();
                        budget.check();
                    }
                }
                SqliteDatabase.pragma(writer, "analysis_limit", "1000");
                budget.statementStarts();
                statement.execute("ANALYZE");
            }
            timings.secondaryNanos = System.nanoTime() - secondary;
            // Leaves a single file: a snapshot needs neither WAL nor SHM.
            SqliteDatabase.value(writer, "PRAGMA journal_mode = DELETE");
            closeWriter();
            reader = SqliteDatabase.openReader(file, settings.cacheKiB());
            SqliteDatabase.guard(reader, Checkpoint.NONE, budget);
            coverage = revision.status();
            timings.finalFileBytes = DiskBudget.filesSize(directory);
            timings.publishNanos = System.nanoTime() - start;
        } catch (SQLException e) {
            throw failure(e, Code.ANALYSIS_CANCELLED);
        }
    }

    private void discardOpenSegment() throws SQLException {
        try (PreparedStatement statement = writer.prepareStatement(
                "DELETE FROM occurrence WHERE event_ordinal > ?")) {
            statement.setLong(1, events);
            occurrences -= statement.executeUpdate();
        }
    }

    private void writeRevision(RevisionReader.Result revision, Encoding encoding) throws SQLException {
        Hashing.BlockDigests blocks = revision.blocks();
        try (PreparedStatement statement = writer.prepareStatement(
                "INSERT INTO revision VALUES (1,?,?,?,?,?,?,?,?,?,?)")) {
            statement.setString(1, revision.status().name());
            statement.setString(2, revision.code() == null ? null : revision.code().name());
            statement.setString(3, encoding.name());
            statement.setInt(4, revision.bomBytes());
            statement.setLong(5, revision.attributes().size());
            statement.setLong(6, revision.observedBytes());
            statement.setLong(7, revision.lines());
            statement.setInt(8, blocks.blockBytes());
            statement.setLong(9, blocks.coveredBytes());
            statement.setBytes(10, revision.sha256());
            statement.executeUpdate();
        }
        try (PreparedStatement statement = writer.prepareStatement(
                "INSERT INTO block_digest VALUES (?,?,?,?,1)")) {
            for (int block = 0; block < blocks.count(); block++) {
                long from = (long) block * blocks.blockBytes();
                statement.setInt(1, block);
                statement.setLong(2, from);
                statement.setLong(3, Math.min(from + blocks.blockBytes(), blocks.coveredBytes()));
                statement.setBytes(4, blocks.digest(block));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    /** Drops everything since the last commit. */
    void rollback() throws IOException {
        try {
            insertEvent.clearBatch();
            insertOccurrence.clearBatch();
            insertFragment.clearBatch();
            eventBatch = 0;
            occurrenceBatch = 0;
            fragmentBatch = 0;
            transactionRows = 0;
            rollback(writer);
            finalizedBytes = committed[0];
            finalizedLines = committed[1];
            events = committed[2];
            occurrences = committed[3];
            fragments = committed[4];
        } catch (SQLException e) {
            throw IndexException.of(e);
        }
    }

    /**
     * SQLite itself ends the transaction on errors such as SQLITE_FULL or SQLITE_IOERR. A second ROLLBACK
     * then fails, and that failure must not hide the original one.
     */
    private static void rollback(Connection connection) throws SQLException {
        try {
            connection.rollback();
        } catch (SQLException e) {
            if (!e.getMessage().contains("no transaction is active")) {
                throw e;
            }
        }
    }

    Connection writer() {
        return writer;
    }

    Connection reader() {
        if (reader == null) {
            throw new IllegalStateException("The index has not been published");
        }
        return reader;
    }

    /** Stops later queries cooperatively; they answer QUERY_CANCELLED. */
    void queryCheckpoint(Checkpoint queries) throws IOException {
        try {
            SqliteDatabase.guard(reader(), queries, budget);
        } catch (SQLException e) {
            throw IndexException.of(e);
        }
    }

    private void closeWriter() throws SQLException {
        if (writer != null) {
            Connection closing = writer;
            writer = null;
            try (closing; PreparedStatement a = insertEvent; PreparedStatement b = insertOccurrence;
                 PreparedStatement c = insertFragment; PreparedStatement d = updateCoverage) {
                if (!closing.getAutoCommit()) {
                    rollback(closing);
                }
            }
        }
    }

    @Override
    public void close() throws IOException {
        try (Connection closing = reader) {
            closeWriter();
        } catch (SQLException e) {
            throw IndexException.of(e);
        } finally {
            reader = null;
        }
    }

    // ---------------------------------------------------------------- queries

    /** SQL text with its bound values; values are never concatenated into the text. */
    record Sql(String text, List<Object> parameters) {
    }

    @FunctionalInterface
    private interface Query<T> {
        T run() throws SQLException, IOException;
    }

    private <T> Answer<T> answer(Code problem, Query<T> query) {
        if (problem != null) {
            return Answer.failed(problem, coverage);
        }
        try {
            return new Answer<>(query.run(), null, coverage);
        } catch (SQLException e) {
            return Answer.failed(failure(e, Code.QUERY_CANCELLED).code(), coverage);
        } catch (IndexException e) {
            return Answer.failed(e.code(), coverage);
        } catch (IOException e) {
            return Answer.failed(Code.RESOURCE_UNAVAILABLE, coverage);
        }
    }

    @FunctionalInterface
    private interface Row {
        void accept(ResultSet row) throws SQLException;
    }

    /** Runs a query whose sort files, if any, are still open when the budget looks at them. */
    private void each(Sql sql, Row consumer) throws SQLException, IOException {
        try (PreparedStatement statement = reader().prepareStatement(sql.text())) {
            SqliteDatabase.bind(statement, sql.parameters());
            budget.statementStarts();
            try (ResultSet rows = statement.executeQuery()) {
                budget.statementAnswers();
                while (rows.next()) {
                    consumer.accept(rows);
                }
            }
        }
    }

    private long number(Sql sql) throws SQLException, IOException {
        long[] value = {0};
        each(sql, row -> value[0] = row.getLong(1));
        return value[0];
    }

    private static Sql plain(String text) {
        return new Sql(text, List.of());
    }

    private static String placeholders(int count) {
        return String.join(",", Collections.nCopies(count, "?"));
    }

    private static void range(Selection.Range range, String column, List<String> terms, List<Object> parameters) {
        if (range == null) {
            return;
        }
        if (range.from() != null) {
            terms.add(column + " >= ?");
            parameters.add(range.from());
        }
        if (range.to() != null) {
            terms.add(column + " < ?");
            parameters.add(range.to());
        }
    }

    private static Sql where(Selection selection) {
        List<String> terms = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        if (selection.levels() != null) {
            terms.add("e.level IN (" + placeholders(selection.levels().size()) + ")");
            selection.levels().stream().sorted().forEach(level -> parameters.add(level.ordinal()));
        }
        if (selection.rawLevels() != null) {
            terms.add("e.raw_level IN (" + placeholders(selection.rawLevels().size()) + ")");
            selection.rawLevels().stream().sorted().forEach(parameters::add);
        }
        if (selection.localTime() != null) {
            terms.add("e.time_unknown = 0");
            range(selection.localTime(), "e.local_ms", terms, parameters);
        }
        range(selection.ordinals(), "e.ordinal", terms, parameters);
        if (selection.exceptions() != null) {
            List<String> selectors = new ArrayList<>();
            for (Selection.ExceptionSelector selector : selection.exceptions()) {
                StringBuilder term = new StringBuilder(selector.type() == null ? "o.type IS NULL" : "o.type = ?");
                if (selector.type() != null) {
                    parameters.add(selector.type());
                }
                if (selector.relations() != null) {
                    term.append(" AND o.relation IN (").append(placeholders(selector.relations().size())).append(')');
                    selector.relations().stream().sorted().forEach(relation -> parameters.add(relation.ordinal()));
                }
                selectors.add("(" + term + ")");
            }
            // A set of ordinals, not a join: an event with several matches is still one event.
            terms.add("e.ordinal IN (SELECT o.event_ordinal FROM occurrence o WHERE "
                    + String.join(" OR ", selectors) + ")");
        }
        return new Sql(terms.isEmpty() ? "" : " WHERE " + String.join(" AND ", terms), parameters);
    }

    static Sql countSql(Selection selection) {
        Sql where = where(selection);
        return new Sql("SELECT COUNT(*) FROM event e" + where.text(), where.parameters());
    }

    static Sql pageSql(Selection selection, Selection.Order order, int size, long offset) {
        Sql where = where(selection);
        String by = switch (order) {
            case SOURCE_ASC -> "e.ordinal";
            case SOURCE_DESC -> "e.ordinal DESC";
            case LOCAL_TIME_ASC -> "e.time_unknown, e.local_ms, e.ordinal";
            case LOCAL_TIME_DESC -> "e.time_unknown, e.local_ms DESC, e.ordinal";
        };
        List<Object> parameters = new ArrayList<>(where.parameters());
        parameters.add(size);
        parameters.add(offset);
        return new Sql("SELECT " + EVENT_COLUMNS + " FROM event e" + where.text()
                + " ORDER BY " + by + " LIMIT ? OFFSET ?", parameters);
    }

    /** @param condition additional condition over the occurrence, or null */
    private static Sql occurrencesOf(Selection selection, String select, String condition, String suffix) {
        Sql where = where(selection);
        List<String> terms = new ArrayList<>();
        if (!where.text().isEmpty()) {
            terms.add("o.event_ordinal IN (SELECT e.ordinal FROM event e" + where.text() + ")");
        }
        if (condition != null) {
            terms.add(condition);
        }
        return new Sql(select + " FROM occurrence o" + (terms.isEmpty() ? "" : " WHERE " + String.join(" AND ", terms))
                + suffix, where.parameters());
    }

    /** The default collation of SQLite compares UTF-8 bytes, which is code point order. */
    static Sql typesSql(Selection selection) {
        return occurrencesOf(selection, "SELECT o.type, COUNT(DISTINCT o.event_ordinal) AS events, COUNT(*)",
                "o.type IS NOT NULL", " GROUP BY o.type ORDER BY events DESC, o.type LIMIT " + MAX_TYPES);
    }

    /** Number of identified types, and the bucket of occurrences without one. */
    static Sql typeTotalsSql(Selection selection) {
        return occurrencesOf(selection, "SELECT COUNT(DISTINCT o.type),"
                + " COUNT(DISTINCT CASE WHEN o.type IS NULL THEN o.event_ordinal END),"
                + " COUNT(*) - COUNT(o.type)", null, "");
    }

    /** Output of EXPLAIN QUERY PLAN, one line per step. */
    List<String> plan(Sql sql) throws IOException {
        try (PreparedStatement statement = reader().prepareStatement("EXPLAIN QUERY PLAN " + sql.text())) {
            SqliteDatabase.bind(statement, sql.parameters());
            List<String> steps = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    steps.add(rows.getString("detail"));
                }
            }
            return steps;
        } catch (SQLException e) {
            throw IndexException.of(e);
        }
    }

    @Override
    public Answer<Summary> summary(boolean allowPartial) {
        return answer(MetadataQueries.precondition(Selection.ALL, coverage, allowPartial), () -> {
            Map<Severity, Long> levels = new EnumMap<>(Severity.class);
            for (Severity severity : Severity.values()) {
                levels.put(severity, 0L);
            }
            Map<String, Long> raw = new TreeMap<>();
            each(plain("SELECT level, COUNT(*) FROM event GROUP BY level"),
                    row -> levels.put(Severity.of(row.getInt(1)), row.getLong(2)));
            each(plain("SELECT raw_level, COUNT(*) FROM event GROUP BY raw_level"),
                    row -> raw.put(row.getString(1), row.getLong(2)));
            return new Summary(levels.values().stream().mapToLong(Long::longValue).sum(), levels, raw,
                    number(plain("SELECT COUNT(*) FROM event WHERE time_unknown = 1")),
                    number(plain("SELECT COUNT(*) FROM fragment")));
        });
    }

    @Override
    public Answer<Count> count(Selection selection, boolean allowPartial) {
        return answer(MetadataQueries.precondition(selection, coverage, allowPartial), () -> {
            long matched = number(countSql(selection));
            long withoutTime = 0;
            if (selection.localTime() != null) {
                Sql rest = countSql(selection.withoutTime());
                withoutTime = number(new Sql(rest.text()
                        + (rest.text().contains(" WHERE ") ? " AND" : " WHERE") + " e.time_unknown = 1",
                        rest.parameters()));
            }
            return new Count(matched, withoutTime);
        });
    }

    @Override
    public Answer<ExceptionStats> exceptionStats(Selection selection, boolean allowPartial) {
        return answer(MetadataQueries.precondition(selection, coverage, allowPartial), () -> {
            long selected = number(countSql(selection));
            long withException = number(occurrencesOf(selection, "SELECT COUNT(DISTINCT o.event_ordinal)", null,
                    ""));
            Map<Relation, Long> relations = new EnumMap<>(Relation.class);
            each(occurrencesOf(selection, "SELECT o.relation, COUNT(*)", null, " GROUP BY o.relation"),
                    row -> relations.put(Relation.of(row.getInt(1)), row.getLong(2)));
            long[] totals = new long[3];
            each(typeTotalsSql(selection), row -> {
                for (int i = 0; i < totals.length; i++) {
                    totals[i] = row.getLong(i + 1);
                }
            });
            List<TypeCount> types = new ArrayList<>();
            each(typesSql(selection),
                    row -> types.add(new TypeCount(row.getString(1), row.getLong(2), row.getLong(3))));
            return new ExceptionStats(selected, withException,
                    relations.values().stream().mapToLong(Long::longValue).sum(), relations,
                    new UnknownType(totals[1], totals[2]), totals[0], types);
        });
    }

    @Override
    public Answer<List<EventRow>> page(Selection selection, Selection.Order order, int size, long offset,
                                       boolean allowPartial) {
        Code problem = MetadataQueries.precondition(selection, coverage, allowPartial);
        problem = problem == null ? MetadataQueries.pageProblem(size, offset) : problem;
        return answer(problem, () -> events(pageSql(selection, order, size, offset)));
    }

    @Override
    public EventRow event(long ordinal) {
        try {
            List<EventRow> found = events(new Sql("SELECT " + EVENT_COLUMNS + " FROM event e WHERE e.ordinal = ?",
                    List.of(ordinal)));
            return found.isEmpty() ? null : found.getFirst();
        } catch (SQLException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<EventRow> events(Sql sql) throws SQLException, IOException {
        List<EventRow> page = new ArrayList<>();
        each(sql, row -> page.add(eventRow(row)));
        return page;
    }

    private static EventRow eventRow(ResultSet rows) throws SQLException {
        long localMillis = rows.getLong(8);
        Long local = rows.wasNull() ? null : localMillis;
        return new EventRow(rows.getLong(1), rows.getLong(2), rows.getLong(3), rows.getLong(4), rows.getLong(5),
                Severity.of(rows.getInt(6)), rows.getString(7), local, rows.getString(9), rows.getString(10),
                rows.getInt(11));
    }

    private static OccurrenceRow occurrenceRow(ResultSet rows) throws SQLException {
        int parentIndex = rows.getInt(5);
        Integer parent = rows.wasNull() ? null : parentIndex;
        return new OccurrenceRow(rows.getLong(1), rows.getInt(2), rows.getString(3),
                Relation.of(rows.getInt(4)), parent, rows.getLong(6), rows.getLong(7), rows.getLong(8));
    }

    @Override
    public List<OccurrenceRow> occurrences(long ordinal, int limit) {
        try (PreparedStatement statement = reader().prepareStatement(
                "SELECT * FROM occurrence WHERE event_ordinal = ? ORDER BY occurrence_index LIMIT ?")) {
            statement.setLong(1, ordinal);
            statement.setInt(2, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<OccurrenceRow> found = new ArrayList<>();
                while (rows.next()) {
                    found.add(occurrenceRow(rows));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Streams every stored row through the same digest the generator computed for the rows it expected. */
    MetadataDigest.Result contentDigest() throws IOException {
        MetadataDigest digest = new MetadataDigest();
        try (Statement statement = reader().createStatement()) {
            try (ResultSet rows = statement.executeQuery(
                    "SELECT " + EVENT_COLUMNS + " FROM event e ORDER BY e.ordinal")) {
                while (rows.next()) {
                    digest.event(eventRow(rows));
                }
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT * FROM occurrence ORDER BY event_ordinal, occurrence_index")) {
                while (rows.next()) {
                    digest.occurrence(occurrenceRow(rows));
                }
            }
            try (ResultSet rows = statement.executeQuery("SELECT * FROM fragment ORDER BY start_byte")) {
                while (rows.next()) {
                    digest.fragment(new FragmentRow(rows.getLong(1), rows.getLong(2), rows.getLong(3),
                            rows.getLong(4), FragmentReason.of(rows.getInt(5))));
                }
            }
        } catch (SQLException e) {
            throw failure(e, Code.QUERY_CANCELLED);
        }
        return digest.finish();
    }
}
