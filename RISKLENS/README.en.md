# RISKLENS

**[Leer esta documentación en español](README.md)**

**REST payment risk decision service with Spring Boot, a deterministic rule engine, idempotency and H2 persistence**

RISKLENS evaluates each fictional payment against five configurable risk rules (high amount, cross-border payment, new customer with a high amount, evaluation velocity within 24 hours and recent prior decline), computes a score from 0 to 100, returns `ALLOW`, `REVIEW` or `DECLINE` with the ordered detail of every triggered rule and persists the evaluation and its hit history. It exposes an HTTP API, a deterministic console demo and health counters.

> Educational portfolio project. It uses fictional data, is not a real fraud engine, includes no authentication or high availability and must not be used in production without additional controls.

## Features

- REST API with Spring Boot 3.5.16 and Java 21: create, fetch by id, filtered listing and `/health`.
- Pure, ordered rule engine: all five rules are always evaluated (no short-circuit) and triggered rules are returned in a fixed order.
- Configurable scoring capped at 100 and decision thresholds: `score >= 70` → `DECLINE`, `score >= 30` → `REVIEW`, otherwise `ALLOW`.
- Optional idempotency through the `Idempotency-Key` header: same key and same payment → `200` with `replayed: true` and the stored evaluation; same key and different payment → `409 IDEMPOTENCY_KEY_REUSED`; no key or different keys → a new evaluation.
- Strict JSON body validation with Bean Validation: required fields, patterns, `amountMinor >= 1` and rejection of unknown properties.
- Uniform error envelope `{"error":{"code","message"}}` with stable codes and statuses `400`, `404`, `405`, `409`, `415`, `422` and `500`.
- Local H2 persistence with schema initialized at startup, indexes by customer and date, and rule-hit detail in a child table with cascade delete.
- Injectable clock (`Clock`): system clock by default and a fixed clock in the `demo` profile so output is reproducible.
- Deterministic demo `java -jar target/risklens-1.0.0.jar demo`: no web server, in-memory H2, fixed clock `2026-01-15T10:00:00Z` and sequential ids; prints 10 steps and the `/health` summary and exits with code `0`.
- `build.sh`, `check.sh`, `run.sh`, `Makefile`, fictional sample data and quality gates with JUnit 5, JaCoCo and Checkstyle.

## Requirements and execution

Requires JDK 21 and Maven 3.9 or newer. Verified locally with Temurin JDK 21.0.13.1 and Apache Maven 3.9.16 on Windows. From this directory:

```bash
./build.sh
./run.sh
./check.sh
```

- `./build.sh` runs `mvn -q -DskipTests package` and produces the executable JAR `target/risklens-1.0.0.jar` (it bundles `META-INF/build-info.properties`, the source of the `1.0.0` version returned by `/health`).
- `./run.sh` runs the deterministic demo (`java -jar target/risklens-1.0.0.jar demo`) and exits with `0`.
- `./check.sh` runs `mvn -q verify`: unit and integration tests, the JaCoCo 85 % line and branch coverage gate, and Checkstyle (test sources included).

`Makefile` targets:

```bash
make build
make check
make run
make serve
make clean
```

`make serve` (or `java -jar target/risklens-1.0.0.jar` with no arguments) starts the HTTP API on port `8080` with the H2 file database `./output/risklens`. `./run.sh` builds the JAR when it is missing. Profiles and configuration are described below.

## Quick start

### Deterministic demo

```bash
./run.sh
# equivalent to:
java -jar target/risklens-1.0.0.jar demo
```

The demo uses the `demo` profile (`web-application-type: none`, in-memory H2 `jdbc:h2:mem:risklens-demo;DB_CLOSE_ON_EXIT=FALSE`, fixed clock `2026-01-15T10:00:00Z`, sequential ids `evl_000000000000000000000001`, ...) and calls the services directly without opening ports. Verified output:

