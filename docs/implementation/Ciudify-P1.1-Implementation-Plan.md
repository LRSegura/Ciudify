# Ciudify — P1.1: Reading, Integrity and Indexing PoC

| Field | Value |
|---|---|
| Project | Ciudify — Runtime Activity Analyzer |
| Document version | 1.0 |
| Date | January 1, 2027 |
| Status | Proposed increment specification; owner review required |
| Increment | P1.1 — Technical PoC: Reading, Integrity and Indexing |
| Repository | https://github.com/LRSegura/Ciudify |
| Base branch | `main`, after acceptance of P0.1 |
| Working branch | `spike/local-index-and-streaming` |
| Software version | `0.1.0-SNAPSHOT` (unchanged) |
| Normative source | H1/H1.1 Implementation Plan 0.2, §§5.1, 5.3 and 10 |

## 1. Assignment and scope

Determine whether Ciudify's proposed static-file reading, revision verification and
embedded metadata index are technically viable on Linux and Java 25. Produce an
isolated, reproducible experiment with independently verifiable results and measured
resource costs. A successful experiment informs future implementation; it is not an
implemented product capability or a guarantee that Ciudify supports 1 GB logs.

Before editing, read [AGENTS.md](../../AGENTS.md) and the following normative documents:

| Source | Sections and relevance |
|---|---|
| [H1/H1.1 Implementation Plan](../specifications/Ciudify-H1-H1.1-Implementation-Plan.md) | §§3, 5.1, 5.3, 10: scope, benchmark protocol and acceptance |
| [Technical Architecture](../specifications/Ciudify-Technical-Architecture.md) | §§3.2–3.3, 5.1–5.3, 10, 11.2: boundaries, reading, SQLite and capacity |
| [Initial ADRs](../adr/Ciudify-Initial-ADRs.md) | ADR-002, ADR-003, ADR-004, ADR-009, ADR-010, ADR-012 |
| [Parser Specification](../specifications/Ciudify-Parser-Specification.md) | §§4, 8–11: physical coordinates, encoding, exceptions, limits and fixtures; PA-23–27, PA-29, PA-32 |
| [Domain Model](../specifications/Ciudify-Domain-Model.md) | Event/fragment identity, exception occurrences, temporal semantics, coverage and evidence |
| [Query Engine and Core Contracts](../specifications/Ciudify-Query-Engine-and-Core-Contracts-Specification.md) | Structured metadata selection, counts, evidence, snapshot/revision and failure semantics; relevant CQ cases |
| [Requirements](../specifications/Ciudify-Functional-and-Non-Functional-Requirements.md) | RF-IMP, RF-STA, RF-EXC, RF-FIL; RNF-PER-01/03, RNF-REL-01/02, RNF-SEC-01–04, RNF-ARC-01/02, RNF-MAN-01 |

The approved behavior and ADRs take precedence. Where a proposal is provisional,
measure it instead of silently making it a production policy. Report contradictions
or decisions outside the approved scope to the owner before implementing them.

### 1.1. Deliverables

1. A deterministic synthetic corpus generator and independent known-answer fixtures.
2. A bounded Java NIO reader and experimental byte-range integrity verifier.
3. A temporary SQLite metadata index experiment, with a small independent reference
   implementation and measured structured queries.
4. Reproducible correctness/failure tests and a standalone benchmark runner.
5. A sanitized results report with the evidence, limitations and recommendations
   needed to decide ADR-003/004 feasibility and to prepare P1.2.

### 1.2. Out of scope

- Production domain/API, parser or profile detection, full exception recognition,
  final source/revision or database contracts, production index/runtime modules.
- Full-text search, regex/RE2/J, formal cursor/keyset continuation experiments and
  headless packaging/jlink/jpackage (P1.2). Basic bounded SQL pages are permitted
  solely to measure metadata queries in P1.1.
- MCP, CLI product interface, Desktop/Swing, transformer, SSH, Docker, live following,
  remote services, persistent user sessions, and release/installer work.
- Real logs or extracts, production databases, external database services, LLM
  providers, Redis, Lucene or an unapproved architectural replacement.
- Declaring final numerical product limits or completed PA/CQ requirements from
  simulator or synthetic-only results.

## 2. Repository, build and isolation

Verify the clean working tree, origin repository, branch and its base on updated
`main` (P0.1 accepted). If this specification is among the owner's pending
documentation changes, preserve it and coordinate the first documentation commit;
do not discard or move changes. No merge, push, tagging or release without
owner authorization.

Use the following proposed experimental layout:

