package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;

import java.util.List;
import java.util.Map;

/** The queries P1.1 compares between SQLite and the small reference. Not a proposal for the Core port. */
public interface MetadataQueries {
    /** Maximum page of Query Engine 8.4. */
    int MAX_PAGE = 200;
    /** Maximum types in one breakdown, from the same row of Query Engine 8.4. */
    int MAX_TYPES = 200;

    /**
     * @param value    null when {@code failure} is set
     * @param coverage coverage of the analyzed snapshot, which a complete query does not improve
     */
    record Answer<T>(T value, Code failure, RevisionReader.Status coverage) {
        static <T> Answer<T> failed(Code code, RevisionReader.Status coverage) {
            return new Answer<>(null, code, coverage);
        }
    }

    /** Counts of the whole snapshot. Levels without events are present with zero. */
    record Summary(long events, Map<Severity, Long> levels, Map<String, Long> rawLevels, long invalidTimestamps,
                   long fragments) {
    }

    /** @param excludedWithoutTime events that meet every other criterion but have no valid local time */
    record Count(long matched, long excludedWithoutTime) {
    }

    record TypeCount(String type, long events, long occurrences) {
    }

    /**
     * All occurrences of the selected events count, not only the ones that satisfied the filter. Every number
     * is exact for the selection, also when the breakdown does not include all types.
     *
     * @param unknownType     occurrences without an interpretable type (Query Engine 9.2): a separate bucket, not
     *                        a type
     * @param identifiedTypes number of different types in the selection
     * @param types           at most {@link #MAX_TYPES}, by descending events and then by name in code point order
     */
    record ExceptionStats(long selectedEvents, long eventsWithException, long occurrences,
                          Map<Relation, Long> relations, UnknownType unknownType, long identifiedTypes,
                          List<TypeCount> types) {
        /**
         * False when types were left out. Independent of {@link Answer#coverage}, which tells how much of the
         * source was analyzed.
         */
        boolean allTypesIncluded() {
            return types.size() == identifiedTypes;
        }
    }

    record UnknownType(long events, long occurrences) {
    }

    Answer<Summary> summary(boolean allowPartial);

    Answer<Count> count(Selection selection, boolean allowPartial);

    Answer<ExceptionStats> exceptionStats(Selection selection, boolean allowPartial);

    /** One bounded page of a stable total order. Cursors and keyset continuation belong to P1.2. */
    Answer<List<EventRow>> page(Selection selection, Selection.Order order, int size, long offset,
                                boolean allowPartial);

    /** Returns null for an ordinal outside the snapshot. */
    EventRow event(long ordinal);

    List<OccurrenceRow> occurrences(long ordinal, int limit);

    /** Checks common to both implementations; null when the query can run. */
    static Code precondition(Selection selection, RevisionReader.Status coverage, boolean allowPartial) {
        Code problem = selection.problem();
        if (problem != null) {
            return problem;
        }
        return coverage == RevisionReader.Status.COMPLETE_FOR_READ_REVISION || allowPartial
                ? null : Code.PARTIAL_ANALYSIS_REQUIRES_ACK;
    }

    static Code pageProblem(int size, long offset) {
        return size <= 0 || offset < 0 ? Code.INVALID_ARGUMENT : size > MAX_PAGE ? Code.LIMIT_EXCEEDED : null;
    }
}
