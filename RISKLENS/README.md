# RISKLENS

**[Read this documentation in English](README.en.md)**

**Servicio REST de decisiones de riesgo de pagos con Spring Boot, motor de reglas determinista, idempotencia y persistencia H2**

RISKLENS evalúa cada pago ficticio contra cinco reglas de riesgo configurables (importe alto, operación transfronteriza, cliente nuevo con importe alto, velocidad de evaluaciones en 24 horas y rechazo previo reciente), calcula una puntuación de 0 a 100, devuelve `ALLOW`, `REVIEW` o `DECLINE` con el detalle ordenado de cada regla activada y persiste la evaluación y su historial. Expone una API HTTP, una demo determinista por consola y counters de salud.

> Proyecto educativo de portfolio. Usa datos ficticios, no es un motor antifraude real, no incluye autenticación ni alta disponibilidad y no debe usarse en producción sin controles adicionales.

## Funcionalidad

- API REST con Spring Boot 3.5.16 y Java 21: creación, consulta por identificador, listado filtrado y `/health`.
- Motor de reglas puro y ordenado: las cinco reglas se evalúan siempre (sin cortocircuito) y las reglas activadas se devuelven en orden fijo.
- Puntuación configurable con tope en 100 y umbrales de decisión: `score >= 70` → `DECLINE`, `score >= 30` → `REVIEW`, en otro caso `ALLOW`.
- Idempotencia opcional mediante cabecera `Idempotency-Key`: misma clave y mismo pago → `200` con `replayed: true` y la evaluación almacenada; misma clave y pago distinto → `409 IDEMPOTENCY_KEY_REUSED`; sin clave o con claves distintas → nueva evaluación.
- Validación estricta del cuerpo JSON con Bean Validation: campos obligatorios, patrones, `amountMinor >= 1` y rechazo de propiedades desconocidas.
- Sobre de error uniforme `{"error":{"code","message"}}` con códigos estables y estados `400`, `404`, `405`, `409`, `415`, `422` y `500`.
- Persistencia H2 local con esquema inicializado al arrancar, índices por cliente y fecha, y detalle de reglas en tabla hija con borrado en cascada.
- Reloj inyectable (`Clock`): reloj del sistema por defecto y reloj fijo en el perfil `demo` para que la salida sea reproducible.
- Demo determinista `java -jar target/risklens-1.0.0.jar demo`: sin servidor web, con H2 en memoria, reloj fijo `2026-01-15T10:00:00Z` e identificadores secuenciales; imprime 10 pasos y el estado de `/health`, y termina con código `0`.
- Scripts `build.sh`, `check.sh`, `run.sh`, `Makefile`, datos ficticios de ejemplo y puertas de calidad con JUnit 5, JaCoCo y Checkstyle.

## Requisitos y ejecución

Requiere JDK 21 y Maven 3.9 o superior. Verificado localmente con Temurin JDK 21.0.13.1 y Apache Maven 3.9.16 en Windows. Desde este directorio:

```bash
./build.sh
./run.sh
./check.sh
```

- `./build.sh` ejecuta `mvn -q -DskipTests package` y genera el JAR ejecutable `target/risklens-1.0.0.jar` (incluye `META-INF/build-info.properties`, origen de la versión `1.0.0` que muestra `/health`).
- `./run.sh` ejecuta la demo determinista (`java -jar target/risklens-1.0.0.jar demo`) y devuelve `0`.
- `./check.sh` ejecuta `mvn -q verify`: pruebas unitarias y de integración, umbral de cobertura JaCoCo del 85 % en líneas y ramas, y Checkstyle (incluye fuentes de prueba).

Objetivos de `Makefile`:

```bash
make build
make check
make run
make serve
make clean
```

`make serve` (o `java -jar target/risklens-1.0.0.jar` sin argumentos) arranca la API HTTP en el puerto `8080` con la base H2 en fichero `./output/risklens`. `./run.sh` construye el JAR si todavía no existe. Los perfiles y la configuración se describen más abajo.

## Inicio rápido

### Demo determinista

```bash
./run.sh
# equivalente a:
java -jar target/risklens-1.0.0.jar demo
```

