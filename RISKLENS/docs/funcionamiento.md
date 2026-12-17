# RISKLENS — Funcionamiento

Este documento describe con detalle el cálculo de la decisión de riesgo, el tratamiento del historial, la idempotencia, la validación de la API y el recorrido de la demo determinista.

## 1. Visión general

RISKLENS recibe un pago ficticio con seis campos (`customerId`, `merchantId`, `amountMinor`, `currency`, `cardCountry`, `ipCountry`) y opcionalmente una cabecera `Idempotency-Key`. El flujo es:

1. Spring MVC deserializa el cuerpo JSON en `EvaluationRequest` con Jackson (propiedades desconocidas prohibidas).
2. Bean Validation comprueba los campos antes de entrar en el controlador.
3. `EvaluationService.create` valida la cabecera de idempotencia, calcula el hash SHA-256 del pago y busca una evaluación previa con la misma clave.
4. Si no hay una evaluación previa que reutilizar, lee el historial del cliente, ejecuta `RiskRuleEngine.evaluate`, construye el registro y lo inserta junto a sus reglas activadas en una transacción.
5. El controlador responde `201` con `Location: /evaluations/{id}`, o `200` con `replayed: true` si se trata de un replay idempotente.

Las excepciones esperadas se traducen al sobre `{"error":{"code","message"}}`; las inesperadas se registran y se responden como `500 INTERNAL_ERROR`.

## 2. Reloj y resolución temporal

- `ClockConfig` proporciona un bean `Clock`: si la propiedad `risklens.fixed-clock` tiene texto, usa `Clock.fixed(Instant.parse(valor), UTC)`; si está vacía, `Clock.systemUTC()`.
- En cada evaluación nueva, `EvaluationService` toma `Instant.now(clock).truncatedTo(ChronoUnit.SECONDS)` como `createdAt`. Esa marca se guarda en la base como milisegundos epoch y se devuelve como `DateTimeFormatter.ISO_INSTANT` (por ejemplo `2026-01-15T10:00:00Z`).
- El historial se consulta usando `nowMillis = createdAt.toEpochMilli()` de la nueva evaluación; por tanto todas las comparaciones de ventana usan el instante real de la petición.
- En el perfil `demo` el reloj está fijado a `2026-01-15T10:00:00Z`, de modo que las 8 evaluaciones de la demo comparten `createdAt`.

## 3. Reglas de riesgo

`RiskRuleEngine.evaluate(request, history)` ejecuta siempre las cinco reglas en el orden de la tabla, sin cortocircuito. Cada regla que se cumple añade un `RuleHit(code, points, description)` a la lista.

| Orden | Código | Puntos | Condición | Ventana | Origen de los datos |
|---:|---|---:|---|---|---|
| 1 | `HIGH_AMOUNT` | 30 | `amountMinor >= highAmountThresholdMinor` (100 000) | — | Petición |
| 2 | `CROSS_BORDER` | 20 | `!cardCountry.equals(ipCountry)` | — | Petición |
| 3 | `NEW_CUSTOMER_HIGH_AMOUNT` | 25 | `totalPriorEvaluations == 0 && amountMinor >= newCustomerAmountThresholdMinor` (50 000) | Histórico completo | `CustomerHistory.totalPriorEvaluations` |
| 4 | `VELOCITY_24H` | 20 | `velocityWindowEvaluations >= velocityPriorCountThreshold` (3) | `created_at >= now - velocityWindow` (PT24H) | `CustomerHistory.velocityWindowEvaluations` |
| 5 | `PRIOR_DECLINE_24H` | 15 | `priorDeclineWindowDeclines >= priorDeclineCountThreshold` (1) | `created_at >= now - priorDeclineWindow` (PT24H) | `CustomerHistory.priorDeclineWindowDeclines` |

Cálculo:

```text
rawScore = suma de puntos de las reglas activadas
score    = min(100, rawScore)
si score >= declineThreshold (70):   decision = DECLINE
si no, si score >= reviewThreshold (30): decision = REVIEW
si no:                               decision = ALLOW
```

Detalles:

