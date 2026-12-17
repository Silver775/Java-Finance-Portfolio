# FINROUTE

**[Read this documentation in English](README.en.md)**

**Motor de enrutamiento de pagos y simulación de comisiones con Java 21, entradas CSV deterministas e informes en texto y JSON**

FINROUTE lee un catálogo de rieles de pago (tarifas, límites, capacidad diaria y tiempo de liquidación) y un fichero de instrucciones de pago. Valida cada instrucción, rechaza las inválidas con un código de motivo estable, asigna las válidas al riel elegible más barato y genera un informe reproducible en texto o JSON.

> Proyecto educativo de portfolio. Usa datos ficticios, no se conecta a redes de pago reales, no trabaja con saldos ni cuentas reales y no es un sistema de tesorería de producción.

## Funcionalidad

- Aplicación de línea de comandos en Java 21 con picocli, empaquetada como JAR ejecutable (`target/finroute-1.0.0.jar`).
- Lectura estricta del CSV de rieles: cualquier fila inválida es un error fatal con línea y motivo.
- Lectura tolerante del CSV de instrucciones: las filas inválidas se rechazan con códigos estables y el resto del lote continúa.
- Motor de enrutamiento determinista: prioridad ascendente y, a igualdad, identificador de instrucción ascendente; para cada instrucción elige el riel activo, de la misma divisa y con importe y capacidad suficientes que tenga la comisión más baja (empates: menor liquidación y, después, menor `rail_id`).
- Comisiones en unidades menores enteras con redondeo *half-up* y límites mínimo y máximo por riel; sin punto flotante.
- Capacidad diaria por riel: los rieles con capacidad positiva la consumen a medida que se enrutan instrucciones; `0` significa capacidad ilimitada.
- Informes en texto de columnas fijas y en JSON con sangría de dos espacios, ambos con saltos de línea `\n` y orden estable.
- Códigos de salida diferenciados: `0` correcto, `2` error de uso, `4` hay instrucciones rechazadas (política por defecto) y `12` error fatal.
- Scripts `build.sh`, `check.sh`, `run.sh`, `Makefile`, datos ficticios de ejemplo y puertas de calidad con JaCoCo y Checkstyle.

## Requisitos y ejecución

Requiere JDK 21 y Maven 3.9 o superior. Verificado localmente con Temurin JDK 21.0.13.1 y Apache Maven 3.9.16 en Windows. Desde este directorio:

```bash
./build.sh
./run.sh
./check.sh
```

- `./build.sh` ejecuta `mvn -q -DskipTests package` y genera `target/finroute-1.0.0.jar` (JAR sombreado con todas las dependencias).
- `./run.sh` ejecuta el JAR con los datos de ejemplo, escribe `output/finroute-report.txt` y `output/finroute-report.json` y muestra el informe de texto. Devuelve `4`, que es el resultado esperado porque el lote de ejemplo contiene instrucciones rechazadas; `--fail-on never` fuerza `0`.
- `./check.sh` ejecuta `mvn -q verify`: pruebas unitarias y de integración, umbral de cobertura JaCoCo del 85 % en líneas y ramas, y Checkstyle (incluye fuentes de prueba).

Objetivos de `Makefile`:

```bash
make build
make check
make run
make clean
```

Si el JAR no existe, `./run.sh` lo construye antes. Los datos de ejemplo están en `data/rails.csv` y `data/instructions.csv`.

## Uso de la CLI

```text
Usage: finroute [-hV] [--fail-on=rejects|never] [--format=text|json]
                --instructions=CSV [--output=FILE] --rails=CSV
Routes fictional payment instructions to the cheapest eligible rail.
```

