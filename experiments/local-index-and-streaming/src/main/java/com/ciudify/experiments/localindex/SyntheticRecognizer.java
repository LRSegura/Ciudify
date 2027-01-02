package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Metadata.EventRow;
import com.ciudify.experiments.localindex.Metadata.FragmentReason;
import com.ciudify.experiments.localindex.Metadata.FragmentRow;
import com.ciudify.experiments.localindex.Metadata.OccurrenceRow;
import com.ciudify.experiments.localindex.Metadata.Relation;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Arrays;

/**
 * Recognizes only the line shapes that the synthetic corpus and its fixtures contain. It feeds the index
 * experiment with coordinates that come from the bytes read, and it is not the Ciudify parser: there is
 * no profile detection, no exception declared inside a header and no general indentation analysis.
 */
final class SyntheticRecognizer implements LineScanner.Sink {
    private static final int MAX_DEPTH = 32;
    private static final byte[] CAUSED_BY = ascii("Caused by: ");
    private static final byte[] SUPPRESSED = ascii("Suppressed: ");
    private static final byte[] FRAME = ascii("at ");
    private static final byte[] ELISION = ascii("... ");

    private final Metadata.Sink sink;
    private final Charset charset;
    /** Index of the active occurrence at each indentation level, or -1. */
    private final int[] active = new int[MAX_DEPTH];

    private boolean inEvent;
    private boolean inFragment;
    private long ordinal;
    private long events;
    private long startByte;
    private long startLine;
    private long endByte;
    private long endLine;
    private FragmentReason reason;
    private Severity level;
    private String rawLevel;
    private Long localMillis;
    private String logger;
    private String thread;
    private int quality;
    private int occurrences;
    private OccurrenceRow pending;
    private boolean first;

    SyntheticRecognizer(Metadata.Sink sink, Encoding encoding) {
        this.sink = sink;
        this.charset = encoding.charset();
    }

    private static byte[] ascii(String text) {
        return text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }

    @Override
    public void line(long number, long start, long end, byte[] text, int offset, int length, boolean truncated)
            throws IOException {
        int limit = offset + length;
        if (LocalTimestamp.hasShape(text, offset, limit)) {
            closeSegment();
            if (!openEvent(number, start, text, offset, limit)) {
                openFragment(number, start,
                        truncated ? FragmentReason.HEADER_LIMIT_REACHED : FragmentReason.MALFORMED_HEADER);
            }
        } else if (isForeignHeader(text, offset, limit)) {
            closeSegment();
            openFragment(number, start, FragmentReason.FOREIGN_HEADER);
        } else if (inEvent) {
            continuation(number, start, end, text, offset, limit);
        } else if (!inFragment) {
            openFragment(number, start, FragmentReason.UNASSIGNED_PREFIX);
        }
        endByte = end;
        endLine = number;
    }

    /** Normal end of the revision closes the open segment. After a partial read it must not be called. */
    void endOfRevision() throws IOException {
        closeSegment();
    }

    long finalizedEvents() {
        return events;
    }

    private void closeSegment() throws IOException {
        if (inEvent) {
            pending = null;
            sink.event(new EventRow(ordinal, startByte, endByte, startLine, endLine, level, rawLevel, localMillis,
                    logger, thread, quality));
            events++;
        } else if (inFragment) {
            sink.fragment(new FragmentRow(startByte, endByte, startLine, endLine, reason));
        }
        inEvent = false;
        inFragment = false;
    }

    private void openFragment(long number, long start, FragmentReason why) {
        inFragment = true;
        reason = why;
        startByte = start;
        startLine = number;
    }

    /** TIMESTAMP LEVEL [LOGGER] (THREAD) MESSAGE, as in P-WILDFLY-TEXT-1. */
    private boolean openEvent(long number, long start, byte[] text, int offset, int limit) {
        int at = skipBlanks(text, offset + LocalTimestamp.LENGTH, limit);
        int levelStart = at;
        while (at < limit && isLetter(text[at])) {
            at++;
        }
        int levelEnd = at;
        at = skipBlanks(text, at, limit);
        if (levelEnd == levelStart || at == levelEnd || at >= limit || text[at] != '[') {
            return false;
        }
        int loggerEnd = indexOf(text, at + 1, limit, ']');
        if (loggerEnd < 0) {
            return false;
        }
        int open = skipBlanks(text, loggerEnd + 1, limit);
        if (open == loggerEnd + 1 || open >= limit || text[open] != '(') {
            return false;
        }
        int threadEnd = indexOf(text, open + 1, limit, ')');
        if (threadEnd < 0) {
            return false;
        }
        rawLevel = new String(text, levelStart, levelEnd - levelStart, charset);
        level = Severity.normalize(rawLevel);
        logger = new String(text, at + 1, loggerEnd - at - 1, charset);
        thread = new String(text, open + 1, threadEnd - open - 1, charset);
        localMillis = LocalTimestamp.parse(text, offset);
        quality = (level == Severity.UNKNOWN ? Metadata.UNKNOWN_SEVERITY : 0)
                | (localMillis == null ? Metadata.INVALID_TIMESTAMP : 0);
        inEvent = true;
        ordinal = events + 1;
        startByte = start;
        startLine = number;
        occurrences = 0;
        pending = null;
        first = true;
        Arrays.fill(active, -1);
        return true;
    }

