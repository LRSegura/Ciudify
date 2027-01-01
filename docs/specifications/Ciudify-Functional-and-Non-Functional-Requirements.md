# Ciudify — Functional and Non-functional Requirements

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Document version | 0.3 |
| Date | December 31, 2026 |
| Status | Requirements approved; agent-first and H1.1 local MCP agreed; additional priorities and thresholds pending |
| Base document | `Ciudify-Vision-and-Scope.md`, version 0.5 (approved vision and scope) |
| Initial platform | Desktop application on Linux; Java/Jakarta EE and WildFly |
| Strategic approach | Agent-first: AI agents as primary users; Desktop as a manual client of the same core |

## 1. Purpose and conventions

This document converts the approved vision into observable and verifiable requirements. It establishes what Ciudify must do, what quality conditions it must meet and how each capability will be validated. It does not yet establish the definitive domain model, Maven structure, dependencies, screen design, parser algorithm or internal engine protocol.

The application does not need to incorporate an AI model: the core provides analysis capabilities and evidence; an MCP server allows an authorized external agent to use them. AI agents are the primary users. Implementation alternatives must favor clear contracts, verifiable evidence, structured/bounded results, composable calls and interpretable errors; Desktop maintains manual usability and consumes the same operations. The owner approved H1.1, an initial local MCP integration immediately after the stable H1 analytical core, and H6 for consolidation and expansion.

### Priority and acceptance conventions

- **M:** mandatory for completing the indicated milestone. Part of the approved requirements baseline; pending acceptance thresholds and details will be specified in their technical stages.
- **P:** proposed priority or extension, pending approval. Does not block the milestone until it becomes a mandatory requirement.
- **F:** future evolution to be evaluated; outside the seven milestones or without a committed date.
- **H1–H7:** Vision and Scope milestones. H1 is the local MVP; H1.1 is the early local MCP delivery after stabilizing core queries; H2–H7 expand the product. H1.1 has its own acceptance criteria and does not require H2–H7 to be completed.
- **RF:** identifiable functional requirement. **RNF:** identifiable non-functional requirement. IDs must be maintained in specification, planning, tests and scope changes.
- The described criteria are product acceptance conditions, not exhaustive test lists. Subsequent technical specifications will add edge cases, fixtures and thresholds.

## 2. Scope and priorities

| Milestone | Product or capability | Priority |
|---|---|---|
| H1 | Log Analyzer & Transformer — local file core and Desktop | MVP |
| H1.1 | Basic local MCP — agent investigations over enabled sources | Immediately after the stable H1 core, before H2 |
| H2 | Live Monitoring — local monitoring | Later |
| H3 | Docker Integration — file source and container output | Later |
| H4 | Remote Servers — SSH | Later |
| H5 | Ciudify CLI — execution without a GUI | Later; local functionality may be brought forward |
| H6 | Consolidation and expansion of Ciudify MCP Server | After H1.1 and new capabilities/sources |
| H7 | Ciudify Gateway — authorized corporate access | Later; specific security review |

### 2.1. Proposal for priorities still open in Vision and Scope

| Reference ID | Requirement | Recommendation |
|---|---|---|
| RF-STA-04 | Temporal statistics by hour and day | H1 |
| RF-EXC-04 | Top N exception types | H1 |
| RF-STA-05 | Top N messages | Later extension; evaluate grouping and normalization |
| RF-FIL-05 | Class and package search | H1, using metadata or explicit textual search |
| RF-FIL-06 | Search by requestId or another identifier | H1 if the agreed format provides the data |
| RF-SES-01 | Save and retrieve filters | H1 |
| RF-SES-02 | Save and restore complete sessions | Later extension |

These specific allocations remain recommendations pending explicit confirmation; the requirements document was approved in content. If a decision is made not to include any of them in H1, the core must not depend on their existence to operate; each client will advertise effectively available capabilities. In the supplied samples, thread UUIDs and the additional field of custom headers have unknown meaning; they will not be extracted as user or correlation identifiers. Their original text will continue to be preserved as part of the record.

## 3. Actors and cross-cutting business rules

| Actor | Primary interaction |
|---|---|
| Developer or support staff | Opens, analyzes, filters, queries and exports logs through Desktop or CLI. |
| Infrastructure operator | Authorizes sources, configures access and reviews Gateway auditing. |
| **MCP-compatible AI agent (primary user)** | Discovers capabilities, queries authorized sources, analyzes results and retrieves structured/bounded evidence. |
| Log source | File, container, SSH server or Gateway source; it does not execute Ciudify instructions outside its contract. |

### 3.1. Conceptual entities

The names in this table are business concepts, not definitive Java classes.

| Concept | Meaning |
|---|---|
| Event | Logical record with a header and potential continuation lines. A multiline exception does not constitute multiple events merely by occupying several lines. |
| Exception occurrence | Identifiable exception in an event, with cause or suppression relationships when evidence exists. Its counting policy will be agreed upon. |
| Source | Identifiable and authorized origin of records, with its capabilities and limitations. |
| Analysis session | Analysis and filter context; scope in which event references are valid. |
| Query | Criteria selecting events or calculating statistics; its semantics are common to clients. |
| Event reference | Identifier and location of an event within the source/session scope that enable evidence retrieval. Persistence after source changes is not assumed. |
| Partial result | Result whose analysis is in progress, whose source has not delivered all data or whose content has been limited; it is not equivalent to a complete result. |

Common rules:

