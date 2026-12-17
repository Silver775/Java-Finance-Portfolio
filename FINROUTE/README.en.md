# FINROUTE

**[Leer esta documentación en español](README.md)**

**Payment routing and fee simulation engine with Java 21, deterministic CSV inputs and text/JSON reports**

FINROUTE reads a catalog of payment rails (fees, amount limits, daily capacity and settlement time) and a file of payment instructions. It validates every instruction, rejects invalid rows with a stable reason code, assigns valid instructions to the cheapest eligible rail and renders a reproducible report as text or JSON.

> Educational portfolio project. It uses fictional data, does not connect to real payment networks, does not move real balances or accounts and is not a production treasury system.

## Features

- Java 21 command-line application built with picocli and packaged as an executable JAR (`target/finroute-1.0.0.jar`).
- Strict rail CSV loading: any invalid row is a fatal error with line number and reason.
- Tolerant instruction CSV loading: invalid rows are rejected with stable codes and the rest of the batch continues.
- Deterministic routing engine: ascending priority, then ascending instruction id; each instruction picks the active rail in the same currency with sufficient amount limits and remaining capacity that charges the lowest fee (ties: shorter settlement, then lower `rail_id`).
- Integer minor-unit fees with half-up rounding and per-rail minimum and maximum caps; no floating point.
- Daily rail capacity: rails with a positive capacity consume it as instructions are routed; `0` means unlimited.
- Fixed-column text and two-space indented JSON reports, both with `\n` line endings and stable ordering.
- Distinct exit codes: `0` success, `2` usage error, `4` rejected instructions found (default policy) and `12` fatal error.
- `build.sh`, `check.sh`, `run.sh`, `Makefile`, fictional sample data and quality gates with JaCoCo and Checkstyle.

## Requirements and execution

Requires JDK 21 and Maven 3.9 or newer. Verified locally with Temurin JDK 21.0.13.1 and Apache Maven 3.9.16 on Windows. From this directory:

```bash
./build.sh
./run.sh
./check.sh
```

- `./build.sh` runs `mvn -q -DskipTests package` and produces `target/finroute-1.0.0.jar` (a shaded JAR with all dependencies).
- `./run.sh` runs the JAR against the sample data, writes `output/finroute-report.txt` and `output/finroute-report.json` and prints the text report. It returns `4`, which is expected because the sample batch contains rejected instructions; `--fail-on never` forces `0`.
- `./check.sh` runs `mvn -q verify`: unit and integration tests, the JaCoCo 85 % line and branch coverage gate, and Checkstyle (test sources included).

`Makefile` targets:

```bash
make build
make check
make run
make clean
```

If the JAR is missing, `./run.sh` builds it first. Sample data lives in `data/rails.csv` and `data/instructions.csv`.

## CLI usage

```text
Usage: finroute [-hV] [--fail-on=rejects|never] [--format=text|json]
                --instructions=CSV [--output=FILE] --rails=CSV
Routes fictional payment instructions to the cheapest eligible rail.
```

| Option | Required | Description |
|---|---|---|
| `--rails=CSV` | Yes | Rail tariff CSV file. |
| `--instructions=CSV` | Yes | Payment instruction CSV file. |
| `--format=text\|json` | No | Report format: `text` (default) or `json`. |
| `--output=FILE` | No | Write the report to `FILE` (UTF-8, `\n`) instead of standard output. |
| `--fail-on=rejects\|never` | No | Exit policy: `rejects` (default, returns `4` when anything is rejected) or `never` (always `0` when the run succeeds). |
| `-h`, `--help` | — | Print help and exit with `0`. |
| `-V`, `--version` | — | Print `finroute 1.0.0` and exit with `0`. |

Examples:

```bash
# Text report on standard output (returns 4 with the sample data)
java -jar target/finroute-1.0.0.jar --rails data/rails.csv --instructions data/instructions.csv

# JSON report to a file, forcing exit code 0
java -jar target/finroute-1.0.0.jar --rails data/rails.csv --instructions data/instructions.csv \
  --format json --output output/finroute-report.json --fail-on never
```

### Exit codes

| Code | Meaning |
|---:|---|
| `0` | Successful run (no rejects or `--fail-on never`). |
| `2` | picocli usage error: unknown option, missing required option or invalid option value. |
| `4` | The report contains at least one rejected instruction and `--fail-on` is `rejects` (the default). |
| `12` | Fatal error: missing file, invalid CSV header, invalid rail row, I/O error or any unhandled exception. The message is written to `stderr` as `error: <message>`. |

picocli help output is rendered without ANSI colours so console and CI output stay stable.

## Input formats

