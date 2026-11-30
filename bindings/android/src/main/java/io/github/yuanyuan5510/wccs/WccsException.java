/*
 * Stable WCCS error codes mirrored from include/wccs.h (append only).
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.yuanyuan5510.wccs;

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

    private final int code;

    public WccsException(int code, String message) {
        super("wccs error " + code + ": " + message);
        this.code = code;
    }

    public int code() { return code; }
}