```text
RISKLENS deterministic demo
===========================
Profile: demo (web server disabled, in-memory H2, fixed clock 2026-01-15T10:00:00Z, sequential ids)

[01] allow: low-value domestic payment            -> 201 ALLOW   score=0   hits=none id=evl_000000000000000000000001
[02] velocity seed 1                              -> 201 ALLOW   score=0   hits=none id=evl_000000000000000000000002
[03] velocity seed 2                              -> 201 ALLOW   score=0   hits=none id=evl_000000000000000000000003
[04] velocity seed 3                              -> 201 ALLOW   score=0   hits=none id=evl_000000000000000000000004
[05] velocity trigger: 4th payment in 24h window  -> 201 REVIEW  score=50  hits=HIGH_AMOUNT+VELOCITY_24H id=evl_000000000000000000000005
[06] new customer + high amount + cross-border    -> 201 REVIEW  score=45  hits=CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT id=evl_000000000000000000000006
[07] replay: same Idempotency-Key and payload     -> 200 REVIEW  score=45  hits=CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT id=evl_000000000000000000000006 replayed=true
[08] reuse Idempotency-Key with different amount  -> 409 IDEMPOTENCY_KEY_REUSED
[09] decline: new customer + high amount + cross-border -> 201 DECLINE score=75  hits=HIGH_AMOUNT+CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT id=evl_000000000000000000000007
[10] prior-decline review: cross-border after decline -> 201 REVIEW  score=35  hits=CROSS_BORDER+PRIOR_DECLINE_24H id=evl_000000000000000000000008

[health] status=UP version=1.0.0 rulesVersion=1 counts=ALLOW:4 REVIEW:3 DECLINE:1 total:8
Demo completed successfully.
```

Steps illustrated: low-value domestic payment (`ALLOW`, 0 points); three seed payments for one customer; a fourth payment of 100,000 minor units triggering `HIGH_AMOUNT` (+30) and `VELOCITY_24H` (+20) → `REVIEW` with 50; a new customer with 60,000 and a card country different from the IP country → `REVIEW` with 45 (`CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`); replay of the same key with `replayed=true`; reuse of the key with another amount → `409`; a new customer with 150,000 USD and different countries → `DECLINE` with 75; and a 1,000 cross-border payment after the decline → `REVIEW` with 35 (`CROSS_BORDER` + `PRIOR_DECLINE_24H`). The 8 persisted evaluations end up as `ALLOW:4 REVIEW:3 DECLINE:1`.

If the demo fails (for example with an invalid setting such as `demo --risklens.rules.decline-threshold=10`), the error is written to `stderr` as `error: <cause>` and the process exits with code `12`.

### HTTP server

```bash
# API on http://localhost:8080 with H2 in ./output/risklens
java -jar target/risklens-1.0.0.jar

# Another port and an in-memory database
java -jar target/risklens-1.0.0.jar --server.port=18080 \
  --spring.datasource.url='jdbc:h2:mem:risklens-local;DB_CLOSE_DELAY=-1'
```

### `curl` walkthrough

```bash
BASE=http://localhost:8080

# 1. Health and counters
curl -s "$BASE/health"

# 2. Create an evaluation with an idempotency key (201, Location: /evaluations/evl_...)
curl -s -i -X POST "$BASE/evaluations" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: sample-review-1' \
  -d '{"customerId":"CUST-1002","merchantId":"MER-2002","amountMinor":60000,"currency":"EUR","cardCountry":"DE","ipCountry":"FR"}'

# 3. Repeat the same request: 200 with replayed=true and the same id
curl -s -X POST "$BASE/evaluations" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: sample-review-1' \
  -d '{"customerId":"CUST-1002","merchantId":"MER-2002","amountMinor":60000,"currency":"EUR","cardCountry":"DE","ipCountry":"FR"}'

# 4. Fetch and list
curl -s "$BASE/evaluations/<id>"
curl -s "$BASE/evaluations?decision=REVIEW&limit=10"
curl -s "$BASE/evaluations?customerId=CUST-1002"
```

The real server can be exercised with the fictional bodies in `data/sample_payments.json`.

## Risk rules

Every payment is always evaluated against the five rules in this order. A rule that matches adds its points and an entry to `ruleHits`; rules that do not match add nothing.