La demo usa el perfil `demo` (`web-application-type: none`, H2 en memoria `jdbc:h2:mem:risklens-demo;DB_CLOSE_ON_EXIT=FALSE`, reloj fijo `2026-01-15T10:00:00Z`, identificadores secuenciales `evl_000000000000000000000001`, ...) e invoca directamente a los servicios, sin abrir puertos. Salida verificada:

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

Pasos que ilustra: pago doméstico de bajo importe (`ALLOW`, 0 puntos); tres pagos semilla para un cliente; cuarto pago de 100 000 unidades que activa `HIGH_AMOUNT` (+30) y `VELOCITY_24H` (+20) → `REVIEW` con 50; cliente nuevo con 60 000 y país de tarjeta distinto al de IP → `REVIEW` con 45 (`CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`); replay de la misma clave con `replayed=true`; reutilización de la clave con otro importe → `409`; cliente nuevo con 150 000 USD y países distintos → `DECLINE` con 75; y una operación transfronteriza de 1 000 tras el rechazo → `REVIEW` con 35 (`CROSS_BORDER` + `PRIOR_DECLINE_24H`). Las 8 evaluaciones persistidas quedan en `ALLOW:4 REVIEW:3 DECLINE:1`.

Si la demo falla (por ejemplo, con una configuración inválida como `demo --risklens.rules.decline-threshold=10`), el error se escribe en `stderr` como `error: <causa>` y el proceso termina con código `12`.

### Servidor HTTP

```bash
# API en http://localhost:8080 con H2 en ./output/risklens
java -jar target/risklens-1.0.0.jar

# Otro puerto y otra base en memoria
java -jar target/risklens-1.0.0.jar --server.port=18080 \
  --spring.datasource.url='jdbc:h2:mem:risklens-local;DB_CLOSE_DELAY=-1'
```

### Recorrido con `curl`

```bash
BASE=http://localhost:8080

# 1. Estado y contadores
curl -s "$BASE/health"

# 2. Crear una evaluación con clave de idempotencia (201, Location: /evaluations/evl_...)
curl -s -i -X POST "$BASE/evaluations" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: sample-review-1' \
  -d '{"customerId":"CUST-1002","merchantId":"MER-2002","amountMinor":60000,"currency":"EUR","cardCountry":"DE","ipCountry":"FR"}'

# 3. Repetir la misma petición: 200 con replayed=true y el mismo id
curl -s -X POST "$BASE/evaluations" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: sample-review-1' \
  -d '{"customerId":"CUST-1002","merchantId":"MER-2002","amountMinor":60000,"currency":"EUR","cardCountry":"DE","ipCountry":"FR"}'

# 4. Consultar y listar
curl -s "$BASE/evaluations/<id>"
curl -s "$BASE/evaluations?decision=REVIEW&limit=10"
curl -s "$BASE/evaluations?customerId=CUST-1002"
```

Se puede probar el servidor real con los cuerpos ficticios de `data/sample_payments.json`.

## Reglas de riesgo

Cada pago se evalúa siempre contra las cinco reglas en este orden. Una regla que se cumple añade sus puntos y una entrada a `ruleHits`; las reglas que no se cumplen no añaden nada.

| Orden | Código | Puntos por defecto | Condición (valores por defecto) |
|---:|---|---:|---|
| 1 | `HIGH_AMOUNT` | 30 | `amountMinor >= 100000` |
| 2 | `CROSS_BORDER` | 20 | `cardCountry != ipCountry` |
| 3 | `NEW_CUSTOMER_HIGH_AMOUNT` | 25 | Sin evaluaciones previas del cliente (histórico completo) y `amountMinor >= 50000` |
| 4 | `VELOCITY_24H` | 20 | Al menos 3 evaluaciones previas del cliente con `createdAt >= ahora - 24h` |
| 5 | `PRIOR_DECLINE_24H` | 15 | Al menos 1 evaluación previa `DECLINE` del cliente con `createdAt >= ahora - 24h` |

