package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.FragmentRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * SHA-256 over every field of every row, one digest per row kind. Comparing the digest written by the
 * generator with the one read back from the index checks millions of rows without keeping them in memory.
 */
public final class MetadataDigest implements Metadata.Sink {
    private final RowHash events = new RowHash();
    private final RowHash occurrences = new RowHash();
    private final RowHash fragments = new RowHash();

    @Override
    public void event(EventRow r) {
        events.add(r.ordinal()).add(r.startByte()).add(r.endByte()).add(r.startLine()).add(r.endLine())
                .add(r.level().ordinal()).add(r.rawLevel()).add(r.localMillis())
                .add(r.logger()).add(r.thread()).add(r.quality());
    }

    @Override
    public void occurrence(OccurrenceRow r) {
        occurrences.add(r.eventOrdinal()).add(r.index()).add(r.type()).add(r.relation().ordinal())
                .add(r.parent() == null ? null : Long.valueOf(r.parent()))
                .add(r.startByte()).add(r.endByte()).add(r.line());
    }

    @Override
    public void fragment(FragmentRow r) {
        fragments.add(r.startByte()).add(r.endByte()).add(r.startLine()).add(r.endLine()).add(r.reason().ordinal());
    }

    /** Finishes the three digests. Call it once. */
    public Result finish() throws IOException {
        return new Result(events.hex(), occurrences.hex(), fragments.hex());
    }

    public record Result(String events, String occurrences, String fragments) {
    }

    private static final class RowHash {
        private final MessageDigest digest = Hashing.sha256();
        private final byte[] buffer = new byte[8192];
        private int used;

        RowHash add(long value) {
            reserve(9);
            buffer[used++] = 1;
            putLong(value);
            return this;
        }

        RowHash add(Long value) {
            if (value == null) {
                reserve(1);
                buffer[used++] = 0;
                return this;
            }
            return add(value.longValue());
        }

        RowHash add(String value) {
            if (value == null) {
                return add((Long) null);
            }
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            add((long) bytes.length);
            if (bytes.length > buffer.length) {
                flush();
                digest.update(bytes);
            } else {
                reserve(bytes.length);
                System.arraycopy(bytes, 0, buffer, used, bytes.length);
                used += bytes.length;
            }
            return this;
        }

        private void putLong(long value) {
            for (int shift = 56; shift >= 0; shift -= 8) {
                buffer[used++] = (byte) (value >>> shift);
            }
        }

        private void reserve(int bytes) {
            if (used + bytes > buffer.length) {
                flush();
            }
        }

        private void flush() {
            digest.update(buffer, 0, used);
            used = 0;
        }

        String hex() {
            flush();
            return HexFormat.of().formatHex(digest.digest());
        }
    }
}
