package com.ciudify.experiments.localindex;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Semaphore;

/**
 * One read of one source into one private index. Single-threaded: reading, recognition and writing. A process
 * has one session at a time, because the temporary files of SQLite can only be attributed to the process.
 */
public final class AnalysisSession implements Closeable {
    private static final Semaphore PROCESS = new Semaphore(1);

    private final PrivateWorkspace.Session session;
    private final SqliteIndex index;
    private final RevisionReader.Result revision;
    private boolean closed;

    private AnalysisSession(PrivateWorkspace.Session session, SqliteIndex index, RevisionReader.Result revision) {
        this.session = session;
        this.index = index;
        this.revision = revision;
        // Without an index, everything has already been released.
        this.closed = index == null;
    }

    static AnalysisSession run(Path source, ByteSource.Opener opener, PrivateWorkspace workspace,
                               RevisionReader.Options options, IndexSettings settings, boolean keepPartial,
                               Checkpoint checkpoint) throws IOException {
        SqliteDatabase.useScratch(workspace.scratchDirectory());
        return run(source, opener, workspace, options, settings, keepPartial, checkpoint, SqliteDatabase.probe());
    }

    /**
     * @param keepPartial publish the finalized segments of a cancelled or partial read
     * @return the session; without a usable snapshot its index is null and its files are already deleted
     */
    static AnalysisSession run(Path source, ByteSource.Opener opener, PrivateWorkspace workspace,
                               RevisionReader.Options options, IndexSettings settings, boolean keepPartial,
                               Checkpoint checkpoint, DiskBudget.Probe probe) throws IOException {
        SqliteDatabase.useScratch(workspace.scratchDirectory());
        if (!PROCESS.tryAcquire()) {
            throw new IllegalStateException("This process already has an analysis session");
        }
        AnalysisSession result = null;
        try {
            result = analyze(source, opener, workspace, options, settings, keepPartial, checkpoint, probe);
            return result;
        } finally {
            if (result == null || result.closed) {
                PROCESS.release();
            }
        }
    }

    private static AnalysisSession analyze(Path source, ByteSource.Opener opener, PrivateWorkspace workspace,
                                           RevisionReader.Options options, IndexSettings settings,
                                           boolean keepPartial, Checkpoint checkpoint, DiskBudget.Probe probe)
            throws IOException {
        PrivateWorkspace.Session session = workspace.newSession();
        SqliteIndex index = null;
        try {
            index = SqliteIndex.create(session.directory(), settings, checkpoint, probe);
            SyntheticRecognizer recognizer = new SyntheticRecognizer(index, options.encoding());
            RevisionReader.Result revision = RevisionReader.read(source, opener, options, recognizer, checkpoint);
            if (revision.complete()) {
                recognizer.endOfRevision();
            }
            if (revision.complete() || keepPartial && revision.status() != RevisionReader.Status.FAILED) {
                index.publish(revision, options.encoding());
                return new AnalysisSession(session, index, revision);
            }
            release(session, index);
            return new AnalysisSession(session, null, revision);
        } catch (IOException | RuntimeException | Error e) {
            // Nothing of an unpublished index can be queried. A cleanup problem does not hide the cause.
            try {
                release(session, index);
            } catch (IOException | RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private static void release(PrivateWorkspace.Session session, SqliteIndex index) throws IOException {
        try (session) {
            if (index != null) {
                index.close();
            }
        }
    }

    /** Null when the read left nothing that can be queried. */
    public SqliteIndex index() {
        return index;
    }

    public RevisionReader.Result revision() {
        return revision;
    }

    public Path directory() {
        return session.directory();
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            try {
                release(session, index);
            } finally {
                PROCESS.release();
            }
        }
    }
}
