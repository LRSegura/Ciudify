package com.ciudify.experiments.localindex;

import org.sqlite.SQLiteException;

import java.io.IOException;
import java.sql.SQLException;

/** Index failure with an approved code. Messages from SQLite do not contain row data. */
public final class IndexException extends IOException {
    private static final long serialVersionUID = 1L;

    private final Code code;

    IndexException(Code code, String message) {
        super(message);
        this.code = code;
    }

    private IndexException(Code code, SQLException cause) {
        super(cause.getMessage(), cause);
        this.code = code;
    }

    static IndexException of(SQLException e) {
        return of(e, Code.QUERY_CANCELLED);
    }

    /** @param interrupted code for a statement stopped by a checkpoint */
    static IndexException of(SQLException e, Code interrupted) {
        Code code = Code.INTERNAL_ERROR;
        if (e instanceof SQLiteException sqlite) {
            code = switch (sqlite.getResultCode()) {
                case SQLITE_INTERRUPT -> interrupted;
                case SQLITE_FULL -> Code.RESOURCE_UNAVAILABLE;
                default -> sqlite.getResultCode().name().startsWith("SQLITE_IOERR")
                        ? Code.RESOURCE_UNAVAILABLE : Code.INTERNAL_ERROR;
            };
        }
        return new IndexException(code, e);
    }

    public Code code() {
        return code;
    }
}
