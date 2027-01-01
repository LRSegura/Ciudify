# Ciudify

Agent-first, open-source runtime log analyzer for developers and AI agents.

Ciudify aims to turn local log files into events, exceptions, statistics and
evidence that can be queried. AI agents are its primary users, through typed and
bounded operations. Developers get the same operations in a desktop application.

## Status

**Early development. Ciudify cannot analyze logs yet.**

The repository contains the build, the approved specifications and an empty core
module. There is no release to install.

| Capability | State |
|---|---|
| Java 25 / Maven build, tests and CI workflow | Available |
| Log parsing, queries and statistics | Planned |
| Local MCP server for AI agents | Planned, right after the analysis core is stable |
| Log export and transformation | Planned |
| Desktop application | Planned |

## Architecture

Ciudify is a modular Maven project. `ciudify-core` will hold the domain logic and
contracts, without depending on a user interface, a database, an MCP SDK or an AI
provider. File access, parsing, indexing, MCP and desktop will be separate modules
around it, each added when it is implemented. `ciudify-core` is the only module today.

## Build

Requirements:

- Linux
- JDK 25, with `JAVA_HOME` pointing to it
- Network access for the first build, to download Maven and the build dependencies

You do not need to install Maven: the repository includes the Maven Wrapper.

```bash
git clone https://github.com/LRSegura/Ciudify.git
cd Ciudify
./mvnw -version
./mvnw -B -ntp clean verify
```

## Documentation

- [Documentation index](docs/README.md): approved specifications, decisions and plan (in English)
- [AGENTS.md](AGENTS.md): instructions for development agents, also useful for contributors
- [CHANGELOG.md](CHANGELOG.md)

Never attach real logs to issues, pull requests or tests. Use synthetic examples.

## License

[MIT](LICENSE)