| Order | Code | Default points | Condition (defaults) |
|---:|---|---:|---|
| 1 | `HIGH_AMOUNT` | 30 | `amountMinor >= 100000` |
| 2 | `CROSS_BORDER` | 20 | `cardCountry != ipCountry` |
| 3 | `NEW_CUSTOMER_HIGH_AMOUNT` | 25 | No prior evaluations for the customer (all-time history) and `amountMinor >= 50000` |
| 4 | `VELOCITY_24H` | 20 | At least 3 prior evaluations for the customer with `createdAt >= now - 24h` |
| 5 | `PRIOR_DECLINE_24H` | 15 | At least 1 prior `DECLINE` evaluation for the customer with `createdAt >= now - 24h` |

- `rawScore` is the sum of points of triggered rules; `score = min(100, rawScore)`.
- Decision: `score >= declineThreshold` (70) → `DECLINE`; `score >= reviewThreshold` (30) → `REVIEW`; otherwise `ALLOW`.
- History is computed **before** inserting the current evaluation: the evaluation itself never counts as prior.
- `NEW_CUSTOMER_HIGH_AMOUNT` uses the all-time total of prior evaluations for the customer, even days later. Window rules (`VELOCITY_24H` and `PRIOR_DECLINE_24H`) only count evaluations with `created_at >= now - window` (inclusive boundary: exactly 24 h later still counts; one second later it no longer does).
- Timestamps are truncated to seconds before persisting and comparing.
- `ruleHits` descriptions are deterministic:
  - `HIGH_AMOUNT`: `Amount <amount> is at or above the high-amount threshold <threshold>.`
  - `CROSS_BORDER`: `Card country <card> differs from IP country <ip>.`
  - `NEW_CUSTOMER_HIGH_AMOUNT`: `No prior evaluations for customer and amount <amount> is at or above <threshold>.`
  - `VELOCITY_24H`: `Customer has <n> prior evaluations within <window> (threshold <threshold>).`
  - `PRIOR_DECLINE_24H`: `Customer has <n> prior DECLINE evaluations within <window> (threshold <threshold>).`

Examples with default settings: domestic payment of 2500 from a known customer → `ALLOW` 0; payment of 2500 with card `DE` and IP `FR` → `ALLOW` 20; customer's first payment of 60,000 with different countries → `REVIEW` 45; customer's first payment of 150,000 with different countries → `DECLINE` 75; payment of 1000 from a customer with a `DECLINE` in the last 24 h and different countries → `REVIEW` 35.

## HTTP API

All requests and responses use JSON (`application/json`) except unsupported content errors. Timestamps are ISO-8601 UTC strings with second precision (for example `2026-01-15T10:00:00Z`). Errors use the envelope `{"error":{"code":"...","message":"..."}}`.

| Method and path | Description | Responses |
|---|---|---|
| `POST /evaluations` | Evaluates a payment. JSON body with `customerId`, `merchantId`, `amountMinor`, `currency`, `cardCountry`, `ipCountry`. Optional `Idempotency-Key` header. | `201` new (with `Location: /evaluations/{id}`), `200` replay (`replayed: true`, no `Location`), `409` key reused with another payment, `415` non-JSON content, `422` validation, body or key error |
| `GET /evaluations/{id}` | Fetches a stored evaluation. | `200`, `404 EVALUATION_NOT_FOUND` |
| `GET /evaluations?decision=&customerId=&limit=50` | Lists evaluations newest first. Exact `decision` (`ALLOW`, `REVIEW`, `DECLINE`), identifier pattern `customerId`, `limit` between 1 and 200. | `200` with `{"items":[...],"count":n}`, `400 INVALID_QUERY_PARAMETER` |
| `GET /health` | Status, build version, rules version and decision counters. | `200` |

### Evaluation request

```json
{
  "customerId": "CUST-1002",
  "merchantId": "MER-2002",
  "amountMinor": 60000,
  "currency": "EUR",
  "cardCountry": "DE",
  "ipCountry": "FR"
}
```

