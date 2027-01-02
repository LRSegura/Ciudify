#!/usr/bin/env bash
# Starts BenchmarkRunner, which validates everything, owns the workspace and decides the exit code.
# This script writes nothing. Without arguments it prints the phases. P11_WORK selects another workspace.
set -euo pipefail
umask 077

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
driver=${P11_SQLITE_JAR:-$HOME/.m2/repository/org/xerial/sqlite-jdbc/3.55.0.0/sqlite-jdbc-3.55.0.0.jar}
java=${JAVA_HOME:?JAVA_HOME must point to JDK 25}/bin/java
[[ -d $here/target/classes && -f $driver ]] || { echo "Build first: ./mvnw -Pp1.1 clean verify" >&2; exit 1; }

exec "$java" --enable-native-access=ALL-UNNAMED -cp "$here/target/classes:$driver" \
  com.ciudify.experiments.localindex.BenchmarkRunner --work "${P11_WORK:-$here/work}" "$@"
