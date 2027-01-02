package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.FragmentRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Naive in-memory evaluation used as an oracle. It refuses anything larger than a small fixture. */
public final class ReferenceIndex implements Metadata.Sink, MetadataQueries {
    public static final int MAX_ROWS = 50_000;
    private static final Comparator<String> BY_CODE_POINT = (a, b) -> Arrays.compareUnsigned(
            a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));

    private final List<EventRow> events = new ArrayList<>();
    private final List<FragmentRow> fragments = new ArrayList<>();
    private final Map<Long, List<OccurrenceRow>> occurrences = new HashMap<>();
    private RevisionReader.Status coverage = RevisionReader.Status.COMPLETE_FOR_READ_REVISION;
    private int rows;

    public void coverage(RevisionReader.Status status) {
        coverage = status;
    }

    public List<EventRow> events() {
        return events;
    }

    public List<FragmentRow> fragments() {
        return fragments;
    }

    private void reserve() {
        if (++rows > MAX_ROWS) {
            throw new IllegalStateException("The reference index is limited to small fixtures");
        }
    }

    @Override
    public void occurrence(OccurrenceRow row) {
        reserve();
        occurrences.computeIfAbsent(row.eventOrdinal(), k -> new ArrayList<>()).add(row);
    }

    @Override
    public void event(EventRow row) {
        reserve();
        events.add(row);
    }

    @Override
    public void fragment(FragmentRow row) {
        reserve();
        fragments.add(row);
    }

    private List<OccurrenceRow> of(EventRow event) {
        return occurrences.getOrDefault(event.ordinal(), List.of());
    }

    private boolean matches(EventRow e, Selection s) {
        return (s.levels() == null || s.levels().contains(e.level()))
                && (s.rawLevels() == null || s.rawLevels().contains(e.rawLevel()))
                && (s.ordinals() == null || s.ordinals().contains(e.ordinal()))
                && (s.localTime() == null || e.localMillis() != null && s.localTime().contains(e.localMillis()))
                && (s.exceptions() == null || of(e).stream().anyMatch(o -> s.exceptions().stream().anyMatch(
                        x -> java.util.Objects.equals(x.type(), o.type())
                                && (x.relations() == null || x.relations().contains(o.relation())))));
    }

    private Stream<EventRow> select(Selection selection) {
        return events.stream().filter(e -> matches(e, selection));
    }

    @Override
    public Answer<Summary> summary(boolean allowPartial) {
        Code problem = MetadataQueries.precondition(Selection.ALL, coverage, allowPartial);
        if (problem != null) {
            return Answer.failed(problem, coverage);
        }
        Map<Severity, Long> levels = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            levels.put(severity, 0L);
        }
        Map<String, Long> raw = new TreeMap<>();
        for (EventRow event : events) {
            levels.merge(event.level(), 1L, Long::sum);
            raw.merge(event.rawLevel(), 1L, Long::sum);
        }
        return new Answer<>(new Summary(events.size(), levels, raw,
                events.stream().filter(e -> e.localMillis() == null).count(), fragments.size()), null, coverage);
    }

    @Override
    public Answer<Count> count(Selection selection, boolean allowPartial) {
        Code problem = MetadataQueries.precondition(selection, coverage, allowPartial);
        if (problem != null) {
            return Answer.failed(problem, coverage);
        }
        long withoutTime = selection.localTime() == null ? 0
                : select(selection.withoutTime()).filter(e -> e.localMillis() == null).count();
        return new Answer<>(new Count(select(selection).count(), withoutTime), null, coverage);
    }

    @Override
    public Answer<ExceptionStats> exceptionStats(Selection selection, boolean allowPartial) {
        Code problem = MetadataQueries.precondition(selection, coverage, allowPartial);
        if (problem != null) {
            return Answer.failed(problem, coverage);
        }
        List<EventRow> selected = select(selection).toList();
        Map<Relation, Long> relations = new EnumMap<>(Relation.class);
        Map<String, long[]> types = new HashMap<>();
        types.put(null, new long[2]);
        long total = 0;
        for (EventRow event : selected) {
            List<OccurrenceRow> own = of(event);
            total += own.size();
            own.forEach(o -> relations.merge(o.relation(), 1L, Long::sum));
            own.forEach(o -> types.computeIfAbsent(o.type(), k -> new long[2])[1]++);
            own.stream().map(OccurrenceRow::type).distinct().forEach(type -> types.get(type)[0]++);
        }
        long[] unknown = types.remove(null);
        List<TypeCount> counts = types.entrySet().stream()
                .map(e -> new TypeCount(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingLong(TypeCount::events).reversed()
                        .thenComparing(TypeCount::type, BY_CODE_POINT))
                .limit(MAX_TYPES)
                .toList();
        return new Answer<>(new ExceptionStats(selected.size(),
                selected.stream().filter(e -> !of(e).isEmpty()).count(), total, relations,
                new UnknownType(unknown[0], unknown[1]), types.size(), counts), null, coverage);
    }

    @Override
    public Answer<List<EventRow>> page(Selection selection, Selection.Order order, int size, long offset,
                                       boolean allowPartial) {
        Code problem = MetadataQueries.precondition(selection, coverage, allowPartial);
        problem = problem == null ? MetadataQueries.pageProblem(size, offset) : problem;
        if (problem != null) {
            return Answer.failed(problem, coverage);
        }
        Comparator<EventRow> physical = Comparator.comparingLong(EventRow::ordinal);
        Comparator<EventRow> comparator = switch (order) {
            case SOURCE_ASC -> physical;
            case SOURCE_DESC -> physical.reversed();
            case LOCAL_TIME_ASC -> Comparator.comparing(EventRow::localMillis,
                    Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(physical);
            case LOCAL_TIME_DESC -> Comparator.comparing(EventRow::localMillis,
                    Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(physical);
        };
        return new Answer<>(select(selection).sorted(comparator).skip(offset).limit(size).toList(), null, coverage);
    }

    @Override
    public EventRow event(long ordinal) {
        return ordinal < 1 || ordinal > events.size() ? null : events.get((int) ordinal - 1);
    }

    @Override
    public List<OccurrenceRow> occurrences(long ordinal, int limit) {
        return occurrences.getOrDefault(ordinal, List.of()).stream().limit(limit).toList();
    }
}