| Field | Type | Validation | Error message |
|---|---|---|---|
| `customerId` | string | Required; `^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$` | `must not be null` / `must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters)` |
| `merchantId` | string | Required; same pattern | same as `customerId` |
| `amountMinor` | integer | Required; `>= 1` | `must not be null` / `must be greater than or equal to 1` |
| `currency` | string | Required; `^[A-Z]{3}$` | `must not be null` / `must match ^[A-Z]{3}$ (three uppercase letters)` |
| `cardCountry` | string | Required; `^[A-Z]{2}$` | `must not be null` / `must match ^[A-Z]{2}$ (two uppercase letters)` |
| `ipCountry` | string | Required; `^[A-Z]{2}$` | same as `cardCountry` |

- Unknown properties are rejected (`spring.jackson.deserialization.fail-on-unknown-properties: true`).
- Malformed JSON, an empty body, `null`, an array or a wrong type (for example `amountMinor: "abc"`) produces `422 INVALID_REQUEST_BODY` with the message `Request body must be a valid JSON evaluation matching the schema without unknown fields.`
- Field errors are sorted by field name and joined with `"; "` as `field: message`. Example with every field invalid: `amountMinor: must be greater than or equal to 1; cardCountry: must match ^[A-Z]{2}$ (two uppercase letters); currency: ...; customerId: ...; ipCountry: ...; merchantId: ...`.
- A `Content-Type` other than `application/json` produces `415 UNSUPPORTED_MEDIA_TYPE` with `Content-Type must be application/json.`

### Evaluation response

```json
{
  "id": "evl_000000000000000000000006",
  "customerId": "CUST-DEMO-CROSS",
  "merchantId": "MER-3001",
  "amountMinor": 60000,
  "currency": "EUR",
  "cardCountry": "DE",
  "ipCountry": "FR",
  "score": 45,
  "decision": "REVIEW",
  "rulesVersion": "1",
  "createdAt": "2026-01-15T10:00:00Z",
  "ruleHits": [
    {
      "code": "CROSS_BORDER",
      "points": 20,
      "description": "Card country DE differs from IP country FR."
    },
    {
      "code": "NEW_CUSTOMER_HIGH_AMOUNT",
      "points": 25,
      "description": "No prior evaluations for customer and amount 60000 is at or above 50000."
    }
  ],
  "replayed": false
}
```

- `id`: `evl_` followed by 24 lowercase hexadecimal characters. Normal runs generate it with `SecureRandom` (12 bytes); the `demo` profile generates sequential ids starting at `evl_000000000000000000000001`.
- `ruleHits`: only triggered rules, in the fixed order of the rules table.
- `replayed`: `false` on creations, single fetches and listings; `true` only on the `200` response of an idempotent replay.
- `GET /evaluations` returns `{"items":[<evaluation>, ...],"count":<n>}`, ordered by `createdAt` descending and, for equal instants, by descending insertion sequence (most recently created first). `count` is the number of returned items.

### Idempotency

- The `Idempotency-Key` header is optional. When sent, it must match `^[A-Za-z0-9][A-Za-z0-9_.:-]{0,79}$`: 1 to 80 characters, starting with a letter or digit and continuing with letters, digits, `_`, `.`, `:` or `-`. An empty or invalid key produces `422 INVALID_IDEMPOTENCY_KEY` with the message `Idempotency-Key must match ^[A-Za-z0-9][A-Za-z0-9_.:-]*$ with 1 to 80 characters.`
- The payment hash is lowercase hexadecimal SHA-256 of `customerId|merchantId|amountMinor|currency|cardCountry|ipCountry`. JSON property order does not matter.
- First request with a key → the evaluation is stored with that key (`201`).
- Repeat with the same key and the same hash → `200`, the stored evaluation is returned (same `id`, `createdAt`, `score`, `decision`, `ruleHits`) with `replayed: true`; no row is inserted.
- Repeat with the same key and a different hash → `409 IDEMPOTENCY_KEY_REUSED` with `Idempotency-Key was already used with a different payload.`
- Without the header, or with different keys, every request creates a new evaluation.
- The key is stored in a `UNIQUE` column next to the hash. If two concurrent requests with the same key collide on insert, the service catches `DuplicateKeyException`, reads the key again and applies the same replay-or-conflict logic based on the hash.

