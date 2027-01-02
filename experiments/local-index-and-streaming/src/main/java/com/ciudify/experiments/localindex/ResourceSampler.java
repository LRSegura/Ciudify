package com.ciudify.experiments.localindex;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.OptionalLong;

/**
 * Peaks of this process, sampled every 20 ms. Heap includes garbage not collected yet. The RSS peak is the
 * kernel's own high-water mark (VmHWM), which includes JVM, native driver and SQLite memory, not page cache.
 * An empty value means that it could not be measured, also when only one sample was lost: it is never zero.
 */
final class ResourceSampler implements AutoCloseable {
    private static final int PERIOD_MILLIS = 20;

    private final Path process;
    private final Path scratch;
    private final Thread thread;
    private volatile boolean running = true;
    private Path sessionRoot;
    private long heapPeak;
    private OptionalLong filesPeak = OptionalLong.empty();
    private OptionalLong sortPeak = OptionalLong.empty();
    private OptionalLong diskPeak = OptionalLong.empty();
    private boolean rssReset;

    ResourceSampler(Path scratch) {
        this(Path.of("/proc/self"), scratch);
    }

    /** @param process directory with the Linux counters of this process */
    ResourceSampler(Path process, Path scratch) {
        this.process = process;
        this.scratch = scratch;
        thread = Thread.ofPlatform().daemon().name("resource-sampler").start(() -> {
            while (running) {
                sample();
                try {
                    Thread.sleep(PERIOD_MILLIS);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
    }

    /**
     * Starts a new stage: forgets the peaks and resets the RSS mark.
     *
     * @param newSessionRoot where to measure sessions, or null to measure no files
     */
    synchronized void reset(Path newSessionRoot) {
        System.gc();
        sessionRoot = newSessionRoot;
        heapPeak = 0;
        OptionalLong start = newSessionRoot == null ? OptionalLong.empty() : OptionalLong.of(0);
        filesPeak = start;
        sortPeak = start;
        diskPeak = start;
        try {
            Files.writeString(process.resolve("clear_refs"), "5", java.nio.file.StandardOpenOption.WRITE);
            rssReset = true;
        } catch (IOException e) {
            rssReset = false;
        }
    }

    private synchronized void sample() {
        heapPeak = Math.max(heapPeak, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
        if (sessionRoot != null) {
            OptionalLong files = sessionFiles(sessionRoot);
            OptionalLong sort = DiskBudget.liveScratch(process.resolve("fd"), scratch);
            filesPeak = max(filesPeak, files);
            sortPeak = max(sortPeak, sort);
            diskPeak = max(diskPeak, files.isEmpty() || sort.isEmpty() ? OptionalLong.empty()
                    : OptionalLong.of(files.getAsLong() + sort.getAsLong()));
        }
    }

    private static OptionalLong max(OptionalLong peak, OptionalLong value) {
        return peak.isEmpty() || value.isEmpty() ? OptionalLong.empty()
                : OptionalLong.of(Math.max(peak.getAsLong(), value.getAsLong()));
    }

    private static OptionalLong sessionFiles(Path root) {
        long total = 0;
        try (var sessions = Files.newDirectoryStream(root, "session-*")) {
            for (Path session : sessions) {
                try {
                    total += DiskBudget.filesSize(session);
                } catch (NoSuchFileException e) {
                    // A session can be deleted while it is measured.
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(total);
    }

    synchronized long heapPeak() {
        sample();
        return heapPeak;
    }

    /** Database, journal, WAL and SHM of every session. */
    synchronized OptionalLong filesPeak() {
        return filesPeak;
    }

    /** Temporary files of SQLite. */
    synchronized OptionalLong sortPeak() {
        return sortPeak;
    }

    /** Largest sum of both in the same sample, which can be less than the sum of their peaks. */
    synchronized OptionalLong diskPeak() {
        return diskPeak;
    }

    /** Kernel high-water mark of resident memory since the last reset. */
    synchronized OptionalLong rssPeak() {
        OptionalLong kiB = entry("status", "VmHWM");
        return rssReset && kiB.isPresent() ? OptionalLong.of(kiB.getAsLong() * 1024) : OptionalLong.empty();
    }

    /** Bytes this process caused to be fetched from storage so far: no change when the page cache served them. */
    OptionalLong storageBytesRead() {
        return entry("io", "read_bytes");
    }

    /** Empty when either end of the interval is unknown. */
    static OptionalLong difference(OptionalLong before, OptionalLong after) {
        return before.isEmpty() || after.isEmpty() ? OptionalLong.empty()
                : OptionalLong.of(after.getAsLong() - before.getAsLong());
    }

    private OptionalLong entry(String file, String name) {
        try {
            for (String line : Files.readAllLines(process.resolve(file))) {
                if (line.startsWith(name + ":")) {
                    return OptionalLong.of(Long.parseLong(line.replaceAll("[^0-9]", "")));
                }
            }
        } catch (IOException | NumberFormatException e) {
            return OptionalLong.empty();
        }
        return OptionalLong.empty();
    }

    @Override
    public void close() {
        running = false;
        thread.interrupt();
    }
}
