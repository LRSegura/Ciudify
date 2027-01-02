package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.EvidenceReader.Evidence;
import com.ciudify.experiments.localindex.Fixtures.Line;
import com.ciudify.experiments.localindex.RevisionReader.Result;
import com.ciudify.experiments.localindex.RevisionReader.Status;
import com.ciudify.experiments.localindex.SourceAttributes.Policy;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real files. Changes happen at exact offsets through checkpoints and openers, never by racing. */
class SourceIntegrityIT {
    private static final int BLOCK = 64;
    private static final LineScanner.Sink IGNORE = (n, s, e, t, o, l, x) -> { };

    @TempDir
    Path directory;

    private static RevisionReader.Options options(int buffer) {
        return new RevisionReader.Options(buffer, Hashing.Mode.GLOBAL_AND_BLOCKS, BLOCK, Encoding.UTF_8, 1024);
    }

    private static byte[] numberedLines(int count) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            text.append("line ").append(i).append('\n');
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void overwrite(Path file, long offset, String text) throws IOException {
        try (RandomAccessFile access = new RandomAccessFile(file.toFile(), "rw")) {
            access.seek(offset);
            access.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    // ---------------------------------------------------------------- reading

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 5, 7, 4096})
    void locatesExactBytesWithBomMixedTerminatorsAndNoFinalNewline(int buffer) throws IOException {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] text = "uno\r\nseñal 😀\nx\ry\n\nfin".getBytes(StandardCharsets.UTF_8);
        byte[] content = Arrays.copyOf(bom, bom.length + text.length);
        System.arraycopy(text, 0, content, bom.length, text.length);
        Path file = Fixtures.write(directory, "bom.fixture", content);
        SourceAttributes before = SourceAttributes.capture(file);

        List<Line> lines = new ArrayList<>();
        Result result = RevisionReader.read(file, options(buffer), Fixtures.collect(lines), Checkpoint.NONE);

