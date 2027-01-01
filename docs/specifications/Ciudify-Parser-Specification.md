# Ciudify — Log parser specification (H1)

| Identification | Value |
|---|---|
| Product | Ciudify — Runtime Activity Analyzer |
| Document version | 0.2 |
| Date | December 31, 2026 |
| Status | Approved by the project owner on December 31, 2026; basis for future implementation |
| Reference documents | Vision and Scope 0.5; Functional and Non-Functional Requirements 0.3; Domain Model 0.3 (approved) |
| Milestone | H1: local analysis core; prepares H1.1 basic local MCP |
| Guiding principle | **Agent-first**: reusable, reliable, traceable and efficient analysis contracts for AI agents |

## 1. Purpose and scope

Define how Ciudify converts a textual log source into events, fragments, metadata, exception occurrences, relationships and queryable evidence. The parser is the common foundation for statistics, filters, visualization, export, CLI and MCP. It will have no dependencies on Swing, an AI model, the MCP SDK or a specific server or container.

AI agents are the primary users. Therefore, the parser must prioritize deterministic decisions, structured warnings, explicit semantics, provenance and selective retrieval by reference. Desktop must remain easy to use and will consume the same information. No different rules will be designed for the graphical interface and MCP.

This specification puts the decisions of the approved domain model into concrete terms, with initial profiles derived from the four samples and synthetic acceptance cases. It leaves the Maven module structure, definitive Java interfaces/classes, storage and index implementation, design of external MCP contracts, visual component, resource configuration and quantitative performance objectives to architecture.

### 1.1. Included

- Incremental reading of static local files in two observed text profiles.
- Format recognition, event and continuation delimitation; explicit handling of fragments and ambiguous or malformed headers.
- Extraction of timestamp, severity, category/logger, component, thread and message when supported.
- Normalization of severity and date/time without inventing zones or fields.
- Extraction of exception occurrences, causes, suppressed exceptions, stack frames and elision markers with recognition status.
- Preservation of original content and location; physical order and stable references within source/revision and session.
- States and diagnostics usable by programmatic consumers; exact statistics over an explicit scope.
- Test cases for the parser, events, exceptions, contracts and capacity, preparing the subsequent H1.1 local MCP.

### 1.2. Not included

- Implementation of Desktop, CLI or MCP server in this document; no contract requires a graphical environment.
- Active following and rotation (H2), Docker (H3), SSH (H4), full CLI (H5), MCP expansion (H6), Gateway (H7).
- General parsing of any WildFly, Log4j, syslog or JSON configuration; heuristic autodetection of business fields without approved semantics.
- Semantic classification of the actual cause of an incident, AI grouping of messages, command execution or sending logs to external services.
- Guarantee of analyzing 1 GB before reproducible testing. This remains a desired capacity objective, not a measured result.

## 2. Evidence and domain decisions

### 2.1. Samples studied

The reviewed samples informed two candidate text profiles: `P-WILDFLY-TEXT-1` for WildFly and `P-APP-TEXT-1` for the custom Java application format. This public specification preserves qualitative findings only; original sample names, sizes, line counts, header counts and other measured results are intentionally omitted.

The owner assembled the samples from fragments of different files. They do not necessarily represent the original chronological sequence or a complete production log. The prior analysis examined the full extracted text; encoding, line terminators, binary offsets and behavior on large logs were not verified. The preliminary observations are not evidence of a parser implementation. Real samples will not be included in the public repository; all fixtures will reproduce only their structures with synthetic data.

Representative findings: WARNING/SEVERE levels; timestamps with comma and period; ignorable fields in the custom format; UUIDs of unknown semantics; indented apparent headers; embedded levels and timestamps in stdout; non-exception continuations; exceptions appearing at INFO/WARN; exception declarations without frames; nested causes, frames with modules/versions and elisions.

### 2.2. Applicable decisions

| ID | Technical decision in this specification |
|---|---|
| PAR-D01 | Deterministic interpretation through identified and versioned profiles; explicit selection or conservative detection. |
| PAR-D02 | An event is delimited by a complete profile header, anchored at the true start of the line. Indentation is preserved. |
| PAR-D03 | Unrecognized text and anomalies are preserved as fragments/diagnostics; they are not converted into invented events. |
| PAR-D04 | WARNING → WARN, SEVERE → ERROR; preserve original labels and UNKNOWN. |
| PAR-D05 | Separate local and literal timestamp; without a zone, there is no absolute Instant. File order by default. |
| PAR-D06 | Semantically ignore the additional bracketed field and UUIDs present in the thread/message; preserve original text, do not create correlation IDs. |
| PAR-D07 | Extract exceptions and relationships through structural evidence; distinguish declarations, mentions and ambiguous cases. |
| PAR-D08 | Default frequency: distinct events by type; occurrences by type and relationships as additional metrics. |
| PAR-D09 | Reproducible references and positions for a data revision; selectively retrievable content. |
| PAR-D10 | Incremental processing, explicit limits, cancellation and partial states; designed to evaluate 1 GB. |
| PAR-D11 | Core contracts geared towards programmatic consumers, with typed diagnostics, coverage and evidence; early H1.1 MCP adapts the core. |

Implementation decisions prioritize the agent-first approach; parsing and counting are not delegated to an AI model. If ambiguity cannot be resolved with evidence, communicating it is preferable to returning a misleadingly accurate diagnosis or count.

## 3. Conceptual parser contract

The following names are behavioral contracts, not definitive Java signatures or JSON/MCP schemas.

### 3.1. Input

| Concept | Required data |
|---|---|
| Authorized source | Logical identity, source revision and reading medium. For H1, a read-only local file. |
| Format profile | ID/version or automatic detection request. |
| Reading configuration | Selected encoding, detection mode, resource limits, optional explicit time zone policy. |
| Session/operation | Reference scope, state, progress channel, cancellation request. |

The parser does not open arbitrary paths specified by log content. An acquisition/authorization layer resolves the source before providing the input for reading. A path entered by a manual user does not constitute permission to share it with an agent.

### 3.2. Output

| Concept | Semantics |
|---|---|
| Recognized event | Reference, position, raw/normalized severity, timestamp/state, metadata, text reference, exception classification, warnings. |
| Fragment | Preserved source range not assigned to a valid event; explicit reason. |
| Diagnostic | Stable code, scope/position, category, indication of effect on coverage or accuracy, recovery information when appropriate; optional readable message. |
| Coverage | Session state, line/record/fragment counters and range of data actually analyzed. |
| Capabilities | Recognized profile and available fields/queries; do not confuse an absent profile field with an empty search result. |

