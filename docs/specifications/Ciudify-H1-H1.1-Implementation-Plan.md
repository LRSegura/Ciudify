# Ciudify — H1/H1.1 Implementation Plan

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Version | 0.2 |
| Date | January 1, 2027 |
| Status | Approved by the owner on January 1, 2027, with corrections to visibility, license and namespace; actions on the repository require target identification and authorization |
| Approved baseline | Vision and Scope 0.5; Functional and Non-Functional Requirements 0.3; Domain Model 0.3; Parser Specification 0.2; Technical Architecture 0.2; Initial ADRs 0.2; Query Engine and Core Contracts 0.2 |
| Objective | Build a verifiable local analytical core, offer early MCP to agents, complete the transformer and Desktop, and prepare Linux distribution |
| Guiding principle | **Agent-first, developer-friendly** |

**Approval record (January 1, 2027):** Luis approved the plan with these corrections: a public repository from creation, MIT license and root package `com.ciudify`, supported by the domain `ciudify.com` that he owns according to his statement. `com.ciudify` is also adopted as the Maven groupId. The rest of the plan remains in effect; the initial configuration is agreed, without treating the additional functional priorities in §2.2 or the deferred technical validations/decisions as resolved. This document performs no actions on GitHub.

## 1. Purpose and working method

This plan converts the approved specifications into a sequence of small deliveries that can be reviewed and verified by the project owner and a development agent. It does not replace the specifications or authorize the implementation of unapproved features. Each delivery will have a separate branch, tests and acceptance evidence, and a reviewed PR before its changes are merged into main.

The priority is to demonstrate that Ciudify can analyze, search and investigate logs without Swing or an AI model. The first MCP server will appear immediately after a stable analytical core. Desktop will retain a complete human experience, and the log transformer will be part of H1.

**Do not develop all of H1/H1.1 in a single branch.** Use increments that compile and provide verifiable behavior. If specifications disagree, do not unilaterally decide new semantics: stop the affected part, describe the discrepancy, propose a resolution and request review. Correct implementation defects according to the contract without redefining it.

This document is the general plan and particularly details the first increment P0.1. Later work may have shorter and more specific implementation documents, derived from this plan, when there is new evidence or new decisions (PoC, MCP contract, transformer, UI and release).

## 2. Scope and decisions to confirm

### 2.1. Scope of H1/H1.1

| Included | Not included in these milestones |
|---|---|
| Authorized static local sources, two agreed text profiles and incremental analysis | Continuous tailing/rotation (H2), Docker (H3), SSH (H4), Gateway (H7) |
| Multiline events, exceptions, fragments, states, statistics, filters, literal/regex search, detail and context | Universal parsing, multi-source correlation, semantic inference of UUIDs and fields without confirmed meaning |
| Temporary on-disk metadata index, initially SQLite subject to PoC | Redis, initial Elasticsearch/Lucene/FTS, automatic full log copying, remote DB |
| Headless engine and local MCP stdio adapter (H1.1), with explicit source and investigation only | Integrated LLM, public HTTP, unrestricted filesystem access, writing/export via initial MCP, full CLI (H5), new H6 tools |
| Local transformation, JSON/JSONL/CSV according to export contract, Swing/FlatLaf UI and Linux distribution | Full session restoration, new integrations and packaging platforms without approval |

The desired target is to analyze up to 1 GB, although typical size is below 100 MB. The maximum supported size will be determined by tests, including accuracy and resource use. Approval of this plan does not guarantee 1 GB.

### 2.2. Pending priorities in Requirements §2.1

The previously documented recommendations remain in effect; **they are not considered confirmed merely because the architecture, the core contract or this general plan is approved**. The owner may confirm all or choose some before including them in the executable backlog. The agent must work on the mandatory part even if an optional choice remains pending.

| ID | Recommendation | Increment if confirmed | Limit |
|---|---|---|---|
| RF-STA-04 | Time-based statistics by hour/day | P3.3 | Explicit time basis; unknowns separated |
| RF-EXC-04 | Top N exception types | P3.3 | Same metric as mandatory grouping; defined tie-breaking |
| RF-FIL-05 | Class/package | P3.3/P3.4 | Distinguish text search from a structured field |
| RF-FIL-06 | RequestId or other correlation when the format provides the datum | Do not enable in v1 profiles without evidence; specific extension | Do not reinterpret UUIDs/brackets from the samples |
| RF-SES-01 | Save/retrieve filter profiles | P5.2 | Versioned criteria, not logs or stale refs |
| RF-STA-05 | Top N messages | Later | Requires a grouping policy |
| RF-SES-02 | Save/restore complete sessions | Later | Do not persist sessions by default |

If an option is not confirmed, the engine does not advertise it and returns NOT_SUPPORTED where appropriate; do not create stubs that simulate results. Mandatory RF-EXC exception groupings and statistics are implemented independently of Top N.

### 2.3. Initial decisions and deferred technical decisions

| Decision | Agreed configuration or technical proposal | Time of resolution/validation |
|---|---|---|
| Repository | Maven monorepo dedicated to the log reader; agreed name `Ciudify`; primary branch `main` | Confirm URL/owner and that another project with the same name is not overwritten before creating or linking a remote |
| Visibility | **Public from creation**, open-source project | Approved; verify remote identity and review all content before the first push to GitHub; no publishing real logs |
| Package and Maven coordinates | **`com.ciudify`** as root package and groupId; artifacts `ciudify-*`. Luis owns the domain `ciudify.com`; use the reverse-domain convention for the namespace | Approved; apply in P0.1 and subsequent modules. Do not publish external artifacts without authorization |
| License | **MIT**, decision confirmed by Luis, in accordance with Vision/ADR-009 | Approved; record copyright holder name when creating LICENSE, before the first public push |
| Initial version | `0.1.0-SNAPSHOT` agreed; first planned stable release `0.1.0` when H1/H1.1 is accepted | P0.1 and P5.4; no implicit publication |
| Language/build | Java SE 25 LTS, Maven Wrapper and JUnit Jupiter | P0.1; pin and verify exact tool/plugin versions |
| Index and regex | SQLite JDBC, Xerial candidate; RE2/J candidate for per-line dialect | P1: verify compatibility, performance and semantics; revisit ADR if insufficient |
| Time/RAM/disk thresholds and validated capacity | Technical proposal and measurement, without an advance promise | P1 report and approved decision; P3/P4/P5 repeat tests according to the phase |
| SDK and MCP tools | Official Java SDK candidate, stdio, Core catalog | P4.0 external contract and compatibility; do not pin a hypothetical version |
| UI and viewer | Swing/FlatLaf; evaluate a virtualized viewer or RSyntaxTextArea | P5.0 proof of concept; languages and UX approved before implementation |
| Transformer formats/anonymization | Faithful log/text, JSON/JSONL, CSV according to schema; explicit rules | P5.0 (may be brought forward with review), before implementing export |

