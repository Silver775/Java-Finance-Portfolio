# FINROUTE — Arquitectura

## 1. Resumen

FINROUTE es una aplicación de línea de comandos Java 21 sin framework web y sin estado, organizada en capas pequeñas con dependencias unidireccionales:

```text
cli ──► csv ──► model
 │        │
 ├──────► service ──► model
 │           │
 └──────► report ──► model
```

- `cli` conoce las opciones, carga los CSV, invoca al motor y formatea/escribe el informe.
- `csv` solo depende de `model`, `error` y Apache Commons CSV.
- `service` es Java puro: no conoce picocli, ficheros ni Jackson.
- `report` transforma un `RoutingReport` en texto o JSON.
- `model` contiene registros inmutables, enumerados y utilidades de formato.

El objetivo es que las reglas de negocio se puedan probar sin arrancar procesos ni tocar disco, y que la CLI sea una capa fina de orquestación.

## 2. Componentes

| Componente | Responsabilidad |
|---|---|
| `FinRouteApplication` | Punto de entrada `main`, constante de códigos de salida, construcción de `CommandLine` (picocli) y traducción de excepciones a `error: mensaje` + código `12`. |
| `cli.RouteCommand` | Declara `--rails`, `--instructions`, `--format`, `--output` y `--fail-on`. Carga, enruta, renderiza, escribe y decide el código `0`/`4`. |
| `cli.OutputFormat` / `cli.FailOn` | Enumerados con conversores de picocli que rechazan valores desconocidos. |
| `csv.CsvReaderSupport` | Apertura UTF-8, formato CSV común, validación de ruta y de cabecera, traducción de errores a `FinRouteException`. |
| `csv.RailCsvLoader` | Validación estricta del catálogo de rieles; cualquier fila inválida lanza `FinRouteException`. |
| `csv.InstructionCsvLoader` | Validación por fila con rechazos; devuelve un `InstructionBatch` con válidas y rechazadas. |
| `service.RoutingEngine` | Orden de procesamiento, elegibilidad, selección, capacidad, agregados y resumen. |
| `service.FeeCalculator` | Cálculo puro de comisiones con enteros y redondeo *half-up*. |
| `report.TextReportFormatter` | Informe de texto de columnas fijas. |
| `report.JsonReportFormatter` | Informe JSON determinista con Jackson. |
| `report.JsonReportModel` | Registros intermedios que fijan la forma y el orden de las claves JSON. |
| `report.ReportWriter` | Escritura UTF-8 creando directorios padre. |
| `model.*` | `Rail`, `RailCatalog`, `Instruction`, `InstructionBatch`, `RouteDecision`, `RejectedInstruction`, `RejectReason`, `RailUsage`, `CurrencyTotal`, `RoutingSummary`, `RoutingReport` y `Money`. |
| `error.FinRouteException` | Excepción de dominio para errores fatales. |

## 3. Flujo de una ejecución

```text
main(args)
  └─ FinRouteApplication.execute(args, out, err)
       └─ CommandLine.execute
            └─ RouteCommand.call()
                 ├─ RailCsvLoader.load(rails)          // fatal si algo falla
                 ├─ InstructionCsvLoader.load(instructions)
                 ├─ new RoutingEngine().route(catalog, batch)
                 ├─ TextReportFormatter | JsonReportFormatter
                 ├─ ReportWriter.write(output) | out.print(rendered)
                 └─ return (failOn == REJECTS && rejected > 0) ? 4 : 0
```

- Si picocli detecta un error de opciones devuelve `2` antes de entrar en `call()`.
- Si `call()` lanza cualquier excepción, el `ExecutionExceptionHandler` imprime `error: <mensaje>` en `err` y devuelve `12`.
- `main` encapsula todo en `System.exit(execute(...))`. Las pruebas llaman directamente a `execute` con `PrintWriter` sobre `StringWriter`, por lo que no necesitan lanzar procesos.

## 4. Decisiones de diseño

### 4.1 Dinero en enteros

Todos los importes y comisiones son `long` en unidades menores. El formateo a dos decimales solo ocurre en la capa de informe (`Money.format`). Así se evitan errores de coma flotante y se garantiza que las comparaciones de comisiones sean exactas.

El redondeo *half-up* de la parte variable se implementa con `(amount * bps + 5000) / 10000`, que es exacto para importes positivos. `FeeCalculator` usa `Math.multiplyExact` y `Math.addExact` para no ocultar desbordamientos.

### 4.2 Validación estricta frente a tolerante

- **Rieles**: un catálogo mal formado no permite enrutar con garantías, por lo que cualquier fila inválida es fatal. Los rieles inactivos sí se admiten y simplemente nunca resultan elegibles.
- **Instrucciones**: un lote realista puede contener filas defectuosas; el motor las rechaza con un motivo estable y sigue con el resto. Los rechazos se ordenan por línea para que el informe sea reproducible.

### 4.3 Determinismo

- El orden de procesamiento está totalmente definido: `priority`, luego `instruction_id`. El orden de entrada de las filas no influye en el consumo de capacidad.
- El desempate entre rieles con la misma comisión usa `settlement_minutes` y después `rail_id`, de modo que no depende del orden de las filas del catálogo.
- Los agregados se ordenan por `rail_id` y por código de divisa.
- Los informes usan `Locale.ROOT`, `\n` como salto de línea y un `ObjectMapper` por defecto con un `DefaultPrettyPrinter` de dos espacios.
- No se usan fechas, números aleatorios ni estado global.

### 4.4 Capacidad