1. Count logical events, not physical lines. Separate event statistics from exception occurrences.
2. Maintain provenance, source order and available original text. Do not invent missing fields: distinguish unknown, not applicable and unrecognized.
3. Preserve the distinction between complete, filtered, partial, truncated and unrecognized data; inform the user or consumer of each state.
4. Do not modify the file or source during a read operation. Transformation creates an independent output.
5. Apply permissions and limits per source and operation; do not rely on visual controls as authorization.
6. Do not interpret log content as executable instructions for the application or an agent.

## 4. Functional requirements — Milestone 1: Log Analyzer & Transformer

### 4.1. Import, recognition and parsing (RF-IMP)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-IMP-01 | M | Open an accessible local log file for static analysis. | A valid file is opened without modifying it; a nonexistent or unreadable file produces an understandable error. |
| RF-IMP-02 | M | Recognize and use agreed WildFly parsing profiles, including representative application logs. | The sample of each approved profile is recognized; unsupported formats are identified as such without misleading metrics. |
| RF-IMP-03 | M | Delimit multiline events using the format header and its continuations. | A stack trace or message spanning several lines is associated with the correct event, and continuations do not increase the count. |
| RF-IMP-04 | M | Extract available metadata: timestamp, severity, logger/category and thread, preserving content. | Known fixture values are verified; missing or invalid fields are reported as unknown, without inference. |
| RF-IMP-05 | M | Maintain source references and event location, including line numbers for local files. | Selecting a result enables retrieval of the event and location of the corresponding lines in the source. |
| RF-IMP-06 | M | Preserve and distinguish unrecognized fragments, orphan prefixes and incomplete events. | A sample starting in the middle of a stack trace is not silently transformed into valid events or lost without warning. |
| RF-IMP-07 | M | Visualize progress and cancel analysis in a controlled manner. | Cancellation does not block the interface, closes resources and indicates that a partial result is not definitive. |
| RF-IMP-08 | M | Handle read errors, a file modified during the operation and unsupported formats or encodings. | The system reports the limitation and does not present partial results as complete; when to restart and when to retain a partial analysis will be specified. |

The exact policy for profiles, encodings, equivalent levels (for example WARNING or SEVERE if samples contain them), header detection and temporal normalization will be determined using real anonymized samples and synthetic fixtures. H1 does not require support for every custom format or several simultaneous sources.

### 4.2. Statistics and analysis quality (RF-STA)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-STA-01 | M | Display total count and counts by TRACE, DEBUG, INFO, WARN, ERROR and FATAL, according to the approved profiles. | A fixture with known counts produces exactly the expected counts and distinguishes unrecognized content. |
| RF-STA-02 | M | Separate statistics for the analyzed set from the statistics for filtered results. | Applying a filter does not alter the original set; subset counts correspond to its events. |
| RF-STA-03 | M | Select one or more levels from the summary and access their corresponding events. | Selecting ERROR and WARN retrieves events at those levels without losing their continuations. |
| RF-STA-04 | P / H1 | Display temporal distribution by hour and day, with a declared temporal basis. | The distribution matches the fixture; unknown timestamps are counted separately and are not arbitrarily assigned to an interval. |
| RF-STA-05 | P / later | Obtain Top N frequent messages according to an explicit grouping policy. | Exact message counting can be distinguished from normalized grouping, if the latter is supported; the result declares its criterion and coverage. |

### 4.3. Exceptions and stack traces (RF-EXC)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-EXC-01 | M | Detect exceptions in events, including custom exceptions and qualified names when present. | Fixtures with standard and custom types are classified according to the approved policy without treating every ERROR event as an exception. |
| RF-EXC-02 | M | Group occurrences by exception class and display their counts. | The count matches expected cases, including events with more than one exception. |
| RF-EXC-03 | M | Preserve primary exception, cause and suppressed relationships, and navigate to individual occurrences. | Selecting an occurrence retrieves its event, location and relationships actually appearing in the stack trace. |
| RF-EXC-04 | P / H1 | Query a Top N of exception types ordered by frequency. | The number and order correspond to the same counting policy as RF-EXC-02; ties have a defined order. |
| RF-EXC-05 | M | Filter by exception type and distinguish exception statistics from severity statistics. | An event of any severity with a matching exception is retrieved if it satisfies the filters; ERROR events without an exception do not appear in an exception-only query. |

**Pending decision:** agree on the counting unit for primary exceptions, repeated causes, suppressed exceptions and multiple appearances. A definitive policy will not be assigned until the samples have been examined. The application may present more than one metric if their semantics are explicitly defined.

### 4.4. Search and filtering (RF-FIL)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-FIL-01 | M | Filter by one or more levels and exception types in combination. | Semantics are documented; for example, selected levels combined with OR and criteria from different dimensions with AND, unless a different semantics is approved. |
| RF-FIL-02 | M | Search text and regular expressions. | A match in a continuation line allows retrieval of the complete event; an invalid pattern is rejected without blocking the application. |
| RF-FIL-03 | M | Filter by date/time, logger and thread if metadata is available. | Matching events are retrieved with documented temporal bounds; missing fields are not replaced with invented values. |
| RF-FIL-04 | M | Select known, detected and custom exception types without an exhaustive closed list. | The user filters by a custom qualified name that is not preinstalled. |
| RF-FIL-05 | P / H1 | Search for class and package. | A structured filter is distinguished from textual search in a message or stack trace; a class not present in the data is not attributed. |
| RF-FIL-06 | P / H1 | Filter by correlation identifiers, such as requestId, if the profile exposes them. | Two events with the same identifier found in the source are retrieved; the filter reports when the field is unsupported. |
| RF-FIL-07 | M | Refine, combine and clear criteria without deleting original events. | After clearing filters, the original set and its statistics are restored. |
| RF-FIL-08 | M | Distinguish empty results, unsupported criteria, invalid queries and canceled/partial operations. | Each situation has a distinct state, for both people and programmatic consumers. |

