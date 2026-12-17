# RISKLENS — Catálogo de casos de prueba

Todas las pruebas son automatizadas con JUnit 5, AssertJ, Spring Boot Test y MockMvc, y se ejecutan con `./check.sh` (`mvn -q verify`). Resultado local de referencia: **59 pruebas superadas, 0 fallos, 0 errores**.

## 1. Propiedades de configuración (`RiskPropertiesValidationTest`, 5 pruebas)

| Caso | Entrada | Resultado esperado |
|---|---|---|
| Valores por defecto válidos | `new RiskProperties()` | Sin violaciones y `rulesVersion` igual a `"1"` |
| `rulesVersion` en blanco, nulo o demasiado largo | `" "`, `null`, 21 caracteres | Violación en la propiedad `rulesVersion` |
| Umbrales y puntos fuera de rango | Umbral de importe o de conteo `0`; puntos o umbrales de decisión `-1` o `101` | Violación en la propiedad correspondiente |
| Umbrales desordenados | `reviewThreshold=80`, `declineThreshold=70` | Violación en `thresholdsOrdered` con el mensaje `reviewThreshold must be less than or equal to declineThreshold`; con `reviewThreshold=70` es válido |
| Ventanas nulas, cero o negativas | `null`, `Duration.ZERO`, `PT-1S`, `PT-5M` | Violación en `rules.velocityWindow` / `rules.priorDeclineWindow` o en `windowsPositive`; una ventana positiva es válida |

## 2. Motor de reglas (`RiskRuleEngineTest`, 10 pruebas)

| Caso | Entrada | Resultado esperado |
|---|---|---|
| Pago doméstico de bajo importe de cliente conocido | 2500 EUR, `DE`/`DE`, historial `(2, 1, 0)` | `rawScore=0`, `score=0`, `ALLOW`, sin reglas activadas |
| `HIGH_AMOUNT` en el umbral inclusivo | 100 000 y 99 999 | Con 100 000 activa `HIGH_AMOUNT` (+30) con descripción `Amount 100000 is at or above the high-amount threshold 100000.` y decide `REVIEW`; con 99 999 no activa nada y decide `ALLOW` |
| `CROSS_BORDER` | 2500 EUR, `DE`/`FR` | Activa `CROSS_BORDER` (+20) con descripción `Card country DE differs from IP country FR.`; `ALLOW` con 20 |
| `NEW_CUSTOMER_HIGH_AMOUNT` | 50 000 sin historial, 49 999 sin historial y 50 000 con una evaluación previa | Solo el primero activa la regla (+25); los otros dos no |
| `VELOCITY_24H` | Historial de 3 evaluaciones en ventana frente a 2 | Con 3 activa `VELOCITY_24H` (+20) y muestra `within PT24H (threshold 3)`; con 2 no |
| `PRIOR_DECLINE_24H` | Historial con 1 rechazo frente a 0, pago transfronterizo | Con rechazo activa `CROSS_BORDER` y `PRIOR_DECLINE_24H` (+15), puntuación 35, `REVIEW`; sin rechazo solo `CROSS_BORDER` |
| Orden fijo y tope 100 | 150 000 USD, `US`/`NG`, historial `(0, 3, 1)` | Las cinco reglas activadas en orden `HIGH_AMOUNT`, `CROSS_BORDER`, `NEW_CUSTOMER_HIGH_AMOUNT`, `VELOCITY_24H`, `PRIOR_DECLINE_24H`; `rawScore=110`, `score=100`, `DECLINE` |
| Configuración personalizada | Umbrales, puntos y ventanas modificados | Se aplican los nuevos valores; las descripciones muestran `threshold 200000`, `PT30M`, `PT6H`; `rawScore=115` con tope 100 y `DECLINE` |
| Umbral de cliente nuevo personalizado | 10 000 con umbral 10 000 y `DE`/`FR` | Activa `CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`, 45, `REVIEW` |
| Fronteras de decisión | Puntos ajustados a 30/29 y 70/69 | 30 → `REVIEW`, 29 → `ALLOW`, 70 → `DECLINE`, 69 → `REVIEW` |

