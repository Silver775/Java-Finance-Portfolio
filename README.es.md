# Portfolio Java Financiero

**[English version](README.md)**

Portfolio de dos aplicaciones Java 21 inspiradas en operaciones de pago y decisiones de riesgo. Ambos proyectos usan Maven, código limpio por capas, datos ficticios deterministas, pruebas automatizadas con umbrales de cobertura JaCoCo, Checkstyle, scripts de compilación y ejecución, y documentación técnica en español e inglés.

## Proyectos

| Proyecto | Objetivo | Aspectos destacados | Documentación |
|---|---|---|---|
| FINROUTE | Motor de enrutamiento de pagos y simulación de comisiones | CLI Java 21 puro con picocli y JAR ejecutable sombreado, CSV de rieles estricto y CSV de instrucciones tolerante, comisiones en unidades menores enteras con redondeo *half-up*, enrutamiento determinista con consumo de capacidad y desempates, informes texto/JSON, códigos de salida `0`/`2`/`4`/`12` | [ES](FINROUTE/README.md) · [EN](FINROUTE/README.en.md) |
| RISKLENS | Servicio REST de decisiones de riesgo de pagos | Spring Boot 3.5.16, motor de puntuación puro con cinco reglas y umbrales/ventanas configurables, `Idempotency-Key` con hash SHA-256 del pago, persistencia H2 con `JdbcClient`, perfil `demo` determinista con reloj fijo e ids secuenciales, sobre de error JSON uniforme | [ES](RISKLENS/README.md) · [EN](RISKLENS/README.en.md) |

Cada directorio de aplicación incluye su propio `README.md` (español), `README.en.md` (inglés), `CHANGELOG.md`, `docs/` (funcionamiento y notas de arquitectura), `tests/casos_prueba.md` (catálogo de casos de prueba), `data/`, `output/`, `build.sh`, `check.sh`, `run.sh` y un `Makefile`.

## Requisitos

- JDK 21 (verificado localmente con Temurin JDK 21.0.13.1 en Windows usando Git Bash).
- Apache Maven 3.9 o superior (verificado localmente con Apache Maven 3.9.16).
- Bash para los scripts de shell.
- `make` es opcional: los scripts funcionan sin él.

Las dependencias se declaran por proyecto en su `pom.xml`:

- FINROUTE: picocli 4.7.7, Jackson 2.23.1 y Apache Commons CSV 1.14.1; pruebas con JUnit 5.14.5 y AssertJ 3.27.7.
- RISKLENS: Spring Boot 3.5.16 (`spring-boot-starter-web`, `-validation`, `-jdbc`), H2; pruebas con `spring-boot-starter-test` (Mockito excluido porque la suite no usa mocks) y AssertJ.

Maven descarga las dependencias en la primera compilación.

## Compilación y pruebas

Desde la raíz del repositorio:

```bash
./build-all.sh
```

El script comprueba que `java` y `mvn` están en el `PATH` y después ejecuta `build.sh` y `check.sh` en cada directorio de proyecto. Para trabajar con un solo proyecto:

```bash
cd FINROUTE
./build.sh
./run.sh
./check.sh
```

Cada `check.sh` ejecuta `mvn -q verify`: pruebas unitarias y de integración, JaCoCo 0.8.16 con un mínimo del 85 % en líneas y ramas, y Checkstyle 13.11.0 (plugin 3.6.0) sobre fuentes principales y de prueba con una longitud máxima de línea de 120 caracteres. Cada proyecto expone también `make build`, `make check`, `make run` y `make clean`; RISKLENS añade `make serve`. Las rutas de los scripts son relativas al directorio del proyecto, por lo que deben ejecutarse desde ese directorio o mediante los scripts incluidos.

Las ejecuciones de ejemplo de `./run.sh` son intencionadamente propias de cada dominio:

- FINROUTE escribe `output/finroute-report.txt` y `output/finroute-report.json` y termina con código `4` porque el lote de instrucciones de ejemplo contiene filas rechazadas (es el resultado esperado; `--fail-on never` fuerza `0`).
- RISKLENS ejecuta una demo determinista por consola con base en memoria, reloj fijo e ids secuenciales; imprime 10 pasos y el resumen de salud, y termina con código `0`. Para arrancar la API HTTP, ejecuta `java -jar target/risklens-1.0.0.jar` (puerto `8080`, base H2 en fichero bajo `output/risklens`).

## Verificación local

Ambos proyectos se compilaron y comprobaron localmente con Temurin JDK 21.0.13.1 y Apache Maven 3.9.16 en Windows (Git Bash):

| Proyecto | Pruebas superadas | Cobertura de líneas | Cobertura de ramas | Puertas de calidad |
|---|---:|---:|---:|---|
| FINROUTE | 66 | 97,42 % (415/426) | 95,16 % (177/186) | JUnit 5, JaCoCo 85 % líneas/ramas, Checkstyle |
| RISKLENS | 59 | 95,41 % (457/479) | 86,11 % (93/108) | JUnit 5 / Spring Boot Test, JaCoCo 85 % líneas/ramas, Checkstyle |

No se declara nada sobre otras plataformas, versiones de JDK ni entornos de producción.

## GitHub Actions

Hay workflows dedicados que ejecutan la compilación y las puertas de calidad en Ubuntu con Temurin 21 y caché de Maven cuando cambia una aplicación o su workflow:

- `.github/workflows/finroute-ci.yml` — FINROUTE
- `.github/workflows/risklens-ci.yml` — RISKLENS

Ambos workflows ejecutan `bash ./build.sh` y `bash ./check.sh` y también se pueden lanzar manualmente con `workflow_dispatch`.

## Notas de plataforma

- Los scripts usan `java` y `mvn` del `PATH`; `JAVA_HOME` debe apuntar a una instalación de JDK 21.
- FINROUTE usa unidades menores enteras y no emplea coma flotante; sus informes usan saltos de línea `\n` y formato `Locale.ROOT`.
- RISKLENS usa una base H2 local embebida (fichero `./output/risklens` por defecto y en memoria para los perfiles `demo` y `test`); no hay servidor de base de datos, autenticación ni alta disponibilidad.

## Aviso

Todos los datos, identificadores, cuentas, importes y contratos de API de ejemplo son ficticios. Estos proyectos son demostraciones educativas para portfolio, no sistemas de enrutamiento de pagos, tesorería, fraude o cumplimiento de riesgo listos para producción. Consulta las limitaciones conocidas de cada proyecto antes de utilizarlo.

## Contribuir

Consulta [CONTRIBUTING.md](CONTRIBUTING.md).

## Licencia

MIT. Consulta [LICENSE](LICENSE).
