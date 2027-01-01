# Ciudify — Technical Architecture

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Document version | 0.2 |
| Date | December 31, 2026 |
| Status | Approved by the owner on December 31, 2026; technical alternatives subject to the agreed PoCs and checks |
| Baseline documents | Vision and Scope 0.5; Functional and Non-Functional Requirements 0.3; Domain Model 0.3; Parser Specification 0.2 (approved) |
| Complementary decisions | Ciudify — Initial ADRs 0.2 (approved) |
| Scope | Local architecture for H1 and H1.1; boundaries for evolution through H7 |
| Guiding principle | **Agent-first, developer-friendly** |

**Approval record (December 31, 2026):** Luis approved the architecture and the ADRs after specifically reviewing the choice of SQLite over Redis. Embedded SQLite remains the initial candidate for the temporary index; Redis may be reconsidered in later stages if distributed coordination or shared caching needs arise. The decision neither authorizes the introduction of Redis in H1 nor certifies SQLite for 1 GB. Version 0.2 records the approval without changing the limits, rules or priorities of the preceding documents.

## 1. Objective and design decisions

Ciudify will be a local engine for log analysis, querying and transformation, consumable through programmatic APIs and a graphical interface. The primary user will be an AI agent; human developers will retain a complete, straightforward workflow. The approved parser will be the single implementation of log segmentation and interpretation shared by all clients.

When two functionally equivalent solutions conflict, preference will be given to the one that makes it easier for an agent to discover capabilities, investigate autonomously with explicit permissions, interpret results without ambiguity, cite evidence and control data volume. This does not mean that an LLM should be incorporated into the core. Ciudify does not need an AI model or an Internet connection to analyze a local file.

| Principle | Architectural consequence |
|---|---|
| Engine first | Correctness is validated through operations without a GUI before building views or MCP tools. |
| One rule system | Desktop, CLI and MCP call the same use cases, filters, metrics, parser and evidence retriever. |
| Evidence over inference | Results with explicit scope, references, coverage status, quality, limits and unknown fields. |
| Progressive investigation | Summary → bounded search → detail → context; do not transfer the entire file by default. |
| Incremental reading | Bounded in-memory structures; on-disk indexes; retrieve the required ranges from the original. |
| Secure by default | Read-only source, MCP exposure authorization, untrusted data, limited resources and private temporary files. |
| Incremental evolution | Do not create Docker, SSH or Gateway services, dependencies or empty modules now. |

### 1.1. Boundaries and decisions that remain unchanged

- H1: analysis and transformation of static local files, with Desktop. H1.1: first local MCP integration immediately after stabilizing the H1 core, without waiting for H6 or for all Desktop visual details to be finalized. H2: local following; H3: Docker; H4: SSH; H5: CLI; H6: MCP consolidation/expansion; H7: Gateway.
- WildFly and custom application formats: the two profiles, fields, detection rules, fragments, encoding, exceptions, relationships, offsets and states established in the parser specification. No rule is redefined in this document.
- The additional numeric field will not be interpreted as a user, nor the thread UUID as a correlation identifier. They remain textual evidence; only structured fields supported by the profile will be supported.
- Physical order is the reference for context and export, even when timestamps are out of order. Time queries use an explicit basis without inventing a time zone.
- Files are usually smaller than 100 MB; 1 GB is the capacity target to be validated in H1.
- Priority recommendations still awaiting explicit confirmation in section 2.1 of the Requirements are retained unchanged: time-based statistics, Top N exceptions, class/package search, correlation if available and filter profiles are recommended for H1; Top N messages and full session restoration are recommended for later expansion. The architecture neither assumes that they have been confirmed nor requires implementation of an unsupported capability.

## 2. Context and containers

```mermaid
flowchart LR
    Dev[Developer] --> Desktop[Ciudify Desktop]
    Agent[AI agent / MCP host] -->|MCP stdio H1.1| MCP[Ciudify MCP]
    Dev -. H5 .-> CLI[Ciudify CLI]
    Desktop --> Local[Local runtime]
    MCP --> Local
    CLI -.-> Local
    Local --> Core[Ciudify Core]
    Local --> Parser[Parser]
    Local --> Index[Temporary SQLite index]
    Local --> File[File adapter]
    File --> Logs[(Read-only original logs)]
    File --> Out[(Authorized H1 exports)]
    Core -. ports .-> Parser
    Core -. ports .-> Index
    Core -. ports .-> File
```

The local runtime, Core, parser and adapters are libraries instantiated within each client process; the diagram conveys responsibilities, **not** a central server, a database shared between processes or internal HTTP calls. Desktop can work without MCP. MCP runs in headless mode without Desktop. The agent host starts the MCP process and controls the external model; Ciudify does not invoke the model.

H1/H1.1 will operate on one static source per analysis session. Multiple simultaneously active sources and multi-source correlation are not required in H1. The runtime may manage sources sequentially with independent identifiers and quotas. There will be no remote access or port listening by default.

## 3. Logical and physical organization

### 3.1. Proposed Maven repository

