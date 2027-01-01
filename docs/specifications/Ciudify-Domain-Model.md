# Ciudify — Domain Model

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Document version | 0.3 |
| Date | December 31, 2026 |
| Status | Domain model approved by the owner; agent-first orientation and H1.1 incorporated |
| Baseline | Vision and Scope 0.5; Functional and Non-Functional Requirements 0.3 (approved baselines) |
| Evidence | Four samples provided by the project owner: two WildFly and two custom samples |
| Scope | Local analysis core (H1), with contracts and abstractions prepared for CLI, MCP, monitoring and remote sources |

## 1. Purpose and limits

Define the concepts Ciudify needs to analyze logs reliably and in a reusable manner. The domain model will be independent of Swing, transport mechanisms, AI providers and physical storage. Its design prioritizes investigations by an authorized agent—the primary user—through programmatic queries and MCP. Desktop must continue to offer an easy and consistent manual experience, as a consumer of the same operations, without defining the Core contract based on widgets.

This approved document defines concepts, relationships, invariants, semantics and business rules. It does not yet define final Java classes or packages, public interfaces, module structures, indexing algorithms, dependencies, MCP SDK, process architecture or visual design. Examples of types and fields are conceptual and may be adjusted during architecture design.

The vision, requirements and this domain model have been approved by the owner, who indicated that agents are the primary users and approved moving basic local MCP forward to H1.1 after the Core is stable. The specific prioritization of the extensions in requirements section 2.1 remains pending explicit confirmation unless agreed separately. It does not need to be resolved to proceed with this model.

## 2. Sample analysis

### 2.1. Methodology and scope of evidence

The complete extracted text of the assembled WildFly and custom Java samples was examined through consecutive line windows, checking continuity. Header patterns anchored to the start of the line and Java continuation patterns were tested. This public document retains only qualitative observations relevant to the domain model, not the measured properties or statistical results of the samples. The observations do not establish the actual distribution of events on a server or the accuracy of a parser that has not yet been implemented.

Local access to the bytes was unavailable; therefore, the original encoding, LF/CRLF terminators, byte offsets, hashes and binary-level truncation were not verified. The owner confirmed that fragments of several files were combined to prepare the samples; therefore, their sequence will not be interpreted as a continuous production timeline, nor will backward time jumps be attributed to the server. Original filenames, measured sizes, line and event counts, severity distributions and other quantitative findings are intentionally omitted from this public document. The examples in §2.5 are synthetic.

### 2.2. Inventory and identified headers

The preliminary analysis identified two text format families: WildFly and a custom Java application format. These informed the initial profile definitions in §2.5. The header patterns tested support those candidate definitions, but do not demonstrate that the patterns cover every production variant of WildFly or Log4j, or that every header-like line in the content is a separate event.

The presence of multiline messages and stack traces illustrates why the logical event, not the physical line, must be the unit of analysis. Synthetic fixtures will validate segmentation, including events with long continuations.

### 2.3. Observed severities

The qualitative findings support recognizing severity labels beyond the canonical set, including `WARNING` and `SEVERE`.

Initial normalization proposal: `WARNING → WARN` and `SEVERE → ERROR`, preserving the original label of each event (see approved decision DM-D02).

Synthetic fixtures must cover all six canonical levels, including TRACE and FATAL, independently of their occurrence in the samples. Any unknown severity must be accounted for without arbitrarily mapping it to one of the six levels.

### 2.4. Findings that determine the model

| Finding | Evidence from samples | Implication |
|---|---|---|
| Time appears in two formats | WildFly uses comma-separated milliseconds; the custom format uses a dot. | Independent format profile and temporal representation. |
| No explicit time zone in headers | Some stdout messages contain internal UTC timestamps with higher precision. | Do not assume UTC or replace the header timestamp with one from the content. |
| Physical order and time are not the same dimension | Samples assembled from fragments contain a backward time jump and headers with identical timestamps. The owner explained the jump by the way the sample was prepared; it is not evidence of chronological disorder on a real server. | Preserve source sequence and enable explicit temporal ordering. Repeated timestamps do not uniquely identify an event. Tolerance of disorder is a preventive capability. |
| Levels and exceptions are different dimensions | Stack traces occur in INFO and WARN; some ERROR/SEVERE events have no identified exception. | Event counts by severity separate from exception counts. |
| Nested headers and stdout messages | Another severity and/or timestamp appears in stdout messages; indented lines may match the full header form if indentation is removed. | Do not trim all lines before detecting headers. Preserve the outer header and mark ambiguity in internal candidate lines, rather than automatically inferring another event. |
| Differences in logger origin | The WildFly category may contain the literal `null`; the custom component may be a simple name. | Do not confuse a missing field, literal text, component name and qualified Java class. |
| Additional custom-format field | After the component, there is a bracket-delimited field, which may be empty or contain numeric text. The owner does not know its meaning and instructed that it be ignored. | Recognize the delimiter to separate the message, without extracting the field as functional metadata or inferring its meaning. Preserve the original header as evidence. |
| Thread labels with UUIDs | UUID-shaped strings appear within thread/message text; no explicit requestId/correlationId label was identified in the tested headers. The owner does not know their meaning and instructed that they be ignored. | Preserve the literal thread/message text; do not extract, classify, group or enable correlation filters on those UUIDs as specific identifiers. |
| Non-exception message continuations | Blocks with URLs, resource lists and other lines of text without a stack trace are observed. | General multiline event; do not reduce continuations to exceptions. |
| Diversity of exceptions | Exception declarations occur in continuations and on the header line, with standard and custom types, causes and elided frame lines. | Event extraction and exception detection as separate responsibilities. |
| Heterogeneous stack frames | Forms with module/version, library suffix, Native Method, Unknown Source; also an exception declaration without frames. | Optional structured fields and preserved original text; do not restrict to `Class.method(File.java:line)`. |
| Whitespace and blank lines | Blank lines were observed, including before the first header and within segments. | Preserve fragments and content lines, with an explicit rule for event membership. |

