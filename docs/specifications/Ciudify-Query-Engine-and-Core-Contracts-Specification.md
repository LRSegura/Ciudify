# Ciudify — Query engine and core contracts specification

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Version | 0.2 |
| Date | January 1, 2027 |
| Status | Approved by the project owner on January 1, 2027; parameters/dialect subject to PoC and optional priorities pending |
| Approved baseline | Vision and Scope 0.5; Functional and Non-Functional Requirements 0.3; Domain Model 0.3; Parser Specification 0.2; Technical Architecture 0.2; Initial ADRs 0.2 |
| Scope | H1: local analysis/query engine; contracts prepared for H1.1 MCP |
| Guiding principle | Agent-first: discoverable, composable, verifiable and bounded operations |

**Approval record (January 1, 2027):** the owner approved the query engine specification and Core contracts. Version 0.2 records approval without changing the rules or converting candidate limits into performance guarantees.

## 1. Purpose and scope

Define the programmatic operations that Ciudify Core will offer and their exact meaning. These operations will be the common source of truth for Desktop, MCP, CLI and future adapters. The engine must enable discovery of capabilities, initiation of analysis, inspection of coverage, calculation of statistics, searching, navigation, retrieval of evidence and selection of events for transformation, without depending on a graphical environment or an AI model.

An agent must not have to interpret a rendered table, analyze a localized message, manage SQL, infer whether data is missing or send a whole log to the model to perform an investigation. A person will use these same operations through an appropriate interface; the contract is not designed from screens.

### 1.1. Inherited decisions and limits

- A single parser conforming to the approved specification. An event is a recognized header and its continuations; recognized occurrences, relationships, fragments, lines, bytes and diagnostics retain their semantics. How logs are recognized is not decided again here.
- H1: one static local source per session; query scope defined by the observed revision and applied profile/configuration. H1.1: early local MCP server over the stable analytical core; H6 consolidates/expands. Desktop remains mandatory in H1; local transformation shares selection, without exposing write operations via MCP in H1.1.
- Temporary SQLite index (ADR-004), subject to PoC, behind the Core port. Metadata queries and verified selective reading of the original file. Whole logs are not duplicated, nor is SQL offered to clients. Redis is not a dependency of H1.
- 1 GB, capacity objective to validate; common file sizes below 100 MB. The limits proposed here are distinct from performance thresholds and will be adjusted through measurements. No duration is guaranteed.
- Do not derive userId or correlationId from unknown fields in examples. A UUID can be searched for as text if authorized, not as structured correlation.
- Retain the priorities of Requirements §2.1 still pending express confirmation: temporal statistics, Top N exception types, class/package, correlation when the format provides semantics and filter profiles are recommended for H1; Top N messages and persistent sessions are recommended for later expansion. The optional capabilities specified in this document are conditional on that decision. Grouping by exception type and filtering by type are mandatory, independently of Top N.
- The definitive JSON-RPC/MCP schema, final tool catalog and SSH/Docker/Gateway deployment policies are not defined. The external layer must adapt this contract, not reinvent it. No code is implemented in this stage.

## 2. Contract principles

| Rule | Observable result |
|---|---|
| Read idempotence | Over the same revision, filter, order and capabilities, a complete result has the same meaning for all consumers. Reading does not modify the source or original selection. |
| Declared semantics | Include effective criterion, order, count unit, scope, quality, coverage and limitations, not only data. |
| Composition | A reference discovered in a search can be used for detail, stack trace, occurrences and context of that same revision. |
| Explicit limits | A page limit is not data loss or an analysis limit. If content cannot be examined, absence is not declared. |
| Minimization | Summary and references by default; textual evidence and sensitive fields only on request and with authorization. |
| Stable types | Errors and states with machine identifiers; separately localizable human messages. |
| Permissions | Authorize before accessing, using a reference or retrieving evidence; a reference/cursor does not grant permission. |
| Independence | Core does not import MCP SDK, JDBC, Swing, HTTP or presentation structures. |

## 3. Identities, capabilities, scope and states

### 3.1. Identities and locations

| Type | Meaning |
|---|---|
| SourceRef | Opaque reference to a source registered and enabled in a runtime. It is not a path, file name or access permission. |
| RevisionRef | Identity of the revision observed in analysis: metadata, hashes of observed blocks and scope according to ADR-003. |
| SessionRef | Identity of analysis session, bound to source, revision, configuration and index. |
| SnapshotRef | Queryable and immutable generation of an H1 session, published after operation completion; different from jobRef. |
| EventRef / OccurrenceRef / FragmentRef | Opaque identity of a logical unit within a snapshot. An occurrence belongs to an event; a fragment is not an event. |
| JobRef | Identity of an executable/queryable job, separate from evidence references. |
| CursorRef | Opaque continuation, not modifiable by the client; bound to scope, criteria and authorization. |

`QueryScope` identifies sourceRef, revisionRef, sessionRef, snapshotRef and profile/version; effective encoding/time configuration belongs to the session. An event location contains a positive physical ordinal, inclusive 1-based line interval, 0-based byte interval [startByte, endByteExclusive) and length in bytes. For H1, byte/line span verifiable by the parser; do not equate line with event. Different location capabilities will be declared for other sources. Use long for line numbers, ordinals, bytes and counts; validate sums/ranges without overflow.

Two events can have identical text and timestamp and still be distinct. A block hash indicates observed integrity, not event identity. A reference from another runtime, session, snapshot, revision or authorization scope is rejected; on closure/reanalysis/revocation, the consumer receives an error and the reference is not resolved against new data. Do not promise reuse of references after application restart.

### 3.2. Capability catalog

`SourceDescriptor` describes authorized alias, local static type, availability state and acquisition capabilities; before recognizing the profile, fields and format-dependent operations may be in the UNKNOWN_UNTIL_ANALYZED state. After analysis, `AnalysisDescriptor` declares profile/version, reading configurations, capabilities by field/operation and effective limitations.

| Field/operation | P-WILDFLY-TEXT-1 | P-APP-TEXT-1 |
|---|---|---|
| NORMALIZED_LEVEL / RAW_LEVEL | Available | Available |
| LOCAL_TIMESTAMP | Available (may be invalid in an event) | Available (may be invalid in an event) |
| ABSOLUTE_TIMESTAMP | Only if authorized configuration enables it | Same |
| LOGGER | Available | Unsupported in v1 |
| COMPONENT | Unsupported as a guaranteed field in v1 | Available |
| THREAD | Available | Available |
| EXCEPTION_TYPE and recognized relationships | Available | Available |
| EVENT_TEXT, locations and context | Available | Available |
| CORRELATION_ID / USER_ID | Unsupported | Unsupported |
| CLASS / PACKAGE | If a specific structured field is implemented and demonstrated; explicit text search as baseline capability | Same |
| Temporal statistics, Top N by type | If priority is confirmed and implemented | Same |

Execution capabilities: accepted filters, operators by field, orders, time bases, regex dialect, statistic types, allowed projections/fields, page/evidence size, ability to continue, limits and authorization state. Distinguish UNSUPPORTED (the profile/implementation lacks the capability), SUPPORTED (values may be absent), DISABLED_BY_POLICY (not authorized) and UNKNOWN_UNTIL_ANALYZED. Do not present an incompatible filter as a valid search with no results. Do not advertise optional features before implementing them or include details of unauthorized sources.

### 3.3. Independent state dimensions

Do not use a boolean success as the sole interpretation.