```text
ciudify/
├── pom.xml                         # parent/aggregator, common configuration
├── mvnw / mvnw.cmd / .mvn/           # version-controlled Maven Wrapper
├── ciudify-core/                   # domain, application, ports and contracts
├── ciudify-parser/                 # profiles and incremental parser
├── ciudify-source-file/            # NIO reading, identity, retrieval and export destination
├── ciudify-index-sqlite/           # local index implementation
├── ciudify-runtime-local/          # local composition and lifecycle
├── ciudify-desktop/                # Swing interface (H1)
├── ciudify-mcp/                    # MCP stdio server (H1.1)
├── docs/                           # specifications, ADRs, guides and contracts
├── packaging/linux/                # local distribution when appropriate
└── .github/workflows/              # CI and publishing at the corresponding stage
```

Each module will be created when it is needed. Initially, the transformer is a set of Core use cases; it will be extracted into a dedicated module only if the format implementations or dependencies justify it. A single repository is initially proposed, not a microservice or a repository for each library. An aggregator POM makes it easier to build and test consistent versions through the Maven reactor. The definitive Java root package, repository name, proposed MIT license and version numbers will be confirmed when preparing the skeleton.

### 3.2. Responsibilities and dependencies

| Module | Responsibility | Allowed project dependencies |
|---|---|---|
| ciudify-core | Identities, states, model, query rules, selection, metrics, coordination of analysis/export, port interfaces | None; Java SE, isolated tests |
| ciudify-parser | Profiles, detection, delimitation, incremental logical reading, exception and quality recognition | Core |
| ciudify-source-file | Open an authorized source, incremental/positional reading, revision identity and validation, secure export writing through a separate port | Core |
| ciudify-index-sqlite | Temporary metadata persistence, transactions, parameterized queries, cursors, cleanup | Core; encapsulated JDBC/driver |
| ciudify-runtime-local | Construct services, configure dependencies, sessions, jobs, resources and local policy; no interpretation logic | Core, parser, source-file, index-sqlite |
| ciudify-desktop | Manual workflows, display and navigation, UI preferences, mapping states to messages | Core, runtime-local; Swing/FlatLaf |
| ciudify-mcp | Adapt schemas and errors to MCP, authorization by sources/operations, response budget, documentation and transport | Core, runtime-local; SDK and serialization only at the boundary |
| ciudify-cli (H5) | Arguments, human-readable and structured output, exit codes | Core, runtime-local; no Swing |

The Maven dependency arrow points from the adapter toward the Core contract. The concrete implementation is injected when assembling the runtime. There are no dependency cycles. Core does not import Swing, JDBC, SQLite, JSON from an SDK/external API, UI, MCP, SSH or Quarkus. It does not need a dependency injection library: constructors and interfaces are sufficient.

Separate packages are proposed in Core for the domain, application/use cases, inbound ports and outbound ports; a small public API, with internals not exported as a stable contract. Boundary values are immutable or read-only, using domain types (not a Swing Model, ResultSet or schemaless Map). Extract additional modules only when maintainability, packaging or dependency reasons are established. Semantic stability matters more than freezing class names in a preliminary specification.

### 3.3. Technologies

| Area | Proposal | Pending verification |
|---|---|---|
| JVM | Java SE 25 LTS, build with release 25 | Library and distribution compatibility |
| Build | Maven Wrapper; pin a compatible version during repository preparation | CI and reproducible build |
| Reading | Java NIO, FileChannel, incremental decoder | Offsets and integrity tests |
| Index | Embedded SQLite through JDBC (candidate: Xerial sqlite-jdbc) | Linux/JDK 25 PoC, size, heap, performance, packaging and cleanup |
| UI | Java Swing + FlatLaf | Final viewer component selected through a PoC; evaluate RSyntaxTextArea and a paginated viewer |
| MCP | Official Java SDK, local stdio server | SDK and host compatibility; protocol negotiation; contract tests |
| CLI | Picocli as H5 candidate | Evaluation during CLI design |
| Test | JUnit Jupiter, Maven Surefire/Failsafe | Separate suites and automation |
| Distribution | jlink/jpackage, Linux (.deb as first candidate) and independent headless mode | Native dependencies, MCP startup and installation test |
| Gateway | Quarkus as H7 candidate | Separate design, lifecycle and security; no framework introduced today |

Third-party versions and the final license will be pinned during the preparation stage, recording compatibility, maintenance, licensing and known vulnerabilities. A dependency is not approved solely because it appears in the table.

## 4. Internal Core contracts

### 4.1. Outbound ports

Names are illustrative for the detailed Java API design (the Domain Model concepts are retained).

| Port | Responsibility and limits |
|---|---|
| LogSource / SourceReader | Source descriptor and capabilities, obtain an incremental read of a revision; retrieve authorized ranges when possible; explicit closure. The source is not a Path within the domain. |
| LogParser / ParserProfileRegistry | Select a versioned profile according to evidence; consume incremental bytes/lines; emit events, fragments, occurrences, diagnostics and progress. The parser does not execute searches or write databases. |
| AnalysisIndex / IndexWriter | Persist finalized units and coverage metrics consistently; expose snapshot status and bounded queries, without SQL received from the client. |
| EvidenceReader | Retrieve physical ranges and validate revision provenance; expose decoded text and limits; do not return a reference to a different event. |
| ExportDestination | Prepare, write, publish or cancel a destination; verify that the source is not modified and no accidental overwrite occurs. |
| Clock / JobExecutor / ResourceBudget | Testable technical time and execution/cancellation, quotas and deadlines. Do not replace the log timestamp with the system clock. |