| Opción | Obligatoria | Descripción |
|---|---|---|
| `--rails=CSV` | Sí | Fichero CSV con el catálogo de rieles y sus tarifas. |
| `--instructions=CSV` | Sí | Fichero CSV con las instrucciones de pago. |
| `--format=text\|json` | No | Formato del informe: `text` (por defecto) o `json`. |
| `--output=FILE` | No | Escribe el informe en `FILE` (UTF-8, `\n`) en lugar de la salida estándar. |
| `--fail-on=rejects\|never` | No | Política de salida: `rejects` (por defecto, devuelve `4` si hay rechazos) o `never` (siempre `0` si el proceso termina bien). |
| `-h`, `--help` | — | Muestra la ayuda y termina con `0`. |
| `-V`, `--version` | — | Muestra `finroute 1.0.0` y termina con `0`. |

Ejemplos:

```bash
# Informe de texto por pantalla (devuelve 4 con los datos de ejemplo)
java -jar target/finroute-1.0.0.jar --rails data/rails.csv --instructions data/instructions.csv

# Informe JSON en fichero, forzando salida 0
java -jar target/finroute-1.0.0.jar --rails data/rails.csv --instructions data/instructions.csv \
  --format json --output output/finroute-report.json --fail-on never
```

### Códigos de salida

| Código | Significado |
|---:|---|
| `0` | Ejecución correcta (sin rechazos o con `--fail-on never`). |
| `2` | Error de uso de picocli: opción desconocida, opción obligatoria ausente o valor de opción inválido. |
| `4` | El informe contiene al menos una instrucción rechazada y `--fail-on` es `rejects` (valor por defecto). |
| `12` | Error fatal: fichero inexistente, cabecera CSV inválida, fila de riel inválida, error de E/S o cualquier otra excepción no controlada. El mensaje se escribe en `stderr` como `error: <mensaje>`. |

La ayuda de picocli se emite sin colores ANSI para que la salida sea estable en consola y en CI.

## Formatos de entrada

Ambos ficheros se leen como UTF-8 con Apache Commons CSV (`CSVFormat.DEFAULT`: cabecera en la primera línea, comillas dobles estándar, líneas vacías ignoradas y recorte de espacios en cada valor). La cabecera debe coincidir exactamente, en nombres y orden, con la esperada; si no, el proceso termina con código `12`. Las líneas vacías se ignoran y no se numeran: en los mensajes e informes, la cabecera es la línea `1` y la primera fila de datos es la línea `2`.

### `rails.csv`

Cabecera esperada:

```csv
rail_id,name,currency,fixed_fee_minor,variable_fee_bps,min_fee_minor,max_fee_minor,min_amount_minor,max_amount_minor,daily_capacity_minor,settlement_minutes,active
```

Todas las filas se validan de forma estricta; la primera fila inválida aborta la ejecución con `invalid rails file: line <N>: <motivo>`:

| Campo | Regla |
|---|---|
| `rail_id` | `^[A-Z][A-Z0-9-]{1,23}$` y único en el fichero. |
| `name` | Texto no vacío de 1 a 60 caracteres. |
| `currency` | Exactamente 3 letras mayúsculas (`EUR`, `GBP`, `USD`, ...). |
| `fixed_fee_minor` | Entero entre `0` y `1 000 000 000 000`. |
| `variable_fee_bps` | Entero entre `0` y `10000` (puntos básicos; `10` = 0,10 %). |
| `min_fee_minor` | Entero entre `0` y `1 000 000 000 000`. |
| `max_fee_minor` | Entero `>= min_fee_minor` y `<= 1 000 000 000 000`. |
| `min_amount_minor` | Entero entre `1` y `1 000 000 000 000`. |
| `max_amount_minor` | Entero `>= min_amount_minor` y `<= 1 000 000 000 000`. |
| `daily_capacity_minor` | Entero entre `0` y `1 000 000 000 000 000`; `0` = sin límite. |
| `settlement_minutes` | Entero entre `0` y `10080` (7 días). |
| `active` | `true` o `false` (sin distinguir mayúsculas). Los rieles inactivos se cargan pero nunca son elegibles. |

