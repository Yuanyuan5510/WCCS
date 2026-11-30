/*
 * Command-line fixed-vector emitter for the Java FFM binding.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Prints the same "indices:" line as the other bindings so the sequence can
 * be fed to tests/run_cross_lang.py, plus the digest used by JUnit.
 */
package io.github.yuanyuan5510.wccs;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

public final class VectorMain {
    private static final String EXPECTED =
        "30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68";

    private VectorMain() {}

    public static void main(String[] args) throws Exception {
        long[] w = new long[10];
        Arrays.fill(w, 1L);
        int[] out = new int[100];
        try (Wccs c = new Wccs(w, 3, 0, 0, 1000, 42, 0)) {
            if (c.sampleBatch(out) != 100) {
                throw new AssertionError("batch did not produce 100 draws");
            }
        }
        byte[] seq = new byte[100];
        StringBuilder line = new StringBuilder("indices:");
        for (int i = 0; i < 100; ++i) {
            seq[i] = (byte) out[i];
            line.append(' ').append(out[i]);
        }
        String hex = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(seq));
        System.out.println(line);
        System.out.println("sha256: " + hex);
        if (!EXPECTED.equals(hex)) {
            System.err.println("ERROR: digest does not match the C reference vector");
            System.exit(1);
        }
    }
}
