package com.ciudify.experiments.localindex;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Explicit encodings of Parser 4.1. There is no automatic detection. */
public enum Encoding {
    UTF_8(StandardCharsets.UTF_8),
    ISO_8859_1(StandardCharsets.ISO_8859_1),
    WINDOWS_1252(Charset.forName("windows-1252"));

    private final Charset charset;

    Encoding(Charset charset) {
        this.charset = charset;
    }

    public Charset charset() {
        return charset;
    }

    CharsetDecoder strictDecoder() {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
    }

    /** Length of a UTF-8 BOM at byte zero; -1 for the BOM of an unsupported encoding. */
    static int bomLength(byte[] head, int length, Encoding encoding) {
        int b0 = length > 0 ? head[0] & 0xFF : -1;
        int b1 = length > 1 ? head[1] & 0xFF : -1;
        int b2 = length > 2 ? head[2] & 0xFF : -1;
        int b3 = length > 3 ? head[3] & 0xFF : -1;
        if (b0 == 0xFE && b1 == 0xFF || b0 == 0xFF && b1 == 0xFE || b0 == 0 && b1 == 0 && b2 == 0xFE && b3 == 0xFF) {
            return -1;
        }
        return encoding == UTF_8 && b0 == 0xEF && b1 == 0xBB && b2 == 0xBF ? 3 : 0;
    }

    /** Strict validation of a byte stream split at arbitrary positions, in constant memory. */
    static final class Validator {
        /** Longest incomplete sequence a chunk can leave behind. */
        static final int MAX_PENDING = 3;

        private final CharsetDecoder decoder;
        private final CharBuffer discarded = CharBuffer.allocate(8192);
        private final byte[] pending = new byte[MAX_PENDING];
        private int pendingLength;

        Validator(Encoding encoding) {
            decoder = encoding.strictDecoder();
        }

        /**
         * @param bytes  the chunk starts at {@code offset}, with at least MAX_PENDING writable bytes before it
         * @return index in {@code bytes} of the first invalid sequence, or -1. It can precede
         *         {@code offset} when the sequence began in the previous chunk.
         */
        int validate(byte[] bytes, int offset, int length, boolean last) {
            int start = offset - pendingLength;
            System.arraycopy(pending, 0, bytes, start, pendingLength);
            ByteBuffer in = ByteBuffer.wrap(bytes, start, pendingLength + length);
            CoderResult result;
            do {
                discarded.clear();
                result = decoder.decode(in, discarded, last);
                if (result.isError()) {
                    return in.position();
                }
            } while (result.isOverflow());
            pendingLength = in.remaining();
            in.get(pending, 0, pendingLength);
            return -1;
        }
    }
}