Se permiten cero filas de datos (catálogo vacío): todas las instrucciones válidas se rechazarán con `NO_ELIGIBLE_RAIL`.

### `instructions.csv`

Cabecera esperada:

```csv
instruction_id,client_id,currency,amount_minor,priority
```

Cada fila se comprueba en este orden; la primera comprobación que falla determina el rechazo y la fila no se procesa:

| Orden | Comprobación | Motivo de rechazo |
|---:|---|---|
| 1 | Exactamente 5 columnas | `INVALID_COLUMNS` |
| 2 | `instruction_id` cumple `^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$` | `INVALID_INSTRUCTION_ID` |
| 3 | `client_id` cumple la misma expresión | `INVALID_CLIENT_ID` |
| 4 | `currency` cumple `^[A-Z]{3}$` | `INVALID_CURRENCY` |
| 5 | `amount_minor` es entero entre `1` y `1 000 000 000 000` | `INVALID_AMOUNT` |
| 6 | `priority` es entero entre `1` y `9` | `INVALID_PRIORITY` |
| 7 | `instruction_id` no apareció en una fila válida anterior | `DUPLICATE_INSTRUCTION_ID` |

Los rechazos por formato conservan el identificador bruto de la fila (vacío si la celda está vacía); en `INVALID_COLUMNS` se muestra la primera columna si existe. Los rechazos se ordenan por número de línea ascendente en el informe. Un rechazo de validación nunca detiene el lote.

## Reglas de enrutamiento

1. **Orden de procesamiento**: las instrucciones válidas se ordenan por `priority` ascendente y, a igualdad, por `instruction_id` ascendente (orden lexicográfico). Las instrucciones con prioridad menor se enrutan primero y consumen capacidad antes.
2. **Elegibilidad de un riel**: debe estar `active`, tener la misma divisa que la instrucción, cumplir `min_amount_minor <= amount_minor <= max_amount_minor` y, si su capacidad diaria es positiva, conservar capacidad restante suficiente (`restante >= amount_minor`). La capacidad se descuenta del importe de cada instrucción enrutada a ese riel.
3. **Comisión**: `clamp(fixed_fee_minor + round_half_up(amount_minor * variable_fee_bps / 10000), min_fee_minor, max_fee_minor)`. El redondeo *half-up* se calcula con enteros como `(amount_minor * variable_fee_bps + 5000) / 10000`; la comisión nunca sale del intervalo `[min_fee_minor, max_fee_minor]`.
4. **Selección**: entre los rieles elegibles se elige el de comisión más baja. Empates: menor `settlement_minutes`; si persiste el empate, menor `rail_id` en orden lexicográfico.
5. **Sin riel elegible**: la instrucción se rechaza con `NO_ELIGIBLE_RAIL` y no consume capacidad.
6. **Uso por riel**: solo aparecen los rieles que enrutaron al menos una instrucción, ordenados por `rail_id`. La capacidad restante es `unlimited` (JSON `null`) cuando la capacidad del riel es `0`; en caso contrario se muestra la capacidad restante, que puede quedar en `0.00`.
7. **Totales por divisa**: se agrupan las instrucciones enrutadas por divisa, ordenadas por código de divisa ascendente, con número de operaciones, suma de importes y suma de comisiones.

Todos los importes se manejan como `long` en unidades menores (céntimos) y solo se formatean a dos decimales con punto en los informes (`25.00`, `0.08`).

## Resultado con los datos de ejemplo

`data/rails.csv` define 7 rieles (6 activos y `LEGACY-EUR` inactivo) y `data/instructions.csv` contiene 17 instrucciones ficticias. Resultado verificado: **10 enrutadas y 7 rechazadas**.

### Enrutadas (en orden de procesamiento)

| # | Línea | Instrucción | Cliente | Divisa | Importe | Riel | Comisión | Liquidación |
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

