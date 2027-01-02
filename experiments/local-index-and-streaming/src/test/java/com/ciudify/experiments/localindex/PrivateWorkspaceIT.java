package com.ciudify.experiments.localindex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivateWorkspaceIT {
    @TempDir
    Path directory;

    @Test
    void createsOwnerOnlyDirectoriesAndRefusesForeignOnes() throws IOException {
        Path root = directory.resolve("work");
        PrivateWorkspace workspace = PrivateWorkspace.open(root);
        for (Path path : List.of(root, workspace.corpusDirectory(), workspace.scratchDirectory())) {
            assertEquals(PrivateWorkspace.DIRECTORY, Files.getPosixFilePermissions(path));
        }
        PrivateWorkspace.open(root);

        Path foreign = Files.createDirectory(directory.resolve("foreign"));
        Path file = Fixtures.write(foreign, "keep", new byte[] {1});
        assertThrows(IOException.class, () -> PrivateWorkspace.open(foreign));
        assertTrue(Files.exists(file));
    }

    @Test
    void isolatesSessionsAndDeletesOnlyItsOwn() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        Path outside = Fixtures.write(directory, "outside", new byte[] {1});
        try (PrivateWorkspace.Session first = workspace.newSession()) {
            PrivateWorkspace.Session second = workspace.newSession();
            Files.createSymbolicLink(second.directory().resolve("link"), outside);
            second.close();
            second.close();
            assertFalse(Files.exists(second.directory()));
            assertTrue(Files.exists(first.directory()));
            assertTrue(Files.exists(outside), "a link is removed, its target is not");
            assertEquals(0, workspace.deleteOrphans());
            assertThrows(IOException.class, workspace::delete);
        }
        workspace.delete();
        assertFalse(Files.exists(directory.resolve("work")));
    }

    /** Names, types, permissions, dates and content of everything under a directory. */
    static List<String> snapshot(Path root) throws IOException {
        try (var files = Files.walk(root)) {
            List<String> found = new ArrayList<>();
            for (Path file : files.sorted().toList()) {
                found.add(root.relativize(file) + " " + Files.readAttributes(file, "unix:mode,lastModifiedTime,size",
                        LinkOption.NOFOLLOW_LINKS) + " " + (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                        ? HexFormat.of().formatHex(Files.readAllBytes(file)) : ""));
            }
            return found;
        }
    }

    @Test
    void refusesLinksWrongTypesAndOpenPermissionsWithoutChangingThem() throws IOException {
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Fixtures.write(outside, "keep.fixture", new byte[] {1});
        for (String name : List.of("corpus", "scratch", "results")) {
            Path root = directory.resolve("linked-" + name);
            PrivateWorkspace.open(root);
            Files.delete(root.resolve(name));
            Files.createSymbolicLink(root.resolve(name), outside);
        }
        PrivateWorkspace.open(directory.resolve("open"));
        Files.setPosixFilePermissions(directory.resolve("open"), PosixFilePermissions.fromString("rwxr-xr-x"));
        PrivateWorkspace.open(directory.resolve("open-results"));
        Files.setPosixFilePermissions(directory.resolve("open-results/results"),
                PosixFilePermissions.fromString("rwxrwxrwx"));
        PrivateWorkspace.open(directory.resolve("linked-marker"));
        Files.delete(directory.resolve("linked-marker").resolve(PrivateWorkspace.MARKER));
        Files.createSymbolicLink(directory.resolve("linked-marker").resolve(PrivateWorkspace.MARKER),
                outside.resolve("keep.fixture"));
        PrivateWorkspace.open(directory.resolve("real"));
        Files.createSymbolicLink(directory.resolve("linked-root"), directory.resolve("real"));

        List<String> before = snapshot(directory);
        for (String name : List.of("linked-corpus", "linked-scratch", "linked-results", "open", "open-results",
                "linked-marker", "linked-root", "missing-parent/work")) {
            assertThrows(IOException.class, () -> PrivateWorkspace.open(directory.resolve(name)), name);
        }
        assertEquals(before, snapshot(directory));
    }

    @Test
    void refusesToDeleteWhatItDidNotCreateOrWhatIsInUse() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        Path result = workspace.newResultFile("scales");
        Path foreign = Fixtures.write(workspace.corpusDirectory(), "notes.txt", new byte[] {1});
        List<String> before = snapshot(workspace.root());
        assertThrows(IOException.class, workspace::delete);
        assertThrows(IOException.class, workspace::clean);
        assertEquals(before, snapshot(workspace.root()));
        Files.delete(foreign);

        PrivateWorkspace run = workspace.newRun();
        Closeable active = run.acquire();
        assertThrows(IOException.class, workspace::clean);
        assertTrue(Files.exists(run.root()));
        active.close();
        Fixtures.write(workspace.corpusDirectory(), "DENSE-1000.fixture", new byte[] {1});
        workspace.clean();
        assertFalse(Files.exists(run.root()));
        assertEquals(List.of(), workspace.runs());
        try (var corpus = Files.list(workspace.corpusDirectory())) {
            assertEquals(0, corpus.count());
        }
        assertTrue(Files.exists(result), "clean keeps the results");
        workspace.delete();
        assertFalse(Files.exists(workspace.root()));
    }

    @Test
    void refusesARunThatDoesNotFitTheDiskBudget() throws IOException {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        workspace.requireSpace(1, 1);
        assertThrows(IOException.class, () -> workspace.requireSpace(Long.MAX_VALUE / 2, 0));
    }

    /** Child process: holds one session until it is killed. */
    static final class Holder {
        public static void main(String[] args) throws IOException {
            PrivateWorkspace.Session session = PrivateWorkspace.open(Path.of(args[0])).newSession();
            System.out.println(session.directory().getFileName());
            System.in.read();
        }
    }

    /** Child process: tries to take the workspace and to delete abandoned sessions. */
    static final class Intruder {
        public static void main(String[] args) throws IOException {
            PrivateWorkspace workspace = PrivateWorkspace.open(Path.of(args[0]));
            String locked;
            try (Closeable lock = workspace.acquire()) {
                locked = "acquired";
            } catch (IOException e) {
                locked = "refused";
            }
            System.out.println(locked + " " + workspace.deleteOrphans());
        }
    }

    /** POSIX releases the locks of a process when it closes any descriptor of the locked file. */
    @Test
    void keepsItsLocksAfterCheckingThemAgain() throws Exception {
        PrivateWorkspace workspace = PrivateWorkspace.open(directory.resolve("work"));
        try (Closeable lock = workspace.acquire(); PrivateWorkspace.Session session = workspace.newSession()) {
            assertThrows(IOException.class, workspace::acquire);
            assertEquals(0, workspace.deleteOrphans());
            Process intruder = new ProcessBuilder(
                    Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                    System.getProperty("java.class.path"), Intruder.class.getName(), workspace.root().toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            assertEquals("refused 0", new String(intruder.getInputStream().readAllBytes()).strip());
            assertTrue(Files.exists(session.directory()));
        }
        workspace.acquire().close();
    }

    @Test
    void deletesTheSessionOfAKilledProcessButNotOfALiveOne() throws Exception {
        Path root = directory.resolve("work");
        PrivateWorkspace workspace = PrivateWorkspace.open(root);
        Process holder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), Holder.class.getName(), root.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (BufferedReader output = new BufferedReader(new InputStreamReader(holder.getInputStream()))) {
            Path session = root.resolve(output.readLine());
            assertEquals(0, workspace.deleteOrphans());
            assertTrue(Files.exists(session));
            holder.destroyForcibly().waitFor();
            assertTrue(Files.exists(session), "an abrupt end leaves private files behind");
            assertEquals(1, workspace.deleteOrphans());
            assertFalse(Files.exists(session));
        } finally {
            holder.destroyForcibly();
        }
    }
}