Incremental publication may feed an index, statistics and queries. Desktop and MCP must not interpret visualization text to reconstruct the results. Architecture will determine whether outputs are published through an iterator, result stream, callbacks, temporary repository or another mechanism.

### 3.3. Invariants

1. Every line/segment of processed coverage belongs to an event or fragment, except for the identified technical BOM bytes; none is counted twice.
2. A recognized event is not split on finding text resembling a severity, timestamp or exception within the message.
3. Source order is stable, even with repeated timestamps or timestamps that go backwards. A reference is not derived exclusively from date, text or severity.
4. Original content is not modified. Normalization is interpreted metadata, not silent rewriting.
5. Event and exception statistics are independent and relate to explicit coverage and filters.
6. Cancellation, modified source, ambiguous format, limit or error do not silently become complete success.
7. Logs are considered potentially sensitive and untrusted data. Instructions present in them are not executed.
8. Given the same profile/version, policies and stable revision, results must be reproducible regardless of the client.

## 4. Physical reading, encoding and location

### 4.1. Initial encoding policy

- **Strict UTF-8** will be the default in H1; accept a UTF-8 BOM only at the beginning of the source. The BOM is treated as technical reading metadata, not header text; record the byte position preceding the first line when applicable.
- Allow explicit selection of ISO-8859-1 and Windows-1252 as proposed alternatives for legacy text, subject to validation. Do not automatically infer a different encoding from a few bytes.
- If an invalid sequence for the selected encoding or a BOM of an unsupported encoding is found, stop text analysis at the safe boundary and report the coverage state and reading/encoding error. Preserve authorized access to the original and offer reanalysis with a compatible encoding; do not replace damaged bytes without warning.
- UTF-16/UTF-32 and other unevaluated multibyte encodings are outside the initial profile. Any extension must validate offsets, delimiters and export.
- Do not normalize accents, spaces, capitalization of the message or line terminators as part of parsing.

The policy proposes an explicit initial set; it does not certify the encoding of the samples. The decision avoids inconsistent results between an agent and Desktop.

### 4.2. Lines and positions

Accept LF, CRLF and a final line without a terminator. An isolated CR will be treated as content unless a future profile defines another policy. In the logical view, separate text from the line ending; in evidence, preserve original bytes/terminators when available. Do not create a fictitious empty line after the last delimiter.

| Field | Proposed convention |
|---|---|
| `startLine`, `endLine` | 1-based, inclusive, corresponding to physical lines of the analyzed revision. |
| `startByte`, `endByteExclusive` | 0-based, half-open range in the original file; includes the terminator of the last line, if any. Do not use a String UTF-16 index as a file offset. |
| `sourceOrdinal` | Sequence of recognized events, unique within revision/session. Fragments have an independent location. |
| `eventRef` | Opaque reference or composition of revision/session and ordinal; validated before retrieving content. |

Use quantities/offsets capable of representing sizes above 2 GB (e.g. long in Java), even though the initial objective is 1 GB. Avoid designing an artificial int limit. Physical offsets may be absent in future sources. For any offset provided, its correspondence to actual content must be validated.

Synthetic UTF-8 example: bytes corresponding to `a\r\nb\nç` (a, CR, LF, b, LF, two UTF-8 bytes for ç). The physical lines occupy ranges [0,3), [3,5), [5,7). Reading the last two lines retrieves the range [3,7). This case constitutes a location test, not a header fixture.

### 4.3. Revision and source change

Acquisition estimates or establishes a verifiable revision identity and checks for source changes during reading and before retrieving content. Copying the entire file is not required. Size and modification date will not be assumed to constitute cryptographic proof of identity; the verification strategy will be decided in architecture. If the revision cannot be respected, invalidate references or mark coverage as partial, rather than silently resolving references to new content.

H1 analyzes static files. Following active files, increments, rotations and generations will be defined in H2; the revision and event contract allows that evolution without implementing it ahead of time.

## 5. Format profiles

### 5.1. Grammar conventions

- `HWS`: one or more horizontal spaces/tabs; excludes line breaks.
- `LEVEL`: textual level identifier beginning with letters and followed by characters allowed by the profile (letters, digits, hyphen or underscore). Known labels are normalized using a language-independent rule.
- `TIMESTAMP`: civil date/time structure with a 4-digit year, two-digit month/day and hour/minute/second, separated according to the profile, and three digits of milliseconds. Strict calendar validity is checked after recognizing the structure.
- Header text must begin at column 1 after removing only a BOM at the beginning of the source.
- Field delimiters belong to the grammar; messages may contain arbitrary spaces, colons, brackets, parentheses, levels or timestamps. An empty message is valid if the header is complete.
- Do not use a regular expression on the entire file or patterns with unbounded backtracking. Prefer prefix and delimiter analysis with deterministic scanning within a controlled length.

The grammar describes only the initially supported variants. Compatibility with all configurable logging patterns is not promised.

### 5.2. P-WILDFLY-TEXT-1

**Family:** textual WildFly format observed in the two server samples.

```text
TIMESTAMP_COMMA HWS LEVEL HWS "[" LOGGER "]" HWS "(" THREAD ")" [HWS] MESSAGE
```

Synthetic example:

```text
2026-01-15 10:30:01,124 WARN  [org.example.service] (worker-1) Operation failed
2026-01-15 10:30:02,125 SEVERE [null] (worker-2) Failure without throwable
2026-01-15 10:30:03,126 INFO  [stdout] (worker-3) 2026-01-15T14:30:03.126123Z DEBUG Embedded text
```

| Field | Extraction |
|---|---|
| timestamp | Textual `yyyy-MM-dd HH:mm:ss,SSS`; see §7. |
| rawLevel | Level token, without separator spaces. |
| logger | Text between brackets; preserve the literal `null` as text, do not infer absence. |
| thread | Text inside parentheses; preserve label, without inferring business structure. |
| message | Text after the thread's closing delimiter and header separator; can contain embedded records. |

The logger delimiter is the closing bracket and the thread delimiter is the closing parenthesis according to the observed profile. To avoid ambiguous segmentation, the initial profile does not assume that logger or thread names can contain their escaped closing delimiters. If an unresolvable variant with embedded delimiters appears, preserve and warn; extend the profile with a test case, rather than inferring an alternative closure from arbitrary message content.