- `score` es el valor publicado; `rawScore` puede superar 100 internamente (por ejemplo 110 con las cinco reglas) pero no se expone en la API ni se persiste.
- Las reglas se evalúan todas aunque la puntuación ya sea suficiente para `DECLINE`; `ruleHits` siempre explica la puntuación completa y en el orden fijo de la tabla.
- Una regla con 0 puntos configurados sigue apareciendo en `ruleHits` si su condición se cumple, con `points: 0`.
- Las descripciones se construyen con los valores efectivos de la petición y de la configuración:
  - `HIGH_AMOUNT`: `Amount <amountMinor> is at or above the high-amount threshold <highAmountThresholdMinor>.`
  - `CROSS_BORDER`: `Card country <cardCountry> differs from IP country <ipCountry>.`
  - `NEW_CUSTOMER_HIGH_AMOUNT`: `No prior evaluations for customer and amount <amountMinor> is at or above <newCustomerAmountThresholdMinor>.`
  - `VELOCITY_24H`: `Customer has <velocityWindowEvaluations> prior evaluations within <velocityWindow> (threshold <velocityPriorCountThreshold>).` La ventana se serializa como `Duration` ISO-8601 (`PT24H`).
  - `PRIOR_DECLINE_24H`: `Customer has <priorDeclineWindowDeclines> prior DECLINE evaluations within <priorDeclineWindow> (threshold <priorDeclineCountThreshold>).`

### 3.1 Historial del cliente

Antes de insertar la nueva evaluación, `EvaluationService` consulta tres contadores en `EvaluationRepository`:

| Contador | Consulta | Uso |
|---|---|---|
| `totalPriorEvaluations` | `COUNT(*) FROM evaluations WHERE customer_id = :customerId` | `NEW_CUSTOMER_HIGH_AMOUNT` (histórico completo, sin ventana) |
| `velocityWindowEvaluations` | `COUNT(*) ... WHERE customer_id = :customerId AND created_at >= :now - velocityWindow` | `VELOCITY_24H` |
| `priorDeclineWindowDeclines` | `COUNT(*) ... WHERE customer_id = :customerId AND decision = 'DECLINE' AND created_at >= :now - priorDeclineWindow` | `PRIOR_DECLINE_24H` |

- La comparación es `created_at >= since`: una evaluación creada exactamente 24 horas antes **cuenta**; una creada 24 horas y un segundo antes ya no.
- Como la nueva evaluación todavía no está insertada, nunca se cuenta a sí misma.
- `totalPriorEvaluations` no caduca: un cliente con una evaluación de hace 72 horas sigue siendo cliente conocido y no activa `NEW_CUSTOMER_HIGH_AMOUNT`, aunque las ventanas de 24 horas estén vacías.

## 4. Idempotencia

### 4.1 Cabecera

`IdempotencyKeys.validateOrNull(rawKey)`:

- `null` (cabecera ausente) → no se usa idempotencia; la petición crea siempre una evaluación nueva.
- Cadena que cumple `^[A-Za-z0-9][A-Za-z0-9_.:-]{0,79}$` → se usa como clave.
- Cualquier otro valor (vacío, solo espacios, empieza por `-` o `_`, espacios internos, salto de línea, caracteres no ASCII, más de 80 caracteres, `/`) → `ApiException` `422 INVALID_IDEMPOTENCY_KEY` con el mensaje `Idempotency-Key must match ^[A-Za-z0-9][A-Za-z0-9_.:-]*$ with 1 to 80 characters.`

El controlador recibe la cabecera con `@RequestHeader(value = "Idempotency-Key", required = false)` y la pasa como cadena al servicio, que la valida con `IdempotencyKeys.validateOrNull` antes de cualquier otra comprobación. Las pruebas unitarias de `IdempotencyKeysTest` cubren los formatos válidos e inválidos directamente sobre esa cadena y `EvaluationApiIntegrationTest` comprueba a través de MockMvc que una clave inválida o vacía devuelve `422` sin crear evaluaciones.

### 4.2 Hash del pago

`PayloadHasher.hash(request)` construye la cadena canónica:

```text
customerId|merchantId|amountMinor|currency|cardCountry|ipCountry
```

y devuelve su SHA-256 en hexadecimal minúscula de 64 caracteres. Los campos validados no pueden contener `|`, por lo que la concatenación es unívoca. El orden de las propiedades JSON no influye: dos cuerpos con los mismos valores y distinto orden producen el mismo hash. Cambiar cualquier campo (incluido el importe o alguno de los dos países) produce un hash distinto.

### 4.3 Algoritmo

Con una clave válida `K` y un hash `H`:

1. Buscar una evaluación con `idempotency_key = K`.
2. Si existe:
   - Si su `payload_hash == H` → devolver la evaluación almacenada con `replayed = true` (HTTP `200`, sin `Location`).
   - Si su `payload_hash != H` → `409 IDEMPOTENCY_KEY_REUSED` con `Idempotency-Key was already used with a different payload.`