#### Java namespace and coordinates by module

The same Maven groupId `com.ciudify` is retained for all modules, with a different artifactId per module, according to Architecture §3. The root package is a common base; it does not mean all classes must belong to a single package. The following subpackage distribution is recommended, to be detailed when implementing each module without adding empty modules:

| Module (artifactId) | Suggested base package |
|---|---|
| ciudify-core | `com.ciudify.core` |
| ciudify-source-file | `com.ciudify.source.file` |
| ciudify-parser | `com.ciudify.parser` |
| ciudify-index-sqlite | `com.ciudify.index.sqlite` |
| ciudify-runtime-local | `com.ciudify.runtime.local` |
| ciudify-mcp | `com.ciudify.mcp` |
| ciudify-desktop | `com.ciudify.desktop` |

These subpackages are internal organization recommendations, not new modules or changes to architectural boundaries. The owner's domain also avoids tying the namespace to a particular GitHub account.

Keep code, identifiers, stable technical messages, branch names and repository documentation in English. The owner has authorized the translation of existing Spanish analysis documents into English; conversations with the owner remain in Spanish. The initial README will be public with the project; product localization will be agreed before its implementation in Desktop. Do not pin dependencies solely because they are popular: verify compatible releases, licenses, maintenance and security at the date of their incorporation using official documentation.

## 3. Sequence and gates

```mermaid
flowchart LR
    P0[P0 Repository preparation] --> P1[P1 Technical PoC]
    P1 --> G1{Feasibility and limits}
    G1 -->|Accepted| P2[P2 Domain and parser]
    G1 -->|Review ADR| P1
    P2 --> P3[P3 Analytical core]
    P3 --> G3{Stable headless contract}
    G3 -->|Accepted| P4[P4 Local MCP H1.1]
    P3 --> P5[P5 Transformer and Desktop H1]
    P4 --> G4{MCP accepted}
    P5 --> G5{H1 accepted}
    G4 --> R[Release after authorization]
    G5 --> R
    R --> H2[H2 Live Monitoring]
```

P0–P5 are technical deliveries within H1/H1.1, not new functional milestones. P4 takes priority over polishing/full implementation of P5 when P3 is stable. The transformer/UI specification may be prepared, and independent tasks may be brought forward if they do not delay MCP. Sequential execution is recommended initially to simplify review. P5 completes the H1 obligations, including transformation; H1.1 does not depend on completing all of H1 or authorize leaving H1 unfinished. H1 and H1.1 must be accepted before H2; a public release at the appropriate time requires authorization.

| Increment | Main result | Suggested branch (from up-to-date main) |
|---|---|---|
| P0.1 | Reproducible initial repository; documentation and CI | feature/project-bootstrap |
| P1.1 | Reading/fingerprint and SQLite PoC, synthetic corpus, queries | spike/local-index-and-streaming |
| P1.2 | Regex, headless packaging and budget PoC, report/decisions | spike/query-runtime-benchmarks |
| P2.1 | Domain, parser contracts and locations/reader | feature/core-domain-and-source |
| P2.2 | WildFly/app profiles and segmentation/normalization | feature/log-parser-profiles |
| P2.3 | Exceptions, frames, quality and edge cases | feature/exception-parser |
| P3.1 | Production SQLite index, session/jobs/revision | feature/local-analysis-runtime |
| P3.2 | Metrics, structured filters, grouping and pages | feature/metadata-queries |
| P3.3 | Text/regex, order and continuation, approved optional queries | feature/text-query-engine |
| P3.4 | Evidence, context, diagnostics and headless verification | feature/evidence-navigation |
| P3.5 | Contract tests, performance and stable-core gate | feature/core-acceptance |
| P4.0 | MCP contract and exposure policy, prior approval | docs/mcp-local-contract |
| P4.1 | Stdio server, source/security catalog, job lifecycle | feature/local-mcp-server |
| P4.2 | Analytical tools, limits, MCP-A01–06 acceptance | feature/mcp-analysis-tools |
| P5.0 | Transformer and UI specification, viewer PoC, approval | docs/transformer-and-desktop-design |
| P5.1 | Secure export and transformation | feature/log-transformer |
| P5.2 | Desktop analysis, summary, filters/statistics and navigation | feature/desktop-analysis |
| P5.3 | Desktop viewer/detail/transformation, UX and preferences | feature/desktop-evidence-and-export |
| P5.4 | Packaging, H1/H1.1 acceptance and release preparation | release/0.1.0 (if version is confirmed) |

The names are illustrative; this document does not create branches or PRs. If an increment turns out to be too large, split it by coherent behavior; retain its P/QC/PA/CQ/RF reference and gates. Do not add an empty branch for each future milestone.

## 4. P0.1 — Project bootstrap (first implementation)

**Objective:** a clean, reproducible and verifiable Java repository, with architectural boundaries and agent instructions from the first commit. The increment does not implement a parser, SQLite, GUI, MCP or simulated capabilities.

**Prerequisites before execution:** approved plan and initial configuration (public repository, namespace/groupId `com.ciudify`, MIT, version `0.1.0-SNAPSHOT`); confirmed local repository/remote target and authorization for external actions. Use an MIT LICENSE with a copyright holder identified by the owner, without inventing the name. Review content before the first push to the public repository. Java 25 environment that compiles with `--release 25`. Do not use another project's folder, particularly if another product called Ciudify exists. Do not incorporate the four real logs into the repository.

### 4.1. Initial deliverables

```text
ciudify/
├── AGENTS.md
├── README.md
├── CHANGELOG.md
├── LICENSE                      # MIT; confirmed copyright holder
├── .gitignore
├── .editorconfig
├── pom.xml                      # parent/aggregator
├── mvnw
├── mvnw.cmd
├── .mvn/wrapper/                 # required files for the chosen wrapper
├── .github/workflows/ci.yml
├── docs/
│   ├── README.md                # index of documents and approved versions
│   ├── specifications/          # approved specifications and plan
│   ├── adr/                     # approved initial ADRs
│   └── implementation/          # records per increment, when they exist
└── ciudify-core/
    ├── pom.xml
    └── src/test/java/...        # real minimum build test if appropriate
```

