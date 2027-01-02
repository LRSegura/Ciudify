package com.ciudify.experiments.localindex;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;

/** "yyyy-MM-dd HH:mm:ss,SSS" as civil milliseconds. No zone is known, so no Instant is ever produced. */
final class LocalTimestamp {
    static final int LENGTH = 23;
    private static final String SHAPE = "dddd-dd-dd dd:dd:dd,ddd";

    private LocalTimestamp() {
    }

    static boolean hasShape(byte[] text, int from, int limit) {
        return hasShape(text, from, limit, (byte) ',');
    }

    static boolean hasShape(byte[] text, int from, int limit, byte fraction) {
        if (limit - from < LENGTH) {
            return false;
        }
        for (int i = 0; i < LENGTH; i++) {
            char expected = SHAPE.charAt(i);
            byte actual = text[from + i];
            boolean matches = expected == 'd' ? actual >= '0' && actual <= '9'
                    : expected == ',' ? actual == fraction : actual == expected;
            if (!matches) {
                return false;
            }
        }
        return true;
    }

    /** Returns null for an impossible date or time; it is never corrected. */
    static Long parse(byte[] text, int from) {
        int year = number(text, from, 4);
        int month = number(text, from + 5, 2);
        int day = number(text, from + 8, 2);
        int hour = number(text, from + 11, 2);
        int minute = number(text, from + 14, 2);
        int second = number(text, from + 17, 2);
        if (month < 1 || month > 12 || day < 1 || day > YearMonth.of(year, month).lengthOfMonth()
                || hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return millis(LocalDateTime.of(year, month, day, hour, minute, second)) + number(text, from + 20, 3);
    }

    /** UTC is used only as arithmetic on the civil timeline, not as an interpretation of the source. */
    static long millis(LocalDateTime local) {
        return local.toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    private static int number(byte[] text, int from, int digits) {
        int value = 0;
        for (int i = 0; i < digits; i++) {
            value = value * 10 + text[from + i] - '0';
        }
        return value;
    }
}