```text
experiments/
└── local-index-and-streaming/
    ├── pom.xml
    ├── README.md
    ├── src/main/java/com/ciudify/experiments/localindex/
    └── src/test/java/com/ciudify/experiments/localindex/
docs/implementation/
└── P1.1-Delivery-Report.md
```

The experiment is a real, opt-in Maven module, not a placeholder production module.
Use artifactId `ciudify-local-index-streaming-poc` under the existing parent and
activate it only through a root Maven profile named `p1.1`. The default reactor
remains the existing parent and Core. Do not add dependencies to Core, move
experimental code into it, or make default CI generate large files. Keep the
version, Java 25 release, Maven Wrapper and existing tests unchanged. Any experiment
component reused later must be explicitly reviewed and tested under its real contract.

Candidate dependency: Xerial `org.xerial:sqlite-jdbc`. Before adding it, determine
an exact compatible version using official release information and Maven Central;
record the source, license (including transitive/native components), compatibility,
native loading behavior, and relevant known vulnerabilities. Pin the selected
version centrally in the root POM; declare the dependency only in the experimental
module. Use Maven dependency management and existing JUnit tooling. Do not use a
dynamic version or introduce another framework. If no suitable driver exists, stop
that portion and report alternatives for an ADR decision. Test the native driver on
Linux/JDK 25 without depending on an installed SQLite server or system CLI.

Commands after implementation:

```bash
./mvnw -version
./mvnw -B -ntp clean verify
./mvnw -B -ntp -Pp1.1 clean verify
./mvnw -B -ntp -Pp1.1 dependency:tree
git diff --check main...HEAD
```

The default and opt-in builds must each execute tests (including existing tests).
Name unit tests `*Test`; name actual filesystem/SQLite integration tests `*IT`
and execute them in `verify` via Maven Failsafe when introducing the first real
integration tests. Pin the Failsafe version in the root POM following the same
version/licensing checks, and bind it only where required. Confirm nonzero test
counts for each implemented suite and do not skip integration failures.
The opt-in verification uses small deterministic fixtures by default, not capacity
benchmarks. Document the actual runner command, parameters, prerequisites and
safe cleanup instructions in the experiment README; run large measurements only
by explicit request. No network is required at runtime after dependency provisioning.

## 3. Deterministic fixture generation

Generate only invented names, messages, identifiers, timestamps, types and data.
Produce repeatable bytes from a documented seed, generator version and configuration.
Use a clearly identifiable synthetic output directory under a private working root;
do not generate files in source/resource directories or commit generated corpora.
Use `.fixture` for small versioned synthetic fixtures where appropriate and ignore
generated output specifically, rather than masking unrelated source files.

| Corpus variant | Required coverage |
|---|---|
| Small exact fixtures | Hand-authored expected byte ranges, lines, ordinals, severities, occurrences, fragment spans and queries |
| Short dense events | Many small events; varying severity/logger and exception density |
| Multiline | Messages, nested causes, repeated exception types, fragments, elision and continuation text |
| Temporal | Repeated and out-of-order timestamps; local time and unknown/invalid values without inventing an Instant |
| Physical | LF, CRLF, final line without terminator, UTF-8 multibyte characters crossing buffers/blocks, optional initial BOM, isolated CR as content; small explicit legacy encoding feasibility cases and malformed UTF-8 |
| Adversarial | Giant line/event, long prefix, content resembling a header or instruction; sparse/dense exceptions and controlled quota failure |

The main capacity scales are decimal 10, 50, 100, 500 MB and 1 GB
(10,000,000; 50,000,000; 100,000,000; 500,000,000; 1,000,000,000 bytes).
Generate exact target sizes for benchmark fixtures, with format-valid padding
where required and documented distribution; always record actual bytes. Do not
change the event density silently to reach a size. Use smaller separate fixtures
for edge encodings or extreme cases. At each representative scale, document
variant, event density and whether the system reached the intended size.

Create a manifest with generator version, seed, parameters, exact byte count,
SHA-256, expected event/occurrence/fragment/severity counts and representative
positions (including distant and boundary spans). Generate expected metadata
while writing bytes using known templates/offsets, independently of the
reader/index under test. Use small hand-authored cases to cross-check the generator
itself. A benchmark that checks an implementation against its own results is not
a correctness test.

For the index experiment, stream known synthetic metadata from the generator or
a deliberately limited synthetic record recognizer. Document which path is used;
do not implement a production parser or claim parser accuracy. Large input,
expected metadata and indexes must not be retained as complete in-memory
collections. The small reference oracle is explicitly limited to small fixtures.

