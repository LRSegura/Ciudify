# Ciudify — Initial Architecture Decision Records (ADRs)

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Version | 0.2 |
| Date | December 31, 2026 |
| Status | Accepted by the project owner on December 31, 2026; validation and PoCs pending where applicable |
| Related document | Ciudify — Technical Architecture 0.2 (approved) |
| Baseline | Vision and Scope 0.5; Requirements 0.3; Domain Model 0.3; Parser Specification 0.2 (approved) |

## 1. Purpose and record

An ADR records an architectural decision, its motivating context, alternatives, consequences and how to verify its suitability. It is not a list of dependencies or implemented tasks. This record contains accepted decisions, based on approved functional documents and the explicit preference for a product centered on AI agents.

States: **Proposed**, **Accepted**, **Rejected**, **Superseded**. Some accepted decisions may remain subject to a feasibility test; acceptance does not mean that performance or compatibility have already been verified. A decision that changes is superseded by a new ADR referring to the original; the historical record is not silently altered.

| ID | Decision | Current status | Verification |
|---|---|---|---|
| ADR-001 | Agent-first, headless Core and shared contracts | Accepted | Headless contract, parity |
| ADR-002 | Modular Maven repository and ports/adapters | Accepted | Dependencies and CI |
| ADR-003 | Incremental reading of an immutable source and evidence by reference | Accepted | Integrity PoC, PA-23/25/26/27 |
| ADR-004 | Embedded SQLite as a temporary metadata index | Accepted, subject to PoC | Queries, resource consumption, driver, 1 GB |
| ADR-005 | Shared selection engine and progressive text search | Accepted, subject to PoC | Filters, regex, coverage, export |
| ADR-006 | Asynchronous work, terminal snapshots and stable pagination | Accepted | Cancellation and cursor contract |
| ADR-007 | Local stdio MCP in H1.1, authorization and minimization | Accepted; H1.1 order confirmed | MCP-A01–A06, client test |
| ADR-008 | Paginated, decoupled Swing/FlatLaf Desktop | Accepted; viewer subject to PoC | EDT, viewer PoC, parity |
| ADR-009 | Java 25 LTS, Maven, Linux packaging and automation | Accepted | Compatibility and installation test |
| ADR-010 | Private, ephemeral sessions isolated by process | Accepted | Cleanup, permissions, no cross-exposure |
| ADR-011 | Incremental export and shared selection | Accepted | Selection equivalence, evidence and publication |
| ADR-012 | Correctness as a contract and evidence-based capacity acceptance | Accepted | Fixtures, integration and benchmarks |

## ADR-001 — Agent-first, headless Core and shared contracts

**Context.** Ciudify's primary user will be an AI agent; Luis also needs a product that is pleasant to use manually. Agents require structured operations, references, actionable errors and bounded queries. The approved parser does not depend on Swing or an SDK.

**Alternatives.**

- Build Desktop first, treat the GUI as the main application and automate it from MCP.
- Implement two specialized engines, one for Desktop and the other for MCP.
- Build a headless domain/application engine with shared use cases, to which adapters connect.

**Accepted decision.** Third option. Core defines the semantics of analysis, queries, metrics, references, coverage, selection/export and ports; the local runtime assembles implementations. MCP, Desktop and CLI transform input/output without duplicating rules. Responses include scope, quality, state, limits and evidence. H1 first validates a non-graphical consumer, and H1.1 delivers MCP early. Ciudify neither integrates an LLM into Core nor requires Internet access.

**Consequences.** More upfront work on contracts and tests, less divergence in the long run, and easier consumption by agents and other clients. Avoid abstractions that implement hypothetical H7 needs; introduce ports motivated by current capabilities.

**Verification.** RF-CORE-01–08, PA-30/31 and a distinct-count/occurrences fixture. Run the full flow in a JVM without a graphical environment. Test result parity with Desktop/MCP. Compilation must fail if Core requires Swing, an SDK, SQL or a specific application framework.

## ADR-002 — Modular Maven repository and ports/adapters architecture

**Context.** H1/H1.1 share a substantial amount of code and need to be distributed independently; future sources must not compromise the engine. The open-source project must remain manageable by one person and agents.