## 3. Cabecera de idempotencia (`IdempotencyKeysTest`, 16 pruebas)

| Caso | Entrada | Resultado esperado |
|---|---|---|
| Cabecera ausente | `null` | Devuelve `null` |
| Claves válidas (5 casos parametrizados) | `a`, `demo-cross-1`, `Key_123:abc.def-9`, `A1`, `0` | Devuelve la misma clave |
| Longitud exacta de 80 | `k` + 79 `x` | Válida |
| Claves inválidas (8 casos parametrizados) | `""`, `" "`, `-leading-dash`, `_leading_underscore`, `has space`, `abc\n`, `acentuación`, `abc/def` | `ApiException` con estado `422`, código `INVALID_IDEMPOTENCY_KEY` y mensaje que empieza por `Idempotency-Key must match ` |
| Longitud 81 | `k` + 80 `x` | `ApiException` con mensaje que contiene `Idempotency-Key must match` |

## 4. Hash del pago (`PayloadHasherTest`, 2 pruebas)

| Caso | Entrada | Resultado esperado |
|---|---|---|
| SHA-256 estable | `CUST-1|MER-1|60000|EUR|DE|FR` | 64 caracteres hexadecimales en minúscula, iguales en llamadas repetidas; valor `0bcc296b250e28ea77da898a584dccfcda7b19713b411346d211e11c0dba86a3` |
| Cambio de cualquier campo | Variantes cambiando `customerId`, `merchantId`, `amountMinor`, `currency`, `cardCountry` o `ipCountry` | Todas producen un hash distinto |

## 5. API de evaluaciones (`EvaluationApiIntegrationTest`, 16 pruebas)

Todas usan `@SpringBootTest`, `@AutoConfigureMockMvc`, perfil `test` (H2 en memoria) y reloj mutable fijado en `2026-01-15T10:00:00Z`.

