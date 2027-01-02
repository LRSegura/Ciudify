package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Hashing.BlockDigests;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;

/**
 * Sequential bounded read of one static file: physical lines, strict decoding, digests and attributes
 * before and after. It never writes to the source and never keeps its content.
 */
public final class RevisionReader {
    public static final int DEFAULT_BUFFER_BYTES = 256 * 1024;
    /** Candidate prefix limit of Parser 10.1. */
    public static final int DEFAULT_PREFIX_BYTES = 64 * 1024;

    private RevisionReader() {
    }

    /** Coverage states of Parser 9.1 that a finished read can have. */
    public enum Status {
        COMPLETE_FOR_READ_REVISION, PARTIAL, CANCELLED, FAILED
    }

    /** @param encoding null to measure reading and hashing without line processing */
    public record Options(int bufferBytes, Hashing.Mode hashing, int blockBytes, Encoding encoding, int prefixBytes) {
        public Options {
            if (bufferBytes <= 0 || blockBytes <= 0 || prefixBytes <= 0) {
                throw new IllegalArgumentException("Budgets must be positive");
            }
        }

        public static Options defaults() {
            return new Options(DEFAULT_BUFFER_BYTES, Hashing.Mode.GLOBAL_AND_BLOCKS, Hashing.DEFAULT_BLOCK_BYTES,
                    Encoding.UTF_8, DEFAULT_PREFIX_BYTES);
        }

        public Options withBuffer(int bytes) {
            return new Options(bytes, hashing, blockBytes, encoding, prefixBytes);
        }

        public Options withEncoding(Encoding other) {
            return new Options(bufferBytes, hashing, blockBytes, other, prefixBytes);
        }
    }

    /**
     * @param code            null only for a complete read
     * @param observedBytes   bytes actually read from the source
     * @param finalizedBytes  end of the last finalized line; equals observedBytes for a complete read
     * @param errorOffset     first invalid byte for ENCODING_ERROR, otherwise -1
     * @param sha256          digest of the whole revision; null unless the read is complete
     * @param blocks          digests of demonstrably observed blocks; empty when the source changed
     * @param changed         names of the attributes that changed while reading
     */
    public record Result(Status status, Code code, SourceAttributes attributes, long observedBytes,
                         long finalizedBytes, long lines, int bomBytes, long errorOffset, byte[] sha256,
                         BlockDigests blocks, List<String> changed) {
        public boolean complete() {
            return status == Status.COMPLETE_FOR_READ_REVISION;
        }
    }

    static Result read(Path path, Options options, LineScanner.Sink sink, Checkpoint checkpoint) throws IOException {
        return read(path, ByteSource::file, options, sink, checkpoint);
    }

    /**
     * Source problems are reported in the result. An IOException thrown here comes from the sink, that
     * is, from our own index and not from the source.
     */
    static Result read(Path path, ByteSource.Opener opener, Options options, LineScanner.Sink sink,
                       Checkpoint checkpoint) throws IOException {
        SourceAttributes before;
        try {
            before = SourceAttributes.capture(path);
        } catch (IOException e) {
            return failed(codeOf(e), null, options);
        }
        if (!before.regularFile()) {
            return failed(Code.SOURCE_UNAVAILABLE, before, options);
        }
        Scan scan;
        try (ByteSource source = opener.open(path)) {
            scan = new Scan(options, sink, before.size());
            scan.run(source, checkpoint);
        } catch (SinkFailure e) {
            throw e.cause();
        } catch (IOException e) {
            return failed(codeOf(e), before, options);
        }
        return scan.finish(before, attributesAfter(path));
    }

    private static SourceAttributes attributesAfter(Path path) {
        try {
            return SourceAttributes.capture(path);
        } catch (IOException e) {
            return null;
        }
    }

    private static Result failed(Code code, SourceAttributes attributes, Options options) {
        return new Result(Status.FAILED, code, attributes, 0, 0, 0, 0, -1, null,
                new BlockDigests(options.blockBytes()), List.of());
    }

    static Code codeOf(IOException e) {
        return e instanceof NoSuchFileException || e instanceof AccessDeniedException
                ? Code.SOURCE_UNAVAILABLE : Code.READ_FAILED;
    }

    private static final class SourceFailure extends IOException {
        private static final long serialVersionUID = 1L;

        SourceFailure(IOException cause) {
            super(cause);
        }
    }

    private static final class SinkFailure extends IOException {
        private static final long serialVersionUID = 1L;

        SinkFailure(IOException cause) {
            super(cause);
        }

        IOException cause() {
            return (IOException) getCause();
        }
    }

