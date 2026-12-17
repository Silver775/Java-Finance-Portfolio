#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if ! command -v mvn >/dev/null 2>&1; then
  echo "error: Maven (mvn) was not found on PATH; install Maven 3.9+ and JDK 21." >&2
  exit 12
fi
if ! command -v java >/dev/null 2>&1; then
  echo "error: Java (java) was not found on PATH; install JDK 21." >&2
  exit 12
fi

mvn -q -DskipTests package
echo "RISKLENS build completed: target/risklens-1.0.0.jar"
