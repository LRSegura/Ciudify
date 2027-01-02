# Documentation index

This is the approved baseline for Ciudify. The project owner has authorized translating
all repository documentation into English. Preserve the approved technical meaning and
versions; do not change them without the project owner’s approval.

## Approved baseline

| Document | Version | Status | Purpose | Builds on |
|---|---|---|---|---|
| [Vision and Scope](specifications/Ciudify-Vision-and-Scope.md) | 0.5 | Approved | Product vision, users, scope and milestones H1–H7 | – |
| [Functional and Non-Functional Requirements](specifications/Ciudify-Functional-and-Non-Functional-Requirements.md) | 0.3 | Approved; some priorities and thresholds open | Verifiable requirements (`RF-*`, `RNF-*`) | Vision |
| [Domain Model](specifications/Ciudify-Domain-Model.md) | 0.3 | Approved | Domain concepts, invariants and rules | Vision, Requirements |
| [Parser Specification](specifications/Ciudify-Parser-Specification.md) | 0.2 | Approved | How log text becomes events, fragments and exceptions (`PA-*`) | Vision, Requirements, Domain Model |
| [Technical Architecture](specifications/Ciudify-Technical-Architecture.md) | 0.2 | Approved; technical choices subject to PoC | Modules, allowed dependencies, ports and lifecycle | Vision, Requirements, Domain Model, Parser |
| [Initial ADRs](adr/Ciudify-Initial-ADRs.md) | 0.2 | Accepted; some subject to PoC | Technical decisions ADR-001 to ADR-012 | Architecture and its baseline |
| [Query Engine and Core Contracts](specifications/Ciudify-Query-Engine-and-Core-Contracts-Specification.md) | 0.2 | Approved; parameters subject to PoC | Query operations and core contracts (`CQ-*`) | All of the above |
| [H1/H1.1 Implementation Plan](specifications/Ciudify-H1-H1.1-Implementation-Plan.md) | 0.2 | Approved | Increments P0–P5, gates and delivery rules | All of the above |

All eight baseline documents are present. The English translations retain the approved
versions and technical content, including the privacy edits listed below.

**Changes for publication (authorized by the owner on 1 January 2027):**

- Vision and Scope §7.5: the source name in one CLI example was replaced with
  the synthetic name `example-production`.
- Domain Model §2 and Parser Specification §2.1: sample filenames were initially
  replaced with fictional aliases, and a thread/context label in the domain example
  was replaced with an explicitly synthetic label.
- Following the review of PR #2, the owner authorized removing the per-sample
  tables and measured results (file sizes, line and header counts, severity
  distributions and exception-related counts). The samples were assembled from
  fragments of different logs, not complete production logs. The public versions
  retain qualitative technical findings, profile definitions, and synthetic
  examples; they do not substitute fabricated measurements for the removed data.

These publication edits and the language change preserve the approved technical
meaning, document versions and requirements. They do not constitute new parser
measurements or change the working specifications.

## Which document decides

1. Requirements, domain model, parser and core contracts decide **behavior**.
2. ADRs decide **technical choices**.
3. The plan and the increment documents decide **order and scope of work**.

If two documents disagree, stop work on the affected part, describe the conflict and
ask the project owner. Do not invent behavior.

## Current increment

**P1.1 — Technical PoC: Reading, Integrity and Indexing**, experiment implemented,
measured and corrected after two independent reviews; it awaits the owner's review. Working branch:
`spike/local-index-and-streaming`.

- [P1.1 implementation plan](implementation/Ciudify-P1.1-Implementation-Plan.md) (version 1.0, proposed)
- [P1.1 delivery report](implementation/P1.1-Delivery-Report.md), with the findings of both reviews
- [Experiment](../experiments/local-index-and-streaming/README.md): opt-in module, not part of the product
- Normative scope: H1/H1.1 Implementation Plan §§5.1 and 5.3.

**Completed: P0.1 — Project Bootstrap**, accepted by the project owner and integrated
into `main` through [PR #1](https://github.com/LRSegura/Ciudify/pull/1) and
[PR #2](https://github.com/LRSegura/Ciudify/pull/2).

- [P0.1 specification](implementation/Ciudify-P0.1-Project-Bootstrap-Implementation-Plan.md) (version 1.0)
- [P0.1 delivery report](implementation/P0.1-Delivery-Report.md)

Next after P1.1 acceptance: P1.2 — Search, Packaging and Experiments. The full P1
feasibility gate remains open until P1.2 and the owner's review of the evidence.

## Still open

- Optional priorities in section 2.1 of the requirements are not confirmed.
- Performance and capacity limits have not been measured. They are set in P1.
- The MCP contract (P4.0) and the transformer and desktop specifications (P5.0) are not written.