- `rawScore` es la suma de los puntos de las reglas activadas; `score = min(100, rawScore)`.
- Decisión: `score >= declineThreshold` (70) → `DECLINE`; `score >= reviewThreshold` (30) → `REVIEW`; en otro caso `ALLOW`.
- El historial se calcula **antes** de insertar la evaluación actual: la propia evaluación nunca cuenta como previa.
- `NEW_CUSTOMER_HIGH_AMOUNT` usa el total histórico de evaluaciones previas del cliente, aunque hayan pasado días. Las reglas de ventana (`VELOCITY_24H` y `PRIOR_DECLINE_24H`) solo cuentan evaluaciones con `created_at >= ahora - ventana` (frontera inclusiva: justo en el límite de 24 h cuenta; un segundo después ya no).
- Las marcas de tiempo se truncan a segundos antes de persistir y comparar.
- Las descripciones de `ruleHits` son deterministas:
  - `HIGH_AMOUNT`: `Amount <importe> is at or above the high-amount threshold <umbral>.`
  - `CROSS_BORDER`: `Card country <tarjeta> differs from IP country <ip>.`
  - `NEW_CUSTOMER_HIGH_AMOUNT`: `No prior evaluations for customer and amount <importe> is at or above <umbral>.`
  - `VELOCITY_24H`: `Customer has <n> prior evaluations within <ventana> (threshold <umbral>).`
  - `PRIOR_DECLINE_24H`: `Customer has <n> prior DECLINE evaluations within <ventana> (threshold <umbral>).`

Ejemplos con la configuración por defecto: pago doméstico de 2500 de un cliente conocido → `ALLOW` 0; pago de 2500 con tarjeta `DE` e IP `FR` → `ALLOW` 20; primer pago de un cliente por 60 000 y países distintos → `REVIEW` 45; primer pago de un cliente por 150 000 con países distintos → `DECLINE` 75; pago de 1000 de un cliente con un `DECLINE` previo en 24 h y países distintos → `REVIEW` 35.

## API HTTP

Todas las peticiones y respuestas usan JSON (`application/json`) salvo los errores de contenido no soportado. Las marcas de tiempo son cadenas ISO-8601 UTC con precisión de segundos (por ejemplo `2026-01-15T10:00:00Z`). Los errores usan el sobre `{"error":{"code":"...","message":"..."}}`.

| Método y ruta | Descripción | Respuestas |
|---|---|---|
| `POST /evaluations` | Evalúa un pago. Cuerpo JSON con `customerId`, `merchantId`, `amountMinor`, `currency`, `cardCountry`, `ipCountry`. Cabecera opcional `Idempotency-Key`. | `201` nueva (con `Location: /evaluations/{id}`), `200` replay (`replayed: true`, sin `Location`), `409` clave reutilizada con otro pago, `415` contenido no JSON, `422` validación, cuerpo o clave inválidos |
| `GET /evaluations/{id}` | Obtiene una evaluación persistida. | `200`, `404 EVALUATION_NOT_FOUND` |
| `GET /evaluations?decision=&customerId=&limit=50` | Lista evaluaciones de la más reciente a la más antigua. `decision` exacta (`ALLOW`, `REVIEW`, `DECLINE`), `customerId` con el patrón de identificador, `limit` entre 1 y 200. | `200` con `{"items":[...],"count":n}`, `400 INVALID_QUERY_PARAMETER` |
| `GET /health` | Estado, versión de build, versión de reglas y contadores por decisión. | `200` |

### Petición de evaluación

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

| Campo | Tipo | Validación | Mensaje de error |
|---|---|---|---|
| `customerId` | string | Obligatorio; `^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$` | `must not be null` / `must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters)` |
| `merchantId` | string | Obligatorio; mismo patrón | igual que `customerId` |
| `amountMinor` | entero | Obligatorio; `>= 1` | `must not be null` / `must be greater than or equal to 1` |
| `currency` | string | Obligatorio; `^[A-Z]{3}$` | `must not be null` / `must match ^[A-Z]{3}$ (three uppercase letters)` |
| `cardCountry` | string | Obligatorio; `^[A-Z]{2}$` | `must not be null` / `must match ^[A-Z]{2}$ (two uppercase letters)` |
| `ipCountry` | string | Obligatorio; `^[A-Z]{2}$` | igual que `cardCountry` |

