/*
 * On-device fixed-vector test (run with a connected device / emulator).
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.yuanyuan5510.wccs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.security.MessageDigest;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class WccsInstrumentedTest {
    private static final String EXPECTED =
        "30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68";

    private static String hex(byte[] b) {
        char[] d = "0123456789abcdef".toCharArray();
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(d[(x >> 4) & 0xf]).append(d[x & 0xf]);
        return sb.toString();
    }

    @Test
    public void fixedVectorMatchesCReference() throws Exception {
        long[] w = new long[10];
        Arrays.fill(w, 1L);
        byte[] seq = new byte[100];
        try (Wccs c = new Wccs(w, 3, 0, 0, 1000, 42, 0)) {
            int[] out = new int[100];
            assertEquals(100, c.sampleBatch(out));
            for (int i = 0; i < 100; ++i) seq[i] = (byte) out[i];
        }
        assertEquals(EXPECTED,
            hex(MessageDigest.getInstance("SHA-256").digest(seq)));
    }

    @Test
    public void strictCooldownHasNoConsecutiveRepeats() {
        try (Wccs c = new Wccs(10, 1, 0, 0, 1000, 7, 1)) {
            int prev = c.sample();
            for (int i = 1; i < 200; ++i) {
                int cur = c.sample();
                assertTrue("L=1 consecutive repeat", cur != prev);
                prev = cur;
            }
        }
    }

    @Test
    public void closeIsIdempotent() {
        Wccs c = new Wccs(10, 3, 0, 0, 1000, 42, 0);
        c.sample();
        c.close();
        c.close();
    }
}
