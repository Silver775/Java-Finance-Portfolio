# FINROUTE — Funcionamiento

Este documento describe con detalle qué hace FINROUTE, cómo interpreta sus dos ficheros CSV, cómo decide el riel de cada instrucción y cómo se construyen los informes.

## 1. Visión general

FINROUTE recibe dos rutas de ficheros:

1. Un **catálogo de rieles** (`--rails`): cada riel define una divisa, una tarifa fija, una tarifa variable en puntos básicos, una comisión mínima y máxima, un importe mínimo y máximo, una capacidad diaria opcional, un tiempo de liquidación y si está activo.
2. Un **lote de instrucciones** (`--instructions`): cada instrucción tiene identificador, cliente, divisa, importe en unidades menores y prioridad.

El flujo es siempre el mismo:

1. Cargar y validar el catálogo de rieles. Cualquier problema es fatal (código `12`).
2. Cargar las instrucciones. Las filas válidas forman el lote; las inválidas se convierten en rechazos con motivo.
3. Enrutar las instrucciones válidas por orden de prioridad e identificador, descontando capacidad.
4. Renderizar el informe en texto o JSON y escribirlo en `--output` o en la salida estándar.
5. Terminar con `0`, `4` (si hay rechazos y la política es `rejects`) o `12` (error fatal).

No hay estado persistente, red, base de datos ni aleatoriedad: dos ejecuciones con los mismos ficheros y opciones producen exactamente la misma salida.

## 2. Lectura de CSV

La lectura se centraliza en `CsvReaderSupport.readRecords`:

- Codificación UTF-8.
- `CSVFormat.DEFAULT` de Apache Commons CSV con cabecera en la primera línea, comillas dobles estándar, líneas vacías ignoradas y recorte de espacios alrededor de cada valor.
- La cabecera real debe ser exactamente igual (nombres y orden) a la esperada. Si no coincide: error fatal `<etiqueta>: invalid header; expected ...` (por ejemplo `rails file: invalid header; expected rail_id,name,currency,...`).
- Si la ruta es nula, no existe o no es un fichero regular: error fatal `<etiqueta> not found: <ruta>` o `<etiqueta> path is required`.
- Las líneas vacías se ignoran y no cuentan para la numeración. La cabecera es la línea `1`; la primera fila de datos es la línea `2`. El número de línea se calcula como `recordNumber + 1` porque `recordNumber` de Commons CSV empieza en 1 para la primera fila de datos.
- Los errores de E/S y de formato CSV (por ejemplo, comillas mal cerradas) se envuelven en `FinRouteException` y terminan con código `12`.

## 3. Catálogo de rieles

Cabecera esperada (12 columnas):

```csv
rail_id,name,currency,fixed_fee_minor,variable_fee_bps,min_fee_minor,max_fee_minor,min_amount_minor,max_amount_minor,daily_capacity_minor,settlement_minutes,active
```

Reglas por fila, en el orden en que se comprueban:

1. Número exacto de columnas (12).
2. `rail_id` cumple `^[A-Z][A-Z0-9-]{1,23}$` y no se repite.
3. `name` no está vacío y tiene como máximo 60 caracteres.
4. `currency` cumple `^[A-Z]{3}$`.
5. Los campos numéricos son enteros parseables y están en rango:
   - `fixed_fee_minor`, `min_fee_minor`, `max_fee_minor`: `0` a `1 000 000 000 000`.
   - `variable_fee_bps`: `0` a `10000`.
   - `max_fee_minor >= min_fee_minor`.
   - `min_amount_minor`: `1` a `1 000 000 000 000`.
   - `max_amount_minor >= min_amount_minor` y `<= 1 000 000 000 000`.
   - `daily_capacity_minor`: `0` a `1 000 000 000 000 000` (`0` = sin límite).
   - `settlement_minutes`: `0` a `10080`.
6. `active` es `true` o `false` sin distinguir mayúsculas.

La primera fila inválida produce `FinRouteException` con el mensaje `invalid rails file: line <N>: <motivo>` y la ejecución termina con código `12`. Un fichero con solo la cabecera es válido y genera un catálogo vacío.

## 4. Lote de instrucciones

