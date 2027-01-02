package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Known answers of a generated corpus: counts, digests and sample positions, never corpus text. */
public final class Manifest {
    static final int SAMPLE_POINTS = 9;
    /** Local-time window of the selection probe, relative to the first possible timestamp. */
    static final long WINDOW_FROM = CorpusGenerator.TIME_ORIGIN + 60_000;
    static final long WINDOW_TO = CorpusGenerator.TIME_ORIGIN + 120_000;

    private final TreeMap<String, String> values = new TreeMap<>();
    private final TreeMap<String, Long> counts = new TreeMap<>();
    private final List<Sample> samples = new ArrayList<>();
    private final TreeMap<String, Long> lastEventOfType = new TreeMap<>();
    private boolean probeType;
    private long lastEventWithException;

    /** An event whose exact bytes are known by digest. */
    public record Sample(long ordinal, long startByte, long endByte, long startLine, long endLine, String sha256,
                         boolean crossesBlock) {
    }

    Manifest(int version, CorpusGenerator.Variant variant, long seed, long bytes) {
        values.put("generator.version", Integer.toString(version));
        values.put("generator.variant", variant.name());
        values.put("generator.seed", Long.toString(seed));
        values.put("corpus.bytes", Long.toString(bytes));
    }

    private Manifest() {
    }

    private void add(String key) {
        counts.merge(key, 1L, Long::sum);
    }

    void fragment() {
        add("fragments");
    }

    void occurrence(OccurrenceRow row) {
        add("occurrences");
        add("relation." + row.relation());
        add("type.occurrences." + row.type());
        Long last = lastEventOfType.put(row.type(), row.eventOrdinal());
        if (last == null || last != row.eventOrdinal()) {
            add("type.events." + row.type());
        }
        if (lastEventWithException != row.eventOrdinal()) {
            lastEventWithException = row.eventOrdinal();
            add("events.withException");
        }
        probeType |= row.type().equals(CorpusGenerator.PROBE_TYPE);
    }

    void event(EventRow row) {
        add("events");
        add("level." + row.level());
        add("raw." + row.rawLevel());
        if (row.localMillis() == null) {
            add("events.withoutTime");
        } else if (row.localMillis() >= WINDOW_FROM && row.localMillis() < WINDOW_TO) {
            add("probe.window");
        }
        if (probeType && (row.level() == Severity.ERROR || row.level() == Severity.WARN)) {
            add("probe.levelAndType");
            counts.putIfAbsent("probe.levelAndType.first", row.ordinal());
            counts.put("probe.levelAndType.last", row.ordinal());
        }
        probeType = false;
    }

    void sample(EventRow row, String sha256, boolean crossesBlock) {
        samples.add(new Sample(row.ordinal(), row.startByte(), row.endByte(), row.startLine(), row.endLine(), sha256,
                crossesBlock));
    }

    void finish(long lines, String corpusSha256, MetadataDigest.Result rows) {
        counts.put("lines", lines);
        values.put("corpus.sha256", corpusSha256);
        values.put("rows.events.sha256", rows.events());
        values.put("rows.occurrences.sha256", rows.occurrences());
        values.put("rows.fragments.sha256", rows.fragments());
    }

    /** Zero for something the generator never wrote. */
    public long count(String key) {
        return counts.getOrDefault(key, 0L);
    }

    public Map<String, Long> counts(String prefix) {
        TreeMap<String, Long> found = new TreeMap<>();
        counts.forEach((key, value) -> {
            if (key.startsWith(prefix)) {
                found.put(key.substring(prefix.length()), value);
            }
        });
        return found;
    }

    public long relation(Relation relation) {
        return count("relation." + relation);
    }

    public String value(String key) {
        return values.get(key);
    }

    public List<Sample> samples() {
        return samples;
    }

    public MetadataDigest.Result rows() {
        return new MetadataDigest.Result(values.get("rows.events.sha256"), values.get("rows.occurrences.sha256"),
                values.get("rows.fragments.sha256"));
    }

    /** One "key=value" per line, sorted, so that equal manifests are equal files. */
    public void write(Path file) throws IOException {
        List<String> lines = new ArrayList<>();
        values.forEach((key, value) -> lines.add(key + "=" + value));
        counts.forEach((key, value) -> lines.add("count." + key + "=" + value));
        for (Sample s : samples) {
            lines.add("sample=" + s.ordinal() + "," + s.startByte() + "," + s.endByte() + "," + s.startLine() + ","
                    + s.endLine() + "," + s.sha256() + "," + s.crossesBlock());
        }
        PrivateWorkspace.createPrivateFile(file);
        Files.write(file, lines, StandardOpenOption.WRITE);
    }

    public static Manifest read(Path file) throws IOException {
        Manifest manifest = new Manifest();
        for (String text : Files.readAllLines(file)) {
            int split = text.indexOf('=');
            String key = text.substring(0, split);
            String value = text.substring(split + 1);
            if (key.equals("sample")) {
                String[] f = value.split(",");
                manifest.samples.add(new Sample(Long.parseLong(f[0]), Long.parseLong(f[1]), Long.parseLong(f[2]),
                        Long.parseLong(f[3]), Long.parseLong(f[4]), f[5], Boolean.parseBoolean(f[6])));
            } else if (key.startsWith("count.")) {
                manifest.counts.put(key.substring("count.".length()), Long.parseLong(value));
            } else {
                manifest.values.put(key, value);
            }
        }
        return manifest;
    }
}