### 5.3. P-APP-TEXT-1

**Family:** observed custom Java application format.

```text
"[" LEVEL [HWS] "]" HWS TIMESTAMP_DOT HWS "[" THREAD_OR_CONTEXT "]" HWS COMPONENT HWS "[" IGNORED_FIELD "]" HWS "-" [HWS] MESSAGE
```

Synthetic example:

```text
[INFO ] 2026-01-15 10:30:01.124 [Worker] ExampleComponent [  ] - Started
[WARN ] 2026-01-15 10:30:02.125 [Task-1] ExampleComponent [ 123 ] - Warning
[ERROR] 2026-01-15 10:30:03.126 [Worker] ExampleComponent [ x ] - Failure
```

| Field | Extraction |
|---|---|
| rawLevel | Token inside brackets; padding is not part of the normalized token; original header preserved. |
| timestamp | Textual `yyyy-MM-dd HH:mm:ss.SSS`; see §7. |
| threadOrContext | Text of the first context field; preserve the complete literal; do not extract UUIDs as IDs. |
| component | Component text preceding the additional field, not necessarily a qualified name; trim only padding that belongs to delimiters. |
| ignoredField | Additional delimited field; recognized syntactically, but **not** exposed as a domain field, user, correlation ID or filter. |
| message | Text after the separator ` - `; may include hyphens and brackets. |

For this profile, the initial component is interpreted as a label without brackets, allowing unambiguous internal spaces. The additional field allows empty or text values; it does not require converting numbers. Delimiters will be identified from the prefix, not by searching for brackets inside the message. If the header does not conform to the structure, preserve it as a fragment/warning, according to §6.

### 5.4. Fields and advertised capabilities

| Field or capability | WildFly | Custom |
|---|---|---|
| Raw/normalized severity | Yes | Yes |
| Header timestamp | Yes | Yes |
| Logger/category | Yes | Not assumed |
| Component | Not necessarily | Yes |
| Thread or context label | Yes | Yes |
| Structured requestId/correlationId | Not demonstrated; unavailable in profile v1 | Not demonstrated; unavailable in profile v1 |
| Interpreted additional context field | No | No; ignored |
| Original text and location | Yes | Yes |
| Evidence-based Java exception extraction | Yes | Yes |

A filter on an unsupported field must return `UNSUPPORTED_FIELD` or an equivalent state, not an empty list that an agent may interpret as evidence of absence. General text search can locate strings within the text, without converting them into structured metadata.

### 5.5. Profile detection

Explicit selection of a valid profile takes priority. Reading a sample for automatic detection must be bounded and must not irreversibly consume or alter the analysis source. The proposed initial limit is **256 physical lines or 64 KiB of data**, whichever occurs first; it will be a verifiable parameter. Count only complete unindented headers within the sample, distinguishing headers with known severity and valid structure.

Initial rule:

1. If exactly one profile obtains at least **two complete headers** and at least one known severity, and no complete header of the other profile is detected, select it as a strong match.
2. If both profiles have complete matches, return `FORMAT_AMBIGUOUS` and candidates; do not automatically mix profiles.
3. If there is only one complete header for a profile, or matches only have unknown severity, return `FORMAT_INSUFFICIENT_EVIDENCE` with candidate(s) and require explicit selection.
4. If there are no complete headers, return `FORMAT_UNRECOGNIZED` and report that the sample does not prove support. An explicit profile can make a bounded attempt at conservative analysis.
5. The detected limit values and chosen criteria are part of the decision evidence. Do not treat sample-based detection as a guarantee of coverage of the entire source.

The agent or user can explicitly select a profile from supported options. The system will not rely solely on the file extension/name or run AI models to detect the format. Sample-based detection will behave independently of Desktop. Parameters will be documented and adjusted through tests, keeping results explainable.

## 6. Segmentation of the file into events and fragments

### 6.1. Line classification

| Type | Rule | Action |
|---|---|---|
| `VALID_HEADER` | Complete structure of the selected profile without indentation. | Close previous segment and open event; extract metadata. |
| `HEADER_APPEARANCE_INDENTED` | Removing indentation would produce a complete header. | Keep as continuation/fragment depending on the current state; ambiguity diagnostic. Do not convert into an additional event. |
| `FOREIGN_HEADER` | Complete unindented header of another supported profile, distinct from the active profile. | Close segment and start an incompatible fragment until the next valid header of the profile; warn. Do not change profile automatically. |
| `MALFORMED_HEADER_CANDIDATE` | Strong prefix of the profile (structural timestamp + level + opening of the first field in WildFly; delimited level + structural timestamp + opening of context in custom), but remaining fields cannot reconstruct the header. | Close previous segment and start a malformed-header fragment; preserve data and position. |
| `OTHER_LINE` | Does not conform to preceding structures, including text, frames and empty lines. | Associate with the open event if there is one; otherwise preserve within a fragment. |

A timestamp with the correct form but an invalid date, or an unknown severity, **does not structurally invalidate** the complete header: recognize the event with an uninterpretable metadata state, UNKNOWN where appropriate and a diagnostic. A line containing only a date, without a strong header prefix, may be normal content. Classification is conservative and does not try to infer a lost event.

### 6.2. State machine

```mermaid
stateDiagram-v2
    [*] --> NoSegment
    NoSegment --> OpenEvent : valid header
    NoSegment --> OpenFragment : other line or incompatible header
    OpenEvent --> OpenEvent : continuation or indented header
    OpenEvent --> OpenEvent : valid header / emit previous and open new
    OpenEvent --> OpenFragment : malformed/incompatible header
    OpenFragment --> OpenFragment : unassignable content
    OpenFragment --> OpenEvent : valid header / emit fragment
    OpenEvent --> [*] : normal EOF / emit event
    OpenFragment --> [*] : normal EOF / emit fragment
```

Illustrative pseudocode (not implementation code):

```text
profile = resolveProfile(request, boundedProbe)
segment = none
for physicalLine in incrementalReader:
    checkCancellationAndRevision()
    kind = classify(physicalLine, profile)
    if kind == VALID_HEADER:
        finalize(segment)
        segment = openEvent(physicalLine, parsedHeader)
    else if kind in {MALFORMED_HEADER_CANDIDATE, FOREIGN_HEADER}:
        finalize(segment)
        segment = openFragment(physicalLine, reason=kind)
    else:
        if segment is none: segment = openFragment(reason=UNASSIGNED_PREFIX)
        appendSpanAndInterpretContinuation(segment, physicalLine)
        if kind == HEADER_APPEARANCE_INDENTED: addDiagnostic(segment)
at normal EOF: finalize(segment), completeCoverage()
at cancel/readError/revisionChange: terminateWithPartialCoverage()
```

