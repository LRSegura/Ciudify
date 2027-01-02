package com.ciudify.experiments.localindex;

import java.util.Locale;

/** Normalized severities and aliases of Parser 7.1. */
public enum Severity {
    TRACE, DEBUG, INFO, WARN, ERROR, FATAL, UNKNOWN;

    private static final Severity[] VALUES = values();

    public static Severity of(int ordinal) {
        return VALUES[ordinal];
    }

    public static Severity normalize(String rawLevel) {
        return switch (rawLevel.toUpperCase(Locale.ROOT)) {
            case "TRACE" -> TRACE;
            case "DEBUG" -> DEBUG;
            case "INFO" -> INFO;
            case "WARN", "WARNING" -> WARN;
            case "ERROR", "SEVERE" -> ERROR;
            case "FATAL" -> FATAL;
            default -> UNKNOWN;
        };
    }
}