- Las propiedades desconocidas se rechazan (`spring.jackson.deserialization.fail-on-unknown-properties: true`).
- Un JSON mal formado, vacío, `null`, un array o un tipo incorrecto (por ejemplo `amountMinor: "abc"`) produce `422 INVALID_REQUEST_BODY` con el mensaje `Request body must be a valid JSON evaluation matching the schema without unknown fields.`
- Los errores de campos se ordenan por nombre de campo y se unen con `"; "` con el formato `campo: mensaje`. Ejemplo con todos los campos mal: `amountMinor: must be greater than or equal to 1; cardCountry: must match ^[A-Z]{2}$ (two uppercase letters); currency: ...; customerId: ...; ipCountry: ...; merchantId: ...`.
- Un `Content-Type` distinto de `application/json` produce `415 UNSUPPORTED_MEDIA_TYPE` con `Content-Type must be application/json.`

### Respuesta de evaluación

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

- `id`: `evl_` seguido de 24 caracteres hexadecimales en minúscula. En ejecución normal se generan con `SecureRandom` (12 bytes); en el perfil `demo`, de forma secuencial desde `evl_000000000000000000000001`.
- `ruleHits`: solo las reglas activadas, en el orden fijo de la tabla de reglas.
- `replayed`: `false` en creaciones, consultas individuales y listados; `true` solo en la respuesta `200` de un replay idempotente.
- `GET /evaluations` devuelve `{"items":[<evaluación>, ...],"count":<n>}`, ordenado por `createdAt` descendente y, a igualdad de instante, por secuencia de inserción descendente (la última creada primero). `count` es el número de elementos devueltos.

### Idempotencia

- La cabecera `Idempotency-Key` es opcional. Si se envía, debe cumplir `^[A-Za-z0-9][A-Za-z0-9_.:-]{0,79}$`: de 1 a 80 caracteres, empieza por letra o dígito y continúa con letras, dígitos, `_`, `.`, `:` o `-`. Una clave vacía o inválida produce `422 INVALID_IDEMPOTENCY_KEY` con el mensaje `Idempotency-Key must match ^[A-Za-z0-9][A-Za-z0-9_.:-]*$ with 1 to 80 characters.`
- El hash del pago es SHA-256 en hexadecimal minúscula de la cadena `customerId|merchantId|amountMinor|currency|cardCountry|ipCountry`. El orden de las propiedades JSON no influye.
- Primera petición con una clave → se crea la evaluación con esa clave (`201`).
- Repetición con la misma clave y el mismo hash → `200`, se devuelve la evaluación almacenada (mismo `id`, `createdAt`, `score`, `decision`, `ruleHits`) con `replayed: true`; no se inserta ninguna fila.
- Repetición con la misma clave y otro hash → `409 IDEMPOTENCY_KEY_REUSED` con `Idempotency-Key was already used with a different payload.`
- Sin cabecera, o con claves distintas, cada petición crea una evaluación nueva.
- La clave se guarda en una columna `UNIQUE` junto al hash. Si dos peticiones concurrentes con la misma clave chocan al insertar, el servicio captura `DuplicateKeyException`, vuelve a leer la clave y aplica la misma lógica de replay o conflicto según el hash.

### Salud

`GET /health` devuelve:

```json
{
  "status": "UP",
  "version": "1.0.0",
  "rulesVersion": "1",
  "counts": {"ALLOW": 0, "REVIEW": 0, "DECLINE": 0, "total": 0}
}
```

`version` procede de `BuildProperties` generado por `spring-boot-maven-plugin` (`1.0.0`); si no está disponible vale `unknown`. `counts.total` es la suma de los contadores de decisión.

### Errores

| HTTP | `error.code` | Cuándo |
|---:|---|---|
| `400` | `INVALID_QUERY_PARAMETER` | `decision` fuera de `ALLOW`/`REVIEW`/`DECLINE`, `customerId` no cumple el patrón, `limit` fuera de 1–200 o no numérico |
| `404` | `EVALUATION_NOT_FOUND` | `GET /evaluations/{id}` con un id inexistente (`Evaluation '<id>' was not found.`) |
| `404` | `NOT_FOUND` | Ruta desconocida (`Resource not found.`) |
| `405` | `METHOD_NOT_ALLOWED` | Método HTTP no admitido para la ruta (`HTTP method is not supported for this resource.`) |
| `409` | `IDEMPOTENCY_KEY_REUSED` | Clave de idempotencia ya usada con otro pago |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | `POST /evaluations` con `Content-Type` distinto de `application/json` |
| `422` | `VALIDATION_FAILED` | Campos del cuerpo inválidos; mensajes ordenados y unidos con `"; "` |
| `422` | `INVALID_REQUEST_BODY` | JSON mal formado, vacío, `null`, tipo incorrecto o propiedad desconocida |
| `422` | `INVALID_IDEMPOTENCY_KEY` | Cabecera `Idempotency-Key` con formato inválido |
| `500` | `INTERNAL_ERROR` | Excepción no controlada (`Unexpected server error.`); se registra la traza en el log del servidor |