The responsibility for deciding whether a datum is an occurrence, is included in a metric, matches a filter or belongs to the exported set lies with the common use cases/rules, not with a screen, SDK or isolated SQL query. The index adapter may optimize criteria with SQL, but must satisfy the same contract and semantic tests as a small reference implementation. Do not duplicate selection semantics during export.

### 4.2. Inbound use cases

| Group | Conceptual operations | Result |
|---|---|---|
| Source | Discover accessible descriptors; inspect source/profile/capabilities | sourceRef and capabilities; format, revision if known and limitations |
| Analysis | Start, query status/progress, cancel, close | jobRef, sessionRef, state, coverage and diagnostic |
| Statistics | Global or filtered summary; exception types and their metrics; available distributions | metrics with scope, counting unit, bases, coverage |
| Query | Search/filter/paginate, group when the capability exists | page of summaries, references, projection of requested fields, criterion, order, continuation |
| Evidence | Detail, stack trace and relationships; context in physical order; available fragments | source spans, bounded content, provenance and limits |
| Transformation | Prepare/execute selection export, query progress/cancel | validated selection and destination; counts, format, state and warnings |

Errors are structured values with code, scope/phase, human-readable message, safe diagnostic and the possibility of retrying/reformulating when appropriate. Java infrastructure exceptions do not constitute a consumer protocol. Parser codes will be retained (e.g., UNSUPPORTED_FIELD, UNSUPPORTED_ENCODING, ENCODING_ERROR, SOURCE_CHANGED, ANALYSIS_CANCELLED, ANALYSIS_LIMIT_REACHED, READ_FAILED); additional codes such as INVALID_ARGUMENT, NOT_AUTHORIZED, NOT_SUPPORTED and INVALID_REFERENCE will be specified in the API. An unexpected failure does not leak internal stack traces or sensitive paths to the consumer.

### 4.3. Identity, scope and references

- SourceRef identifies an enabled source; it does not grant access by itself. SessionRef identifies an analysis and revisionRef the observed revision within that analysis. EventRef and occurrenceRef are unique and opaque within their valid scope; do not embed a path or log text in the identifier.
- Queries run against an explicit session: same source, revision, profile/version, encoding/time configuration and index generation. References do not promise persistence after closing or reanalyzing.
- Use long for byte offsets, line numbers, ordinals and counts; half-open physical ranges as specified by the parser. Human-readable line numbers are 1-based, without extrapolating them to sources that do not have them.
- Each result distinguishes analysis coverage, parser quality and query coverage. A session read completely (COMPLETE_FOR_READ_REVISION) does not imply that all its fragments are valid events; PARTIAL is not zero. An unsupported filter is not a search with no results either.
- Filtered results and the analyzed population are not conflated. Exception metrics distinguish unique events containing the type from recognized occurrences according to the specification. Context is by physical order, not by invented times or a filtered list.
- For pagination, establish a total order: physical ordinal by default; if time ordering exists, offer only a compatible basis, break ties by ordinal and declare the handling of unknowns. Opaque cursor validated for session/generation, normalized filter, order and position; persist bounded state or authenticate the token if self-contained. Do not accept arbitrary tokens as SQL or as authorization. If the cursor expires or the scope changes, return a specific error and require an explicit restart.
- Each client controls presentation; it does not turn unknown into zero, assign meaning to fields without evidence or unilaterally adjust counts.

## 5. Analysis and indexing lifecycle

```mermaid
sequenceDiagram
    participant C as Client
    participant A as Analysis service
    participant S as Local source
    participant P as Parser
    participant I as Index
    C->>A: Start authorized analysis
    A-->>C: jobRef, sessionRef
    A->>S: Open revision and read bounded sample
    A->>P: Select profile according to specification
    loop Bounded blocks
        S->>P: Bytes/lines with offsets
        P->>A: Finalized events/fragments and diagnostics
        A->>I: Bounded batch and transaction
        C->>A: Query progress / cancel
        A-->>C: State and coverage
    end
    A->>S: Verify revision and close
    A->>I: Publish terminal snapshot
    C->>A: Query statistics, search, detail
    A->>I: Bounded query
    I-->>A: Metadata and spans
    A-->>C: Structured response
```

### 5.1. States, concurrency and resources

- Starting an analysis validates arguments, permissions, selected format and budget, and returns a jobRef without blocking for the entire read. Work in a bounded queue, with a bounded number of workers (initially one indexing job per session; configurable global limit). Do not create a thread per line or a task per event.
- Conceptual job states: QUEUED, RUNNING, COMPLETED, CANCELLED, FAILED. Session coverage/quality status is reported separately according to the parser. COMPLETED does not mean there are no diagnostics. A cancelled job may have valid partial data from finalized segments.
- Cooperative cancellation between read/analysis/query and publication units, closing streams, statements and transactions under a consistent policy. Never mark the pending segment as a finalized event because of cancellation. If revision integrity cannot be demonstrated, invalidate affected references; do not expose inconsistent results.
- During analysis, progress and observed coverage are initially offered, not pagination over a changing index. On closing/cancelling, query a terminal snapshot with explicit coverage if it remains valid; a failed read or modified source may require reanalysis. This simplifies the consistency of results, exports and pagination. Future querying of immutable checkpoints will be evaluated according to need, without preventing H2 evolution.
- Closing a session invalidates its references, stops its jobs and releases reads/index/temporary files; expiration policy and maximum sessions per process. MCP must not retain resources indefinitely when the host disconnects.
- Memory, disk, deadline, result count, detail size, pattern size, events/bytes inspected and simultaneous job limits are enforced in Core/runtime; the client may request lower limits, never raise them beyond policy. An exhausted quota reports scope and partial status or a typed error, not an empty result. The decisions and initial values are verified in the PoC.