Cabecera esperada (5 columnas):

```csv
instruction_id,client_id,currency,amount_minor,priority
```

Cada fila se valida en este orden; el primer fallo genera un rechazo y se pasa a la siguiente fila:

| Paso | Comprobación | Motivo si falla | Identificador mostrado |
|---:|---|---|---|
| 1 | La fila tiene exactamente 5 columnas | `INVALID_COLUMNS` | Primera columna si existe; si no, vacío |
| 2 | `instruction_id` cumple `^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$` | `INVALID_INSTRUCTION_ID` | Valor bruto de la celda |
| 3 | `client_id` cumple la misma expresión | `INVALID_CLIENT_ID` | `instruction_id` |
| 4 | `currency` cumple `^[A-Z]{3}$` | `INVALID_CURRENCY` | `instruction_id` |
| 5 | `amount_minor` es entero entre `1` y `1 000 000 000 000` | `INVALID_AMOUNT` | `instruction_id` |
| 6 | `priority` es entero entre `1` y `9` | `INVALID_PRIORITY` | `instruction_id` |
| 7 | `instruction_id` no se usó en una fila válida anterior | `DUPLICATE_INSTRUCTION_ID` | `instruction_id` |

Detalles importantes:

- Un identificador solo se reserva cuando la fila completa es válida. Una primera fila con `instruction_id` correcto pero otro campo inválido no impide que una fila posterior use ese identificador.
- Un rechazo de validación nunca detiene el proceso.
- Los rechazos de validación se conservan y, al final del enrutamiento, se ordenan por línea ascendente junto con los rechazos `NO_ELIGIBLE_RAIL`.

## 5. Comisiones

`FeeCalculator.calculate(rail, amountMinor)` implementa:

```text
variable = (amountMinor * variableFeeBps + 5000) / 10000   // división entera, half-up
raw      = fixedFeeMinor + variable
fee      = min(max(raw, minFeeMinor), maxFeeMinor)
```

- Todo el cálculo es entero (`long`). No hay `double` ni `BigDecimal`.
- `variableFeeBps` son puntos básicos: `10` equivale a 0,10 %, `1` a 0,01 %.
- El redondeo es *half-up*: la suma de `5000` antes de dividir entre `10000` redondea al alza cualquier fracción mayor o igual que 0,5 unidades menores.
- El resultado se recorta siempre al intervalo `[min_fee_minor, max_fee_minor]`.
- La comisión se calcula por instrucción y riel candidato; no depende del resto del lote.
- Un importe no positivo lanza `IllegalArgumentException` (el cargador ya garantiza importes positivos).

Ejemplo: `EU-INSTANT` (fijo 5, 10 bps, mínimo 5, máximo 100) sobre 2500 unidades menores: `5 + (2500*10 + 5000)/10000 = 5 + 3 = 8` → `0.08`.

## 6. Enrutamiento

### 6.1 Orden de procesamiento

Las instrucciones válidas se ordenan por:

1. `priority` ascendente (1 antes que 2, etc.).
2. `instruction_id` ascendente en orden lexicográfico.

Este orden determina tanto el consumo de capacidad como el orden de la sección de enrutadas del informe.

### 6.2 Elegibilidad

Un riel es elegible para una instrucción si cumple todas estas condiciones:

- `active == true`.
- Misma divisa que la instrucción.
- `min_amount_minor <= amount_minor <= max_amount_minor`.
- Si `daily_capacity_minor > 0`: la capacidad restante del riel es mayor o igual que `amount_minor`.

Los rieles con `daily_capacity_minor == 0` no tienen límite y nunca ven reducida su capacidad (en el informe aparecen como `unlimited`).

### 6.3 Selección

Para cada instrucción se evalúan todos los rieles en el orden del catálogo. Un riel candidato sustituye al actual si:

1. Tiene una comisión estrictamente menor.
2. Tiene la misma comisión y un `settlement_minutes` estrictamente menor.
3. Tiene la misma comisión y liquidación y un `rail_id` lexicográficamente menor.

Si ningún riel es elegible, la instrucción se añade a los rechazos con `NO_ELIGIBLE_RAIL`. En caso contrario:

- Se añade una decisión de ruta con instrucción, riel y comisión.
- Si el riel tiene capacidad positiva, se resta `amount_minor` de su capacidad restante.
- Se acumulan el número de operaciones, el importe total y las comisiones del riel.

### 6.4 Agregados

- **Uso por riel**: una entrada por riel con al menos una instrucción enrutada, ordenadas por `rail_id` ascendente. Incluye divisa del riel, número de operaciones enrutadas, importe total, comisiones totales y capacidad restante (`null`/`unlimited` si el riel no tiene límite).
- **Rechazos**: todas las filas inválidas más los `NO_ELIGIBLE_RAIL`, ordenadas por línea ascendente.
- **Totales por divisa**: suma de rutas agrupadas por divisa, ordenadas por código de divisa ascendente. Cada entrada tiene número de operaciones, importe total y comisiones totales.
- **Resumen**: `routedCount` y `rejectedCount`.

## 7. Informes

### 7.1 Texto

`TextReportFormatter` genera líneas terminadas en `\n` (nunca `\r\n`) con `Locale.ROOT`:

```text
FINROUTE routing report
=======================
Routed payments (N):
#   Line Instruction       Client       Currency Amount      Rail         Fee       Settlement
1   2    INS-1001          CLI-001      EUR      25.00       EU-INSTANT   0.08      1 min
Rejected instructions (N):
Line Instruction       Reason
8    INS-1007          NO_ELIGIBLE_RAIL
Rail usage (N):
Rail         Currency Routed Amount      Fees       Remaining capacity
EU-BATCH     EUR      1      100.00      0.02       unlimited
Totals by currency:
EUR routed=6 amount=8175.00 fees=1.73
Summary: routed=10, rejected=7
```

- Las secciones vacías imprimen `  (none)`.
- Los importes se formatean con dos decimales y punto decimal (`Money.format`).
- La capacidad restante se muestra como `unlimited` cuando es `null`.

### 7.2 JSON

`JsonReportFormatter` construye un modelo con Jackson (`ObjectMapper`) y lo serializa con sangría de dos espacios y salto de línea final `\n`. Claves:

| Clave | Contenido |
|---|---|
| `routes[]` | `line`, `instructionId`, `clientId`, `currency`, `amountMinor`, `priority`, `railId`, `feeMinor`, `settlementMinutes` |
| `rejects[]` | `line`, `instructionId`, `reason` |
| `railUsage[]` | `railId`, `currency`, `routedCount`, `amountMinor`, `feeMinor`, `remainingCapacityMinor` |
| `summary` | `routedCount`, `rejectedCount`, `totalsByCurrency` |

`totalsByCurrency` es un objeto indexado por código de divisa; cada valor contiene `routedCount`, `amountMinor` y `feeMinor`. `remainingCapacityMinor` es `null` para rieles sin límite.

### 7.3 Escritura

`ReportWriter.write(path, content)` crea los directorios padre si faltan, escribe el contenido en UTF-8 y sustituye el fichero si existía. Un fallo de escritura se convierte en error fatal (código `12`).

## 8. Datos de ejemplo

### 8.1 `data/rails.csv`

| Riel | Divisa | Fijo | bps | Mín. | Máx. | Importe mín. | Importe máx. | Capacidad | Liquidación | Activo |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---|
| EU-INSTANT | EUR | 5 | 10 | 5 | 100 | 100 | 200000 | 5000 | 1 | sí |
| EU-CORE | EUR | 25 | 1 | 25 | 200 | 100 | 5000000 | 0 | 240 | sí |
| EU-BATCH | EUR | 0 | 2 | 0 | 150 | 5000 | 3000000 | 0 | 1440 | sí |
| UK-FAST | GBP | 15 | 8 | 15 | 120 | 100 | 300000 | 0 | 3 | sí |
| US-ACH | USD | 12 | 3 | 12 | 200 | 100 | 1000000 | 0 | 720 | sí |
| US-WIRE | USD | 120 | 0 | 120 | 120 | 100 | 99999999 | 0 | 30 | sí |
| LEGACY-EUR | EUR | 1 | 0 | 1 | 1 | 100 | 1000000 | 0 | 600 | no |