Preliminary pattern matching identified frame lines beginning with `at` after indentation, `Caused by:` markers and omitted-frame lines of the `... N more` form or equivalent. Recognizing these patterns alone does not establish definitive exception counts. Suppression, anomalous cycles, truncated causes and exceptions with unconventional names will be verified with synthetic fixtures. Their occurrence or absence in the samples does not determine whether such cases occur in Java applications.

### 2.5. Proposed initial format profiles

**P-WILDFLY-TEXT-1 — WildFly text header**

```text
2026-01-15 10:30:01,124 WARN  [org.example.service] (worker-1) Example message
2026-01-15 10:30:02,125 ERROR [org.example.service] (worker-1) Failed: java.lang.IllegalStateException: example
    at example.Service.run(Service.java:10)
    Caused by: java.lang.IllegalArgumentException: example
        at example.Service.validate(Service.java:20)
```

Observed structure, not the final regular expression:

```text
TIMESTAMP(comma) LEVEL [LOGGER] (THREAD) MESSAGE
```

**P-APP-TEXT-1 — Custom application header**

```text
[INFO ] 2026-01-15 10:30:01.124 [Worker] ExampleComponent [  ] - Example message
[WARN ] 2026-01-15 10:30:02.125 [ExampleWorker] ExampleComponent [ 123 ] - Example warning
java.lang.NullPointerException: synthetic example
    at example.Service.run(Service.java:10)
```

Observed structure:

```text
[LEVEL] TIMESTAMP(dot) [THREAD_OR_CONTEXT] COMPONENT [IGNORED_FIELD] - MESSAGE
```

Delimiter capture must be validated with cases involving spaces, internal delimiters, empty messages and malformed lines. The `IGNORED_FIELD` field is syntactically necessary to recognize the header, but its meaning will not be interpreted or exposed as a structured attribute/filter. Its text, including spaces and empty values, is retained in the original header. The thread context may be a logical label and not necessarily the name of a pure Java Thread; UUIDs present will be retained only within the text, without extraction as metadata.

These profiles would be the first candidate supported formats in H1. They will be selected explicitly or based on sufficiently reliable detection, with ambiguity indicated; detection will not be considered correct merely because a line contains a date or the word ERROR.

## 3. Domain design principles

1. Identify complete events first; interpret their fields and exceptions without altering the original text.
2. Decouple format, source, event model and queries. The same format may come from a local file, Docker or SSH.
3. Preserve original metadata and interpreted representations in separate fields.
4. A structured assertion must be based on log evidence or an explicit policy; distinguish absence, unknown, ambiguity and unsupported data.
5. Identifiers and references will not depend only on the timestamp or textual content.
6. The scope of every calculation, search and reference will be known: source, generation/revision, session and analysis status.
7. Do not necessarily retain all complete texts or frames in memory. The domain represents references and content reading according to needs; the architecture will determine the mechanism.
8. Core's main operations will be composable and verifiable without a GUI; agent-first means prioritizing discovery, structured/bounded results, evidence and interpretable errors. Agents will be able to move progressively from a summary to results and evidence; Desktop will reuse these operations.
9. Records are potentially sensitive and untrusted data; even a line containing instructions or commands remains evidence, not an instruction to Ciudify or an agent.

## 4. Conceptual map

The associations are conceptual. An arrow represents a relationship, not a module dependency or a final Java implementation.

```mermaid
classDiagram
    class LogSource
    class SourceRevision
    class AnalysisSession
    class LogFormatProfile
    class LogEvent
    class LogFragment
    class EventRef
    class SourceLocation
    class Severity
    class EventTimestamp
    class EventMetadata
    class ExceptionOccurrence
    class StackTrace
    class StackFrame
    class AnalysisCoverage
    LogSource "1" --> "0..*" SourceRevision
    AnalysisSession "1" --> "1" SourceRevision
    AnalysisSession "1" --> "1" LogFormatProfile
    AnalysisSession "1" --> "0..*" LogEvent
    AnalysisSession "1" --> "0..*" LogFragment
    AnalysisSession "1" --> "1" AnalysisCoverage
    LogEvent "1" --> "1" EventRef
    LogEvent "1" --> "1" SourceLocation
    LogEvent "1" --> "1" Severity
    LogEvent "1" --> "0..1" EventTimestamp
    LogEvent "1" --> "1" EventMetadata
    LogEvent "1" --> "0..*" ExceptionOccurrence
    ExceptionOccurrence "1" --> "0..1" StackTrace
    ExceptionOccurrence "0..1" --> "0..*" ExceptionOccurrence : cause or suppressed
    StackTrace "1" --> "0..*" StackFrame
    LogFragment "1" --> "1" SourceLocation
```