Create only the parent and `ciudify-core` as the first module to validate the reactor and establish the boundary; do not add useless demo classes, empty future modules or incorrect package names. The first module does not yet promise a functional API. Startup/build tests verify real configuration (Java 25 compilation, Maven reactor), not fake parser tests. Modules are added when they have an implemented responsibility: P2 source-file/parser; P3 index-sqlite/runtime-local; P4 mcp; P5 desktop. If the PoC needs experimental code, isolate it in a non-production project/directory under `benchmarks/` or `experiments/` with an explicit profile/script, and document its reviewed removal/promotion.

Copy the approved versions of the following Markdown documents to the repository, with authorization when sharing; do not copy samples, secrets, real log results or auxiliary files with private paths. Inspect documents before publishing for internal names, paths or sensitive excerpts: if redaction is required, create documented publishable versions and retain the approved private originals without changing semantics. Record version correspondence in docs/README.md.

| Baseline document | Version |
|---|---|
| Ciudify-Vision-and-Scope.md | 0.5 |
| Ciudify-Functional-and-Non-Functional-Requirements.md | 0.3 |
| Ciudify-Domain-Model.md | 0.3 |
| Ciudify-Parser-Specification.md | 0.2 |
| Ciudify-Technical-Architecture.md | 0.2 |
| Ciudify-Initial-ADRs.md | 0.2 |
| Ciudify-Query-Engine-and-Core-Contracts-Specification.md | 0.2 |
| Ciudify-H1-H1.1-Implementation-Plan.md | 0.2 (approved) |

### 4.2. Configuration and build

- Parent POM with pom packaging, groupId `com.ciudify`, parent artifactId according to the reactor, agreed version `0.1.0-SNAPSHOT`, `maven.compiler.release=25`, UTF-8, pluginManagement and dependencyManagement for shared dependencies as needed. Pin compatible versions of Maven, plugins and JUnit, and record compatibility evidence. Verifiable Maven Wrapper; its files must come from official distribution/generation; do not depend on global Maven for the usual command. On Linux, verify executable mode of mvnw and LF normalization.
- Use a documented JDK 25 toolchain/platform and verify that an incorrect environment fails with a clear message (e.g., Maven Enforcer with a consistent range). Do not require network access during normal analyzer operation; initial build dependency provisioning is different. Do not introduce a server framework or MCP SDK now.
- Unit: JUnit Jupiter and Surefire. Integration: Failsafe or equivalent configuration with the IT convention and verify phase when real tests exist. Domain tests run headless; large benchmarks run under an explicit profile/script and never by default. Do not force `java.awt.headless=true` on future GUI suites.
- Automatically review dependency boundaries in the reactor as modules are incorporated; P0 starts by documenting policy. In P2/P3 add real checks (dependencies/imports/architecture) so that Core does not depend on Swing/JDBC/framework/SDK, and the MCP launcher does not bring in Desktop. Do not add ArchUnit or another library without need and review.
- README: product, agent-first approach, initial status **without implemented analytical capabilities**, Java 25/Linux requirements, build command and docs link; no screenshots/claim of 1 GB support yet. CHANGELOG with Unreleased, without a fictitious release.
- .gitignore: target, owned temporary files, index/auxiliary databases, local/IDE files and real logs; allow only intentionally dedicated synthetic fixtures (e.g., .fixture extension files, stored in test resources). Do not rely only on .gitignore: verify the contents of git diff before pushing.
- CI in GitHub Actions after confirming the repository: relevant push/PR events, Linux runner and JDK 25, Maven Wrapper, dependency cache if useful, minimum read permissions, no secrets/release/deploy, reasonable timeout. Use verified action versions pinned according to policy at implementation time. Base command:

```bash
./mvnw -version
./mvnw -B -ntp clean verify
```

Dependabot/other automatic updates may be added when dependencies are pinned, without automatically merging changes that break the build. Do not publish packages or activate expenses/services without authorization. The first CI is considered verified only when there is a real successful remote run; if it has not yet been created, report it as pending and verify locally.

### 4.3. Minimum AGENTS.md instructions

The agent will prepare a concise, navigable operational file containing:

1. Purpose, module boundaries, document versions and order of precedence: functional/domain specification and approved parser/contract govern semantics, ADR governs technical decisions, plan organizes implementation; a conflict requires review.
2. Agent-first: consume typed operations, do not duplicate logic in CLI/MCP/Desktop. No SQL/GUI/LLM/SDK in Core. Avoid premature abstractions.
3. Data: do not publish real samples, read unauthorized paths, execute log content or print sensitive details; use synthetic fixtures and preserve the source intact.
4. Workflow: verify branch/config/status, read increment specification, implement tests and behavior, execute verify, review diffs, document limitations; no merge/publication or destructive actions without authorization. Do not contribute code that simulates planned capabilities.
5. Java 25, Maven Wrapper and verified commands; scope of tests per phase. Identifiers in English, useful comments, localizable error messages, closed resources, cancellation and explicit limits.
6. Traceability: corresponding requirement/PA/CQ/MCP ID; documented new changes or contract defects. Do not rewrite approved documents or alter tests to hide failures. Do not change other people's branches.
7. At delivery closure, indicate edited files, unspecified decisions, commands/results, risks and pending tests. Distinguish checks actually run from proposed checks.

### 4.4. P0.1 definition of done

- [ ] Repository identity and public visibility verified, with no collision with another project; groupId/package `com.ciudify`, MIT LICENSE with confirmed holder and version `0.1.0-SNAPSHOT` applied; no real/private logs versioned.
- [ ] Parent POM + minimum Core, version-controlled wrapper reproducible from clean checkout on JDK 25; successful `./mvnw -B -ntp clean verify` command.
- [ ] Agent can locate approved specifications and rules without consulting chats; docs/README states what is missing, AGENTS.md provides instructions, README does not advertise nonexistent capabilities.
- [ ] CI proposed/implemented with minimum permissions; if remote authorized, green workflow on PR. Record result and exact versions.
- [ ] Diff reviewed without secrets, databases, production binaries, private fixtures, target artifacts; no unjustified future features.
- [ ] P0.1 delivery report, reviewed branch and PR (if remote repository authorized). Do not start P1 until P0.1 acceptance or explicit authorization.

## 5. P1 — Technical PoC and budget setting

**Objective:** reduce uncertainty before building the complete engine. A PoC is not equivalent to the product implementation and does not claim compliance with parsing requirements. Use a synthetic corpus, with known results independent of implementation. Isolated experimental code; any part promoted to production must pass review and real contract tests.

### 5.1. P1.1 — Reading, integrity and indexing