**Alternatives.** Single Maven project without boundaries; multiple repositories/microservices from the outset; multi-module Maven repository with dependencies pointing toward Core.

**Accepted decision.** Single repository with a parent/aggregator POM, ciudify-core, ciudify-parser, ciudify-source-file, ciudify-index-sqlite, ciudify-runtime-local, ciudify-desktop and ciudify-mcp when applicable. Adapters depend on Core; composition through constructors in the local runtime. CLI and remote sources are introduced at their own stage; Gateway may require independent distribution/repository, with a separate decision. Transformation is a Core use case and output port; it does not require a separate module until a technical reason arises.

**Consequences.** Coordinated build, verifiable boundaries and small replaceable units. More POMs and API discipline, without operating internal services. Review granularity if a module contains only hypothetical abstractions or circular dependencies arise.

**Verification.** Maven reactor, unit tests by module, dependency graph and headless build without transitive Swing dependencies. Linux CI. Check that the API does not expose JDBC, external SDKs/DTOs or UI objects.

## ADR-003 — Incremental reading and evidence for the observed revision

**Context.** Typical logs are under 100 MB; target is 1 GB. The parser must preserve spans, lines, bytes and original text, even with huge inputs and subsequent changes. The tool must not modify the source or invent historical evidence.

**Alternatives.** Load the entire file into memory; always copy the entire file into a private snapshot; incrementally read the static original with offsets and revision verification.

**Accepted decision.** Incremental reading with Java NIO and long positions, SHA-256 of the observed scope and fixed-block digests (1 MiB candidate) recorded during analysis, file identity/metadata before and after, evidence retrieved through positional reads and verification of those same bytes. For partially read sources, retrieve only ranges whose integrity can be demonstrated. Detected changes invalidate references and require reanalysis; if the file is unavailable, report that fact. Do not copy the entire file by default.

**Consequences.** Memory tied to buffers and managed segments, targeted retrieval without loading everything. Hashing and additional block I/O; distinguish the indexed revision from currently verified evidence. A concurrently modified source has no guarantee of an atomic snapshot; changes with restored attributes in unrequested blocks may go unnoticed until inspection. H1 assumes static sources; H2 requires its own following policy. Do not promise global integrity based on attributes or fingerprints without checking them.

**Verification.** PA-23/24/25/26/27, multibyte/BOM/LF/CRLF, large line, truncated file, replacement and mutation with restored mtime; targeted query of changed block, errors without incorrect evidence, canceled export. Measure hashing, offsets, duration and costs on a 1 GB corpus; static-source tests as a condition.

## ADR-004 — Embedded SQLite for metadata and queries

**Context.** The engine needs statistics, exception types, compound filters and access by location without unlimited heap growth. Consistent transactions across event/occurrences/coverage are required. Large duplicate texts need not be stored.

**Alternatives.** In-memory maps and lists; custom binary index file; specialized text search engine (Lucene); embedded SQLite.

**Accepted decision.** Private temporary SQLite per session as the first index implementation; candidate driver Xerial sqlite-jdbc, encapsulated in ciudify-index-sqlite. Logical tables for session/revision, events, occurrences, fragments/diagnostics and fingerprints; metadata and spans, not complete raw text. Indexes based on measured query plans and shared semantics. Single writer, bounded batches, atomic transactions, referential integrity and parameterized statements. Core knows a port, not SQLite. A small in-memory implementation will be the reference in tests.

**Alternative reviewed with the owner: Redis.** SQLite remains the choice because it suits the local on-disk index, embedded relational queries and lack of a separate server. Redis may be reassessed for shared caching, coordination and distributed concurrency if H7 requires it. It is not added as an MVP dependency.

**Consequences.** Expressive relational queries, lower cost of maintaining a custom index; requires temporary disk space, managing limits, cleaning auxiliary files and validating the driver with native libraries, jpackage and JDK 25. Broad text searches will still read spans; if the PoC reveals bottlenecks, consider a specialized index later. Neither universal superiority nor performance is promised by using SQLite.

