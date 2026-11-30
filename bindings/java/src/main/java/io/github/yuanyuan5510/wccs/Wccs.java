/*
 * WCCS Java high-level binding (JDK 22+ Panama FFM).
 *
 * SPDX-License-Identifier: Apache-2.0
 *
 * Thin translation layer only: handle ownership, parameter marshalling and
 * error-to-exception mapping. All sampling logic and the PCG64 RNG live in
 * the C core (wccs_new_default), never in Java.
 */
package io.github.yuanyuan5510.wccs;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Objects;

/**
 * Owns exactly one opaque {@code wccs_ctx}. A single instance is
 * <b>not thread-safe</b>; use one instance (and one {@code stream_id}) per
 * thread, exactly as the C ABI requires.
 *
 * <p>Usage:</p>
 * <pre>{@code
 * long[] w = new long[10];
 * Arrays.fill(w, 1L);
 * try (Wccs c = new Wccs(w, 3, 0, 0, 1000, 42, 0)) {
 *     int idx = c.sample();
 * }
 * }</pre>
 */
public final class Wccs implements AutoCloseable {

    private final Arena arena;
    /** Allocated once and reused by every downcall (work1.md section 2.3). */
    private final MemorySegment errSeg;
    private MemorySegment ctx;
    private boolean closed;

    /**
     * @param weights  strictly positive base weights, length = n
     * @param L        cooldown window length (0 disables cooldown)
     * @param betaQ    Q32 cooldown factor; 0 = strict, 1 &lt;&lt; 32 = off
     * @param alphaQ   Q32 credit gain
     * @param R        credit rebuild period in samples (&gt;= 1)
     * @param seed     PCG64 seed, consumed only by the C core
     * @param streamId PCG64 stream id, consumed only by the C core
     */
    public Wccs(long[] weights, int L, long betaQ, long alphaQ,
                int R, long seed, long streamId) {
        Objects.requireNonNull(weights, "weights");
        if (weights.length == 0 || weights.length > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("weights length must be in [1, 2^31-1]");
        }

        this.arena = Arena.ofConfined();
        this.errSeg = arena.allocate(ValueLayout.JAVA_INT.byteSize(),
                                     ValueLayout.JAVA_INT.byteAlignment());
        MemorySegment wSeg = arena.allocateFrom(ValueLayout.JAVA_LONG, weights);

        MemorySegment handle = WccsFfi.newDefault(
            weights.length, wSeg, L, betaQ, alphaQ, R, seed, streamId, errSeg);
        int err = errSeg.get(ValueLayout.JAVA_INT, 0);
        if (err != 0 || handle == null || handle.address() == 0) {
            arena.close();
            throw new WccsException(err != 0 ? err : WccsException.E_NOMEM);
        }
        this.ctx = handle;
    }

    /** Convenience constructor for a uniform-weight sampler. */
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
        if (closed || ctx == null) {
            throw new IllegalStateException("Wccs context is closed");
        }
    }

    /** Draw one index. Throws {@link WccsException} on a core error. */
    public int sample() {
        ensureOpen();
        int idx = WccsFfi.sample(ctx, errSeg);
        int err = errSeg.get(ValueLayout.JAVA_INT, 0);
        if (err != 0) throw new WccsException(err);
        return idx;
    }

    /**
     * Draw up to {@code count} indices with a <b>single</b> FFM boundary
     * crossing (work1.md section 2.4). The C core's
     * {@code wccs_sample_batch} loops over {@code wccs_sample}, so the
     * sequence is bit-identical to {@code count} separate calls.
     *
     * @return the number of indices actually written
     */
    public int sampleBatch(int[] out, int offset, int count) {
        ensureOpen();
        Objects.requireNonNull(out, "out");
        if (offset < 0 || count < 0 || offset > out.length - count) {
            throw new IndexOutOfBoundsException("offset/count out of range");
        }
        if (count == 0) return 0;

        MemorySegment buf = arena.allocate(
            (long) count * Integer.BYTES, ValueLayout.JAVA_INT.byteAlignment());
        int done = WccsFfi.sampleBatch(ctx, buf, count, errSeg);
        for (int k = 0; k < done; ++k) {
            out[offset + k] = buf.get(ValueLayout.JAVA_INT, (long) k * Integer.BYTES);
        }
        int err = errSeg.get(ValueLayout.JAVA_INT, 0);
        if (err != 0) throw new WccsException(err);
        return done;
    }

    /** Convenience overload filling the whole array. */
    public int sampleBatch(int[] out) {
        return sampleBatch(out, 0, out.length);
    }

    public long step()      { ensureOpen(); return WccsFfi.step(ctx); }
    public long total()     { ensureOpen(); return WccsFfi.total(ctx); }
    public int lastError()  { ensureOpen(); return WccsFfi.lastError(ctx); }

    public static int abiVersion() { return WccsFfi.abiVersion(); }
    public static String errorString(int code) { return WccsFfi.errorString(code); }

    /** 0 = off (default), 1 = warn, 2 = reject duplicate live keys. */
    public static int setStreamCheck(int mode) { return WccsFfi.setStreamCheck(mode); }
    public static int streamCheckMode()        { return WccsFfi.streamCheckMode(); }

    /**
     * Releases the C handle first, then the FFM arena. The order is
     * mandatory (work1.md section 2.3) and this method is idempotent.
     */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (ctx != null) {
            WccsFfi.free(ctx);
            ctx = null;
        }
        arena.close();
    }
}
