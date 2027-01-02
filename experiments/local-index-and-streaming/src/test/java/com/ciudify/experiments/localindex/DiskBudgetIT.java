package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.IndexSettings.Journal;
import com.ciudify.experiments.localindex.IndexSettings.Secondary;
import com.ciudify.experiments.localindex.IndexSettings.Synchronous;
import com.ciudify.experiments.localindex.Selection.Order;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The budget with real sorts of SQLite, and with simulated observations where the text says so. Here it looks at
 * every opportunity instead of every 20 ms, so that the result does not depend on the speed of the machine.
 */
class DiskBudgetIT {
    private static final long MARGIN = 64 * 1024;

    @TempDir
    Path directory;
    private Path source;
    private SourceAttributes before;

    @BeforeEach
    void generate() throws IOException {
        source = directory.resolve("corpus.fixture");
        CorpusGenerator.generate(source, CorpusGenerator.Variant.DENSE, 9, 4_000_000, null);
        before = SourceAttributes.capture(source);
    }

    /** A small cache makes SQLite sort on disk. A rollback journal keeps the other files close to the database. */
    private static IndexSettings settings(Secondary secondary) {
        return IndexSettings.defaults().withCache(64).withJournal(Journal.DELETE, Synchronous.NORMAL)
                .withSecondary(secondary);
    }

    private static Supplier<OptionalLong> real() throws IOException {
        Path scratch = Fixtures.workspace().scratchDirectory();
        return () -> DiskBudget.liveScratch(Path.of("/proc/self/fd"), scratch);
    }

    private AnalysisSession analyze(IndexSettings settings, Supplier<OptionalLong> scratch) throws IOException {
        return AnalysisSession.run(source, ByteSource::file, Fixtures.workspace(), RevisionReader.Options.defaults(),
                settings, false, Checkpoint.NONE, new DiskBudget.Probe(scratch, 0));
    }

    /** A distant page, because for a near one SQLite only keeps the rows it may return. */
    private static MetadataQueries.Answer<List<Metadata.EventRow>> far(AnalysisSession session) {
        return session.index().page(Selection.ALL, Order.LOCAL_TIME_DESC, 10, 30_000, false);
    }

    private void assertStopped(IndexSettings settings, Supplier<OptionalLong> scratch, String message)
            throws IOException {
        IndexException failure = assertThrows(IndexException.class, () -> analyze(settings, scratch).close());
        assertEquals(Code.RESOURCE_UNAVAILABLE, failure.code());
        assertEquals(message, failure.getMessage());
        assertEquals(List.of(), Fixtures.workspace().sessions());
        assertEquals(OptionalLong.of(0), real().get());
        assertEquals(List.of(), before.differences(SourceAttributes.capture(source),
                SourceAttributes.Policy.WITH_CHANGE_TIME));
    }

    /** Real sort files. Database and journal fit; with the sort of an index they do not. */
    @Test
    void aSortWhileBuildingAnIndexCountsAgainstTheBudget() throws IOException {
        IndexSettings settings = settings(Secondary.COMPOSITE);
        long files;
        long total;
        try (AnalysisSession session = analyze(settings, real())) {
            files = session.index().budget().filesPeak();
            total = session.index().budget().totalPeak();
            assertTrue(session.index().budget().scratchPeak() > 2 * MARGIN);
        }
        assertTrue(total > files + 2 * MARGIN, () -> total + " against " + files);
        assertStopped(settings.withBudget(files + MARGIN), real(), "Session disk budget exhausted");
        analyze(settings.withBudget(total), real()).close();
    }

    /** Real sort files. The index fits; the sort of one query does not, and other queries still work. */
    @Test
    void aSortOfAQueryCountsAgainstTheBudget() throws IOException {
        IndexSettings settings = settings(Secondary.NONE);
        long built;
        try (AnalysisSession session = analyze(settings, real())) {
            built = session.index().budget().totalPeak();
            assertEquals(10, far(session).value().size());
            assertTrue(session.index().budget().totalPeak() > built + 2 * MARGIN);
        }
        try (AnalysisSession session = analyze(settings.withBudget(built + MARGIN), real())) {
            var stopped = far(session);
            assertEquals(Code.RESOURCE_UNAVAILABLE, stopped.failure());
            assertNull(stopped.value());
            assertEquals(OptionalLong.of(0), real().get());
            assertNull(session.index().summary(false).failure());
            assertEquals(10, session.index().page(Selection.ALL, Order.SOURCE_ASC, 10, 0, false).value().size());
        }
        assertEquals(List.of(), Fixtures.workspace().sessions());
    }

    /** Simulated observations: temporary files that appear, and a system that does not show them. */
    @Test
    void stopsOnSimulatedScratchAndWhenItCannotBeMeasured() throws IOException {
        IndexSettings settings = settings(Secondary.COMPOSITE).withBudget(1_000_000_000);
        assertStopped(settings, () -> OptionalLong.of(1_000_000_000), "Session disk budget exhausted");
        assertStopped(settings, OptionalLong::empty, "Session disk use cannot be measured");

        boolean[] visible = {true};
        try (AnalysisSession session = analyze(settings, () -> visible[0] ? OptionalLong.of(0) : OptionalLong.empty())) {
            visible[0] = false;
            assertEquals(Code.RESOURCE_UNAVAILABLE,
                    far(session).failure());
            visible[0] = true;
            assertNull(far(session).failure());
        }
    }

    @Test
    void anObservationThatCannotBeMadeIsUnknownAndNotZero() throws Exception {
        Path scratch = Fixtures.workspace().scratchDirectory();
        assertEquals(OptionalLong.empty(), DiskBudget.liveScratch(directory.resolve("missing"), scratch));
        assertEquals(OptionalLong.empty(), ResourceSampler.difference(OptionalLong.empty(), OptionalLong.of(5)));
        assertEquals(OptionalLong.empty(), ResourceSampler.difference(OptionalLong.of(5), OptionalLong.empty()));
        assertEquals(OptionalLong.of(0), ResourceSampler.difference(OptionalLong.of(5), OptionalLong.of(5)));
        // A system without these counters.
        try (ResourceSampler sampler = new ResourceSampler(Files.createDirectory(directory.resolve("proc")), scratch)) {
            sampler.reset(Fixtures.workspace().root());
            assertTrue(sampler.heapPeak() > 0);
            assertEquals(OptionalLong.empty(), sampler.sortPeak());
            assertEquals(OptionalLong.empty(), sampler.diskPeak());
            assertEquals(OptionalLong.empty(), sampler.rssPeak());
            assertEquals(OptionalLong.empty(), sampler.storageBytesRead());
            assertEquals(OptionalLong.of(0), sampler.filesPeak());
        }
        try (ResourceSampler sampler = new ResourceSampler(scratch)) {
            sampler.reset(Fixtures.workspace().root());
            assertTrue(sampler.heapPeak() > 0);
            assertEquals(OptionalLong.of(0), sampler.diskPeak());
            assertTrue(sampler.rssPeak().orElseThrow() > 0);
            assertTrue(sampler.storageBytesRead().isPresent());
            sampler.reset(null);
            assertEquals(OptionalLong.empty(), sampler.filesPeak(), "not measured in this stage");
        }
    }
}