### Health

`GET /health` returns:

```json
{
  "status": "UP",
  "version": "1.0.0",
  "rulesVersion": "1",
  "counts": {"ALLOW": 0, "REVIEW": 0, "DECLINE": 0, "total": 0}
}
```

`version` comes from `BuildProperties` generated by `spring-boot-maven-plugin` (`1.0.0`); if unavailable it is `unknown`. `counts.total` is the sum of the decision counters.

### Errors

| HTTP | `error.code` | When |
|---:|---|---|
| `400` | `INVALID_QUERY_PARAMETER` | `decision` outside `ALLOW`/`REVIEW`/`DECLINE`, `customerId` not matching the pattern, `limit` outside 1–200 or non-numeric |
| `404` | `EVALUATION_NOT_FOUND` | `GET /evaluations/{id}` with an unknown id (`Evaluation '<id>' was not found.`) |
| `404` | `NOT_FOUND` | Unknown route (`Resource not found.`) |
| `405` | `METHOD_NOT_ALLOWED` | HTTP method not supported for the route (`HTTP method is not supported for this resource.`) |
| `409` | `IDEMPOTENCY_KEY_REUSED` | Idempotency key already used with another payment |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | `POST /evaluations` with a `Content-Type` other than `application/json` |
| `422` | `VALIDATION_FAILED` | Invalid body fields; messages sorted and joined with `"; "` |
| `422` | `INVALID_REQUEST_BODY` | Malformed JSON, empty body, `null`, wrong type or unknown property |
| `422` | `INVALID_IDEMPOTENCY_KEY` | `Idempotency-Key` header with invalid format |
| `500` | `INTERNAL_ERROR` | Unhandled exception (`Unexpected server error.`); stack trace logged on the server |

Exact parameter messages: `decision must be one of ALLOW, REVIEW, DECLINE.`, `limit must be between 1 and 200.`, `customerId must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters).` and `Invalid value for query parameter 'limit'.` when `limit` is not an integer.

## Configuration

`RiskProperties` binds under the `risklens` prefix and is validated at startup; invalid settings prevent the application from starting (in the demo they become exit code `12`). Values can be overridden with Spring properties or command-line arguments (`--risklens.rules.review-threshold=40`).

| Property | Default | Constraints | Purpose |
|---|---|---|---|
| `risklens.rules-version` | `1` | Not blank, max 20 characters | Stored in every evaluation and shown by `/health`. |
| `risklens.rules.high-amount-threshold-minor` | `100000` | `>= 1` | `HIGH_AMOUNT` threshold. |
| `risklens.rules.high-amount-points` | `30` | `0`–`100` | `HIGH_AMOUNT` points. |
| `risklens.rules.cross-border-points` | `20` | `0`–`100` | `CROSS_BORDER` points. |
| `risklens.rules.new-customer-amount-threshold-minor` | `50000` | `>= 1` | Amount threshold for `NEW_CUSTOMER_HIGH_AMOUNT`. |
| `risklens.rules.new-customer-points` | `25` | `0`–`100` | `NEW_CUSTOMER_HIGH_AMOUNT` points. |
| `risklens.rules.velocity-window` | `PT24H` | Positive ISO-8601 `Duration` | `VELOCITY_24H` window. |
| `risklens.rules.velocity-prior-count-threshold` | `3` | `>= 1` | Prior in-window evaluations needed for `VELOCITY_24H`. |
| `risklens.rules.velocity-points` | `20` | `0`–`100` | `VELOCITY_24H` points. |
| `risklens.rules.prior-decline-window` | `PT24H` | Positive `Duration` | `PRIOR_DECLINE_24H` window. |
| `risklens.rules.prior-decline-count-threshold` | `1` | `>= 1` | Prior in-window declines needed for `PRIOR_DECLINE_24H`. |
| `risklens.rules.prior-decline-points` | `15` | `0`–`100` | `PRIOR_DECLINE_24H` points. |
| `risklens.rules.review-threshold` | `30` | `1`–`100` | Minimum score for `REVIEW`. |
| `risklens.rules.decline-threshold` | `70` | `1`–`100` | Minimum score for `DECLINE`; must be `>= review-threshold`. |

