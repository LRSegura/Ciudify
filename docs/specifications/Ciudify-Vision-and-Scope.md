# Ciudify — Vision and Scope

| Identification | Value |
|---|---|
| Product | Ciudify |
| Proposed descriptor | Runtime Activity Analyzer |
| Document version | 0.5 |
| Status | Vision and scope approved; agent-first approach and earlier local MCP agreed; additional priorities to be confirmed |
| Date | December 31, 2026 |
| Product type | Ecosystem of open-source tools focused on AI agents, with a common core, MCP and a Desktop client |
| Initial platform | Linux |
| Initial specialization | WildFly and Java/Jakarta EE applications |

## 1. Purpose of this document

Define the product vision, the problem it intends to solve, its users, the intended scope and the limits of the first version and subsequent development stages. This document will provide the basis for preparing the functional and non-functional requirements, architectural decisions and implementation plans.

The name chosen for the product is **Ciudify**. It is not an acronym for Java or Jakarta and is not limited to WildFly: it allows other servers, frameworks and log formats to be incorporated in the future. Specialization in Java/Jakarta EE applications and WildFly remains an initial scope decision. The choice of name does not constitute a trademark availability check; the relevant checks will be performed before publishing the product.

The visual identity will be developed from the selected concept: a city whose buildings represent log files and whose windows are evoked by log lines. The symbol and its graphic details may be refined in the visual identity guide, without constraining product functionality.

- Proposed descriptor: *Runtime Activity Analyzer*.
- Proposed slogan: *Understand your runtime.*
- Proposed short repository description: *An open-source toolkit for analyzing, transforming, and monitoring application logs, initially focused on Java and WildFly.*

The descriptor, slogan and short description remain communication proposals, not functional requirements.

## 2. Context and problem

Developers of enterprise Java applications frequently consult log files to diagnose errors, investigate exceptions, verify operations and understand application behavior.

A WildFly log file may contain large amounts of information at different severity levels, multiline messages and stack traces that make manually finding relevant events difficult. Counting individual lines also does not accurately determine how many errors or other events occurred.

Docker environments introduce another difficulty: consulting a specific file inside a container may require accessing the container, locating the file and restoring monitoring when the container stops, restarts or is recreated.

In organizations where infrastructure teams manage servers and developers need to diagnose incidents, manual access to files requires repeated requests. The need is to provide read-only access to authorized logs without granting developers administrative access or circumventing corporate policies.

Providing complete files to AI agents can also be inefficient when they contain thousands of irrelevant events or sensitive information.

Although text editors, terminal commands and observability platforms exist, the product proposes an experience centered on direct Java log analysis, with event and exception statistics, visual navigation, transformation, selective queries and reusable connections.

## 3. Product vision

Create an ecosystem of tools specialized in reading, analyzing, transforming and monitoring Java application logs, initially optimized for WildFly, that transforms lengthy text files and continuous message streams into structured, understandable, navigable and reusable information. Milestone 1 will build the local analysis core and Desktop; immediately after stabilizing the core query capabilities, an initial local MCP integration (H1.1) will be brought forward, without waiting for Desktop maturity or other sources.

The tool should facilitate diagnosing problems without requiring the user to manually examine thousands of lines or repeatedly access the terminal or the inside of a container.

Ciudify will evolve from analyzing and transforming local files to live monitoring, Docker, SSH connections, a command-line interface, integration with AI agents and an optional corporate access service (Gateway). Components will share the analysis engine without requiring an AI model or a centralized platform for local tasks.

### 3.1. Guiding principle: agent-first

AI agents are the **primary users** of Ciudify. Developers remain essential users and will have an easy, effective and accessible desktop interface, but the product will not be designed as a UI to which an agent service is later attached. The programmatic core and query contracts constitute the primary product surface. When reasonable implementation alternatives exist, priority will be given to the one that allows an authorized agent to investigate more reliably, autonomously within its permissions, traceably and efficiently in terms of context; security, accuracy and manual usability criteria will be preserved.

An agent must be able to discover available capabilities, selectively query relevant data, refine its investigation, obtain interpretable errors and retrieve evidence traceable to the original event, without reading complete files or simulating graphical interface actions. Desktop and CLI will reuse the same operations and semantics and will not impose visual state on the agent. Core contracts and investigation flows without a GUI will be designed and tested first; once they are stable, adapters will be designed.

This approach influences the design of Ciudify Core from Milestone 1: Swing-independent query contracts, structured results, composable filters, references stable within their scope, provenance metadata, explicit limits and interpretable errors. **H1.1 — Basic local MCP** will be implemented immediately after stabilizing the MVP analysis core, as a separate incremental delivery, before expanding to subsequent sources. Milestone 6 will consolidate the server and expand its authorized capabilities and integrations. An AI model, Internet access or an external provider will not be required for local analysis.

Usefulness for agents will be evaluated through reproducible log investigations: obtaining summaries and patterns, selecting events, consulting causes and stack traces, retrieving context and correlating using available metadata. Correctness, traceability, sufficiency and volume of returned data will be measured, along with limits and permissions. Ciudify provides evidence and diagnostic operations; it does not guarantee that an external agent will reach a correct conclusion.

## 4. Objectives

### 4.1. General objective

Reduce the effort needed to interpret, search and locate relevant events in Java logs, providing a consistent experience regardless of the source of the records.

### 4.2. Specific objectives

- Identify complete events, including multiline messages and stack traces.
- Provide reliable statistics by severity level.
- Identify and classify exceptions, including custom exceptions.
- Facilitate navigation between different occurrences of an exception and their locations in the original file.
- Allow cumulative filters and searches to be applied to events.
- Present records in a specialized viewer, preserving their content and context.
- Process large files without blocking the graphical interface or requiring their entire contents to be loaded into memory simultaneously.
- Monitor log files in real time and update statistics incrementally.
- Simplify querying log files inside Docker containers, even when they change instances.
- Transform and export log subsets, preserving complete multiline events and the original file.
- Provide direct access to remote files through SSH when the user is authorized.
- Expose engine operations through a CLI without graphical interface dependencies.
- Design the core from the first milestone so that AI agents can use its analysis capabilities programmatically and in a documented manner, independently of the graphical interface.
- Enable AI agent investigations through an optional MCP server, using structured, bounded, traceable and authorized queries, as a strategic product priority.
- Facilitate read-only access to authorized sources through an infrastructure-managed Gateway.
- Maintain an extensible architecture that allows other formats, sources and clients to be integrated without redesigning the entire product.