### 4.5. Visualization and navigation (RF-VIS)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-VIS-01 | M | Present a summary view by level, exception explorer, result list and event detail. | The user can move from a summary to a result and then to its corresponding original content. |
| RF-VIS-02 | M | Display original text and line numbers, distinguishing events and levels; highlight matches. | Selection preserves location and text; severity information does not rely on color alone. |
| RF-VIS-03 | M | Navigate between events and occurrences; select, copy and search within content. | The user navigates to successive occurrences and copies a fragment without altering the source. |
| RF-VIS-04 | M | Fold/expand stack traces or multiline blocks while maintaining access to complete content. | Expanding an event displays all available lines; folding does not alter statistics or export. |
| RF-VIS-05 | M | Adjust font size and provide light and dark appearances. | Controls and viewer are readable in both themes and at adjusted font sizes. |
| RF-VIS-06 | M | Present processing state, errors, lack of results and statistics scope. | During analysis or filtering, progress, ready, partial and error states are distinguished, and the user knows which set is being displayed. |

The specific visual component will be decided through a proof of concept using large files, stack traces and navigation; no specific library is required.

### 4.6. Log Transformer and export (RF-EXP)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-EXP-01 | M | Create a copy of events satisfying applied filters in log/text format. | Exporting ERROR and FATAL produces their complete events with continuations, in original order; the source remains intact. |
| RF-EXP-02 | M | Use the same selection semantics as the query engine and declare the set to be exported. | Exported events correspond to declared filters and scope, not an independent line match. |
| RF-EXP-03 | M | Offer structured JSON/JSONL representations for events and CSV for metadata/summaries, according to the agreed schema. | A consumer can read results according to the schema; references and available fields are preserved; CSV does not replace the multiline log. |
| RF-EXP-04 | M | Allow optional anonymization through explicit rules. | A test anonymizes defined fields without claiming universal removal of sensitive data; it reports which rules were applied. Details will be agreed upon before the transformer. |
| RF-EXP-05 | M | Display destination, progress, errors and cancellation, avoiding accidental overwrites and unidentified incomplete output. | Cancellation or failure does not alter the source; a preexisting destination requires an explicit decision; an incomplete file is not presented as a successful export. |
| RF-EXP-06 | M | Report export limits and count/scope. | The summary indicates exported events, filters, exclusions or unrecognized content and applied transformations. |

### 4.7. Profiles and sessions (RF-SES)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-SES-01 | P / H1 | Save and retrieve reusable filter profiles locally. | After restarting the application, a profile is loaded and its valid criteria are applied; incompatibilities are explained. |
| RF-SES-02 | P / later | Save and restore an analysis session with a reference to source and criteria. | If the source changed or is inaccessible, the system warns and does not pretend that its old results remain valid. |
| RF-SES-03 | M if persistence is approved | Avoid automatically saving full copies of logs, secrets or credentials in profiles/sessions. | Persisted storage is inspected and verified to contain only the agreed and authorized information. |

### 4.8. Core prepared for programmatic consumers and agents (RF-CORE)

**Mandatory from H1.** Design and validate these core contracts first without Desktop, preparing local H1.1 immediately after the queries become stable. Desktop, CLI and MCP will consume the same operations. An alternative parser or engine for agents will not be developed.

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-CORE-01 | M | Expose at least import/analysis, statistics, search, filters, exceptions, event selection and transformation through core operations independent of Desktop. | Tests without Swing execute these operations and obtain the same results as Desktop on shared fixtures. |
| RF-CORE-02 | M | Represent structured results, including source/event references, available metadata, analysis state and provenance. | A test consumer can interpret the result without analyzing rendered text or knowing graphical components. |
| RF-CORE-03 | M | Allow queries with bounded results and continuation or navigation mechanisms where applicable. | Identifiable subsets are obtained over a large source; truncation, partial results and exhaustion are distinguished. |
| RF-CORE-04 | M | Retrieve event detail, stack trace and bounded preceding/following context from valid references. | After querying summaries and results, a test consumer retrieves evidence of an occurrence without reading all records; an invalid reference returns an understandable error. |
| RF-CORE-05 | M | Provide common filter/statistics semantics and declare query capability by format/source. | An unsupported operation is distinguished from zero results; counting and filtering match Desktop using the same data scope. |
| RF-CORE-06 | M | Identify scope and validity of references and results. | Modifying the source or closing a session does not allow obsolete references to silently resolve to different events. |
| RF-CORE-07 | M | Return programmatically distinguishable errors and states (invalid argument, lack of data, cancellation, unsupported operation, read error, limit). | A test consumer can decide to correct, continue or stop a query based on the returned state, without interpreting localized messages. |
| RF-CORE-08 | M | Maintain documented and testable query operations and formats. | Documentation and tests allow a non-graphical client to compose an example investigation; the definitive external API and its versioning will be defined with the architecture. |

## 5. Functional requirements — subsequent milestones