Mensajes concretos de parámetros: `decision must be one of ALLOW, REVIEW, DECLINE.`, `limit must be between 1 and 200.`, `customerId must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ (1-40 characters).` e `Invalid value for query parameter 'limit'.` cuando `limit` no es un entero.

## Configuración

`RiskProperties` se enlaza con el prefijo `risklens` y se valida al arrancar; una configuración inválida impide iniciar la aplicación (en la demo se traduce en código `12`). Los valores se pueden sobrescribir con propiedades de Spring o argumentos de línea de comandos (`--risklens.rules.review-threshold=40`).

| Propiedad | Por defecto | Restricciones | Uso |
|---|---|---|---|
| `risklens.rules-version` | `1` | No vacío, máximo 20 caracteres | Se guarda en cada evaluación y se muestra en `/health`. |
| `risklens.rules.high-amount-threshold-minor` | `100000` | `>= 1` | Umbral de `HIGH_AMOUNT`. |
| `risklens.rules.high-amount-points` | `30` | `0`–`100` | Puntos de `HIGH_AMOUNT`. |
| `risklens.rules.cross-border-points` | `20` | `0`–`100` | Puntos de `CROSS_BORDER`. |
| `risklens.rules.new-customer-amount-threshold-minor` | `50000` | `>= 1` | Umbral de importe de `NEW_CUSTOMER_HIGH_AMOUNT`. |
| `risklens.rules.new-customer-points` | `25` | `0`–`100` | Puntos de `NEW_CUSTOMER_HIGH_AMOUNT`. |
| `risklens.rules.velocity-window` | `PT24H` | Duración positiva (`Duration` ISO-8601) | Ventana de `VELOCITY_24H`. |
| `risklens.rules.velocity-prior-count-threshold` | `3` | `>= 1` | Evaluaciones previas en ventana necesarias para `VELOCITY_24H`. |
| `risklens.rules.velocity-points` | `20` | `0`–`100` | Puntos de `VELOCITY_24H`. |
| `risklens.rules.prior-decline-window` | `PT24H` | Duración positiva | Ventana de `PRIOR_DECLINE_24H`. |
| `risklens.rules.prior-decline-count-threshold` | `1` | `>= 1` | Rechazos previos en ventana necesarios para `PRIOR_DECLINE_24H`. |
| `risklens.rules.prior-decline-points` | `15` | `0`–`100` | Puntos de `PRIOR_DECLINE_24H`. |
| `risklens.rules.review-threshold` | `30` | `1`–`100` | Puntuación mínima para `REVIEW`. |
| `risklens.rules.decline-threshold` | `70` | `1`–`100` | Puntuación mínima para `DECLINE`; debe ser `>= review-threshold`. |

Otras propiedades de `src/main/resources/application.yml`:

| Propiedad | Valor | Uso |
|---|---|---|
| `spring.datasource.url` | `jdbc:h2:file:./output/risklens;DB_CLOSE_ON_EXIT=FALSE` | Base H2 en fichero dentro de `output/`. |
| `spring.sql.init.mode` | `always` | Ejecuta `schema.sql` (todo con `IF NOT EXISTS`) al arrancar. |
| `spring.jackson.deserialization.fail-on-unknown-properties` | `true` | Rechaza propiedades desconocidas en el cuerpo. |
| `server.port` | `8080` | Puerto HTTP. |
| `server.error.include-message` / `include-stacktrace` | `never` | No exponer detalles en errores del contenedor. |
| `risklens.fixed-clock` | *(vacío)* | Instante ISO-8601 para reloj fijo; vacío usa `Clock.systemUTC()`. El perfil `demo` lo fija a `2026-01-15T10:00:00Z`. |

