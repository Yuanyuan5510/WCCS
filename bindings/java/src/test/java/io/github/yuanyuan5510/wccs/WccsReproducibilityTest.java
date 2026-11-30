/*
 * Java FFM binding: reproducibility and lifecycle tests.
 * SPDX-License-Identifier: Apache-2.0
 *
 * The pinned digest is shared by every WCCS binding; see
 * tests/vectors/v1.txt and docs/CONTRACT.md section 7.
 */
package io.github.yuanyuan5510.wccs;

import static org.junit.jupiter.api.Assertions.*;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class WccsReproducibilityTest {

    static final String EXPECTED =
        "30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68";

    static final long[] W = new long[10];

    static {
        Arrays.fill(W, 1L);
    }

    private static String sha256(byte[] data) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    @Test
    void fixedVectorMatchesCReference() throws Exception {
        byte[] seq = new byte[100];
        try (Wccs c = new Wccs(W, 3, 0, 0, 1000, 42, 0)) {
            for (int i = 0; i < seq.length; ++i) {
                seq[i] = (byte) c.sample();
            }
            assertEquals(100, c.step());
        }
        assertEquals(EXPECTED, sha256(seq));
    }

    @Test
    void batchEqualsRepeatedSingleCalls() {
        int[] batched = new int[100];
        int[] singles = new int[100];
        // Sequential contexts: a duplicate live (seed, stream_id) is legal by
        // default but must not depend on the optional detector being off.
        try (Wccs a = new Wccs(W, 3, 0, 0, 1000, 42, 0)) {
            assertEquals(100, a.sampleBatch(batched));
        }
        try (Wccs b = new Wccs(W, 3, 0, 0, 1000, 42, 0)) {
            for (int i = 0; i < singles.length; ++i) singles[i] = b.sample();
        }
        assertArrayEquals(singles, batched);
    }

    @Test
    void batchIsBitIdenticalToVector() throws Exception {
        int[] out = new int[100];
        byte[] seq = new byte[100];
        try (Wccs c = new Wccs(W, 3, 0, 0, 1000, 42, 0)) {
            assertEquals(100, c.sampleBatch(out));
        }
        for (int i = 0; i < 100; ++i) seq[i] = (byte) out[i];
        assertEquals(EXPECTED, sha256(seq));
    }

    @Test
    void strictCooldownForbidsConsecutiveRepeats() {
        try (Wccs c = new Wccs(10, 1, 0, 0, 1000, 7, 1)) {
            int prev = c.sample();
            for (int i = 1; i < 200; ++i) {
                int cur = c.sample();
                assertNotEquals(prev, cur, "L=1 must never repeat consecutively");
                prev = cur;
            }
        }
    }

    @Test
    void abiIsVersionOne() {
        assertEquals(1, Wccs.abiVersion());
        assertEquals("OK", Wccs.errorString(0));
    }

    @Test
    void confinedArenaRejectsAccessFromAnotherThread() throws Exception {
        try (Wccs c = new Wccs(W, 3, 0, 0, 1000, 42, 0)) {
            AtomicReference<Throwable> caught = new AtomicReference<>();
            Thread t = new Thread(() -> {
                try {
                    c.sample();
                } catch (Throwable ex) {
                    caught.set(ex);
                }
            });
            t.start();
            t.join();
            assertNotNull(caught.get(), "Arena.ofConfined is single-threaded");
            assertTrue(caught.get() instanceof WrongThreadException
                    || caught.get() instanceof IllegalStateException
                    || caught.get() instanceof UnsupportedOperationException);
        }
    }

    @Test
    void closeIsIdempotentAndRejectsFurtherUse() {
        Wccs c = new Wccs(W, 3, 0, 0, 1000, 42, 0);
        c.sample();
        c.close();
        c.close();
        assertThrows(IllegalStateException.class, c::sample);
    }

    @Test
    void streamConflictDetectorIsOptIn() {
        int prev = Wccs.setStreamCheck(2);
        Wccs a = null;
        Wccs b = null;
        try {
            a = new Wccs(W, 3, 0, 0, 1000, 42, 0);
            WccsException ex = assertThrows(WccsException.class,
                () -> new Wccs(W, 3, 0, 0, 1000, 42, 0));
            assertEquals(WccsException.E_STREAM_CONFLICT, ex.code());
            b = new Wccs(W, 3, 0, 0, 1000, 42, 1); // distinct stream id is fine
            assertNotNull(b);
        } finally {
            if (b != null) b.close();
            if (a != null) a.close();
            Wccs.setStreamCheck(prev);
        }
    }
}
