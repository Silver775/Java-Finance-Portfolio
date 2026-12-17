#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if ! command -v mvn >/dev/null 2>&1; then
  echo "error: Maven (mvn) was not found on PATH; install Maven 3.9+ and JDK 21." >&2
  exit 12
fi

mvn -q verify
echo "FINROUTE checks passed: unit/integration tests, JaCoCo coverage gate and Checkstyle."
