package com.ciudify.experiments.localindex;

import java.io.Closeable;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Owner-only working root for generated corpora, sessions, native scratch files and results. An existing path
 * is validated completely before anything is written to it. The marker only identifies the root: what one
 * invocation may delete is what it created under a unique name, or what {@link #delete} recognizes.
 */
public final class PrivateWorkspace {
    static final String MARKER = ".ciudify-p11-synthetic-workspace";
    private static final String SESSION_PREFIX = "session-";
    private static final String RUN_PREFIX = "run-";
    private static final String RESULTS = "results";
    private static final List<String> DIRECTORIES = List.of("corpus", "scratch", RESULTS);
    private static final String UUID_TEXT = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    /** Everything this experiment writes, relative to a root. A run is a root inside another one. */
    private static final Pattern OWN_CONTENT = Pattern.compile("(" + RUN_PREFIX + UUID_TEXT + "/)*("
            + RUN_PREFIX + UUID_TEXT + "|" + Pattern.quote(MARKER) + "|corpus|scratch|results"
            + "|corpus/[A-Z]+-\\d+\\.fixture(\\.manifest)?|scratch/(sqlite-|etilqs_)[^/]*|results/[\\w.-]+\\.tsv"
            + "|attempt-\\d+\\.(out|err)|" + SESSION_PREFIX + UUID_TEXT + "(/(session\\.lock|index\\.sqlite[^/]*))?)");
    private static final String LOCK = "session.lock";
    static final Set<PosixFilePermission> DIRECTORY = PosixFilePermissions.fromString("rwx------");
    static final Set<PosixFilePermission> FILE = PosixFilePermissions.fromString("rw-------");

    private final Path root;

    private PrivateWorkspace(Path root) {
        this.root = root;
    }

    /** Creates a new root, or reopens a valid one. Any other existing path is refused and left as it is. */
    public static PrivateWorkspace open(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        if (absolute.getParent() == null) {
            throw new IOException("The filesystem root cannot be a workspace");
        }
        // Links above the root are resolved once, and only the resolved path is used from here on.
        Path root = absolute.getParent().toRealPath().resolve(absolute.getFileName());
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            requireWorkspace(root);
        } else {
            createPrivateDirectory(root);
            createPrivateFile(root.resolve(MARKER));
        }
        for (String name : DIRECTORIES) {
            if (!Files.exists(root.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
                createPrivateDirectory(root.resolve(name));
            }
        }
        return new PrivateWorkspace(root);
    }

    /** Only reads. Permissions are never repaired, and a missing marker is never added. */
    private static void requireWorkspace(Path root) throws IOException {
        Path marker = root.resolve(MARKER);
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("The path exists and is not a P1.1 workspace");
        }
        requireOwned(root, DIRECTORY);
        requireOwned(marker, FILE);
        for (String name : DIRECTORIES) {
            Path directory = root.resolve(name);
            if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("The workspace entry '" + name + "' is not a directory");
                }
                requireOwned(directory, DIRECTORY);
            }
        }
    }

    private static void requireOwned(Path path, Set<PosixFilePermission> mode) throws IOException {
        requireMode(path, mode);
        // /proc/self belongs to the effective user of this process.
        if (!Files.getAttribute(path, "unix:uid", LinkOption.NOFOLLOW_LINKS)
                .equals(Files.getAttribute(Path.of("/proc/self/"), "unix:uid"))) {
            throw new IOException("The workspace belongs to another user");
        }
    }

    /** Exclusive use of the workspace until the result is closed. Refused while anyone else has it. */
    public Closeable acquire() throws IOException {
        Lock lock = Lock.tryAcquire(root.resolve(MARKER));
        if (lock == null) {
            throw new IOException("The workspace is in use by another run");
        }
        return lock;
    }

    /** A new workspace inside this one, with a unique name: whoever creates it owns everything in it. */
    public PrivateWorkspace newRun() throws IOException {
        return open(root.resolve(RUN_PREFIX + UUID.randomUUID()));
    }

    /** A new result file; an existing one is never reopened. */
    public Path newResultFile(String name) throws IOException {
        String time = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss").withZone(ZoneOffset.UTC).format(Instant.now());
        return createPrivateFile(root.resolve(RESULTS).resolve(
                name + "-" + time + "-" + UUID.randomUUID().toString().substring(0, 8) + ".tsv"));
    }

    public Path root() {
        return root;
    }

    public Path corpusDirectory() {
        return root.resolve("corpus");
    }

    /** Native library and SQLite temporary files. Both settings are global to the process. */
    public Path scratchDirectory() {
        return root.resolve("scratch");
    }

    /** Fails before a run that would leave less than {@code reserve} free bytes. */
    public void requireSpace(long estimate, long reserve) throws IOException {
        long usable = Files.getFileStore(root).getUsableSpace();
        if (usable - reserve < estimate) {
            throw new IOException("Disk budget: " + estimate + " bytes estimated, " + usable + " usable, "
                    + reserve + " reserved");
        }
    }

    public Session newSession() throws IOException {
        Path directory = root.resolve(SESSION_PREFIX + UUID.randomUUID());
        createPrivateDirectory(directory);
        try {
            Lock lock = Lock.tryAcquire(createPrivateFile(directory.resolve(LOCK)));
            return new Session(directory, Objects.requireNonNull(lock, "Nobody else knows a new session"));
        } catch (IOException | RuntimeException e) {
            try {
                deleteTree(directory);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    /** Deletes sessions left by a dead process and returns how many. Sessions in use are not touched. */
    public int deleteOrphans() throws IOException {
        int deleted = 0;
        for (Path directory : sessions()) {
            Path file = directory.resolve(LOCK);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            try (Lock lock = Lock.tryAcquire(file)) {
                if (lock != null) {
                    deleteTree(directory);
                    deleted++;
                }
            }
        }
        return deleted;
    }

    List<Path> sessions() throws IOException {
        return directories(SESSION_PREFIX);
    }

    List<Path> runs() throws IOException {
        return directories(RUN_PREFIX);
    }

    private List<Path> directories(String prefix) throws IOException {
        List<Path> found = new ArrayList<>();
        try (var entries = Files.newDirectoryStream(root, prefix + "*")) {
            for (Path entry : entries) {
                if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    found.add(entry);
                }
            }
        }
        return found;
    }

    /**
     * Deletes the whole workspace. Unknown content is refused before anything is deleted. A session or run in
     * use is refused too, although abandoned ones may already be gone by then.
     */
    public void delete() throws IOException {
        try (Closeable lock = acquire()) {
            deleteContents();
            deleteTree(root);
        }
    }

    /** Like {@link #delete}, but keeps the workspace and its result files. */
    public void clean() throws IOException {
        try (Closeable lock = acquire()) {
            deleteContents();
        }
    }

    private void deleteContents() throws IOException {
        requireWorkspace(root);
        requireOnlyOwnContent();
        for (Path run : runs()) {
            open(run).delete();
        }
        deleteOrphans();
        if (!sessions().isEmpty()) {
            throw new IOException("A session is still active");
        }
        for (String name : List.of("corpus", "scratch")) {
            deleteTree(root.resolve(name));
            createPrivateDirectory(root.resolve(name));
        }
    }

    private void requireOnlyOwnContent() throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            private void require(Path path, boolean expected) throws IOException {
                if (!expected || !path.equals(root) && !OWN_CONTENT.matcher(root.relativize(path).toString()).matches()) {
                    throw new IOException("The workspace contains something this experiment did not create");
                }
            }

            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
                    throws IOException {
                require(directory, true);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                require(file, attributes.isRegularFile());
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static Path createPrivateFile(Path path) throws IOException {
        FileAttribute<?> mode = PosixFilePermissions.asFileAttribute(FILE);
        Files.createFile(path, mode);
        requireMode(path, FILE);
        return path;
    }

    private static void createPrivateDirectory(Path path) throws IOException {
        FileAttribute<?> mode = PosixFilePermissions.asFileAttribute(DIRECTORY);
        Files.createDirectory(path, mode);
        requireMode(path, DIRECTORY);
    }

    static void requireMode(Path path, Set<PosixFilePermission> expected) throws IOException {
        if (!Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS).equals(expected)) {
            throw new IOException("Unexpected permissions in the private workspace");
        }
    }

    /** Symbolic links are deleted as links; their targets are never visited. */
    private static void deleteTree(Path directory) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException failure) throws IOException {
                if (failure != null) {
                    throw failure;
                }
                Files.delete(visited);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * An advisory lock on one file. POSIX drops every lock a process has on a file as soon as it closes any
     * descriptor of that file, so a file this process already holds is recognized without opening it again.
     */
    private static final class Lock implements Closeable {
        private static final Set<Path> HELD = ConcurrentHashMap.newKeySet();

        private final Path file;
        private final FileChannel channel;

        private Lock(Path file, FileChannel channel) {
            this.file = file;
            this.channel = channel;
        }

        /** Returns null when this process or another one holds it. */
        static Lock tryAcquire(Path file) throws IOException {
            if (!HELD.add(file)) {
                return null;
            }
            FileChannel channel = null;
            boolean acquired = false;
            try {
                Object before = key(file);
                channel = FileChannel.open(file, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                // A file replaced while it was being locked would protect nothing.
                acquired = channel.tryLock() != null && Objects.equals(before, key(file));
                return acquired ? new Lock(file, channel) : null;
            } finally {
                if (!acquired) {
                    try {
                        if (channel != null) {
                            channel.close();
                        }
                    } finally {
                        HELD.remove(file);
                    }
                }
            }
        }

        private static Object key(Path file) throws IOException {
            return Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).fileKey();
        }

        @Override
        public void close() throws IOException {
            if (channel.isOpen()) {
                try {
                    channel.close();
                } finally {
                    HELD.remove(file);
                }
            }
        }
    }

    /** One private directory, locked while it is in use and deleted on close. */
    public static final class Session implements Closeable {
        private final Path directory;
        private final Lock lock;
        private boolean closed;

        private Session(Path directory, Lock lock) {
            this.directory = directory;
            this.lock = lock;
        }

        public Path directory() {
            return directory;
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            try (lock) {
                deleteTree(directory);
            }
        }
    }
}