        assertEquals(Status.COMPLETE_FOR_READ_REVISION, result.status());
        assertEquals(3, result.bomBytes());
        assertEquals(content.length, result.observedBytes());
        assertEquals(List.of(new Line(1, 3, 8, "uno", false), new Line(2, 8, 20, "señal 😀", false),
                new Line(3, 20, 24, "x\ry", false), new Line(4, 24, 25, "", false),
                new Line(5, 25, 28, "fin", false)), lines);
        assertArrayEquals(Hashing.sha256().digest(content), result.sha256());
        assertEquals(List.of(), before.differences(SourceAttributes.capture(file), Policy.WITH_CHANGE_TIME));
        assertArrayEquals(content, Files.readAllBytes(file));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 4, 4096})
    void stopsAtTheSafeBoundaryBeforeInvalidUtf8(int buffer) throws IOException {
        Path file = Fixtures.write(directory, "invalid.fixture",
                new byte[] {'o', 'k', '\n', 'b', 'a', 'd', (byte) 0xC3, '(', '\n', 'z', '\n'});
        List<Line> lines = new ArrayList<>();
        Result result = RevisionReader.read(file, options(buffer), Fixtures.collect(lines), Checkpoint.NONE);
        assertEquals(Status.PARTIAL, result.status());
        assertEquals(Code.ENCODING_ERROR, result.code());
        assertEquals(6, result.errorOffset());
        assertEquals(3, result.finalizedBytes());
        assertEquals(List.of(new Line(1, 0, 3, "ok", false)), lines);
        assertNull(result.sha256());
    }

    @Test
    void readsExplicitLegacyEncodingsAndRejectsUnsupportedOnes() throws IOException {
        Path latin = Fixtures.write(directory, "latin.fixture", new byte[] {'a', (byte) 0xF1, 'o', '\n'});
        assertEquals(Code.ENCODING_ERROR, RevisionReader.read(latin, options(8), IGNORE, Checkpoint.NONE).code());
        for (Encoding encoding : List.of(Encoding.ISO_8859_1, Encoding.WINDOWS_1252)) {
            Result result = RevisionReader.read(latin, options(8).withEncoding(encoding), IGNORE, Checkpoint.NONE);
            assertTrue(result.complete());
            assertEquals(1, result.lines());
        }
        Path utf16 = Fixtures.write(directory, "utf16.fixture", "text\n".getBytes(StandardCharsets.UTF_16));
        Result rejected = RevisionReader.read(utf16, options(8), IGNORE, Checkpoint.NONE);
        assertEquals(Status.FAILED, rejected.status());
        assertEquals(Code.UNSUPPORTED_ENCODING, rejected.code());
    }

    @Test
    void readsEmptyAndBomOnlyFilesWithoutInventingLines() throws IOException {
        Path empty = Fixtures.write(directory, "empty.fixture", new byte[0]);
        Result result = RevisionReader.read(empty, options(8), IGNORE, Checkpoint.NONE);
        assertTrue(result.complete());
        assertEquals(0, result.lines());
        assertEquals(0, result.blocks().count());
        Path bom = Fixtures.write(directory, "bom.fixture", new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        assertEquals(0, RevisionReader.read(bom, options(2), IGNORE, Checkpoint.NONE).lines());
    }

    @Test
    void distinguishesMissingUnreadableAndNonRegularSources() throws IOException {
        assertEquals(Code.SOURCE_UNAVAILABLE, RevisionReader.read(directory.resolve("missing"), options(8), IGNORE,
                Checkpoint.NONE).code());
        assertEquals(Code.SOURCE_UNAVAILABLE, RevisionReader.read(directory, options(8), IGNORE,
                Checkpoint.NONE).code());
        Path secret = Fixtures.write(directory, "unreadable.fixture", numberedLines(3));
        Files.setPosixFilePermissions(secret, PosixFilePermissions.fromString("---------"));
        Assumptions.assumeFalse(Files.isReadable(secret), "A privileged user can read a file without permissions");
        assertEquals(Code.SOURCE_UNAVAILABLE, RevisionReader.read(secret, options(8), IGNORE, Checkpoint.NONE).code());
    }

    /** Simulated I/O error: a wrapper over the real file fails at an exact position. */
    @Test
    void keepsOnlyFinalizedCoverageAfterAnInjectedReadError() throws IOException {
        byte[] content = numberedLines(100);
        Path file = Fixtures.write(directory, "failing.fixture", content);
        List<Line> lines = new ArrayList<>();
        boolean[] closed = {false};
        Result result = RevisionReader.read(file, path -> new Wrapped(ByteSource.file(path)) {
            @Override
            public int read(ByteBuffer target, long position) throws IOException {
                if (position >= 200) {
                    throw new IOException("injected");
                }
                return super.read(target, position);
            }

            @Override
            public void close() throws IOException {
                closed[0] = true;
                super.close();
            }
        }, options(50), Fixtures.collect(lines), Checkpoint.NONE);

        assertEquals(Status.PARTIAL, result.status());
        assertEquals(Code.READ_FAILED, result.code());
        assertEquals(200, result.observedBytes());
        assertEquals(192, result.blocks().coveredBytes(), "three whole blocks of 64, not the open one");
        assertEquals(lines.getLast().end(), result.finalizedBytes());
        assertNull(result.sha256());
        assertTrue(closed[0]);

        EvidenceReader evidence = new EvidenceReader(file, result, Policy.BASIC, 1000);
        assertArrayEquals(Arrays.copyOfRange(content, 100, 192), evidence.read(100, 192).bytes());
        assertEquals(Code.NOT_AVAILABLE, evidence.read(100, 193).code());
    }

    @Test
    void cancelsAtACheckpointAndKeepsOnlyObservedCoverage() throws IOException {
        Path file = Fixtures.write(directory, "cancelled.fixture", numberedLines(100));
        Result result = RevisionReader.read(file, options(50), IGNORE, observed -> {
            if (observed >= 150) {
                throw new Checkpoint.Cancelled("test");
            }
        });
        assertEquals(Status.CANCELLED, result.status());
        assertEquals(Code.ANALYSIS_CANCELLED, result.code());
        assertEquals(150, result.observedBytes());
        assertEquals(128, result.blocks().coveredBytes());
        assertTrue(result.finalizedBytes() <= 150);
    }

    // ---------------------------------------------------------------- changes while reading

    @FunctionalInterface
    private interface Mutation {
        void apply(Path file) throws IOException;
    }

    private Result readWhile(Path file, Mutation mutation) throws IOException {
        boolean[] done = {false};
        return RevisionReader.read(file, options(50), IGNORE, observed -> {
            if (observed >= 100 && !done[0]) {
                done[0] = true;
                try {
                    mutation.apply(file);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
    }

    @Test
    void rejectsEveryChangeDetectedDuringTheRead() throws IOException {
        List<Mutation> mutations = List.of(
                file -> Files.write(file, new byte[] {'x'}, StandardOpenOption.APPEND),
                file -> {
                    try (var channel = Files.newByteChannel(file, StandardOpenOption.WRITE)) {
                        channel.truncate(120);
                    }
                },
                Files::delete,
                file -> {
                    Path other = Files.write(file.resolveSibling("other"), Files.readAllBytes(file));
                    Files.setLastModifiedTime(other, Files.getLastModifiedTime(file));
                    Files.move(other, file, StandardCopyOption.REPLACE_EXISTING);
                },
                file -> {
                    FileTime modified = Files.getLastModifiedTime(file);
                    overwrite(file, 10, "X");
                    Files.setLastModifiedTime(file, modified);
                });
        for (int i = 0; i < mutations.size(); i++) {
            Path file = Fixtures.write(directory, "moving-" + i + ".fixture", numberedLines(100));
            Result result = readWhile(file, mutations.get(i));
            assertEquals(Status.FAILED, result.status(), "mutation " + i);
            assertEquals(Code.SOURCE_CHANGED, result.code(), "mutation " + i);
            assertEquals(0, result.blocks().coveredBytes(), "no evidence survives mutation " + i);
            assertNull(result.sha256());
        }
    }

    // ---------------------------------------------------------------- evidence

    private record Analyzed(Path file, byte[] content, Result revision) {
        EvidenceReader evidence(Policy policy) {
            return new EvidenceReader(file, revision, policy, 1000);
        }
    }

    private Analyzed analyzed(String name) throws IOException {
        byte[] content = numberedLines(200);
        Path file = Fixtures.write(directory, name, content);
        return new Analyzed(file, content, RevisionReader.read(file, options(50), IGNORE, Checkpoint.NONE));
    }

    private static void assertRejected(Code code, Evidence evidence) {
        assertEquals(code, evidence.code());
        assertNull(evidence.bytes(), "no byte of another revision may be returned");
    }

    @Test
    void returnsExactVerifiedRangesReadingOnlyTheirBlocks() throws IOException {
        Analyzed a = analyzed("ranges.fixture");
        int size = a.content().length;
        long[][] ranges = {{0, 1}, {0, 64}, {63, 65}, {10, 200}, {128, 192}, {size - 1, size}, {size - 70, size}};
        for (long[] range : ranges) {
            Evidence evidence = a.evidence(Policy.WITH_CHANGE_TIME).read(range[0], range[1]);
            assertTrue(evidence.verified());
            assertArrayEquals(Arrays.copyOfRange(a.content(), (int) range[0], (int) range[1]), evidence.bytes());
            long blocks = (range[1] - 1) / BLOCK - range[0] / BLOCK + 1;
            assertEquals(blocks, evidence.blocksVerified());
            assertTrue(evidence.bytesRead() <= blocks * BLOCK);
        }
        EvidenceReader reader = a.evidence(Policy.BASIC);
        assertRejected(Code.NOT_AVAILABLE, reader.read(size - 1, size + 1));
        assertRejected(Code.LIMIT_EXCEEDED, reader.read(0, 1001));
        assertRejected(Code.INVALID_ARGUMENT, reader.read(5, 5));
        assertRejected(Code.INVALID_ARGUMENT, reader.read(-1, 5));
    }

    @Test
    void detectsAChangedBlockEvenWithSizeAndMtimeRestored() throws IOException {
        Analyzed a = analyzed("restored.fixture");
        FileTime modified = Files.getLastModifiedTime(a.file());
        overwrite(a.file(), 70, "X");
        Files.setLastModifiedTime(a.file(), modified);

        Evidence changed = a.evidence(Policy.BASIC).read(64, 66);
        assertRejected(Code.SOURCE_CHANGED, changed);
        assertEquals(List.of(), changed.changed(), "only the digest noticed");
        // Known limitation: with BASIC attributes a change in another block stays unnoticed...
        assertTrue(a.evidence(Policy.BASIC).read(0, 10).verified());
        assertArrayEquals(Arrays.copyOf(a.content(), 10), a.evidence(Policy.BASIC).read(0, 10).bytes());
        // ...while ctime, which this process cannot restore, reveals it without reading the block.
        Evidence byChangeTime = a.evidence(Policy.WITH_CHANGE_TIME).read(0, 10);
        assertRejected(Code.SOURCE_CHANGED, byChangeTime);
        assertEquals(List.of("changeTime"), byChangeTime.changed());
    }

    @Test
    void changeTimeAlsoRejectsAnUnmodifiedFileWhosePermissionsChanged() throws IOException {
        Analyzed a = analyzed("chmod.fixture");
        // Timestamps have the granularity of the kernel clock tick, so wait until it has visibly moved.
        FileTime before = (FileTime) Files.getAttribute(a.file(), "unix:ctime");
        do {
            Files.setPosixFilePermissions(a.file(), PosixFilePermissions.fromString("r--------"));
        } while (before.equals(Files.getAttribute(a.file(), "unix:ctime")));
        assertTrue(a.evidence(Policy.BASIC).read(0, 10).verified());
        assertRejected(Code.SOURCE_CHANGED, a.evidence(Policy.WITH_CHANGE_TIME).read(0, 10));
    }

    @Test
    void rejectsTruncatedReplacedAndMissingSources() throws IOException {
        Analyzed truncated = analyzed("truncated.fixture");
        try (var channel = Files.newByteChannel(truncated.file(), StandardOpenOption.WRITE)) {
            channel.truncate(100);
        }
        assertRejected(Code.SOURCE_CHANGED, truncated.evidence(Policy.BASIC).read(0, 10));

        Analyzed replaced = analyzed("replaced.fixture");
        Path copy = Fixtures.write(directory, "copy", replaced.content());
        Files.setLastModifiedTime(copy, Files.getLastModifiedTime(replaced.file()));
        Files.move(copy, replaced.file(), StandardCopyOption.REPLACE_EXISTING);
        Evidence evidence = replaced.evidence(Policy.BASIC).read(0, 10);
        assertRejected(Code.SOURCE_CHANGED, evidence);
        assertEquals(List.of("fileKey"), evidence.changed());

        Analyzed missing = analyzed("missing.fixture");
        Files.delete(missing.file());
        assertRejected(Code.SOURCE_UNAVAILABLE, missing.evidence(Policy.BASIC).read(0, 10));
    }

    /** The file changes after the attribute check, just before its bytes are read. */
    @Test
    void checksTheSameBytesItReturns() throws IOException {
        Analyzed a = analyzed("late.fixture");
        EvidenceReader reader = new EvidenceReader(a.file(), path -> {
            overwrite(path, 5, "X");
            return ByteSource.file(path);
        }, a.revision().attributes(), a.revision().blocks(), Policy.WITH_CHANGE_TIME, 1000);
        assertRejected(Code.SOURCE_CHANGED, reader.read(0, 10));

        EvidenceReader shrinking = new EvidenceReader(a.file(), path -> new Wrapped(ByteSource.file(path)) {
            @Override
            public int read(ByteBuffer target, long position) {
                return -1;
            }
        }, SourceAttributes.capture(a.file()), a.revision().blocks(), Policy.BASIC, 1000);
        assertRejected(Code.SOURCE_CHANGED, shrinking.read(0, 10));
    }

    @Test
    void reportsAnInjectedFailureAsUnverifiableAndNotAsAChange() throws IOException {
        Analyzed a = analyzed("broken.fixture");
        EvidenceReader reader = new EvidenceReader(a.file(), path -> new Wrapped(ByteSource.file(path)) {
            @Override
            public int read(ByteBuffer target, long position) throws IOException {
                throw new IOException("injected");
            }
        }, a.revision().attributes(), a.revision().blocks(), Policy.BASIC, 1000);
        assertRejected(Code.READ_FAILED, reader.read(0, 10));
    }

    /** A sparse file: 3 GiB of offsets, a few allocated blocks. Only the requested blocks are read. */
    @Test
    void retrievesEvidenceBeyondTwoGibibytes() throws IOException {
        long size = 3L << 30;
        int blockBytes = Hashing.DEFAULT_BLOCK_BYTES;
        Path file = directory.resolve("sparse.fixture");
        long at = size - 10;
        try (RandomAccessFile access = new RandomAccessFile(file.toFile(), "rw")) {
            access.setLength(size);
        }
        overwrite(file, at, "far\n");
        byte[] zeros = new byte[blockBytes];
        byte[] zeroDigest = Hashing.sha256().digest(zeros);
        Hashing.BlockDigests digests = new Hashing.BlockDigests(blockBytes);
        for (int i = 0; i < (size >> 20) - 1; i++) {
            digests.add(zeroDigest, blockBytes);
        }
        byte[] last = zeros.clone();
        System.arraycopy("far\n".getBytes(StandardCharsets.UTF_8), 0, last, blockBytes - 10, 4);
        digests.add(Hashing.sha256().digest(last), blockBytes);

        Evidence evidence = new EvidenceReader(file, ByteSource::file, SourceAttributes.capture(file), digests,
                Policy.BASIC, 1000).read(at, at + 4);
        assertEquals("far\n", new String(evidence.bytes(), StandardCharsets.UTF_8));
        assertEquals(1, evidence.blocksVerified());
        assertEquals(blockBytes, evidence.bytesRead());
    }

    private static class Wrapped implements ByteSource {
        private final ByteSource delegate;

        Wrapped(ByteSource delegate) {
            this.delegate = delegate;
        }

        @Override
        public int read(ByteBuffer target, long position) throws IOException {
            return delegate.read(target, position);
        }

        @Override
        public long size() throws IOException {
            return delegate.size();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