- Prepare a deterministic generator (seed, configuration and exact bytes, known expectations) with small datasets and scales of 10, 50, 100, 500 MB and 1 GB; decimal MB and decimal GB as in Architecture §11.2. Large files are generated during execution, not uploaded to GitHub. Variants: many short events, nested exceptions, multiline, repeated/out-of-order timestamps, encodings/terminators and giant events. Retain manifest of sizes, fixture SHA-256, counts and sample positions, not the content of a private log.
- Read with NIO/bounded buffers, long offsets, LF/CRLF/BOM and UTF-8 with multibyte boundaries; validate physical ranges by fixture. Design global hash/observed ranges and block fingerprints (1 MiB candidate), file identity/attributes before/after and on-demand verification of the same bytes. Test a changed file between reading and detail, truncation and restored attributes. Do not promise an atomic snapshot; H1 requires a static source. Measure hash cost and targeted reads without full rehashing per query.
- Compare embedded SQLite index with a small in-memory reference for correctness. Explore minimum logical schema of session/event/occurrence/fragment/hash, bounded insert transactions, foreign keys and SQL plans by severity/type/time/ordinal. Composite indexes according to results. Use parameterized SQL. Do not store complete messages/frames or duplicate the original file. Measure disk/auxiliary requirements, heap/RSS, metadata size, latency and cleanup.
- Evaluate candidate Xerial sqlite-jdbc driver on Java 25/Linux, actual architecture, license, native loading and distribution; drivers/SQL encapsulated in future adapter. Test closure/cancellation, out-of-space error or controlled simulation, private permissions and auxiliary file handling. If incompatibility or unacceptable cost occurs, document alternatives and propose a new ADR, without adding Redis or unilaterally changing architecture.

### 5.2. P1.2 — Search, packaging and experiments

- Test incremental literal search over characters/lines, buffer boundaries, giant line, text in continuations. Evaluate candidate RE2/J with the CIUDIFY_LINE_REGEX_V1 subset of the contract: anchors, isolated CR, ASCII classes, Unicode, repetitions, case, invalid/unsupported pattern, enormous line and budget. Do not allow fallback to arbitrary unbounded regex. Compare results against an oracle and measure latency, memory, cancellation and resumption on sparse/dense scans. If implementation does not satisfy dialect or integrity, revisit the proposal with evidence.
- Test keyset and scan cursor (physical/time order, ties, changing criteria), first and subsequent pages without reevaluating the entire file from the start. Avoid complete lists in heap; measure aggregations of distinct events/occurrences and materialization memory.
- Test startup of a minimum headless Java executable with driver and local runtime (PoC, not MCP server yet), including an app-image or candidate jlink/jpackage mechanism, native libraries and absence of java.desktop if not required. Do not block this stage on final installer details; document a viable packaging path and obstacles to resolve before distributing H1/H1.1.
- Prepare a reproducible report of results, decisions and risks. Record exact versions, CPU/RAM/SSD/filesystem, JVM/GC/flags, seed/data, quotas, commands, timings, RSS/heap/temporary files and correctness measurements. Do not use production logs or assume input size determines index size.

### 5.3. Benchmark protocol and feasibility gate

Initial proposal, subject to confirmation: Linux with SSD, 4 or more logical cores, 16 GB RAM, Java 25, local execution without other intensive jobs. If other hardware is used, record it and do not extrapolate figures. Initial stress case with heap `-Xmx512m` and known cache/temporary file configuration; repeat a representative usage configuration on the machine and measure complete RSS (also outside JVM/driver). Do not confuse the stress scenario with a guaranteed limit. Avoid privileged actions to clear caches; report first run/natural cache and warm repetitions separately. Proposal: five repetitions at small/medium scales and at least three at large scales if resources permit; report median, range and individual samples, percentiles only with adequate sample size. Record timeouts, errors and incomplete runs, without discarding them.

| Metric | Measurement and decision criterion |
|---|---|
| Correctness | Oracle counts, ranges/bytes, occurrences/relationships, no duplicates; divergence requires correction |
| Analysis | Time to useful progress, time to snapshot/completion, bytes/s; measure all available scales and review density |
| Heap and process memory | Peak heap and RSS, buffers/caches, evaluate growth with corpus; do not load everything into memory |
| Index | Index and auxiliary bytes, batches/commit, free space/cleanup, query plans |
| Statistics/metadata | First and subsequent pages, groupings and filters, query by ordinal/timestamp/type |
| Text/regex | Start/end of corpus, dense/sparse scan, limits, cancellation/continuation, accuracy |
| Evidence reading | Details/stack of distant event, verified bytes and block cost |
| Recovery | Cancellation and release time; source changes, disk/I/O error and closure race |
| Packaging | Isolated startup and native driver loading, run without Desktop |

The P1 report will propose numerical thresholds by environment and operation (latency, heap/RSS, disk, cancellation and capacity) and reasoned effective limits. For each criterion: measured value, suggested minimum/target, unit, dataset, step and tolerance; Luis must approve them before accepting P3/H1. Do not invent performance numbers in the plan. At least test representative scales of typical use and **attempt 1 GB safely**; if the environment or quotas prevent measurement, record the blocker and do not claim feasibility. If 1 GB fails, evaluate alternatives/optimization and, only by express decision, accept a smaller validated capacity as a provisional limit. Final acceptance of 1 GB requires P3, P5 and corresponding operations; PoC figures using a simulator do not certify the real parser.

**P1 gate:** replicable report; SQLite, integrity and regex hypotheses accepted or ADR/dialect formally revised; budget, limits and hardware policy agreed; no correctness defects without a plan. Do not promote an experimental PoC to production code without tests and review. P2 may build on confirmed findings; do not implement the definitive index if the decision remains uncertain.

## 6. P2 — Domain, acquisition and incremental parser

### 6.1. P2.1 — Domain values, ports and file source

- In ciudify-core: typed identity/source/revision/session/segment/event/occurrence values, severity, timestamp, relationship, diagnostic, location and coverage; invariants (long, half-open byte range, 1-based lines, identity not derived from content/time alone). Parser/source/evidence/index contracts according to architecture; avoid JDBC/UI/MCP APIs. Use records/enums/immutability and explicit absence. Separate operations and outbound ports; do not implement assumptions for H2–H7.
- Incorporate ciudify-source-file into the reactor with read-only static file acquisition, incremental and positional reading, byte/line offsets, strict BOM/encoding and closure. Reuse the validated P1 algorithm with real tests. Do not accept a path from an unauthorized consumer; register local operation through the operator/runtime where appropriate. Static source and evidence revision based on observed attributes/digests according to ADR-003, including verifiable partial ranges.
- Fixtures F-05 and tests for offsets/decoding, cancellation and I/O error; range/overflow checks, nonexistent files, links or substitution where applicable. Core boundary test with no infrastructure dependencies.