H1 analyzes one source per session; multiple active sessions and cross-source correlation may be evaluated later. `LogSource` describes the source, `SourceRevision` the analyzed state/generation. The model does not require a persistent backend.

## 5. Source, session and references

| Proposed concept | Data and responsibilities |
|---|---|
| `LogSource` | Logical source identity; source type; authorized label; capabilities (reading, search, following, line location, etc.) and limitations. Does not include secrets in its query representations. |
| `SourceRevision` | Identity of the generation/state of the examined data. For local files it may correspond to the file and the analysis limits; it does not imply making a complete copy. For later following, it supports new generations when the source rotates or is recreated. |
| `AnalysisSession` | ID, source/revision, format profile, analysis status, coverage, applied interpretation policy; contains the scope of the resulting events and fragments. |
| `LogFormatProfile` | Profile identity and version, family, metadata capabilities, header detection, severity rules, temporal interpretation and explicit enrichments. Contains no visual logic. |
| `EventRef` | Stable reference within the session/revision scope: opaque ID or composition of IDs and ordinal. Not formed solely from timestamp or message hash; identical events may be distinct occurrences. |
| `SourceLocation` | Location available in the source: event ordinal, inclusive physical line range for local files and, when validated, byte offsets with precise rules. For other sources some fields will have explicit absence. |

**Invariants:**

- The identity of two consecutive events identical in content or timestamp must remain distinct.
- Every reference is validated within the session and revision that issued it.
- If a source changes or becomes inaccessible, the consumer receives an invalid-reference status, partial data or a different revision; the reference is not silently resolved to a different event.
- Navigation and context order: physical read sequence of the source. Chronological order is an explicit operation only when the temporal basis supports data comparison; ties have a stable criterion.
- Access to a local source authorized by the user does not imply that all system files can be exposed to MCP. The catalog of exposed sources, transport and permissions will be specified before H1.1; new sources and extensions will be reviewed in H6.

### 5.1. Analysis coverage and status

`AnalysisCoverage` expresses what portion of the source was analyzed and the limits of the result, including where possible:

- Status: pending, analyzing, complete with respect to the agreed revision/scope, canceled, failed or partial.
- Counts of lines and recognized events, unknown levels, fragments outside events, parsing warnings and potentially incomplete events.
- Available data regarding temporal intervals and profile capabilities.
- Revisions or generations examined and, in future following, interruptions or potential losses.

A query during a partial operation must report that coverage. The term "complete" does not mean that every record ever produced by the server is known.

## 6. Log event

`LogEvent` is the fundamental unit of analysis. It contains a recognized header and its associated continuations according to the profile.

| Conceptual field | Description |
|---|---|
| `ref` | EventRef valid within its session/revision. |
| `location` | Original position and order in the source. |
| `severity` | Original and normalized level if an approved mapping exists. |
| `timestamp` | Original timestamp and interpreted representation; may be unknown. |
| `metadata` | Logger, component, thread/context label and other profile attributes. |
| `message` | Header message, distinct from continuations, preserving evidence. |
| `content` | Reference to the complete original content, header and associated lines; paginated/bounded access if large. |
| `exceptions` | Identified exception occurrences, with relationships and evidence. |
| `parseState` | Recognition and interpretation state of the event, separate from coverage of the whole session. |
| `diagnostics` | Warnings: header-like line, unrecognized metadata, potential truncation, uncertain classification, etc. |

### 6.1. Delimitation and text preservation

Proposed default rule for the samples:

1. Recognize a complete header from the start of a line according to the profile, without removing line indentation.
2. A valid header begins a new event; following lines that do not start another event are candidates for continuation of the current event.
3. Preserve blank lines, URLs, lists and content that does not correspond to a stack trace. Propose assigning them to the previous event until the next header; record separators/prefixes according to format policy to preserve content. Do not count blank lines as events.
4. Before the first header, preserve unassignable lines as `LogFragment` (e.g. prefix, separator, orphan fragment); do not invent a level/date.
5. An indented header-shaped line may be embedded content or a header affected by the capture method. Mark it ambiguous and preserve it; by default do not create an event merely after applying trim.
6. Distinguish malformed headers from ordinary continuations where there is evidence; do not discard information or assume any text containing a time is an event.
7. In H1, reaching the end of the file closes the read segment; it does not guarantee the application finished writing an exception. In H2, an open-event state will be defined to allow continuations to be incorporated without duplicating the count.

`LogFragment` represents unassigned portions of the source with location, text reference and reason/state. It is not counted as an event or hidden from the user; exports declare which fragments are included or excluded according to policy. This preserves unrecognized material without presenting misleading statistics.

The default mode must be conservative; profiles and future tests may justify more specific rules. Restoration of exact text requires validating terminators, encoding and offsets at the parser stage.