**Verification.** PoC with 10/100 MB corpus and up to 1 GB, cases of high event/exception density, measurements of RSS/heap/temp/latency, SQL plan and equivalence with reference index. Validate transactions, interruption, lack of space, native dependency loaded from a Linux installation. Confirm budgets and thresholds before accepting H1; if they are not met, supersede this decision with an evidence-based ADR.

## ADR-005 — Shared selection and progressive text search

**Context.** Desktop, export and agents must obtain the same semantic result. Regex must not block the process or confuse limits with absence. Search must find continuations and return the complete event as a unit.

**Alternatives.** Separate filtering by client; scan the entire source for every operation; FTS initially; prefilter metadata using the index and search text in candidate spans, with limits.

**Accepted decision.** One filter specification (OR within a dimension and AND across dimensions), index-based composition and verified selective retrieval; incremental literal search and regex by physical line, document the dialect and evaluate RE2/J as a candidate for a bounded engine. Do not offer arbitrary multiline patterns in H1 unless decided later. Exception types use identified occurrences; absence/unsupported field/partial query are different states. Pagination preserves the scan position; exact totals are computed only when sufficient coverage is available. No initial FTS index.

**Consequences.** Less duplication and less disk space than indexing all text, but a broad text search may require reading a lot of content. RE2/J must be validated against real dialect and needs; limits for lines/patterns, time, bytes and cancellation are documented. Unsupported patterns or lines that cannot be examined in full produce a limitation diagnostic, not silent false negatives. FTS later if the measured benefit justifies it.

**Verification.** Continuation match cases, one event per result, cross-filtering, type counts, unsupported fields, invalid/adversarial regex, huge line, Unicode bytes split between buffers, search with matches at the end, bounded pagination without duplicates, the same selection exported. Measure broad queries and revisit the design if latency is unacceptable. Detail dialect/ranges in the engine specification.

## ADR-006 — Asynchronous jobs and terminal snapshots

**Context.** Analyzing 1 GB can be a lengthy operation; agents must not depend on one blocking call or repeatedly request an entire log. Desktop needs progress and cancellation without freezing. Pages must retain their meaning.

**Alternatives.** Single synchronous call; reading a mutable database while indexing; asynchronous jobs with immutable snapshot results.

**Accepted decision.** Start → job/session → status/progress/cancellation → valid terminal snapshot and queries (including partial when applicable). Bounded jobs/queues/workers. Opaque cursor tied to session, revision, filter and total order (ordinal by default); keyset pagination and text scan continuation. Closing invalidates refs and cleans resources. H1 does not query a mutable index; H2 and possible incremental checkpoints are designed later.

**Consequences.** Agents can manage progress and decide the next step; easier consistency; no definitive explorable statistics before the first valid snapshot. Cancellation is not interpreted as a finalized event. Introduce checkpoints only if the need and resources justify them. Avoid excessive polling through cadence recommendations and status responses.

**Verification.** Cancel at read, transaction, query and export points; check resources, coverage/state and absence of misleading results. Test changed filters, stale/tampered cursor, ties, modified source, successive pages and two isolated clients. Measure cancellation latency and time to first information.

## ADR-007 — Early, controlled local stdio MCP server

**Context.** Luis confirmed delivery of basic local MCP immediately after the stable Core, with H6 as consolidation. The agent needs discovery, investigation tools and context without opening a GUI or receiving all logs. Log content is untrusted and may be sensitive.

**Alternatives.** Defer MCP to H6; automate Desktop; always-on HTTP server; host-launched local headless stdio server.

**Accepted decision.** In H1.1 use a headless stdio MCP server with the official Java SDK as candidate, local runtime composition and a tool catalog oriented toward investigation, status/cancellation, metrics, search, detail and context. Validate schemas and permissions in the adapter; explicit operator authorization of specific files, opaque refs, revocation and quotas; no arbitrary path, shell, env or arbitrary export/write operations. Stdout for protocol only, sanitized technical logs to stderr. No LLM or HTTP by default. H6 consolidates compatibility and new authorized sources/capabilities.

