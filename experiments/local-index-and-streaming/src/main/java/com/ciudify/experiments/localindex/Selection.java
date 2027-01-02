package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.Relation;

import java.util.List;
import java.util.Set;

/**
 * Structured criteria of Query Engine 5.1 that P1.1 exercises: OR inside a dimension, AND between them.
 * A null dimension does not restrict; an empty one is an invalid argument.
 */
public record Selection(Set<Severity> levels, Set<String> rawLevels, List<ExceptionSelector> exceptions,
                        Range localTime, Range ordinals, String correlationId) {

    public static final Selection ALL = new Selection(null, null, null, null, null, null);
    /** Candidate of Query Engine 8.4. */
    public static final int MAX_VALUES = 100;

    /** @param type exact name, or null for the bucket of occurrences without an interpretable type */
    public record ExceptionSelector(String type, Set<Relation> relations) {
    }

    /** [from, to); a null side is unbounded, but one side is required. */
    public record Range(Long from, Long to) {
        boolean valid() {
            return (from != null || to != null) && (from == null || to == null || from < to);
        }

        boolean contains(long value) {
            return (from == null || value >= from) && (to == null || value < to);
        }
    }

    public enum Order {
        SOURCE_ASC, SOURCE_DESC, LOCAL_TIME_ASC, LOCAL_TIME_DESC
    }

    public Selection levels(Severity... values) {
        return new Selection(Set.of(values), rawLevels, exceptions, localTime, ordinals, correlationId);
    }

    public Selection rawLevels(String... values) {
        return new Selection(levels, Set.of(values), exceptions, localTime, ordinals, correlationId);
    }

    public Selection type(String type, Relation... relations) {
        return new Selection(levels, rawLevels,
                List.of(new ExceptionSelector(type, relations.length == 0 ? null : Set.of(relations))),
                localTime, ordinals, correlationId);
    }

    public Selection localTime(Long from, Long to) {
        return new Selection(levels, rawLevels, exceptions, new Range(from, to), ordinals, correlationId);
    }

    public Selection ordinals(Long from, Long to) {
        return new Selection(levels, rawLevels, exceptions, localTime, new Range(from, to), correlationId);
    }

    /** No synthetic profile provides this field: asking for it is unsupported, not an empty result. */
    public Selection correlationId(String value) {
        return new Selection(levels, rawLevels, exceptions, localTime, ordinals, value);
    }

    Selection withoutTime() {
        return new Selection(levels, rawLevels, exceptions, null, ordinals, correlationId);
    }

    /** Returns null for a request that can be evaluated. */
    Code problem() {
        if (correlationId != null) {
            return Code.UNSUPPORTED_FIELD;
        }
        if (levels != null && levels.isEmpty() || rawLevels != null && rawLevels.isEmpty()
                || exceptions != null && (exceptions.isEmpty()
                || exceptions.stream().anyMatch(s -> s.relations() != null && s.relations().isEmpty()))
                || localTime != null && !localTime.valid() || ordinals != null && !ordinals.valid()) {
            return Code.INVALID_ARGUMENT;
        }
        if (rawLevels != null && rawLevels.size() > MAX_VALUES
                || exceptions != null && exceptions.size() > MAX_VALUES) {
            return Code.LIMIT_EXCEEDED;
        }
        return null;
    }
}