### 6.2. Synthetic example

```text
2026-01-15 10:30:01,000 INFO  [example.App] (worker-1) Started
2026-01-15 10:31:02,000 WARN  [example.App] (worker-1) Operation failed
java.lang.IllegalStateException: simulated error
    at example.App.run(App.java:10)
    Caused by: java.lang.IllegalArgumentException: invalid input
        at example.App.validate(App.java:20)
2026-01-15 10:31:02,000 INFO  [example.App] (worker-2) Resources:
    resource-A
    resource-B
```

Result: 3 events (2 INFO, 1 WARN), not counting continuations. The WARN has a primary exception with a cause; the last INFO has multiline content without an exception. Two events share a timestamp but have different references.

## 7. Severity, time and metadata

### 7.1. Severity

`Severity` as a concept preserves:

- `rawLevel`: literal value from the header (e.g. WARNING, SEVERE).
- `normalizedLevel`: TRACE, DEBUG, INFO, WARN, ERROR, FATAL or UNKNOWN/unrecognized state when the policy does not define a mapping.
- `mappingProfile`: applicable interpretation policy when necessary to reproduce statistics.

Proposed initial mapping:

| Original value | Normalized value |
|---|---|
| TRACE | TRACE |
| DEBUG | DEBUG |
| INFO | INFO |
| WARN, WARNING | WARN |
| ERROR, SEVERE | ERROR |
| FATAL | FATAL |
| Others | UNKNOWN / unmapped |

Level statistics use normalized values by default and allow querying the distribution of original labels. If the message of an INFO event contains another level word, e.g. stdout containing an internal DEBUG, its header severity will not be automatically reinterpreted. Any processing of embedded logs will require a different, explicit strategy.

### 7.2. EventTimestamp

Header time is represented by separating:

| Property | Semantics |
|---|---|
| `rawText` | Exact string from the header. |
| `localDateTime` | Interpreted local date/time if valid. |
| `precision` | Granularity present in the source (milliseconds in both observed headers). |
| `offsetOrZone` | Explicit offset/zone or authorized/configured context; may be absent. |
| `instant` | Absolute representation only when conversion is unambiguous and traceable. |
| `interpretation` | Parsing state and provenance of the zone, if provided by source or configuration; possible ambiguities. |

Proposed rules:

- Interpret both observed formats as civil date/time without a zone indicated in the header. Do not automatically apply the zone of the analyzing machine or obtain it from another embedded message.
- Allow temporal filtering and grouping on local time of a single source, declaring that basis. Do not present local times of sources with different unknown zones as comparable instants.
- When zone configuration is approved, identify that interpretation and preserve the original literal; handle daylight saving anomalies according to explicit policy.
- Unrecognized date/time remains unknown; it is not assigned to an arbitrary interval.
- Never use the date as the unique identity of an event. Do not automatically sort the text view by date if the file is out of order.
- Interval criteria (a start-inclusive, end-exclusive range is proposed) and granularity comparisons will be approved with the query specification.

### 7.3. EventMetadata

| Metadata | WildFly | Custom | Proposed representation |
|---|---|---|---|
| Logger/category | Bracketed field | May not exist as such; separate component | Optional attribute with original literal. The text `null` is preserved and not transformed without a policy. |
| Thread/context | Parenthesized field | Bracketed field | Textual label; does not presume thread class or identity. |
| Component | Not always explicit | Field before the final bracket | Optional textual attribute. May be a simple name, not an FQN. |
| Additional field without semantics | Not applicable | Empty or numeric final bracket | Ignored as domain metadata by the owner's decision; remains in original text and may contain sensitive information. |
| Class/package | May be in logger, frames or message | May be in component, frames or message | Structured field when known, or explicit textual search; do not infer incorrectly. |
| RequestId/correlationId | Not explicit in observed headers | UUID in certain texts, meaning unknown | Do not extract UUIDs or assign semantics to them. A correlation identifier will be added only when an explicit and approved format provides it. |
| Other | Specific messages and fields | For example, HTTP access text | Typed extensions with evidence provenance when agreed; do not parse all arbitrary messages. |

For supported metadata, the model will distinguish a field absent from the format, an empty field and a field that cannot be interpreted. It will not create structured attributes for fields that have been decided to be ignored. The original header, thread and message text may contain personal/confidential identifiers: it is preserved locally according to permissions, but not returned unnecessarily in MCP summaries. An unlimited map of objects of any type is not proposed as an external contract; an extensible attribute catalog and its semantics will be documented.

## 8. Exceptions: occurrences, relationships and stack traces

### 8.1. Concepts