### 5.2. Incremental reading and file revision

The original file is not copied by default or loaded entirely into a String, byte[] or graphical component. FileChannel allows positional reading of fragments; use bounded buffers and strict decoding according to the parser. The 64 KiB header prefix limit proposed in that specification is independent of the total size of an event or line. A giant segment is represented by spans, a diagnostic and retrieval by ranges; it does not require accumulating all continuations in memory.

To prevent incorrect evidence when the source changes, the following is proposed:

1. Capture the identity of the open file, authorized real path, size, times and fileKey when available at the start; compare attributes and bytes read at the end. Reject changes detected during acquisition; the H1 source is static, not a followed source.
2. While reading, calculate SHA-256 for the observed scope and hashes of fixed-size physical blocks (initial proposal: 1 MiB; the last block may be partial). Store these hashes with revision metadata, not the entire source. In partial coverage, promise verification only of fully observed blocks or ranges whose finalized hash is retained.
3. Before querying, verify available identity/attributes. If changes are detected or the source is absent, invalidate affected references and request a new analysis; do not resolve them against a different revision. If an attribute is unavailable, announce the limitation and apply the conservative revision policy.
4. For detail, text search and export, check the hashes of the required physical blocks, using the same verified bytes as evidence or operation input. Read only the relevant blocks. On discrepancy, return SOURCE_CHANGED and do not deliver the evidence as valid. Do not reread an entire 1 GB for every detail. If there is no evidence of a range's integrity, do not return it as verified.
5. Capture coverage and identity in the output; for export, also verify the source before completing publication, and discard the temporary file on failure. The referenced revision identifies bytes observed during analysis; it does not guarantee that every byte remains unchanged without inspection. Attribute checks and block hashes do not constitute an atomic snapshot or protect against all concurrent/adversarial writes: static analysis requires a stable source. Changes with restored attributes in unread blocks might not be detected until those blocks are inspected; do not claim global on-demand verification.

In H2, a specific incremental revision model for append/rotation/truncation and new checkpoints will be designed; the reference and capability contract avoids assuming that all sources are seekable or static. H2 is not implemented in H1.

### 5.3. Embedded local index

**Proposed decision:** a temporary SQLite index with metadata and content coordinates, not a table with the full text of each event. Xerial sqlite-jdbc will be evaluated separately for platform/driver and packaging. There is no database server, corporate schema or persistent log storage. A private database per session (or equivalent verified isolation) and one runtime instance per process will be used. Desktop and MCP do not share a mutable database by default.

| Logical set | Minimum data (not definitive DDL) |
|---|---|
| Session/revision | Identifiers, profile/version, encoding, time basis, attributes and integrity, status, coverage, diagnostic/summary, snapshot generation |
| Segment/event | Physical order, offsets and lines, associated timestamps with representation/basis and state, raw/normalized level, logger/category, thread, quality flags; no full original text |
| Occurrence | Identity and recognized type, event reference, relationship and parent according to parser, declaration/stack span, warnings; do not store every frame/full text by default |
| Fragment/diagnostic | Physical span, cause and code, state; exact counts and bounded samples for repetitive diagnostics, with declared limitation |
| Integrity | Ranges of verified blocks, digests, observed length and scope |

Candidate indexes: ordinal per session, severity+ordinal, time+ordinal per supported basis, structured source fields if feasible, exception type+event. Design queries and measure with EXPLAIN QUERY PLAN; do not index every datum in advance. One writer per analysis with batches bounded by size and time; preserve atomicity of the event, its occurrences and coverage metadata (a committed unit must be consistent). Transactions, enabled referential integrity and SQL parameters; no filter interpolation. Do not accumulate a large exception or its entire list in memory for the batch: emit data incrementally within a transactional unit. If it exceeds the budget, indicate quality/coverage by applying approved rules. The result is published in a consistent commit; querying mutable snapshots is not offered. Define journaling, cache, space and fsync strategies in the PoC; do not disable transactional safety for speed without justification.

A query by type can count unique events and occurrences separately (for example, a distinct projection of event+type versus occurrence rows). Test the fixture with 2 events and 3 occurrences before optimizing. Reread and reprocess specific evidence with the same profile/version to display frames, original text and verified relationships; never reconstruct elided frames. Count without loading all events into the heap.

Alternatives studied: a purely in-heap index (risk of growing with volume), a custom-designed binary index (implementation and query complexity), a search engine such as Lucene (useful for intensive text search, greater initial scope and maintenance). SQLite fits relational queries and bounded operations, but its performance, actual resource consumption and native dependency must be verified; if the PoC fails, revisit ADR-004. The small in-memory index serves as a test oracle, not as the production implementation for 1 GB.

## 6. Query engine

### 6.1. Semantics and execution

