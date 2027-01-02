package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Fixtures.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LineScannerTest {
    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 64})
    void locatesTheExampleOfParserSection42(int chunk) throws IOException {
        assertEquals(List.of(new Line(1, 0, 3, "a", false), new Line(2, 3, 5, "b", false),
                new Line(3, 5, 7, "ç", false)), Fixtures.scan(utf8("a\r\nb\nç"), chunk, 100, 0));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 64})
    void keepsIsolatedCarriageReturnsAndEmptyLines(int chunk) throws IOException {
        assertEquals(List.of(new Line(1, 0, 4, "a\rb", false), new Line(2, 4, 5, "", false),
                new Line(3, 5, 7, "", false), new Line(4, 7, 10, "\r", false), new Line(5, 10, 12, "c\r", false)),
                Fixtures.scan(utf8("a\rb\n\n\r\n\r\r\nc\r"), chunk, 100, 0));
    }

    @Test
    void doesNotInventALineAfterTheLastDelimiter() throws IOException {
        assertEquals(1, Fixtures.scan(utf8("only\n"), 64, 100, 0).size());
        assertEquals(List.of(), Fixtures.scan(new byte[0], 64, 100, 0));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 4, 5, 64})
    void boundsTheTextOfALongLineButNotItsSpan(int chunk) throws IOException {
        assertEquals(List.of(new Line(1, 0, 11, "0123", true), new Line(2, 11, 17, "abcd", false),
                new Line(3, 17, 18, "z", false)), Fixtures.scan(utf8("0123456789\nabcd\r\nz"), chunk, 4, 0));
    }

    @Test
    void usesLongOffsetsBeyondTwoGibibytes() throws IOException {
        long base = 5_000_000_000L;
        assertEquals(List.of(new Line(1, base, base + 2, "a", false), new Line(2, base + 2, base + 4, "b", false)),
                Fixtures.scan(utf8("a\nb\n"), 3, 100, base));
    }
}