| Concept | Responsibility |
|---|---|
| `ExceptionType` | Textual identity of the class reported by the evidence, preferably a qualified name. Do not load the class through reflection, require its availability on the classpath, or require the English suffix Exception/Error. When only a simple name is known, preserve that limitation. |
| `ExceptionOccurrence` | Instance of an exception reported by an event, with ID within it, type if recognized, message, location/evidence, detection state and relationship to another occurrence. |
| `ExceptionRelation` | PRIMARY (reported root), CAUSED_BY, SUPPRESSED or UNKNOWN/independent relationship according to evidence; modeled as a directed edge, with no cycles accepted as a correct tree. |
| `StackTrace` | Representation of the block associated with an occurrence: recognized frames, elided frame markers, uninterpreted lines and reference to the full text. May be absent or incomplete. |
| `StackFrame` | Original stack line and optional metadata: class, method, module/version, file/line, Native Method, Unknown Source and library suffixes. |
| `ExceptionMention` (conceptual) | Type name mentioned in text without sufficient evidence of a reported exception. May be useful for search, but is not automatically counted as an occurrence. |

```mermaid
classDiagram
    class LogEvent
    class ExceptionOccurrence {
      occurrenceId
      type
      message
      evidence
      recognitionState
    }
    class ExceptionType
    class StackTrace
    class StackFrame
    class ElidedFrames
    LogEvent "1" --> "0..*" ExceptionOccurrence
    ExceptionOccurrence "1" --> "0..1" ExceptionType
    ExceptionOccurrence "1" --> "0..1" StackTrace
    ExceptionOccurrence "0..1" --> "0..*" ExceptionOccurrence : causedBy / suppressed
    StackTrace "1" --> "0..*" StackFrame
    StackTrace "1" --> "0..*" ElidedFrames
```

An event may contain zero, one or multiple independent exception declarations and/or cause/suppression graphs. The same type may appear multiple times. Position and relationship are preserved; do not deduplicate by class name or message.

**REPORTED ROOT** means the outer exception presented by the log. **DEEPEST OBSERVABLE CAUSE** is the last node in an explicit CAUSED_BY chain. Neither label in itself certifies the actual cause of the incident; there may be multiple chains, truncations or suppressions. Actors and agents must obtain evidence, not an invented diagnosis.

### 8.2. Preliminary recognition rules

- An exception may appear within a header (e.g. after a message) or in a separate continuation. Context, syntax, markers and frames are used; merely detecting any class token whose name ends in Exception is not enough.
- Custom classes without a standard English suffix and declarations without frames were observed. Recognition is not restricted to a fixed list of known exceptions, nor is a stack trace required when there is sufficient evidence of a reported declaration.
- `Caused by:` and `Suppressed:` are candidate relationship markers. The hierarchy uses stack trace structure/indentation and context, not simply line order.
- Indented `at` may be a frame. Known components are structured where possible; if a frame format is not recognized, the line is preserved.
- `... N more` and variants declare shared/omitted frames; preserve the count and literal where possible. Do not invent frames or reconstruct an unavailable trace.
- A line that only names a class may be a mention; it does not always equal an exception. If evidence is ambiguous, indicate the recognition degree/state and avoid false statistics.
- INFO/WARN events are analyzed for exceptions in the same way as ERROR/FATAL events. Severity and exception-type filters are independent.
- For headerless fragments or cut-off stack traces, preserve evidence and declare incompleteness. Do not associate them with a nonexistent event.

The extractor must not derive exception relationships solely from whether the log severity is ERROR, or turn free text into instructions for an agent.

### 8.3. Approved counting policy

The sample confirms the need to separate three dimensions:

| Metric | Definition | Usefulness |
|---|---|---|
| **Events with identified exceptions** | Number of distinct events with at least one recognized occurrence. | Overall frequency without inflating counts due to nested causes. |
| **Events by exception type** | For each type, number of events containing at least one occurrence of that type, even if it appears more than once. | Proposed default indicator for statistics and Top N types; helps locate events containing the type. |
| **Occurrences by type** | Number of recognized exception nodes of that type, including primary exceptions, causes and suppressed exceptions. | Detailed diagnosis of duplicates, chains and frequency within an event. |

In addition, distribution by relationship (primary, cause, suppressed, indeterminate when applicable) can be queried. Results must declare the count mode. **The sum of events by type does not equal the overall total of events with exceptions**, because one event may belong to several types. Do not count frames, message lines, omission markers or ambiguous mentions as new occurrences.

**Events by type** is selected as the default metric for queries, views and Top N when available, exposing occurrences by type as an additional metric, with the option to filter only primary exceptions or causes when within the approved scope. This distinction will also be useful for MCP: an agent must know which metric it is comparing.

#### Synthetic acceptance example

| Event | Severity | Identified occurrences |
|---|---|---|
| A | ERROR | `OuterException` (primary) → `CauseException` (cause) |
| B | WARN | `OuterException` (primary) → `CauseException` (cause), `CauseException` (suppressed) |
| C | INFO | No exceptions |
| D | ERROR | No exceptions (message only) |

Results:

| Metric | Result |
|---|---|
| Total events | 4 |
| Events by level | ERROR = 2, WARN = 1, INFO = 1 |
| Events with identified exceptions | 2 |
| Events by type | OuterException = 2; CauseException = 2 |
| Occurrences by type | OuterException = 2; CauseException = 3 |
| Total occurrences | 5 |
| Events containing causes of type CauseException | 2 |

The filter by `CauseException` retrieves A and B once each, even though B contains two occurrences of that type. An agent can obtain the list of occurrences within B if it needs the details.