### 5.1. Milestone 2 — Live Monitoring (RF-LIVE)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-LIVE-01 | M | Select an active local file and follow new content incrementally. | New records appear without reloading the entire file, according to the agreed initial window and behavior. |
| RF-LIVE-02 | M | Update events, exceptions, statistics and filters without duplicating continuations. | An event receives new lines, and its updated content is not counted as another event. |
| RF-LIVE-03 | M | Allow auto-scroll and pause/resume visualization, distinguishing it from capture. | Pausing allows inspection of an event; upon resuming, history is retained/declared according to policy. |
| RF-LIVE-04 | M | Detect file rotation, truncation, deletion and recreation and follow according to policy. | Fixtures with source changes generate correct states without hiding possible losses or duplicating data within source guarantees. |
| RF-LIVE-05 | M | Report states, errors and interruptions and limit history/resources. | Extended capture can be stopped; retained scope and potentially unavailable records are indicated. |

### 5.2. Milestone 3 — Docker (RF-DOC)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-DOC-01 | M | Detect Docker availability, access and state; list accessible containers. | Docker unavailable, access denied, container not found and incompatible state are distinguished. |
| RF-DOC-02 | M | Configure and reuse a connection by container identifier/name and log path. | A selected file is opened or followed without manually entering the container. |
| RF-DOC-03 | M | Query and follow container standard output/error where possible. | Availability and semantics of both sources are declared; records are shown without confusing origin or recovery guarantees. |
| RF-DOC-04 | M | Detect WildFly log directories and files inside containers through bounded discovery, with a manual alternative. | Paths are identified in a test scenario, and a manual path is offered when detection is inconclusive. |
| RF-DOC-05 | M | Manage interruption, restart and recreation, with controlled reconnection. | When a container with the same name reappears, its instance is distinguished and potential loss is reported. |
| RF-DOC-06 | M | Reuse the core's analysis, filtering, query and visualization capabilities. | An equivalent Docker source obtains results consistent with a local file. |

Containers will not be administered, and privileges will not be automatically elevated. The Docker CLI or API approach will be decided in the design.

### 5.3. Milestone 4 — Remote Servers (SSH) (RF-SSH)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-SSH-01 | M | Configure and reuse connection profiles in authorized environments, with authentication and identity verification. | A valid connection works; an unexpected host key or invalid credentials cause rejection or an authorized secure process. |
| RF-SSH-02 | M | Explore, open and follow remote files accessible according to permissions. | The user queries an authorized path and receives an authorization error when applicable. |
| RF-SSH-03 | M | Reuse the engine for analysis, filtering, statistics, visualization and queries. | Compatible operations produce equivalent results on local and remote samples. |
| RF-SSH-04 | M | Handle disconnections, rotation, limited recovery and connection closure. | Interruption, state and possible data absence are identified; stopping an operation releases resources. |

Reading through a supported WildFly interface is an alternative to evaluate, not an SSH delivery requirement. A general-purpose remote shell is not provided.

### 5.4. Milestone 5 — Ciudify CLI (RF-CLI)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-CLI-01 | M | Execute local analysis, statistics, exception, filtering and transformation operations without a graphical environment. | Core results are reproduced with the same criteria in a Linux environment without a GUI. |
| RF-CLI-02 | M | Offer readable and structured output for scripts (e.g. JSON/JSONL, according to the schema). | A script distinguishes valid data, diagnostics and exit status without analyzing decorative text. |
| RF-CLI-03 | M | Provide documented arguments, help, validation, cancellation and exit codes. | An unknown argument, invalid filter or inaccessible source produces a distinguishable error and a defined code. |
| RF-CLI-04 | M | Incorporate local monitoring and, according to availability and permissions, Docker/SSH/Gateway sources. | The CLI declares supported operations/sources and does not open unauthorized sources or promise functions not yet implemented. |

Basic local operations may be brought forward once the core contract is stable. CLI syntax and library will be agreed later.

### 5.5. H1.1 and Milestone 6 — Ciudify MCP Server (RF-MCP)

**Main product priority:** offer diagnostic capabilities designed for agents, not merely a tool that delivers large blocks of text. The server does not decide on behalf of the agent or execute arbitrary commands. The initial delivery (H1.1) will expose read-only queries over previously enabled local sources and will be implemented once the core analytical operations are stable; it does not require completion of Desktop or H2–H5. H6 will consolidate, expand and test additional authorized capabilities and sources. Gateway will be incorporated only when H7 exists and its specific authorization is granted.

