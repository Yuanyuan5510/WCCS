/*
 * WCCS Android / JNI Java binding.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Thin translation layer only. The RNG is the C core's PCG64
 * (wccs_new_default); no Java/Kotlin RNG ever touches the sampling path.
 * This class is deliberately plain Java 8 so it also runs on a host JVM for
 * the L2 verification in tools/verify_android_jni.py.
 */
package io.github.yuanyuan5510.wccs;

/** Owns one opaque {@code wccs_ctx}. Not thread-safe; one instance per thread. */
public final class Wccs implements AutoCloseable {

    static {
        System.loadLibrary("wccs");
    }

    private long handle;
    private boolean closed;

    public Wccs(long[] weights, int L, long betaQ, long alphaQ,
                int R, long seed, long streamId) {
        if (weights == null || weights.length == 0) {
            throw new IllegalArgumentException("weights must be non-empty");
        }
        this.handle = nativeCreate(weights, L, betaQ, alphaQ, R, seed, streamId);
        if (this.handle == 0) {
            throw new WccsException(WccsException.E_NOMEM, "context creation failed");
        }
    }

    /** Uniform weights of length {@code n}. */
    public Wccs(int n, int L, long betaQ, long alphaQ,
                int R, long seed, long streamId) {
        this(uniform(n), L, betaQ, alphaQ, R, seed, streamId);
    }

    private static long[] uniform(int n) {
        if (n <= 0) throw new IllegalArgumentException("n must be positive");
        long[] w = new long[n];
        java.util.Arrays.fill(w, 1L);
        return w;
    }

    private void ensureOpen() {
        if (closed || handle == 0) {
            throw new IllegalStateException("Wccs context is closed");
        }
    }

    public int sample() {
        ensureOpen();
        return nativeSample(handle);
    }

    /** One JNI boundary crossing for {@code count} core draws (1.0.3). */
    public int sampleBatch(int[] out, int offset, int count) {
        ensureOpen();
        if (out == null) throw new NullPointerException("out");
        if (offset < 0 || count < 0 || offset > out.length - count) {
            throw new IndexOutOfBoundsException("offset/count out of range");
        }
        if (count == 0) return 0;
        return nativeSampleBatch(handle, out, offset, count);
    }

    public int sampleBatch(int[] out) {
        return sampleBatch(out, 0, out.length);
    }

    public long step()  { ensureOpen(); return nativeStep(handle); }
    public long total() { ensureOpen(); return nativeTotal(handle); }

    public static int abiVersion() { return nativeAbiVersion(); }
    public static String errorString(int code) { return nativeErrorString(code); }
    public static int setStreamCheck(int mode) { return nativeSetStreamCheck(mode); }
    public static int streamCheckMode() { return nativeStreamCheckMode(); }

    /** Releases the C handle; idempotent. Never relies on GC/finalizers. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (handle != 0) {
            nativeFree(handle);
            handle = 0;
        }
    }

    private static native long nativeCreate(long[] weights, int L, long betaQ,
                                            long alphaQ, int R, long seed,
                                            long streamId);
    private static native int nativeSample(long handle);
    private static native int nativeSampleBatch(long handle, int[] out,
                                                int offset, int count);
    private static native void nativeFree(long handle);
    private static native long nativeStep(long handle);
    private static native long nativeTotal(long handle);
    private static native int nativeAbiVersion();
    private static native String nativeErrorString(int code);
    private static native int nativeSetStreamCheck(int mode);
    private static native int nativeStreamCheckMode();
}