Observaciones del lote de ejemplo: `EU-INSTANT` tiene capacidad diaria de `5000` y la agota con las dos primeras instrucciones de 2500 (prioridad 1), de modo que INS-1003 (prioridad 2) ya no puede usarla y pasa a `EU-CORE`. `INS-1004` (prioridad 2) elige `EU-BATCH` porque su comisión (0.02) es menor que la de `EU-CORE` (0.26). En USD, `INS-1009` empata a comisión `120` entre `US-ACH` y `US-WIRE` y gana `US-WIRE` por menor liquidación (30 frente a 720 minutos).

### Rechazadas

| Línea | Instrucción | Motivo |
|---:|---|---|
| 8 | INS-1007 | `NO_ELIGIBLE_RAIL` (importe EUR de 6 000 000 sin riel activo que lo admita) |
| 13 | INS-1012 | `INVALID_AMOUNT` (`amount_minor` = 0) |
| 14 | INS-1013 | `INVALID_CURRENCY` (`euro`) |
| 15 | INS-1014 | `NO_ELIGIBLE_RAIL` (no hay riel activo en JPY) |
| 16 | INS-1004 | `DUPLICATE_INSTRUCTION_ID` (repite el identificador de la línea 5) |
| 17 | INS-1015 | `INVALID_PRIORITY` (prioridad 10) |
| 18 | *(vacío)* | `INVALID_INSTRUCTION_ID` (identificador vacío) |

### Uso por riel y totales

| Riel | Divisa | Enrutadas | Importe | Comisiones | Capacidad restante |
|---|---|---:|---:|---:|---:|
| EU-BATCH | EUR | 1 | 100.00 | 0.02 | unlimited |
| EU-CORE | EUR | 3 | 8025.00 | 1.55 | unlimited |
| EU-INSTANT | EUR | 2 | 50.00 | 0.16 | 0.00 |
| UK-FAST | GBP | 1 | 500.00 | 0.55 | unlimited |
| US-ACH | USD | 1 | 200.00 | 0.18 | unlimited |
| US-WIRE | USD | 2 | 8600.00 | 2.40 | unlimited |

| Divisa | Enrutadas | Importe | Comisiones |
|---|---:|---:|---:|
| EUR | 6 | 8175.00 | 1.73 |
| GBP | 1 | 500.00 | 0.55 |
| USD | 3 | 8800.00 | 2.58 |

Resumen: `routed=10, rejected=7`.

## Formatos de informe

### Texto

Encabezado `FINROUTE routing report` subrayado con `=`, y después las secciones `Routed payments (N):`, `Rejected instructions (N):`, `Rail usage (N):`, `Totals by currency:` y la línea final `Summary: routed=R, rejected=J`. Las secciones vacías muestran `(none)`. Las columnas se alinean con espacios y todos los importes usan dos decimales.

### JSON

Objeto con las claves `routes`, `rejects`, `railUsage` y `summary`:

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

En el JSON real la salida va sangrada con dos espacios y las claves de cada objeto aparecen en el orden mostrado; `remainingCapacityMinor` es `null` para rieles sin límite de capacidad. Los ficheros generados por `./run.sh` están en `output/finroute-report.txt` y `output/finroute-report.json` (ignorados por Git).

## Datos de ejemplo

- `data/rails.csv`: 7 rieles ficticios en EUR, GBP y USD, con tarifas fijas y variables, límites de importe, capacidad y liquidación; `LEGACY-EUR` está inactivo.
- `data/instructions.csv`: 17 instrucciones ficticias que cubren enrutamiento normal, agotamiento de capacidad, empates de comisión, rieles inactivos, divisas sin riel y todos los motivos de rechazo.
- `output/`: destino de los informes de `./run.sh` (la carpeta se conserva en Git con `.gitkeep`).

## Estructura

