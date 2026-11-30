/*
 * Host-JVM fixed-vector verification for the Android JNI binding.
 * SPDX-License-Identifier: Apache-2.0
 *
 * This uses the exact same Wccs.java / WccsException.java / wccs_jni.c that
 * ship in the Prefab AAR; only the native library is built for the host JDK
 * instead of the Android NDK. tools/verify_android_jni.py drives it.
 */
package io.github.yuanyuan5510.wccs;

import java.security.MessageDigest;
import java.util.Arrays;

public final class VectorMain {
    private static final String EXPECTED =
        "30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68";

    private VectorMain() {}

    private static String hex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(digits[(b >> 4) & 0xf]).append(digits[b & 0xf]);
        }
        return sb.toString();
    }

    private static String digest(int[] values) throws Exception {
        byte[] seq = new byte[values.length];
        for (int i = 0; i < values.length; ++i) seq[i] = (byte) values[i];
        return hex(MessageDigest.getInstance("SHA-256").digest(seq));
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        long[] w = new long[10];
        Arrays.fill(w, 1L);

        int[] batched = new int[100];
        int[] singles = new int[100];
        try (Wccs a = new Wccs(w, 3, 0, 0, 1000, 42, 0)) {
            require(a.sampleBatch(batched) == 100, "batch produced 100 draws");
            require(a.step() == 100L, "step advanced by 100");
        }
        try (Wccs b = new Wccs(w, 3, 0, 0, 1000, 42, 0)) {
            for (int i = 0; i < singles.length; ++i) singles[i] = b.sample();
        }
        require(Arrays.equals(batched, singles), "batch equals single calls");

        String sha = digest(batched);
        StringBuilder line = new StringBuilder("indices:");
        for (int v : batched) line.append(' ').append(v);
        System.out.println(line);
        System.out.println("sha256: " + sha);
        require(EXPECTED.equals(sha), "digest matches C reference vector");

        // L=1 forbids consecutive repeats across the whole round boundary.
        try (Wccs c = new Wccs(10, 1, 0, 0, 1000, 7, 1)) {
            int prev = c.sample();
            for (int i = 1; i < 200; ++i) {
                int cur = c.sample();
                require(cur != prev, "L=1 consecutive repeat");
                prev = cur;
            }
        }

        require(Wccs.abiVersion() == 1, "ABI version 1");
        require("OK".equals(Wccs.errorString(0)), "error string mapping");

        int prevMode = Wccs.setStreamCheck(2);
        try {
            Wccs first = new Wccs(w, 3, 0, 0, 1000, 42, 0);
            try {
                new Wccs(w, 3, 0, 0, 1000, 42, 0);
                throw new AssertionError("duplicate live key was not rejected");
            } catch (WccsException ex) {
                require(ex.code() == WccsException.E_STREAM_CONFLICT,
                        "duplicate key error code 7");
            } finally {
                first.close();
            }
        } finally {
            Wccs.setStreamCheck(prevMode);
        }

        System.out.println("ANDROID_JNI_VECTOR_OK");
    }
}