### 6.2. P2.2 — The two parser profiles

- Incorporate ciudify-parser, P-WILDFLY-TEXT-1 and P-APP-TEXT-1 profile registry, detection according to evidence in parser §5.5 (selects/rejects/candidates), segmenter, event/fragment finalization, header/fields, severity aliases, time/diagnostics, text/span preservation. Do not count continuations as events or reinterpret stdout or UUIDs/brackets. AUTO versus explicit profile case, with no format mixing or unsupported heuristic inference.
- Fixture F-01/F-02/F-03 and synthetic variants; assert exact counts and locations, Unknown and fragments, encoding error; profile advertises capabilities. Process enormous messages incrementally and retain span, not accumulated text.
- Tests PA-01–12 and PA-23–27 applicable to segmentation/acquisition; incomplete cases close in P2.3/P3; retain a verifiable list, without skipping tests to approve.

### 6.3. P2.3 — Exceptions and quality

- Recognize REPORTED versus AMBIGUOUS/MENTION occurrences, qualified/simple/unknown types, PRIMARY, CAUSED_BY, SUPPRESSED, UNKNOWN, verified parents and declaration evidence. Recognize stacks/frames/elision as described by the parser; do not reconstruct text or class through reflection. Events with multiple occurrences/primaries, inconsistent indentation, textual mentions and exceptions in INFO.
- Progressively emit metadata and positions; retain references and limits; cancellation in mid-event does not fictitiously finalize a segment. Tests F-04/F-02 and variants: applicable PA-13–22, 25/27/29. Bounded diagnostic samples and counts. P3 will verify semantics of type queries, unknown type and grouping.
- Local parser integration without GUI/mandatory SQLite in unit tests; verify reading/fragments/occurrences and comparison of original ranges over fixtures. Do not publish overall performance metrics until running the production parser.

**P2 gate:** PA-01–27 and PA-29 for domain/acquisition/parser verified through fixtures (PA-26 full invalidation closes in P3), independent results; architectural tests, exact coverage/positions/occurrences; correct false positives/negatives supported by contract. Parser does not run UI/MCP queries or write DB. Tests PA-28/30–32 are completed in P3/P5 according to scope. Do not consider the gate closed if applicable cases have not passed; document which test requires later integration and where it will be closed.

## 7. P3 — Programmatic analysis core

### 7.1. P3.1 — Local runtime, sessions and SQLite index

- Create ciudify-index-sqlite and ciudify-runtime-local. Implement index ports, private logical tables per session, snapshot generation, transactions with limited batches and event/occurrence/coverage atomicity, measured indexes and parameterized queries. Small in-memory reference in tests. Do not copy full messages; use spans and digests for detail. Permission/temp security, quota/orphan cleanup based on ownership/locks.
- Compose through constructors; analysis service and authorized source registry, profiles/encoding/status, bounded jobs, deadline/cancellation and closure. Opaque identities, no arbitrary SQL or conflating process permissions with consumer authorization; each operation has scope/revision. Publish valid terminal snapshot (or explicitly partial); no queries over initial mutable index. Changed source invalidates refs; verify attributes and evidence blocks according to ADR, do not provide unproven global guarantee.
- Contracts QC-01–07/22; analysis, error, cancellation, revision and closure tests: CQ-01/21/23/24/29, PA-25/26. Validate identity and isolation per session/process, reanalysis, states and permission changes. If index fails, do not publish an inconsistent half as the total.

### 7.2. P3.2 — Selection, statistics and metadata queries

- Implement EventFilter/NormalizedSelection, intra-dimension OR/inter-dimension AND combinations, explicitly empty lists invalid, unsupported fields distinct from absence, exact literal filters of structured fields, explicit local/absolute range [start,end), ordinals and stable ordering with ties. Test unknown data, occurrence hierarchy and exception independent of level. Avoid duplicating rules between SQL execution and the contract oracle.
- Global/filtered statistics by raw/normalized level, UNKNOWN versus fragments; types with DISTINCT_EVENTS_BY_TYPE and OCCURRENCES_BY_TYPE counts, unknown-type bucket and relationships. Do not count mentions or sum eventCount by type as a global count. Keyset pagination with scope/filter/order/projection/snapshot, validated cursors, state and counters. If ordering only metadata by time, unknowns last with physical-order tiebreak; context/export are never reordered by date.
- Implement QC-08–11 (metadata search), error/state/projection validation. Fixtures F-02 and QF-01; relevant CQ-02–10,12–15 and PA-22/28. Repeat the full query on the reference index and SQLite. Do not calculate a total for each page by default if not requested.

### 7.3. P3.3 — Text/regex, continuation and approved options

- Implement literal/regex TextPredicate according to approved dialect and PoC; filter candidates by index and read verified spans, continuity between buffers, line unit, search in continuations, one event per match, MATCH/NO_MATCH/INDETERMINATE state. Do not load a gigantic event or concatenate unlimited evidence. Invalid/unsupported regex or limit produces an error or partial coverage; no unsafe fallback.
- Resumable pages/scan, PENDING_SCAN even with an empty page, MORE_MATCHES, EXHAUSTED, PARTIAL_END and total EXACT/LOWER_BOUND/NOT_COMPUTED. Cursor scope/criterion/op/order/budget/expiration, no SQL or permission derived from token. Guarantee safe progress; avoid indefinite repetition or restarting the whole read per page. Tests of long queries/cancellation and revocation, byte/time limits in addition to pageSize.
- Filtered aggregations use the same selection without page bias. Prepare QC-19/20 and class/package only if the priority is confirmed; otherwise advertise actual capabilities. Temporal: defined basis/interval and bucket; Top N order/metric according to contract. Structured correlation not enabled in initial profiles.
- Applicable CQ-07/11–17/22/27/28 and cursor/selection property tests. Do not confuse an unsupported field with zero or a page with the total.

### 7.4. P3.4 — Evidence, navigation and diagnostics

- Implement QC-12–18: EventRef/OccurrenceRef/FragmentRef validates scope, verified original text detail and range, offsets/terminators/encoding, stack trace and relationships, fragments and separate diagnostic. If detail is large, paginate by lines/ranges within the event with character/continuation state; do not allow arbitrary file reading by a supplied offset without a valid ref. Do not reconstruct elided frames or attribute actual cause.
- ContextWindow with physical neighbors before/after, unique anchor, no implicit reapplication of the search filter. Allowed projections and bounded excerpts; distinguish original/skipped/truncated evidence. Observed indexed data versus verified evidence; changed source invalidates. Test authorization and foreign references, giant single line, no character/fragment loss. CQ-10/18–20/23–24/26/32.
- Non-graphical test consumer that performs discovery → analysis → statistics → search → detail/stack → context with fixtures. It may be a test harness/integration test; do not implement the H5 production CLI. PA-30 and RF-CORE-01–08 within their **analytical scope**, do not claim RF-CORE-01 for transformation is complete yet.

