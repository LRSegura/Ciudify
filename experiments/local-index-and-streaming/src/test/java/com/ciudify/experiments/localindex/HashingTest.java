package com.ciudify.experiments.localindex;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HashingTest {
    private static final byte[] ABC = {'a', 'b', 'c'};
    /** Published test vector for "abc" (FIPS 180-4). */
    private static final String ABC_SHA256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Test
    void matchesAPublishedVectorForTheStreamAndForEachBlock() {
        Hashing.StreamHasher hasher = new Hashing.StreamHasher(Hashing.Mode.GLOBAL_AND_BLOCKS, 3);
        hasher.update(ABC, 0, 1);
        hasher.update(ABC, 1, 2);
        assertEquals(ABC_SHA256, HexFormat.of().formatHex(hasher.complete()));
        assertEquals(1, hasher.digests().count());
        assertEquals(ABC_SHA256, HexFormat.of().formatHex(hasher.digests().digest(0)));
    }

    @Test
    void doesNotDependOnHowTheStreamIsSplit() {
        byte[] data = new byte[1000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i * 31);
        }
        for (int step : new int[] {1, 7, 64, 99, 1000}) {
            Hashing.StreamHasher hasher = new Hashing.StreamHasher(Hashing.Mode.GLOBAL_AND_BLOCKS, 64);
            for (int at = 0; at < data.length; at += step) {
                hasher.update(data, at, Math.min(step, data.length - at));
            }
            assertEquals(15, hasher.digests().count());
            assertEquals(960, hasher.digests().coveredBytes(), "the open block is not claimed");
            assertArrayEquals(Hashing.sha256().digest(data), hasher.complete());
            assertEquals(1000, hasher.digests().coveredBytes());
            assertArrayEquals(Hashing.sha256().digest(Arrays.copyOfRange(data, 960, 1000)),
                    hasher.digests().digest(15));
        }
    }

    @Test
    void refusesABlockAfterAPartialOne() {
        Hashing.BlockDigests digests = new Hashing.BlockDigests(4);
        digests.add(new byte[32], 3);
        assertThrows(IllegalStateException.class, () -> digests.add(new byte[32], 4));
    }

    @Test
    void coversMoreThanTwoGibibytesWithLongArithmetic() {
        Hashing.BlockDigests digests = new Hashing.BlockDigests(1 << 20);
        for (int i = 0; i < 5000; i++) {
            digests.add(new byte[32], 1 << 20);
        }
        assertEquals(5000L << 20, digests.coveredBytes());
    }
}