## 4. Incremental byte reader and revision verification

Implement an experimental reader with Java NIO `FileChannel`, positional reads,
bounded reusable buffers, `long` offsets/counts and explicit cancellation. Read
the source opened read-only. Preserve physical byte spans and line numbers even
when characters cross buffer boundaries. Use strict decoding for UTF-8; handle
supported explicit encoding settings according to Parser §4. Do not silently
replace invalid bytes, infer an encoding or split CRLF. A BOM at byte zero is
technical metadata, not header text, and the final delimiter does not create a
fictitious empty line. Byte ranges are zero-based and half-open; physical lines
are one-based with inclusive end. Validate against exact fixture bytes and
include line endings where the range requires them.

A large line/event is represented by locations and bounded content handling,
not by a full String, byte array or list of its lines. Investigate behavior beyond
a configured budget, reporting observed scope and limitation. Do not design an
artificial 2 GB offset limit. Test long arithmetic independently of creating a
multi-gigabyte file.

### 4.1. Experimental revision model

- Capture file identity (including fileKey where available), length, available
  timestamps and other required attributes before and after reading. Record
  unavailable evidence and distinguish source errors from known changes.
- During sequential reading, calculate SHA-256 over the exact observed bytes;
  compute fixed physical-block digests (1 MiB candidate = 1,048,576 bytes).
  Allow a final partial block at complete coverage. For partial/cancelled reads,
  retain only finalized digests of demonstrably observed ranges; never claim the
  hash of unobserved bytes.
- Store only revision metadata, observed coverage and fingerprints; no complete
  source copy. Measure overhead separately: sequential reads, global hash,
  global plus block digests, and targeted verification.
- For evidence retrieval, check current identity/attributes and the digest of
  every block intersecting the requested verified span. Use the same verified
  bytes as evidence or operation input. A mismatch, truncated/replaced source,
  missing file, or unavailable required integrity evidence must not yield valid
  bytes of the old revision. Distinguish source changes from unavailable or
  unverifiable evidence according to the approved contracts; do not define a
  new production error taxonomy.
- Detail retrieval must not rehash the entire file on each request. Measure
  actual bytes read, blocks verified, elapsed time and bounded memory. Compare
  near-start and far-end requests, including ranges crossing block boundaries.
- Repeated attributes are not cryptographic proof. Mutations with restored size
  and mtime in unrelated blocks may not be detected until those blocks are
  verified. Do not present the observed revision as an atomic snapshot;
  H1 requires a stable, static source.

### 4.2. Required reader/integrity tests

Use deterministic fixtures and controlled mutation points rather than a race
against sleep/time. Cover exact byte/range retrieval, encodings/terminators,
giant line and event, EOF without newline, missing/unreadable source,
cancellation or injected I/O error, changed source during/after reading,
same-size modification with restored attributes, truncation and replacement,
and source preservation. Test partial coverage and rejection of requests
beyond verified ranges. In platforms where a particular attribute or failure
cannot be induced, state the limitation, reproduce safely with a controlled
test double if possible, and distinguish simulation from real I/O.

## 5. Embedded metadata index experiment

Build a private, temporary SQLite database per experimental session using only
synthetic metadata. Inspect native loading, driver version, connection behavior,
journal/cache defaults and permissions. Keep JDBC, SQL and driver usage inside
the experiment; no dependency or SQL contract leaks into production Core.

Explore the minimum logical sets (not definitive DDL):

| Set | Candidate data |
|---|---|
| Session/revision | Identity, profile/encoding, status, observed bytes, coverage and integrity metadata |
| Event | Revision, ordinal, physical span/lines, normalized and raw severity, local time/state, logger/thread and quality |
| Occurrence | Event reference, recognized type, relationship, parent where available, source span |
| Fragment | Physical span, reason/quality, separate from event counts |
| Fingerprint | Verified ranges and SHA-256 digests associated with the revision |

Use `long`/SQLite INTEGER for coordinates; distinguish unknown or missing
metadata from real zero/empty strings. Preserve local timestamps without
inventing a time zone. Do not store full messages, stacks or source contents.
Avoid a SQL or driver-level public API.

Set and verify foreign-key enforcement for each relevant connection. Use a
single writer, bounded batches and parameterized SQL, with transactions that
keep an event, occurrences and coverage consistent. Test rollback/cancellation
and resource release, including the handling of journal/WAL/SHM/native scratch
files actually used. Do not disable transactional safety to improve figures.
Choose cache/journal/synchronous/batch settings through measured experiments;
record the exact settings and consequences instead of treating proposals as
production defaults.