Other properties in `src/main/resources/application.yml`:

| Property | Value | Purpose |
|---|---|---|
| `spring.datasource.url` | `jdbc:h2:file:./output/risklens;DB_CLOSE_ON_EXIT=FALSE` | File-based H2 database under `output/`. |
| `spring.sql.init.mode` | `always` | Runs `schema.sql` (everything uses `IF NOT EXISTS`) at startup. |
| `spring.jackson.deserialization.fail-on-unknown-properties` | `true` | Rejects unknown body properties. |
| `server.port` | `8080` | HTTP port. |
| `server.error.include-message` / `include-stacktrace` | `never` | Do not expose container error details. |
| `risklens.fixed-clock` | *(empty)* | ISO-8601 instant for a fixed clock; empty uses `Clock.systemUTC()`. The `demo` profile sets it to `2026-01-15T10:00:00Z`. |

Profiles:

- **Default** (`application.yml`): HTTP API on port 8080, file H2, system clock, random ids.
- **`demo`** (`application-demo.yml`, activated by `RiskLensApplication.runDemo`): no web server, in-memory H2, fixed clock, sequential ids, banner and startup log disabled, log level `WARN`.
- **`test`** (`src/test/resources/application-test.yml`): in-memory H2 `jdbc:h2:mem:risklens-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE`, banner disabled and log level `WARN`; the rest of `application.yml` still applies.

## Persistence

`schema.sql` creates two tables and two indexes:

- `evaluations`: `seq` (identity, primary key), `id` (unique), `customer_id`, `merchant_id`, `amount_minor`, `currency`, `card_country`, `ip_country`, `idempotency_key` (unique, nullable), `payload_hash`, `score`, `decision` (with a `CHECK` for `ALLOW`, `REVIEW`, `DECLINE`), `rules_version` and `created_at` (epoch milliseconds). Indexes `idx_evaluations_customer_created (customer_id, created_at)` and `idx_evaluations_created_seq (created_at, seq)`.
- `evaluation_rule_hits`: `evaluation_id`, `hit_order` (0-based), `code`, `points`, `description`; primary key `(evaluation_id, hit_order)` and foreign key to `evaluations(id)` with `ON DELETE CASCADE`.

Data access uses Spring `JdbcClient` (`EvaluationRepository`). Inserting the evaluation and its triggered rules happens in one transaction (`@Transactional` on `EvaluationService.create`). Reads return rules ordered by `hit_order`. The database is a local embedded H2 file: no database server, versioned migrations or replication.

## Sample data

- `data/sample_payments.json`: three fictional payments with their `idempotencyKey` and body ready for `POST /evaluations`:
  - `sample-allow-1`: `CUST-1001` / `MER-2001`, 2500 EUR, `DE`/`DE` → `ALLOW` 0.
  - `sample-review-1`: `CUST-1002` / `MER-2002`, 60000 EUR, `DE`/`FR` → `REVIEW` 45 (`CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`).
  - `sample-decline-1`: `CUST-1003` / `MER-2003`, 150000 USD, `US`/`NG` → `DECLINE` 75 (`HIGH_AMOUNT` + `CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`).
- `output/`: directory of the server H2 database (`output/risklens.mv.db` and, if present, `output/risklens.trace.db`), ignored by Git; the demo writes no files because it uses in-memory H2.

## Structure