    private void continuation(long number, long start, long end, byte[] text, int offset, int limit)
            throws IOException {
        int at = offset;
        int tabs = 0;
        int spaces = 0;
        while (at < limit && (text[at] == '\t' || text[at] == ' ')) {
            if (text[at] == '\t') {
                tabs++;
            } else {
                spaces++;
            }
            at++;
        }
        int depth = Math.min(MAX_DEPTH - 1, tabs + spaces / 4);
        boolean caused = startsWith(text, at, limit, CAUSED_BY);
        boolean suppressed = !caused && startsWith(text, at, limit, SUPPRESSED);
        boolean structural = caused || suppressed || at > offset
                && (startsWith(text, at, limit, FRAME) || startsWith(text, at, limit, ELISION));
        if (pending != null) {
            if (structural) {
                report(pending, 0);
            }
            pending = null;
        }
        if (caused || suppressed) {
            int typeStart = at + (caused ? CAUSED_BY : SUPPRESSED).length;
            String type = type(text, typeStart, limit);
            int parentDepth = caused ? depth : depth - 1;
            int parent = parentDepth < 0 ? -1 : active[parentDepth];
            if (parent < 0) {
                quality |= Metadata.AMBIGUOUS_EXCEPTION_RELATION;
            }
            Relation relation = parent < 0 ? Relation.UNKNOWN : caused ? Relation.CAUSED_BY : Relation.SUPPRESSED;
            report(new OccurrenceRow(ordinal, occurrences, type, relation, parent < 0 ? null : parent,
                    start, end, number), depth);
        } else if (first && at == offset) {
            String type = type(text, at, limit);
            if (type != null) {
                pending = new OccurrenceRow(ordinal, occurrences, type, Relation.PRIMARY, null, start, end, number);
            }
        }
        if (at > offset && LocalTimestamp.hasShape(text, at, limit)) {
            quality |= Metadata.INDENTED_HEADER_CANDIDATE;
        }
        first = false;
    }

    private void report(OccurrenceRow row, int depth) throws IOException {
        sink.occurrence(row);
        active[depth] = occurrences++;
        Arrays.fill(active, depth + 1, MAX_DEPTH, -1);
    }

    /** A qualified Java name followed by ':' or the end of the line; null for anything else. */
    private String type(byte[] text, int from, int limit) {
        int at = from;
        boolean dot = false;
        while (at < limit && (isLetter(text[at]) || text[at] >= '0' && text[at] <= '9'
                || text[at] == '_' || text[at] == '$' || text[at] == '.')) {
            dot |= text[at] == '.';
            at++;
        }
        boolean delimited = at == limit || text[at] == ':';
        return dot && delimited && isLetter(text[from]) ? new String(text, from, at - from, charset) : null;
    }

    /** "[LEVEL] yyyy-MM-dd HH:mm:ss.SSS", the beginning of P-APP-TEXT-1. */
    private static boolean isForeignHeader(byte[] text, int offset, int limit) {
        if (offset >= limit || text[offset] != '[') {
            return false;
        }
        int close = indexOf(text, offset + 1, Math.min(limit, offset + 20), ']');
        return close > 0 && close + 2 < limit && text[close + 1] == ' '
                && LocalTimestamp.hasShape(text, close + 2, limit, (byte) '.');
    }

    private static int skipBlanks(byte[] text, int from, int limit) {
        int at = from;
        while (at < limit && (text[at] == ' ' || text[at] == '\t')) {
            at++;
        }
        return at;
    }

    private static int indexOf(byte[] text, int from, int limit, char wanted) {
        for (int at = from; at < limit; at++) {
            if (text[at] == wanted) {
                return at;
            }
        }
        return -1;
    }

    private static boolean startsWith(byte[] text, int at, int limit, byte[] marker) {
        return limit - at >= marker.length
                && Arrays.equals(text, at, at + marker.length, marker, 0, marker.length);
    }

    private static boolean isLetter(byte b) {
        return b >= 'a' && b <= 'z' || b >= 'A' && b <= 'Z';
    }
}