## 5. Target users

| User | Primary need |
|---|---|
| **Authorized AI agent (primary user)** | Discover sources/capabilities, query statistics, search and retrieve diagnostic evidence through MCP with structured, bounded and traceable results. |
| Java developer | Locate errors, exceptions, messages and stack traces during development and testing. |
| Java/Jakarta EE developer | Analyze records from applications deployed on servers such as WildFly. |
| Technical support staff | Investigate incidents and understand events recorded in available files. |
| Professional using Docker | Query and follow application logs in containers without repeatedly accessing them manually. |
| Infrastructure administrator | Configure and audit read-only access to the records they decide to make available internally, without sharing administrative credentials. |
| Developer using AI agents or automation | Selectively query events, statistics and exceptions using a programmatic interface or CLI. |

The priority consumer is the authorized AI agent. The project owner, a developer experienced in Java, WildFly and Linux, will also be an initial user and will validate the manual experience and usefulness of MCP. Infrastructure and support profiles do not imply additional enterprise requirements for the first version.

## 6. Central concept: log event

Ciudify will distinguish between a physical line and a logical event.

An event may consist of an initial line and several continuation lines, such as a stack trace. It will be classified according to its own level, not the number of lines it occupies.

Illustrative example:

```log
10:30:01 INFO  Application started
10:30:02 ERROR Error processing request
java.lang.NullPointerException
    at com.example.UserService.find(UserService.java:45)
    at com.example.UserController.get(UserController.java:23)
10:30:03 WARN  Connection pool nearly exhausted
10:30:04 INFO  Request completed
```

Expected result for a recognized format:

| Level | Events |
|---|---:|
| TRACE | 0 |
| DEBUG | 0 |
| INFO | 2 |
| WARN | 1 |
| ERROR | 1 |
| FATAL | 0 |
| **Total** | **4** |

The seven lines constitute four events. The error continuation lines are not counted as separate errors.

Identification of the start of an event will depend on the log format. The engine will preserve the relationship with the original content, line numbers and, where appropriate, positions within the file.

Recognized events, unrecognized content and incomplete events must be distinguished without hiding information or producing misleading statistics.

## 7. Functional scope and evolution

Scope is organized into seven main milestones and an earlier sub-milestone, H1.1. H1 is the local MVP, and H1.1 delivers basic local MCP as soon as the analytical core is stable; it does not require all UI improvements to be complete before starting agent testing. H2–H7 extend the capabilities.

| Milestone | Scope | Priority |
|---|---|---|
| 1 | Log Analyzer & Transformer: analysis and transformation of local files, reusable core and Desktop | MVP |
| 1.1 | Basic local MCP: discovery, statistics, search, detail, stack traces and context for enabled sources | Immediately after the stable MVP core; before H2 |
| 2 | Real-time local monitoring | After MVP |
| 3 | Docker integration | After MVP |
| 4 | Remote servers through SSH | After MVP |
| 5 | CLI independent of the graphical interface | After MVP; local operations may be brought forward |
| 6 | Consolidation of Ciudify MCP Server and expansion of authorized capabilities/sources | After source integrations |
| 7 | Authorized corporate access Gateway | After MVP |

Requirements retrieved from previous conversations that had not yet been explicitly allocated are marked as scope proposals to be confirmed. They must not be interpreted as new approved commitments or as obstacles to closing an MVP that meets its agreed requirements.

### 7.1. Milestone 1 — Log Analyzer & Transformer (MVP)

Allow importing log files accessible from the local file system, analyzing them, exploring their events and exceptions and exporting filtered subsets.

#### Import and analysis

- Open WildFly log files, such as `server.log`, and application files.
- Recognize the initially supported format.
- Identify events and continuation lines, including stack traces.
- Classify events and preserve their original locations.
- Display the progress of an analysis operation and allow cancellation.
- Report unrecognized formats, access errors or content that cannot be interpreted, preserving the original text where possible.

#### Statistics by level

- Display the total number of events and counts for TRACE, DEBUG, INFO, WARN, ERROR and FATAL.
- Allow access to events associated with one or more levels.
- Display each event as a unit, without counting its continuation lines as separate records.
- Distinguish full-file statistics from those corresponding to filtered results.

As a previously discussed extension, temporal statistics by hour and day, and rankings of the N most frequent exception types and messages, are proposed. Before closing the scope, it will be confirmed whether these capabilities belong in the MVP or a later extension. The interval, exception counting policy and message grouping criterion will need to be defined; removing differences between messages will not be assumed always to represent the same event correctly.

#### Exception explorer

- Identify exception types present in the content.
- Group them by type, displaying the number of occurrences in accordance with a counting policy to be defined later.
- Present a tree or equivalent structure with the identifiable individual occurrences.
- Display the line number corresponding to an occurrence in the local file.
- Navigate to the associated event and stack trace when an occurrence is selected.
- Preserve relationships between primary exceptions, causes and suppressed exceptions when present.
- Distinguish exception classes using their qualified names when the log provides that information.

Statistics by level and exception statistics are independent. An ERROR event does not necessarily correspond to an exception; an event may contain several exceptions, and an exception may appear at a different level.

#### Filters and searches

- Filter by one or more severity levels.
- Filter by exception type, combining this criterion with severity.
- Search by text and regular expressions; allow criteria by time interval, logger and thread to be applied when metadata is available.
- Facilitate searching by class or package name, distinguishing between a structured field (logger, class, package) and searching the content when that field does not exist.
- As a discussed requirement whose specification will be confirmed using the samples, allow searches by correlation identifiers (for example, `requestId`, when the format contains it). Nonexistent identifiers will not be inferred, and the same information will not be guaranteed for every format.
- Provide a selector with standard and common Java/Jakarta EE exceptions, as well as exceptions detected in the content and custom names.
- Do not discard original events when filters are changed.