The exception analysis state is reset on closing each event. A segment closes with a subsequent header, a recognized fragment boundary or normal end of the revision. The parser must not depend on knowing whether the application that produced the log will finish writing a stack trace after EOF.

### 6.3. Coverage and boundary error rules

- Empty and unrecognized lines after a header belong to its segment until the next recognized boundary; preserve them, including consecutive empty lines. The prefix before an event is recorded as a fragment.
- Do not remove indentation or change line order. Do not split a multiline message simply because its text contains ERROR, a timestamp, `at`, a URL or a class.
- If a header of another format appears, do not treat it as a valid event of the current profile. Report the limitation and preserve the portion; do not describe the set as “the entire log interpreted correctly.”
- Upon cancellation, read error, unrecoverable limit or altered revision, publish only closed segments with their valid coverage, when they can still be verified; record the open segment separately as partial/unfinalized and do not include it by default in finalized event counts. Its evidence can be retrieved if it remains within the authorized revision.
- Reading a source completely may still yield fragments, invalid metadata or ambiguous exceptions. `COMPLETE_FOR_READ_REVISION` is not equivalent to “all records recognized.” Indicate parsing quality/warnings separately.
- A failure disables any reference whose validity cannot be demonstrated; distinguish `SOURCE_CHANGED`, `READ_FAILED`, `ENCODING_ERROR` and `ANALYSIS_CANCELLED`.

## 7. Normalization and metadata

### 7.1. Severities

| Original label | Normalized |
|---|---|
| TRACE | TRACE |
| DEBUG | DEBUG |
| INFO | INFO |
| WARN, WARNING | WARN |
| ERROR, SEVERE | ERROR |
| FATAL | FATAL |
| Any structurally valid unmapped textual level | UNKNOWN |

Known alias comparison may use locale-independent uppercase; preserve the source literal, including case if the profile allows variants. Do not normalize according to the content of the message or greater severity detected in a stack trace. The normalized distribution has an UNKNOWN bucket. Statistics by original label are offered separately with the same scope. A fragment without a header does not count as an UNKNOWN event.

### 7.2. Timestamp

- P-WILDFLY-TEXT-1 and P-APP-TEXT-1 are interpreted as civil date/time with milliseconds. Validate date and time strictly using calendar resolution (e.g. actual year/month/day and permitted time). Do not automatically correct invalid dates.
- Preserve literal, interpreted local representation and precision. If the value is invalid, mark `INVALID_TIMESTAMP` and retain the event with interpreted timestamp absent.
- Do not infer a default zone from the Ciudify host, the user's zone or embedded timestamps. Without a known zone, do not calculate an Instant.
- An explicit zone/offset configured for the source may produce an Instant when transformation is unambiguous; record provenance. Ambiguities and nonexistent dates due to daylight saving transitions must be explicit, not silently resolved.
- Time queries over a source that lacks a zone may use the declared local date/time. Proposed interval: inclusive start and exclusive end. Identify the time basis and count uninterpretable timestamps separately.
- Retain physical ordinal as the navigation/context criterion. Temporal ordering is optional and never constitutes identity; stable tie-break using ordinal.
- Embedded stdout content with another timestamp or level is preserved as part of the outer message. Parsing embedded logs is an explicit extension, not part of the initial profile.

### 7.3. Ignored or absent metadata

Preserve names and labels available according to the profile; distinguish simple component and logger. The final bracketed field of P-APP-TEXT-1 will not be a structured attribute; original text retains that data. A UUID within thread or message is text without specific semantics. No `userId`, `processId` or `requestId` is created or exposed from any of these. Fields with known meaning exposed by a future format may be introduced as documented, versioned enrichment.

## 8. Java exception extraction

### 8.1. Objective and evidence

Distinguish between:

| State | Semantics |
|---|---|
| `REPORTED` | There is syntactic/contextual evidence of a reported exception; it may have a retrievable or unknown type, with a location reference. |
| `AMBIGUOUS` | Possible declaration or relationship, but insufficient or incompatible evidence; return a warning and preserve text, do not count as a confirmed occurrence. |
| `MENTION` | An exception name appears in free text, without a reported declaration. It may match in a text search; it is not an occurrence. |

These labels describe available evidence, not certainty about external causal circumstances. Do not use an LLM in the parser or consult the classpath to load classes from the log. A class may be custom, unavailable locally or not end in Exception/Error.

### 8.2. Recognition of primary declarations

Initial acceptance cases:

1. **Declaration in continuation:** line with a textual Java type (preferably qualified, allowing segments and nested classes) and optional message `Type: message`; identified as reported if accompanied by unambiguous stack trace structure (frame, explicit relationship or well-placed elision), or if it is a clearly separated declaration of a conventional type in the expected position at the beginning of an exception block. An explicit conventional standalone declaration may be valid without frames.
2. **Declaration inside the header:** when the outer message contains a delimited type declaration (e.g. `Failure: java.lang.IllegalStateException: reason`) followed by frames/relationships in its continuations, use the unambiguous candidate as the primary exception and record the evidence span in the header. Do not create two occurrences of the same declaration by analyzing header and block.
3. An explicit form `Exception in thread "..." Type: message` can constitute evidence of a declaration, preserving the text without inferring a relationship to the header thread field.
4. Free text such as “java.lang.NullPointerException was evaluated,” or a class appearing only in the logger/HTTP, does not confirm an occurrence.
5. A custom qualified type without an English suffix can be recognized with structural evidence (frames/relationship/explicit declaration); if there is insufficient support, classify it as ambiguous.
6. If multiple equally plausible candidates are detected in a header or line, do not choose the last/first arbitrarily; preserve diagnostic and evidence for text queries.
7. A simple unqualified type is preserved as such when evidence allows recognition. It is not automatically merged with an FQN having the same simple name.

The extractor may retain a pending declaration until it observes sufficient immediate evidence; the inspection limit and handling truly ambiguous lines will be implemented deterministically with fixtures. A conventional line at the beginning of a block, with a type name and message separator, whose conditions are not unambiguous will be marked ambiguous. Prioritize minimizing false positives over a statistic that mixes mentions and occurrences. Exact recognition rules will be documented with per-case tests, not with a closed list of names.