Solo los rieles con `daily_capacity_minor > 0` entran en el mapa de capacidad restante. La capacidad es una propiedad del riel, no de la divisa: dos rieles de la misma divisa tienen contadores independientes. Un riel sin capacidad suficiente deja de ser elegible para las siguientes instrucciones, pero sigue participando en la evaluación de las que sí caben.

### 4.5 Informes desacoplados del modelo

Los formateadores reciben `RoutingReport` y no modifican el dominio. El JSON se construye con registros específicos (`JsonReportModel`) para que el orden de las claves sea explícito y no dependa de la reflexión sobre los registros de dominio.

### 4.6 Manejo de errores

- `FinRouteException` es la excepción de dominio para errores esperados (ficheros, cabeceras, rieles).
- picocli captura cualquier excepción de `call()` en el `ExecutionExceptionHandler` configurado; si la excepción es una `ExecutionException` de la API concurrente, se desenvuelve la causa antes de leer el mensaje.
- Los mensajes fatales nunca incluyen trazas; solo `error: <mensaje>`.

## 5. Construcción y dependencias

- **Java 21** (`maven.compiler.release=21`, `--release 21` en el compilador).
- **Maven** con:
  - `maven-compiler-plugin` 3.16.0 con `parameters=true`.
  - `maven-surefire-plugin` 3.7.0 para JUnit 5.
  - `maven-shade-plugin` 3.6.2: genera `target/finroute-1.0.0.jar` con `Main-Class: com.finportfolio.finroute.FinRouteApplication`, excluyendo firmas y `META-INF/MANIFEST.MF` de las dependencias.
  - `jacoco-maven-plugin` 0.8.16: agente en `test`, informe y comprobación en `verify` (mínimo 0,85 en `LINE` y `BRANCH` a nivel de bundle).
  - `maven-checkstyle-plugin` 3.6.0 con Checkstyle 13.11.0: se ejecuta en `verify`, incluye fuentes de prueba y falla ante cualquier violación.
- Dependencias de ejecución: `info.picocli:picocli:4.7.7`, `com.fasterxml.jackson.core:jackson-databind:2.23.1`, `org.apache.commons:commons-csv:1.14.1`.
- Dependencias de prueba: `org.junit.jupiter:junit-jupiter:5.14.5`, `org.assertj:assertj-core:3.27.7`.

El plugin de shade emite avisos benignos sobre `module-info.class` y recursos `META-INF` solapados; el JAR resultante funciona correctamente.

## 6. Pruebas

La suite se organiza por capa:

| Clase de prueba | Pruebas | Qué cubre |
|---|---:|---|
| `csv.CsvLoadersTest` | 37 | Carga válida de rieles e instrucciones, cabecera solo, recorte de espacios, rutas nulas/inexistentes/directorio, cabecera inválida u orden distinto, columnas incorrectas, riel duplicado, todos los rangos de campos de riel, fila inválida de instrucción con cada motivo, duplicados, primera fila inválida que no reserva identificador, comillas mal formadas y numeración de líneas. |
| `service.RoutingEngineTest` | 8 | Menor comisión, desempates por liquidación e identificador, rieles inactivos/otra divisa/fuera de límites, orden prioridad+id con consumo de capacidad, rechazo por capacidad agotada, ordenación de rechazos, agregados multidivisa y entrada vacía. |
| `service.FeeCalculatorTest` | 5 | Fórmula fija+variable con redondeo *half-up*, redondeo exacto de 0,5, recortes mínimo y máximo, `bps = 0` y rechazo de importes no positivos. |
| `report.ReportFormatterTest` | 6 | Informe de texto completo, secciones vacías, sección de rechazos, forma JSON estable, JSON con rechazos y formato de dinero con signo. |
| `FinRouteApplicationTest` | 10 | Datos de ejemplo con salida 4, `--fail-on never`, escritura JSON en directorios anidados, salida 0 sin rechazos, fichero inexistente, configuración de rieles inválida, opciones inválidas, `--help`/`--version`, error de escritura y `ReportWriter`. |

Características de la suite:

- JUnit 5 y AssertJ con `@TempDir` para los ficheros CSV y de salida.
- `TestFixtures` centraliza cabeceras, constructores de rieles/instrucciones y escritura de ficheros.
- No se usan mocks ni red; las pruebas de la CLI comprueban salida y código de retorno sobre `StringWriter`.
- Resultado local: 66 pruebas superadas; cobertura 415/426 líneas (97,42 %) y 177/186 ramas (95,16 %).

## 7. Integración continua y scripts

- `build.sh`, `check.sh` y `run.sh` comprueban la presencia de `mvn`/`java` y fijan el directorio de trabajo al del proyecto.
- `Makefile` ofrece `build`, `check`, `run` y `clean`.
- El workflow `.github/workflows/finroute-ci.yml` usa `actions/checkout@v4` y `actions/setup-java@v4` (Temurin 21, caché de Maven), ejecuta `build.sh` y `check.sh` en `FINROUTE` y se dispara con cambios en `FINROUTE/**` o en el propio workflow. No se ha ejecutado en GitHub desde este entorno local; la verificación local se hizo en Windows con Git Bash.

## 8. Limitaciones de diseño

- Sin persistencia ni estado entre ejecuciones.
- Sin conversión de divisas ni modelado de calendarios/horarios.
- Salida limitada a texto y JSON.
- Los desbordamientos aritméticos no se convierten en rechazos de fila; se propagan como error fatal.
- El catálogo de rieles no admite carga parcial.
