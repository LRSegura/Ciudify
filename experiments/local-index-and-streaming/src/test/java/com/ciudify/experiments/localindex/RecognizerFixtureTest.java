package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.FragmentReason;
import com.ciudify.experiments.localindex.Metadata.FragmentRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Expected values are copied from Parser Specification 11.1, 11.3 and 11.4, or counted by hand. */
class RecognizerFixtureTest {
    private static List<Long> lines(EventRow event) {
        return List.of(event.startLine(), event.endLine());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 17, 100_000})
    void recognizesFixtureF01(int chunk) throws IOException {
        ReferenceIndex index = Fixtures.recognize(Fixtures.load("f01-boundaries"), chunk);
        List<EventRow> events = index.events();

        assertEquals(List.of(List.of(2L, 2L), List.of(3L, 7L), List.of(8L, 8L), List.of(9L, 12L), List.of(13L, 13L)),
                events.stream().map(RecognizerFixtureTest::lines).toList());
        assertEquals(List.of(new FragmentRow(0, 19, 1, 1, FragmentReason.UNASSIGNED_PREFIX)), index.fragments());
        assertEquals(List.of("INFO", "WARNING", "SEVERE", "INFO", "NOTICE"),
                events.stream().map(EventRow::rawLevel).toList());
        assertEquals(List.of(Severity.INFO, Severity.WARN, Severity.ERROR, Severity.INFO, Severity.UNKNOWN),
                events.stream().map(EventRow::level).toList());
        assertEquals(events.get(0).localMillis(), events.get(1).localMillis());
        assertEquals(LocalTimestamp.millis(LocalDateTime.of(2026, 1, 15, 10, 0, 1, 1_000_000)),
                events.get(2).localMillis());
        assertNull(events.get(4).localMillis(), "30 February is not corrected");
        assertEquals(List.of(0, 0, 0, Metadata.INDENTED_HEADER_CANDIDATE,
                Metadata.UNKNOWN_SEVERITY | Metadata.INVALID_TIMESTAMP), events.stream().map(EventRow::quality).toList());
        assertEquals("null", events.get(4).logger());
        assertEquals("worker-3", events.get(3).thread());

        List<OccurrenceRow> occurrences = index.occurrences(2, 10);
        assertEquals(List.of("java.lang.IllegalStateException", "java.lang.IllegalArgumentException"),
                occurrences.stream().map(OccurrenceRow::type).toList());
        assertEquals(List.of(Relation.PRIMARY, Relation.CAUSED_BY),
                occurrences.stream().map(OccurrenceRow::relation).toList());
        assertEquals(0, occurrences.get(1).parent());
        assertEquals(6, occurrences.get(1).line());
    }

    @Test
    void coversEveryByteOnce() throws IOException {
        byte[] content = Fixtures.load("f01-boundaries");
        ReferenceIndex index = Fixtures.recognize(content, 11);
        long next = index.fragments().getFirst().endByte();
        for (EventRow event : index.events()) {
            assertEquals(next, event.startByte());
            next = event.endByte();
        }
        assertEquals(content.length, next);
    }

    @Test
    void separatesMalformedAndForeignHeadersOfFixtureF03() throws IOException {
        ReferenceIndex index = Fixtures.recognize(Fixtures.load("f03-mixed"), 64);
        assertEquals(List.of(List.of(1L, 1L), List.of(6L, 6L)),
                index.events().stream().map(RecognizerFixtureTest::lines).toList());
        assertEquals(List.of(FragmentReason.MALFORMED_HEADER, FragmentReason.FOREIGN_HEADER),
                index.fragments().stream().map(FragmentRow::reason).toList());
        assertEquals(List.of(2L, 4L), index.fragments().stream().map(FragmentRow::startLine).toList());
        assertEquals(List.of(3L, 5L), index.fragments().stream().map(FragmentRow::endLine).toList());
    }

    @Test
    void relatesTheFourOccurrencesOfFixtureF04() throws IOException {
        ReferenceIndex index = Fixtures.recognize(Fixtures.load("f04-relations"), 64);
        List<OccurrenceRow> rows = index.occurrences(1, 10);
        assertEquals(1, index.events().size());
        assertEquals(List.of("org.example.OuterException", "org.example.ResourceIssue", "org.example.NestedIssue",
                "java.lang.IllegalArgumentException"), rows.stream().map(OccurrenceRow::type).toList());
        assertEquals(List.of(Relation.PRIMARY, Relation.SUPPRESSED, Relation.CAUSED_BY, Relation.CAUSED_BY),
                rows.stream().map(OccurrenceRow::relation).toList());
        assertNull(rows.get(0).parent());
        assertEquals(List.of(0, 1, 0), rows.stream().skip(1).map(OccurrenceRow::parent).toList());
    }

    @Test
    void doesNotCountMentionsOrInventParents() throws IOException {
        String text = """
                2026-01-15 10:00:00,000 INFO  [example.App] (w) mention
                java.lang.NullPointerException: no structure follows
                plain text
                2026-01-15 10:00:00,000 ERROR [example.App] (w) isolated cause
                Caused by: example.Orphan: no visible parent
                \tat example.App.run(App.java:1)
                Caused by: ???
                """;
        ReferenceIndex index = Fixtures.recognize(text.getBytes(StandardCharsets.UTF_8), 64);
        assertEquals(List.of(), index.occurrences(1, 10));
        List<OccurrenceRow> rows = index.occurrences(2, 10);
        assertEquals(Relation.UNKNOWN, rows.get(0).relation());
        assertNull(rows.get(0).parent());
        assertEquals(Metadata.AMBIGUOUS_EXCEPTION_RELATION, index.events().get(1).quality());
        assertNull(rows.get(1).type(), "a reported cause without an interpretable type has no class name");
    }

    @Test
    void reportsAHeaderThatDoesNotFitThePrefixBudget() throws IOException {
        ReferenceIndex index = new ReferenceIndex();
        SyntheticRecognizer recognizer = new SyntheticRecognizer(index, Encoding.UTF_8);
        LineScanner scanner = new LineScanner(recognizer, 64, 0);
        byte[] content = ("2026-01-15 10:00:00,000 INFO  [" + "l".repeat(100) + "] (w) m\n")
                .getBytes(StandardCharsets.UTF_8);
        scanner.feed(content, 0, content.length);
        scanner.finish();
        recognizer.endOfRevision();
        assertEquals(List.of(new FragmentRow(0, content.length, 1, 1, FragmentReason.HEADER_LIMIT_REACHED)),
                index.fragments());
        assertEquals(List.of(), index.events());
    }
}