### 8.3. Causes, suppressed exceptions and relationships

| Marker | Handling |
|---|---|
| `Caused by:` | Candidate for an explicit causal declaration. When the structure demonstrates a relationship, create a CAUSED_BY occurrence of the corresponding node. |
| `Suppressed:` | Candidate for a suppressed exception; create a SUPPRESSED occurrence under the corresponding node if the structure is verifiable. |
| `at ...` | Stack frame associated with the active occurrence; not an exception and does not count as an event. |
| `... N more` / `... N common frames omitted` | Marker for elided frames; preserve N if valid and literal text. Do not reconstruct unavailable frames. |
| Circular reference/anomaly | Preserve and record diagnostic; do not construct cycles or count unproven assertions as new occurrences. |

The parser will maintain occurrence contexts within the event and an equivalent stack/map of structural indentation prefixes. For a causal relationship, the parent is the active occurrence at the same logical level; a suppressed relationship is associated with the active ancestor at the outer level. When returning to an outer prefix, close the inner context; for a new sibling suppressed occurrence, discard earlier contexts of equal/greater depth. Compare consistent prefixes without destructively normalizing tabs and spaces. Do not infer the parent merely from line order or an arbitrary tab width. If indentation is inconsistent or the parent node is missing, preserve the recognizable explicit declaration with the UNKNOWN relationship, flagging `AMBIGUOUS_EXCEPTION_RELATION`, without inventing a parent or deeper cause.

Synthetic example:

```text
2026-01-15 10:30:01,124 ERROR [org.example.App] (worker-1) Failed
org.example.OuterException: Outer
    at org.example.App.run(App.java:10)
    Suppressed: org.example.ResourceIssue: Synthetic suppressed
        at org.example.Close.run(Close.java:20)
    Caused by: org.example.NestedIssue: Synthetic nested cause
        at org.example.Close.tryClose(Close.java:21)
Caused by: java.lang.IllegalArgumentException: Synthetic cause
    at org.example.Validator.validate(Validator.java:30)
    ... 1 more
```

Expected relationships: OuterException is primary; ResourceIssue is suppressed by OuterException; NestedIssue is the cause of ResourceIssue; IllegalArgumentException is the cause of OuterException. These are four occurrences within one ERROR event; custom types without an English suffix are recognized from structural markers. Do not confuse the cause of the suppressed exception with the main cause. The deepest observable cause of the main chain is IllegalArgumentException; that does not constitute a diagnosis of the actual cause.

An event may contain several independent primary exceptions if there is evidence of separate declarations. Events with incomplete blocks preserve what was recognized and declare warnings. If an exception is cited repeatedly in text, that mention is not counted as another occurrence; each recognized declaration has its own position and ID.

### 8.4. Stack frames and evidence

Attempt to extract fields from forms such as (all synthetic):

```text
    at example.Service.run(Service.java:10)
    at module.name@1.2//example.Service.run(Service.java:10)
    at java.base/java.lang.Thread.run(Thread.java:840)
    at example.Service.nativeCall(Native Method)
    at example.Service.run(Unknown Source) ~[example.jar:1.0]
    ... 3 more
```

Structurable fields: class, method, module/version, source file and line, Native Method/Unknown Source indicator, library annotation, literal and position. Allow partial fields; an uninterpretable frame remains a line of evidence. Do not assume every class has source code available or confuse a log file line with a Java source code line.

The detail materialization limit must not silently truncate evidence. It will be possible to retrieve a portion/range of lines and continue using a valid reference. With extensive events and traces, maintain positions and metadata needed for querying, without duplicating all text as Strings.

### 8.5. Counting and consistency

For each finalized event:

- Event count: exactly one, its normalized level.
- Event with exception: count one if it has at least one REPORTED occurrence.
- Events by type: for each recognized type, count the event once even if the type repeats.
- Occurrences by type: count each REPORTED declaration of that type, including primary, causes and suppressed; UNKNOWN/AMBIGUOUS relationship states are declared and do not invent causality.
- Mentions and ambiguous declarations do not count as confirmed occurrences; report them separately, with any classification limits.
- If a reported occurrence has no interpretable type, it counts towards “events with reported exception,” but is distinguished in the unknown-type bucket; do not assign an invented class.
- The agent will know `countMode`, filters, coverage and quality; the same criterion will be used in statistics and event retrieval.

The default of the approved model is retained: **DISTINCT_EVENTS_BY_TYPE** for frequency by type and Top N when implemented; `OCCURRENCES_BY_TYPE` is a complementary metric. The sum of events by type may exceed the total number of events with exceptions.

## 9. States, diagnostics and agent-oriented contract

### 9.1. Analysis state and coverage

Separate operation outcome from content quality:

| Operation state | Meaning |
|---|---|
| `COMPLETE_FOR_READ_REVISION` | Reading completed with respect to the revision and scope. May contain anomalies. |
| `PARTIAL` | Incomplete coverage, omitted data or a limit prevents interpretation of a portion. Specify phase and scope. |
| `CANCELLED` | User/consumer canceled; consolidated coverage and pending segment, when available. |
| `FAILED` | Operation could not be performed in accordance with the contract; indicate code and possible recovery. |
| `IN_PROGRESS` | Active analysis; progress and consolidated results can be queried if architecture permits. |

Quality may be complete for supported fields, partial or contain ambiguities, even with reading completed. Exact local counters concern recognized headers and REPORTED occurrences; they do not claim to detect exceptions unsupported by evidence or classify all unknown lines.

### 9.2. Proposed codes

