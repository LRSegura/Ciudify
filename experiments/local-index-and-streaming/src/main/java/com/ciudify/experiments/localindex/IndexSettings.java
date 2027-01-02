package com.ciudify.experiments.localindex;

/**
 * SQLite settings compared by the experiment; none is a production default. synchronous=OFF and
 * journal_mode=OFF/MEMORY are deliberately not offered.
 *
 * @param cacheKiB         page cache of each connection
 * @param transactionRows  rows after which the next finalized segment commits
 * @param batchRows        rows buffered by JDBC before they are sent to SQLite
 * @param maxSessionBytes  {@link DiskBudget} for the database, its journal or WAL, and SQLite's temporary files
 */
public record IndexSettings(Journal journal, Synchronous synchronous, int cacheKiB, int transactionRows,
                            int batchRows, Secondary secondary, long maxSessionBytes) {
    public IndexSettings {
        if (cacheKiB <= 0 || transactionRows <= 0 || batchRows <= 0 || maxSessionBytes <= 0) {
            throw new IllegalArgumentException("Index settings must be positive");
        }
    }

    public enum Journal {
        DELETE, TRUNCATE, WAL
    }

    public enum Synchronous {
        NORMAL, FULL
    }

    public enum Secondary {
        /** Primary keys only. */
        NONE,
        /** severity+ordinal, local time+ordinal and exception type+event, built after the load. */
        COMPOSITE
    }

    public static IndexSettings defaults() {
        return new IndexSettings(Journal.WAL, Synchronous.NORMAL, 32 * 1024, 50_000, 1_000, Secondary.COMPOSITE,
                8_000_000_000L);
    }

    public IndexSettings withSecondary(Secondary other) {
        return new IndexSettings(journal, synchronous, cacheKiB, transactionRows, batchRows, other, maxSessionBytes);
    }

    public IndexSettings withJournal(Journal otherJournal, Synchronous otherSynchronous) {
        return new IndexSettings(otherJournal, otherSynchronous, cacheKiB, transactionRows, batchRows, secondary,
                maxSessionBytes);
    }

    public IndexSettings withCache(int kiB) {
        return new IndexSettings(journal, synchronous, kiB, transactionRows, batchRows, secondary, maxSessionBytes);
    }

    public IndexSettings withRows(int transaction, int batch) {
        return new IndexSettings(journal, synchronous, cacheKiB, transaction, batch, secondary, maxSessionBytes);
    }

    public IndexSettings withBudget(long bytes) {
        return new IndexSettings(journal, synchronous, cacheKiB, transactionRows, batchRows, secondary, bytes);
    }
}
