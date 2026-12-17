# FINROUTE — Catálogo de casos de prueba

Todas las pruebas son automatizadas con JUnit 5 y AssertJ y se ejecutan con `./check.sh` (`mvn -q verify`). Resultado local de referencia: **66 pruebas superadas, 0 fallos, 0 errores**.

## 1. Comisiones (`FeeCalculatorTest`, 5 pruebas)

| Caso | Entrada | Resultado esperado |
|---|---|---|
| Tarifa fija más variable con redondeo *half-up* | Riel con parte fija y variable, importe positivo | `fixed + round_half_up(amount * bps / 10000)` recortado a `[min, max]` |
| Redondeo exacto de 0,5 | Importe y `bps` que producen fracción `x.5` | Redondea hacia arriba |
| Recortes mínimo y máximo | Comisión bruta por debajo del mínimo o por encima del máximo | Se aplica `min_fee_minor` o `max_fee_minor` |
| `variable_fee_bps = 0` | Riel solo con tarifa fija | La comisión es la tarifa fija (recortada) |
| Importe no positivo | `amountMinor <= 0` | Lanza `IllegalArgumentException` |

## 2. Carga de CSV (`CsvLoadersTest`, 37 pruebas)

### 2.1 Rieles

| Caso | Resultado esperado |
|---|---|
| Rieles válidos con `active` en mayúsculas/minúsculas | Catálogo cargado con el estado correcto |
| Fichero solo con cabecera, líneas vacías y valores con espacios | Catálogo vacío o valores recortados según corresponda |
| Ruta nula, inexistente o directorio | `FinRouteException` con mensaje de fichero no encontrado o requerido |
| Cabecera inválida | `FinRouteException` con `invalid header; expected rail_id,name,currency...` |
| Fila con número incorrecto de columnas | Error fatal con línea y `expected 12 columns but found ...` |
| `rail_id` duplicado | Error fatal `duplicate rail_id ...` |
| Valores inválidos por campo (casos parametrizados) | Error fatal con línea y motivo: identificador, nombre, divisa, tarifas, límites, capacidad, liquidación o `active` |

### 2.2 Instrucciones

| Caso | Resultado esperado |
|---|---|
| Instrucciones válidas con números de línea | Se cargan como válidas con línea 2, 3, ... (cabecera = línea 1) |
| Líneas vacías intermedias | Se ignoran y no alteran la numeración de las filas siguientes |
| Fila con identificador inválido | Rechazo `INVALID_INSTRUCTION_ID` |
| Fila con cliente inválido | Rechazo `INVALID_CLIENT_ID` |
| Fila con divisa inválida | Rechazo `INVALID_CURRENCY` |
| Fila con importe no numérico, cero, negativo o excesivo | Rechazo `INVALID_AMOUNT` |
| Fila con prioridad no numérica, 0, 10 o negativa | Rechazo `INVALID_PRIORITY` |
| Fila con distinto número de columnas | Rechazo `INVALID_COLUMNS` |
| Identificador repetido en fila válida posterior | Rechazo `DUPLICATE_INSTRUCTION_ID` |
| Primera fila con identificador correcto pero otro campo inválido y segunda fila con el mismo identificador válida | La primera se rechaza por el otro campo; la segunda se acepta (el identificador no se reserva) |
| Ruta nula, fichero inexistente, cabecera inválida, solo cabecera u orden de cabecera distinto | Error fatal o lote vacío según el caso |
| Comillas mal formadas en el CSV | Error fatal de lectura CSV |

## 3. Motor de enrutamiento (`RoutingEngineTest`, 8 pruebas)

| Caso | Resultado esperado |
|---|---|
| Selección del riel más barato | Se elige la comisión más baja y se calculan uso por riel y resumen |
| Empate de comisión | Gana menor `settlement_minutes`; si persiste, menor `rail_id` |
| Rieles inactivos, de otra divisa o fuera de límites de importe | Se ignoran |
| Orden de procesamiento y capacidad | Prioridad ascendente y luego identificador; la capacidad se consume en ese orden |
| Capacidad agotada | Instrucción rechazada con `NO_ELIGIBLE_RAIL` |
| Rechazos previos de validación y rechazos del motor | Todos los rechazos se ordenan por línea ascendente |
| Agregados multidivisa | Totales por divisa ordenados por código y sumas correctas |
| Lote vacío | Informe vacío con contadores a cero |

## 4. Informes (`ReportFormatterTest`, 6 pruebas)

| Caso | Resultado esperado |
|---|---|
| Informe de texto con todas las secciones | Encabezado, tablas alineadas, uso por riel, totales y resumen |
| Informe de texto sin datos | Secciones con `(none)` y `Summary: routed=0, rejected=0` |
| Sección de rechazos en texto | Filas con línea, identificador y motivo |
| Informe JSON estable | Claves `routes`, `rejects`, `railUsage`, `summary` y valores esperados |
| JSON con rechazos | Array `rejects` con línea, identificador y motivo |
| Formato de dinero | Dos decimales, punto decimal y signo negativo cuando corresponde |

## 5. CLI y aplicación (`FinRouteApplicationTest`, 10 pruebas)

| Caso | Invocación | Resultado esperado |
|---|---|---|
| Datos de ejemplo | `--rails data/rails.csv --instructions data/instructions.csv` | Código `4`, sin `stderr`, informe con `Summary: routed=10, rejected=7`, cifras de capacidad y rechazos esperados |
| Política `never` | Igual con `--fail-on never` | Código `0` y mismo informe |
| JSON en fichero anidado | `--format json --output <temp>/nested/report.json --fail-on never` | Código `0`, fichero UTF-8 con `\n`, 10 rutas, 7 rechazos y totales EUR/GBP/USD comprobados |
| Lote sin rechazos | CSV temporales sin filas inválidas | Código `0` |
| Fichero de entrada inexistente | `--instructions` inexistente | Código `12` y `error: ...` en `stderr` |
| Configuración de rieles inválida | CSV de rieles temporal con fila inválida | Código `12` y mensaje de línea/motivo |
| Opciones inválidas | Opción desconocida o falta de opción obligatoria | Código `2` |
| Ayuda y versión | `--help`, `--version` | Código `0` con texto de ayuda o `finroute 1.0.0` |
| Error de escritura del informe | `--output` en una ruta no escribible | Código `12` |
| `ReportWriter` | Escritura en directorio anidado | Crea directorios padre y escribe UTF-8 con `\n` |

## 6. Verificaciones manuales realizadas

Además de la suite, en la verificación local en Windows se comprobó:

- `bash ./check.sh` → código `0`; 66 pruebas; JaCoCo 415/426 líneas (97,42 %) y 177/186 ramas (95,16 %); Checkstyle sin violaciones.
- `bash ./run.sh` → código `4` esperado; genera `output/finroute-report.txt` y `output/finroute-report.json`; muestra el informe de texto y la nota sobre el código `4`.
- `java -jar target/finroute-1.0.0.jar --rails data/rails.csv` → código `2` con `Missing required option: '--instructions=CSV'` y ayuda en `stderr`.
- `java -jar target/finroute-1.0.0.jar --rails data/rails.csv --instructions missing.csv` → código `12` con `error: instructions file not found: missing.csv` en `stderr`.
- `java -jar target/finroute-1.0.0.jar --version` → `finroute 1.0.0` y código `0`.