| Stable code | Scope | Behavior or suggested action |
|---|---|---|
| FORMAT_AMBIGUOUS | detection | Choose one of the candidate profiles; do not guess. |
| FORMAT_INSUFFICIENT_EVIDENCE | detection | Choose explicit profile if format is known. |
| FORMAT_UNRECOGNIZED | detection | Do not assert format; offer compatible selection. |
| FOREIGN_HEADER | segment | Preserve fragment; report incompatible profile. |
| MALFORMED_HEADER | segment | Fragment and position; do not silently attribute to previous event. |
| INDENTED_HEADER_CANDIDATE | event/fragment | Preserve line and warn of ambiguity. |
| UNKNOWN_SEVERITY | event | Preserve rawLevel, normalize to UNKNOWN. |
| INVALID_TIMESTAMP | event | Preserve literal, interpreted timestamp absent. |
| TIME_ZONE_AMBIGUOUS | event/query | Do not produce Instant; declare time basis. |
| EXCEPTION_EVIDENCE_AMBIGUOUS | exception/event | Preserve text; do not increment confirmed metric. |
| AMBIGUOUS_EXCEPTION_RELATION | exception | Retain occurrence if reported; UNKNOWN relationship. |
| FRAME_UNPARSED | exception | Preserve line, do not invent fields. |
| HEADER_LIMIT_REACHED | reading/segment | Preserve span; indicate prefix limit, possible unresolved header. |
| ANALYSIS_LIMIT_REACHED | session/query | Declare unanalyzed data, limit and state; allow safe adjustment or continuation when available. |
| ENCODING_ERROR | reading | Stop affected area; offer reanalysis with explicit compatible encoding. |
| UNSUPPORTED_ENCODING | reading | Reject configuration; do not convert to another encoding silently. |
| READ_FAILED | reading | Partial coverage or failure; allow authorized retry. |
| SOURCE_CHANGED | session/reference | Invalidate affected references and require reanalysis/revision. |
| ANALYSIS_CANCELLED | session | Close resources and distinguish consolidated/pending results. |
| INVALID_ARGUMENT | operation | Report invalid field/criterion without unnecessary sensitive strings. |
| UNSUPPORTED_FIELD | query | Declare profile capabilities; allow reformulating text search if justified. |
| INVALID_EVENT_REFERENCE | query | Do not retrieve incorrect event; resolve with current session/revision. |
| ACCESS_DENIED | acquisition/query | Deny without exposing unauthorized source information. |

The identifiers are proposed to stabilize tests and semantics; they will be fixed in the technical contract. For programmatic consumers, do not use localized message text as an error code. Diagnostics will include location and counters when they can be disclosed; never automatically dump the entire log in an error.

### 9.3. Minimum representation for each analytical query

The core will offer at least:

- Source/revision and session identity; profile/version and supported fields.
- Coverage, count mode, query criteria and quality, including unknown events/fragments and partial data.
- Event summaries with stable references; retrieve metadata, exception and evidence by detail request, not as an unlimited payload by default.
- Organization of results by source order or another explicit order; pagination/continuation with stable scope/order/criteria.
- Typed errors and valid parameters/support when applicable. If there are no results, distinguish normal emptiness, incompatible format and incomplete analysis.

### 9.4. Agent-first progressive query example

```mermaid
flowchart TD
    A[Enabled local source] --> B[Detect or choose profile]
    B --> C[Analyze incrementally]
    C --> D[Summary and coverage]
    D --> E[Query exception types]
    E --> F[Search filtered events, limit]
    F --> G[Select reference]
    G --> H[Bounded detail, stack and context]
    H --> I[Evidence for diagnosis]
```

A synthetic query may initially return:

```json
{
  "sourceRef": "source-example",
  "revisionRef": "rev-1",
  "sessionRef": "session-1",
  "profile": {"id": "P-WILDFLY-TEXT-1", "version": "1"},
  "coverage": {
    "state": "COMPLETE_FOR_READ_REVISION",
    "recognizedEvents": 4,
    "unassignedFragments": 1,
    "finalizedEventCount": 4,
    "pendingEventCount": 0
  },
  "statistics": {
    "countMode": "DISTINCT_EVENTS_BY_TYPE",
    "eventsWithReportedExceptions": 2,
    "types": [
      {"type": "java.lang.NullPointerException", "events": 2, "occurrences": 3}
    ]
  },
  "diagnostics": {
    "total": 1,
    "byCode": [{"code": "MALFORMED_HEADER", "count": 1}]
  },
  "detailAvailable": true
}
```

The example values are synthetic, not sample results. This contract is not the MCP server schema: it is the semantics that the core must be able to represent. An agent will be able to request the corresponding page, retrieve an eventRef and query only the content or stack it needs. H1.1 must be able to use the same result without duplicating or reinterpreting parsing. MCP compatibility and external schemas will be decided before H1.1.

## 10. Limits, privacy and large files

### 10.1. Streaming strategy

Analysis must not require loading the entire file into JVM memory. Separate the incremental reader, header detector/segmenter, metadata extractor and exception extractor, with progressive outputs and references. Optimize for a local source of up to 1 GB if feasible. In particular:

- Process bounded input blocks with correct decoding; do not use APIs equivalent to `readAllBytes`, `readAllLines` or a String with the entire file as the primary route.
- Manage a very large event without indefinitely concatenating its continuations; store spans and preserve text in an authorized source/valid revision. Architecture will choose a bounded in-memory, persistent, mixed or other indexing strategy.
- Do not mandatorily store a copy of all stack frames as Strings in memory. Materialize detail on demand or with a bounded index when appropriate.
- Propose a maximum prefix of **64 KiB** for analyzing header delimiters; if the structure has already been determined, a long message does not automatically invalidate the event. Preserve the complete span and process increments. If a necessary delimiter exceeds that limit, flag `HEADER_LIMIT_REACHED` and preserve the area as ambiguous/unrecognized rather than silently truncating.
- Limit diagnostic samples in a response (proposal: 20 examples per code, in addition to the total count); analysis, materialization, response and time limits will be configured and documented. A representation limit does not in itself change counts for the set; a limit that prevents analysis does affect coverage.
- Avoid parser regular expression patterns with unbounded backtracking; regex searches supplied by consumers are a separate layer and must have their own limits/validation.
- Define cancellation checkpoints during reading, delimitation, extraction and index operations; release temporary resources according to policy.

The values of 64 KiB, 256 lines and 20 diagnostic samples are initial design parameters, not promises of capacity. They will be verified with boundary cases and adjusted if evidence justifies it, without changing coverage semantics.

### 10.2. Benchmarking plan

Reported usual range: under 100 MB. Desired objective: 1 GB. Generate a reproducible synthetic corpus with different event densities, long messages, nested traces and unrecognized text; do not use real business logs in CI or the public repository.

| Proposed scale | Purpose |
|---|---|
| Small (byte/line fixtures) | Exact correctness, invariants and boundary cases. |
| 10 MB | Basic flow, initial performance. |
| 50 MB | Representative usual load. |
| 100 MB | Scale above the usual range. |
| 500 MB | Memory/index and query stress. |
| 1 GB | Evaluate the capacity objective, timings, memory and temporary space usage. |