    private static final class Scan {
        private final Options options;
        private final long expected;
        private final byte[] bytes;
        private final Hashing.StreamHasher hasher;
        private final Encoding.Validator validator;
        private final LineScanner.Sink sink;
        private LineScanner lines;
        private long position;
        private int bom;
        private long errorOffset = -1;
        private Code code;
        private Status status;

        Scan(Options options, LineScanner.Sink sink, long expected) {
            this.options = options;
            this.expected = expected;
            this.bytes = new byte[Encoding.Validator.MAX_PENDING + options.bufferBytes()];
            this.hasher = new Hashing.StreamHasher(options.hashing(), options.blockBytes());
            this.validator = options.encoding() == null ? null : new Encoding.Validator(options.encoding());
            this.sink = (number, start, end, text, offset, length, truncated) -> {
                try {
                    sink.line(number, start, end, text, offset, length, truncated);
                } catch (IOException e) {
                    throw new SinkFailure(e);
                }
            };
        }

        void run(ByteSource source, Checkpoint checkpoint) throws IOException {
            try {
                if (validator != null && !detectBom(source)) {
                    stop(Status.FAILED, Code.UNSUPPORTED_ENCODING);
                    return;
                }
                while (position < expected) {
                    checkpoint.reached(position);
                    int length = readChunk(source);
                    if (length == 0) {
                        // Shorter than the size captured at the start: truncated while reading.
                        stop(Status.FAILED, Code.SOURCE_CHANGED);
                        return;
                    }
                    if (!process(length)) {
                        stop(Status.PARTIAL, Code.ENCODING_ERROR);
                        return;
                    }
                }
                checkpoint.reached(position);
                if (lines != null) {
                    lines.finish();
                }
                status = Status.COMPLETE_FOR_READ_REVISION;
            } catch (Checkpoint.Cancelled e) {
                stop(Status.CANCELLED, Code.ANALYSIS_CANCELLED);
            } catch (SourceFailure e) {
                stop(Status.PARTIAL, Code.READ_FAILED);
            }
        }

        private boolean detectBom(ByteSource source) throws IOException {
            byte[] head = new byte[4];
            int length;
            try {
                length = ByteSource.readFully(source, ByteBuffer.wrap(head, 0, (int) Math.min(4, expected)), 0);
            } catch (IOException e) {
                throw new SourceFailure(e);
            }
            bom = Encoding.bomLength(head, length, options.encoding());
            if (bom < 0) {
                bom = 0;
                return false;
            }
            lines = new LineScanner(sink, options.prefixBytes(), bom);
            return true;
        }

        private int readChunk(ByteSource source) throws SourceFailure {
            int wanted = (int) Math.min(options.bufferBytes(), expected - position);
            try {
                return ByteSource.readFully(source,
                        ByteBuffer.wrap(bytes, Encoding.Validator.MAX_PENDING, wanted), position);
            } catch (IOException e) {
                throw new SourceFailure(e);
            }
        }

        /** Returns false at the first invalid sequence; lines completed before it are still emitted. */
        private boolean process(int length) throws IOException {
            int offset = Encoding.Validator.MAX_PENDING;
            long chunkStart = position;
            hasher.update(bytes, offset, length);
            position += length;
            if (validator == null) {
                return true;
            }
            int invalid = validator.validate(bytes, offset, length, position == expected);
            int valid = invalid < 0 ? offset + length : Math.max(invalid, offset);
            int from = offset + (int) Math.min(length, Math.max(0, bom - chunkStart));
            lines.feed(bytes, Math.min(from, valid), valid);
            if (invalid >= 0) {
                errorOffset = chunkStart + invalid - offset;
                return false;
            }
            return true;
        }

        private void stop(Status status, Code code) {
            this.status = status;
            this.code = code;
        }

        Result finish(SourceAttributes before, SourceAttributes after) {
            List<String> changed = after == null ? List.of("unavailable")
                    : before.differences(after, SourceAttributes.Policy.WITH_CHANGE_TIME);
            if (!changed.isEmpty() || code == Code.SOURCE_CHANGED) {
                // Nothing read from a source that moved under us can be used as evidence.
                return new Result(Status.FAILED, Code.SOURCE_CHANGED, before, position, 0, 0, bom, -1, null,
                        new BlockDigests(options.blockBytes()), changed);
            }
            boolean complete = status == Status.COMPLETE_FOR_READ_REVISION;
            byte[] global = complete ? hasher.complete() : null;
            long finalized = complete ? position : lines == null ? 0 : lines.finalizedBytes();
            return new Result(status, code, before, position, finalized, lines == null ? 0 : lines.lines(), bom,
                    errorOffset, global, hasher.digests(), changed);
        }
    }
}