**H1.1 criteria:** RF-MCP-01 through RF-MCP-14 are mandatory for the basic local scope, with RF-MCP-04, 05 and 08 limited to the query capabilities actually available in H1. This includes discovery, statistics, search, detail, stacks, context, pagination, provenance, errors and protection from the first delivery. In H6, these requirements will be reevaluated and extended for new sources, capacity/compatibility, advanced operations and integration tests; RF-MCP-15 remains a proposal. Features marked P are not required to be implemented before their approval.

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-MCP-01 | M | Integrate an optional MCP server, independent of Swing and the AI provider, that consumes core capabilities. | A compatible client queries a fixture without a desktop or embedded AI model; local analysis continues to work with MCP disabled. |
| RF-MCP-02 | M | Allow discovery of tools with documented descriptions, inputs, result schemas, capabilities and restrictions; advertise only available functionality. | A client discovers operations and distinguishes a supported query from an unavailable one without inspecting the UI. |
| RF-MCP-03 | M | List only enabled sources and query metadata regarding coverage, format, state, permissions and relevant capabilities. | The list excludes unauthorized sources and sources without metadata are described without inventing it. |
| RF-MCP-04 | M | Query statistics, distributions and frequencies supported by the core, with explicit filters and data scope. | An agent scopes an investigation with counts consistent with the engine, distinguishes exact/partial and knows the calculation basis. |
| RF-MCP-05 | M | Search events by combined filters: severity, exception, dates, logger/thread, text/regex and additional fields only when available. | Over the same fixture, the MCP query returns the expected core selection; unsupported is not confused with empty. |
| RF-MCP-06 | M | Obtain event details, stack trace and exception relationships from references. | The agent retrieves verifiable evidence and location without first transferring the complete file. |
| RF-MCP-07 | M | Retrieve nearby events by reference with defined limits, preserving scope and source order. | From an occurrence, bounded preceding/following context is obtained without accessing another unauthorized source. |
| RF-MCP-08 | M | Facilitate successive searches, selection of relevant fields and queries by groups/intervals according to core capabilities. | An agent obtains a summary, refines filters and requests details in several calls; unnecessary repetition of irrelevant data is avoided. |
| RF-MCP-09 | M | Implement pagination, stable ordering within a defined scope, count/byte limits, ranges and responses declaring truncation or continuation. | A large query returns a bounded result with status/continuation; information is not silently truncated and page traceability is not lost. |
| RF-MCP-10 | M | Indicate provenance, references and result validity; handle source changes or session invalidation. | The agent does not receive an obsolete reference as if it resolved to a different current event. |
| RF-MCP-11 | M | Return structured, actionable errors: invalid arguments, unauthorized, unsupported operation, limit, source unavailable and incomplete result. | A test client distinguishes states and can reformulate the query or stop; secrets are not exposed in errors. |
| RF-MCP-12 | M | Restrict sources and operations through explicit authorization; allow revocation of exposure, with minimization/anonymization controls according to policy. | A query using an unauthorized source identifier, attempting to open arbitrary paths or exceed permissions is rejected; revocation prevents new queries. |
| RF-MCP-13 | M | Treat all logs as untrusted data; keep them separate from tool descriptions/instructions. | An input containing instructions or text intended for an agent is returned only as evidence when appropriate, without the server executing it or elevating permissions. |
| RF-MCP-14 | M | Document reproducible agent usage examples and their limits. | A guide exists for discovering tools, investigating an exception, retrieving context, handling errors and understanding permissions and volume. |
| RF-MCP-15 | P / H6 or extension | Evaluate grouped/batch queries and specifically authorized filtered export, if they improve investigations or reuse. | The test demonstrates usefulness compared with individual queries and respects the same budgets, provenance, permissions and authorized destination; it does not enable arbitrary writing. |

#### 5.5.1. Indicative MCP capability catalog

The following names are illustrative; their final contract will be agreed upon in the adapter design. Operations must correspond to capabilities actually implemented in the core.

| Candidate tool | What it allows querying |
|---|---|
| `list_log_sources` | List authorized sources and capabilities. |
| `get_source_metadata` | Format, period, coverage, state and limitations. |
| `get_log_statistics` | Global or severity-filtered summary. |
| `list_exception_types` | Identified exceptions and frequencies with a declared policy. |
| `get_event_breakdown` | Available groupings and distributions (e.g. temporal or by logger). |
| `search_events` | Search events using combined filters and bounded results. |
| `get_event_details` | Obtain selected event, metadata and provenance. |
| `get_stacktrace` | Obtain stack trace and recognized relationships. |
| `get_surrounding_events` | Query bounded context around an event. |

MCP transport, SDK, definitive names, compatibility with particular clients, page sizes, JSON schema and protocol versions are not yet fixed. They will be evaluated against current official documentation and representative clients when designing H1.1; H6 will review and expand the contract while preserving compatibility according to its versioning policy.

#### 5.5.2. Agent-oriented acceptance investigations

The following scenarios are usefulness evaluation requirements for H1.1 on local sources (limited to approved H1 capabilities) and will be repeated in H6 for new capabilities/sources. Expected results will first be defined using fixtures; they will be reproduced through the core and a test MCP client, and Desktop where applicable. An evaluation with an authorized real agent may be added, without turning the model-generated conclusion into system truth.

| Case | Investigation | Expected evidence |
|---|---|---|
| MCP-A01 | “Are there errors, and which exceptions are most frequent in the period?” | Summaries, temporal coverage, agreed types and counts; distinguish unrecognized logs and missing data. |
| MCP-A02 | “Investigate this NullPointerException and its context.” | Filter by type/severity, select occurrence, retrieve stack trace, relationships, source, location and nearby context without the entire file. |
| MCP-A03 | “Find other events related to the same request.” | If the source has a correlation identifier, retrieve them while preserving references; otherwise report that it is unavailable and offer supported filters. |
| MCP-A04 | Analyze a large source with many matches. | Obtain bounded results, paginate without duplicates within stable scope, know truncation state and retrieve targeted details. Measure calls, bytes, latency and completeness. |
| MCP-A05 | Handle obsolete reference, invalid argument, unsupported format or interrupted source. | Distinguish states, allow correction/requery without claiming a nonexistent complete result. |
| MCP-A06 | Attempt to query a source outside authorization, exceed limits or process a log with misleading instructions. | Controlled rejection without leaks; the log is treated as evidence, never execution instructions. |

MCP value will be measured by the relationship between the question, recovered evidence, necessary operations, fidelity and transferred volume. A universal percentage of token savings or success rate of external agents will not be established in advance.

### 5.6. Milestone 7 — Ciudify Gateway (RF-GW)

