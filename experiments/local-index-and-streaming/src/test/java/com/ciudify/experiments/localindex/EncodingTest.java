package com.ciudify.experiments.localindex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EncodingTest {
    /** Offset of the first invalid sequence when the input is split every {@code chunk} bytes, or -1. */
    private static long firstError(byte[] input, int chunk, Encoding encoding) {
        Encoding.Validator validator = new Encoding.Validator(encoding);
        byte[] buffer = new byte[Encoding.Validator.MAX_PENDING + chunk];
        for (int at = 0; at < input.length; at += chunk) {
            int length = Math.min(chunk, input.length - at);
            System.arraycopy(input, at, buffer, Encoding.Validator.MAX_PENDING, length);
            int invalid = validator.validate(buffer, Encoding.Validator.MAX_PENDING, length,
                    at + length == input.length);
            if (invalid >= 0) {
                return at + invalid - Encoding.Validator.MAX_PENDING;
            }
        }
        return -1;
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 7, 100})
    void acceptsMultibyteTextAtAnyBoundary(int chunk) {
        assertEquals(-1, firstError("añ 数据 😀 z".getBytes(StandardCharsets.UTF_8), chunk, Encoding.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 7, 100})
    void locatesTheFirstInvalidSequence(int chunk) {
        HexFormat hex = HexFormat.of();
        assertEquals(2, firstError(hex.parseHex("6162ff63"), chunk, Encoding.UTF_8));
        // A three-byte sequence interrupted by ASCII, an overlong form and a surrogate.
        assertEquals(1, firstError(hex.parseHex("61e6956263"), chunk, Encoding.UTF_8));
        assertEquals(0, firstError(hex.parseHex("c0af61"), chunk, Encoding.UTF_8));
        assertEquals(1, firstError(hex.parseHex("61eda08061"), chunk, Encoding.UTF_8));
        // Cut by the end of the file.
        assertEquals(1, firstError(hex.parseHex("61f09f98"), chunk, Encoding.UTF_8));
    }

    @Test
    void decodesExplicitLegacyEncodingsStrictly() {
        byte[] latin = {'a', (byte) 0xF1, (byte) 0x81};
        assertEquals(1, firstError(latin, 2, Encoding.UTF_8));
        assertEquals(-1, firstError(latin, 2, Encoding.ISO_8859_1));
        assertEquals(2, firstError(latin, 2, Encoding.WINDOWS_1252));
    }

    @Test
    void distinguishesByteOrderMarks() {
        HexFormat hex = HexFormat.of();
        assertEquals(3, Encoding.bomLength(hex.parseHex("efbbbf61"), 4, Encoding.UTF_8));
        assertEquals(0, Encoding.bomLength(hex.parseHex("efbb"), 2, Encoding.UTF_8));
        assertEquals(-1, Encoding.bomLength(hex.parseHex("feff0061"), 4, Encoding.UTF_8));
        assertEquals(-1, Encoding.bomLength(hex.parseHex("fffe6100"), 4, Encoding.UTF_8));
        assertEquals(-1, Encoding.bomLength(hex.parseHex("0000feff"), 4, Encoding.UTF_8));
    }
}