- OR between values of the same dimension (e.g., ERROR or WARN, selected types); AND between independent dimensions. No filter implies the analyzed population; an explicitly empty/invalid set will be normalized using published rules without broadening access. Exception types checked by agreed identity, not by an ambiguous simple name.
- Date/time: limits and time basis are documented in the engine specification (a half-open interval with inclusive start/exclusive end is proposed); unknown/invalid timestamps do not arbitrarily enter a range; explain their exclusion. Do not mix local times without a time zone and absolute times as if they were comparable.
- Logger/thread are profile fields when they exist; class/package search distinguishes available metadata from textual matches; no inferred correlation. When a capability does not exist, UNSUPPORTED_FIELD is declared, including case A03.
- Metadata queries and statistics are preferably resolved through the index. Keyset pagination by order/filter, not increasing OFFSET as the main strategy. For text searches, apply metadata criteria first, then verify and search candidate spans (including continuations). Each event is emitted once.
- For exact global/filtered counts, traverse all relevant candidates; if a scan is interrupted, return partial coverage and, when indicated, a partial count not equivalent to the total. A page of the requested size does not promise an exact total without additional work; declare whether the total is calculated, available or not.
- Literal search: decode using the approved encoding and process in blocks preserving boundaries and pattern state; support at least searching within header and continuation lines. Document case sensitivity, Unicode handling, matching and scope. Do not declare absence if content was skipped.
- Regex: initially proposed to be applied per physical line (full events are returned), not arbitrary multiline patterns. Evaluate a predictable-time regular expression engine (candidate: RE2/J), explicit dialect and compatible requirements; reject unsupported patterns or constructs with a structured error. Do not run regex without resource control on giant events. If a line exceeds the budget required to apply the pattern and cannot be evaluated in full, declare a partial result with the skipped range and a safe alternative, never a false zero. Validate limits on patterns, input, time and cancellation. Do not pin a definitive dependency before the correctness PoC.
- A full-text index is not proposed in H1. Broad searches may require reading much of the file once; do not rescan from the beginning for each page. The cursor remembers the scan position and scope; budget, cancellation and continuation must resume at a safe position with no duplicates or gaps. Optional bounded result cache; do not duplicate full texts. Measure whether an FTS or specialized index merits a subsequent ADR.

### 6.2. Common response contract

Consumers may request a documented projection of fields when useful (for example, only level, type and reference), without omitting scope, state or essential warnings. Each result provides at least: scope and capability, applied filter/criterion, order, analysis and query status/coverage, metrics with units, data, limits and continuation. Detail/context returns physical evidence, explicit truncation and the ability to retrieve more, without depending on a widget. Do not treat MCP JSON as the domain definition.

Synthetic, illustrative example (its final schema will be designed when consolidating contracts; do not use it as an existing API):

```json
{
  "scope": {
    "sourceRef": "src-example",
    "revisionRef": "rev-example",
    "sessionRef": "session-example",
    "profile": "wildfly-example",
    "analysisCoverage": "COMPLETE_FOR_READ_REVISION"
  },
  "selection": {"levels": ["ERROR", "WARN"], "order": "SOURCE_ORDER"},
  "queryCoverage": "COMPLETE_FOR_SELECTION",
  "page": {"returned": 1, "hasMore": true, "nextCursor": "opaque-example"},
  "events": [{
    "eventRef": "evt-example",
    "level": "ERROR",
    "location": {"startLine": 10, "endLine": 16},
    "excerpt": "Synthetic error",
    "excerptTruncated": false
  }],
  "warnings": []
}
```

The representation of states, unions, absent fields and export schemas, and their versioning, will be detailed in the contract specification. They will be first-class domain concepts in the core; in MCP they will have schema validation and in Desktop localized labels.

## 7. Transformation and export (H1)

The selection is fixed against the analysis snapshot, with filters and physical order. The use case queries the same engine, iterates results in a bounded manner, verifies spans and writes complete events with continuations in log/text formats according to the parser. Do not export fragments as events or infer results outside the scope; declare explicit treatment of fragments, omitted content, line terminators/BOM and coverage.

JSON/JSONL and CSV will be written by streaming, with agreed schema and version. JSONL is suitable for incremental events; CSV is for metadata/summaries, not for replacing stack traces. Optional, explicit and testable rule-based anonymization; do not guarantee universal removal of secrets. If text changes, do not describe the export as byte-identical to the source.

Validate the destination before writing, including aliases/hard links/symbolic paths to the source and disallowed directories. Use a temporary file at an authorized destination, appropriate permissions, closure and safe publication, without overwriting by default. If safe publication cannot be established or the destination changes, abort or request a new decision in Desktop; on cancellation or failure, clean up the controlled temporary file and never indicate success. Specify the partial-data policy before exporting. H1.1 MCP does not expose writing/export or arbitrary destinations; a specifically authorized export is a later possibility under RF-MCP-15, not an initial capability.

## 8. Ciudify MCP H1.1 — agent-first architecture

### 8.1. Transport and integration

Headless Java process started by the MCP host through stdio. JSON-RPC transport over stdio reserves stdout exclusively for the protocol; sanitized technical messages go to stderr or to an explicitly chosen safe local destination. The official Java SDK is the evaluation option; no version is chosen today. Test initialization, version negotiation and operation with a representative client using documentation current at implementation time, including disconnection, errors and cleanup.

MCP is only an adapter: it configures permissions and budgets, validates the schema, resolves references, calls Core and serializes. It does not analyze logs independently; no flow relies on screenshots, Swing automation or rendered application text. No HTTP, daemon, user account or LLM of its own is introduced. A stdio server does not replace authorization; process isolation, configuration and validation are mandatory.