- `src/main/java/com/finportfolio/risklens/RiskLensApplication.java`: entry point; without arguments starts the API, with `demo` runs the demo and maps failures to exit code `12`.
- `src/main/java/com/finportfolio/risklens/api/`: REST controllers (`/evaluations`, `/health`) and response DTOs.
- `src/main/java/com/finportfolio/risklens/service/`: `RiskRuleEngine` (pure rules), `EvaluationService` (idempotency, history, transaction, filters), `HealthService`, `IdempotencyKeys` and `PayloadHasher`.
- `src/main/java/com/finportfolio/risklens/repository/EvaluationRepository.java`: all SQL with `JdbcClient`.
- `src/main/java/com/finportfolio/risklens/domain/`: `EvaluationRequest`, `EvaluationRecord`, `RuleHit`, `RuleEvaluation`, `CustomerHistory`, `Decision` and `ValidationPatterns`.
- `src/main/java/com/finportfolio/risklens/config/`: `RiskProperties`, `ClockConfig`.
- `src/main/java/com/finportfolio/risklens/error/`: `ApiException` and `ApiExceptionHandler`.
- `src/main/java/com/finportfolio/risklens/id/`: random id generator (normal profile) and sequential generator (`demo` profile).
- `src/main/java/com/finportfolio/risklens/demo/DemoRunner.java`: deterministic 10-step walkthrough and final health summary.
- `src/main/resources/`: `application.yml`, `application-demo.yml`, `schema.sql`.
- `src/test/java/`: rules, properties, idempotency/hash, HTTP API, queries, time windows, health and demo.
- `src/test/resources/`: `application-test.yml` and `logback-test.xml`.
- `tests/casos_prueba.md`: test-case catalogue (Spanish).
- `docs/funcionamiento.md`: rules, windows, idempotency, API and demo (Spanish).
- `docs/arquitectura.md`: layers, persistence, transactions, determinism and tests (Spanish).
- `config/checkstyle/checkstyle.xml`: style rules for main and test sources.

## Tests and quality

`./check.sh` runs `mvn -q verify`, which compiles with Java 21, runs the JUnit 5 suite and applies three quality gates:

- **Tests**: 59 tests (5 properties, 16 evaluation API, 6 query/window/health, 4 demo, 16 idempotency keys, 2 hash and 10 rule engine).
- **JaCoCo 0.8.16 coverage**: 85 % minimum for lines and branches across the project. Local result: 457/479 lines (95.41 %) and 93/108 branches (86.11 %).
- **Checkstyle 13.11.0** (plugin 3.6.0): style rules for main and test sources with a 120-character line length limit.

Integration tests use `@SpringBootTest` with `MockMvc`, the `test` profile (in-memory H2) and a mutable clock (`MutableClock`) to move the instant between requests and check the 24-hour window boundaries. The database is cleaned before every test. The demo is tested by calling `RiskLensApplication.runDemo()` and capturing standard output; it runs twice to check that output is identical. Mockito is not used and is excluded from test dependencies. Local reference result: 59 tests passed, 0 failures and 0 errors.

## Continuous integration

Workflow [`../.github/workflows/risklens-ci.yml`](../.github/workflows/risklens-ci.yml) runs on `ubuntu-latest` with Temurin 21 and Maven caching when `RISKLENS/**` or the workflow itself changes. It runs `bash ./build.sh` and `bash ./check.sh` inside `RISKLENS`.

## Known limitations

- Embedded single-process H2: no distributed database, replica or coordination between instances. Two servers against the same H2 file are not supported.
- No authentication, authorization, TLS, quotas, rate limiting or data-at-rest encryption. It must not be exposed directly to the Internet.
- Rules are a fixed educational simulation of thresholds and points; there are no sanction lists, fraud models, merchant history, customer country of origin, refunds or reversals.
- History is computed at evaluation time from already persisted evaluations; there are no retroactive evaluations or rescheduling of `createdAt`.
- Windows and clock use UTC; dates are truncated to seconds, so two requests within the same second share `createdAt`.
- The idempotency key is optional and never expires; there is no endpoint to revoke it or delete evaluations.
- `GET /evaluations` has no cursor pagination or configurable ordering: only decision and customer filters and a maximum limit of 200.
- There are no metrics, traces or database health checks beyond the counters read by `GET /health`; `/health` always answers `UP` if the application can serve the request.
- The rules version is an informational string: changing points or thresholds does not update it automatically.
- The demo uses in-memory H2, a fixed clock and sequential ids, and calls the services directly; it neither starts the HTTP server nor persists data. It does not validate real integrations or production requirements.
- Bundled data is fictional; it is not a fraud prevention or regulatory compliance service.

## License

MIT. See [`../LICENSE`](../LICENSE).