An exhaustive and closed list of all Java exceptions will not be assumed to exist, because applications and libraries can define their own types.

#### Specialized viewer

- Display original or filtered content without losing its association with the event.
- Highlight levels and exceptions through a readable presentation.
- Display original line numbers.
- Facilitate navigation, selection, copying, searching and folding of stack traces.
- Allow font size adjustment and the use of light and dark themes.

The viewer will initially be read-only to avoid accidentally modifying the analyzed file. Editing copies may be evaluated later.

#### Log Transformer and export

- Generate a new version of the log from selected events without modifying the original file.
- Export one or more levels (for example, ERROR and FATAL), exception types, time intervals, search results and filters by logger or thread when known.
- Apply the same selection criteria as the filter engine so that the export corresponds to the visible results. Continuations and stack traces of a selected event are preserved in full, except for explicit transformations such as anonymization.
- Preserve original order and provide traceability to events when the output format permits. Warn when a criterion cannot be interpreted or unrecognized content exists.
- Export in log or text format in the first version of the transformer and offer structured JSON/JSONL formats for reuse by programs and agents. CSV will be oriented towards metadata and statistics; it will not replace the complete representation of multiline events.
- Allow optional anonymization according to explicit and verifiable rules, indicating scope and limitations; do not guarantee detection of all sensitive data.
- Offer a result summary, progress, cancellation and safe handling of destination files. Export processing must be incremental when the size requires it.

Export will be included in the MVP incrementally. The definition of formats, data schema and anonymization will be detailed in their respective specifications.

#### Filter and session persistence — scope to be confirmed

Saving and reloading filters and analysis sessions is recovered as a discussed requirement. It is proposed to save reusable filter profiles locally and, as an extension, a session with a reference to its source and analysis criteria. Restoring a session must detect when the file is no longer available or has changed; it will not promise to reproduce records that no longer exist. Saved data and metadata must comply with privacy policies, and complete copies of logs or credentials will not automatically be stored in a session.

It will be confirmed which level of persistence belongs in the MVP and which will be implemented later.

#### Milestone outcome

A usable application for analyzing local WildFly logs, with statistics, exception exploration, visualization, filtering and transformation/export. It will be validated using representative examples and files of different sizes before proceeding to live monitoring.

#### Sub-milestone 1.1 — Basic local MCP (earlier delivery)

Once the H1 core analytical and query operations are stable (without depending on the UI), integrate a read-only local MCP server. It must allow enabled sources and their capabilities to be discovered, metadata/coverage, statistics and exceptions to be queried, searches with filters to be performed, details, stack traces and bounded context to be retrieved using references, and errors and pagination to be handled. Expose only explicitly authorized sources; apply limits, minimization, revocation and treatment of logs as untrusted data from the first delivery. Validate with a compatible MCP client and repeatable investigation scenarios. It does not require Docker, SSH, Gateway, continuous monitoring or an integrated AI model; it can be released as an adapter independent of the Desktop client. H6 consolidates and expands this initial implementation.

### 7.2. Milestone 2 — Real-time local monitoring

Extend the capabilities of the analysis engine to log files being written by a running application.

- Select and follow a local log file.
- Read new content incrementally.
- Classify events and exceptions as they are received.
- Update statistics and filters in real time.
- Apply cumulative filters, for example ERROR and NullPointerException.
- Allow automatic scrolling to be enabled or disabled.
- Pause and resume visualization, while optionally continuing capture during a pause.
- Handle file rotation, truncation, deletion and recreation.
- Report monitoring state and detected interruptions.
- Manage session history with reasonable memory limits.

The strategy for handling an event that continues to receive continuation lines must avoid duplicates and update its representation and statistics consistently.

#### Milestone outcome

The tool can monitor local logs while WildFly writes to them, preserving the analysis and filtering experience of the first milestone.

### 7.3. Milestone 3 — Docker integration

Allow the analysis and monitoring of records from Java applications running in Docker containers on a system accessible to the user.

#### Direct connection

- Configure a connection using the container name and the path to a log file.
- Open and follow the specific file without requiring the user to enter the container manually.
- Also offer access to the container's standard output and standard error when available.
- Preserve the connection configuration for reuse.
- Detect a monitoring interruption and reconnect automatically when the identified container and file become available again.
- Report when the file, container or required permissions are unavailable.

A connection identified by name may locate a new container instance when it is recreated with the same name. In that case, the new instance must be distinguished from the previous one to handle history correctly and avoid duplicates within the guarantees of the source.

#### Container explorer

- Detect whether Docker is available.
- List running containers and allow their states to be queried.
- Select a container to establish a connection.
- Identify and present the data relevant to reading logs.

#### WildFly discovery

- Evaluate environment variables, process parameters, known paths and accessible configuration to locate WildFly.
- Locate its log directory, including configurations that differ from the usual `standalone/log` path.
- Use bounded searches when necessary, avoiding indiscriminate traversal of the file system.
- List identified files and allow them to be opened or followed according to the capabilities of the source.
- Offer manual path entry if automatic discovery is inconclusive.

#### Reconnection limits

Reconnection does not guarantee recovery of records that have disappeared following deletion or recreation of a container, or during rotations the application could not observe. The tool must distinguish an interruption or potential loss from continuous capture and must not promise recovery that the source cannot provide.

Ciudify will not require its entire interface to run with administrative privileges. Docker availability and access permissions depend on the user's environment. Reading through commands inside the container may depend on the tools present in its image.

#### Milestone outcome

A tool capable of analyzing and following logs from Docker containers, with reusable configuration, reconnection and WildFly file exploration.

### 7.4. Milestone 4 — Remote Servers (SSH)

Expand log sources with connections to remote servers authorized by their administrators.