| Caso | Petición | Resultado esperado |
|---|---|---|
| Crear `ALLOW` y consultar por id | `POST /evaluations` con 2500 EUR `DE`/`DE`, después `GET /evaluations/{id}` | `201` con `Location: /evaluations/evl_<24 hex>`, `id` con formato `evl_[0-9a-f]{24}`, `score=0`, `ALLOW`, `rulesVersion=1`, `createdAt=2026-01-15T10:00:00Z`, `ruleHits=[]`, `replayed=false`; el `GET` devuelve lo mismo |
| Id inexistente | `GET /evaluations/evl_missing` | `404` con `EVALUATION_NOT_FOUND` y `Evaluation 'evl_missing' was not found.` |
| `REVIEW` con reglas ordenadas y cliente nuevo una sola vez | Dos `POST` de 60 000 EUR `DE`/`FR` para el mismo cliente | Primero: `201`, 45, `REVIEW`, `CROSS_BORDER` (20, `Card country DE differs from IP country FR.`) y `NEW_CUSTOMER_HIGH_AMOUNT` (25, `No prior evaluations for customer and amount 60000 is at or above 50000.`); el `GET` conserva el orden. Segundo: id distinto, 20, `ALLOW`, solo `CROSS_BORDER` |
| `DECLINE` y revisión por rechazo previo | 150 000 USD `US`/`NG` y después 1000 EUR `DE`/`FR` para el mismo cliente | Primero: 75, `DECLINE`, reglas `HIGH_AMOUNT`, `CROSS_BORDER`, `NEW_CUSTOMER_HIGH_AMOUNT`. Segundo: 35, `REVIEW`, reglas `CROSS_BORDER`, `PRIOR_DECLINE_24H` con descripción `Customer has 1 prior DECLINE evaluations within PT24H (threshold 1).` |
| Velocidad en la cuarta evaluación | Tres pagos de 1000 EUR `DE`/`DE` y un cuarto de 100 000 | Los tres primeros `ALLOW` sin reglas; el cuarto 50, `REVIEW`, reglas `HIGH_AMOUNT`, `VELOCITY_24H` con descripción `Customer has 3 prior evaluations within PT24H (threshold 3).` |
| Replay de idempotencia | Dos `POST` idénticos con `Idempotency-Key: idem-key-1` | Primero `201` con `Location: /evaluations/{id}` y `replayed=false`; segundo `200`, mismo `id`, `replayed=true`, 45 `REVIEW`, 2 reglas, sin `Location`; siguen existiendo 1 evaluación y 2 filas de reglas |
| Conflicto de idempotencia | Misma clave `idem-key-2` con 60 000 y después con 65 000 | Segundo `409` con `IDEMPOTENCY_KEY_REUSED` y `Idempotency-Key was already used with a different payload.`; sigue habiendo 1 evaluación; repetir el pago original devuelve `200` replay con el mismo `id` |
| Claves distintas o sin clave | Misma petición con `idem-key-3`, `idem-key-4` y sin cabecera | Tres `201` con ids distintos, `replayed=false` en los tres y 3 evaluaciones |
| Claves inválidas | 81 caracteres, `-starts-with-dash`, `has space`, `""`, `ñandú` | `422` con `INVALID_IDEMPOTENCY_KEY` y mensaje que empieza por `Idempotency-Key must match `; 0 evaluaciones |
| Campos inválidos con mensajes ordenados | `customerId=-bad`, `merchantId=bad id`, `amountMinor=0`, `currency=eur`, `cardCountry=DEU`, `ipCountry=f1` | `422 VALIDATION_FAILED` con los seis errores ordenados por campo y unidos con `"; "`; 0 evaluaciones |
| Campos ausentes | `{}` | `422 VALIDATION_FAILED` con los seis mensajes `campo: must not be null` ordenados |
| Cuerpos desconocidos, mal formados o de tipo incorrecto | Propiedad extra, JSON truncado, `amountMinor: "abc"`, cuerpo vacío, `null`, array `[1,2]` | `422 INVALID_REQUEST_BODY` con el mensaje fijo `Request body must be a valid JSON evaluation matching the schema without unknown fields.`; 0 evaluaciones |
| Contenido no JSON | `Content-Type: text/plain` | `415 UNSUPPORTED_MEDIA_TYPE` con `Content-Type must be application/json.` |
| Método no soportado | `DELETE /evaluations/{id}` y `PUT /evaluations` | `405 METHOD_NOT_ALLOWED` en ambos |
| Ruta desconocida | `GET /does-not-exist` | `404 NOT_FOUND` con mensaje que contiene `Resource not found` |
| Forma del sobre de error | Petición con `customerId=-bad` | El objeto `error` tiene exactamente dos claves: `code` y `message` |

## 6. Consultas, ventanas y salud (`EvaluationQueryIntegrationTest`, 6 pruebas)

| Caso | Escenario | Resultado esperado |
|---|---|---|
| Listado, orden y filtros | 7 evaluaciones creadas en minutos consecutivos, dos de ellas en el mismo minuto | `GET /evaluations` devuelve `count=7` en orden de más reciente a más antigua y, a igual instante, la última insertada primero; filtros `customerId`, `decision`, combinados y `limit=2`/`limit=1` devuelven los elementos esperados; un filtro sin coincidencias devuelve `count=0` e `items=[]`; `replayed=false` en todos |
| Lista vacía | Sin evaluaciones | `200` con `count=0` e `items=[]` |
| Parámetros inválidos | `decision` = `MAYBE`, `allow`, vacío; `limit` = `0`, `201`, `-1`, `abc`; `customerId` = `-bad`, 41 caracteres | `400 INVALID_QUERY_PARAMETER` con el mensaje exacto de cada caso (`Invalid value for query parameter 'limit'.` para `abc`) |
| Salud | `GET /health` antes y después de crear un `ALLOW`, un `REVIEW` y un `DECLINE` | `status=UP`, `version=1.0.0`, `rulesVersion=1`; contadores a 0 y después `ALLOW=1`, `REVIEW=1`, `DECLINE=1`, `total=3` |
| Frontera de ventana de 24 h | Tres evaluaciones en `T0`; nueva evaluación en `T0+24h` y otra en `T0+24h+1s`; `DECLINE` en `T0` con evaluación en `T0+24h` y otra en `T0+24h+1s` | En el límite exacto cuentan las evaluaciones previas (`VELOCITY_24H` → 20, `ALLOW`; `PRIOR_DECLINE_24H` → 35, `REVIEW`); un segundo después ya no (0, `ALLOW`; 20, `ALLOW` solo con `CROSS_BORDER`) |
| Cliente recurrente tras expirar las ventanas | Evaluación en `T0`, nueva evaluación 72 h después con 60 000 y `DE`/`FR` | No activa `NEW_CUSTOMER_HIGH_AMOUNT` ni reglas de ventana; solo `CROSS_BORDER` (20, `ALLOW`) |