| ID | Prio. | Requirement | Acceptance criterion |
|---|---|---|---|
| RF-GW-01 | M | Administer a closed catalog of authorized sources/operations by application, environment and server. | Infrastructure configures specific sources; clients cannot request arbitrary hosts, paths or commands. |
| RF-GW-02 | M | Authenticate users and verify individual authorization for each operation, including query, monitoring, export and statistics. | Positive and negative cases by user, role, environment and source are validated on the server, not only in the UI. |
| RF-GW-03 | M | Query data on demand through approved sources (Pull model), without delivering server SSH credentials to clients. | An authorized user obtains results on a permitted source and does not receive credentials or administrative access. |
| RF-GW-04 | M | Expose analysis capabilities and results according to permissions, including detail, filters and, when authorized, export/monitoring. | Results match the core for the same scope; a restricted operation does not reveal data or statistics. |
| RF-GW-05 | M | Record relevant audit information, revoke permissions and control connections, quotas and timeouts. | Operations are audited according to policy; revocation blocks new queries and manages sessions/streams according to the approved policy. |
| RF-GW-06 | M | Report network/source failures, potential loss, partial state and limits. | The client knows the actual state without attributing unguaranteed continuity or recovery. |
| RF-GW-07 | M | Allow Desktop and CLI clients; enable MCP access exclusively with specific infrastructure authorization and taking identity delegation into account. | Permitted clients receive only authorized information; an agent does not escalate permissions by using MCP. |

The Push model and integration with existing centralized platforms will be evaluated in later stages or as alternatives to Gateway development. A collector, distributed log store or observability database is not required for the MVP.

## 6. Non-functional requirements (RNF)

| ID | Category / milestone | Prio. | Requirement and verification criterion |
|---|---|---|---|
| RNF-PER-01 | Performance / H1 | M | Process large files with incremental reading and agreed indexes/strategies; do not unnecessarily load the entire file into memory. The owner's usual files are under 100 MB; design and evaluate the feasibility of local analysis of files up to 1 GB as a desired objective. Measure time, peak memory, capacity and temporary space use with reproducible benchmarks. Support for 1 GB will be confirmed before declaring it achieved, with an approved reference environment and thresholds. |
| RNF-PER-02 | Responsiveness / H1 | M | Avoid blocking the EDT during analysis, filtering, export and I/O. Test navigation, cancellation and UI responsiveness while lengthy operations are running. |
| RNF-PER-03 | Queries / H1–H6, H1.1 | M | Queries and detail retrieval must be capable of being bounded; measure latency and memory for summaries, searches and pages, including MCP responses from H1.1. |
| RNF-PER-04 | Monitoring / H2–H4 | M | Maintain memory, history and update rate within documented limits during extended capture. Measure load and latency; report loss or discarding. |
| RNF-PER-05 | Gateway / H7 | M | Limit concurrency, quotas, query time and load on production sources; measure impact and controlled degradation before enabling production. |
| RNF-REL-01 | Accuracy / H1 | M | Counts and filters must be reproducible against fixtures with known results; distinguish events, lines and exceptions. |
| RNF-REL-02 | Integrity / H1–H7 | M | Maintain traceability to source and available text; avoid duplicates within source guarantees. Never claim unproven recovery or completeness. |
| RNF-REL-03 | Export / H1 | M | Preserve the source and publish safe output; test write failures, existing destination and cancellation without modifying the source. |
| RNF-USE-01 | Usability / H1 | M | Perform the open → summarize → filter → detail → export flow in an understandable manner; validate with the project owner using use cases. |
| RNF-USE-02 | Accessibility / H1 | M | Severity will not depend exclusively on color; readable text and controls in both themes with font adjustment; keyboard navigation for primary operations. |
| RNF-USE-03 | Internationalization / H1 | M | Separate UI text and localizable messages from logic; the first release languages will be decided when designing the interface. |
| RNF-SEC-01 | Privacy / H1–H7 | M | Local-first: local analysis without Internet connection or AI provider; do not transmit logs, paths or diagnostic data to third parties without authorization. Validate in a networkless environment and through integration review. |
| RNF-SEC-02 | Test data / H1–H7 | M | Use synthetic or anonymized and authorized fixtures; do not publish credentials, tokens, personal production data or confidential internal names. Review before versioning or sharing. |
| RNF-SEC-03 | Integrity and least privilege / H1–H7 | M | Read operations do not alter sources or execute instructions present in records. Validate permissions and avoid command execution through uncontrolled interpolation. |
| RNF-SEC-04 | Temporary data and export / H1–H7 | M | Protect temporary files and exports according to local policy, avoid unnecessary exposure and overwrites; anonymization rules declare limits. |
| RNF-SEC-05 | SSH / H4 | M | Verify host identity, use agreed authentication and protection of secrets, without credentials in logs/exports. Test rejections and error cases. |
| RNF-SEC-06 | MCP / H1.1, H6 | M | Effective authorization and data minimization; per-query response limits and exposure policies. Test disallowed paths/sources, excessive queries, revocation and untrusted content. |
| RNF-SEC-07 | Gateway / H7 | M | Encrypted transport, authentication, server-side authorization, auditing, credential protection, approved access control and retention. Positive/negative authorization tests and infrastructure/security review. |
| RNF-ARC-01 | Decoupling / H1 | M | Core independent of Swing and clients, MCP SDK, Docker/SSH or Gateway framework; test the engine without a graphical environment. |
| RNF-ARC-02 | Extensibility / H1–H7 | M | Separate acquisition, format, event model and query operation contracts; incorporate another format or source without duplicating analytical logic. Validate through design, tests and test adapters. |
| RNF-ARC-03 | Contracts / H1–H7 | M | Document semantics of results, filters, states, evidence and limits; version incompatible changes to external interfaces when they exist. Contract tests shared by clients. |
| RNF-MCP-01 | Agent-first / H1, H1.1, H6 | M | Prioritize agents when designing contracts; composable, non-graphical, deterministic operations over stable scope and with documented semantics. H1.1 will provide discovery, structured data, evidence, states and limits; validate MCP-A01–A06 according to capabilities. H6 consolidates and expands without degrading the manual experience. |
| RNF-MCP-02 | Context efficiency / H1.1, H6 | M | Facilitate progressive queries, summaries before details, bounded size and continuation; measure bytes, events and calls necessary per scenario compared with transferring the entire source, without guaranteeing a fixed token reduction. |
| RNF-MCP-03 | Consistency / H1.1, H6 | M | The same source state and filters produce results with the same meaning as the core and other clients; compare using fixtures. If the source changes, declare invalidation or partial scope. |
| RNF-MAN-01 | Maintainability / H1–H7 | M | Unit/contract, integration and manual tests according to risk; documentation and reproducible CI. Define coverage and quality gates in the testing strategy, not by an arbitrary number of tests. |
| RNF-DIS-01 | Distribution / H1 | M | Prepare native Linux installation and uninstallation, using tools and format to be approved in architecture (reference: jlink/jpackage and Linux package). Validate installation on a reference system. |
| RNF-DIS-02 | Distribution / H1.1, H5–H7 | M | CLI, MCP server and Gateway will be distributed without requiring Desktop when they do not need it; validate startup, configuration, shutdown and deployment according to their specifications. |

