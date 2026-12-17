# Java Finance Portfolio

**[Versión en español](README.es.md)**

Portfolio of two small Java 21 applications inspired by payment operations and risk decisions. Both projects use Maven, clean layered code, deterministic sample data, automated tests with JaCoCo coverage thresholds, Checkstyle, build/run scripts, and technical documentation in Spanish and English.

## Projects

| Project | Purpose | Highlights | Documentation |
|---|---|---|---|
| FINROUTE | Payment routing and fee simulation engine | Pure Java 21 CLI with picocli and a shaded executable JAR, strict rail CSV and tolerant instruction CSV, integer minor-unit fees with half-up rounding, deterministic routing with capacity consumption and tie-breaks, text/JSON reports, exit codes `0`/`2`/`4`/`12` | [ES](FINROUTE/README.md) · [EN](FINROUTE/README.en.md) |
| RISKLENS | REST payment risk decision service | Spring Boot 3.5.16, pure five-rule scoring engine with configurable thresholds and windows, `Idempotency-Key` with SHA-256 payload hash, H2 persistence with `JdbcClient`, deterministic `demo` profile with fixed clock and sequential ids, uniform JSON error envelope | [ES](RISKLENS/README.md) · [EN](RISKLENS/README.en.md) |

Each application directory contains its own `README.md` (Spanish), `README.en.md` (English), `CHANGELOG.md`, `docs/` (how it works and architecture notes), `tests/casos_prueba.md` (test-case catalogue), `data/`, `output/`, `build.sh`, `check.sh`, `run.sh`, and a `Makefile`.

## Requirements

- JDK 21 (verified locally with Temurin JDK 21.0.13.1 on Windows using Git Bash).
- Apache Maven 3.9 or newer (verified locally with Apache Maven 3.9.16).
- Bash for the shell scripts.
- `make` is optional: the scripts work without it.

Dependencies are declared per project in its `pom.xml`:

- FINROUTE: picocli 4.7.7, Jackson 2.23.1, Apache Commons CSV 1.14.1; tests with JUnit 5.14.5 and AssertJ 3.27.7.
- RISKLENS: Spring Boot 3.5.16 (`spring-boot-starter-web`, `-validation`, `-jdbc`), H2; tests with `spring-boot-starter-test` (Mockito excluded because the suite does not use mocks) and AssertJ.

Maven downloads dependencies on the first build.

## Build and test

From the repository root:

```bash
./build-all.sh
```

The script checks that `java` and `mvn` are on `PATH`, then runs `build.sh` and `check.sh` inside each project directory. To work on a single project:

```bash
cd FINROUTE
./build.sh
./run.sh
./check.sh
```

Each `check.sh` runs `mvn -q verify`: unit and integration tests, JaCoCo 0.8.16 with a minimum of 85 % line and branch coverage, and Checkstyle 13.11.0 (plugin 3.6.0) on main and test sources with a 120-character line limit. Each project also exposes `make build`, `make check`, `make run`, and `make clean`; RISKLENS adds `make serve`. Paths in the scripts are relative to the project directory, so run them from that directory or through the supplied scripts.

Sample runs of `./run.sh` are intentionally domain-specific:

- FINROUTE writes `output/finroute-report.txt` and `output/finroute-report.json` and exits with code `4` because the sample instruction batch contains rejected rows (expected; `--fail-on never` forces `0`).
- RISKLENS runs a deterministic console demo with an in-memory database, fixed clock, and sequential ids; it prints 10 steps plus the health summary and exits with code `0`. To start the HTTP API instead, run `java -jar target/risklens-1.0.0.jar` (port `8080`, H2 file under `output/risklens`).

## Local verification

Both projects were built and checked locally with Temurin JDK 21.0.13.1 and Apache Maven 3.9.16 on Windows (Git Bash):

| Project | Tests passed | Line coverage | Branch coverage | Quality gates |
|---|---:|---:|---:|---|
| FINROUTE | 66 | 97.42 % (415/426) | 95.16 % (177/186) | JUnit 5, JaCoCo 85 % line/branch, Checkstyle |
| RISKLENS | 59 | 95.41 % (457/479) | 86.11 % (93/108) | JUnit 5 / Spring Boot Test, JaCoCo 85 % line/branch, Checkstyle |

No claim is made for other platforms, JDK versions, or production environments.

## GitHub Actions

Dedicated workflows run the build and quality gates on Ubuntu with Temurin 21 and Maven caching when an application or its workflow changes:

- `.github/workflows/finroute-ci.yml` — FINROUTE
- `.github/workflows/risklens-ci.yml` — RISKLENS

Both workflows run `bash ./build.sh` and `bash ./check.sh` and can also be triggered manually with `workflow_dispatch`.

## Platform notes

- The scripts use `java` and `mvn` from `PATH`; `JAVA_HOME` must point to a JDK 21 installation.
- FINROUTE uses integer minor units and no floating point; its reports use `\n` line endings and `Locale.ROOT` formatting.
- RISKLENS uses an embedded local H2 database (file `./output/risklens` by default and in-memory for the `demo` and `test` profiles); there is no database server, authentication, or high availability.

## Disclaimer

All sample data, identifiers, accounts, amounts, and API contracts are fictional. These projects are educational portfolio demonstrations, not production payment-routing, treasury, fraud, or risk-compliance systems. Review each project's known limitations before use.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT. See [LICENSE](LICENSE).