**Consequences.** Early integration with agents, Desktop independence and easy local deployment; one process per host, possible repeated indexing, need for secure configuration and SDK/client compatibility. stdio is not authorization in itself. Ciudify separates evidence from instructions, but cannot fully control how the external model reacts or retrieve data already sent. Token savings are not claimed without measurement.

**Verification.** RF-MCP-01–14, MCP-A01–A06, representative client launched via stdio, protocol negotiation, clean stdout, structured errors, limits, revocation, source change, file outside authorization, symlinks and adversarial payload. Measure calls/bytes/latency and compare facts with Core; do not rely on agent conclusions as an oracle. Design final catalog/schemas before H1.1.

## ADR-008 — Swing/FlatLaf Desktop with paginated visualization

**Context.** Developers need manual analysis, themes, navigation, filters and original content. The EDT must not perform I/O-intensive analysis and 1 GB must not be loaded into a text component. Swing/FlatLaf is the accepted reference direction.

**Alternatives.** TextArea/table loading all rows; web interface or browser-based application; Swing with a paginated/virtualized model and incremental detail.

**Accepted decision.** Swing+FlatLaf, paginated event list, evidence-by-range use case, collapsible detail view with line numbers and context, workers/executor and bounded EDT updates. PoC of RSyntaxTextArea versus a virtualized viewer or another alternative; no component is approved before there is evidence. Desktop consumes only Core/runtime, not SQL or parsing logic.

**Consequences.** Preserves the Java workflow and ease of packaging without a browser, requires attention to selection/navigation and page management. Highlighting/folding are presentation; they do not alter queries or export. Themes, font settings, keyboard and clear labels must be validated. Do not turn agent-first architecture into a deficient secondary human interface.

**Verification.** RF-VIS-01–06, scroll/EDT benchmark, events with huge stacks and bounded memory, navigation/copy/folding with access to all available lines, themes and fonts, consistency with Core/MCP. Choose component after PoC.

## ADR-009 — Java 25 LTS, Maven, local Linux distribution and automation

**Context.** Java, Maven, Swing and Linux align with the approved direction; open and maintainable product with Desktop and headless execution. New dependencies must be verified for the JDK and packaging.

**Alternatives.** Java/Gradle and different distribution; server frameworks for everything; Java SE + Maven stack with dependencies limited by adapter.

**Accepted decision.** Java SE 25 LTS, Maven Wrapper with pinned version when creating the project, JUnit Jupiter, Surefire/Failsafe, GitHub Actions for CI and release when applicable. Evaluate jlink/jpackage for Linux Desktop (.deb candidate) and a host-compatible headless MCP launcher/distribution; package only the dependencies of each client. Quarkus not required locally; evaluate in H7. MIT license remains proposed, confirm together with repository/root package. Pin dependencies/SDK after verification; do not pin hypothetical versions.

**Consequences.** Build/test consistency, reusable Java experience; SQLite/JDK/SDK packaging may require specific configuration, startup test from a real installation. Maintain SBOM/dependency updates according to release plan; avoid unauthorized cross-platform complexity.

**Verification.** Reproducible build with JDK 25 and wrapper, separate headless/GUI tests, SDK/SQLite integration, installed startup on Linux and shutdown. Validate MCP launcher options and stdout; installation, execution and uninstallation documentation. Verify maintenance/licenses and vulnerability checks before pinning dependencies and releasing.

## ADR-010 — Isolated ephemeral sessions and private temporary files

**Context.** An index contains potentially sensitive information. H1 does not require permanent restoration of complete sessions; H1.1 must not expose a Desktop session automatically or require a shared database.

**Alternatives.** Global persistent DB for all clients; central daemon with shared sessions; runtime and temporary index per session within each process.

**Accepted decision.** Third option; private root with owner permissions, budget, isolated sessions, close and cleanup; startup handles orphaned files through identification/locks without deleting others' or active files. Do not save full copies or persist the index by default. If H1 profiles are approved, save only filter/version configuration, not content. Full-session policy is deferred. Daemon/shared cache will have a separate ADR if justified and authorized.