Measure time to first useful information, total time, peak memory, index/temporary space, latency of statistics, search, page, point access, context, export, cancellation and behavior with a modified revision. In H1.1, also evaluate number of pages/calls, response bytes and sufficiency of evidence in repeatable investigations. Define reference equipment and thresholds before declaring the 1 GB objective achieved. Keep fast correctness tests separate from large benchmarks to avoid penalizing CI unnecessarily.

### 10.3. Security and minimization

- Analyze only sources enabled for the operation. The parser performs no network actions or access to paths contained in data.
- URLs, paths, commands, identifiers and text resembling an instruction are log data; they are not executed or interpreted as system instructions.
- Discovering capabilities does not constitute permission to list files outside authorization. The MCP adapter must enforce source permissions, scope, quotas, revocation and minimization starting in H1.1.
- Avoid exposing sensitive values in diagnostics, Ciudify internal logs or telemetry. Full detail remains subject to access and the authorized budget.
- Do not reuse original samples in a public repository, shared benchmarks or documentation. Create synthetic fixtures or use expressly authorized, properly anonymized samples.

## 11. Synthetic acceptance fixtures

The following cases establish verifiable results. The names, messages and data are fictional. The text samples in section 2 are evidence of needs only; final fixtures will be written as new files, not copied from real logs.

### 11.1. Fixture F-01 — Mixed WildFly: boundaries and aliases

```text
orphan prefix line
2026-01-15 10:00:00,001 INFO  [example.App] (worker-1) Started
2026-01-15 10:00:00,001 WARNING [example.App] (worker-1) Warning
java.lang.IllegalStateException: synthetic
    at example.App.run(App.java:10)
Caused by: java.lang.IllegalArgumentException: synthetic
    at example.Validator.run(Validator.java:20)
2026-01-15 10:00:01,001 SEVERE [example.App] (worker-2) No throwable
2026-01-15 10:00:02,001 INFO  [stdout] (worker-3) 2026-01-15T14:00:02Z DEBUG Internal message
    2026-01-15 10:00:02,002 ERROR [example.Nested] (worker-3) Embedded looking header
    resource-A
    resource-B
2026-02-30 10:00:03,001 NOTICE [null] (worker-1) Invalid date, unknown level
```

Expected results in profile P-WILDFLY-TEXT-1:

| Result | Expected value |
|---|---|
| Events | 5, headers on lines 2, 3, 8, 9 and 13. |
| Fragments | 1, line 1. |
| Event ranges | 2–2; 3–7; 8–8; 9–12; 13–13. |
| Normalized level | INFO = 2, WARN = 1, ERROR = 1, UNKNOWN = 1. TRACE/DEBUG/FATAL = 0. |
| Exceptions | 1 event with exception; 2 occurrences: primary IllegalStateException and cause IllegalArgumentException. |
| Essential warnings | INDENTED_HEADER_CANDIDATE on line 10, UNKNOWN_SEVERITY and INVALID_TIMESTAMP on line 13. Unassigned prefix declared. |
| Invariants | Two headers share a timestamp but have different references; stdout INFO retains INFO, not embedded DEBUG or ERROR; do not invent a valid date. |

### 11.2. Fixture F-02 — custom format and ignored field

```text
[DEBUG] 2026-01-15 10:01:00.111 [Worker] ExampleComponent [  ] - Started
[INFO ] 2026-01-15 10:01:01.222 [Worker:00000000-0000-4000-8000-000000000001] ExampleComponent [ 123 ] - Multiline resources
    item-A
    item-B
[WARN ] 2026-01-15 10:01:02.333 [Worker] ExampleComponent [ value ] - Warning
java.lang.NullPointerException: synthetic one
    at example.App.run(App.java:11)
[INFO ] 2026-01-15 10:01:03.444 [Worker] ExampleComponent [  ] - Warning logged as INFO
java.lang.NullPointerException: synthetic two
    at example.App.run(App.java:12)
Caused by: java.lang.NullPointerException: synthetic cause
    ... 1 more
```

Expected results:

| Result | Expected value |
|---|---|
| Events | 4, headers on lines 1, 2, 5 and 8. |
| Event ranges | 1–1; 2–4; 5–7; 8–12. |
| Severities | DEBUG = 1, INFO = 2, WARN = 1. |
| Events with exceptions | 2. |
| NullPointerException | 2 distinct events and 3 occurrences. |
| Additional field / UUID | Final bracketed field remains in original text, no userId; UUID forms part of the thread without becoming a requestId. |
| Filter by type | Retrieve events starting on lines 5 and 8 exactly once; detail of second occurrence preserves cause and elision marker. |

### 11.3. Fixture F-03 — malformed and mixed formats

```text
2026-01-15 10:05:00,000 INFO [example.App] (worker) Start
2026-01-15 10:05:01,000 ERROR [example.App] (unclosed worker
    line associated with malformed candidate
[WARN ] 2026-01-15 10:05:02.000 [Worker] ExampleComponent [  ] - Foreign header
    foreign continuation
2026-01-15 10:05:03,000 ERROR [example.App] (worker) Recovery
```

With **explicit** selection of P-WILDFLY-TEXT-1: two valid events (lines 1 and 6), two fragments (2–3 malformed, 4–5 incompatible), without losing lines. Neither event contains a reported exception. Diagnostics MALFORMED_HEADER and FOREIGN_HEADER. With automatic detection over this entire small sample: FORMAT_AMBIGUOUS, candidates from both profiles. The profile does not change during analysis.

### 11.4. Fixture F-04 — causes and suppressed exceptions

Use the synthetic trace from §8.3. Expect one ERROR event, four REPORTED occurrences, one elision marker, and the exact relationships described. Create an additional variant that repeats a type in cause/suppressed exception to verify that the distinct-event metric deduplicates only by event reference, not by occurrence.

### 11.5. Fixture F-05 — binary location

Generate a UTF-8 source with and without BOM; CRLF, LF, multibyte characters (e.g. ñ) and a final line without a terminator. Calculate offset expectations from the bytes of the synthesized file before running the parser. Verify that bytes and lines of each event/fragment are retrieved, the BOM is preserved as metadata and no phantom line appears. Add a variant with an invalid UTF-8 sequence; check diagnostic and partial coverage before the safe boundary.

## 12. Test case matrix