Qualified names distinguish two identically named classes in different packages. If only a simple name is known, it is identified as unqualified; it is not automatically merged with a qualified class.

## 9. Queries, statistics and export

### 9.1. Conceptual query model

The domain will provide read operations independent of source and UI. The following concepts are proposed:

| Concept | Semantics |
|---|---|
| `QueryScope` | Source/revision, session, analyzed data interval and coverage; bounds the operation. |
| `EventFilter` / `LogQuery` | Levels, exceptions, text/regex, temporal range, logger, thread and other supported metadata. Explicit, verifiable criteria. |
| `QueryOrder` | Source order by default; temporal order or other criteria only when supported by Core, with stable tie-breaking. |
| `PageRequest` | Limit and continuation/page reference, associated with scope and order; does not require a specific cursor technique. |
| `QueryResult<T>` | Structured results, coverage, scope, applied filters, computation mode, warnings and continuation/completeness state. |
| `EventSummary` | Lightweight representation: reference, relevant date/severity/metadata, bounded excerpt and exception indication; does not require returning the full text. |
| `EventDetails` | Detail retrieved from a reference, with metadata, location, evidence and bounded/paginable content when exceeding the limit. |
| `ContextWindow` | Previous/next events in source order, bounded and traceable. A filter can select the initial reference while the context still indicates which surrounding events do not match. |
| `QueryError` | State distinguishable by consumers: invalid argument, unsupported field/operation, invalid reference, unavailable source, cancellation, limit or lack of authorization. |

Proposed filter semantics:

- Selections within a dimension (e.g. ERROR or WARN) are combined by OR.
- Different dimensions (level and exception type and text, for example) are combined by AND.
- Type selection includes recognized occurrences according to policy; it may restrict the relationship when that capability is implemented.
- Text/regex on content may match a continuation and retrieves the complete event as a unit.
- A field unsupported by the format does not mean "zero matches." The operation reports its incompatibility; a valid query with no matches returns an empty result.
- The user/consumer must be able to query statistics for both the entire analyzed coverage and the filtered subset, indicating which.

The query selects events: even if there are multiple matches per event, the event appears once. Occurrence results are a separate query. Stable order and scope across pages are recommended; when a source changes, do not silently mix pages from different revisions.

### 9.2. Domain statistics

| Conceptual result | Includes |
|---|---|
| `SeverityStatistics` | Total recognized events, normalized counts and counts by original label, UNKNOWN, scope and coverage. |
| `ExceptionStatistics` | Events with exceptions, events by type, occurrences by type, relationships and declared counting policy; uncertain classification is declared separately. |
| `TemporalStatistics` | Interval, granularity and temporal basis, events by period and uninterpretable temporal data. Delivery in H1 depends on the approved prioritization. |
| `MessageStatistics` | Top N by exact message or explicit grouping rule, without inventing semantic similarity. Proposed future extension. |
| `SourceQualityStatistics` | Recognized headers/events, fragments, warnings, scope and analysis status. Do not confuse fragments with UNKNOWN-severity events: the latter do have a recognized header. |

Unit, filters, coverage and mode will be documented for each calculation. Do not present an estimate as exact or a partial result as complete.

### 9.3. Transformation

`ExportSelection` describes selected events and export scope; the transformer reuses exactly the Core query criteria rather than applying filters to lines independently.

- Log/text content: preserve continuations, source order and delimitation, subject to the separator/fragment policy; anonymization is an explicit transformation and is not equivalent to a faithful copy.
- JSON/JSONL: represent events, available metadata, exception/location, source within the permitted scope and state. Final schema pending.
- CSV: metadata/summaries, not a replacement for multiline content.
- Keep the source unchanged and manage output/destination separately. The result exposes count, scope and limitations.
- Complete data is retrieved and exported incrementally or in a bounded manner as needed, without requiring an agent or view to consume all text.

## 10. Adaptation to agents through MCP

**Agent-first design from H1:** agents are the primary consumers; Core must be able to execute and validate this sequence without a graphical environment:

```mermaid
sequenceDiagram
    participant A as Programmatic consumer
    participant C as Ciudify Core
    A->>C: Discover capabilities and authorized source
    C-->>A: Format, coverage, supported metadata
    A->>C: Query scope statistics
    C-->>A: Counts and metric policy
    A->>C: Search events with filters and limits
    C-->>A: Summaries, references, continuation
    A->>C: Retrieve event details
    C-->>A: Evidence, exception, location, state
    A->>C: Retrieve bounded context
    C-->>A: Surrounding events and limits
```

This sequence will be checked with a test consumer in H1; in H1.1 an operational local MCP server will adapt these operations with authorization, limits and discovery capability. H6 will consolidate and extend the adapter. Neither an SDK nor an MCP server is required to implement the model, and Core will not depend on them.

### 10.1. Synthetic example of a structured result

The following JSON illustrates semantics; it is not an approved schema. It contains no data from real files.

