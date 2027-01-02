package com.ciudify.experiments.localindex;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/** Shared helpers. Fixture text is invented; expectations live in the tests, written by hand. */
final class Fixtures {
    private static PrivateWorkspace workspace;

    private Fixtures() {
    }

    static byte[] load(String name) {
        try (InputStream in = Fixtures.class.getResourceAsStream("/fixtures/" + name + ".fixture")) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One workspace per test process, because the SQLite scratch directory is global to the process. */
    static synchronized PrivateWorkspace workspace() throws IOException {
        if (workspace == null) {
            Path parent = Files.createTempDirectory("ciudify-p11-it");
            PrivateWorkspace created = PrivateWorkspace.open(parent.resolve("workspace"));
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    created.delete();
                    Files.delete(parent);
                } catch (IOException e) {
                    System.err.println("The test workspace was not deleted: " + e);
                }
            }));
            workspace = created;
        }
        return workspace;
    }

    static Path write(Path directory, String name, byte[] content) throws IOException {
        return Files.write(directory.resolve(name), content, StandardOpenOption.CREATE_NEW);
    }

    record Line(long number, long start, long end, String text, boolean truncated) {
    }

    static LineScanner.Sink collect(List<Line> lines) {
        return (number, start, end, text, offset, length, truncated) -> lines.add(
                new Line(number, start, end, new String(text, offset, length, java.nio.charset.StandardCharsets.UTF_8),
                        truncated));
    }

    /** Scans in memory, in chunks of the given size, without touching the filesystem. */
    static List<Line> scan(byte[] content, int chunk, int prefixLimit, long firstByte) throws IOException {
        List<Line> lines = new ArrayList<>();
        LineScanner scanner = new LineScanner(collect(lines), prefixLimit, firstByte);
        feed(scanner, content, chunk);
        return lines;
    }

    static ReferenceIndex recognize(byte[] content, int chunk) throws IOException {
        ReferenceIndex index = new ReferenceIndex();
        SyntheticRecognizer recognizer = new SyntheticRecognizer(index, Encoding.UTF_8);
        feed(new LineScanner(recognizer, 64 * 1024, 0), content, chunk);
        recognizer.endOfRevision();
        return index;
    }

    private static void feed(LineScanner scanner, byte[] content, int chunk) throws IOException {
        byte[] reused = new byte[chunk];
        for (int at = 0; at < content.length; at += chunk) {
            int length = Math.min(chunk, content.length - at);
            System.arraycopy(content, at, reused, 0, length);
            scanner.feed(reused, 0, length);
        }
        scanner.finish();
    }
}