Perfiles:

- **Por defecto** (`application.yml`): API HTTP en el puerto 8080, H2 en fichero, reloj del sistema, identificadores aleatorios.
- **`demo`** (`application-demo.yml`, activado por `RiskLensApplication.runDemo`): sin servidor web, H2 en memoria, reloj fijo, identificadores secuenciales, banner y log de arranque desactivados, nivel de log `WARN`.
- **`test`** (`src/test/resources/application-test.yml`): H2 en memoria `jdbc:h2:mem:risklens-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE`, banner desactivado y nivel de log `WARN`; el resto de propiedades de `application.yml` siguen aplicando.

## Persistencia

`schema.sql` crea dos tablas y dos índices:

- `evaluations`: `seq` (identidad, clave primaria), `id` (único), `customer_id`, `merchant_id`, `amount_minor`, `currency`, `card_country`, `ip_country`, `idempotency_key` (único, nullable), `payload_hash`, `score`, `decision` (con `CHECK` para `ALLOW`, `REVIEW`, `DECLINE`), `rules_version` y `created_at` (milisegundos epoch). Índices `idx_evaluations_customer_created (customer_id, created_at)` e `idx_evaluations_created_seq (created_at, seq)`.
- `evaluation_rule_hits`: `evaluation_id`, `hit_order` (base 0), `code`, `points`, `description`; clave primaria `(evaluation_id, hit_order)` y clave foránea a `evaluations(id)` con `ON DELETE CASCADE`.

Los accesos usan `JdbcClient` de Spring (`EvaluationRepository`). La inserción de la evaluación y de sus reglas activadas ocurre en una transacción (`@Transactional` en `EvaluationService.create`). Las lecturas devuelven las reglas ordenadas por `hit_order`. La base es un H2 local embebido: no hay servidor de base de datos, migraciones versionadas ni replicación.

## Datos de ejemplo

- `data/sample_payments.json`: tres pagos ficticios con su `idempotencyKey` y su cuerpo listo para `POST /evaluations`:
  - `sample-allow-1`: `CUST-1001` / `MER-2001`, 2500 EUR, `DE`/`DE` → `ALLOW` 0.
  - `sample-review-1`: `CUST-1002` / `MER-2002`, 60000 EUR, `DE`/`FR` → `REVIEW` 45 (`CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`).
  - `sample-decline-1`: `CUST-1003` / `MER-2003`, 150000 USD, `US`/`NG` → `DECLINE` 75 (`HIGH_AMOUNT` + `CROSS_BORDER` + `NEW_CUSTOMER_HIGH_AMOUNT`).
- `output/`: directorio de la base H2 del servidor (`output/risklens.mv.db` y, si aparece, `output/risklens.trace.db`), ignorado por Git; la demo no escribe ficheros porque usa H2 en memoria.

## Estructura

- `src/main/java/com/finportfolio/risklens/RiskLensApplication.java`: punto de entrada; sin argumentos arranca la API, con `demo` ejecuta la demo y traduce fallos a código `12`.
- `src/main/java/com/finportfolio/risklens/api/`: controladores REST (`/evaluations`, `/health`) y DTOs de respuesta.
- `src/main/java/com/finportfolio/risklens/service/`: `RiskRuleEngine` (reglas puras), `EvaluationService` (idempotencia, historial, transacción, filtros), `HealthService`, `IdempotencyKeys` y `PayloadHasher`.
- `src/main/java/com/finportfolio/risklens/repository/EvaluationRepository.java`: todo el SQL con `JdbcClient`.
- `src/main/java/com/finportfolio/risklens/domain/`: `EvaluationRequest`, `EvaluationRecord`, `RuleHit`, `RuleEvaluation`, `CustomerHistory`, `Decision` y `ValidationPatterns`.
- `src/main/java/com/finportfolio/risklens/config/`: `RiskProperties`, `ClockConfig`.
- `src/main/java/com/finportfolio/risklens/error/`: `ApiException` y `ApiExceptionHandler`.
- `src/main/java/com/finportfolio/risklens/id/`: generador de identificadores aleatorio (perfil normal) y secuencial (perfil `demo`).
- `src/main/java/com/finportfolio/risklens/demo/DemoRunner.java`: recorrido determinista de 10 pasos y salud final.
- `src/main/resources/`: `application.yml`, `application-demo.yml`, `schema.sql`.
- `src/test/java/`: reglas, propiedades, idempotencia/hash, API HTTP, consultas, ventanas temporales, salud y demo.
- `src/test/resources/`: `application-test.yml` y `logback-test.xml`.
- `tests/casos_prueba.md`: catálogo de casos (español).
- `docs/funcionamiento.md`: reglas, ventanas, idempotencia, API y demo (español).
- `docs/arquitectura.md`: capas, persistencia, transacciones, determinismo y pruebas (español).
- `config/checkstyle/checkstyle.xml`: reglas de estilo para fuentes principales y de prueba.

