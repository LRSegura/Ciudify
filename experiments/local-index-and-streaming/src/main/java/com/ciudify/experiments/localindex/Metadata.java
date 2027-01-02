package com.ciudify.experiments.localindex;

import java.io.IOException;

/** Metadata rows shared by the generator, the recognizer and both indexes. They never carry message text. */
public final class Metadata {
    /** Quality flags of an event; each bit matches one approved diagnostic code. */
    public static final int INDENTED_HEADER_CANDIDATE = 1;
    public static final int UNKNOWN_SEVERITY = 2;
    public static final int INVALID_TIMESTAMP = 4;
    public static final int AMBIGUOUS_EXCEPTION_RELATION = 8;

    private Metadata() {
    }

    public enum Relation {
        PRIMARY, CAUSED_BY, SUPPRESSED, UNKNOWN;

        private static final Relation[] VALUES = values();

        public static Relation of(int ordinal) {
            return VALUES[ordinal];
        }
    }

    public enum FragmentReason {
        UNASSIGNED_PREFIX, MALFORMED_HEADER, FOREIGN_HEADER, HEADER_LIMIT_REACHED;

        private static final FragmentReason[] VALUES = values();

        public static FragmentReason of(int ordinal) {
            return VALUES[ordinal];
        }
    }

    /**
     * @param localMillis civil milliseconds since 1970-01-01T00:00 with no zone, or null when the
     *                    header timestamp is not a valid date. It is not an Instant.
     */
    public record EventRow(long ordinal, long startByte, long endByte, long startLine, long endLine,
                           Severity level, String rawLevel, Long localMillis,
                           String logger, String thread, int quality) {
    }

    /**
     * @param type   null when a reported occurrence has no interpretable type
     * @param parent index of the parent occurrence inside the same event, or null
     */
    public record OccurrenceRow(long eventOrdinal, int index, String type, Relation relation, Integer parent,
                                long startByte, long endByte, long line) {
    }

    public record FragmentRow(long startByte, long endByte, long startLine, long endLine, FragmentReason reason) {
    }

    /**
     * Receives rows in physical order. Occurrences arrive as they are recognized, always before the
     * event that owns them, so that a giant event never has to be held in memory.
     */
    public interface Sink {
        void occurrence(OccurrenceRow row) throws IOException;

        void event(EventRow row) throws IOException;

        void fragment(FragmentRow row) throws IOException;
    }
}