```json
{
  "scope": {
    "sourceRef": "source-example",
    "revisionRef": "revision-1",
    "sessionRef": "session-1",
    "coverage": "COMPLETE_FOR_ANALYZED_REVISION"
  },
  "query": {
    "normalizedLevels": ["WARN", "ERROR"],
    "exceptionTypes": ["java.lang.IllegalArgumentException"]
  },
  "statistics": {
    "matchedEvents": 2,
    "countMode": "DISTINCT_EVENTS"
  },
  "events": [
    {
      "eventRef": "event-example-1",
      "sourceLocation": {"startLine": 20, "endLine": 28},
      "severity": {"raw": "WARNING", "normalized": "WARN"},
      "timestamp": {"raw": "2026-01-15 10:30:01,124", "zoneKnown": false},
      "excerpt": "Synthetic error summary",
      "exceptionTypeRefs": ["java.lang.IllegalArgumentException"]
    }
  ],
  "page": {
    "returned": 1,
    "hasMore": true,
    "continuation": "opaque-continuation-example"
  }
}
```

In a real result, unknown, unsupported or limit-excluded fields will be declared according to the contract; IDs, timestamps and exception classes will not be invented. The agent can request another event or context by reference instead of receiving the entire file.

### 10.2. Evidence, minimization and limits

- The query representation does not require exposing absolute paths, users, application identifiers or complete messages when they are unnecessary. Sensitive metadata is subject to authorization and minimization policy.
- MCP tools will offer only fields and operations supported by Core and the enabled source. An unavailable capability is declared as such.
- In large responses, limits apply to events, bytes and resources; truncation is not hidden. For a large event, a bounded portion can be requested and continued according to capabilities.
- The client interprets structured errors to correct arguments or stop; it should not depend on parsing decorative UI text.
- Content, including a stack trace with text resembling an instruction, is untrusted data. Commands are not executed, permissions are not elevated and arbitrary sources are not opened from a record.
- An AI diagnosis must be supported by verifiable references. Ciudify supplies observations and evidence, not guarantees about conclusions of external models.

## 11. Test cases derived from the model

The following cases are synthetic fixtures required to validate the future parser/model; real organization files will not be copied into the public repository.

| ID | Case | Expected result |
|---|---|---|
| MD-01 | Standard WildFly header with several levels | One event per header, extraction of timestamp, logger, thread and message. |
| MD-02 | Custom header with empty and numeric additional field | Correctly recognize delimiters and message; preserve original header without extracting the field as metadata, user ID or filter. |
| MD-03 | WARNING, SEVERE, TRACE, FATAL and unknown label | Preserve originals; apply approved policy; separate UNKNOWN if no mapping. |
| MD-04 | Timestamp with comma/dot, equal timestamp, backward time jump and absent zone | Interpret format; unique references, stable physical order, explicit unknown zone. |
| MD-05 | INFO containing internal timestamp/DEBUG; indented header-shaped line | Preserve outer severity, distinguish embedded content and indicate ambiguity. |
| MD-06 | Multiline message without exception (lists, URLs, blank lines) | One event and preserved content, zero recognized occurrences. |
| MD-07 | ERROR without exception and INFO/WARN with exception | Independent severity and exception statistics. |
| MD-08 | Exception declaration within header and in continuation; without frames | Detect according to evidence, preserve location. |
| MD-09 | Exception with custom name without English suffix; identically named simple and qualified names | Do not restrict by suffix; do not confuse ambiguous identities. |
| MD-10 | Chain of three causes, suppression, repeated type | Preserve relationships and distinguish events by type from occurrences by type. |
| MD-11 | Frames with modules/versions, library suffix, Native Method, Unknown Source and elision | Available metadata and original text preserved; no fabricated frames. |
| MD-12 | Initial stack trace fragment, malformed line and incomplete ending | Explicit fragments/warnings and coverage; no invented events. |
| MD-13 | Filter match in continuation and multiple occurrences of same type | Select the event once; details of all occurrences. |
| MD-14 | Ordering, pagination, detail and context in large fixture | Bounded results without undue duplication and with verifiable references. |
| MD-15 | File modified after issuing references and cancellation during analysis | Do not resolve reference to another event; partial or invalid state. |
| MD-16 | Reuse filters in statistics and export | Consistent sets, complete events, intact source. |
| MD-17 | Explicit correlation field from approved profile vs. UUID in text without semantics | Query only by known attribute when supported; do not extract or attribute specific identity to an arbitrary UUID. |
| MD-18 | Log content that resembles an instruction or contains sensitive data | Treat it as evidence; do not execute or expose data outside the authorized scope. |
| MD-19 | Reading without Swing using a test consumer | Summary → search → detail → context, with the same result as the Core used by Desktop. |
| MD-20 | Encodings, LF/CRLF, file without trailing newlines, multibyte characters | Validate delimitation, location and text retention at parser specification stage; not guaranteed by textual analysis of samples. |

## 12. Approved decisions and open questions

### 12.1. Domain decisions approved after reviewing the samples