### 6.1. Pending thresholds and measurements

Before committing to performance figures, a reproducible corpus and reference equipment/environment will be defined. Approval of the requirements and implementation acceptance are different: the MVP will not be considered closed until the applicable thresholds are agreed upon and met.

The owner indicated that they usually work with files under 100 MB and would like Ciudify to work with files up to 1 GB if feasible. 1 GB is established as a capacity objective to be evaluated through architecture and H1 testing; it is not a current guarantee or confirmed limit. Proposed synthetic scales are files of 10 MB, 50 MB, 100 MB, 500 MB and 1 GB, with short, long and multiline events and representative distributions. It is not necessary to share production logs of that size.

| Metric | Measurement cases | Decision to document |
|---|---|---|
| File capacity | Proposal: 10, 50, 100, 500 MB and 1 GB; vary event count, proportion of stack traces and block length | Confirm supported size and feasibility of the 1 GB objective on reference equipment; behavior outside limits |
| Analysis time | Opening, first visible information and complete analysis | Objectives by file scale |
| Memory and temporary space | Peak memory during parsing, queries and export; temporary space/indexes and monitoring history | Budget by operation/source and cleanup policy |
| UI responsiveness | Navigation, filters, cancellation during intensive work | Target latency and measurement method |
| Queries | Statistics, search, regex, page, detail and context | Latency objectives and behavior under limits |
| MCP | Bytes, events, pages, calls and latency per investigation; consistency and provenance | Budgets and usefulness evaluation from H1.1; repeat in H6 |
| Gateway | Concurrency, latency, production read volume, timeouts and auditing | Capacity approved by infrastructure before H7 |

The usual size and desired objective are defined; time, memory, disk usage, navigation latency and guaranteed capacity limits are not yet defined. To accept the 1 GB objective, the opening, analysis, statistics, filtering, detail/context access, export and cancellation flow must be checked without unduly prolonged UI blocking or indiscriminate loading of the entire file into memory. Thresholds will be established and approved before accepting implementation of the corresponding milestone.

## 7. Common MVP acceptance cases

| Case | Scenario and verifiable result | Main requirements |
|---|---|---|
| CA-01 | Open a WildFly fixture with known levels and continuations; obtain exact event count and location. | RF-IMP-01–06, RF-STA-01, RF-STA-02 |
| CA-02 | Use logs with primary exception, causes, suppressed exceptions and custom exception; apply the approved counting policy, navigate to occurrences and stack traces. | RF-EXC-01–03, RF-EXC-05 |
| CA-03 | Combine severity, exception, text/regex, dates and logger/thread when available; verify the filtered set and statistics; clear filters. | RF-FIL-01–08, RF-STA-02–03 |
| CA-04 | Export a subset of multiline events to a new output; compare events and content, protect the original and test failure/cancellation. | RF-EXP-01–06, RNF-REL-03 |
| CA-05 | Process a representative large file, cancel analysis and retain an understandable state; measure time, memory and UI. | RF-IMP-07–08, RF-VIS-06, RNF-PER-01–02 |
| CA-06 | With a malformed file or fragment, report unknown/incomplete content, missing fields and no invented data. | RF-IMP-02–08, RF-FIL-08, RNF-REL-01 |
| CA-07 | From a test without a GUI: query summary, filter events, obtain reference, retrieve exception/stack trace and context; compare with Desktop. | RF-CORE-01–08, RNF-ARC-01, RNF-MCP-01 |
| CA-08 | Use light/dark mode and configurable font, navigate, copy and fold stack traces without changing statistics or content. | RF-VIS-01–06, RNF-USE-01–03 |
| CA-09 | Install and uninstall on reference Linux; use local capabilities without connectivity or external credentials. | RNF-DIS-01, RNF-SEC-01 |
| CA-10 | If H1 extensions are approved, check temporal statistics/Top N, filter persistence and search by agreed metadata. | RF-STA-04, RF-EXC-04, RF-FIL-05–06, RF-SES-01, RF-SES-03 |

