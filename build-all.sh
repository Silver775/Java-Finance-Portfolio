#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APPS=(FINROUTE RISKLENS)

for tool in java mvn; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "error: $tool was not found on PATH; install JDK 21 and Maven 3.9+." >&2
    exit 12
  fi
done

for app in "${APPS[@]}"; do
  echo "== $app: build =="
  (cd "$ROOT/$app" && bash ./build.sh)
done

for app in "${APPS[@]}"; do
  echo "== $app: checks =="
  (cd "$ROOT/$app" && bash ./check.sh)
done

echo "All applications built and verified."
