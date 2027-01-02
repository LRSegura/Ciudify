package com.ciudify.experiments.localindex;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Median and range of the observations of completed attempts. What any other attempt printed stays in the result
 * file but never enters a median; those attempts are counted apart.
 *
 * <p>Two formats are read, one in each file. Files of {@link BenchmarkRunner} have 11 columns and give the attempt
 * and its outcome in every row, but the outcome counts only if the last row of the attempt, with its exit code,
 * confirms it. The first P1.1 series has 9 columns, without attempt and outcome: there, an attempt is the block of
 * rows that ends with its exit code.
 */
final class ResultSummary {
    static final String HEADER = "#attempt\toutcome\tvariant\tbytes\theap\tlabel\tstage\tmetric\trepetition\tvalue\tunit";
    static final String EXIT = "exit";

    enum Outcome {
        COMPLETED, FAILED, TIMEOUT, SKIPPED,
        /** Only in summaries: the file ends before the exit code of the attempt. */
        UNFINISHED,
        /** Only in summaries: the rows of the attempt contradict each other. */
        INVALID
    }

    /** The rows of one attempt in a file with 11 columns. */
    private static final class Attempt {
        private final List<String[]> rows = new ArrayList<>();
        private String[] exit;
        private boolean contradictory;

        private void add(String[] f) {
            // Nothing follows the exit code, and the columns from attempt to label are the same in every row.
            contradictory |= exit != null || !rows.isEmpty() && !Arrays.equals(rows.getFirst(), 0, 6, f, 0, 6);
            rows.add(f);
            if (exit == null && f[10].equals(EXIT)) {
                exit = f;
            }
        }

        private Outcome outcome() {
            if (contradictory) {
                return Outcome.INVALID;
            }
            if (exit == null) {
                return Outcome.UNFINISHED;
            }
            // A process that ends with 0 but prints something unknown has also failed.
            String expected = switch (exit[1]) {
                case "COMPLETED" -> "0";
                case "FAILED" -> "\\d+";
                case "TIMEOUT" -> "timeout";
                case "SKIPPED" -> "-";
                default -> null;
            };
            return expected != null && exit[6].equals("run") && exit[9].matches(expected)
                    ? Outcome.valueOf(exit[1]) : Outcome.INVALID;
        }
    }

    private static final class Group {
        private final List<Double> values = new ArrayList<>();
        private int unavailable;
    }

    private final Map<String, Group> groups = new TreeMap<>();
    private final Map<Outcome, Integer> attempts = new EnumMap<>(Outcome.class);
    private final List<String> problems = new ArrayList<>();

    private ResultSummary() {
    }

    static List<String> of(List<String> rows) {
        List<String[]> data = rows.stream().filter(row -> !row.startsWith("#") && !row.isBlank())
                .map(row -> row.split("\t", -1)).toList();
        ResultSummary summary = new ResultSummary();
        if (rows.contains(HEADER) || !data.isEmpty() && data.getFirst().length == 11) {
            summary.addAttempts(data);
        } else {
            summary.addBlocks(data);
        }
        return summary.print();
    }

    /** Nothing is added before the end of the file, because a later row can invalidate an attempt. */
    private void addAttempts(List<String[]> data) {
        Map<String, Attempt> found = new LinkedHashMap<>();
        String last = null;
        for (int i = 0; i < data.size(); i++) {
            String[] f = data.get(i);
            boolean cut = i == data.size() - 1 && f.length < 11;
            if (!f[0].matches("\\d+") || f.length != 11 && !cut) {
                throw new IllegalArgumentException("Unknown result format");
            }
            if (!cut) {
                found.computeIfAbsent(f[0], key -> new Attempt()).add(f);
            } else if (last == null || found.get(last).exit != null || f.length > 1 && !f[0].equals(last)) {
                // The writer stopped in the first row of an attempt. The last column present may be incomplete too.
                String[] known = Arrays.copyOf(f, 11);
                Arrays.fill(known, f.length - 1, 11, "-");
                found.computeIfAbsent(f.length > 1 ? f[0] : "cut", key -> new Attempt()).add(known);
            }
            // Otherwise, the attempt in progress remains without an exit code.
            last = f[0];
        }
        for (Attempt attempt : found.values()) {
            Outcome outcome = attempt.outcome();
            String[] named = attempt.exit == null ? attempt.rows.getFirst() : attempt.exit;
            attempt(Arrays.copyOfRange(named, 2, 11), outcome, named[attempt.exit == null ? 6 : 7]);
            if (outcome == Outcome.COMPLETED) {
                attempt.rows.forEach(row -> observation(Arrays.copyOfRange(row, 2, 11)));
            }
        }
    }

    private void addBlocks(List<String[]> data) {
        List<String[]> block = new ArrayList<>();
        for (String[] f : data) {
            if (f.length != 9) {
                throw new IllegalArgumentException("Unknown result format");
            }
            block.add(f);
            if (f[8].equals(EXIT)) {
                Outcome outcome = switch (f[7]) {
                    case "0" -> Outcome.COMPLETED;
                    case "124" -> Outcome.TIMEOUT;
                    default -> Outcome.FAILED;
                };
                attempt(f, outcome, f[5]);
                if (outcome == Outcome.COMPLETED) {
                    block.forEach(this::observation);
                }
                block.clear();
            }
        }
        if (!block.isEmpty()) {
            attempt(block.getFirst(), Outcome.UNFINISHED, block.getFirst()[5]);
        }
    }

    /** @param command what the attempt ran or, without an exit code, what it was measuring */
    private void attempt(String[] f, Outcome outcome, String command) {
        attempts.merge(outcome, 1, Integer::sum);
        if (outcome != Outcome.COMPLETED) {
            problems.add("# " + outcome + "\t" + String.join("\t", f[0], f[1], f[2], f[3], command));
        }
    }

    /** One row of a completed attempt. Texts, such as query plans, have no median. */
    private void observation(String[] f) {
        if (f[8].equals(EXIT)) {
            return;
        }
        boolean unavailable = f[7].equals(Benchmark.UNAVAILABLE);
        if (unavailable || f[7].matches("-?\\d+(\\.\\d+)?")) {
            Group group = groups.computeIfAbsent(String.join("\t", f[0], f[1], f[2], f[3], f[4], f[5], f[8]),
                    key -> new Group());
            if (unavailable) {
                group.unavailable++;
            } else {
                group.values.add(Double.parseDouble(f[7]));
            }
        }
    }

    private List<String> print() {
        List<String> lines = new ArrayList<>();
        lines.add("variant\tbytes\theap\tlabel\tstage\tmetric\tunit\tn\tmedian\tmin\tmax\tunavailable");
        groups.forEach((key, group) -> {
            List<Double> values = group.values;
            values.sort(null);
            int n = values.size();
            lines.add(key + "\t" + n + "\t" + (n == 0 ? "-\t-\t-" : String.format(Locale.ROOT, "%.3f\t%.3f\t%.3f",
                    (values.get((n - 1) / 2) + values.get(n / 2)) / 2, values.getFirst(), values.getLast()))
                    + "\t" + group.unavailable);
        });
        lines.add("# attempts\t" + attempts);
        lines.addAll(problems);
        return lines;
    }
}