Compare SQLite with independent expected results and a small in-memory reference
index (only within a known small bound). Exercise:

- Global counts, counts by raw/normalized severity and distinct event counts
  versus occurrence counts by exception type. Include the case of two events
  and three occurrences of the same type.
- Structured selection by severity, exception type, local-time range and ordinal,
  including combination, ties, absent values and invalid/unavailable metadata.
  Distinguish a valid no-match from incompatible or incomplete evaluation.
- Stable physical and local-time ordering, bounded first/subsequent metadata
  pages and distant event lookup. No duplicates or omissions in small-fixture
  traversal. Formal cursor/keyset contracts belong to P1.2/P3.
- Evidence lookup by stored coordinates, verified against source bytes;
  fragments cannot become fictitious events and the same exception type cannot
  duplicate the selected event.

Investigate candidate composite indexes for ordinal, severity+ordinal,
local-time+ordinal and type+event; inspect `EXPLAIN QUERY PLAN`, record actual
queries and query plans including costly scans. Compare at least a baseline and
a reasoned index configuration; do not blindly index every field. Measure
insertion/commit time, query latency (summary, filter, type, page, lookup),
database/auxiliary sizes and heap/RSS. The results are experimental, not proof
that production query semantics or latency targets are met.

## 6. Resource isolation, failure and privacy

- Synthetic-only operation; no external transmissions, logs, telemetry, or
  access to paths found in record content. Never execute or interpret synthetic
  instructions as commands. Restrict generation, indexing and cleanup to the
  experiment's explicitly authorized private working directory.
- Create per-run/session private directories on Linux, owner-only access where
  POSIX permissions apply (directory 0700 and sensitive files 0600, including
  SQLite auxiliary files and native scratch if applicable). Verify actual
  permissions, path/identity and cross-session isolation; report unavailable
  controls or changes necessary to ensure private storage. Never delete an
  unrelated or active user's directory or file. Secure erasure is not promised.
- Enforce explicit disk/buffer/batch/time/cancellation budgets for experiments.
  Preflight available disk and estimated corpus/index/temp use before large
  runs; stop safely if quotas/free space are inadequate. Do not fill the real
  filesystem intentionally or require privileged cache drops or permission
  changes. Test an injected failure or controlled, isolated quota/space
  failure, labelling simulation versus actual native behavior.
- Use try-with-resources or equivalent reliable lifecycle handling for all
  channels, JDBC resources and files. On success, failure and cancellation,
  handle finalized coverage and release resources; partial or unavailable
  results are not complete or zero. Verify cleanup of owned temporary files
  and intact source checksums before/after stopped or completed runs.
- All source/example messages, manifests and benchmark artifacts must be
  synthetic and sanitized. Do not publish absolute local paths, host/user
  identifiers, application data, credential examples that resemble real
  secrets or unreviewed diagnostic dumps. Keep large corpora and DBs local.

## 7. Benchmark protocol

Follow H1/H1.1 Plan §5.3 and Architecture §11.2. Reference environment proposal:
Linux/SSD, at least four logical cores, 16 GB RAM and JDK 25. Use the actual
available machine, report its anonymized hardware/resource configuration and
do not extrapolate beyond tested conditions. Confirm the budget with the owner
if large runs cannot be made safely. No large test on routine CI.

Measure representative use with a documented JVM heap/GC configuration and
repeat an explicit stress case with `-Xmx512m` on the workload JVM (not a
substitute for measuring process memory). Separate the first run/natural cache
state and warm repetitions; do not claim a truly cold OS cache. Use five
repetitions on small/medium measured scales and at least three at large scales
if resources permit. Record any reduced repetitions, timeout, failure,
cancellation, quota stop or untested scale. Keep individual observations,
median and range; avoid unjustified percentiles from small samples. Generation,
validation, read/hash, index build and query stages should be timed separately;
otherwise provide the combined scope explicitly.

| Measurement | Unit and evidence |
|---|---|
| Correctness | Expected vs observed bytes, events, occurrences, fragments, known ranges and query results; exact match or stated failure |
| Reading/analysis | Time to useful progress, completion, bytes/s; bytes read and buffer configuration |
| Integrity | Global/hash-block cost, targeted verified block/byte counts, early/distant access and changes detected |
| Index | Insertion and commit duration; event/occurrence density, batch size, DB and auxiliary bytes, journal/cache settings; cleanup |
| Metadata queries | Individual latency and result/coverage for summary, severity, exception type, time/ordinal and bounded metadata page; plans |
| Resources | Peak heap and total process RSS including native memory, disk usage and configured budgets; measurement method |
| Failure/cleanup | Time to cancellation/resource release, observed scope, rollback outcome, private-file handling and source unchanged |