## Pruebas y calidad

`./check.sh` ejecuta `mvn -q verify`, que compila con Java 21, ejecuta la suite JUnit 5 y aplica tres puertas de calidad:

- **Pruebas**: 59 pruebas (5 de propiedades, 16 de la API de evaluación, 6 de consultas/ventanas/salud, 4 de la demo, 16 de claves de idempotencia, 2 del hash y 10 del motor de reglas).
- **Cobertura JaCoCo 0.8.16**: mínimo del 85 % en líneas y ramas para el conjunto del proyecto. Resultado local: 457/479 líneas (95,41 %) y 93/108 ramas (86,11 %).
- **Checkstyle 13.11.0** (plugin 3.6.0): reglas de estilo sobre fuentes principales y de prueba, con longitud máxima de línea de 120 caracteres.

Las pruebas de integración usan `@SpringBootTest` con `MockMvc`, el perfil `test` (H2 en memoria) y un reloj mutable (`MutableClock`) para mover el instante entre peticiones y comprobar las fronteras de las ventanas de 24 horas. La base se limpia antes de cada prueba. La demo se prueba invocando `RiskLensApplication.runDemo()` y capturando la salida estándar; se ejecuta dos veces para comprobar que la salida es idéntica. Mockito no se usa y se excluye de las dependencias de prueba. Resultado local de referencia: 59 pruebas superadas, 0 fallos y 0 errores.

## Integración continua

El workflow [`../.github/workflows/risklens-ci.yml`](../.github/workflows/risklens-ci.yml) se ejecuta en `ubuntu-latest` con Temurin 21 y caché de Maven cuando cambia `RISKLENS/**` o el propio workflow. Ejecuta `bash ./build.sh` y `bash ./check.sh` dentro de `RISKLENS`.

## Límites conocidos

- H2 embebido en un único proceso: no hay base de datos distribuida, réplica ni coordinación entre varias instancias. Dos servidores contra el mismo fichero H2 no están soportados.
- No hay autenticación, autorización, TLS, cuotas, control de tasa ni cifrado de datos en reposo. No debe exponerse directamente a Internet.
- Las reglas son una simulación educativa y fija de umbrales y puntos; no hay listas de sanciones, modelos de fraude, historial por comercio, país de origen del cliente ni devoluciones o anulaciones.
- El historial se calcula en el momento de la evaluación con las evaluaciones ya persistidas; no existen evaluaciones retroactivas ni reprogramación de `createdAt`.
- Las ventanas y el reloj usan la zona UTC; las fechas se truncan a segundos, por lo que dos peticiones dentro del mismo segundo comparten `createdAt`.
- La clave de idempotencia es opcional y no caduca; no hay endpoint para revocarla ni para borrar evaluaciones.
- `GET /evaluations` no tiene paginación por cursor ni orden configurable: solo filtros por decisión y cliente y un límite máximo de 200.
- No hay métricas, trazas ni health checks de la base de datos distintos de los contadores consultados en `GET /health`; `/health` siempre responde `UP` si la aplicación puede atender la petición.
- La versión de reglas es una cadena informativa: cambiar puntos o umbrales no la actualiza automáticamente.
- La demo usa H2 en memoria, reloj fijo e identificadores secuenciales, y llama a los servicios directamente; no arranca el servidor HTTP ni persiste datos. No valida integraciones reales ni requisitos de producción.
- Los datos incluidos son ficticios; no es un servicio antifraude ni de cumplimiento normativo.

## Licencia

MIT. Consulta [`../LICENSE`](../LICENSE).