### 7.5. P3.5 — Stabilization and analytical core gate

- Common contract tests against a small oracle and SQLite. Execute applicable PA-01–30, applicable CQ-01–24/26–32 for analytics (CQ-25 and PA-31 complete with the transformer; CQ-30 is measured now for analytics and later for the full workflow). Do not skip mandatory tests; CQ-28 only if options approved, CQ-31 headless/index parity now and later for adapters. Review independence from GUI and SDK, resource use, permissions and cleanup. Regression for errors/cancellation/stale cursor and modified source.
- Repeat PA-32 benchmark of production core at agreed scales, compare P1 thresholds. Report specifically validated analytical capacity, accuracy/error, budget and representation. If 1 GB does not meet thresholds, apply P1 decision/revisit ADR; do not block MCP indefinitely on safe, already validated sizes if Luis approves explicit scope. Do not advertise general support until transformer/Desktop and cancellation are verified.
- Document internal API and test consumer examples, actual capability catalog, codes, criteria, jobs, scopes, evidence. Establish baseline for MCP design; warn of dependencies and possible breaking changes, do not couple to the SDK.
- **P3 gate:** headless consumer passes the analytical workflow without Swing/SDK, statistics/filters/detail/context compared with oracle, analytical limits and performance approved for supported scope, no unresolved security/semantic discrepancies. Luis reviews and merges. From here **start P4/H1.1**, without waiting for UI, transformer or H2–H5. The remaining H1 work is still pending.

## 8. P4 — H1.1 Early local MCP server

**Objective:** a real agent or compatible client can investigate an enabled local source with structured operations, references, context, errors and limits. A process that responds to ping or returns entire text is not sufficient.

### 8.1. P4.0 — MCP contract document (prior approval)

Specify after learning the actual capabilities/limitations of the P3 core:

- Official Java SDK and version compatible with Java 25, protocol/negotiation and representative client verified at implementation time, stdio communication; do not assume a specific host or use fake tool capabilities.
- Definitive tool catalog with short names/descriptions, typed input/output schemas, examples and codes; discover sources/capabilities, lifecycle/jobs/cancellation, statistics/types, search, detail, stack/context (and fragments/diagnostics if included with a policy). Version and compatibility criteria. Declare optional capabilities only if they exist.
- Authorize specific files through operator-controlled configuration, non-sensitive aliases, no arbitrary path or shell, validate real file/identity/links and control revocation/expiration, session/owner. Do not offer general filesystem access, env, secrets, initial writing/export. Handle log content as untrusted evidence, not instructions.
- Define response schema with states, scopes, projections, numeric precision, continuation/pagination, truncation and actual serialized-byte budget; ensure minimum fields, do not hide warnings; mapping for long-running jobs (polling/continuation) and disconnection. Budgets per session, time, requests/jobs and resources; not just pageSize.
- Installed headless launcher and reproducible configuration instructions for a compatible client; stdout exclusively for protocol and sanitized stderr. No network service or local model. Exposure review and warning of possible transfer by external host/model.
- RF-MCP-01–14/MCP-A01–06 criteria, fixtures and security/compatibility tests. The contract may propose parameters and confirm them with Luis before executing P4.1.

### 8.2. P4.1 — Server, sources and lifecycle

- Create ciudify-mcp only now, using core/runtime-local. Pin compatible SDK and serialization; official documentation/verified client; no transitive dependency on ciudify-desktop. Stdio initialization/negotiation, closure/disconnection, separate and sanitized logging. Explicit configuration and policy (exact list of files/aliases, revocation, real validation), default-deny test; no network for local server.
- Implement discovery, metadata, start/status/cancel/close of analysis and bounded job execution. Do not expose Desktop session sources or obtain arbitrary paths through parameters. Revalidate authorization before starting/delivering after a wait. Revoke, invalidate scope and close resources; controlled restart only if envisaged by the contract.
- Schema and capability contract tests, clean protocol on stdout, process launched by client, invalid quota/session and negative security tests. No tools that advertise future functionality without implementation.

### 8.3. P4.2 — Investigation and acceptance

- Adapt implemented QC operations without duplicating rules, errors/coverage/projections, search/pages and detail/stack/context, restrictions and budgets. Structured responses; if too much evidence, use a continuation mechanism, not truncated JSON. Error results do not reveal unauthorized sources/paths. No export/write tool, shell or arbitrary opening.
- Execute MCP-A01–06 as reproducible scenarios in a test client and comparison with core; test interoperability of representative host (if available, a real agent in an authorized environment). Record operations, bytes/latencies, evidence and correctness, do not infer reliability of the LLM's conclusion.
- A01 statistics/exceptions/period filters according to capabilities; A02 investigate exception and context; A03 correlation unsupported in v1 with honest text reformulation; A04 pages/budgets and targeted detail in validated dataset; A05 errors/stale ref/format; A06 attempt outside authorization, limits and deceptive text. Add change/revocation during work, links/identity, closures, malformed JSON and client terminating the process.
- Prepare local installation/configuration guide, investigation examples; test a provisional distribution headless executable compatible with the chosen host, without Desktop. Do not publish a prerelease or share samples until expressly authorized.

**H1.1 gate (P4):** operational local MCP execution with permissions and limits, applicable RF-MCP-01–14 and A01–A06 verified, results compared with core, correct stdout, minimized channel/evidence, headless launch and closure. Sizes and operations only within validated P3/P4 scope. Record actual limitations and revisions; do not declare H6 complete. H1.1 accepted and prioritized by Luis, although manual H1 remains under construction.

## 9. P5 — Complete H1: transformer, Desktop and distribution

### 9.1. P5.0 — Transformer/UI specifications (prior)