Both files are read as UTF-8 with Apache Commons CSV (`CSVFormat.DEFAULT`: header on the first line, standard double quotes, empty lines ignored and every value trimmed). The header must match the expected names and order exactly; otherwise the process exits with code `12`. Empty lines are ignored and not numbered: in messages and reports the header is line `1` and the first data row is line `2`.

### `rails.csv`

Expected header:

```csv
rail_id,name,currency,fixed_fee_minor,variable_fee_bps,min_fee_minor,max_fee_minor,min_amount_minor,max_amount_minor,daily_capacity_minor,settlement_minutes,active
```

Every row is validated strictly; the first invalid row aborts the run with `invalid rails file: line <N>: <reason>`:

| Field | Rule |
|---|---|
| `rail_id` | `^[A-Z][A-Z0-9-]{1,23}$` and unique within the file. |
| `name` | Non-blank text, 1 to 60 characters. |
| `currency` | Exactly 3 uppercase letters (`EUR`, `GBP`, `USD`, ...). |
| `fixed_fee_minor` | Integer between `0` and `1,000,000,000,000`. |
| `variable_fee_bps` | Integer between `0` and `10000` (basis points; `10` = 0.10 %). |
| `min_fee_minor` | Integer between `0` and `1,000,000,000,000`. |
| `max_fee_minor` | Integer `>= min_fee_minor` and `<= 1,000,000,000,000`. |
| `min_amount_minor` | Integer between `1` and `1,000,000,000,000`. |
| `max_amount_minor` | Integer `>= min_amount_minor` and `<= 1,000,000,000,000`. |
| `daily_capacity_minor` | Integer between `0` and `1,000,000,000,000,000`; `0` = unlimited. |
| `settlement_minutes` | Integer between `0` and `10080` (7 days). |
| `active` | `true` or `false` (case-insensitive). Inactive rails are loaded but never eligible. |

Zero data rows are allowed (empty catalog): every valid instruction is then rejected with `NO_ELIGIBLE_RAIL`.

### `instructions.csv`

Expected header:

```csv
instruction_id,client_id,currency,amount_minor,priority
```

Each row is checked in this order; the first failing check determines the reject and the row is not processed:

| Order | Check | Reject reason |
|---:|---|---|
| 1 | Exactly 5 columns | `INVALID_COLUMNS` |
| 2 | `instruction_id` matches `^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$` | `INVALID_INSTRUCTION_ID` |
| 3 | `client_id` matches the same expression | `INVALID_CLIENT_ID` |
| 4 | `currency` matches `^[A-Z]{3}$` | `INVALID_CURRENCY` |
| 5 | `amount_minor` is an integer between `1` and `1,000,000,000,000` | `INVALID_AMOUNT` |
| 6 | `priority` is an integer between `1` and `9` | `INVALID_PRIORITY` |
| 7 | `instruction_id` did not appear in an earlier valid row | `DUPLICATE_INSTRUCTION_ID` |

Format rejects keep the raw identifier from the row (empty when the cell is empty); `INVALID_COLUMNS` shows the first column when present. Rejects are sorted by ascending line number in the report. A validation reject never stops the batch.

## Routing rules

1. **Processing order**: valid instructions are sorted by ascending `priority` and then by ascending `instruction_id` (lexicographic order). Lower-priority numbers are routed first and consume capacity first.
2. **Rail eligibility**: the rail must be `active`, have the same currency as the instruction, satisfy `min_amount_minor <= amount_minor <= max_amount_minor` and, when its daily capacity is positive, keep enough remaining capacity (`remaining >= amount_minor`). Capacity is reduced by the amount of every instruction routed to that rail.
3. **Fee**: `clamp(fixed_fee_minor + round_half_up(amount_minor * variable_fee_bps / 10000), min_fee_minor, max_fee_minor)`. Half-up rounding uses integer arithmetic: `(amount_minor * variable_fee_bps + 5000) / 10000`; the fee never leaves `[min_fee_minor, max_fee_minor]`.
4. **Selection**: among eligible rails, the one with the lowest fee wins. Ties: lower `settlement_minutes`; if still tied, lexicographically lower `rail_id`.
5. **No eligible rail**: the instruction is rejected with `NO_ELIGIBLE_RAIL` and consumes no capacity.
6. **Rail usage**: only rails that routed at least one instruction are listed, sorted by `rail_id`. Remaining capacity is `unlimited` (JSON `null`) when the rail capacity is `0`; otherwise the remaining capacity is shown and may reach `0.00`.
7. **Currency totals**: routed instructions are grouped by currency, sorted by ascending currency code, with routed count, amount sum and fee sum.

All amounts are `long` minor units (cents) and are only formatted with two decimals and a dot in reports (`25.00`, `0.08`).

## Result with the sample data

