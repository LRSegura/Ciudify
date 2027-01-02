package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.CorpusGenerator.Variant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the generator with regular expressions over the whole file, a path that shares no code with it. */
class CorpusGeneratorIT {
    private static final Pattern HEADER = Pattern.compile(
            "(?m)^\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d,\\d{3} ([A-Z]+) +\\[[^]\\n]*] \\([^)\\n]*\\) ");
    private static final Pattern DECLARATION = Pattern.compile(
            "(?m)^(?:\\t?Suppressed: |\\t?Caused by: |)((?:java|example)\\.[\\w.$]+): ");

    @TempDir
    Path directory;

    @ParameterizedTest
    @EnumSource(Variant.class)
    void manifestAgreesWithAnIndependentCount(Variant variant) throws IOException {
        long bytes = 1_500_000;
        Path file = directory.resolve("corpus.fixture");
        Manifest manifest = CorpusGenerator.generate(file, variant, 7, bytes, null);
        byte[] content = Files.readAllBytes(file);
        // ISO-8859-1 keeps one char per byte, so that regex positions are byte offsets.
        String text = new String(content, StandardCharsets.ISO_8859_1);

        assertEquals(bytes, content.length);
        assertEquals(HexFormat.of().formatHex(Hashing.sha256().digest(content)), manifest.value("corpus.sha256"));

        Map<String, Long> raw = new TreeMap<>();
        long events = 0;
        Matcher headers = HEADER.matcher(text);
        while (headers.find()) {
            // (?m)^ also matches after an isolated CR, which is content.
            if (headers.start() == 0 || text.charAt(headers.start() - 1) == '\n') {
                raw.merge(headers.group(1), 1L, Long::sum);
                events++;
            }
        }
        assertEquals(events, manifest.count("events"));
        assertEquals(raw, manifest.counts("raw."));
        Map<String, Long> types = new TreeMap<>();
        Matcher declarations = DECLARATION.matcher(text);
        while (declarations.find()) {
            types.merge(declarations.group(1), 1L, Long::sum);
        }
        assertEquals(types, manifest.counts("type.occurrences."));
        long lines = text.chars().filter(c -> c == '\n').count() + (text.endsWith("\n") ? 0 : 1);
        assertEquals(lines, manifest.count("lines"));

        assertTrue(manifest.samples().size() >= Manifest.SAMPLE_POINTS);
        assertTrue(manifest.samples().stream().anyMatch(Manifest.Sample::crossesBlock));
        for (Manifest.Sample sample : manifest.samples()) {
            byte[] event = Arrays.copyOfRange(content, (int) sample.startByte(), (int) sample.endByte());
            assertEquals(sample.sha256(), HexFormat.of().formatHex(Hashing.sha256().digest(event)));
            long before = text.substring(0, (int) sample.startByte()).chars().filter(c -> c == '\n').count();
            assertEquals(before + 1, sample.startLine());
        }
    }

    @Test
    void repeatsBytesAndManifestForTheSameSeedOnly() throws IOException {
        Path first = directory.resolve("a");
        Path second = directory.resolve("b");
        Path other = directory.resolve("c");
        CorpusGenerator.generate(first, Variant.STACKS, 1, 300_000, null).write(directory.resolve("a.manifest"));
        CorpusGenerator.generate(second, Variant.STACKS, 1, 300_000, null).write(directory.resolve("b.manifest"));
        Manifest different = CorpusGenerator.generate(other, Variant.STACKS, 2, 300_000, null);
        assertEquals(-1, Files.mismatch(first, second));
        assertArrayEquals(Files.readAllBytes(directory.resolve("a.manifest")),
                Files.readAllBytes(directory.resolve("b.manifest")));
        assertNotEquals(-1, Files.mismatch(first, other));

        Manifest read = Manifest.read(directory.resolve("a.manifest"));
        read.write(directory.resolve("copy.manifest"));
        assertEquals(-1, Files.mismatch(directory.resolve("a.manifest"), directory.resolve("copy.manifest")));
        assertNotEquals(read.value("corpus.sha256"), different.value("corpus.sha256"));
    }

    /** Guards CorpusGenerator.VERSION: if this digest changes, the version must change too. */
    @Test
    void versionOneProducesTheRecordedBytes() throws IOException {
        Manifest manifest = CorpusGenerator.generate(directory.resolve("golden"), Variant.PHYSICAL, 42, 100_000, null);
        assertEquals(1, CorpusGenerator.VERSION);
        assertEquals("5bc519a6483f08703d7fe96a07b873e38b9138da2788bcffcae6c527b79db635", manifest.value("corpus.sha256"));
    }
}