## 7. Demo determinista (`RiskLensDemoTest`, 4 pruebas)

| Caso | Acción | Resultado esperado |
|---|---|---|
| Ejecución completa y repetible | Llamar dos veces a `RiskLensApplication.runDemo()` capturando `System.out`/`System.err` | Código `0`, `stderr` vacío, salida con encabezado, línea de perfil, los 10 pasos con sus códigos, puntuaciones, reglas e ids `evl_...001`..`evl_...008`, replay `200` con `replayed=true`, conflicto `409`, salud `ALLOW:4 REVIEW:3 DECLINE:1 total:8`, cierre `Demo completed successfully.`, sin `\r`; la segunda ejecución produce exactamente la misma salida |
| Causa raíz de fallo | `reportDemoFailure` con `IllegalStateException("outer", IllegalArgumentException("root cause"))` | Código `12`, `stderr` igual a `error: root cause\n`, `stdout` vacío |
| Mensaje en blanco | `reportDemoFailure` con `IllegalStateException("   ")` | Código `12`, `stderr` igual a `error: IllegalStateException\n` |
| Mensaje nulo | `reportDemoFailure` con `UnsupportedOperationException()` | Código `12`, `stderr` igual a `error: UnsupportedOperationException\n` |

## 8. Verificaciones manuales realizadas

Además de la suite, en la verificación local en Windows se comprobó:

- `bash ./check.sh` → código `0`; 59 pruebas; JaCoCo 457/479 líneas (95,41 %) y 93/108 ramas (86,11 %); Checkstyle sin violaciones.
- `bash ./run.sh` → código `0` con la salida de la demo mostrada arriba.
- `java -jar target/risklens-1.0.0.jar demo --risklens.rules.decline-threshold=10` → código `12`; `stderr` comienza con `error: Binding validation errors on risklens ... reviewThreshold must be less than or equal to declineThreshold` (Spring Boot además imprime su informe de fallo de arranque en `stdout`).
- Servidor real en el puerto `18080` con H2 en memoria y peticiones `curl`:
  - `GET /health` → `200` con `version=1.0.0`, `rulesVersion=1` y contadores a cero.
  - `POST /evaluations` con `Idempotency-Key: smoke-review-1` → `201`, `Location: /evaluations/evl_...`, `score=45`, `REVIEW`, reglas `CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT`, `createdAt` del día de la prueba (reloj del sistema).
  - Repetición de la misma petición → `200` con el mismo `id` y `replayed=true`.
  - Misma clave con importe 61 000 → `409 IDEMPOTENCY_KEY_REUSED` con el mensaje esperado.
  - `GET /evaluations/{id}` → `200`; `GET /evaluations?decision=REVIEW&limit=10` → `200` con `count=1`.
  - `GET /evaluations?limit=0` → `400 INVALID_QUERY_PARAMETER`; `GET /evaluations/evl_missing` → `404 EVALUATION_NOT_FOUND`.
  - `POST` con `amountMinor=0` → `422 VALIDATION_FAILED`; `Content-Type: text/plain` → `415 UNSUPPORTED_MEDIA_TYPE`; `DELETE /evaluations/{id}` → `405 METHOD_NOT_ALLOWED`.
  - `GET /health` final → contadores actualizados con la evaluación creada.
- El servidor de prueba se detuvo y no dejó ficheros en `output/` (solo `.gitkeep`).