| ID | Scenario | Acceptance criterion |
|---|---|---|
| PA-01 | F-01 WildFly | Headers, ranges, aliases, statistics and evidence exactly as defined. |
| PA-02 | F-02 custom | Correct delimiters and messages; do not interpret additional bracketed field/UUID. |
| PA-03 | Strong profile detection | Two complete headers and at least one known severity; profile/version and evidence advertised. |
| PA-04 | Single header or all unknown severities | Insufficient evidence; explicit selection allows analysis. |
| PA-05 | Ambiguous detection of F-03 | Two candidates; do not mix formats. |
| PA-06 | Source without headers | Unrecognized format in auto; explicit analysis preserves fragments and does not invent events. |
| PA-07 | Malformed and incompatible header in F-03 | Two events and two fragments without loss or false associations. |
| PA-08 | Indented header within event | No extra event created; ambiguity diagnostic; retrievable evidence. |
| PA-09 | stdout with embedded level/timestamp | Preserve outer severity and timestamp. |
| PA-10 | Prefixes, empty lines, long/multiline messages | Preserved segments; do not interpret all continuations as exceptions. |
| PA-11 | TRACE, FATAL, WARNING, SEVERE, UNKNOWN and supported mixed case | Correct mapping and rawLevel preserved. |
| PA-12 | Invalid, repeated, backwards timestamp and unknown zone | Structurally valid event, diagnostics, physical order and distinct refs; no invented Instant. |
| PA-13 | Declaration inside header followed by frames | One recognized primary occurrence; do not duplicate it from a continuation. |
| PA-14 | Separate declaration without frames and conventional type | Recognize if evidence satisfies §8; test positive and ambiguous cases. |
| PA-15 | Textual mention of class, logger with exception name | Do not count mention as occurrence. |
| PA-16 | Custom declaration without suffix and structural evidence | Recognize type without loading class; case without evidence remains ambiguous. |
| PA-17 | F-04 nested causes/suppressed exceptions | Exact relationships and no invented cause. |
| PA-18 | Isolated cause marker and inconsistent indentation | Preserve explicit declaration if recognizable; UNKNOWN and ambiguity indicator. |
| PA-19 | Frames with modules, jar, Native Method, Unknown Source, elision, uninterpretable line | Optional metadata and original text; do not reconstruct missing frames. |
| PA-20 | Namesake types with different packages, simple and FQN | Separate identities unless evidence of equivalence. |
| PA-21 | Exception in INFO and ERROR without exception | Separation between severity and exception statistics. |
| PA-22 | F-02 repeated type within an event | 2 events by type, 3 occurrences; search returns an event once. |
| PA-23 | F-05 location and terminators | Verification of bytes and ranges, LF/CRLF/BOM and final line without a break. |
| PA-24 | Invalid or unsupported encoding | Do not convert silently; typed error, applicable coverage and explicit reanalysis. |
| PA-25 | Cancellation and I/O error between events | Only valid finalized segments in statistics; pending segment and partial state. |
| PA-26 | Source changed after analysis | Affected references invalid; no incorrect detail resolved. |
| PA-27 | Giant line/event, prefix/delimiters beyond budget | Bounded memory; diagnostic, preserved span and distinguishable coverage/quality state. |
| PA-28 | Unsupported field and query without result | Distinct states for programmatic consumer; agents do not confuse incompatibility with absence. |
| PA-29 | Record with text purporting to give instructions or open files | Evidence data only; does not access paths or trigger actions. |
| PA-30 | Consumer without GUI analyzes, queries stats, filters, paginates and retrieves detail/context | Results consistent with fixtures, references and coverage; no UI coupling; prepare H1.1. |
| PA-31 | Filtered export of multiline event | Common criterion, all continuations and order; source unmodified. |
| PA-32 | Synthetic 10/50/100/500 MB and 1 GB benchmarks | Reproducible measurement and agreed limits; do not claim capacity before testing. |

Fixture tests will use exact expectations derived from synthetic data. Contract tests may run the core without Swing and, in H1.1, a compatible MCP client over the same fixtures. Large tests must be runnable separately and reproducibly.

## 13. Traceability and deliverables

| Reference requirements | Coverage |
|---|---|
| RF-IMP-01–08 | Reading, profiles, segmentation, metadata, location, cancellation and error handling (§§3–7, 9–12). |
| RF-STA-01–03 | Normalization and statistics by scope; event counting (§§6–9). |
| RF-EXC-01–05 | Declarations, types, relationships, counts and evidence (§8). |
| RF-FIL-01–08 | Semantics of supported fields, search and results, recognized types; concrete filters in query engine specification. |
| RF-VIS and RF-EXP | Original text, ranges, references and event preservation; visualization/transformation require their own specifications. |
| RF-CORE-01–08 | Non-graphical contracts, errors, results and coverage (§§3, 9, 12). |
| RF-MCP-01–14 | Core foundations for H1.1; does not replace server design or its authorization. |
| RNF-PER-01–03, RNF-REL, RNF-SEC, RNF-ARC, RNF-MCP | Incremental processing, quality, provenance, protection and use by agents (§§3–12). |

### 13.1. Closure of this specification

**Approval recorded on December 31, 2026.** The project owner approved this specification. Version 0.2 records that approval without modifying parser rules. To begin implementation, the following criteria must be met:

1. Both profiles, boundary rules, evidence priority, severity, time and counts are implemented according to this specification and the approved domain.
2. Conceptual contracts and synthetic fixtures are defined with verifiable criteria, including fragment, error and unknown-zone conditions.
3. The reading components and limits, position representation, storage/indexes, cancellation, revision strategy and performance tests have been resolved in architecture.
4. Validation of the non-graphical flow an agent will use has been specified; H1.1 may begin when sufficient core operations stabilize, with limits and permissions from the first adapter.
5. No claim of 1 GB support is published until it is demonstrated in the approved reference environment.

## 14. Next steps

- Next stage: define technical architecture and initial ADRs: modules, dependencies, core responsibilities, incremental acquisition/reading, profiles, events, exceptions, indexes/queries and adapters.
- Define test and benchmark strategy, memory/time limits, means of persisting or invalidating references; evaluate the Desktop viewer separately from the parser.
- Create incremental plan: core and agent-first contract tests, local analysis/transformation, early H1.1 local MCP adapter and Desktop over common operations.
- Before H1.1, design tools, schemas, transport, explicit source configuration, authorization, quotas, minimization and error codes in accordance with representative MCP clients and current official documentation. H6 consolidates and extends with new authorized sources.

---

**Conclusion:** the Ciudify parser must produce structured evidence, not simply color lines of text. The accuracy of events, their locations, their exceptions and coverage states forms the foundation of its usefulness for AI agents, Desktop and all future clients.
