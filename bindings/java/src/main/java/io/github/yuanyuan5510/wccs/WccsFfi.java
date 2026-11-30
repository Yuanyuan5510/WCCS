/*
 * WCCS Java FFM layer (JDK 22+, java.lang.foreign).
 *
 * SPDX-License-Identifier: Apache-2.0
 *
 * This is the ONLY place that describes the C ABI. It is a generated-style
 * snapshot: tools/check_java_ffi.py verifies the exported function names and
 * descriptor shapes against include/wccs.h, and tools/jextract_java.sh can
 * regenerate the official jextract bindings from the same header. Nothing
 * here implements WCCS logic: it is a pure downcall table.
 *
 * Deliberately absent: wccs_new() with an injected wccs_rng_t and the
 * wccs_pcg64_* helpers. Per work1.md section 5.1 the JVM must NOT own the
 * RNG; only wccs_new_default() is exposed so every Java caller is L2
 * reproducible against the other six bindings.
 */
package io.github.yuanyuan5510.wccs;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

final class WccsFfi {
    private WccsFfi() {}

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena LIB_ARENA = Arena.global();
    private static final SymbolLookup LIB = resolve();

    private static SymbolLookup resolve() {
        String p = System.getProperty("wccs.library");
        if (p == null || p.isBlank()) p = System.getenv("WCCS_LIBRARY_PATH");
        if (p != null && !p.isBlank()) {
            return SymbolLookup.libraryLookup(Path.of(p), LIB_ARENA);
        }
        // Fall back to a library already loaded on java.library.path.
        try {
            System.loadLibrary("wccs");
        } catch (UnsatisfiedLinkError ignored) {
            // Last resort: process-wide symbols (e.g. a statically linked host).
        }
        return SymbolLookup.loaderLookup().or(LINKER.defaultLookup());
    }

    private static MethodHandle downcall(String name, FunctionDescriptor fd) {
        MemorySegment sym = LIB.find(name).orElseThrow(() ->
            new UnsatisfiedLinkError("WCCS symbol '" + name + "' not found. "
                + "Build the C core and set WCCS_LIBRARY_PATH to the shared library."));
        return LINKER.downcallHandle(sym, fd);
    }

    /* ABI 1 descriptors. int32_t -> JAVA_INT, uint64_t -> JAVA_LONG,
     * pointers -> ADDRESS. Layouts are checked by tools/check_java_ffi.py. */
    private static final MethodHandle MH_NEW_DEFAULT = downcall("wccs_new_default",
        FunctionDescriptor.of(ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT,   /* n         */
            ValueLayout.ADDRESS,   /* w         */
            ValueLayout.JAVA_INT,   /* L         */
            ValueLayout.JAVA_LONG,  /* beta_q    */
            ValueLayout.JAVA_LONG,  /* alpha_q   */
            ValueLayout.JAVA_INT,   /* R         */
            ValueLayout.JAVA_LONG,  /* seed      */
            ValueLayout.JAVA_LONG,  /* stream_id */
            ValueLayout.ADDRESS)); /* err       */

    private static final MethodHandle MH_SAMPLE = downcall("wccs_sample",
        FunctionDescriptor.of(ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    private static final MethodHandle MH_SAMPLE_BATCH = downcall("wccs_sample_batch",
        FunctionDescriptor.of(ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

    private static final MethodHandle MH_FREE = downcall("wccs_free",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    private static final MethodHandle MH_ABI_VERSION = downcall("wccs_abi_version",
        FunctionDescriptor.of(ValueLayout.JAVA_INT));

    private static final MethodHandle MH_ERROR_STRING = downcall("wccs_error_string",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

    private static final MethodHandle MH_STEP = downcall("wccs_step",
        FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));

    private static final MethodHandle MH_TOTAL = downcall("wccs_total",
        FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));

    private static final MethodHandle MH_LAST_ERROR = downcall("wccs_last_error",
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

    private static final MethodHandle MH_STREAM_CHECK = downcall("wccs_stream_check",
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));

    private static final MethodHandle MH_STREAM_CHECK_MODE = downcall("wccs_stream_check_mode",
        FunctionDescriptor.of(ValueLayout.JAVA_INT));

    private static Object call(MethodHandle mh, Object... args) {
        try {
            return mh.invokeWithArguments(args);
        } catch (RuntimeException | Error e) {
            // WrongThreadException (confined Arena misuse) and other runtime
            // failures must reach the caller unchanged; wrapping them in
            // LinkageError would hide the documented cross-thread contract.
            throw e;
        } catch (Throwable t) {
            throw new LinkageError("WCCS FFM downcall failed", t);
        }
    }

    static MemorySegment newDefault(int n, MemorySegment w, int L, long betaQ,
                                    long alphaQ, int R, long seed, long streamId,
                                    MemorySegment err) {
        return (MemorySegment) call(MH_NEW_DEFAULT, n, w, L, betaQ, alphaQ,
                                    R, seed, streamId, err);
    }

    static int sample(MemorySegment ctx, MemorySegment err) {
        return (Integer) call(MH_SAMPLE, ctx, err);
    }

    static int sampleBatch(MemorySegment ctx, MemorySegment out, int count,
                           MemorySegment err) {
        return (Integer) call(MH_SAMPLE_BATCH, ctx, out, count, err);
    }

    static void free(MemorySegment ctx) {
        call(MH_FREE, ctx);
    }

    static int abiVersion() {
        return (Integer) call(MH_ABI_VERSION);
    }

    static String errorString(int code) {
        try {
            MemorySegment p = (MemorySegment) call(MH_ERROR_STRING, code);
            if (p == null || p.address() == 0) return "unknown error";
            return p.reinterpret(Long.MAX_VALUE).getString(0);
        } catch (RuntimeException ex) {
            return "unknown error";
        }
    }

    static long step(MemorySegment ctx)   { return (Long) call(MH_STEP, ctx); }
    static long total(MemorySegment ctx)  { return (Long) call(MH_TOTAL, ctx); }
    static int lastError(MemorySegment ctx) { return (Integer) call(MH_LAST_ERROR, ctx); }

    static int setStreamCheck(int mode) { return (Integer) call(MH_STREAM_CHECK, mode); }
    static int streamCheckMode()        { return (Integer) call(MH_STREAM_CHECK_MODE); }
}
