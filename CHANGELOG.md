# Changelog

Notable changes to Ciudify are recorded in this file. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

No version has been released yet. Log analysis is not implemented.

### Added

- Maven multi-module build for Java 25 with a pinned, checksum-verified Maven Wrapper.
- `ciudify-core` module, with a test that checks the build environment and no production code.
- Build checks that reject any JDK other than 25 and Maven versions older than 3.10.0.
- Continuous integration workflow for Linux and JDK 25.
- Approved specifications, architecture decision records and implementation plan under `docs/`.
- `AGENTS.md` with working instructions for development agents.
- P1.1 experiment on file reading, integrity and a SQLite metadata index, in an opt-in Maven
  module (`-Pp1.1`). It is not part of the product or of the default build.