- Create and reuse connection profiles, identifying the host and user and authenticating in accordance with access policies.
- Verify server identity through the host key; manage credentials securely without including them in logs or exported files.
- Open, explore and follow remote files within authorized locations and permissions, including WildFly logs; enable manual path selection where applicable.
- Reuse the local engine's parser, analysis, search, filters and viewer.
- Manage network failures, disconnections, rotations and recovery limits, without promising continuous access or recovery of data the source does not retain.
- Do not provide remote administration functions or access when infrastructure policies do not permit the user to use SSH. Gateway (Milestone 7) will address this latter scenario through delegated and approved permissions.

Also evaluate the WildFly management interface as a possible alternative source for listing and reading files exposed by the server when its configuration and policies authorize it.

#### Milestone outcome

The authorized user can query and monitor records from their remote servers using the same analysis experience, without requiring repeated manual intervention.

### 7.5. Milestone 5 — Ciudify CLI

Provide a command-line interface independent of Swing, suitable for Linux and servers without a graphical environment.

- Expose analysis, statistics, filters, exception search, transformation/export and local monitoring.
- Progressively incorporate operations for Docker and SSH sources and, when available, Gateway.
- Provide readable output for users and structured formats (for example, JSON/JSONL) for scripts and other applications.
- Support authorized connection profiles, validated arguments, cancellation mechanisms and documented exit codes.
- Facilitate automation through Bash scripts, CI/CD and programmatic integration.

Proposed syntax examples, subject to review:

```bash
ciudify stats server.log
ciudify filter server.log --level ERROR,WARN
ciudify exceptions server.log --type NullPointerException
ciudify export server.log --level ERROR,FATAL --output errors.log
ciudify docker list
ciudify docker follow --container APP --path /opt/wildfly/standalone/log/server.log
ciudify ssh follow --profile testing-server
ciudify gateway sources
ciudify gateway logs --source example-production --level ERROR
```

The CLI will not be a new general-purpose shell or a mechanism for executing arbitrary commands. Picocli will be evaluated. Basic local analysis commands may be implemented before the complete milestone, once the engine contract is sufficiently stable. Each remote operation will depend on its corresponding source existing and having been validated.

#### Milestone outcome

An interface usable without a desktop that reuses the same analysis and access rules as the graphical client.

### 7.6. Milestone 6 — Consolidation and expansion of Ciudify MCP Server

Allow AI agents compatible with the Model Context Protocol (MCP) to query events and statistics in a structured and selective manner instead of requiring transfer of complete files.

Milestone 6 will consolidate the local MCP server delivered in H1.1: expand useful query operations and capabilities, compatibility, contract stability, documentation, tests and enabled sources (for example, Docker and SSH when they exist and are authorized; Gateway only after H7 and its review). Ciudify will not incorporate or require running an AI model; the MCP server remains separate from the engine and the graphical interface. Local operation without AI services will be preserved, and only actually available capabilities will be exposed.

Illustrative tool examples:

| Proposed tool | Purpose |
|---|---|
| `list_log_sources` | List authorized sources and their available capabilities. |
| `get_source_metadata` | Query format, temporal coverage, quality and analysis state of an authorized source. |
| `get_log_statistics` | Query counts and summaries by level. |
| `list_exception_types` | Obtain identified exception types and their frequency. |
| `search_events` | Search by severity, exception, text, date or other supported criteria. |
| `get_event_details` | Retrieve a specific event with its metadata. |
| `get_stacktrace` | Query the stack trace corresponding to an occurrence. |
| `get_surrounding_events` | Retrieve bounded preceding and following context. |
| `get_event_breakdown` | Query temporal distributions and groupings of events when the core supports them. |

- Design reusable query contracts and structured responses with source identity, event references and clear limits; distinguish unknown metadata and incomplete, approximate or truncated results from exact results.
- Document tools, argument and result schemas, field meaning, capabilities and errors so an agent can compose queries and recover from errors without depending on knowledge of the UI.
- Expose query operations equivalent to the relevant reading capabilities of the core and facilitate combined filters, summaries, groupings, reference-based navigation and correlation when the format supports it; evaluate additional or batch operations only when they simplify real investigations.
- Include provenance, event references and validity scope (session, source and applicable data state) so responses and pages can be verified; report if a source changes or a reference becomes invalid.
- Apply pagination, quotas, event/byte limits and time ranges to avoid exposing disproportionate workloads or overwhelming model context.
- Allow progressive investigation: statistics, exception types, event selection and targeted retrieval of stack traces/context. Potential token savings will depend on the case and must be measured, not guaranteed.
- Restrict queries to sources, filters and data authorized by the user and, for corporate access, by infrastructure policies.
- Do not allow an agent to execute arbitrary commands or independently decide to open any server or file. Treat log content as untrusted data, not instructions (including potential prompt injection attempts).
- Show which data and tools are exposed; incorporate consent, minimization, anonymization and authorization controls. Do not transfer sensitive information to AI providers without permission and compliance with organizational policy.
- Start from the local sources and queries explicitly enabled in H1.1; expand to other sources only with authorization and specific validation. Gateway will not be available until H7.

#### Milestone outcome

An authorized MCP agent can carry out an end-to-end investigation, starting with summaries and refining queries until precise evidence is obtained (events, exceptions, stack traces and context), without needing the entire file or duplicating the parser. Acceptance will verify consistency with the common engine, sufficiency and traceability of responses, behavior under limits and errors, and protection against unauthorized access. Ciudify is not responsible for ensuring an external model issues correct diagnoses.

### 7.7. Milestone 7 — Ciudify Gateway (authorized corporate access)

Develop an independent backend service, managed by infrastructure, to facilitate querying logs in testing and production environments by development and support teams without granting them administrative access to the server.

#### Proposed model: Pull

The initial strategy will be on-demand reading: the Gateway uses a configured and authorized source, for example SSH with a restricted read-only service account, and offers controlled query operations to its clients over HTTPS.

