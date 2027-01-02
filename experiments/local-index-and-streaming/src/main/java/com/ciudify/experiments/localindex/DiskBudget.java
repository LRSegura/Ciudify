package com.ciudify.experiments.localindex;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * Disk budget of one analysis: its database, journal, WAL and SHM, plus the temporary files SQLite holds open.
 * The last ones belong to the process, so an analysis needs the process for itself ({@link AnalysisSession}).
 *
 * <p>It is a control by observation, not a quota. Use is measured at every commit, after every schema
 * statement and, inside long statements, at most once per interval. Whatever SQLite writes between two
 * observations is an overshoot this class can stop but not prevent. Use that cannot be measured stops the
 * work too: it is never taken for zero.
 */
final class DiskBudget {
    static final long INTERVAL_NANOS = 20_000_000;

    /**
     * @param scratch       bytes in temporary files, or empty when they cannot be measured
     * @param intervalNanos minimum time between two observations inside a statement
     */
    record Probe(Supplier<OptionalLong> scratch, long intervalNanos) {
    }

    private final Path session;
    private final long maxBytes;
    private final Probe probe;
    private long lastCheck = System.nanoTime();
    private boolean unobserved;
    private IndexException exhausted;
    private long filesPeak;
    private long scratchPeak;
    private long totalPeak;
    private long longestGap;

    DiskBudget(Path session, long maxBytes, Probe probe) {
        this.session = session;
        this.maxBytes = maxBytes;
        this.probe = probe;
    }

    void check() throws IOException {
        long files = filesSize(session);
        OptionalLong scratch = probe.scratch().get();
        lastCheck = System.nanoTime();
        unobserved = false;
        filesPeak = Math.max(filesPeak, files);
        if (scratch.isEmpty()) {
            throw new IndexException(Code.RESOURCE_UNAVAILABLE, "Session disk use cannot be measured");
        }
        scratchPeak = Math.max(scratchPeak, scratch.getAsLong());
        totalPeak = Math.max(totalPeak, files + scratch.getAsLong());
        if (files + scratch.getAsLong() > maxBytes) {
            throw new IndexException(Code.RESOURCE_UNAVAILABLE, "Session disk budget exhausted");
        }
    }

    /** A statement that may write temporary files starts now. */
    void statementStarts() {
        lastCheck = System.nanoTime();
        unobserved = false;
    }

    private void checkStatement() throws IOException {
        longestGap = Math.max(longestGap, System.nanoTime() - lastCheck);
        check();
    }

    /** Called from inside a statement. False asks SQLite to interrupt it; {@link #exhausted} tells why. */
    boolean allows() {
        if (System.nanoTime() - lastCheck < probe.intervalNanos()) {
            unobserved = true;
            return true;
        }
        try {
            checkStatement();
            return true;
        } catch (IndexException e) {
            exhausted = e;
        } catch (IOException e) {
            exhausted = new IndexException(Code.RESOURCE_UNAVAILABLE, "Session disk use cannot be measured");
            exhausted.initCause(e);
        }
        return false;
    }

    /** Observes what a long statement wrote after the last observation, while its cursor is still open. */
    void statementAnswers() throws IOException {
        if (unobserved || System.nanoTime() - lastCheck >= probe.intervalNanos()) {
            checkStatement();
        }
    }

    /** Why the last statement was interrupted, or null when it was not because of the budget. */
    IndexException exhausted() {
        IndexException reason = exhausted;
        exhausted = null;
        return reason;
    }

    long filesPeak() {
        return filesPeak;
    }

    long scratchPeak() {
        return scratchPeak;
    }

    /** Largest sum of files and scratch in one observation; not the sum of both peaks. */
    long totalPeak() {
        return totalPeak;
    }

    /** Longest time inside a statement without an observation, taking them at every opportunity allowed. */
    long longestGapNanos() {
        return longestGap;
    }

    /** Database plus journal, WAL and SHM. */
    static long filesSize(Path directory) throws IOException {
        long total = 0;
        try (var entries = Files.newDirectoryStream(directory, SqliteDatabase.FILE_NAME + "*")) {
            for (Path entry : entries) {
                try {
                    total += Files.size(entry);
                } catch (NoSuchFileException e) {
                    // A rollback journal can disappear between listing and measuring.
                }
            }
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
        return total;
    }

    /**
     * Bytes in the temporary files of SQLite. It unlinks them as soon as they are created, so they are found
     * through the descriptors of this process.
     *
     * @param descriptors /proc/self/fd
     * @return empty when Linux does not show them
     */
    static OptionalLong liveScratch(Path descriptors, Path scratch) {
        long total = 0;
        try (var open = Files.newDirectoryStream(descriptors)) {
            for (Path descriptor : open) {
                try {
                    if (Files.readSymbolicLink(descriptor).toString().startsWith(scratch + "/etilqs_")) {
                        total += Files.size(descriptor);
                    }
                } catch (NoSuchFileException e) {
                    // Closed between listing and reading.
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(total);
    }
}