| Dimension | Values / semantics |
|---|---|
| Job | QUEUED, RUNNING, COMPLETED, CANCELLED, FAILED. Describes execution, not data accuracy. |
| Analysis coverage (parser §9.1) | IN_PROGRESS, COMPLETE_FOR_READ_REVISION, PARTIAL, CANCELLED, FAILED. Describes scope read/interpreted according to parser; finalized events/fragments separately from pending. |
| Selection query | COMPLETE_FOR_SELECTION, IN_PROGRESS, PARTIAL, NOT_APPLICABLE. COMPLETE means criterion resolved for the whole target selection of that snapshot (not the server's entire history); IN_PROGRESS means traversal not yet exhaustive, not failure. PARTIAL indicates unevaluated units/limited or canceled result; explain cause, scope and whether continuation is possible. In queries without selection (e.g. status) use NOT_APPLICABLE. |
| Quality | Parser diagnostics and limitations by field; complete reading may contain fragments, ambiguities, UNKNOWN or invalid dates. |
| Evidence | INDEXED_OBSERVATION (observed revision metadata), VERIFIED_SOURCE_RANGE (bytes used were verified), NOT_AVAILABLE when it cannot be retrieved; if it invalidates the reference, return an error. |
| Representation | FULL_FOR_REQUEST, TRUNCATED_WITH_CONTINUATION or OMITTED_BY_REQUEST/POLICY. Bounded representation does not in itself change the metric or analysis coverage. |

A query may be complete with respect to a partial snapshot: report both dimensions, never call the total “all logs.” Counts refer to events and occurrences recognized/REPORTED according to the parser; they do not guarantee identification of events outside the analyzed ranges or all ambiguous exceptions. Recognized absent data (e.g. invalid timestamp) is distinct from a range that could not be examined.

### 3.4. Results enabled for querying

H1 publishes a terminal snapshot when committed units are consistent and verifiable. During analysis, only status/progress and labeled provisional counters are obtained, not pages from the mutable index. Cancellation or error may allow a snapshot of finalized units and verifiable scope; if none exists, do not enable queries. If SOURCE_CHANGED is detected, invalidate affected snapshot/references, do not reuse results as current.

By default, a query on a partial/canceled snapshot requires indicating acceptance of its coverage (`allowPartialAnalysis=true`); if missing, return PARTIAL_ANALYSIS_REQUIRES_ACK with the recommendation to query status or reanalyze. Never automatically extend scope. Explicit acceptance does not make the analysis complete or remove the need for warnings. Imperfect quality with complete reading does not require this permission merely because it contains anomalies; report it in all cases.

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> RUNNING
    QUEUED --> CANCELLED
    RUNNING --> COMPLETED
    RUNNING --> CANCELLED
    RUNNING --> FAILED
    COMPLETED --> ValidSnapshot: if queryable
    CANCELLED --> ValidSnapshot: if verifiable partial retained
    FAILED --> ValidSnapshot: only if verifiable partial retained
    ValidSnapshot --> Invalidated: source change / revocation / closure
    Invalidated --> [*]
```

## 4. Core operation catalog

The following names are proposed Java application contracts and initial stable semantics, not definitive MCP names. A headless consumer must be able to compose them. Registration of a local file chosen by Desktop or authorized by an MCP operator is a runtime/adapter responsibility, not that of a tool that accepts arbitrary paths.

| ID | Operation | Main input | Main output |
|---|---|---|---|
| QC-01 | listSources | Authorized context, page | Descriptors of enabled sources and known capabilities |
| QC-02 | getSourceMetadata | SourceRef | Descriptor, candidate profiles/allowed configuration, limitations |
| QC-03 | startAnalysis | SourceRef + AnalysisOptions | JobRef, SessionRef, initial state |
| QC-04 | getAnalysisStatus | SessionRef (generic status by JobRef in QC-22) | State, coverage, diagnostic, progress, snapshotRef when available |
| QC-05 | cancelJob | JobRef | Request acknowledgment or terminal state; does not imply it has already canceled |
| QC-06 | closeAnalysis | SessionRef | Closure, invalidation and cleanup status (pending if ongoing) |
| QC-07 | getAnalysisMetadata | QueryScope | Effective profile/capabilities, revision, quality and query availability |
| QC-08 | getLogStatistics | SelectionRequest | Metrics by normalized/raw level and totals, explicit population and filter |
| QC-09 | getExceptionStatistics | SelectionRequest | Overall count of events with exceptions, occurrences and recognized types according to unit |
| QC-10 | listExceptionTypes | SelectionRequest + order, page | Distinct types, events/occurrences by type, continuation |
| QC-11 | searchEvents | EventSearchRequest | Pages of EventSummary and optional match evidence |
| QC-12 | getEventDetails | EventRef + DetailOptions + scope | Metadata and spans, state, text window/continuation and bounded occurrence refs |
| QC-13 | listExceptionOccurrences | EventRef + page/optional relationship | Occurrences, relationships and evidence refs |
| QC-14 | getStacktrace | Validated EventRef and/or OccurrenceRef + options | Exception structure and evidence, reported frames/positions, continuations |
| QC-15 | readEventContent | EventRef + range/page | Available original text and verified evidence, limits/remaining ranges |
| QC-16 | getSurroundingEvents | EventRef + before/after + projection | Physical context, anchor, limits/absences, references |
| QC-17 | listFragments / getFragmentContent | Scope or FragmentRef + page/range | Fragments, reason, positions and authorized evidence; separate from events |
| QC-18 | listDiagnostics | Scope + filters/code + page | Diagnostic counts and available samples/ranges; explicit limitations |
| QC-19 | getTemporalStatistics | SelectionRequest + interval/basis/granularity | Temporal distribution and absences; only if capability confirmed |
| QC-20 | getTopExceptionTypes | SelectionRequest + N + unit | Exact or declared partial Top N; if RF-EXC-04 is confirmed |
| QC-21 | prepareExport / startExport | ExportSelection + options and authorized destination | Plan, job, selection/revision and result; H1 local authorized adapter only |
| QC-22 | getJobStatus / getJobResult | JobRef / typed ticket | State, progress, typed result or actionable error of long-running operation |

QC-08 need not return every exception type in one response; QC-09 includes global indicators and QC-10 paginated groupings. QC-12 need not return all text or all occurrences in one response. QC-17–18 preserve visibility of unrecognized material and analysis quality; representation of samples is not equivalent to indexing every diagnostic message. Their specific external tools will be decided when designing MCP according to utility and permissions. Exposing a Java operation does not grant permission to invoke it from MCP.

### 4.1. Analysis, long-running jobs and cancellation

`AnalysisOptions`: automatic or fixed profile (id/version), encoding, optional explicit temporal configuration and allowed budgets. Without manual selection of profile or zone, do not infer a format without evidence or the system time zone. Changing interpretation options implies new analysis/session revision, not mutating results. H1 analysis starts a non-blocking job. Progress includes phase, observed bytes/known total, finalized lines/segments and diagnostic, without invented percentages if the total is unknown.

A separation is proposed between typed use case execution (which receives execution/cancellation context and budget) and a job coordinator in the runtime. Analysis/export operations are asynchronous; text/regex queries, filtered statistics or expensive groupings **may also execute as jobs** so that Desktop or an MCP call is not blocked during a large exploration. The client receives a ticket/state, not an internal Future or thread exposed in the protocol. Each ticket includes operation type and scope binding; its result can only be retrieved by the same authorized consumer. It is retained in a bounded manner until consumption/closure/expiration; do not silently recalculate with a new revision.

- An already authorized operation cannot use queuing to bypass revocation; revalidate before starting and emitting the result, interrupt revoked work.
- cancelJob is idempotent: returns CANCEL_REQUESTED or ALREADY_TERMINAL without simulating closure. getJobStatus indicates the effective state after closing/transacting; cancellation may end in COMPLETED if the job already finished before accepting it.
- Queries/pages support cancellation and budget timeout. If a partial result/valid cursor can be returned, declare it; if not, return a typed error. Do not expose incomplete pages as valid terminal pages.
- closeAnalysis blocks new queries, requests cancellation of pending work, invalidates references/cursor and frees resources. Repeating closure of the same authorized scope may return ALREADY_CLOSED during its registered lifetime; afterwards, an invalid session error. It does not require ending a Desktop session to close an independent MCP session.

### 4.2. Proposed Java signatures

The Java API will be typed, with immutable records/values, enums, interfaces and discriminated outcomes; the following signatures are a design outline, not full compilable code. Referenced objects are detailed in §§3–11; implementation packages, constructors and exact names will be finalized in the technical plan. SQL types, Path, Swing, MCP DTO or raw user Map are not exposed.

```java
interface AnalysisUseCases {
    Outcome<Page<SourceDescriptor>> listSources(PageRequest page, RequestContext ctx);
    Outcome<SourceDescriptor> getSourceMetadata(SourceRef source, RequestContext ctx);
    Outcome<AnalysisTicket> startAnalysis(StartAnalysis command, RequestContext ctx);
    Outcome<AnalysisStatus> getAnalysisStatus(SessionRef session, RequestContext ctx);
    Outcome<AnalysisDescriptor> getAnalysisMetadata(QueryScope scope, RequestContext ctx);
    Outcome<CloseReceipt> closeAnalysis(SessionRef session, RequestContext ctx);
}

interface QueryUseCases {
    Outcome<StatisticsResult> getLogStatistics(SelectionRequest request, RequestContext ctx);
    Outcome<ExceptionStats> getExceptionStatistics(SelectionRequest request, RequestContext ctx);
    Outcome<QueryPage<ExceptionTypeSummary>> listExceptionTypes(ExceptionTypeQuery request, RequestContext ctx);
    Outcome<QueryPage<EventSummary>> searchEvents(EventSearchRequest request, RequestContext ctx);
    Outcome<EventDetails> getEventDetails(EventDetailRequest request, RequestContext ctx);
    Outcome<QueryPage<ExceptionOccurrence>> listExceptionOccurrences(OccurrenceQuery request, RequestContext ctx);
    Outcome<StacktraceDetails> getStacktrace(StacktraceRequest request, RequestContext ctx);
    Outcome<ContentPage> readEventContent(ContentRequest request, RequestContext ctx);
    Outcome<ContextWindow> getSurroundingEvents(ContextRequest request, RequestContext ctx);
    Outcome<QueryPage<FragmentSummary>> listFragments(FragmentQuery request, RequestContext ctx);
    Outcome<ContentPage> getFragmentContent(FragmentContentRequest request, RequestContext ctx);
    Outcome<QueryPage<DiagnosticSummary>> listDiagnostics(DiagnosticQuery request, RequestContext ctx);
    // Extension of enabled capabilities: temporal and Top N.
}

interface TransformUseCases {
    Outcome<ExportPlan> prepareExport(ExportSelection selection, RequestContext ctx);
    Outcome<ExportTicket> startExport(StartExport command, RequestContext ctx);
}

// Typed coordination in application/runtime, transport independent.
interface JobUseCases {
    Outcome<JobStatus> getJobStatus(JobRef job, RequestContext ctx);
    Outcome<CancelReceipt> cancelJob(JobRef job, RequestContext ctx);
    <T> Outcome<JobResult<T>> getJobResult(JobTicket<T> ticket, RequestContext ctx);
}
```

`RequestContext` is built in a trusted runtime: identity/access capability, cancellation token, deadline and maximum budget enforced by policy. It does not contain user credentials in results and is not deserialized from arbitrary MCP arguments. Authorized typed commands may be executed by a bounded coordinator that returns JobTicket<T>, particularly expensive QueryUseCases; MCP will decide submission/status/result mapping in its specification. An operation that does not require prolonged work can respond directly under the same budget. Do not use arbitrary tasks supplied by consumers.

`Outcome<T>` has two variants: `Data<T>` (valid result, possibly partial with states/warnings) and `Failure` (structured error, without pretending to have data). A Data with an empty list may be completely valid, but its state depends on coverage. JobResult distinguishes NOT_READY, available (Data or Failure of the use case), canceled, expired; a successful status query does not equate to job success.

## 5. Request model and selection semantics

### 5.1. Typed criteria

`SelectionRequest = QueryScope + EventFilter + allowPartialAnalysis`. Evidence, fragment and context requests also include scope and allowPartialAnalysis; descriptive status/quality operations can inspect a partial snapshot without enabling an analytical query. QueryScope is always explicit by snapshot. `EventSearchRequest` adds QueryOrder, PageRequest, FieldProjection, bounded evidence and total calculation options. `Filter` is normalized once and the same semantic object is used for statistics, search and export. No filter contains SQL, arbitrary functions or script expressions.

| Dimension | Initially supported form | Behavior |
|---|---|---|
| normalizedLevels | Nonempty set of TRACE, DEBUG, INFO, WARN, ERROR, FATAL, UNKNOWN | Compare exact normalized level, including UNKNOWN if requested |
| rawLevels | Nonempty set of header literals | Exact literal comparison; do not convert WARNING to WARN in this filter |
| exceptions | List of ExceptionSelector (exact type and optional relationships) | Any REPORTED occurrence satisfying one selector; event once |
| timeRange | TimeBasis, optional fromInclusive, optional toExclusive, at least one bound | Comparison over a single explicit basis |
| logger / component / thread | Nonempty list of exact literal values of a supported field | Do not infer semantics; allow filtering by an empty literal if the profile preserves it as a value, do not confuse it with absent |
| text | TextPredicate (LITERAL or REGEX, single pattern, documented case sensitivity) | Search any line of event content, including header/continuations |
| class / package | If capability confirmed: structured filter defined by evidence field or text search | Do not implicitly merge them with logger/component; explain field and operator |
| correlationId | Only with explicit semantic capability | V1 WildFly and App: UNSUPPORTED_FIELD |

Absent filters mean that the dimension is not restricted; an explicitly empty set/list is INVALID_ARGUMENT, not an unfiltered query. To clear filters, send an empty EventFilter (no dimensions). Exact duplicates are removed during normalization; lists are canonically sorted without altering meaning; do not trim spaces or change case in literal values. Unknown types/options are rejected, not ignored. Initially, arbitrary NOT expressions or booleans crossing dimensions are not supported; future operators need an explicit contract.

### 5.2. Exception operators and predicates

- OR within a dimension and AND between distinct dimensions. Example: levels [ERROR, WARN] and exception selectors [A, B] and text "retry" mean (ERROR OR WARN) AND (contains A OR B) AND (contains text).
- Two dimensions, even rawLevels and normalizedLevels, are combined using AND; a valid criterion may be contradictory and return empty with complete coverage.
- `ExceptionTypeKey` preserves literal name and identity class (QUALIFIED or SIMPLE); do not resolve using implicit suffix/regex or merge distinct FQNs or simple name with FQN. Exact, case-sensitive strings. For REPORTED occurrences whose type is unknown, use a discriminated UNKNOWN_TYPE selector without a class name, never the fictitious literal of an exception. A known-type selector does not match that bucket. UNKNOWN_TYPE mode remains separate from AMBIGUOUS recognition state, which is not a confirmed occurrence.
- `ExceptionSelector(typeKey, relations?)`: a REPORTED occurrence of the type must satisfy the requested relationship (PRIMARY, CAUSED_BY, SUPPRESSED, UNKNOWN according to parser). Do not mistakenly require that another occurrence of the same event have the relationship; OR between complete selectors. Unknown relationships are selected only with UNKNOWN or without restriction; uncounted ambiguous evidence is not transformed into REPORTED.
- An event with multiple matches appears once. Occurrence queries are separate. Selecting an exception does not imply ERROR level. Selecting ERROR does not imply an exception.
- If exception statistics are calculated over a selection filtered by type, **all recognized occurrences of the selected events** are counted, including other causes/types; nodes are not implicitly filtered by the predicate that selected events. For statistics on a subset of occurrences, present an explicit separate `occurrenceFilter` (only if such capability is advertised), mode and set of events. The total number of events in the selection remains the same.
- Class/package P/H1: if approved, support at least explicit search over header/message/frames text. A structured exact-class or package-prefix filter is supported only if the parser/capability exposes that evidence (e.g. parsed frame class); document package boundaries and field. Do not reinterpret category names as classes. Do not perform silent text search upon structured-filter failure.

### 5.3. Absent, unsupported and indeterminate predicates

| Situation | Result |
|---|---|
| Unsupported field/unimplemented feature | UNSUPPORTED_FIELD / NOT_SUPPORTED before traversal, with valid alternative capability when applicable |
| Field prohibited by policy | ACCESS_DENIED or capability not advertised; do not reveal private existence |
| Supported field but absent/uninterpretable value in event | Positive predicate does not match; count exclusions due to absent value when appropriate and declare meaning (do not assert that the field does not exist on the server) |
| UNKNOWN level of recognized header | Valid normalized value; participates in metrics and explicit UNKNOWN filter |
| Fragment without header | Does not participate as event even if it contains searched text; queried separately |
| Event with region unevaluable due to limit/read | If all necessary predicates cannot be decided, INDETERMINATE, do not silently reject as false; PARTIAL query |
| Valid query without matches | Data with empty list; assertion of absence only within scope and exhaustive coverage, excluding explicitly unknown values |

The engine evaluates filters as MATCH, NO_MATCH or INDETERMINATE. AND combination: demonstrated NO_MATCH dominates; MATCH if all match; indeterminate otherwise. OR: demonstrated MATCH dominates, NO_MATCH if all ruled out, indeterminate otherwise. Indeterminates are not included as confirmed matches. Exclusion counters by field may overlap; do not sum them as total population without clarifying unit and do not claim the exact number of exclusions in a partial traversal. Evaluation/optimization order does not change semantics.

### 5.4. Normalization and reusable selection

`NormalizedSelection` is an immutable canonical representation of scope, filter, semantic version and acceptance of partial coverage. Optional opaque identifier/internal fingerprint `selectionRef` tied to owner/snapshot/limit controls; do not publish a predictable fingerprint of confidential text. The user may repeat the canonical request; a registered selection facilitates going from statistics to search/export without reinterpretation. The engine returns the effective filter for traceability, with sensitive fields minimized by policy; if they were hidden, indicate omission and retain a valid reference.

The exporter consumes the same logical selection, not the page viewed or selected projection, unless the consumer explicitly chooses a set of EventRefs (specific and validated selection mode). Revision, scope and filter are not mutated on applying a new query.

## 6. Time, ordering and temporal grouping

`TimeBasis` = LOCAL_SOURCE_TIME (valid localDateTime of that source) or ABSOLUTE_INSTANT (only values with a valid instant according to configuration/provenance). Typed LocalDateTime/Instant query fields; do not accept a timestamp without a zone as absolute or convert the host clock. Intervals are [inclusive start, exclusive end); bounds optional on either side, at least one. Compare at available precision (ms in initial profiles); do not invent precision or correct invalid dates. Reject reversed or empty ranges. Invalid time and ambiguous/nonexistent conversion remain unknown; in a temporal filter they do not match, declare how many if exhaustively evaluated. Filtering on local time of a single source does not require known zone.

Initial `QueryOrder`:

| Order | Stable criterion |
|---|---|
| SOURCE_ASC (default) | ascending physical ordinal |
| SOURCE_DESC | descending physical ordinal |
| LOCAL_TIME_ASC / DESC | valid civil date/time, nulls last, tie-break ascending physical ordinal |
| INSTANT_ASC / DESC | valid instant, nulls last, tie-break ascending physical ordinal; only when capability enabled |

Temporal ordering is explicit and does not mean reordering source/exceptions. Unknown last in both directions; use tuple of absence discriminator + temporal key + ordinal as cursor (and order direction). Context and faithful export retain **ascending physical order** independently of the order used in search. Do not compare sources with unknown zones; H1 does not require multisource queries.

**Temporal distribution (RF-STA-04, optional pending priority).** HOUR or DAY windows; explicit basis and range. LOCAL: civil hour/day boundaries of source; ABSOLUTE: UTC hour/day buckets in H1 (no default UI zone). If grouping by presentation time zone or explicit DST calendar is desired, design an extension and test overlaps. Each bucket [startInclusive,endExclusive) limited to requested range; return effective bounds, unit, events per bucket, events without valid basis, criterion and coverage. If there is a temporal filter, unknown values excluded by it are reported separately and not assigned to buckets. Mandatory interval/bounds to avoid millions of buckets; return ranges/buckets with zero explicitly within page and budget or a declared sparse bucket policy (initial proposal: sparse with omitEmpty=true, absence of a bucket implies zero only if the selection/global distribution is exhaustive). If the unapproved feature is disabled, capability not advertised and NOT_SUPPORTED.

## 7. Text and regex search (ADR-005)

### 7.1. Literal scope and semantics

The initial match unit is a **physical line** of the event (header and all continuations), without LF/CRLF terminator as part of pattern text; isolated CR remains content according to the parser. An event matches if at least one line matches. V1 does not search for a pattern split over two physical lines, nor offer semantic analysis/embeddings. Original text is obtained from verified bytes and decoded using the same encoding as the session. The entire event is not read or concatenated for a match.

`TextPredicate(kind, pattern, caseMode)`: nonempty string, without literal LF/CRLF, bounded size; only one expression per query in H1. LITERAL does not interpret metacharacters. CASE_SENSITIVE by default compares code points without normalizing spaces, accents or Unicode form. CASE_INSENSITIVE is proposed as simple Unicode folding by code point, locale independent, with documented rule and tests (e.g. lower(upper(cp)) for Java character comparison; without multicharacter expansions, canonical equivalence or accent removal). The result declares mode; do not confuse case-insensitive search with linguistic search. Boundaries of read blocks and multibyte characters are preserved, including a pattern split between buffers of a line; reset state on a change of line. Do not store an entire giant line for literal search.

### 7.2. Regex

Proposed initial dialect `CIUDIFY_LINE_REGEX_V1`. Evaluate RE2/J as candidate engine under ADR-005; supported semantics will be defined through PoC and contract tests, not by assuming all Java Pattern is supported. Provide specific errors for invalid syntax, unsupported constructs and limits. Find a match (find), rather than requiring matching the entire line unless anchored.

| Family | Candidate semantics of v1 dialect |
|---|---|
| Literals, basic escapes, . | Match within a physical line; dot matches a code point of the content (including isolated CR), not a separator between lines. Support escaping metacharacters, tab, isolated CR; no LF escape as multiline search. |
| Character classes and ranges, class negation | Character classes and code point ranges, negation; \d, \w, \s only as explicit ASCII classes in v1; Unicode properties and advanced escapes excluded pending evaluation. Do not depend on locale. |
| Alternation, grouping, simple and bounded repetition | Allow alternation \|, group (...), *, +, ?, {m}, {m,n} under compilation limits; no capture is used as a search reference. |
| ^ and $ | Strict beginning and end of line content; they do not extend to other events or buffer fragments. |
| Case sensitivity | Explicit input option; regex may have its own engine-specific folding semantics, advertised/documented in dialect (do not promise same folding as literal without testing) |
| Backreferences, lookahead/lookbehind, code execution, multiline and dotall flags | Unsupported in v1; reject, never substitute an approximation automatically |

Do not execute arbitrary regex with potentially unbounded backtracking as fallback. Validate syntax and allowed subset (including limits for groups and repetitions). The PoC must explicitly verify equivalence between these rules and the candidate library (e.g. anchors, dot, isolated CR, ASCII classes, Unicode, Unicode case-folding); adjust ADR/dialect with evidence if it cannot be satisfied, do not change it silently. Compilation with budget, maximum physical line size for regex and cancellation/deadline. If a line exceeds the evaluable limit, the predicate on that line is INDETERMINATE; MATCH of the event may be demonstrated by another line and, if none matches, do not declare NO_MATCH while any line remains unevaluated. Record example span and ANALYSIS_LIMIT_REACHED, retaining the entire event retrievable in portions. Regex buffer size is independent of the parser's header prefix limit. Do not split regex so that ^/$ or multiblock patterns yield false negatives/positives without declaring a semantic change.

### 7.3. Query plan and execution

1. Validate authorization, scope, capabilities, pattern, order, page request and budget before processing.
2. Normalize selection; apply metadata/occurrence conditions through index; queries do not accept supplied SQL. Obtain candidates in stable, bounded order.
3. If there is text, read candidate spans incrementally with revision verification (ADR-003), evaluate predicate and record decision. Verify the same bytes that are interpreted; if SOURCE_CHANGED fails, invalidate to avoid mixing old/new evidence.
4. Emit once per confirmed event, with state/location and optional bounded match. An event can be excluded definitively only when there is demonstrated NO_MATCH or a known field criterion not satisfied according to policy. If a scan is suspended halfway through an event, keep the position of a valid resumable state, or restart only that event when safe/feasible; do not lose matches.
5. Continue with cursor from candidate/scan position, do not replay the entire file from the beginning. Measure searching for sparse matches and the final giant event; if it is impossible to advance within budget, diagnose limitation/omitted portion, do not return the same continuation indefinitely.
6. Text-filtered aggregations use exactly the same predicates and must traverse the necessary candidates for an exact total. A page result does not impose an expensive total calculation. Export selects using the same semantics and source order.

No initial FTS/full-text index. The cost of broad searches will require benchmarking and a possible subsequent ADR. The metadata index may optimize field preselection, but an optimized query must be equivalent to the reference implementation. DTOs never include every event or a tree of all lines.

## 8. Pagination, projection and budgets

### 8.1. Page request and response

`PageRequest`: positive pageSize, optional cursorRef; no client-entered offset in the H1 contract; the client uses continuation or restarts. `QueryPage<T>` includes query state, items (never more than pageSize), criteria/order, scope, continuation information, evaluation metrics and warnings. Do not require a full page or return an oversized item ignoring the budget.

| ContinuationState | Meaning |
|---|---|
| MORE_MATCHES | At least one match is known to remain after the cursor in the selection; nextCursor required. Does not require total match count. |
| PENDING_SCAN | Scope remains to be evaluated; there may or may not be matches; nextCursor required and must allow progress. An empty page may have this state. |
| EXHAUSTED | No unevaluated scope or subsequent results remain, and there were no evaluation omissions in that traversal. Does not assert complete source coverage if analysis is partial. |
| PARTIAL_END | No safe/permitted continuation remains even though part of the scope was not evaluated or remained indeterminate. Warning/PARTIAL coverage and nextCursor absent. Does not imply absence of remaining matches. |

When there is MORE_MATCHES or PENDING_SCAN, and no irreversible omissions, selection-oriented traversal remains IN_PROGRESS; a delivered page may be valid/complete for its window. The query may declare COMPLETE_FOR_SELECTION before finishing pagination if it has already calculated the selection exhaustively and knows its coverage (e.g. fully calculated metadata selection); continuation still declares remaining pages. Never use page coverage as an indicator of exact total. If an omitted region carries over from earlier pages, keep warning/PARTIAL state until resolving it or reaching PARTIAL_END. EXHAUSTED only on traversal completion without omissions; exact global selection metrics are returned only if calculated with that coverage.

`MatchCount`: EXACT (long value and population), LOWER_BOUND (verified value, not a universal estimate) or NOT_COMPUTED (no value). By default, do not require an exact total in every search; the consumer can request exact total (potentially lengthy job) or use statistics. A lower bound counts distinct verified matches in the declared scope; never sum replays or pages of different filters. `returned` is the number of items in the current page; `examined`, `indeterminate` and `matched`, if exposed, declare PAGE, TRAVERSAL or SELECTION scope and accuracy. An empty page with PENDING_SCAN is not evidence of absence.

### 8.2. Stable cursor

- Keyset by total order key: ordinal or temporal order tuple; for types/diagnostics, stable order key defined by operation; for text, scan/candidate position and minimal partial state. Resume without duplicating or omitting confirmed matches; do not deliver cursors with silently uncovered ranges. SQLite optimizes access; the cursor belongs to Core/runtime, not JDBC.
- Bind cursor to authorized principal/context, runtime, scope/snapshot, contract/dialect version, normalized filter, operation, order, page size/projection/semantic options. If one changes, require restart, cursor/filter error or explicit new search. The consumer can use a cursor with the same parameters; do not adjust its internal fields or expose SQL or paths. External policy may apply more restrictive limits to each call; if a change invalidates a cursor, report it.
- Random token with bounded server state or authenticated and secure representation; choose in implementation with PoC. Do not include sensitive data in cursor text or use it as permission. Quotas and TTL by session; closure/revocation/source changed invalidate it. Reusing the same valid cursor does not skip a page or irreversibly consume data; with variable limits, scan duration may vary, but preserve meaning and do not duplicate within a normal chain.
- If pageSize exceeds policy, LIMIT_EXCEEDED error with allowed limit or explicitly effective value if the adapter offers documented clamping. Core proposal: validate and reject, not silently modify. An item that is huge in itself is represented by minimal summary + references; do not block progress because of optional fields.

### 8.3. Projections and context for agents

`FieldProjection` enum of documented requestable fields, for example METADATA (level/timestamp and allowed fields), EXCEPTION_TYPES (bounded summary), EXCERPT, MATCH_LOCATION, QUALITY_FLAGS. Always include ref, scope (in envelope), position/order and essential states; do not allow the consumer to remove provenance, coverage and critical warnings. Return only authorized metadata and distinguish absent, omitted by request/policy and truncated. By default, do not return full text or all frames/occurrences. The excerpt is an optional bounded field, not a representation of the entire event.

Example: an agent may request only reference, position and severity to navigate one hundred events, request excerpt for interesting cases and then retrieve specific evidence. Desktop uses equivalent projection according to view.

### 8.4. Initial budgets to verify in PoC

These values are initial design proposals for testing and configuration, not guaranteed capabilities or definitive protocol limits. H1.1 limits must be at least as restrictive as Core and operator policy; a call cannot raise maximums. Operator authorization and shared resources may impose lower limits as well.

| Budget | Initial proposal | If exceeded |
|---|---:|---|
| Events/types/occurrences per page | 50 default, 200 maximum | LIMIT_EXCEEDED or paginated representation |
| Event context | 3 before/3 after by default; up to 20 per side | Reject or request fewer; evidence limits still apply |
| Excerpt per event | 512 UTF-8 bytes of represented text (valid cut) | Truncation with indication |
| Detail text per page | Proposed 16 KiB UTF-8 | Continue by reference/range |
| Serialized text/structure per MCP response | Candidate 64 KiB total | Pagination and projection reduction; do not invalidate JSON/omit critical warning |
| Literal/regex pattern | Candidate maximum 4 KiB UTF-8; additional regex compilation limits | INVALID_ARGUMENT / LIMIT_EXCEEDED |
| Regex-evaluable line | Candidate 256 KiB of source bytes, plus decoded limit | INDETERMINATE for unevaluated line; do not change unit |
| Number of values per dimension | Candidate 100 | LIMIT_EXCEEDED; request smaller filters |
| Sample diagnostics | 20 per code (parser), plus count and coverage | Display warning/counters and limited samples |
| Temporal buckets, jobs, sessions/cursors, disk and deadline | Bounded configuration; values set in PoC/technical plan | Error, partial state/resumption or release, according to contract |

KiB = 1024 bytes. Distinguish source bytes (source encoding) from represented and serialized UTF-8 bytes (escapes/overhead). Core enforces data/materialization budget and the MCP adapter additionally enforces actual serialization budget; character boundaries are respected in all cases. Never return a response that breaks JSON by truncating at the end. Exceeding time/disk/scanned byte limits or cancellation must cooperatively stop processing and produce safe continuation or explicit limitation; do not assume max page size controls all work. To be confirmed in benchmarks using 10/50/100/500 MB and 1 GB.

## 9. Statistics: exact meaning

All statistics indicate scope, effective selection, unit, basis when applicable, analysis and query coverage, recognition policy and count accuracy. Distinguish GLOBAL_ANALYZED_SCOPE (no filter) from FILTERED_SELECTION. If a single response includes both, they are labeled objects with their own filters/populations; do not mix denominators.

### 9.1. Severities and quality

`StatisticsResult`:

- countedEvents: events with recognized header satisfying selection (each event once).
- levels: TRACE, DEBUG, INFO, WARN, ERROR, FATAL, UNKNOWN; include zero when the count is exact for selection, do not invent zeros for groups that could not be examined. Normalized levels sum to countedEvents if metrics were calculated over the same set.
- rawLevelBreakdown: literal distribution, separate from normalized; if potentially extensive, paginate aggregation. UNKNOWN is not equivalent to a fragment.
- sourceQuality: finalized units, fragments/bytes/lines of scope read, unknown levels, invalid timestamp, ambiguities and diagnostics with quantities/samples. Do not attribute fragments to a selection of events by level; global source/quality is labeled as such. If there is a filtered quality metric by events, indicate its population.
- accuracy: EXACT_FOR_RECOGNIZED_SELECTION when selection is evaluated exhaustively in snapshot and metric calculated; LOWER_BOUND/PARTIAL with cause and scope for partial scan or omitted data. Events with recognized absent metadata may be excluded by explicit filter criterion but the metric is exact according to that definition; fragments and ambiguous interpretations are reported as quality, not as invented records.

### 9.2. Exceptions

`ExceptionStats` includes total events in selection, distinct events containing at least one REPORTED occurrence, total REPORTED occurrences, counts by recognized relationship (if queried), uncounted ambiguous exceptions reported separately. A REPORTED occurrence without an interpretable type contributes to global totals: return eventsWithUnknownType and occurrencesWithUnknownType as a separate bucket, without assigning a fictitious class. The bucket has no class identity and is not included by default in a Top N of identified types; it is exposed and explained to the consumer. An event can belong to known types and the unknown bucket. If all known types are represented, the sum of occurrenceCount by type plus occurrencesWithUnknownType equals totalReportedOccurrences.

`ExceptionTypeSummary`: typeKey, eventCount (number of distinct events in selection with type), occurrenceCount (number of REPORTED occurrences of type among those events), optional by relationship and mode/coverage. Default ordering to list types is descending eventCount and tie-break by literal name in binary Unicode code point order, then SIMPLE/QUALIFIED identity by defined enum; if occurrenceCount is requested, use that as primary with same tie-break. For stability, implement identical order in index and reference; do not let it depend on collation/locale. A complete criterion may require materializing bounded temporary aggregations on disk, not returning an unlimited list. Pagination over that aggregation of snapshot and selection, with total key and calculated metrics; if global ordering is impossible because calculation was interrupted, do not claim the page represents global ranking.

Default frequency metric = DISTINCT_EVENTS_BY_TYPE (including recognized primary/causes/suppressed); OCCURRENCES_BY_TYPE as additional metric. An event may belong to several types: sum of eventCount by type != global events with exception; sum of occurrenceCount by type corresponds to total occurrences only if all occurrences/types are represented (including unknown type counter) and a different filter was not applied. A textual mention increments none of the confirmed metrics.

Top N (RF-EXC-04, optional pending) reuses same grouping, order and declared unit; positive and bounded N. Returns up to N and ties are resolved through total order; do not inflate N or hide that more types exist. If calculation is not exhaustive, label “partial ranking of the evaluated subset,” do not claim the N most frequent globally. Grouping messages (Top N) is deferred; do not invent normalization or semantic similarity.

### 9.3. Reference algorithms

For metadata indexes, use a set of selected events and aggregation by type/relationship, with distinct eventCount by identity. Do not use a multiplying join to count levels, or count a row per cause as one event. If text filters require scanning, accumulate metrics of verified selection through bounded storage/iteration, without keeping lists of the entire corpus in heap; do not emit an exact result before completing necessary evaluation. Unknown/unauthorized filters are rejected before calculation.

## 10. Evidence retrieval and navigation

### 10.1. Summary, detail and text

`EventSummary` contains EventRef, location, normalized level, timestamp/state according to projection, exception indicator/count and relevant requested information. Optional short excerpt as untrusted evidence; if it comes from content, read/verify necessary range before providing it and mark truncation. Do not guarantee an excerpt is present for giant event, protected data or exhausted budget.

`EventDetails`: full allowed metadata and parseState, spans (header, content, exception relationship/diagnostics), parser version, location and bounded evidence; it may refer to additional pages per event. `readEventContent` allows navigation of the entire available text without loading it as a block: request line interval within span (inclusive, validated) or continue using content cursor; if one line exceeds budget, continue in portions of the same line, with source offset and continuation flags. Do not silently skip a character, technical BOM or terminator. Text content returns encoding, location, physical intervals [start, end), strictly decoded content and preserved terminators when original text is requested. Cursor maintains byte position and sufficient state not to split a character; on starting an arbitrary portion that does not begin at a valid boundary, reject or return explicitly adjusted range according to policy, never silently decode invalid bytes.

Only read spans within EventRef/FragmentRef; do not accept arbitrary file byte offsets as permission to read neighboring data. Internal export ports can obtain verified bytes, without exposing a raw filesystem tool. Correlate locateRef with session and authorization. The verified range refers to exact source bytes that have been used; do not claim global file verification with a point query. Changed source -> invalidation and SOURCE_CHANGED. If the integrity of the range cannot be demonstrated (e.g. last partial block without digest), do not deliver it as verified evidence. Do not recreate content from index fields.

### 10.2. Stack traces and occurrences

`listExceptionOccurrences` paginates recognized exception entities in physical evidence order and tie-break by identity, each occurrence with typeKey if known or explicit UNKNOWN_TYPE state, relation, parentOccurrenceRef if known, declaration span, available evidence, state and frame count/refs if available. UNKNOWN relationship does not equate to primary; cause/suppressed exception without demonstrated parent preserves absence and warning. Do not merge repeated occurrences of the same type within the event.

`getStacktrace`: accepts EventRef (event exception block) or EventRef + OccurrenceRef belonging to it. Structured response with occurrences/relationships and available frames or continuation, verified evidence snippets, location. Do not return an unlimited recursive tree in memory: relationships as paginated nodes and refs; parent ref may be on another page of the same scope. Allow retrieving declaration/frames of an occurrence through pages, without inventing frames omitted by the format (e.g. "... 15 more"); original evidence remains queryable. An ambiguous mention is not offered as a REPORTED stack trace. An event without recognized exceptions returns a valid empty object with state/quality, not an error or conclusion that no error ever occurred.

### 10.3. Context

`ContextRequest(scope,eventRef,before,after,projection,allowPartialAnalysis)`: nonnegative bounded integers (both zero allowed, anchor only). Anchor exactly once; neighbors by physical ordinal of recognized events, before and after, ascending order. Do not implicitly apply the filter that found the anchor; context must include WARN/INFO or other relevant exceptions. If the client wants selection match annotation, it is an explicit optional capability that evaluates the same semantics and may declare INDETERMINATE; do not change window composition. Relevant interleaved fragments are indicated by bounded spans/refs or a separate query; they do not count in before/after or represent events. Result declares numbers requested and returned, exhaustion of the beginning/end of scope and whether a coverage limit prevents providing more; do not turn the end of a partial snapshot into a proven end of file. Detail fields/excerpts subject to budget; if window exceeds representation limit, indicate ranges and continuation by references (or request smaller window), do not say the rest does not exist.

### 10.4. Fragments and diagnostics

`listFragments`: traverse fragments retained by parser in physical order, optional reason filter, location, state and uninterpreted text only by request. `getFragmentContent` applies same span and budget validation as readEventContent. `listDiagnostics`: stable codes, counts by phase/scope, bounded examples/available ranges, technical diagnostic severity distinct from log level; do not confuse a diagnostic sample with exhaustiveness of individual diagnostics. If count and only sample are retained, report that remaining details are not indexed, do not emit a fictitious cursor. Do not offer structured interpretation of fragments or search by an ignored user/field.

## 11. Structured results and error handling

### 11.1. Common envelope

A Java record `ResultEnvelope<T>` is proposed for analytical operations: contractVersion, scope, selection (when applicable), order, analysisState/coverage, queryCoverage, qualitySummary, data, pageInfo (when applicable), limits and diagnostics. A status/source result may not have snapshot or filter; represent entity/operation type without forcing nonexistent scope. Data explicitly omitted by projection is not represented as unknown value; for fields of interest with absence, use field state (PRESENT, ABSENT, UNINTERPRETABLE, UNSUPPORTED, OMITTED_BY_POLICY, OMITTED_BY_REQUEST) and value only when PRESENT; truncation of a represented value is declared separately. Do not use null indiscriminately to express all these states.

A version 1 contract of initially internal meaning will be maintained; Java records/classes may evolve while invariants and common consumers are preserved. Do not turn a Java record or enum name through reflection into a stable external schema; MCP/CLI will decide documented/versioned serializable DTOs, long encoding (e.g. decimal when needed for consumer precision), omission/null and absence representations. Incompatible changes in semantics, dialect, ordering or identification require a new version and tests; a new optional field must not alter previous filters. JSON examples in the document are illustrative representations for consumers, not final MCP JSON Schema.

### 11.2. Error codes and warnings

Preserve all parser §9.2 codes (FORMAT_AMBIGUOUS, FORMAT_INSUFFICIENT_EVIDENCE, FORMAT_UNRECOGNIZED, FOREIGN_HEADER, MALFORMED_HEADER, INDENTED_HEADER_CANDIDATE, UNKNOWN_SEVERITY, INVALID_TIMESTAMP, TIME_ZONE_AMBIGUOUS, EXCEPTION_EVIDENCE_AMBIGUOUS, AMBIGUOUS_EXCEPTION_RELATION, FRAME_UNPARSED, HEADER_LIMIT_REACHED, ANALYSIS_LIMIT_REACHED, ENCODING_ERROR, UNSUPPORTED_ENCODING, READ_FAILED, SOURCE_CHANGED, ANALYSIS_CANCELLED, INVALID_ARGUMENT, UNSUPPORTED_FIELD, INVALID_EVENT_REFERENCE, ACCESS_DENIED). Parser names are standardized, do not introduce external synonyms such as NOT_AUTHORIZED for the same condition. The following complete the operation and query contract, distinguishing Failure from Data with a warning.

| Code | Condition / action |
|---|---|
| INVALID_ARGUMENT | Invalid type/value/filter/interval/pageSize; indicate affected parameters without secrets |
| UNSUPPORTED_FIELD | Field incompatible with profile/capability; show permitted fields |
| NOT_SUPPORTED | Entire operation/order/dialect not implemented, e.g. optional Top N |
| INVALID_REGEX | Invalid syntax in advertised dialect; indicate safe position if available |
| UNSUPPORTED_REGEX_FEATURE | Pattern uses unsupported construct; report rule, allow reformulation |
| LIMIT_EXCEEDED | Request exceeds budget before execution (or cannot be started); return effective limit and safe suggestion |
| ANALYSIS_LIMIT_REACHED | Reading/query/materialization limit affecting coverage; partial Data when retained or Failure when not |
| QUERY_CANCELLED | Canceled query/job; partial coverage with continuation only if valid and authorized |
| ANALYSIS_CANCELLED | Analysis canceled according to parser; state/scope of consolidated units |
| ANALYSIS_NOT_READY | Active job; snapshot not yet published; query status |
| ANALYSIS_NOT_QUERYABLE | Terminal job without valid snapshot; query diagnostic, reanalyze if appropriate |
| PARTIAL_ANALYSIS_REQUIRES_ACK | Verifiable partial snapshot exists; require explicit acceptance or reanalyze |
| INVALID_SESSION_REFERENCE | Session nonexistent/closed/expired or infeasible scope (only for authorized context) |
| INVALID_EVENT_REFERENCE | Event ref outside snapshot/revision or unavailable event |
| INVALID_OCCURRENCE_REFERENCE / INVALID_FRAGMENT_REFERENCE | Reference does not belong to valid event/scope |
| INVALID_CURSOR | Invalid, malformed cursor or mismatch with criteria/order/snapshot |
| CURSOR_EXPIRED | Cursor for that scope no longer available; restart selection |
| SOURCE_CHANGED | Source does not match revision; invalidate and reanalyze with authorization |
| SOURCE_UNAVAILABLE | Authorized source not accessible; verify availability without showing private path |
| READ_FAILED | I/O failure or verification not executable according to parser; coverage state |
| ACCESS_DENIED | Unauthorized source/operation/field or another party's reference; without revealing resource existence |
| RESOURCE_UNAVAILABLE | Queue/disk/internal resource exhausted; announced recovery/possible retry |
| INVALID_JOB_REFERENCE / JOB_RESULT_EXPIRED | Job outside scope or expired result; restart if appropriate |
| INTERNAL_ERROR | Unexpected sanitized error; do not convert to zero or include credentials/Java process stack trace |

Validation priority: security first (denial without revealing another party's existence), validity of request/scope/capability before execution; if source change or revocation is detected, invalidation prevails over data response. `QueryError`: code, phase (validation/admission/analysis/index/query/evidence/export), messageKey and safe parameters, recoveryAction (CORRECT_INPUT, CHECK_CAPABILITIES, WAIT_FOR_ANALYSIS, ACK_PARTIAL, RETRY_LATER, REANALYZE, RESTART_QUERY, REQUEST_AUTHORIZATION, NONE), retryable (yes/no and condition), authorized scope if appropriate. Do not use retryable=true indiscriminately; reanalysis/ack are new actions, not identical repetitions. Warnings have code, scope, effect, quantity/ranges if available; do not confuse parser warnings with a call error.

## 12. Transformation and parity between consumers

`ExportSelection` identifies scope, normalizedSelection or explicit list of EventRef (no duplicates, all authorized) and scope/coverage. H1 prepares an export plan with selection, formats and fragment policy; the exporter use case iterates selected events in ascending physical order with verified evidence and separate/validated destination. Do not export only rows of the visible page, or filter lines without continuations. If there was an exception-type filter and the event contains other causes, preserve the complete event. A partial source/query selection cannot be published as a complete export; explicit partial option only under agreed policy and corresponding mark/manifest; by default require evaluated selection and valid revision. Opt-in anonymization according to approved rules; transformed does not mean byte-identical. Contract of formats, JSON/CSV schema, separators/BOM, fragments, destination and publication will be detailed in the transformer specification.

The same selection in Desktop, headless Core, MCP and future CLI must yield identical logical selections/locations and metrics according to revision/profile/configuration, even though opaque refs of isolated processes differ. Tests compare identities by fixture/ordinal/position and metric, not tokens across sessions. Do not share a mutable DB between processes; each process can analyze an equivalent revision independently.

## 13. Synthetic example of an agent-first investigation

An agent wants to investigate errors of the authorized service. It does not need to open all of server.log or know the physical source.

```mermaid
sequenceDiagram
    participant AG as Consumer
    participant NU as Core/runtime
    participant IX as Index and evidence
    AG->>NU: listSources and getSourceMetadata
    NU-->>AG: Enabled source and capabilities
    AG->>NU: startAnalysis
    NU-->>AG: Job ticket and session
    AG->>NU: getAnalysisStatus
    NU-->>AG: Queryable snapshot and coverage
    AG->>NU: getLogStatistics, listExceptionTypes
    NU->>IX: Scope statistics
    NU-->>AG: Counts, quality and types
    AG->>NU: searchEvents (type and levels)
    NU-->>AG: Page of summaries and references
    AG->>NU: getStacktrace of an event
    NU->>IX: Read and verify spans
    NU-->>AG: Structured evidence and continuation
    AG->>NU: getSurroundingEvents
    NU-->>AG: Bounded physical context
```

### 13.1. Request and page example

Illustrative request to search for ERROR/WARN containing an occurrence of the indicated type. Uses previously obtained scope (includes profile) and typed filter; does not expose path, SQL or power to execute commands.

```json
{
  "scope": {
    "sourceRef": "src-example",
    "revisionRef": "rev-example",
    "sessionRef": "ses-example",
    "snapshotRef": "snap-example",
    "profileId": "P-WILDFLY-TEXT-1",
    "profileVersion": 1
  },
  "filter": {
    "normalizedLevels": ["ERROR", "WARN"],
    "exceptions": [
      {"typeKey": {"name": "java.lang.IllegalArgumentException", "identity": "QUALIFIED"}}
    ]
  },
  "allowPartialAnalysis": false,
  "order": "SOURCE_ASC",
  "page": {"pageSize": 1},
  "projection": ["METADATA", "EXCEPTION_TYPES", "EXCERPT"],
  "countMode": "DO_NOT_COMPUTE_TOTAL"
}
```

Illustrative response with known data of first page and another demonstrated match. Condensed envelope to illustrate the contract; synthetic log data.

```json
{
  "contractVersion": "1",
  "scope": {
    "sourceRef": "src-example",
    "revisionRef": "rev-example",
    "sessionRef": "ses-example",
    "snapshotRef": "snap-example",
    "profileId": "P-WILDFLY-TEXT-1",
    "profileVersion": 1
  },
  "analysisCoverage": {"state": "COMPLETE_FOR_READ_REVISION", "recognizedEvents": 4, "fragments": 0},
  "selection": {
    "filter": {
      "normalizedLevels": ["ERROR", "WARN"],
      "exceptions": [
        {"typeKey": {"name": "java.lang.IllegalArgumentException", "identity": "QUALIFIED"}}
      ]
    },
    "order": "SOURCE_ASC"
  },
  "queryCoverage": "IN_PROGRESS",
  "page": {
    "requested": 1,
    "returned": 1,
    "continuationState": "MORE_MATCHES",
    "nextCursor": "cursor-example-opaque",
    "totalMatches": {"state": "NOT_COMPUTED"}
  },
  "data": [
    {
      "eventRef": "evt-example-2",
      "location": {"ordinal": 2, "startLine": 6, "endLine": 11, "startByte": 230, "endByteExclusive": 608},
      "severity": {"raw": "WARN", "normalized": "WARN"},
      "timestamp": {
        "rawText": "2026-01-15 10:31:02,000",
        "localDateTime": "2026-01-15T10:31:02.000",
        "instantState": "ABSENT"
      },
      "exceptionTypes": [{"name": "java.lang.IllegalArgumentException", "identity": "QUALIFIED"}],
      "excerpt": "Synthetic WARN",
      "excerptTruncated": false
    }
  ],
  "qualitySummary": {"fragmentCount": 0, "diagnosticsSampled": false},
  "limits": {"pageSize": 1},
  "warnings": []
}
```

Do not conclude there is only one error because returned=1. The server advertises more; the consumer can continue or select a particular event. The example uses consistent fictitious offsets to illustrate the contract, not a byte fixture. For a broad search with exhausted budget before detecting a match, a page of zero items with PENDING_SCAN and cursor is valid; for PARTIAL_END, do not assert that no matches exist.

### 13.2. Actionable error example

```json
{
  "error": {
    "code": "UNSUPPORTED_FIELD",
    "phase": "validation",
    "messageKey": "query.field.unsupported",
    "parameters": {"field": "CORRELATION_ID", "profileId": "P-WILDFLY-TEXT-1"},
    "recoveryAction": "CHECK_CAPABILITIES",
    "retryable": false,
    "allowedAlternative": "EVENT_TEXT"
  }
}
```

An agent may reformulate a literal search for the known UUID, but must declare that it is a textual match, not proof of correlation. False empty results are not returned, nor is the filter changed automatically.

## 14. Contract security and resource strategy

- Source, session, job, cursor and result authorized on every operation. Isolation by process/identity, effective revocation, revalidate before reading/returning after a wait. Any data included in a log is untrusted; it does not execute instructions. Core does not expose commands, paths, arbitrary DB access, external functions or LLMs.
- Separate structured data from evidence; excerpts/metadata may contain secrets even when the additional field is ignored. Do not automatically repeat sensitive searches/filters or internal exceptions in technical logs. Apply projection/authorization and minimization policy to every response and error; a policy that modifies text must declare that it is not intact original evidence.
- Do not deliver attributes or hashes of files outside authorization. Record sanitized technical diagnostic. The index and job/cursor results are maintained in private/bounded resources, cleaned up with the session lifecycle. No network connection necessary for H1 operations.
- Management of revisions, hashes, time and memory according to ADR-003/004/006/010: check changes, do not mix pages, parameterized statements, consistent transactions, buffers, cancellation, quotas. A stable source while reading in H1 is a precondition; do not promise an atomic snapshot of an actively written file.
- Performance tests with synthetic fixtures and non-sensitive data; measure process and disk resources, quality, latencies, first useful information and result size, not just row count. MCP H1.1 will define serialization, tool scheme, host limits, client validation and concrete exposure controls. Ciudify does not guarantee how an external agent interprets adversarial content.

## 15. Query engine acceptance cases

All cases are run first without GUI on Core, with a small reference index and SQLite implementation, and later on applicable adapters. Example fields/states are verified by type and semantics, not message text. The parser PA-01–32 strategy remains mandatory; this matrix complements it. Create real byte fixtures from a deterministic generator, with expectations independent of parser/index; do not derive the expected response from the results of the engine itself.

### 15.1. Conceptual fixture QF-01

Identities A–H are test labels; the synthetic WildFly profile will have actual offsets calculated by generator. Logger and thread are supported fields. TimeBasis LOCAL_SOURCE_TIME; no zone declared. There is an initial unrecognized fragment before A. The table describes expected parser outputs in accordance with its recognition rules and the data to generate (not reinterpretation of the parser). Type AException and BException are qualified identities example.AException and example.BException, not simple names. T09=2026-01-15T09:00:00; T10=10:00:00; T11=11:00:00.

| Event ordinal | Normalized (raw) level | Time | Logger / thread | REPORTED exceptions | Continuation or message text |
|---|---|---|---|---|---|
| A / 1 | INFO (INFO) | T09 | example.App / worker-1 | — | started |
| B / 2 | ERROR (ERROR) | T10 | example.App / worker-1 | primary AException, cause BException | retry |
| C / 3 | WARN (WARNING) | T10 | example.App / worker-1 | primary AException, cause BException and suppressed BException | invalid |
| D / 4 | ERROR (ERROR) | T11 | example.Other / worker-2 | — | retry |
| E / 5 | INFO (INFO) | T09 | example.Other / worker-2 | primary BException | recovered |
| F / 6 | UNKNOWN (CUSTOM) | invalid | example.App / worker-1 | — | retry |
| G / 7 | DEBUG (DEBUG) | T10 | example.Other / worker-2 | — | duplicate |
| H / 8 | DEBUG (DEBUG) | T10 | example.Other / worker-2 | — | duplicate |

Totals: 8 events, 1 initial fragment; INFO=2, ERROR=2, WARN=1, DEBUG=2, UNKNOWN=1, TRACE/FATAL=0. Events with exception=3 (B,C,E); occurrences=6 (AException 2, BException 4). By type AException 2 events/2 occurrences and BException 3 events/4 occurrences. Sum of eventCount by type is 5 (not 3). [T10,T11) selects B,C,G,H; invalid timestamp F does not match and is reported as unknown when calculated exhaustively. G/H have equal content and time but distinct refs. E out of chronological order still follows D contextually.

### 15.2. Acceptance matrix

| ID | Scenario | Expected result |
|---|---|---|
| CQ-01 | Headless consumer discovers source, analyzes, queries state and scope | Without Swing/SDK/external SQL; declared scope and capabilities |
| CQ-02 | QF-01 global and cleared filter | Exact totals 8, levels according to table, fragment not counted as event |
| CQ-03 | QF-01 ERROR/WARN levels and BException | B,C once; selected=2; other AException occurrences included in stats for that selection |
| CQ-04 | QF-01 BException without level and by CAUSED_BY relationship | B,C,E for type; B,C for CAUSED_BY; E INFO remains valid in first query |
| CQ-05 | QF-01 exception stats | Events with exception=3, occurrences=6; counts by type according to table, distinct sum |
| CQ-06 | QF-01 raw WARNING filter vs normalized WARN | C in both respective valid filters; raw WARN does not match |
| CQ-07 | QF-01 combination ERROR and logger example.Other and text retry | Only D, not B/F; AND dimension filter |
| CQ-08 | QF-01 local range [T10,T11) | B,C,G,H; unknown/excluded F reported; do not convert local to Instant |
| CQ-09 | QF-01 SOURCE_ASC and LOCAL_TIME_ASC with tie | F last in temporal order; ordinal tie-break; do not change context |
| CQ-10 | QF-01 context of C before=1 after=2 (originating selection B,C) | B,C,D,E in physical order, anchor once; do not restrict neighbors to filter |
| CQ-11 | QF-01 literal search "retry", text in continuation and multibyte characters crossing buffer | B,D,F; exact multibyte match in additional fixture; entire event as unit |
| CQ-12 | Unsupported correlationId / logger field in app profile | UNSUPPORTED_FIELD; literal text still possible; no false zero |
| CQ-13 | Namesake qualified and simple types, restricted relationship within same node | Separate identity; specific occurrence satisfies type and relationship in same node; REPORTED variant without type enters unknown bucket and global totals, not top classes |
| CQ-14 | Explicit empty list request, invalid regex/backreference, reversed interval | Distinguishable errors, without broadening filter or blocking application |
| CQ-15 | Page size 1/3, G/H tie and reverse/temporal order | Traverse 8 distinct events without duplicates or omissions; cursor with changed filter INVALID_CURSOR |
| CQ-16 | Sparse scan: first page empty due to budget and match in later range | PENDING_SCAN and valid cursor; confirmed event later; do not assert absence |
| CQ-17 | Regex on giant unevaluable line, with no other match | Indeterminate, PARTIAL/PARTIAL_END, not NO_MATCH; with another matching line, confirmed MATCH |
| CQ-18 | Event projection/detail size exceeded | Valid page/text, truncation and continuation; exact reconstruction of authorized scope with character boundaries |
| CQ-19 | Stack with causes, suppressed, elided frames; occurrence foreign to event | Exact relationships/ref, no invented frames; INVALID_OCCURRENCE_REFERENCE or ACCESS_DENIED according to scope |
| CQ-20 | Prefix fragment, diagnostic with limited samples | Separately retrievable material; declared counter/sample; no fictitious event |
| CQ-21 | Cancel analysis between events and query partial snapshot | Only finalized; ANALYSIS_NOT_READY while running, ANALYSIS_NOT_QUERYABLE if ended without snapshot; partial acceptance required if present, coverage declared |
| CQ-22 | Cancel textual/statistical query and exhaust quota | Partial accuracy/Failure and safe retry/continuation; no nonexistent exact total |
| CQ-23 | Modify/truncate original, restore attributes and read changed block | SOURCE_CHANGED, without returning bytes of incorrect revision; index-only query describes observation according to ADR-003 |
| CQ-24 | Reanalysis, closure, refs/cursor from another snapshot or principal | Rejection, without resolving to other evidence; ACCESS_DENIED without disclosing another party's resources |
| CQ-25 | Transform selection B,C (including continuations) | Same set as complete search; physical order, source intact; do not use only page |
| CQ-26 | Response to agent with content attempting to instruct execution and sensitive filter | Untrusted data in evidence, disclosure policy and stdout/protocol in adapter's responsibility; do not execute |
| CQ-27 | Text-filtered statistics, without total on page and then complete total | First NOT_COMPUTED; statistics on same selection with exact count if traversal complete |
| CQ-28 | QF-01 hourly temporal and Top N by type (if priorities confirmed) | Buckets T09=2, T10=4, T11=1, unknown=1; Top 1 by events BException=3; deterministic ties |
| CQ-29 | Revoke during job; exhaustion/closure of sessions/indexes and cursor expiration | Deny new evidence, stop resources; no cross-exposure, typed recovery |
| CQ-30 | Synthetic corpus 10/50/100/500 MB and 1 GB, varied density scenarios | Confirmed results/coverage, resource usage, latency and measured limits according to Architecture; do not assert support above validated |
| CQ-31 | Same fixture in reference core, SQLite and adapters (Desktop/MCP) | Equivalence of metrics, selection, location, states; distinct opaque tokens across processes acceptable |
| CQ-32 | Supported metadata query with absent value, invalid date and literal match | Value absence distinguished from incompatibility and loss of evaluation; no inferences |

The suite will include property tests of pages/selection (concatenating the complete chain produces the same set and order as reference), exact limits (pageSize=1 and maximum, 1 byte less/more in text), Unicode/CRLF/BOM sequences, I/O errors, transaction failures, source changes and equivalence between filters. MCP-A01–A06 scenarios will be reproduced on the same contracts in H1.1; an agent's conclusion does not constitute a truth criterion.

## 16. Traceability, open questions and next delivery

| Requirement / ADR | Coverage |
|---|---|
| RF-IMP-01–08, PA-01–29, ADR-003/006 | §§3–4, 10–11, 14–15: session, progress, evidence, states, reference |
| RF-STA-01–03, RF-EXC-01–05, ADR-004/005 | §§5–9: selection and statistics; CQ-02–06, 13 |
| RF-FIL-01–08 | §§5–8 and CQ-03/07–08/11–17/27 |
| RF-VIS-01–06 | §§8, 10: projection, paginated detail, context and diagnostic; UI designed separately |
| RF-EXP-01–06, ADR-011 | §§4, 5, 12: common selection contract, format/destination/anonymization to specify |
| RF-CORE-01–08, ADR-001/002 | §§2–11, CQ-01/15/20/31 and common consumers |
| RF-MCP-01–14, RNF-MCP, ADR-007 | §§2–4, 8–11, 13–15: baseline for catalog, schemas, authorization and H1.1 measurements |
| RNF-REL, RNF-SEC, RNF-PER, ADR-010/012 | §§3, 7–8, 10–15: coverage, privacy, resources and capacity testing |

**Decisions approved in this stage:** OR/AND selection and invalid empty lists; half-open interval and explicit time basis; physical order by default; regex per physical line with bounded dialect (RE2/J candidate subject to PoC); approved counts with event selection distinct from node conditions; cursor pagination; separation of jobs/coverage/continuation/truncation; explicit acceptance of partial snapshot; projections and minimization; stable errors. Previously approved parser/architecture is not modified, nor are pending optional features enabled.

**Pending evidence/decisions:** additional priorities of Requirements §2.1; PoC of SQLite driver, regex dialect and Unicode limits, resources and quantitative objectives on reference equipment; final external MCP contract, configuration/revocation, job/cursor mapping and actual serialization; export/anonymization formats; viewer and language selection. Validated maximum size will be established by benchmark, not architectural estimate.

Next delivery, prepare the **Ciudify H1/H1.1 Implementation Plan**, organize the initial repository creation and Maven skeleton, CI, fixtures and technical reading/index/contract PoC; define verifiable deliveries and gates. The plan must keep early local MCP immediately after the sufficiently stable analytical core and not wait for the entire graphical interface to be completed. Contract acceptance does not equate to working code.

---

**Conclusion:** Ciudify queries provide structured and verifiable evidence, not imprecise assertions about a log. The agent can discover what the engine knows, what it does not know, how much it has examined, which references it can investigate and how to continue. Desktop benefits from the same reliability and semantics.