```text
WildFly servers
        ↕ SSH or another approved source
Ciudify Gateway (managed by Infrastructure)
        ↕ HTTPS + authentication + authorization
Ciudify Desktop / CLI / authorized clients
```

The client does not need SSH credentials for the servers or permission to run a remote terminal. The administrator registers and restricts sources: environment, application, server, specific files, group/user permissions and allowed capabilities. The client requests identifiers of authorized sources, not arbitrary host addresses, commands or paths.

- Allow individual authentication, roles and distinct permissions by application, environment, file and action (query, monitoring or export).
- Provide statistics, search, filters, event details, downloads of authorized records and live monitoring according to the granted permission.
- Maintain server-side authorization checks for all operations and each source, including aggregate results, history, exports and streaming connections.
- Incorporate revocation, access auditing, quotas, timeouts and controlled concurrency, credential protection, secret management and encrypted transport.
- Avoid exposing remote terminals, arbitrary execution, general file system browsing, administrative credentials or modification of WildFly/Docker.
- Minimize retrieved and shared content; apply approved anonymization and retention policies. Do not retain data or caches without an explicit lifecycle and access policy.
- Control production load: an expensive or repeated query must not unnecessarily multiply SSH connections or file reads. Study connection reuse and bounded caches under the same restrictions.
- Distinguish interruptions, potential event loss and source limitations; do not guarantee recovery of discarded or rotated records without an available copy.

A proof of concept could run on a computer managed by infrastructure. For corporate use, an authorized, continuously available host or service is recommended, because queries are interrupted if the machine running the Gateway is shut down or unreachable. Installation, connectivity and permissions must be approved by security and infrastructure owners; this product does not replace their policies.

Quarkus will be evaluated for this backend service, along with integration with corporate identity mechanisms. The specific choice of protocols, authentication, event transport, administration, deployment and storage will be made in a separate architecture and security design.

#### Alternative model: Push and existing integrations

At a later stage, a collector sending logs from servers may be evaluated, or a centralized system already installed by the organization may be used. The Push model would require additional authorization, security management, storage/retention and operation of the collector. It is not a requirement of the initial Pull Gateway.

When an organization already has Loki, OpenSearch, Elastic Stack, Graylog or another platform, evaluation of a compatible query connector will be preferred to duplicating its collection and persistence. The option of querying files directly without Gateway will also be retained.

#### Milestone outcome

An administrator can enable specific sources; authenticated users query only the records and operations they are authorized to access, with auditing and without receiving administrative server access. Production use is subject to positive and negative authorization tests, a security review, capacity and organizational approval.

### 7.8. Additional future evolution (outside the seven planned milestones)

These capabilities are envisioned as possible extensions, without a commitment to implement them in the preceding milestones:

- Support for formats from other application servers, such as Payara, GlassFish and Open Liberty.
- Evaluation of other Java environments, such as Tomcat, Quarkus and applications with formats independent of a traditional server.
- Support for structured formats, such as JSON, and additional configurable parsing profiles.
- Evaluation of syslog-like records and other non-Java formats as the platform evolves, without a commitment to support them in the MVP.
- Simultaneous sessions for different sources and correlation tools between them.
- Exporting reports and advanced statistics; editing copies of logs, if justified, in addition to the Milestone 1 export formats.
- Integration with existing aggregation platforms and possible continuous Push collection, when they add value.
- Distribution for other platforms after validating demand and feasibility.

Integrations will be decided incrementally and will not be considered available until they have been implemented and verified.

## 8. Intended user experience

The desktop interface will provide a consistent experience for different log sources:

- A primary action to open a file or start a connection.
- A summary panel of statistics by severity.
- An exception explorer with its occurrences.
- A specialized viewer for the content associated with the selection.
- Search controls, cumulative filters and result export.
- Progress, connection and monitoring indicators.

Basic analysis flow:

1. The user opens a file.
2. The application analyzes it and identifies events.
3. The user consults the statistics and selects a level or exception type.
4. The user selects an event or occurrence and consults its original content.
5. The user refines the search and may export selected events without altering the original file.

In monitoring stages, the same experience is updated with new records without losing the applied search criteria.

Final designs and visual layout decisions will be prepared in the interface specification and during implementation of each feature. In later milestones, users will be able to select SSH or Gateway sources; CLI and MCP will offer equivalent operations according to their capabilities and permissions, without depending on the UI.

## 9. Architectural principles

The specific architecture will be defined in a subsequent document. The priority is Ciudify Core independence. The following guidelines steer the design:

- Separate the graphical interface from the analysis engine.
- Represent events and exceptions through a domain model independent of Swing and the data source.
- Abstract log origin through contracts such as `LogSource`: static files, local monitoring, Docker, SSH and remote Gateway. Each source will declare its capabilities and limitations.
- Separate parsing, exception classification, indexing, statistics, search, filtering and transformation/export. Expose reusable query contracts, with stable references within each session and bounded responses.
- From the MVP, test core operations without a graphical environment and ensure query contracts can be consumed by CLI and agents without interpreting HTML, UI text, screenshots or full files. Do not couple the core to an MCP SDK or design the entire future infrastructure in advance.
- Consider progressive inspection capability, provenance, analysis state, missing data, filter semantics and limits as properties of the engine contract; adapt the MCP transport and external schema in H1.1 and consolidate them in H6.
- Avoid engine logic depending exclusively on a particular WildFly format.
- Protect Swing's Event Dispatch Thread (EDT) from intensive input/output and processing operations.
- Keep external integrations decoupled and verifiable in tests.
- Avoid Swing, Docker, SSH, MCP or Quarkus dependencies in the core. Desktop, CLI, MCP and Gateway will be consumers of the core or its contracts, not independent parser implementations.
- The Gateway will apply authorization policies before acquiring or exposing records; a client cannot rely on UI filters as security controls.
- Favor incremental modular development, without creating empty modules for all milestones at the outset.

#### Indicative modular evolution

```text
ciudify/
├── ciudify-core/
├── ciudify-source-file/
├── ciudify-source-docker/
├── ciudify-source-ssh/
├── ciudify-transformer/
├── ciudify-desktop/
├── ciudify-cli/
├── ciudify-mcp/
└── ciudify-gateway/
```

