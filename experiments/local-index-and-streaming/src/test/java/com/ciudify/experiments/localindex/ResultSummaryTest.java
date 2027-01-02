package com.ciudify.experiments.localindex;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ResultSummaryTest {
    private static String row(int attempt, String outcome, String observation) {
        return attempt + "\t" + outcome + "\tDENSE\t1000\t512m\tdefault\t" + observation.replace(' ', '\t');
    }

    @Test
    void onlyCompletedAttemptsEnterTheMedians() {
        List<String> summary = ResultSummary.of(List.of(ResultSummary.HEADER,
                row(1, "COMPLETED", "index total 1 10.5 ms"), row(1, "COMPLETED", "run index 1 0 exit"),
                row(2, "FAILED", "index total 1 9999 ms"), row(2, "FAILED", "run reason 1 Error text"),
                row(2, "FAILED", "run index 1 1 exit"),
                row(3, "TIMEOUT", "index total 1 0 ms"), row(3, "TIMEOUT", "run index 1 timeout exit"),
                row(4, "SKIPPED", "run cancel 1 - exit"),
                row(5, "COMPLETED", "index total 2 20.5 ms"), row(5, "COMPLETED", "run index 1 0 exit")));
        assertEquals(List.of("variant\tbytes\theap\tlabel\tstage\tmetric\tunit\tn\tmedian\tmin\tmax\tunavailable",
                "DENSE\t1000\t512m\tdefault\tindex\ttotal\tms\t2\t15.500\t10.500\t20.500\t0",
                "# attempts\t{COMPLETED=2, FAILED=1, TIMEOUT=1, SKIPPED=1}",
                "# FAILED\tDENSE\t1000\t512m\tdefault\tindex",
                "# TIMEOUT\tDENSE\t1000\t512m\tdefault\tindex",
                "# SKIPPED\tDENSE\t1000\t512m\tdefault\tcancel"), summary);
    }

    @Test
    void anUnavailableObservationIsCountedAndNeverZero() {
        List<String> summary = ResultSummary.of(List.of(
                row(1, "COMPLETED", "index rssPeak 1 unavailable bytes"), row(1, "COMPLETED", "index sort 1 0 bytes"),
                row(1, "COMPLETED", "run index 1 0 exit"),
                row(2, "COMPLETED", "index rssPeak 1 unavailable bytes"),
                row(2, "COMPLETED", "index sort 1 unavailable bytes"), row(2, "COMPLETED", "run index 1 0 exit")));
        assertEquals("DENSE\t1000\t512m\tdefault\tindex\trssPeak\tbytes\t0\t-\t-\t-\t2", summary.get(1));
        assertEquals("DENSE\t1000\t512m\tdefault\tindex\tsort\tbytes\t1\t0.000\t0.000\t0.000\t1", summary.get(2));
    }

    /** The first series printed observations before the exit code of their process. */
    @Test
    void readsTheFirstFormatByBlocks() {
        List<String> rows = new java.util.ArrayList<>();
        for (String observation : List.of("read a 1 5 ms", "run read 1 0 exit", "read a 1 7 ms", "run read 1 1 exit",
                "read a 1 8 ms", "run read 1 124 exit", "read a 1 9 ms")) {
            rows.add("DENSE\t1000\t512m\tdefault\t" + observation.replace(' ', '\t'));
        }
        List<String> summary = ResultSummary.of(rows);
        assertEquals("DENSE\t1000\t512m\tdefault\tread\ta\tms\t1\t5.000\t5.000\t5.000\t0", summary.get(1));
        assertEquals("# attempts\t{COMPLETED=1, FAILED=1, TIMEOUT=1, UNFINISHED=1}", summary.get(2));
        assertThrows(IllegalArgumentException.class, () -> ResultSummary.of(List.of("other\tformat")));
    }

    // ---------------------------------------------------------------- incomplete and contradictory attempts

    private static final String COLUMNS =
            "variant\tbytes\theap\tlabel\tstage\tmetric\tunit\tn\tmedian\tmin\tmax\tunavailable";

    /** Each observation has the outcome COMPLETED, but the file ends before the exit code of attempt 2. */
    @Test
    void anAttemptWithoutExitCodeIsUnfinishedWhateverItsRowsSay() {
        assertEquals(List.of(COLUMNS, "DENSE\t1000\t512m\tdefault\tindex\ttotal\tms\t1\t5.000\t5.000\t5.000\t0",
                "# attempts\t{COMPLETED=1, UNFINISHED=1}", "# UNFINISHED\tDENSE\t1000\t512m\tdefault\tindex"),
                ResultSummary.of(List.of(ResultSummary.HEADER,
                        row(1, "COMPLETED", "index total 1 5 ms"), row(1, "COMPLETED", "run index 1 0 exit"),
                        row(2, "COMPLETED", "index total 1 95 ms"))));
    }

    @Test
    void noObservationOfAnUnfinishedAttemptCounts() {
        List<String> summary = ResultSummary.of(List.of(ResultSummary.HEADER,
                row(1, "COMPLETED", "index total 1 5 ms"), row(1, "COMPLETED", "index rssPeak 1 unavailable bytes"),
                row(1, "COMPLETED", "run index 1 0 exit"),
                row(2, "COMPLETED", "index total 1 95 ms"), row(2, "COMPLETED", "index total 2 96 ms"),
                row(2, "COMPLETED", "index rssPeak 1 unavailable bytes"),
                row(2, "COMPLETED", "index other 1 unavailable bytes")));
        assertEquals(List.of(COLUMNS, "DENSE\t1000\t512m\tdefault\tindex\trssPeak\tbytes\t0\t-\t-\t-\t1",
                "DENSE\t1000\t512m\tdefault\tindex\ttotal\tms\t1\t5.000\t5.000\t5.000\t0",
                "# attempts\t{COMPLETED=1, UNFINISHED=1}", "# UNFINISHED\tDENSE\t1000\t512m\tdefault\tindex"),
                summary);
        assertEquals(List.of(COLUMNS, "# attempts\t{UNFINISHED=1}", "# UNFINISHED\tDENSE\t1000\t512m\tdefault\tread"),
                ResultSummary.of(List.of(ResultSummary.HEADER, row(1, "COMPLETED", "read a 1 5 ms"),
                        row(1, "COMPLETED", "read b 1 unavailable bytes"))));
    }

    /** The writer can stop at any character. Two-digit attempts, so that a cut number looks like another attempt. */
    @Test
    void aFileCutAtAnyPointNeverAcceptsItsLastAttempt() {
        List<String> first = List.of(ResultSummary.HEADER, row(1, "COMPLETED", "index total 1 5 ms"),
                row(1, "COMPLETED", "run index 1 0 exit"));
        List<String> second = List.of(row(10, "COMPLETED", "index total 1 95 ms"),
                row(10, "COMPLETED", "index rssPeak 1 unavailable bytes"), row(10, "COMPLETED", "run index 1 0 exit"));
        List<String> complete = ResultSummary.of(first);
        String start = String.join("\n", first) + "\n";
        String rest = String.join("\n", second);
        for (int cut = 1; cut < rest.length(); cut++) {
            String text = start + rest.substring(0, cut);
            List<String> summary = ResultSummary.of(text.lines().toList());
            assertEquals(complete.get(1), summary.get(1), text);
            assertEquals("# attempts\t{COMPLETED=1, UNFINISHED=1}", summary.get(2), text);
            assertEquals(4, summary.size(), text);
        }
        assertEquals("# attempts\t{COMPLETED=2}", ResultSummary.of((start + rest).lines().toList()).getLast());
        for (int cut = 0; cut < first.get(1).length() + first.get(2).length(); cut++) {
            String text = ResultSummary.HEADER + "\n" + (first.get(1) + "\n" + first.get(2)).substring(0, cut);
            assertEquals(cut == 0 ? "# attempts\t{}" : "# attempts\t{UNFINISHED=1}",
                    ResultSummary.of(text.lines().toList()).get(1), text);
        }
    }

    @Test
    void everyUnfinishedAttemptIsReported() {
        assertEquals(List.of(COLUMNS, "# attempts\t{UNFINISHED=2}", "# UNFINISHED\tDENSE\t1000\t512m\tdefault\tindex",
                "# UNFINISHED\tDENSE\t-\t-\t-\t-"), ResultSummary.of(List.of(ResultSummary.HEADER,
                row(1, "COMPLETED", "index total 1 5 ms"), "2\tCOMPLETED\tDENSE\t10")));
    }

    /** Attempt 2 is malformed in each case. Attempt 1, before it, and attempt 3, after it, still count. */
    @Test
    void aContradictoryAttemptIsInvalidAndNeverCounts() {
        String value = row(2, "COMPLETED", "index total 1 95 ms");
        String exit = row(2, "COMPLETED", "run index 1 0 exit");
        for (List<String> malformed : List.of(
                // An exit code that does not belong to the outcome, or that is not one.
                List.of(value, row(2, "COMPLETED", "run index 1 1 exit")),
                List.of(value, row(2, "COMPLETED", "run index 1 timeout exit")),
                List.of(value, row(2, "COMPLETED", "run index 1 - exit")),
                List.of(value, row(2, "COMPLETED", "run index 1  exit")),
                List.of(value, row(2, "COMPLETED", "index index 1 0 exit")),
                List.of(row(2, "TIMEOUT", "run index 1 0 exit")), List.of(row(2, "SKIPPED", "run index 1 0 exit")),
                List.of(row(2, "FAILED", "run index 1 timeout exit")),
                List.of(row(2, "UNFINISHED", "run index 1 0 exit")), List.of(row(2, "OTHER", "run index 1 0 exit")),
                // Rows with different outcomes or from different measurements.
                List.of(value, row(2, "FAILED", "run index 1 1 exit")),
                List.of(row(2, "FAILED", "index total 1 95 ms"), exit),
                List.of(value.replace("DENSE", "STACKS"), exit),
                // More rows after the exit code.
                List.of(value, exit, exit), List.of(value, exit, row(2, "FAILED", "run index 1 1 exit")),
                List.of(value, exit, value))) {
            List<String> rows = new java.util.ArrayList<>(List.of(ResultSummary.HEADER,
                    row(1, "COMPLETED", "index total 1 5 ms"), row(1, "COMPLETED", "run index 1 0 exit")));
            rows.addAll(malformed);
            rows.add(row(3, "COMPLETED", "index total 1 7 ms"));
            rows.add(row(3, "COMPLETED", "run index 1 0 exit"));
            List<String> summary = ResultSummary.of(rows);
            assertEquals("DENSE\t1000\t512m\tdefault\tindex\ttotal\tms\t2\t6.000\t5.000\t7.000\t0", summary.get(1),
                    malformed::toString);
            assertEquals("# attempts\t{COMPLETED=2, INVALID=1}", summary.get(2), malformed::toString);
            assertEquals(4, summary.size(), malformed::toString);
        }
    }

    @Test
    void aLateRowInvalidatesAnAttemptThatHadEnded() {
        List<String> rows = List.of(ResultSummary.HEADER,
                row(1, "COMPLETED", "index total 1 5 ms"), row(1, "COMPLETED", "run index 1 0 exit"),
                row(2, "COMPLETED", "index total 1 7 ms"), row(2, "COMPLETED", "run index 1 0 exit"),
                row(1, "COMPLETED", "index total 1 6 ms"));
        List<String> summary = ResultSummary.of(rows);
        assertEquals("DENSE\t1000\t512m\tdefault\tindex\ttotal\tms\t1\t7.000\t7.000\t7.000\t0", summary.get(1));
        assertEquals("# attempts\t{COMPLETED=1, INVALID=1}", summary.get(2));
    }

    @Test
    void anIncompleteRowBeforeTheEndRejectsTheFile() {
        for (String wrong : List.of("1\tCOMPLETED\tDENSE", "DENSE\t1000\t512m\tdefault\tindex\ttotal\t1\t5\tms",
                row(1, "COMPLETED", "index total 1 5 ms") + "\textra", row(1, "COMPLETED", "x y 1 5 ms").substring(1))) {
            assertThrows(IllegalArgumentException.class, () -> ResultSummary.of(List.of(ResultSummary.HEADER, wrong,
                    row(1, "COMPLETED", "run index 1 0 exit"))), wrong);
        }
    }
}
