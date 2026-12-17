#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

JAR="target/finroute-1.0.0.jar"
if [ ! -f "$JAR" ]; then
  bash ./build.sh
fi
if ! command -v java >/dev/null 2>&1; then
  echo "error: Java (java) was not found on PATH; install JDK 21." >&2
  exit 12
fi

mkdir -p output
set +e
java -jar "$JAR" --rails data/rails.csv --instructions data/instructions.csv \
  --format text --output output/finroute-report.txt
status=$?
set -e
if [ "$status" -ne 0 ] && [ "$status" -ne 4 ]; then
  exit "$status"
fi

java -jar "$JAR" --rails data/rails.csv --instructions data/instructions.csv \
  --format json --output output/finroute-report.json --fail-on never
cat output/finroute-report.txt
echo "Reports written to output/finroute-report.txt and output/finroute-report.json."
if [ "$status" -eq 4 ]; then
  echo "Exit code 4 is expected: sample data contains rejected instructions (use --fail-on never to force 0)."
fi
exit "$status"