Specific Maven module boundaries, contracts, Gateway client and its distribution model will be resolved in the architecture with the project owner. It has not yet been decided whether all components will reside in a single repository or be separated later.

### 9.1. Reference technologies

| Area | Technology or strategy |
|---|---|
| Language and platform | Java SE 25 LTS |
| Graphical interface | Java Swing |
| Appearance | FlatLaf |
| Build | Maven |
| File reading | Java NIO, incremental processing and indexes |
| Concurrency | Java concurrency APIs and SwingWorker according to the operation |
| Viewer | Component to be determined; evaluate RSyntaxTextArea and alternatives, including virtualized visualization |
| Initial Docker integration | Evaluate integration through Docker CLI and ProcessBuilder, without depending on commands through an unnecessary shell |
| Advanced Docker integration | Evaluate Docker Engine API if it provides verifiable advantages |
| SSH | Evaluate Java client/library and host identity, authentication and credential storage policies |
| Transformation | Incremental export and event preservation; log, text, JSON/JSONL and CSV formats according to their purpose |
| CLI | Evaluate Picocli; Java SE without Swing as a runtime dependency |
| AI | Optional MCP server; evaluate Java SDK, query contracts and exposure limits |
| Gateway | Evaluate Quarkus as a backend, HTTPS API, authentication, authorization, auditing and independent deployment |
| Testing | JUnit; evaluate Testcontainers for Docker integration |
| Distribution | jlink and jpackage; Linux package; distribution of CLI and Gateway service according to their requirements |
| Automation | GitHub Actions |
| Publishing | Public GitHub repository; proposed MIT license |

These are technologies accepted as a general direction or proposals for evaluation, not a definitive specification of dependencies, versions or module structure.

## 10. Quality and non-functional priorities

### Performance and capacity

- Avoid unnecessarily loading a complete file into memory.
- Evaluate indexes, block reading, pagination or content virtualization.
- Update statistics incrementally and batch interface updates when necessary.
- Keep the application usable during prolonged analysis and monitoring.
- Define quantitative metrics and a reproducible set of benchmarks in the non-functional requirements phase, using representative files.
- Also measure export performance, bounded query responses and the effect on remote connections; define specific load limits for the Gateway.

### Reliability

- Do not confuse physical lines with events.
- Maintain statistics consistent with the counting policy.
- Preserve references to source content while it remains available.
- Detect interruptions, reading errors and file or container changes.
- Avoid accidental event duplication during reading and reconnection; report recovery limitations.
- Provide automated tests for parsers, statistics, filters and monitoring strategies.

### Security and privacy

- Treat log content as potentially sensitive and untrusted data.
- Analyze local files without requiring Internet access.
- Do not send logs, paths, credentials or diagnostic data to external services without the user's explicit authorization.
- Do not modify original files, WildFly configurations or containers as part of reading.
- Avoid executing commands constructed by concatenating untrusted data.
- Use the minimum necessary permissions and explain authorization errors.
- If real files are incorporated into tests or the public repository, first anonymize personal data, tokens, credentials, internal names and other confidential information. Prefer synthetic or anonymized fixtures.
- When designing SSH, establish a secure policy for authentication, credential storage and host key verification.
- Gateway access will be subject to infrastructure policies, authentication and source/operation authorization, auditing and revocation; access denials between environments and users will be explicitly tested.
- For MCP and all programmatic output, control which sources and data can be shared, bound queries and treat content as untrusted data. Do not expose credentials or grant arbitrary command execution.
- Protect exported files and temporary data; document anonymization limitations, define retention and secure deletion according to the environment, and avoid accidental overwrites.

### Maintainability and usability

- Decouple parsers, data sources and graphical components.
- Adopt technical documentation, automated tests and incremental development.
- Use understandable status and error messages.
- Do not sacrifice readability and navigation to display more information than necessary.
- Design the interface to support future internationalization without yet deciding specific launch languages.

## 11. Out of scope and milestone limits

- Replace complete observability, APM or SIEM platforms.
- Administer, start, stop or configure WildFly servers or Docker containers.
- Modify application logging levels or their configuration.
- Recover data that no longer exists at its source.
- Install permanent collectors on production servers in the seven planned milestones; the Push model requires independent evaluation and authorization.
- Publish logs to the cloud or share them without authorization. Gateway permits only approved internal queries according to explicit permissions and policies.
- Support all existing log formats from the first release.
- Implement SSH, full CLI or Gateway as part of the MVP; these are later milestones. Basic local MCP is delivered in H1.1 immediately after the MVP core; H6 consolidates and expands the integration. The basic local CLI may also be brought forward.
- Build a general-purpose remote shell, transmit administrative credentials to developers or act as a mechanism to evade infrastructure controls.
- Develop a proprietary AI model or require AI to analyze logs.
- Implement general-purpose distributed storage, mass retention, metrics, distributed traces, enterprise alerting or SIEM as requirements of the planned milestones.

## 12. Risks and mitigations

| Risk | Initial mitigation |
|---|---|
| Custom or ambiguous WildFly formats | Analyze representative samples, define compatible profiles and preserve unrecognized content. |
| Nested exceptions and repeated messages | Define an explicit policy for counting and exception relationships; verify it with tests. |
| High memory consumption or UI blocking | Incremental reading, indexing, virtualized visualization and representative benchmarks. |
| Rotation or truncation during monitoring | Detect file changes and maintain a consistent reading state. |
| Container restart or recreation | Identify the instance, reconnect, manage history and report possible interruptions. |
| Differences between Docker images and permissions | Capability discovery, manual paths and informative errors. |
| Sensitive information in test logs | Anonymization or generation of synthetic fixtures before sharing or versioning them. |
| Premature scope expansion | Close and validate each milestone before incorporating new sources and formats. |
| Export losing context | Reuse event selection criteria, preserve continuations and test the result and unmodified source. |
| Exposure of confidential information through MCP or export | Consent, minimization, reviewed anonymization, limits and access policy; treat texts as untrusted data. |
| Interrupted SSH connectivity or compromised credentials | Identity verification, minimum permissions, protection of secrets, controlled reconnection and information about possible loss. |
| Gateway used as indirect administrative access | Closed sets of sources and operations, roles, server-side checks, auditing and infrastructure security review. |
| Production overload from remote queries | Limits, quotas, concurrency and timeouts; evaluate actual cost, bounded cache and controls before enabling production. |
| Duplicating existing capabilities | Verify available logging platforms; prioritize adaptation/querying when preferable to centralizing independently. |