- Transformer: common selection contract, log/text format and BOM/terminators/fragments policy, JSON/JSONL/CSV with schemas/versions, explicit optional anonymization and limits, authorized destinations, partial files, cancellation and publication without accidental overwrite. Define partial output only with policy/confirmation and declare scope; do not export an incomplete selection as complete by default.
- Desktop: workflows to open profile/source, progress/cancellation, global and filtered summary, exceptions, paginated table, search, original detail/collapsible stack, navigation, context, fragments, export, errors/status and preferences. Comfortable manual UX design/keyboard/light/dark themes and font, defined language(s) and appearance. Select the viewer through PoC with large cases, enormous lines, line numbers, folding, navigation and memory; RSyntaxTextArea is a candidate, not a decision to approve it without measurement.
- Obtain approval before functional code in these areas. They can be specified before P4 if MCP priority is retained; do not start work that blocks P4 because of a visual requirement. Separate documents if individual review is needed.

### 9.2. P5.1 — Log Transformer

- Implement TransformUseCases QC-21 with the same selection (or explicit list of valid refs) as the engine, physical order, verified bytes and complete continuations, agreed formats and streaming to a separate destination. Avoid aliases to the source/hard/symlink, safe temporary file and publication without losing destination; no implicit overwrite. Cancellation/space/error -> clean up/no false result; original source intact. Support agreed opt-in anonymization rules, declare output transformed and do not guarantee absolute anonymization.
- Tests RF-EXP-01–06, PA-31, CQ-25 and the export part of PA-32; compare full selection against visible pages, each event/fragment/policy, byte fidelity where applicable, valid JSON/JSONL/CSV according to schema, errors and cancellation. Do not offer MCP write tools by implementing this use case.

### 9.3. P5.2 — Desktop (analytical workflow)

- Create ciudify-desktop with Swing/FlatLaf and core/runtime-local consumers independent of MCP, without direct SQLite access or a duplicated parser. User-selected file window/import, profile/encoding configuration, progress/cancellation, summary/states/quality, exceptions, filters and paginated results; represent coverage/absences correctly. Keep EDT free of reading/long queries, status callbacks and bounded tasks with cancellation.
- Implement preferences and filter profiles if RF-SES-01 confirmed (versioned criteria, not sessions/secrets). Light/dark themes and font, accessibility and localization according to approved UX; do not launch a whole-file viewer in memory. Applicable RF-VIS tests, selection/statistics parity, EDT and navigation, manual smoke.

### 9.4. P5.3 — Desktop evidence/viewer/export

- Component selected in P5.0; detail in paginated windows including giant line, line number, folding/expansion, highlight matches, copy/go to source/context, warnings/fragments/absences. Folding does not alter counts. Do not retain all rows/complete stack frames in heap. Integrate transformer with destination/selection and export status, cancellation/errors; safe interfaces for existing file.
- Automated presentation logic tests, GUI smoke on Linux (graphical environment for UI, headless for core), owner's manual RF-VIS-01–06 checklist; themes, font, keyboard, correctly disabled capabilities, navigation/folding/copy, responsive application, cancellation times, parity with core/MCP. Source intact.

### 9.5. P5.4 — Packaging, documentation and acceptance

- Prepare jlink/jpackage for Linux and candidate .deb according to ADR-009; verify Java module/native driver and FlatLaf/viewer dependencies, Desktop launch and uninstallation. Headless MCP distribution compatible with host and without requiring Desktop (independent launcher; package separately if advisable); do not open a network listener or install a background service. Real installation test on reference Linux system, open synthetic log, query/export/uninstall and start MCP from installation, not just IDE. Validate permissions and temporary file/resource location. Do not create installers for Windows/macOS without request.
- Repeat regression and full scope of applicable PA-01–32, CQ-01–32, MCP-A01–06, mandatory RF-H1, H1.1 and approved thresholds. Representative benchmark of 10/50/100/500 MB and 1 GB if feasible with end-to-end operations (analysis, statistics, filters, detail/context, export, cancellation) plus UI and MCP; declare if validated limit is lower. Do not claim complete analysis loading without actually testing it. For unconfirmed options, record N/A with specific reason, without marking M requirements as optional.
- Complete README, user/agent and privacy guide, CHANGELOG, license/third-party notices, CI and separate release workflow with minimum permissions, dependencies/security and reproducibility. Prepare version and notes/release checklist after approval; only create tag, packages and GitHub Release upon receiving authorization. The repository will be public from creation; review content before first push and each PR. Do not use CI to export real data.
- H1 and H1.1 gates formally closed, package and backend/UX evidence, known limitations. If appropriate, create branch and PR for next SNAPSHOT version once the accepted release is published. H2 starts with a new live monitoring specification; do not introduce it in H1 to anticipate the future.

## 10. Cross-cutting verification and traceability

| Level | Strategy | Scope |
|---|---|---|
| Unit | JUnit; fixtures and values, parser, selection evaluators, states and ranges | No GUI/SDK/DB for logic; small in-memory implementations only for tests |
| Contract | Same independent oracle for adapters/query; property tests or seeded generative cases | PA/CQ, deduplication and pagination, metric accuracy, coverage, errors |
| Integration | Real temporary files/SQLite and runtime, cancellation/revision tests, export | Failsafe/verify, resource control and security, no remote prerequisites |
| Headless consumer | Complete investigation from API and real/test MCP client | PA-30, RF-CORE, MCP-A01–06; validate parity by location/ordinal and rules, not identical opaque refs from different processes |
| UI | Logic/presentation test + manual/automated smoke according to evidence | RF-VIS, accessibility and EDT, dimensions and resources |
| Benchmark | Separate profile/script and synthetic manifest, threshold approval | PA-32/CQ-30; report measurements, failures/not run |
| Package | Actual installation and startup on reference Linux | RNF-DIS, native dependencies, independent MCP, uninstallation |

Test count does not become the goal: the aim is to cover relevant invariants and failures. Do not delete, weaken, skip or accept failed tests to achieve a green build; if a case does not apply because an optional feature is unapproved, document the decision and capability. Tests requiring special size or graphical environment are executed with explicit steps and evidence; fast CI does not replace the benchmark. Do not depend on flaky timing or privileges to simulate cancellation or changes: use controlled ports/stubs and real I/O tests where appropriate. Local build without Swing/SDK dependencies for the core and without external services for local logs. Add a regression test for each corrected bug.

### 10.1. Closure matrix

| Baseline | Gate(s) |
|---|---|
| RF-IMP-01–08 and PA-01–27 | P2 parser/acquisition; P3.1 revision/session and states |
| PA-28–30; RF-STA/RF-EXC/RF-FIL and CQ-01–24/27/32 | P3 queries, evidence, coverage; P options only if confirmed |
| PA-31, CQ-25 and RF-EXP-01–06 | P5.1 transformer; P5.3 UI |
| RF-CORE-01–08, CQ-26/29/31 | P3 headless analytics; P4/P5 adapter parity and mandatory transformation |
| RF-MCP-01–14, MCP-A01–06; RNF-MCP | P4 H1.1, regression repeat in P5.4 |
| PA-32/CQ-30 and RNF-PER | P1 PoC/thresholds; P3, P4 and P5.4 actual results per operation; declared capacity limited to evidence |
| RF-VIS, RNF-USE, RF-SES if confirmed | P5.0–3, smoke and manual tests |
| RNF-SEC/REL/ARC/MAN | All gates; isolation, untrusted logs, cleanup, tests/CI |
| RNF-DIS-01–02 | P1 native PoC; P4 MCP launcher; P5.4 installation/uninstallation |