3. Si no existe: calcular historial, evaluar reglas, insertar la evaluación con `idempotency_key = K` y `payload_hash = H` y devolverla con `replayed = false` (HTTP `201`, `Location: /evaluations/{id}`).
4. Si la inserción lanza `DuplicateKeyException` (otra petición concurrente insertó la misma clave entre la búsqueda y la inserción): volver a leer la evaluación por `K` y aplicar el paso 2 (replay o conflicto).

Notas:

- La clave vacía se inserta como `NULL` mediante `NULLIF(:idempotencyKey, '')` porque `JdbcClient` no admite enlazar `null` directamente; en la base, las evaluaciones sin clave tienen `idempotency_key NULL` y la restricción `UNIQUE` de H2 permite múltiples `NULL`.
- Las evaluaciones sin clave tienen `payload_hash` calculado igualmente, pero no participan en ninguna comparación de idempotencia.
- Un replay no inserta filas ni recalcula reglas: devuelve exactamente `score`, `decision`, `createdAt`, `rulesVersion` y `ruleHits` almacenados.

## 5. Validación de la petición

`EvaluationRequest` es un `record` con Bean Validation:

| Campo | Anotaciones | Mensaje |
|---|---|---|
| `customerId` | `@NotNull`, `@Pattern(^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$)` | `must not be null` / `must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters)` |
| `merchantId` | igual | igual |
| `amountMinor` | `@NotNull`, `@Min(1)` | `must not be null` / `must be greater than or equal to 1` |
| `currency` | `@NotNull`, `@Pattern(^[A-Z]{3}$)` | `must not be null` / `must match ^[A-Z]{3}$ (three uppercase letters)` |
| `cardCountry` | `@NotNull`, `@Pattern(^[A-Z]{2}$)` | `must not be null` / `must match ^[A-Z]{2}$ (two uppercase letters)` |
| `ipCountry` | igual | igual |

- `@Min` sobre `Long` no rechaza `null`, por eso cada campo lleva también `@NotNull`. Con un campo `null`, Hibernate Validator emite solo `must not be null` (las anotaciones `@Pattern` y `@Min` consideran `null` válido).
- `amountMinor` es entero JSON; un valor decimal o una cadena no numérica falla en la deserialización de Jackson y se convierte en `INVALID_REQUEST_BODY`.
- `MethodArgumentNotValidException` se traduce a `422 VALIDATION_FAILED`: se toma cada `FieldError`, se formatea como `campo: mensaje`, se ordenan las cadenas alfabéticamente y se unen con `"; "`. Si no hay errores de campo, el mensaje es `Request validation failed.`
- Cualquier problema de lectura del cuerpo (`HttpMessageNotReadableException`: JSON mal formado, cuerpo vacío, `null`, array, tipo incorrecto, propiedad desconocida) produce `422 INVALID_REQUEST_BODY` con el mensaje fijo `Request body must be a valid JSON evaluation matching the schema without unknown fields.`

## 6. API HTTP

### 6.1 `POST /evaluations`

- Consume `application/json`. Otro `Content-Type` produce `415 UNSUPPORTED_MEDIA_TYPE` (`Content-Type must be application/json.`).
- Cabecera opcional `Idempotency-Key`.
- Respuesta nueva: `201 Created`, `Location: /evaluations/{id}` y cuerpo `EvaluationResponse`.
- Respuesta replay: `200 OK`, sin cabecera `Location`, cuerpo con `replayed: true`.
- Errores: `409`, `415`, `422`.

Forma de `EvaluationResponse` (orden de claves):

```json
{
  "id": "evl_...",
  "customerId": "...",
  "merchantId": "...",
  "amountMinor": 60000,
  "currency": "EUR",
  "cardCountry": "DE",
  "ipCountry": "FR",
  "score": 45,
  "decision": "REVIEW",
  "rulesVersion": "1",
  "createdAt": "2026-01-15T10:00:00Z",
  "ruleHits": [{"code": "CROSS_BORDER", "points": 20, "description": "..."}],
  "replayed": false
}
```

Los identificadores se generan con `IdGenerator`: en ejecución normal `RandomIdGenerator` (`@Profile("!demo")`) usa `SecureRandom` para 12 bytes → `evl_` + 24 hex; en `demo`, `SequentialIdGenerator` (`@Profile("demo")`) usa un contador atómico que empieza en 1 y formatea `evl_%024x`.

### 6.2 `GET /evaluations/{id}`

- `200 OK` con `EvaluationResponse` y `replayed: false`.
- `404 EVALUATION_NOT_FOUND` con `Evaluation '<id>' was not found.` si no existe.
- Las reglas se leen de `evaluation_rule_hits` ordenadas por `hit_order`.

### 6.3 `GET /evaluations`

Parámetros opcionales:

| Parámetro | Regla | Error |
|---|---|---|
| `decision` | Debe ser exactamente `ALLOW`, `REVIEW` o `DECLINE` (mayúsculas) | `400 INVALID_QUERY_PARAMETER`: `decision must be one of ALLOW, REVIEW, DECLINE.` |
| `customerId` | Debe cumplir `^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$` | `400 INVALID_QUERY_PARAMETER`: `customerId must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters).` |
| `limit` | Entero entre 1 y 200; por defecto 50 | `400 INVALID_QUERY_PARAMETER`: `limit must be between 1 and 200.` o `Invalid value for query parameter 'limit'.` si no es entero |

- El orden es `ORDER BY created_at DESC, seq DESC LIMIT :limit`: la evaluación más reciente primero y, dentro del mismo segundo, la insertada más tarde primero.
- La respuesta es `{"items":[...],"count":n}`, con `replayed: false` en todos los elementos y `count` igual al número de elementos devueltos.
- Un filtro sin coincidencias devuelve `200` con `items: []` y `count: 0`.

### 6.4 `GET /health`

```json
{
  "status": "UP",
  "version": "1.0.0",
  "rulesVersion": "1",
  "counts": {"ALLOW": 0, "REVIEW": 0, "DECLINE": 0, "total": 0}
}
```

- `counts` se calcula con `SELECT decision, COUNT(*) FROM evaluations GROUP BY decision`; las decisiones sin filas valen 0 y `total` es la suma.
- `version` sale de `BuildProperties` (generado por `spring-boot-maven-plugin` con la versión del proyecto). Si el bean no existe o no tiene versión, se devuelve `unknown`.
- `rulesVersion` sale de `risklens.rules-version`.

### 6.5 Errores

`ApiExceptionHandler` (`@RestControllerAdvice`) traduce:

