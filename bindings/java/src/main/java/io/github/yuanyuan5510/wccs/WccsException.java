/*
 * Stable WCCS error codes, mirrored from include/wccs.h (append only).
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.yuanyuan5510.wccs;

/** A stable WCCS C ABI error code raised as a Java exception. */
public final class WccsException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public static final int OK = 0;
    public static final int E_INVAL = 1;
    public static final int E_NOMEM = 2;
    public static final int E_OVERFLOW = 3;
    public static final int E_EMPTY = 4;
    public static final int E_NULL = 5;
    public static final int E_STATE = 6;
    public static final int E_STREAM_CONFLICT = 7;

    private static final String[] MESSAGES = {
        "OK", "invalid argument", "out of memory", "weight sum overflow",
        "all dynamic weights are zero", "null context", "internal state error",
        "duplicate live (seed, stream_id)"
    };

    private final int code;

    public WccsException(int code) {
        super("wccs error " + code + ": " + messageFor(code));
        this.code = code;
    }

    public int code() { return code; }

    private static String messageFor(int code) {
        if (code >= 0 && code < MESSAGES.length) return MESSAGES[code];
        return "unknown error";
    }
}
