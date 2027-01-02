package com.ciudify.experiments.localindex;

import java.io.IOException;

/**
 * Splits a byte stream into physical lines: LF and CRLF end a line, an isolated CR is content, and the
 * last delimiter does not create an empty line. A line of any length costs at most {@code prefixLimit}.
 */
final class LineScanner {
    /** Receives one physical line. The array is reused after the call returns. */
    interface Sink {
        /**
         * @param number     one-based line number
         * @param start      offset of the first byte
         * @param end        offset after the last byte, terminator included
         * @param text       content bytes without terminator, limited to the prefix budget
         * @param truncated  true when the content is longer than {@code length}
         */
        void line(long number, long start, long end, byte[] text, int offset, int length, boolean truncated)
                throws IOException;
    }

    private final Sink sink;
    private final int prefixLimit;
    private final byte[] carry;
    private int carryLength;
    private long lineStart;
    private long lineNumber = 1;
    private long position;
    private boolean previousWasCr;

    LineScanner(Sink sink, int prefixLimit, long firstByte) {
        this.sink = sink;
        this.prefixLimit = prefixLimit;
        this.carry = new byte[prefixLimit];
        this.lineStart = firstByte;
        this.position = firstByte;
    }

    /** Consumes bytes that immediately follow the ones already consumed. */
    void feed(byte[] bytes, int from, int to) throws IOException {
        int segment = from;
        for (int i = from; i < to; i++) {
            if (bytes[i] == '\n') {
                long end = position + (i - from) + 1;
                boolean crlf = i > from ? bytes[i - 1] == '\r' : previousWasCr;
                emit(bytes, segment, i, end, crlf ? 2 : 1);
                segment = i + 1;
            }
        }
        append(bytes, segment, to);
        if (to > from) {
            previousWasCr = bytes[to - 1] == '\r';
            position += to - from;
        }
    }

    /** Emits a last line without terminator, if there is one. */
    void finish() throws IOException {
        if (position > lineStart) {
            emit(carry, 0, 0, position, 0);
        }
    }

    long lines() {
        return lineNumber - 1;
    }

    /** Everything before this offset belongs to an emitted line. */
    long finalizedBytes() {
        return lineStart;
    }

    private void append(byte[] bytes, int from, int to) {
        int copied = Math.min(to - from, prefixLimit - carryLength);
        System.arraycopy(bytes, from, carry, carryLength, copied);
        carryLength += copied;
    }

    private void emit(byte[] bytes, int from, int lf, long end, int terminator) throws IOException {
        long content = end - lineStart - terminator;
        int length = (int) Math.min(content, prefixLimit);
        long start = lineStart;
        long number = lineNumber++;
        lineStart = end;
        if (carryLength == 0) {
            sink.line(number, start, end, bytes, from, length, content > length);
        } else {
            append(bytes, from, lf);
            carryLength = 0;
            sink.line(number, start, end, carry, 0, length, content > length);
        }
    }
}
