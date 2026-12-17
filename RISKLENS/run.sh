#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

JAR="target/risklens-1.0.0.jar"
if [ ! -f "$JAR" ]; then
  bash ./build.sh
fi
if ! command -v java >/dev/null 2>&1; then
  echo "error: Java (java) was not found on PATH; install JDK 21." >&2
  exit 12
fi

exec java -jar "$JAR" demo