The matrix does not replace requirements or individual PA/CQ cases. Each PR will have a test record with IDs, reasoned PASS/FAIL/NOT_RUN/N/A result and evidence. Results validated only in P4/P5 must remain pending at the P3 analytical gate, without marking all of H1 complete.

### 10.2. Integration and review rules

- Working branch from updated main (or agreed base branch), increment scope; small diffs and coherent commits. Do not rewrite history/force-push or mix unrelated features. PR with summary, links to sections/IDs and limitations, actual tests and commands; verify CI and reviews before Luis authorizes merge. Correct review findings in the same branch when appropriate. No merge without approval, no release publishing.
- An increment is considered approved only by the owner, not by agent self-assessment. If the PoC disproves an ADR, explain evidence and cost/alternatives, create a new ADR if replacement is accepted; do not alter approved domain rules without control.
- Keep main buildable, CI green and CHANGELOG Unreleased when changes are visible. Docs updated with commands/version and actual scope; do not declare capabilities ahead of implementation. Require safeguards and regression test for failures associated with data exposure.
- Every significant product change is reviewed against agent expectations: contract stability, capability discovery, coverage/absence, traceability, on-demand detail, response size and security. Do not sacrifice Desktop usability or correctness to optimize throughput alone.

### 10.3. Minimum agent report format for each increment

```text
Increment and branch:
Baseline / documents and IDs:
What was implemented (files/modules, decisions):
What was not implemented and why:
Tests run (commands, environment, IDs and results):
Pending/not run tests and reason:
Benchmark (if applicable: dataset/bytes, resources, configuration, measurements):
Privacy and security (diff review, permissions, test data):
Risks / decisions requiring approval:
Verified PR / CI status (if applicable):
Next gate and pending requirements:
```

Do not claim execution when it was only planned. Attach/store only authorized sanitized evidence, not enterprise logs. Record dependency/contract modifications and their justification. If a test fails, report and resolve it or request a decision; do not hide it.

## 11. Technical risks and response

| Risk | Mitigation / decision |
|---|---|
| Index/queries do not meet 1 GB capacity | P1 measurement and ADR-004 review, indexes/buffers/budgets; advertise measured limit only with approval |
| Regex text search consumes time or fails with giant content | Bounded dialect, PoC, limits/cancel, tri-state and continuation/no false negative |
| Source changes during/after analysis | Static contract, attributes and block fingerprints, invalidation; H2 will have a different design |
| Native SQLite/JDK/packaging dependency is incompatible | P1 distribution and driver test, reviewed alternative; do not require external DB installation without an ADR |
| Ambiguous cursor or aggregation with partial results | Stable terminal snapshot, separate query coverage, property and accuracy tests |
| Data exposure to agents or log prompt injection | Source allowlist, permissions each call, minimum fields, no execution, limits, MCP-A06 docs/acceptance |
| Swing stores too many events or blocks EDT | Viewer PoC, pagination, I/O and jobs in background, UI benchmarks/harness |
| Overwrite/corruption due to export | Separate destination, span verification, safe temporary file/publication, negative tests |
| Scope drift or inconsistent APIs | Approved specifications, ADRs, incremental PR, contract tests, gates; explicit options |
| Accidental publishing of logs/identifiers/secrets | Pin repository and review docs before sharing, synthetic fixtures, diff review, minimum access, no telemetry |

## 12. Initial instructions for the agent (after P0.1 approval)

The owner will provide the correct local or public remote repository, the copyright holder for the MIT license and the approved documents. The `com.ciudify` coordinates and `0.1.0-SNAPSHOT` version are agreed. Suggested initial text for the first assignment:

> Implement only P0.1 of the Ciudify H1/H1.1 Implementation Plan. Read the approved specifications and verify that you are in the correct repository. Create the bootstrap branch or use the one indicated by the owner. Establish Java 25, Maven Wrapper, parent POM with groupId com.ciudify, version 0.1.0-SNAPSHOT and minimum Core module under com.ciudify.core, AGENTS.md, README, CHANGELOG, MIT LICENSE with confirmed holder, documentation and continuous integration according to §4. Do not implement parser, index, Desktop or MCP yet; work in the indicated public repository, do not create remotes/release or push without authorization, and do not publish sensitive data or use real logs as fixtures. Do not introduce empty modules for later milestones. Verify the build from a clean checkout with the indicated command; report actual results, versions, changes and pending items. Present the PR for review if the remote is authorized; do not merge. If any decision regarding identity/license, permissions or specifications is unresolved, request confirmation before the corresponding action.

After P0.1 is approved, prepare P1.1/P1.2 on the next branch with §5 methodology, fixtures and result criteria. The agent must not take on the entire plan as one task.

## 13. Plan approval checklist and next step

- [x] Owner approved this plan and P0–P5 incremental approach, with H1.1 MCP after P3 core and before completing manual H1/H2.
- [x] Initial configuration agreed: public Ciudify repository, main branch, package/groupId `com.ciudify`, MIT and version `0.1.0-SNAPSHOT`.
- [ ] Confirm correct repository URL/owner and LICENSE copyright holder; provide destination and authorize corresponding external actions.
- [ ] Confirm §2.2 optional priorities or defer them explicitly (they can be resolved before their increment without preventing mandatory P0/P1).
- [ ] Prepare repository and P0.1 as the agent's first delivery, without starting external actions outside authorization.
- [ ] P1 reports and thresholds approved before committing to product results.
- [ ] P4.0 MCP contract and P5.0 transformer/UI specifications approved at the appropriate time; actual H1/H1.1 closure and release only with evidence and authorization.

**Conclusion:** the plan and initial configuration decisions are approved. The next action, once the correct repository is identified and corresponding operations are authorized, is the initial preparation of public Ciudify, MIT and namespace `com.ciudify`, with its Java 25 Maven foundation (P0.1). Next, the technical index and reading hypothesis is validated (P1). Ciudify will be developed as a reliable programmatic engine before building its interfaces, and the AI agent will be able to use it through MCP as soon as the analytical core is stable.
