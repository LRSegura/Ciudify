package com.ciudify.experiments.localindex;

/** Subset of the approved diagnostic codes (Parser 9.2, Query Engine 11.2) this experiment needs. */
public enum Code {
    ANALYSIS_CANCELLED,
    ENCODING_ERROR,
    INTERNAL_ERROR,
    INVALID_ARGUMENT,
    LIMIT_EXCEEDED,
    /** Evidence dimension of Query Engine 3.3: no integrity evidence covers the requested range. */
    NOT_AVAILABLE,
    PARTIAL_ANALYSIS_REQUIRES_ACK,
    QUERY_CANCELLED,
    READ_FAILED,
    RESOURCE_UNAVAILABLE,
    SOURCE_CHANGED,
    SOURCE_UNAVAILABLE,
    UNSUPPORTED_ENCODING,
    UNSUPPORTED_FIELD
}
