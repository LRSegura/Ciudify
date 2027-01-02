package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.CorpusGenerator.Variant;
import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.RevisionReader.Options;
import com.ciudify.experiments.localindex.RevisionReader.Status;
import com.ciudify.experiments.localindex.SourceAttributes.Policy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reader, recognizer, index and evidence together, always against the generator's own expectations. */
class AnalysisSessionIT {
    @TempDir
    Path directory;

    private static AnalysisSession run(Path source, Options options, boolean keepPartial, Checkpoint checkpoint)
            throws IOException {
        return AnalysisSession.run(source, ByteSource::file, Fixtures.workspace(), options,
                IndexSettings.defaults().withRows(2_000, 100), keepPartial, checkpoint);
    }

    private static Checkpoint cancelAt(long offset) {
        return observed -> {
            if (observed >= offset) {
                throw new Checkpoint.Cancelled("test");
            }
        };
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    void everyStoredRowAndSampleMatchesTheGenerator(Variant variant) throws Exception {
        Path source = directory.resolve("corpus.fixture");
        // GIANT needs room for a 4 MiB line and a 40,000-frame event; the test heap is 128 MiB.
        long bytes = variant == Variant.GIANT ? 45_000_000 : 3_000_000;
        Manifest manifest = CorpusGenerator.generate(source, variant, 21, bytes, null);
        SourceAttributes before = SourceAttributes.capture(source);
        Path sessionDirectory;
        try (AnalysisSession session = run(source, Options.defaults(), false, Checkpoint.NONE)) {
            sessionDirectory = session.directory();
            RevisionReader.Result revision = session.revision();
            assertEquals(Status.COMPLETE_FOR_READ_REVISION, revision.status());
            assertEquals(manifest.value("corpus.sha256"), HexFormat.of().formatHex(revision.sha256()));
            assertEquals(manifest.count("lines"), revision.lines());
            assertEquals(manifest.rows(), session.index().contentDigest());
            assertEquals(manifest.value("corpus.sha256") + "/" + revision.blocks().count() + "/" + bytes,
                    SqliteDatabase.value(session.index().reader(), "SELECT lower(hex(sha256)) || '/'"
                            + " || (SELECT COUNT(*) FROM block_digest) || '/' || verifiable_bytes FROM revision"));

            EvidenceReader evidence = new EvidenceReader(source, revision, Policy.WITH_CHANGE_TIME, 8 << 20);
            for (Manifest.Sample sample : manifest.samples()) {
                EventRow event = session.index().event(sample.ordinal());
                byte[] bytesRead = evidence.read(event.startByte(), event.endByte()).bytes();
                assertEquals(sample.sha256(), HexFormat.of().formatHex(Hashing.sha256().digest(bytesRead)));
            }
        }
        assertFalse(Files.exists(sessionDirectory));
        assertEquals(List.of(), before.differences(SourceAttributes.capture(source), Policy.WITH_CHANGE_TIME));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 61, 4096, 1 << 20})
    void theBufferSizeDoesNotChangeTheResult(int buffer) throws IOException {
        Path source = directory.resolve("corpus.fixture");
        Manifest manifest = CorpusGenerator.generate(source, Variant.PHYSICAL, 4, 200_000, null);
        try (AnalysisSession session = run(source, Options.defaults().withBuffer(buffer), false, Checkpoint.NONE)) {
            assertEquals(manifest.rows(), session.index().contentDigest());
        }
    }