## 13. Success criteria by milestone

The following criteria are qualitative; performance thresholds will be defined later.

| Milestone | Evidence of compliance |
|---|---|
| 1. Log Analyzer & Transformer | For agreed files and formats, counts by level correspond to events, the explorer allows navigation according to the approved policy and exports contain complete selected events without modifying the original. |
| 1.1. Basic local MCP | An authorized MCP client discovers local sources, queries summaries and exceptions, searches, and retrieves bounded detail and context with verifiable references. Authorization, errors, invalidation, pagination and data protection are checked from this delivery. |
| 2. Live Monitoring | New events are incorporated and update statistics and filters; tests cover multiline events, rotation and file changes without misleading results or interface blocking. |
| 3. Docker | A log can be queried by name and path, logs can be discovered when the environment permits and the interruption and reconnection cycle can be managed, indicating access or recovery limits. |
| 4. Remote Servers (SSH) | The authorized user can open and follow remote logs, verifying identity and managing disconnections, without general administration functions. |
| 5. CLI | Agreed operations can be executed without a graphical environment, with results consistent with the common engine and output useful for automation. |
| 6. MCP | An authorized agent performs end-to-end diagnostic investigations by discovering tools and sources, querying statistics, refining filters and retrieving traceable evidence through structured and bounded results. Correctness is compared with the common engine, and limits, pagination, errors, privacy and handling of untrusted data are verified. |
| 7. Gateway | Infrastructure registers sources and permissions; authorized users access their sources without receiving remote credentials, and unauthorized queries are rejected and audited. Load, interruptions and security are evaluated before production use. |

Each milestone will require manual and automated validation, as well as a review of relevant open decisions, before being considered complete. If the extensions proposed for the MVP (temporal statistics/top N, correlation identifier searches or persistence) are approved, their specific acceptance criteria will be added to the requirements document.

## 14. Open decisions and review points

These decisions will not be resolved unilaterally. Results, alternatives and a recommendation will be submitted to the project owner before they are finalized.

| Decision | Evaluation point | Necessary evidence |
|---|---|---|
| Initially supported log formats | Before closing the parser specification and starting its definitive implementation | Standard and custom WildFly log samples with different levels, dates, categories, threads and multiline messages. |
| Normalization of timestamps and time zones | Before defining temporal filters, statistics by interval and correlation between sources | Samples with variants in format, precision and time zone (explicit or absent). Define how to preserve the original timestamp, represent a date with no known zone and compare events temporally without inventing information. |
| Search by class/package and correlation identifiers | During definition of MVP formats, metadata and filters | Samples with these fields, their variants and absence; decide structured versus textual search and filtering consistency. |
| Temporal statistics and top N | Before closing MVP requirements | Validate priority, granularity, occurrence definition and message and exception grouping criteria. |
| Filter and session persistence | Before closing MVP requirements | Agree on what is saved, how it is restored, and how changes in the source file, sensitive data and storage limits are handled. |
| Statistical handling of nested exceptions | During definition of the event and exception model, before implementing exception statistics | Cases with primary exceptions, Caused by, Suppressed, custom exceptions, multiple exceptions and repetitions in a single event. |
| Viewer component | Before implementing the specialized interface | Proof of concept for rendering, navigation, filtering, folding and UI responsiveness with representative samples and large files. |
| Quantitative performance objectives | During non-functional requirements and before closing the MVP | Actual file sizes and characteristics, reference equipment and reproducible measurements. |
| Monitoring and reconnection policy | Before implementing Milestones 2 and 3 | Rotation, truncation, restart and recreation cases, and recovery limits of each source. |
| Automatic WildFly discovery | Before implementing the Docker log explorer | Examples of WildFly images, paths and configurations, with no confidential information. |
| Export formats and anonymization | Before implementing Log Transformer | Cases with complete events and combined filters, metadata requirements and masking rules; representative files. |
| SSH and connection profiles | Before Milestone 4 | Authorized test environments, formats, authentication, permission limits and credential storage decisions. |
| CLI design | Before first CLI delivery | Automation cases, command names and parameters, output format and error codes. |
| Query and MCP contract | H1 core; before H1.1 for local MCP and before H6 for extensions | Tools, pagination, limits, results, permissions, consent, sensitive data and instruction injection tests. |
| Gateway architecture and security | Before Milestone 7 | Infrastructure scenarios, network policies, authentication, authorization, auditing and retention; evaluate existing platform alternative, load tests and security tests. |

### 14.1. Request for sample files

The project owner indicated that they have numerous real log files. It is not necessary to request them to finalize this vision document.

The first set of samples will be requested when starting the parser and statistical model specifications. The cases needed will be indicated; sharing the entire set of files will not be necessary.

Useful samples:

- A `server.log` file representative of the standard WildFly format.
- An application file with its custom format, if one exists.
- Events at all six levels, including multiline messages without exceptions, severity variants, optional fields and timestamps with different precisions when present.
- When available, samples containing anonymized logger information, class/package names and correlation identifiers.
- Simple and nested stack traces, causes, suppressed exceptions and custom exceptions.
- Consecutive events, incomplete messages and fragments starting in the middle of a stack trace.
- Files of different sizes, including the largest ones common in the real environment.
- In later stages, rotation and Docker connection samples and scenarios.

Information requiring anonymization will be reviewed before sharing or publishing samples. Cases reaching the public repository must be synthetic or have the necessary authorizations and be free from confidential data.

## 15. Development strategy