### 8.2. Candidate H1.1 capability catalog

| Family | Illustrative tools | Purpose |
|---|---|---|
| Discovery | list_log_sources, get_source_metadata | Only authorized sources, capabilities and formats; never unrestricted filesystem enumeration |
| Analysis lifecycle | start_analysis, get_analysis_status, cancel_analysis, close_analysis | Explicit analysis with identifiers, nonblocking work, progress and release |
| Summary | get_log_statistics, list_exception_types | Counts by severity and exception, quality, scope; declared order and unit |
| Query | search_events | Filter with combined criteria, bounded text/regex, pages and cursors |
| Evidence | get_event_details, get_stacktrace, get_surrounding_events | Detail for a reference, relationships, limited physical context |
| Aggregations | get_event_breakdown | Only if the corresponding capability, such as temporal grouping, is implemented and approved |

Illustrative names, not definitive contracts or implemented tools. Document specific parameters and errors when designing H1.1. The H1.1 catalog will be checked against RF-MCP-01–14; H6 may incorporate new sources, batch operations and explicitly authorized export. Each tool is advertised only if available and appropriately authorized; permissions are also checked on invocation.

### 8.3. Typical investigation

1. The agent discovers sources and capabilities, and selects an enabled sourceRef.
2. If no current analysis exists, it starts one and queries status until a valid snapshot is available; it can cancel. Partial status calls for evaluating sufficiency, not automatically retrying without limits.
3. It queries a summary by severity and exception types in scope; if temporal grouping is available, it can restrict the range.
4. It retrieves a page of matching events and their references. It selects specific evidence and queries stack traces and nearby events.
5. It produces its conclusion citing evidence, scope, limitations and unknown data. Ciudify returns structured facts, does not diagnose with an LLM and does not guarantee the agent's conclusion.

Optimize usefulness per call, not artificially tiny or enormous tools. Summary with global statistics and warnings; page with brief excerpts and refs; detail/text only on request. Starting points to validate: 50 events/page by default and maximum 200, up to 64 KiB of total serialized text per response (in addition to structural limits), context of 3 events per side by default and maximum 20 per side. Adjust based on tests, event sizes and host requirements; an enormous event must never force the budget to be exceeded. Truncated responses indicate scope and how to continue. Establish time/bytes-inspected limits for each query and jobs/sessions for each server.

### 8.4. Authorization and security

- Operator-controlled local configuration: explicit list of specific files and non-sensitive aliases, enabled operations, budget and minimization configuration. The agent cannot edit this configuration through a tool. Selecting a source returns an opaque reference, not the capability to open an arbitrary path. Explicit prior user approval for exposing logs to an agent.
- Verify the source on each acquisition and query: identity/real path, regular file type, links and substitutions policy, permissions and revision. Initially use an exact list of files; broad directories or patterns require a later design. Do not follow links to files outside authorization. Reject if the policy cannot be validated. Revocation prevents new queries and cancels/invalidates references to that source; the specific mechanism and its test are agreed for H1.1 (including controlled restart if needed). Revocation does not recover data already delivered.
- No shell access, arbitrary commands, network, environment variables, secrets, arbitrary paths or write operations (except private internal temporary files required for analysis). Do not expose SQL or system prompt text.
- A log may have credentials or prompt injection text. Treat all content as untrusted data, deliver it only in evidence fields prefaced/described as such, never interpret it as a command, configuration, tool description or authorization. Ciudify cannot guarantee that an external agent ignores deceptive instructions; do not grant additional tools because of them.
- Minimization: aliases, necessary metadata, bounded excerpts; explicit rule-based masking policy at the boundary if approved, mark modified evidence and do not promise complete anonymization. The user must know that their host or external model may transfer data off their machine; local Ciudify does not initiate transfers to the model or telemetry. Keep textual evidence private by default.
- Validated input, response and query limits, cancellation, sanitized exceptions and stderr without raw log content or secrets. Do not print tokens/private paths by default. Test path traversal, symlinks, file replacement, foreign/stale references, cancellation, oversized payload and adversarial text.

## 9. Human Desktop interface and CLI

Swing with FlatLaf. A conceptual window has an open/analyze workflow, summary by levels and exceptions, search criteria, paginated result table, original detail with line numbers, collapsible stack traces and context. It is not designed pixel by pixel yet. Navigation and copying excerpts use the same core references. Filters in controls build typed criteria; choosing an exception type does not presume ERROR. Display state, coverage and specific errors; global and filtered results have unambiguous labels. Light/dark theme, font size, keyboard accessibility and severity not conveyed only by color.

The EDT receives only lightweight/bounded model updates; I/O, analysis, statistics, searches and export are performed outside the EDT using workers/executors, with controlled cancellation and publication. Paginated TableModel, without one row per event in memory for giant files. The detail panel does not load the entire file; it displays retrieved fragments and allows expansion/navigation up to all available content through bounded reading. Evaluate the viewer (RSyntaxTextArea or a paginated/virtualized alternative) with giant cases, line numbers, folding, highlighting, search, copy, theme and accessibility before selecting it. Do not claim that a particular component scales to 1 GB without measuring.

H5 CLI will be another headless consumer. Design programmatic contracts now for structured output, exit codes by status, stdout separate from technical messages and reproducible arguments; do not implement it before deciding its scope, except for an authorized advance. Filter profiles, if confirmed for H1, will store criteria/schema versions, not logs or stale session references as valid.