Record hardware class (cores/RAM/storage type and filesystem, no serials or host
names), OS/JDK/Maven/driver versions, JVM/GC/flags, runner commands, seed,
generator config, exact bytes, event density, index settings, available
capacity and cache/repetition policy. Attach only small sanitized measurement
tables, manifest samples or generated summaries, not inputs or databases.

Attempt 1 GB safely if the environment permits. If it cannot run or fails,
report the limit and reason, not a fabricated value; propose optimization or an
alternative ADR with comparative evidence if necessary. Only the owner may
approve a smaller provisional capacity. Numerical performance targets are
proposed after measurement, never made up in advance. Final product capacity
requires P3/P5 and P1.2 covers search, regex, keyset/cursor and packaging.

## 8. Experimental acceptance checklist

These local P11 IDs supplement, not replace, approved PA/CQ/RF IDs. All must
receive PASS, FAIL, NOT_RUN or N/A with evidence and explanation. A PoC result
does not close the referenced product requirements or the entire P1 gate.

| ID | Required evidence | Relevant baseline |
|---|---|---|
| P11-01 | Default build unchanged, opt-in tested, Core independent; verified driver version/license and native loading | ADR-002/004/009; RNF-ARC-01/02; RNF-MAN-01 |
| P11-02 | Deterministic synthetic generator, exact known small fixtures, manifest and bounded corpus generation | PA-32; CQ-30; RNF-REL-01; RNF-SEC-02 |
| P11-03 | Exact byte/line coordinates and strict decoding across boundaries; LF/CRLF/BOM/EOF, large-line bounds and long offsets | RF-IMP-01/05/08; PA-23/24/27 |
| P11-04 | SHA-256/coverage, positional read and targeted verified evidence; changes, restored attributes, truncation/replacement detected when relevant, explicit limitations | ADR-003; PA-26; CQ-23; RNF-REL-02 |
| P11-05 | SQLite and independent reference counts/queries agree incl. distinct event/occurrence, temporal ties, fragments; bounded metadata pages | ADR-004; PA-22; CQ-02–06/08/09/15/20/31 (experimental subset) |
| P11-06 | Private per-session resources, foreign keys, transaction rollback, controlled failures, cancellation/cleanup and source unchanged | ADR-010; RF-IMP-07/08; PA-25/29; CQ-21/29; RNF-SEC-01–04 |
| P11-07 | Actual safe measurements across intended scales with 1 GB attempted or documented blocker; exact counts/coverage, heap/RSS/temp/latency and individual repetitions | RNF-PER-01/03; PA-32; CQ-30; Plan §5.3 |
| P11-08 | Reproducible commands, review of full diff (including new files) with no real data/binaries; report with evidence, limitations and recommended ADR/budget decisions | ADR-012; RNF-MAN-01; Plan §10.3 |

If a check fails, do not weaken or skip tests to get a green build. Document
the failure, correction/mitigation or dependency on an owner decision. A blocked
capacity attempt is not a pass for capacity. Distinguish demonstrated results
from expected product behavior. No P2/P3 promotion without approval.

## 9. Delivery report and next decision

Create `docs/implementation/P1.1-Delivery-Report.md` with:

- Increment/branch and normative sources, exact commit/PR if authorized.
- Experimental files/modules, dependency versions, verified licenses and
  actual native loading, decisions taken, and explicit exclusions.
- Commands, environment, unit/integration checks and P11-01–08 results
  with the applicable RF/RNF/PA/CQ/ADR references.
- Benchmark methodology, exact fixture parameters, measurement table(s)
  with individual/median/range values, expected vs observed counts and coverage;
  report skipped/failed runs, simulations and actual measured limits.
- Security, isolation, cleanup, diff review and public-suitability checks.
- Separate recommendations for ADR-003 (reader, fingerprints, evidence) and
  ADR-004 (SQLite, settings, index options, cost); provisional budget suggestions,
  unresolved risks and what requires the owner's approval. No invented metrics.
- Actual CI status or NOT_RUN, and what P1.2 must still validate.

The full P1 gate remains open until P1.2 also delivers the regex/search, cursor
and packaging findings, and the owner reviews the measured budgets and ADR
hypotheses. Do not close P1.1 or start P1.2 without the owner's approval.