`data/rails.csv` defines 7 rails (6 active and the inactive `LEGACY-EUR`) and `data/instructions.csv` contains 17 fictional instructions. Verified result: **10 routed and 7 rejected**.

### Routed (in processing order)

| # | Line | Instruction | Client | Currency | Amount | Rail | Fee | Settlement |
|---:|---:|---|---|---|---:|---|---:|---:|
| 1 | 2 | INS-1001 | CLI-001 | EUR | 25.00 | EU-INSTANT | 0.08 | 1 min |
| 2 | 3 | INS-1002 | CLI-002 | EUR | 25.00 | EU-INSTANT | 0.08 | 1 min |
| 3 | 6 | INS-1005 | CLI-005 | EUR | 3000.00 | EU-CORE | 0.55 | 240 min |
| 4 | 4 | INS-1003 | CLI-003 | EUR | 25.00 | EU-CORE | 0.25 | 240 min |
| 5 | 5 | INS-1004 | CLI-004 | EUR | 100.00 | EU-BATCH | 0.02 | 1440 min |
| 6 | 9 | INS-1008 | CLI-008 | GBP | 500.00 | UK-FAST | 0.55 | 3 min |
| 7 | 11 | INS-1010 | CLI-010 | USD | 5000.00 | US-WIRE | 1.20 | 30 min |
| 8 | 12 | INS-1011 | CLI-011 | USD | 200.00 | US-ACH | 0.18 | 720 min |
| 9 | 7 | INS-1006 | CLI-006 | EUR | 5000.00 | EU-CORE | 0.75 | 240 min |
| 10 | 10 | INS-1009 | CLI-009 | USD | 3600.00 | US-WIRE | 1.20 | 30 min |

Sample batch notes: `EU-INSTANT` has a daily capacity of `5000` and exhausts it with the first two 2500 instructions (priority 1), so INS-1003 (priority 2) can no longer use it and moves to `EU-CORE`. `INS-1004` (priority 2) picks `EU-BATCH` because its fee (0.02) is lower than `EU-CORE` (0.26). In USD, `INS-1009` ties at fee `120` between `US-ACH` and `US-WIRE` and `US-WIRE` wins on shorter settlement (30 vs 720 minutes).

### Rejected

| Line | Instruction | Reason |
|---:|---|---|
| 8 | INS-1007 | `NO_ELIGIBLE_RAIL` (EUR 6,000,000 amount with no active rail accepting it) |
| 13 | INS-1012 | `INVALID_AMOUNT` (`amount_minor` = 0) |
| 14 | INS-1013 | `INVALID_CURRENCY` (`euro`) |
| 15 | INS-1014 | `NO_ELIGIBLE_RAIL` (no active JPY rail) |
| 16 | INS-1004 | `DUPLICATE_INSTRUCTION_ID` (repeats the identifier from line 5) |
| 17 | INS-1015 | `INVALID_PRIORITY` (priority 10) |
| 18 | *(empty)* | `INVALID_INSTRUCTION_ID` (empty identifier) |

### Rail usage and totals

| Rail | Currency | Routed | Amount | Fees | Remaining capacity |
|---|---|---:|---:|---:|---:|
| EU-BATCH | EUR | 1 | 100.00 | 0.02 | unlimited |
| EU-CORE | EUR | 3 | 8025.00 | 1.55 | unlimited |
| EU-INSTANT | EUR | 2 | 50.00 | 0.16 | 0.00 |
| UK-FAST | GBP | 1 | 500.00 | 0.55 | unlimited |
| US-ACH | USD | 1 | 200.00 | 0.18 | unlimited |
| US-WIRE | USD | 2 | 8600.00 | 2.40 | unlimited |

| Currency | Routed | Amount | Fees |
|---|---:|---:|---:|
| EUR | 6 | 8175.00 | 1.73 |
| GBP | 1 | 500.00 | 0.55 |
| USD | 3 | 8800.00 | 2.58 |

Summary: `routed=10, rejected=7`.

## Report formats

### Text

Header `FINROUTE routing report` underlined with `=`, followed by `Routed payments (N):`, `Rejected instructions (N):`, `Rail usage (N):`, `Totals by currency:` and the final line `Summary: routed=R, rejected=J`. Empty sections print `(none)`. Columns are padded with spaces and every amount uses two decimals.

### JSON

An object with keys `routes`, `rejects`, `railUsage` and `summary`:

```json
{
  "routes": [
    {
      "line": 2,
      "instructionId": "INS-1001",
      "clientId": "CLI-001",
      "currency": "EUR",
      "amountMinor": 2500,
      "priority": 1,
      "railId": "EU-INSTANT",
      "feeMinor": 8,
      "settlementMinutes": 1
    }
  ],
  "rejects": [
    { "line": 8, "instructionId": "INS-1007", "reason": "NO_ELIGIBLE_RAIL" }
  ],
  "railUsage": [
    {
      "railId": "EU-INSTANT",
      "currency": "EUR",
      "routedCount": 2,
      "amountMinor": 5000,
      "feeMinor": 16,
      "remainingCapacityMinor": 0
    }
  ],
  "summary": {
    "routedCount": 10,
    "rejectedCount": 7,
    "totalsByCurrency": {
      "EUR": { "routedCount": 6, "amountMinor": 817500, "feeMinor": 173 }
    }
  }
}
```

The real JSON output is indented with two spaces and object keys appear in the order shown; `remainingCapacityMinor` is `null` for rails without a capacity limit. Files produced by `./run.sh` are `output/finroute-report.txt` and `output/finroute-report.json` (ignored by Git).

## Sample data

- `data/rails.csv`: 7 fictional EUR, GBP and USD rails with fixed and variable fees, amount limits, capacity and settlement; `LEGACY-EUR` is inactive.
- `data/instructions.csv`: 17 fictional instructions covering normal routing, capacity exhaustion, fee ties, inactive rails, currencies without a rail and every reject reason.
- `output/`: destination of `./run.sh` reports (kept in Git through `.gitkeep`).

## Structure

- `src/main/java/com/finportfolio/finroute/FinRouteApplication.java`: entry point, exit codes and fatal error handling.
- `src/main/java/com/finportfolio/finroute/cli/RouteCommand.java`: picocli options and orchestration.
- `src/main/java/com/finportfolio/finroute/csv/`: shared reader, strict rail loader and instruction loader with rejects.
- `src/main/java/com/finportfolio/finroute/service/RoutingEngine.java`: processing order, eligibility, selection, capacity and aggregates.
- `src/main/java/com/finportfolio/finroute/service/FeeCalculator.java`: integer fee calculation.
- `src/main/java/com/finportfolio/finroute/report/`: text and JSON formatters, JSON model and file writer.
- `src/main/java/com/finportfolio/finroute/model/`: immutable records, enums and money formatting.
- `src/main/java/com/finportfolio/finroute/error/FinRouteException.java`: fatal domain error.
- `src/test/java/`: fee, CSV loading, routing engine, formatter and CLI tests.
- `tests/casos_prueba.md`: test-case catalogue (Spanish).
- `docs/funcionamiento.md`: formats, validations, rules and exit codes (Spanish).
- `docs/arquitectura.md`: layers, determinism, design decisions and tests (Spanish).
- `config/checkstyle/checkstyle.xml`: style rules applied to main and test sources.

## Tests and quality

`./check.sh` runs `mvn -q verify`, which compiles with `--release 21`, runs the JUnit 5 suite and applies three quality gates:

- **Tests**: 66 tests (37 CSV loading, 10 CLI/application, 8 routing engine, 6 formatters and 5 fees).
- **JaCoCo 0.8.16 coverage**: 85 % minimum for lines and branches across the project. Local result: 415/426 lines (97.42 %) and 177/186 branches (95.16 %).
- **Checkstyle 13.11.0** (plugin 3.6.0): style rules for main and test sources with a 120-character line length limit.

Tests use JUnit 5.14.5 and AssertJ 3.27.7, temporary files for CSV inputs and captured `PrintWriter` instances to assert CLI output and exit codes. No external services or network access are used. Local reference result: 66 tests passed, 0 failures and 0 errors.

## Continuous integration

Workflow [`../.github/workflows/finroute-ci.yml`](../.github/workflows/finroute-ci.yml) runs on `ubuntu-latest` with Temurin 21 and Maven caching when `FINROUTE/**` or the workflow itself changes. It runs `bash ./build.sh` and `bash ./check.sh` inside `FINROUTE`.

## Known limitations

- It is a deterministic simulation without persistence: every run starts from the two given CSV files and keeps no state between runs. Daily capacity is only consumed within one run.
- There is no currency conversion: an instruction can only use rails in its own currency.
- Holidays, cut-off windows, settlement schedules and congestion are not modelled; `settlement_minutes` is a fixed rail attribute.
- Only text and JSON outputs exist; there is no CSV output or HTTP API.
- The rail CSV does not support partial invalid rows: any error is fatal. The instruction CSV only supports rows with exactly 5 columns; rows with malformed quotes or CSV errors abort the run as a fatal error.
- Large numbers overflowing `long` in fee calculation or sums are not captured as a reject: they surface as a fatal error.
- The bundled data is fictional and the fees are invented; they do not reflect real terms of any payment network.
- It is not a production system and does not replace a real treasury or routing engine.

## License

MIT. See [`../LICENSE`](../LICENSE).