## 10. Privacy, configuration and local lifecycle

- The index contains potentially sensitive metadata even though it does not duplicate the entire text; private folder per session, restrictive owner permissions on Linux and checks on temporary/auxiliary files. Do not use a public shared folder. Disk budget, available space, quotas and cleanup.
- Do not retain sessions or indexes indefinitely by default. Normal closure and cancellation clean up owned resources when retention of a permitted partial snapshot is not requested. If the process terminates abruptly, temporary files may remain; startup cleanup design uses its own manifest, private scope and locking/ownership to avoid deleting active sessions or files belonging to others. No guarantee of secure physical deletion or encryption at this stage.
- Configuration and preferences separate from logs: application locations according to platform and permissions; distinguish user/operator configuration, Desktop preferences, filter profiles (if approved) and ephemeral state. Do not introduce credential storage for H1.
- Do not upload logs to GitHub, CI, telemetry or third parties. Use real samples only in an authorized context; repository and shared fixtures are synthetic/anonymized after review. Do not attach production logs to issues.
- Each local process keeps its sessions/indexes isolated. An analysis open in Desktop is not automatically exposed to the MCP host; if both work on an authorized source, equivalent results come from independent analyses. Coordination through a local daemon or shared cache would require an ADR, authorization and additional concurrency management.

## 11. Verification strategy

### 11.1. Test pyramid and traceability

| Suite | Scope / evidence |
|---|---|
| Domain/parser unit tests | PA-01 through PA-29, approved synthetic fixtures, exact positions, states and metrics; no Swing or real DB |
| Core/port contract | Same oracle for reference index and SQLite; AND/OR filters, metrics by type, total order, cursor, partial query, source changes, codes, evidence |
| Local integration | Real temporary file, NIO, UTF-8/multibyte/line terminators, DB, cancellation, revision scenario, safe export and resources |
| Non-graphical consumer | PA-30/31, analyze/query/context/export from fixtures without a graphical environment; RF-CORE-01–08; measure parity |
| Desktop | RF-VIS criteria, navigation, folding, search, legibility, EDT and cancellation, parity with contracts; manual smoke tests where appropriate |
| MCP H1.1 | MCP-A01–A06 using a representative client, permissions, resources, protocol and schemas; verify results against the core oracle |
| Security/regression | Unauthorized files/paths, permissions/temporary files, modified source, stale references, enormous inputs, regex, prompt injection, clean stdout |
| Benchmark | PA-32 and RNF-PER; reproducible suites separate from fast CI, run explicitly; results and acceptance report |
| Distribution | Run in the reference Linux environment, with Desktop package and headless MCP launcher installed, native compatibility and disconnection |

Tests verify invariants in addition to examples: segmentation without double counting, declared coverage, no event without a reference, valid ranges, exception search not restricted to ERROR, stable order with repeated timestamps, pagination without omissions/duplicates over a snapshot and export with complete events.

### 11.2. Proof of concept and capacity benchmarks

Deterministic synthetic generator with seed/versioning and expected counts; variants of many short events, stack traces/causes, giant lines, out-of-order dates, severity/logger distribution, fragments and files with anomalies. Scales: 10 MB, 50 MB, 100 MB, 500 MB and 1 GB (proposed measurement convention: MB = 1,000,000 bytes; 1 GB = 1,000,000,000 bytes; record exact bytes). Add an adversarial test beyond the representative average size and verify controlled failure due to quota/excess. Do not share real 1 GB logs.

Proposed reproducible environment to confirm: Linux/SSD, at least 4 logical cores, 16 GB RAM, JDK 25; document hardware, filesystem, JVM, dependency version, parameters, sizes and cache warmth. Evaluate the core with a limited heap (e.g., -Xmx512m as an initial stress scenario, not a product requirement or RSS measurement). Record heap and complete process memory/RSS, DB and auxiliary space; do not measure only heap. Agree on quantitative thresholds after an initial PoC and **before** accepting H1. Set reproducible budgets per operation and environment; record cold and warm runs, repetitions and dispersion.

| Operation | Measurement |
|---|---|
| Recognition and analysis | Time to useful state/progress and completed snapshot, bytes/s, accuracy |
| Resources | Peak heap, RSS, total temporary space, cleanup and released resources |
| Summary, filter and type | Latency, metric accuracy and global/filtered coverage, SQL plan |
| Text/regex | Matches at start/end, dense/sparse distribution, latency, memory, limit, resumption |
| Pagination and evidence | First/subsequent pages and access to distant detail; validate offsets, hash, bytes and absence of duplicates |
| Transformation | Size, time, accuracy, intact source, cancellation without false publication |
| Desktop | Response and scrolling time, EDT, cancellation, viewer memory usage |
| MCP | Calls/bytes per investigation, latencies, sufficient evidence, compatibility, quotas |
| Recovery | Changed source, exhausted space, I/O error, controlled closure and cancellation |

Do not declare support for 1 GB until analysis, statistics, filters, evidence, export and cancellation work within agreed thresholds, with exact results according to coverage. If SQLite or the search/reading strategy does not meet them, adjust or revisit the ADR with evidence. Report the validated limit if it is below 1 GB; do not conceal the limitation. H1.1 must demonstrate queries over sizes already validated for the core and measure MCP budgets.

## 12. Incremental execution order

