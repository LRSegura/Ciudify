package com.ciudify.experiments.localindex;

import org.sqlite.ProgressHandler;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** Connections to one private database file, with every setting read back after it is applied. */
final class SqliteDatabase {
    static final String FILE_NAME = "index.sqlite";
    private static final int PAGE_BYTES = 4096;
    private static final int PROGRESS_OPCODES = 20_000;
    private static Path scratch;

    private SqliteDatabase() {
    }

    /**
     * Chooses where the driver extracts its native library and where SQLite spills large sorts. Without
     * this, both leave the private workspace: java.io.tmpdir and /var/tmp. The driver and SQLite keep one
     * value per process, so a second directory is refused instead of being silently ignored.
     */
    static synchronized void useScratch(Path directory) throws IOException {
        PrivateWorkspace.requireMode(directory, PrivateWorkspace.DIRECTORY);
        if (scratch != null && !scratch.equals(directory)) {
            throw new IOException("SQLite scratch directory is already fixed for this process");
        }
        scratch = directory;
        System.setProperty("org.sqlite.tmpdir", directory.toString());
    }

    /** Real temporary files of this process. */
    static synchronized DiskBudget.Probe probe() {
        Path directory = scratch;
        return new DiskBudget.Probe(() -> DiskBudget.liveScratch(Path.of("/proc/self/fd"), directory),
                DiskBudget.INTERVAL_NANOS);
    }

    static Connection openWriter(Path file, IndexSettings settings) throws SQLException {
        Connection connection = connect(file, false, settings.cacheKiB());
        try {
            pragma(connection, "page_size", Integer.toString(PAGE_BYTES));
            require(connection, "journal_mode", settings.journal().name(), settings.journal().name().toLowerCase());
            require(connection, "synchronous", settings.synchronous().name(),
                    settings.synchronous() == IndexSettings.Synchronous.FULL ? "2" : "1");
            pragma(connection, "max_page_count", Long.toString(settings.maxSessionBytes() / PAGE_BYTES));
            return connection;
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
    }

    static Connection openReader(Path file, int cacheKiB) throws SQLException {
        return connect(file, true, cacheKiB);
    }

    private static Connection connect(Path file, boolean readOnly, int cacheKiB) throws SQLException {
        Path directory;
        synchronized (SqliteDatabase.class) {
            if (scratch == null) {
                throw new SQLException("useScratch must be called before the first connection");
            }
            directory = scratch;
        }
        if (file.toString().contains("?")) {
            // The driver would read the rest of the path as settings and open another file.
            throw new SQLException("The workspace path cannot contain '?'");
        }
        org.sqlite.SQLiteConfig config = new org.sqlite.SQLiteConfig();
        config.setReadOnly(readOnly);
        Connection connection = config.createConnection("jdbc:sqlite:" + file);
        try {
            // The driver leaves enforcement off: it is a per-connection setting of SQLite.
            require(connection, "foreign_keys", "ON", "1");
            require(connection, "cache_size", Integer.toString(-cacheKiB), Integer.toString(-cacheKiB));
            // PRAGMA arguments cannot be bound; this path is ours, and quotes are escaped anyway.
            require(connection, "temp_store_directory", "'" + directory.toString().replace("'", "''") + "'",
                    directory.toString());
            return connection;
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
    }

    private static void require(Connection connection, String name, String value, String expected)
            throws SQLException {
        pragma(connection, name, value);
        String actual = value(connection, "PRAGMA " + name);
        if (!expected.equals(actual)) {
            throw new SQLException("PRAGMA " + name + " was not applied");
        }
    }

    static void pragma(Connection connection, String name, String value) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA " + name + " = " + value);
        }
    }

    static String value(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    /** Interrupts long statements from inside SQLite, without another thread, for a checkpoint or the budget. */
    static void guard(Connection connection, Checkpoint checkpoint, DiskBudget budget) throws SQLException {
        ProgressHandler.setHandler(connection, PROGRESS_OPCODES, new ProgressHandler() {
            @Override
            protected int progress() {
                try {
                    checkpoint.reached(0);
                    return budget.allows() ? 0 : 1;
                } catch (Checkpoint.Cancelled e) {
                    return 1;
                }
            }
        });
    }

    static void bind(PreparedStatement statement, List<Object> parameters) throws SQLException {
        for (int i = 0; i < parameters.size(); i++) {
            statement.setObject(i + 1, parameters.get(i));
        }
    }
}