| Excepción | HTTP | Código | Mensaje |
|---|---:|---|---|
| `ApiException` | el de la excepción | el de la excepción | el de la excepción |
| `MethodArgumentNotValidException` | `422` | `VALIDATION_FAILED` | campos ordenados unidos con `"; "` |
| `HttpMessageNotReadableException` | `422` | `INVALID_REQUEST_BODY` | mensaje fijo |
| `MethodArgumentTypeMismatchException` | `400` | `INVALID_QUERY_PARAMETER` | `Invalid value for query parameter '<nombre>'.` |
| `HttpRequestMethodNotSupportedException` | `405` | `METHOD_NOT_ALLOWED` | `HTTP method is not supported for this resource.` |
| `HttpMediaTypeNotSupportedException` | `415` | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type must be application/json.` |
| `NoResourceFoundException`, `NoHandlerFoundException` | `404` | `NOT_FOUND` | `Resource not found.` |
| `Exception` | `500` | `INTERNAL_ERROR` | `Unexpected server error.` (traza en el log) |

Códigos de dominio de `ApiException`: `INVALID_REQUEST_BODY` (`422`), `INVALID_IDEMPOTENCY_KEY` (`422`), `IDEMPOTENCY_KEY_REUSED` (`409`), `EVALUATION_NOT_FOUND` (`404`) e `INVALID_QUERY_PARAMETER` (`400`).

## 7. Configuración y perfiles

`RiskProperties` (`@ConfigurationProperties(prefix = "risklens")`, `@Validated`) contiene `rulesVersion` y un objeto `Rules` anidado con `@Valid`. Restricciones:

- `rulesVersion`: no vacío, máximo 20 caracteres.
- Umbrales de importe y de conteo: `>= 1`.
- Puntos y umbrales de decisión: `0`–`100` (los umbrales de decisión, `1`–`100`).
- `reviewThreshold <= declineThreshold` (`@AssertTrue isThresholdsOrdered`).
- `velocityWindow` y `priorDeclineWindow` no nulos y duraciones positivas (`@AssertTrue isWindowsPositive`).

Un error de enlace o validación impide crear el contexto de Spring y la aplicación no arranca; en la demo se captura como `RuntimeException`, se imprime `error: <causa>` en `stderr` y se devuelve `12`.

Perfiles:

| Perfil | Fichero | Base de datos | Reloj | IDs | Web |
|---|---|---|---|---|---|
| por defecto | `application.yml` | `jdbc:h2:file:./output/risklens;DB_CLOSE_ON_EXIT=FALSE` | sistema UTC | aleatorios | puerto 8080 |
| `demo` | `application-demo.yml` | `jdbc:h2:mem:risklens-demo;DB_CLOSE_ON_EXIT=FALSE` | fijo `2026-01-15T10:00:00Z` | secuenciales | desactivada |
| `test` | `src/test/resources/application-test.yml` | `jdbc:h2:mem:risklens-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE` | `MutableClock` inyectado por `TestClockConfig` | aleatorios | MockMvc |

En `demo`, `spring.main.banner-mode: off`, `log-startup-info: false`, `logging.level.root: WARN` y `web-application-type: none`. La base en memoria de `demo` no usa `DB_CLOSE_DELAY=-1`, por lo que al cerrar el contexto se descarta; esto permite ejecutar `runDemo()` dos veces en la misma JVM con resultados idénticos.

## 8. Demo determinista

`RiskLensApplication.main` comprueba si `args[0]` es `demo`; en tal caso llama a `runDemo(resto de argumentos)`, que:

1. Crea un `SpringApplication` con `WebApplicationType.NONE` y el perfil adicional `demo`.
2. Arranca el contexto y obtiene `DemoRunner`.
3. Ejecuta `DemoRunner.run()`, que llama a `EvaluationService.create` y `HealthService.health` y construye la salida en un `StringBuilder` antes de imprimirla.
4. Cierra el contexto y devuelve `0`; si se lanza una `RuntimeException`, `reportDemoFailure` imprime `error: <mensaje de la causa raíz>` en `stderr` y devuelve `12`.

Pasos y valores verificados:

| Paso | Etiqueta | Cliente / comercio | Importe, divisa, tarjeta/IP | Clave | Resultado |
|---:|---|---|---|---|---|
| 01 | allow: low-value domestic payment | CUST-DEMO-ALLOW / MER-1001 | 2500 EUR DE/DE | `demo-allow-1` | `201 ALLOW`, 0, sin hits, `evl_...001` |
| 02–04 | velocity seed 1..3 | CUST-DEMO-VELOCITY / MER-2001 | 1000 EUR DE/DE | `demo-velocity-1..3` | `201 ALLOW`, 0, sin hits, `evl_...002..004` |
| 05 | velocity trigger: 4th payment in 24h window | CUST-DEMO-VELOCITY / MER-2001 | 100000 EUR DE/DE | `demo-velocity-4` | `201 REVIEW`, 50, `HIGH_AMOUNT+VELOCITY_24H`, `evl_...005` |
| 06 | new customer + high amount + cross-border | CUST-DEMO-CROSS / MER-3001 | 60000 EUR DE/FR | `demo-cross-1` | `201 REVIEW`, 45, `CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT`, `evl_...006` |
| 07 | replay: same Idempotency-Key and payload | igual al paso 06 | igual | `demo-cross-1` | `200 REVIEW`, 45, mismos hits, mismo id, `replayed=true` |
| 08 | reuse Idempotency-Key with different amount | CUST-DEMO-CROSS / MER-3001 | 65000 EUR DE/FR | `demo-cross-1` | `409 IDEMPOTENCY_KEY_REUSED` |
| 09 | decline: new customer + high amount + cross-border | CUST-DEMO-DECLINE / MER-4001 | 150000 USD US/NG | `demo-decline-1` | `201 DECLINE`, 75, `HIGH_AMOUNT+CROSS_BORDER+NEW_CUSTOMER_HIGH_AMOUNT`, `evl_...007` |
| 10 | prior-decline review: cross-border after decline | CUST-DEMO-DECLINE / MER-4001 | 1000 EUR DE/FR | `demo-decline-2` | `201 REVIEW`, 35, `CROSS_BORDER+PRIOR_DECLINE_24H`, `evl_...008` |

Al final: `[health] status=UP version=1.0.0 rulesVersion=1 counts=ALLOW:4 REVIEW:3 DECLINE:1 total:8` y `Demo completed successfully.` La demo no escribe ficheros ni abre puertos.

## 9. Datos de ejemplo

`data/sample_payments.json` contiene tres muestras ficticias con `name`, `idempotencyKey` y `body`:

| Muestra | Cliente / comercio | Importe | Países | Clave | Resultado con un cliente nuevo |
|---|---|---|---|---|---|
| `allow-low-value-domestic` | CUST-1001 / MER-2001 | 2500 EUR | DE/DE | `sample-allow-1` | `ALLOW` 0 |
| `review-new-customer-cross-border` | CUST-1002 / MER-2002 | 60000 EUR | DE/FR | `sample-review-1` | `REVIEW` 45 |
| `decline-new-customer-high-amount-cross-border` | CUST-1003 / MER-2003 | 150000 USD | US/NG | `sample-decline-1` | `DECLINE` 75 |

Los resultados asumen un primer pago de cada cliente en la base; repetir una muestra con la misma clave devuelve el replay correspondiente.
