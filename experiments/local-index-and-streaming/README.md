# P1.1 experiment: reading, integrity and indexing

This module answers the questions of
[P1.1](../../docs/implementation/Ciudify-P1.1-Implementation-Plan.md). **It is not part of
the product**: Ciudify still cannot analyze logs. Nothing here is a contract, and no class
may move to a product module without its own review and tests. Results and recommendations
are in the [delivery report](../../docs/implementation/P1.1-Delivery-Report.md).

All data is synthetic, and the experiment makes no network connections. Only the benchmark
runner starts other processes: one JVM for each measurement and, in the `uncached` phase,
`sync` and `dd`.

## Build and test

Requires Linux and JDK 25. From the repository root:

```bash
./mvnw -B -ntp -Pp1.1 clean verify
```

Without `-Pp1.1`, Maven does not see this module. Unit tests (`*Test`) use no files.
Integration tests (`*IT`) use real files and SQLite in a private temporary directory, with a
heap of 128 MB, and delete it when they finish. One of them runs `run-benchmarks.sh` itself, so
Bash is also required, and about 1 GB free in the temporary directory.

## What is here

| Class | Purpose |
|---|---|
| `CorpusGenerator`, `Manifest` | Deterministic corpus of an exact size, and its known answers |
| `RevisionReader`, `LineScanner`, `Encoding` | Bounded sequential read: physical lines, strict decoding, cancellation |
| `Hashing`, `SourceAttributes`, `EvidenceReader` | Global and block digests, file identity, verified positional reads |
| `SyntheticRecognizer` | Recognizes only the lines the generator and the fixtures contain. **Not a parser** |
| `SqliteIndex`, `SqliteDatabase`, `IndexSettings` | Temporary metadata index and its settings |
| `ReferenceIndex` | Small in-memory oracle, limited to 50,000 rows |
| `PrivateWorkspace` | Owner-only directories, session locks and cleanup |
| `AnalysisSession` | Joins reader, recognizer and index for one source |
| `DiskBudget` | Disk control of one session, including the temporary files of SQLite |
| `Benchmark`, `ResourceSampler` | Measurements; every command also checks its results |
| `BenchmarkRunner`, `ResultSummary` | Runs the measurements in order; medians of the completed ones |

## Corpus

Parameters: variant, seed (`20270101` by default), exact bytes, and generator version 1. The
same parameters always produce the same bytes. The last 32 KB are padding events, which make
the exact size possible without changing the density of the rest.

| Variant | Content |
|---|---|
| `DENSE` | Short events; 2% with a short trace |
| `STACKS` | 30% with nested causes, suppressed exceptions and elisions; 10% with multiline lists |
| `TEMPORAL` | `DENSE` with 40% repeated, backwards or impossible timestamps |
| `PHYSICAL` | BOM, mixed CRLF and LF, multibyte text, isolated CR, no final terminator |
| `GIANT` | `DENSE` plus, every 20 MB, a 4 MiB line or an event with 40,000 frames |

The manifest holds the counts, the SHA-256 of the corpus and of every expected metadata row,
and sample positions. The generator computes them while it writes, without using the reader
or the index.

## Benchmarks

They are never part of the build. Build first, set `JAVA_HOME`, and close other heavy programs:

```bash
cd experiments/local-index-and-streaming
./run-benchmarks.sh smoke              # 1 MB, a few seconds: checks the runner
./run-benchmarks.sh scales 10 50 100   # up to 1000
./run-benchmarks.sh settings           # SQLite settings, 100 MB
./run-benchmarks.sh buffers            # read buffers, 100 MB
./run-benchmarks.sh variants           # the other variants, 100 MB
./run-benchmarks.sh uncached 1000      # asks Linux to drop the corpus from its cache first
```

**Workspace.** Everything is written in `work/`, which Git ignores; `P11_WORK` selects another
directory. A new one is created with access for its owner only. An existing one is accepted
only if this experiment created it and its type, owner, permissions and subdirectories are
correct. Anything else, links included, is refused without changing it. Only one run can use a
workspace at a time.

**Files.** Each corpus has a unique directory, `run-...`, deleted when its measurements end,
also after a failure or Ctrl+C. Each invocation writes a new
`results/PHASE-DATE-ID.tsv`; existing result files are never opened for writing.

**Failures.** Every row names its attempt and the outcome: `COMPLETED`, `FAILED`, `TIMEOUT`
(15 minutes) or `SKIPPED`. If a corpus cannot be generated, what depends on it is skipped and
the next corpus continues. If a run directory cannot be deleted, everything stops. Exit codes:

| Code | Meaning |
|---|---|
| 0 | Every process completed |
| 1 | Something failed, was skipped or was refused |
| 2 | Wrong phase or sizes; nothing was created |

**Free space.** Generation needs the size of the corpus, and indexing three times that size. Both
leave at least 10 GB free (1 GB in `smoke`). This is separate from the disk budget below.

To obtain medians and ranges, use the file name that the run prints:

```bash
java -cp target/classes com.ciudify.experiments.localindex.Benchmark \
  summarize --results work/results/FILE.tsv
```

Only completed attempts count; the others are counted and listed at the end. An attempt is completed
only if its last row, `run ... exit`, confirms it with code 0, whatever its other rows say:

| In the summary | Meaning |
|---|---|
| `UNFINISHED` | The file ends before that row, for example because the runner was killed. A last row cut in the middle also means this |
| `INVALID` | The rows contradict each other: several outcomes, an exit code that does not match, or rows after the exit code. This also happens if result files are joined, because attempt numbers repeat |

A file with an unknown or incomplete row before its end is rejected. An observation that could not
be made is `unavailable`, has its own column and is never taken for zero.

## Disk budget of a session

`IndexSettings.maxSessionBytes`, 8 GB by default, covers the database, its journal, WAL and SHM,
and the temporary files of SQLite. These files are already deleted while SQLite uses them, so they are
found through the open descriptors of the process. They cannot be attributed to one of several
sessions; therefore, a process can have only one analysis session.

**It is a control, not a quota.** Use is observed at each commit, after each index and, inside
long statements, every 20 ms when SQLite allows it. When it is exceeded, or cannot be measured, the
statement is interrupted, the result is `RESOURCE_UNAVAILABLE`, and a session under construction is
deleted. SQLite can write more than the limit between two observations. The
[delivery report](../../docs/implementation/P1.1-Delivery-Report.md) gives the excess measured.

Corpora, results and the extracted native library are outside this budget.

## Cleanup

```bash
java -cp target/classes com.ciudify.experiments.localindex.Benchmark clean --work work
```

It deletes corpora, sessions and runs left by a killed process, and keeps the results.
`--results delete` deletes the whole workspace. It refuses a workspace in use, and one that
contains anything this experiment does not create. This is not secure erasure.