**Consequences.** Less cross-exposure, no background service or locks between users; Desktop and MCP may repeat work if they query the same file. Abrupt shutdown may leave private temporary files until cleanup. Does not guarantee physical secure erasure or encryption; report and limit. References cease to be valid outside their session/generation.

**Verification.** Directory/DB/auxiliary-file permissions, close and error, simulate orphan and active process, space exhaustion, no exposure of another session, no persistence of complete text/credentials, revocation. Confirm retention and quota in PoC; verify production files are not included in repository/CI.

## ADR-011 — Incremental export over a verifiable selection

**Context.** The local transformer is a mandatory part of H1. Exporting by line match would lose continuations or change the filtered set. Structured formats and anonymization require explicit semantics and safeguards against modifying the source or losing the destination.

**Alternatives.** Independent export based on UI or grep; text reconstructed from indexed fields; Core use case that iterates the shared selection and retrieves verified evidence.

**Accepted decision.** Third option. Freeze filter/snapshot and physical order, iterate selection, retrieve original spans, write to an authorized temporary destination, confirm integrity and publish without unconsented overwriting. Stream metadata/JSON/JSONL/CSV exports with a versioned schema in a dedicated document; opt-in anonymization limited to rules. H1.1 MCP only for investigation, no agent export until an explicitly authorized expansion (RF-MCP-15).

**Consequences.** Consistent counts/selection, preserved continuations and lower memory; additional verification I/O and temporary space required. If coverage is partial, require a clear policy before export; do not mark success or source completeness without evidence. Destination cannot point to the original even through an alias. Do not claim universal anonymization.

**Verification.** RF-EXP-01–06, PA-31, selection by level/type/text and equivalence with search, verifiable byte/range/order, write/space failure, cancellation, unchanged original file, preexisting destination and alias/symlink/hard link. Define format/schemas and redaction before full implementation.

## ADR-012 — Correctness as a contract and measurement-based acceptance

**Context.** The parser and desired large-file target have been approved, but no benchmarks or finalized thresholds exist. For an agent, an apparently exact but incorrect count may produce erroneous conclusions. We need repeatable tests that do not depend on production data or an LLM's judgment.

**Alternatives.** Manual Desktop tests only; component tests without parity; domain/port/contract/acceptance suites and separate benchmarks.

**Accepted decision.** Synthetic parser fixtures as source of truth; shared contract test for adapters/consumers, integration with real files/SQLite, MCP-A01–A06 scenarios, security and package tests. Separate 10/50/100/500 MB and 1 GB benchmarks on agreed reference hardware, with several distributions and huge events. Measure time, resources, accuracy, coverage, cancellation and MCP volume. First PoC validates index/read/regex/viewer hypotheses; agree thresholds before accepting H1.

**Consequences.** Investment in fixtures and a reproducible harness, fast normal CI, evidence-backed decisions. Do not use sensitive logs in the repository without anonymization and review. 1 GB is not guaranteed capacity: record the validated size and revisit the architecture if it is lower. Agent usefulness metrics are measured against retrievable evidence, not invented answers or universal token savings.

**Verification.** PA-01–32, RF-CORE, MCP-A01–06, matrix of requirements and expected results, benchmark report with hardware/versions/bytes/seed/heap/RSS/temp files and latencies. Explicit acceptance of thresholds, no hidden failures; include superseded decisions where applicable.

---

## 2. Review rule and next decisions

On December 31, 2026, the project owner approved this record together with the technical architecture, after discussing the choice of SQLite over Redis. All 12 ADRs are accepted in their design scope, with PoCs, budgets, compatibility and specific decisions still pending. Later, create a new ADR if an accepted decision needs to be superseded.

Next specifications: query engine and Core contracts; read/SQLite/regex/integrity PoC and budgets; H1.1 MCP contract with final schemas and security configuration; exports and viewer/UX. Decisions on remote sources, CLI/Gateway distribution and full-session persistence are made at their respective stage.

**Note:** the approved parser rules, confirmed H1.1/H6 order and functional priorities still pending confirmation have been retained. None of the ADRs demonstrates that working code exists or that 1 GB has been achieved. Technical references and detailed traceability are in Technical Architecture 0.2.