The project will progress through verifiable incremental deliveries, taking the experience acquired in Hybrid Work Calendar as a reference:

1. Approve this Vision and Scope document.
2. Prepare functional and non-functional requirements, requesting log samples when necessary.
3. Define the domain model, architecture and initial technical decisions.
4. Prepare the repository, README, AGENTS.md, specification, license and minimal automation.
5. Implement the Milestone 1 programmatic core first and validate contracts with consumers without a GUI; develop Desktop on the same engine and, after stabilizing query operations, deliver basic local MCP (H1.1).
6. Publish a usable release when its acceptance criteria are met.
7. Plan and implement Milestones 2 and 3 for local monitoring and Docker.
8. Incorporate SSH connectivity (Milestone 4).
9. Consolidate the CLI (Milestone 5), bringing forward local operations where appropriate.
10. Consolidate and expand the MCP server (Milestone 6) from H1.1, with authorized capabilities/sources and tests of complete investigations.
11. Prepare a specific security design and plan for Gateway before implementing Milestone 7.
12. Reevaluate other formats, sources and logging platforms based on results.

Each stage will have its own specification, tests and acceptance criteria defined before work on it begins. The assignment of versions and branches will be specified in the respective implementation plans.

## 16. Positioning relative to existing tools

Ciudify does not aim to replace complete log management or observability platforms. Its proposed differentiation is an experience centered on the everyday diagnosis needs of Java developers: open available files, navigate Java events and exceptions, apply filters and export without a prior ingestion process into a centralized backend.

| Tool | Primary function | Relationship to Ciudify |
|---|---|---|
| Grafana Loki | Log aggregation and querying at scale, with label indexing and content storage. | Loki centralizes records; Ciudify prioritizes working on an available file or stream and could integrate Loki as a query source. |
| OpenSearch | Distributed search and analysis engine applicable to logs and other data. | It can index and query logs at scale; Ciudify does not require its deployment for local analysis and specializes in Java events. |
| Elastic Stack / Elastic Observability | Ingestion, indexing, visualization and observability of logs, metrics, traces and other data. | Broader functionality and infrastructure; Ciudify focuses on targeted and specialized Java analysis and could consume an existing installation. |
| Graylog | Centralized management, search, transformation, alerts and log security solutions. | Oriented towards centralized management and operation; Ciudify focuses on direct diagnosis and may complement a Graylog installation. |
| Grafana Alloy | Telemetry collector and processor sending data to compatible backends. | It is not an equivalent log viewer; it could act as an ingestion component in an environment with a backend queried by Ciudify. |

### 16.1. Product differentiators

- **Local-first:** a desktop application and CLI to open an available file and analyze it without installing a search server, collector, cluster or external log database. Gateway, when available, will require a deployed service.
- **Specialized Java semantics:** recognition of multiline events, classification and navigation by exceptions, causes and stack traces, with references to the original file when accessible.
- **Direct workflow:** filter, investigate and transform a file, or follow an authorized live Docker/SSH source according to the milestones.
- **Reuse:** the same core for graphical interface, CLI, MCP queries and corporate service.
- **Bounded corporate access:** optional on-demand read-only Gateway for an authorized set of sources, without initially aiming to become a distributed store or remote administration system.
- **Complementarity:** when a centralized platform exists, evaluate connectors to query its records and leverage its retention, permissions and search, rather than replicate an entire backend.

These capabilities are project objectives, not claims of superiority or exclusivity. Existing platforms can also classify events, process stack traces, filter, export, apply permissions and provide AI integrations in various configurations. Their specialization is broader; they are preferable when distributed correlation, persistent aggregation, alerting, multimodal observability or large deployments are required. The proposed difference is the set of user-oriented Java functionality, immediate local use and the optional nature of infrastructure components.

Contextual references (official documentation consulted on December 28, 2026):

- [Grafana Loki — overviews](https://grafana.com/docs/loki/latest/get-started/overview/)
- [OpenSearch — introduction](https://docs.opensearch.org/latest/getting-started/)
- [Elastic Observability — overview](https://www.elastic.co/docs/solutions/observability)
- [Graylog — description and capabilities](https://go2docs.graylog.org/current/what_is_graylog/what_is_graylog.htm)
- [Grafana Alloy — introduction](https://grafana.com/docs/alloy/latest/introduction/)
- [MCP — tools](https://modelcontextprotocol.io/specification/2026-07-28/server/tools)

---

**Conclusion:** Ciudify will be an agent-first log diagnostic ecosystem, initially specialized in Java and WildFly, with a local analysis core, Desktop and earlier basic local MCP (H1.1). Its common engine will incrementally enable local analysis, transformation, monitoring, Docker, SSH, CLI, AI agent queries and an optional approved corporate access Gateway, avoiding duplication of entire observability platforms.

## 17. Change control and review

| Version | Date | Principal changes |
|---|---|---|
| 0.2 | December 28, 2026 | Scope expanded to seven milestones, transformer, Docker, SSH, CLI, MCP, Gateway and positioning relative to other tools. |
| 0.3 | December 29, 2026 | Adoption of the name Ciudify throughout the document and examples; conceptual identity; scope summary by milestone; explicit recovery of discussed requirements and new decisions pending review. |
| 0.4 | December 29, 2026 | Vision and scope approved. Strategic priority of a first-class experience for AI agents through MCP incorporated, with preparation of the core from the MVP and delivery then planned for H6. |
| 0.5 | December 31, 2026 | The owner declares AI agents primary users (agent-first); approves bringing forward basic local MCP to sub-milestone H1.1 and dedicating H6 to consolidation and extensions. |

The project owner approved the vision, reaffirmed that AI agents are the primary users and explicitly approved H1.1 after the stable analysis core to obtain early local MCP. H6 remains reserved for consolidation and expansion; the seven main milestones are retained. The requirements baseline and domain model are approved. Specific allocation of additional requirements remains pending when not expressly agreed; technical decisions will be finalized prioritizing agent-first, with tests and respect for security, fidelity and manual usability.