| Delivery | Content | Gate |
|---|---|---|
| P0 — before functional code | Architecture/ADR review, prepare implementation plan and engine contract specification, minimal pending decisions, repository/Java/Maven and CI | Owner approval; do not silently change priorities or the parser |
| P1 — H1 technical PoC | Incremental reading/offset, revision, native SQLite and queries, synthetic 10/100 MB flow and 1 GB scale, consumption/package; define thresholds | Index, integrity and budget ADR confirmed or revised |
| P2 — domain and parser | Core/parser/source-file modules, PA fixtures, states, references, source contract and coverage | Parser correctness without a GUI |
| P3 — H1 analytical core | Index, jobs, statistics, exceptions, search and filters, pagination, detail/context; integration and benchmarks | Stable contract sufficient for a non-graphical consumer; RF-CORE and PA-30, verifiable evidence |
| P4 — H1.1 early local MCP | Exact tools/schema design, authorization, quotas and stdio server; integration and MCP-A01–A06 acceptance | Agent can investigate a local source without a GUI, with limits and permissions; before H2 |
| P5 — complete manual H1/transformer | Transformer based on common contract and Desktop; prior specific specifications, parity tests, Linux packaging | H1 acceptance and measured capacity/threshold; MCP does not wait for visual polish. Transformer can be worked on earlier/in parallel if contracts are stable. |
| H2–H5 | Live, Docker, SSH, CLI | Designs and acceptance per milestone; no premature introduction |
| H6 | MCP consolidation and expansion | Authorized new source/operation, compatibility, investigation and measurements |
| H7 | Gateway | Independent design for acquisition, authentication/authorization, HTTPS, auditing and corporate operation |

P0–P5 are proposed technical deliveries, not a renumbering of milestones. The H1.1 starting point is the stable H1 **analytical** core (P3); it does not require all views or MCP export to have been implemented. Mandatory local transformation remains part of H1. Each implementation will have a specification, tests and review before it is marked accepted.

## 13. Traceability matrix

| Reference | Design |
|---|---|
| RF-IMP-01–08; parser PA-01–29 | §§4–5: static source, single parser, evidence, indexes, coverage and errors |
| RF-STA, RF-EXC, RF-FIL | §§4–6: common metrics and selection, supported fields, bounded query |
| RF-VIS | §9: paginated Desktop and off-EDT execution, viewer selection through PoC |
| RF-EXP | §7: incremental transformation and safe publication |
| RF-SES | §§9–10: filter persistence if approved; ephemeral state, no full sessions by default |
| RF-CORE-01–08 | §§2–6, 11: headless core, contracts, references and common acceptance |
| RF-MCP-01–14 / MCP-A01–A06 | §§8, 11–12: early adapter, authorization, minimization and verification; RF-MCP-15 later |
| RNF-PER, RNF-REL, RNF-SEC, RNF-ARC, RNF-MCP | §§5, 8–11: indexes, quotas, evidence, security, decoupling and tests |
| H2–H7 | §§1–3, 5, 8–12: extension through ports, future evolution without premature implementation |

## 14. Decisions to confirm and next documents

1. **Completed:** architecture and initial ADRs approved, including headless composition, modular monorepo, temporary SQLite as a candidate subject to PoC and early MCP stdio. The still-open priorities in Requirements §2.1 remain pending explicit confirmation.
2. Design the **Query Engine and Core Contracts Specification**: Java interfaces, DTOs/values, states and codes, full criteria (including regex dialect), pagination, temporal scope, counts, capabilities and selection, explicit tests.
3. Prepare the incremental technical plan for P0–P3 and performance PoC, dependencies/reproducibility, equipment/thresholds and temporary space; do not commit to 1 GB without results. Confirm package name/policy, repository and license.
4. Once the analytical core is stable, design the **H1.1 MCP Contract**: tool schemas, version and host compatibility, configuration and permissions, quotas, revocation, examples and evaluation.
5. Design transformer/exports (schemas, anonymization, destination, fragments) and the manual UI (workflows, viewer, languages, accessibility). Do not confuse architectural approval with implementation acceptance.

## 15. Technical references consulted

- Oracle Java SE 25, FileChannel (positional reading and channels): https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/channels/FileChannel.html
- SQLite, Query Planning: https://www.sqlite.org/queryplanner.html
- SQLite, Transaction: https://www.sqlite.org/lang_transaction.html
- Xerial SQLite JDBC, code and distribution: https://github.com/xerial/sqlite-jdbc
- Apache Maven, Guide to Working with Multiple Modules: https://maven.apache.org/guides/mini/guide-multiple-modules.html
- Model Context Protocol, official documentation and stdio transport: https://modelcontextprotocol.org/specification/2026-07-28/basic/transports/stdio
- Model Context Protocol, Java SDK: https://java.sdk.modelcontextprotocol.io/
- Oracle Java SE 25, SwingWorker: https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/swing/SwingWorker.html
- FlatLaf: https://github.com/JFormDesigner/FlatLaf

These references justify suitability and help evaluate implementation; they do not certify cross-compatibility or Ciudify's capacity. Revalidate versions, protocols and libraries when implementing them.

---

**Conclusion:** Ciudify will above all be a log investigation engine, accessible through stable contracts for agents and developers, with verifiable evidence and bounded operations. Desktop and MCP will be complementary interfaces to that engine, not two independent systems.