### 8.2 Recorrido del lote de ejemplo

1. **INS-1001** (línea 2, prioridad 1, EUR 25.00): `EU-INSTANT` cuesta 0.08; `EU-CORE` 0.25; `EU-BATCH` no admite importes menores que 5000. Gana `EU-INSTANT`. Capacidad restante: 2500.
2. **INS-1002** (línea 3, prioridad 1, EUR 25.00): igual, `EU-INSTANT`. Capacidad restante: 0.
3. **INS-1005** (línea 6, prioridad 1, EUR 3000.00): `EU-INSTANT` supera su importe máximo (200000); `EU-CORE` cuesta 55; `EU-BATCH` cuesta 60. Gana `EU-CORE`.
4. **INS-1003** (línea 4, prioridad 2, EUR 25.00): `EU-INSTANT` ya no tiene capacidad (0 < 2500); `EU-CORE` cuesta 25; `EU-BATCH` no admite el importe. Gana `EU-CORE`.
5. **INS-1004** (línea 5, prioridad 2, EUR 100.00): `EU-CORE` cuesta 26; `EU-BATCH` cuesta 2. Gana `EU-BATCH`.
6. **INS-1008** (línea 9, prioridad 2, GBP 500.00): único riel GBP, `UK-FAST`, comisión 55.
7. **INS-1010** (línea 11, prioridad 2, USD 5000.00): `US-ACH` cuesta 162; `US-WIRE` cuesta 120. Gana `US-WIRE`.
8. **INS-1011** (línea 12, prioridad 2, USD 200.00): `US-ACH` cuesta 18; `US-WIRE` cuesta 120. Gana `US-ACH`.
9. **INS-1006** (línea 7, prioridad 3, EUR 5000.00): `EU-INSTANT` supera su máximo; `EU-CORE` cuesta 75; `EU-BATCH` cuesta 100. Gana `EU-CORE`.
10. **INS-1009** (línea 10, prioridad 3, USD 3600.00): `US-ACH` cuesta 120 (12 + 108) y `US-WIRE` cuesta 120; empate de comisión que resuelve `US-WIRE` por menor liquidación (30 frente a 720).

Rechazos:

- Línea 8, INS-1007: EUR 6 000 000 supera el máximo de `EU-CORE` (5 000 000) y `EU-BATCH` (3 000 000) y el de `EU-INSTANT` (200 000) → `NO_ELIGIBLE_RAIL`.
- Línea 13, INS-1012: importe 0 → `INVALID_AMOUNT`.
- Línea 14, INS-1013: divisa `euro` → `INVALID_CURRENCY`.
- Línea 15, INS-1014: divisa JPY sin rieles → `NO_ELIGIBLE_RAIL`.
- Línea 16, INS-1004: identificador repetido → `DUPLICATE_INSTRUCTION_ID`.
- Línea 17, INS-1015: prioridad 10 → `INVALID_PRIORITY`.
- Línea 18: identificador vacío → `INVALID_INSTRUCTION_ID`.

Resultado: 10 enrutadas, 7 rechazadas; EUR 6 rutas / 8175.00 / comisiones 1.73; GBP 1 / 500.00 / 0.55; USD 3 / 8800.00 / 2.58.

## 9. Códigos de salida

| Código | Cuándo |
|---:|---|
| `0` | Ejecución completa sin rechazos, o con rechazos y `--fail-on never`; también `--help` y `--version`. |
| `2` | Error de análisis de opciones de picocli (opción desconocida, falta una obligatoria, valor inválido). picocli escribe el mensaje y la ayuda en `stderr`. |
| `4` | Hay al menos un rechazo y `--fail-on` es `rejects` (valor por defecto). |
| `12` | Cualquier excepción durante la ejecución (fichero inexistente, cabecera inválida, fila de riel inválida, error de escritura, etc.). `FinRouteApplication` escribe `error: <mensaje>` en `stderr`; si la excepción no tiene mensaje usa el nombre simple de la clase. |

El manejador de excepciones de picocli desenvuelve `ExecutionException` para mostrar la causa raíz. La ayuda se genera sin secuencias ANSI (`Ansi.OFF`).