| ID | Decision | Recommendation | Status |
|---|---|---|---|
| DM-D01 | Initial profiles | Textual WildFly and observed custom profile. Build fixtures and validate header variants before implementing the final parser. | Approved as a domain rule |
| DM-D02 | Level normalization | WARNING → WARN; SEVERE → ERROR; preserve original labels and UNKNOWN. | Approved as a domain rule |
| DM-D03 | Unit of analysis | Logical event with header and continuations, separate fragments; stable source order. | Approved; refine in parser |
| DM-D04 | Exception metrics | Total events with exceptions; events by type as initial ranking; occurrences by type and relationships as complementary metrics. | Approved as a domain rule |
| DM-D05 | Temporal normalization | Preserve literal and local date/time; do not infer zone, use absolute instant only with unambiguous interpretation. | Approved as a domain rule |
| DM-D06 | Profile metadata | Explicit, extensible format attributes with provenance; ignore additional field as metadata and do not extract UUIDs without known meaning. Preserve original text. | Owner decision |
| DM-D07 | Event references | Identity in session/revision and source order; timestamp and message are not unique keys. | Approved as a domain rule |
| DM-D08 | MCP preparation | Agent-first: structured, progressive and bounded queries from H1; local MCP in H1.1 and consolidation in H6. | Approved by the owner |
| DM-D09 | Indented headers and nested content | Do not split after removing indentation; preserve and indicate ambiguity. Review with additional real cases if indentation results from concatenation/extraction. | Approved; validate edge cases |

### 12.2. Owner clarifications (December 30, 2026)

- Additional field and UUIDs: unknown meaning deliberately excluded from semantic interpretation. Ciudify does not need to know it to delimit and analyze events. Original text is preserved, but no filters/IDs are created from these data.
- Chronology: the samples were constructed from fragments of different files; the observed sequence does not demonstrate disorder in the original logs. Preserve tolerance of non-chronological order as a design property and preventive test.
- Capacity: the owner's typical files are under 100 MB; to date, the owner has not had to analyze a 100 MB file. The owner requested consideration of files up to 1 GB if feasible.

### 12.3. Capacity target and consequences for the model

The desired 1 GB target was recorded in RNF-PER-01 of the requirements specification and remains in version 0.3. This size has not been demonstrated and is not a current guarantee. To make it feasible, the model will preserve locations/references to text, separate metadata from full content when applicable, and allow incremental reading and bounded retrieval. It does not assume that all events, lines and stack frames remain in memory simultaneously or yet fix an indexing technique.

During architecture design, proposed synthetic scales of 10 MB, 50 MB, 100 MB, 500 MB and 1 GB will be evaluated, with various event counts and stack trace proportions. Measure analysis time, peak memory, temporary space, query and viewer latency, export and cancellation. Quantitative targets must be defined for reference hardware before accepting a support guarantee. There is no need to obtain large confidential or real files.

### 12.4. Decisions still open

- Refine and validate the already approved domain decisions (table 12.1) in the parser specification and tests; no new model approval is required.
- Confirm the requirements priorities table 2.1 (hourly/daily statistics, Top N exceptions, class/package/requestId search when available and saved filters in H1; Top N messages and full sessions later).
- Define performance thresholds and storage/indexing/viewer architecture at the technical stages.

It is not necessary to obtain every production variant; the model has already been approved. Before the final parser, additional or synthetic cases of TRACE, FATAL, Suppressed, atypical headers and delimiters, initial content without a header, encoding changes and time zones will be useful.

## 13. Requirements traceability

| Group | Supporting elements |
|---|---|
| RF-IMP | LogSource, SourceRevision, AnalysisSession, LogFormatProfile, LogEvent, LogFragment, SourceLocation, AnalysisCoverage |
| RF-STA | Severity, EventTimestamp, statistics by scope and coverage status |
| RF-EXC | ExceptionType, ExceptionOccurrence, ExceptionRelation, StackTrace, StackFrame, counting criteria |
| RF-FIL and RF-VIS | LogQuery, EventRef, EventSummary, EventDetails, ContextWindow, metadata and access to original content |
| RF-EXP | ExportSelection and shared query, fragments and full content |
| RF-SES | Session and revision identity/scope; specific persistence pending |
| RF-CORE, RF-MCP, RNF-MCP | QueryScope, QueryResult, errors, capabilities, references, pagination, provenance, coverage |
| RF-LIVE, RF-DOC, RF-SSH, RF-GW | Source abstraction, revision/generation, capabilities, coverage and access limits |
| RNF-PER, RNF-REL, RNF-SEC, RNF-ARC | Referenced content, no indiscriminate loading, consistency, minimization and Core isolation |

## 14. Next step

With the domain model approved:

1. Prepare the parser specification and initial format rules with synthetic fixtures and specific expectations.
2. Design architecture and ADRs: boundaries between Core, sources, profiles, queries, transformation and adapters; do not create infrastructure prematurely.
3. Establish text representation, positions, indexing and benchmarks; evaluate the viewer component.
4. Prepare the MVP implementation plan in stages, including contract tests without a graphical interface; once the analysis core is stable, deliver basic local MCP H1.1 and validate agent investigations. Desktop and CLI rely on the same operations.

Architecture must respect domain invariants. Future behavior will be validated with reproducible tests, not merely regular-expression matches on these samples.

---

**Conclusion:** the four samples justify a clear separation between event, format, metadata, exception, source reference and query. Ciudify will be able to offer dependable statistics to a developer and reusable, bounded and traceable evidence to an AI agent without turning analysis into a massive text-reading exercise.