- `src/main/java/com/finportfolio/finroute/FinRouteApplication.java`: punto de entrada, códigos de salida y manejo de errores fatales.
- `src/main/java/com/finportfolio/finroute/cli/RouteCommand.java`: opciones picocli y orquestación.
- `src/main/java/com/finportfolio/finroute/csv/`: lectura común, carga estricta de rieles y carga de instrucciones con rechazos.
- `src/main/java/com/finportfolio/finroute/service/RoutingEngine.java`: orden de procesamiento, elegibilidad, selección, capacidad y agregados.
- `src/main/java/com/finportfolio/finroute/service/FeeCalculator.java`: cálculo de comisiones en enteros.
- `src/main/java/com/finportfolio/finroute/report/`: formateadores de texto y JSON, modelo JSON y escritura de ficheros.
- `src/main/java/com/finportfolio/finroute/model/`: registros inmutables, enumerados y formateo de dinero.
- `src/main/java/com/finportfolio/finroute/error/FinRouteException.java`: error fatal de dominio.
- `src/test/java/`: pruebas de comisiones, carga CSV, motor de enrutamiento, formateadores y CLI.
- `tests/casos_prueba.md`: catálogo de casos de prueba.
- `docs/funcionamiento.md`: formatos, validaciones, reglas y códigos de salida.
- `docs/arquitectura.md`: capas, determinismo, decisiones de diseño y pruebas.
- `config/checkstyle/checkstyle.xml`: reglas de estilo aplicadas a fuentes principales y de prueba.

## Pruebas y calidad

`./check.sh` ejecuta `mvn -q verify`, que compila con `--release 21`, ejecuta las pruebas JUnit 5 y aplica tres puertas de calidad:

- **Pruebas**: 66 pruebas (37 de carga CSV, 10 de la CLI/aplicación, 8 del motor de enrutamiento, 6 de formateadores y 5 de comisiones).
- **Cobertura JaCoCo 0.8.16**: mínimo del 85 % en líneas y en ramas para el conjunto del proyecto. Resultado local: 415/426 líneas (97,42 %) y 177/186 ramas (95,16 %).
- **Checkstyle 13.11.0** (plugin 3.6.0): reglas de estilo sobre fuentes principales y de prueba, con longitud máxima de línea de 120 caracteres.

Las pruebas usan JUnit 5.14.5 y AssertJ 3.27.7, ficheros temporales para los CSV y captura de `PrintWriter` para comprobar la salida y los códigos de la CLI. No se usan servicios externos ni red. Resultado local de referencia: 66 pruebas superadas, 0 fallos y 0 errores.

## Integración continua

El workflow [`../.github/workflows/finroute-ci.yml`](../.github/workflows/finroute-ci.yml) se ejecuta en `ubuntu-latest` con Temurin 21 y caché de Maven cuando cambia `FINROUTE/**` o el propio workflow. Ejecuta `bash ./build.sh` y `bash ./check.sh` dentro de `FINROUTE`.

## Límites conocidos

- Es una simulación determinista sin persistencia: cada ejecución parte de los dos CSV indicados y no mantiene estado entre ejecuciones. La capacidad diaria solo se descuenta dentro de una ejecución.
- No hay conversión de divisas: una instrucción solo puede usar rieles de su misma divisa.
- No se modelan feriados, ventanas de corte, horarios de liquidación ni congestión; `settlement_minutes` es un valor fijo del riel.
- Solo existen los formatos de salida de texto y JSON; no hay salida CSV ni API HTTP.
- El CSV de rieles no admite filas inválidas parciales: cualquier error es fatal. El CSV de instrucciones solo admite filas con exactamente 5 columnas; las filas con comillas mal formadas o errores de CSV abortan la ejecución como error fatal.
- Los números grandes que desbordan `long` en el cálculo de comisiones o en las sumas no se capturan como rechazo: se propagan como error fatal.
- Los datos incluidos son ficticios y las tarifas son inventadas; no reflejan condiciones reales de ninguna red de pagos.
- No es un sistema de producción ni sustituye a un motor de tesorería o enrutamiento real.

## Licencia

MIT. Consulta [`../LICENSE`](../LICENSE).