H1 requires acceptance of applicable M requirements, including core contracts preparing for agent consumption. H1.1 requires a secure operational local MCP, with verifiable MCP-A01–A06 scenarios within the scope of H1 capabilities, once queries are stable. Testing it must not wait for H6 or depend on Desktop.

## 8. Outside current scope

- Administer WildFly, Docker or remote servers, change logging or run a general-purpose shell.
- Require AI to use Ciudify, develop its own AI model or delegate authorization to an agent.
- Provide arbitrary access to files, networks or commands through MCP or Gateway.
- Recover nonexistent data, guarantee correctness of an agent's diagnosis or guarantee absolute anonymization.
- Replace an observability, APM or SIEM platform; indiscriminately store all logs in the cloud or implement distributed ingestion in H1.
- Formally implement a Push platform, other server formats, syslog, general parsing profiles, multi-source correlation or additional distribution without a new scope decision.

## 9. Pending decisions and necessary evidence

| ID | Decision | Timing | Required evidence |
|---|---|---|---|
| D-01 | Initial formats, encodings, fields and equivalent levels | Parser specification, before H1 | Standard server.log samples and custom application logs; valid headers, different levels and formats. |
| D-02 | Nested and custom exceptions, causes/suppressed exceptions and counting policy | Domain model/statistics | Synthetic and anonymized cases of various exception types and repetitions. |
| D-03 | Timestamp, precision, time zone, comparison and grouping | Before temporal queries | Samples with variants and no explicit zone; preserve the original literal and decide representation. |
| D-04 | Viewer and rendering strategy | Before implementing RF-VIS | PoC with representative real files, folding, scrolling, search, performance and themes. |
| D-05 | Performance/capacity thresholds | Before closing H1 technical requirements and subsequent ones | Usual sizes under 100 MB and 1 GB objective already communicated; define number of records, equipment, operations, synthetic corpus and benchmarks. |
| D-06 | Export formats, schemas and anonymization | Before RF-EXP | Reuse needs, test sources; expected outputs and limitations. |
| D-07 | Priorities of section 2.1 | Current review of this document | Project owner approval. |
| D-08 | UI, localization and initial languages | Interface specification | Flows, proofs of concept and preferences. |
| D-09 | Query contract, references and limits | H1 domain model and architecture | Study cases for UI, CLI and test consumer without a desktop. |
| D-10 | SDK, transport, tool schemas, identity and MCP permissions | H1.1 design; H6 consolidation | Current official specification, representative clients, MCP-A01–A06 scenarios and security review. |
| D-11 | Monitoring, Docker, SSH and Gateway policies | Design of each milestone | Rotation, restart, network, authentication and infrastructure restriction cases. |

### 9.1. Samples requested for the next technical stage

When this document is approved, request a small, representative set; it is not necessary to share all available files:

1. A standard WildFly `server.log`.
2. An application log with a custom format, if one exists.
3. Events at all levels and multiline messages without exceptions.
4. Simple and nested stack traces, causes, suppressed exceptions, custom types and incomplete records.
5. Timestamp/metadata variants, including correlation identifiers if the format contains them.
6. Synthetic corpus of different sizes to measure performance, with patterns representative of the samples. The usual range (under 100 MB) and desired objective (up to 1 GB) are already known; it is not necessary to share large real files.

Files must be synthetic, anonymized or authorized for use. Do not send credentials, tokens or personal/confidential data. If a case requires a sensitive characteristic, the log structure can be preserved by replacing values with fictional examples.

## 10. Requirements traceability with Vision and Scope 0.5

| Vision and Scope section | Requirements group |
|---|---|
| §3–4: vision, objectives and agent priority | RF-CORE, RF-MCP, RNF-MCP, RNF-ARC |
| §6: log event | RF-IMP, RF-STA, RF-EXC |
| §7.1: Analyzer & Transformer | RF-IMP, RF-STA, RF-EXC, RF-FIL, RF-VIS, RF-EXP, RF-SES, RF-CORE |
| §7.2: Live Monitoring | RF-LIVE |
| §7.3: Docker | RF-DOC |
| §7.4: SSH | RF-SSH |
| §7.5: CLI | RF-CLI |
| §7.1: H1.1 basic local MCP; §7.6: H6 consolidation | RF-MCP, RF-CORE, RNF-MCP, RNF-SEC-06 |
| §7.7: Gateway | RF-GW, RNF-PER-05, RNF-SEC-07 |
| §8–10: UX, architecture and quality | RF-VIS, RF-CORE and RNF |
| §11–14: limits, risks, success criteria, decisions | §§7–9 of this specification |

## 11. Review and next steps

1. Confirm priorities in table 2.1, review requirements and accept or correct high-level criteria.
2. Collect representative samples with the indicated privacy precautions.
3. Define the domain model (event, exception, source, session, query, reference, result), parser, and statistical and temporal policies.
4. Design architecture and initial ADRs. Ensure decoupling of the core and its query contracts, with a test consumer without a GUI from H1 demonstrating readiness for MCP.
5. Establish benchmarks and quality objectives, prepare staged implementation specifications and their tests.
6. Upon stabilizing the core, deliver basic local MCP H1.1 with investigation scenarios and access controls; Desktop and CLI reuse the same operations. Consolidate and expand MCP in H6.

The owner approved the requirements document, the desired 1 GB objective, the agent-first approach and the earlier H1.1 delivery. H6 consolidates/expands MCP. Specific P priority allocations and thresholds remain open; in implementation decisions, the alternative of greatest demonstrable usefulness to agents will be prioritized, respecting security, accuracy and manual usability.