    @Test
    void aCancelledAnalysisKeepsOnlyFinalizedSegmentsAndVerifiableEvidence() throws IOException {
        Path source = directory.resolve("corpus.fixture");
        ReferenceIndex reference = new ReferenceIndex();
        CorpusGenerator.generate(source, Variant.STACKS, 8, 3_000_000, reference);
        byte[] content = Files.readAllBytes(source);
        try (AnalysisSession session = run(source, Options.defaults(), true, cancelAt(1_500_000))) {
            SqliteIndex index = session.index();
            RevisionReader.Result revision = session.revision();
            assertEquals(Status.CANCELLED, revision.status());

            var refused = index.summary(false);
            assertEquals(Code.PARTIAL_ANALYSIS_REQUIRES_ACK, refused.failure());
            var accepted = index.summary(true);
            assertEquals(Status.CANCELLED, accepted.coverage());

            // The event open at the stop is absent, not counted as finished.
            long events = accepted.value().events();
            EventRow last = index.event(events);
            assertTrue(last.endByte() <= revision.finalizedBytes());
            EventRow pending = reference.event(events + 1);
            assertTrue(pending == null || pending.endByte() > last.endByte());
            for (long ordinal = 1; ordinal <= events; ordinal++) {
                assertEquals(reference.event(ordinal), index.event(ordinal));
                assertEquals(reference.occurrences(ordinal, 100), index.occurrences(ordinal, 100));
            }
            assertEquals(List.of(), index.occurrences(events + 1, 10));

            EvidenceReader evidence = new EvidenceReader(source, revision, Policy.WITH_CHANGE_TIME, 1 << 20);
            assertEquals(1 << 20, revision.blocks().coveredBytes());
            EventRow first = index.event(1);
            assertArrayEquals(Arrays.copyOfRange(content, (int) first.startByte(), (int) first.endByte()),
                    evidence.read(first.startByte(), first.endByte()).bytes());
            assertEquals(Code.NOT_AVAILABLE, evidence.read(last.startByte(), last.endByte()).code(),
                    "indexed, but its block was never finalized");
        }
    }

    @Test
    void aCancelledAnalysisWithoutPartialResultsLeavesNothing() throws IOException {
        Path source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, Variant.DENSE, 8, 2_000_000, null);
        int sessions = Fixtures.workspace().sessions().size();
        try (AnalysisSession session = run(source, Options.defaults(), false, cancelAt(1_000_000))) {
            assertNull(session.index());
            assertEquals(Code.ANALYSIS_CANCELLED, session.revision().code());
            assertEquals(sessions, Fixtures.workspace().sessions().size());
        }
        // Cancelled while the secondary indexes are built: the read was complete, the snapshot is not.
        assertEquals(Code.ANALYSIS_CANCELLED, assertThrows(IndexException.class,
                () -> run(source, Options.defaults(), true, new Checkpoint() {
                    private long previous = -1;

                    @Override
                    public void reached(long observed) throws Cancelled {
                        if (observed < previous) {
                            throw new Cancelled("test");
                        }
                        previous = observed;
                    }
                })).code());
        assertEquals(sessions, Fixtures.workspace().sessions().size());
    }

    @Test
    void aSourceThatChangesWhileReadingIsNeverPublished() throws IOException {
        Path source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, Variant.DENSE, 8, 2_000_000, null);
        boolean[] changed = {false};
        try (AnalysisSession session = run(source, Options.defaults(), true, observed -> {
            if (observed >= 1_000_000 && !changed[0]) {
                changed[0] = true;
                try (RandomAccessFile file = new RandomAccessFile(source.toFile(), "rw")) {
                    file.write('X');
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        })) {
            assertNull(session.index());
            assertEquals(Code.SOURCE_CHANGED, session.revision().code());
        }
    }

    /** One 300 MB line, sparse on disk, with a heap of 128 MB. */
    @Test
    void aLineLargerThanTheHeapIsASpan() throws IOException {
        Path source = Fixtures.write(directory, "giant.fixture",
                "2026-01-15 10:00:00,000 INFO  [example.App] (w) ".getBytes(StandardCharsets.UTF_8));
        long size = 300_000_000;
        try (RandomAccessFile file = new RandomAccessFile(source.toFile(), "rw")) {
            file.setLength(size);
        }
        assertTrue(Runtime.getRuntime().maxMemory() < size);
        try (AnalysisSession session = run(source, Options.defaults(), false, Checkpoint.NONE)) {
            EventRow event = session.index().event(1);
            assertEquals(size, event.endByte());
            assertEquals(1, event.endLine());
            EvidenceReader evidence = new EvidenceReader(source, session.revision(), Policy.BASIC, 1 << 20);
            assertEquals(Code.LIMIT_EXCEEDED, evidence.read(event.startByte(), event.endByte()).code());
            var tail = evidence.read(size - 100, size);
            assertEquals(1, tail.blocksVerified());
            assertArrayEquals(new byte[100], tail.bytes());
        }
    }
}
