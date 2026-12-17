# RISKLENS — Arquitectura

## 1. Resumen

RISKLENS es una aplicación Spring Boot 3.5.16 sobre Java 21 organizada en capas con dependencias dirigidas hacia el dominio:

```text
api ──► service ──► repository ──► H2 (JdbcClient)
 │         │
 │         ├──► domain (records, enums, patrones)
 │         ├──► config (RiskProperties, Clock)
 │         ├──► id (IdGenerator)
 │         └──► error (ApiException)
 ├──► dto (respuestas)
 └──► error (ApiExceptionHandler)

demo ──► service (EvaluationService, HealthService)
RiskLensApplication ──► Spring Boot / DemoRunner
```

- `api` solo traduce HTTP a llamadas de servicio y construye respuestas.
- `service` contiene las reglas (`RiskRuleEngine`), la orquestación transaccional y de idempotencia (`EvaluationService`) y la salud (`HealthService`).
- `repository` concentra todo el SQL con `JdbcClient`.
- `domain` no depende de Spring; `RiskRuleEngine` recibe `RiskProperties` y recibe un `CustomerHistory` ya calculado, por lo que se puede probar sin contexto.
- `error` define excepciones esperadas con código y estado HTTP y su traducción al sobre JSON.

## 2. Componentes

| Componente | Responsabilidad |
|---|---|
| `RiskLensApplication` | `@SpringBootApplication` + `@ConfigurationPropertiesScan`. `main` arranca la API o, si `args[0]` es `demo`, ejecuta `runDemo` sin servidor web y con perfil adicional `demo`. Convierte fallos de la demo en `error: <causa>` (stderr) y código `12`. |
| `api.EvaluationController` | `POST /evaluations` (consumes JSON, `@Valid`, cabecera opcional `Idempotency-Key`, `201` con `Location` o `200` en replay), `GET /evaluations/{id}`, `GET /evaluations` con `decision`, `customerId` y `limit` (por defecto 50). |
| `api.HealthController` | `GET /health`. |
| `api.dto.*` | `EvaluationResponse`, `EvaluationListResponse`, `HealthResponse`, `ApiErrorResponse`. |
| `service.RiskRuleEngine` | Evalúa las cinco reglas en orden fijo, suma puntos, aplica tope 100 y decide. Constantes públicas con los códigos de regla. |
| `service.EvaluationService` | `@Transactional create`: valida clave, calcula hash, busca replay/conflicto, lee historial, evalúa, construye el registro e inserta. `getById` y `list` con validación de filtros. |
| `service.HealthService` | Cuenta evaluaciones por decisión y construye la respuesta de salud con la versión de `BuildProperties` (o `unknown`). |
| `service.IdempotencyKeys` | Valida la cabecera opcional `Idempotency-Key`. |
| `service.PayloadHasher` | SHA-256 hexadecimal del pago canónico `customerId\|merchantId\|amountMinor\|currency\|cardCountry\|ipCountry`. |
| `repository.EvaluationRepository` | Inserta evaluación y reglas activadas; busca por id y por clave; lista recientes con filtros dinámicos; cuenta por cliente, por cliente desde un instante y rechazos desde un instante; cuenta por decisión. |
| `domain.*` | `EvaluationRequest` (validaciones), `EvaluationRecord`, `RuleHit`, `RuleEvaluation`, `CustomerHistory`, `Decision`, `ValidationPatterns`. |
| `config.RiskProperties` | Propiedades `risklens.*` con valores por defecto y validación (`@Validated`, `@AssertTrue`). |
| `config.ClockConfig` | Bean `Clock` fijo o del sistema según `risklens.fixed-clock`. |
| `error.ApiException` / `ApiExceptionHandler` | Excepciones de dominio con estado y código; `@RestControllerAdvice` que produce `{"error":{"code","message"}}`. |
| `id.IdGenerator` | `RandomIdGenerator` (`@Profile("!demo")`, `SecureRandom`, 12 bytes) y `SequentialIdGenerator` (`@Profile("demo")`, contador atómico `evl_%024x`). |
| `demo.DemoRunner` | Recorrido determinista de 10 pasos y resumen de salud; construye la salida completa y la imprime al final. |

## 3. Flujo de una evaluación

```text
POST /evaluations
  ├─ Jackson deserializa (fail-on-unknown-properties=true) ──► error: 422 INVALID_REQUEST_BODY
  ├─ Bean Validation (@Valid) ───────────────────────────────► error: 422 VALIDATION_FAILED
  ├─ EvaluationController.create
  │    └─ EvaluationService.create (@Transactional)
  │         1. IdempotencyKeys.validateOrNull(header) ───────► error: 422 INVALID_IDEMPOTENCY_KEY
  │         2. PayloadHasher.hash(request)
  │         3. repository.findByIdempotencyKey(key) si hay clave
  │              ├─ existe y hash igual ────────────────────► 200 replayed=true
  │              └─ existe y hash distinto ─────────────────► 409 IDEMPOTENCY_KEY_REUSED
  │         4. now = Instant.now(clock).truncatedTo(SECONDS)
  │         5. historial: countAllByCustomer, countByCustomerSince, countDeclinesByCustomerSince
  │         6. RiskRuleEngine.evaluate(request, history)
  │         7. id = idGenerator.nextId(); construir EvaluationRecord
  │         8. repository.insert(record) + reglas
  │              └─ DuplicateKeyException con clave → releer y replay/conflicto
  │         9. devolver EvaluationResponse(replayed=false)
  └─ 201 Created + Location /evaluations/{id}
```

## 4. Decisiones de diseño

### 4.1 Reglas puras y siempre completas

`RiskRuleEngine` no depende de repositorios, reloj ni HTTP. Recibe la petición y un `CustomerHistory` inmutable con los tres contadores ya calculados. Así:

- Las reglas se prueban de forma aislada con casos límite exactos (umbrales inclusivos, puntos configurables, tope 100).
- No hay cortocircuito: todas las reglas se evalúan siempre y `ruleHits` explica la puntuación completa en orden fijo.
- Cambiar la configuración (`RiskProperties`) cambia el comportamiento sin tocar el código.

### 4.2 Historial antes de insertar

`EvaluationService.create` consulta los contadores antes de construir e insertar el registro. El historial siempre excluye la evaluación actual y no requiere consultas sobre filas ya insertadas en la misma transacción. Las ventanas usan `created_at >= now - window` con `now` truncado a segundos, por lo que la frontera es inclusiva y reproducible.

### 4.3 Idempotencia y transacción

- La búsqueda por clave y la inserción están en el mismo método `@Transactional`. La columna `idempotency_key` es `UNIQUE` (nullable).
- `JdbcClient` no acepta enlazar `null` directamente; el repositorio usa `NULLIF(:idempotencyKey, '')` con cadena vacía como centinela. En la base, las evaluaciones sin clave quedan con `NULL`, que H2 permite repetir en una restricción única.
- Si dos peticiones con la misma clave pasan a la vez la búsqueda, una inserta y la otra recibe `DuplicateKeyException`; el servicio la captura, relee la clave y responde con replay o conflicto según el hash.
- El replay devuelve el registro almacenado sin volver a evaluar reglas ni insertar filas; el `replayed` de la respuesta es el único campo que cambia.

### 4.4 Persistencia

- `schema.sql` se ejecuta siempre (`spring.sql.init.mode: always`) y es idempotente (`CREATE TABLE IF NOT EXISTS`, `CREATE INDEX IF NOT EXISTS`).
- `evaluations.seq` es una identidad que actúa como desempate estable de `created_at` en los listados (`ORDER BY created_at DESC, seq DESC`).
- Las reglas activadas se guardan en `evaluation_rule_hits` con `hit_order` base 0 y clave primaria `(evaluation_id, hit_order)`; la clave foránea a `evaluations(id)` usa `ON DELETE CASCADE`.
- Los índices `(customer_id, created_at)` y `(created_at, seq)` cubren las consultas de historial y de listado.
- Los filtros de `findRecent` se construyen dinámicamente con `StringBuilder` y parámetros nombrados enlazados por `JdbcClient` (sin concatenar valores).

### 4.5 Tiempo e identificadores inyectables

- `Clock` es un bean; `ClockConfig` devuelve `Clock.fixed` si `risklens.fixed-clock` tiene valor o `Clock.systemUTC()` en caso contrario.
- En pruebas, `TestClockConfig` registra un `MutableClock` con `@Primary` que permite avanzar el tiempo entre peticiones y comprobar las fronteras de 24 horas.
- Los identificadores se generan con `IdGenerator`; el perfil `demo` usa el generador secuencial para que la salida sea reproducible byte a byte.

### 4.6 Errores estables

- `ApiException` lleva `HttpStatus`, código y mensaje; el manejador lo serializa en el sobre común.
- Los errores de validación se ordenan y unen para que el mensaje sea determinista.
- Los errores de infraestructura no controlados se registran con `LOG.error` y se responden como `500 INTERNAL_ERROR` sin detalles internos; `server.error.include-message` y `include-stacktrace` están a `never`.

### 4.7 Demo determinista sin HTTP

`RiskLensApplication.runDemo` arranca un `SpringApplication` nuevo con `WebApplicationType.NONE` y perfil adicional `demo`:

- `application-demo.yml` desactiva banner y log de arranque, fija H2 en memoria `jdbc:h2:mem:risklens-demo;DB_CLOSE_ON_EXIT=FALSE`, reloj fijo `2026-01-15T10:00:00Z` y nivel de log `WARN`.
- No se usa `DB_CLOSE_DELAY=-1`, así que la base en memoria desaparece al cerrar el contexto; ejecutar `runDemo()` dos veces en la misma JVM produce la misma salida con IDs `evl_000000000000000000000001`..`000008`.
- `DemoRunner` llama a `EvaluationService` y `HealthService` directamente (no pasa por HTTP) y devuelve `0`. El intento de conflicto del paso 08 captura `ApiException` y comprueba que el estado sea `409`; si no se lanza, `DemoRunner` lanza `IllegalStateException` para que la demo no continúe con una invariante rota.
- Cualquier `RuntimeException` en `runDemo` (incluida una configuración inválida al enlazar `RiskProperties`) se captura en `reportDemoFailure`, que recorre la cadena de causas hasta la raíz, imprime `error: <mensaje>` o `error: <nombre simple>` si el mensaje está vacío, y devuelve `12`.

## 5. Construcción y dependencias

- **Spring Boot 3.5.16** como `parent`; `java.version=21`.
- Dependencias: `spring-boot-starter-web`, `spring-boot-starter-validation`, `spring-boot-starter-jdbc`, `com.h2database:h2` (runtime) y `spring-boot-starter-test` (test, excluyendo `mockito-core` y `mockito-junit-jupiter` porque la suite no usa mocks).
- Plugins:
  - `spring-boot-maven-plugin` con la ejecución `build-info` (genera `META-INF/build-info.properties`, versión `1.0.0`) y el empaquetado ejecutable `target/risklens-1.0.0.jar`.
  - `jacoco-maven-plugin` 0.8.16: agente, informe y comprobación en `verify` (mínimo 0,85 en `LINE` y `BRANCH` a nivel de bundle).
  - `maven-checkstyle-plugin` 3.6.0 con Checkstyle 13.11.0, ejecutado en `verify`, con fuentes de prueba incluidas y longitud máxima de línea de 120.
- Las versiones de Jackson, H2, JUnit 5, AssertJ y Spring Test las gestiona el BOM de Spring Boot 3.5.16 (Jackson 2.x, JUnit Jupiter 5.x, AssertJ 3.x).

## 6. Pruebas

| Clase de prueba | Pruebas | Enfoque |
|---|---:|---|
| `config.RiskPropertiesValidationTest` | 5 | Valida propiedades con un `Validator` de Bean Validation: valores por defecto, `rulesVersion`, rangos de umbrales y puntos, orden de umbrales y ventanas positivas. |
| `service.RiskRuleEngineTest` | 10 | Reglas puras: `ALLOW` sin hits, cada regla en su umbral inclusivo y justo por debajo, orden fijo con tope 100, configuración personalizada (puntos, umbrales, ventanas) y fronteras de decisión 30/70. |
| `service.IdempotencyKeysTest` | 16 | Clave ausente, claves válidas (incluida longitud 80), claves inválidas (vacía, espacios, guion inicial, salto de línea, no ASCII, `/`, longitud 81) con estado y código. |
| `service.PayloadHasherTest` | 2 | Hash SHA-256 estable de 64 hex contra un valor conocido y cambio de hash al modificar cualquier campo. |
| `EvaluationApiIntegrationTest` | 16 | `@SpringBootTest` + MockMvc: creación y consulta, 404, `REVIEW` con hits ordenados y regla de cliente nuevo solo una vez, `DECLINE` y `PRIOR_DECLINE_24H`, velocidad en la cuarta evaluación, replay y no duplicación de filas, conflicto, claves distintas, claves inválidas, validación ordenada, campos ausentes, cuerpo desconocido/mal formado/tipo incorrecto, 415, 405, 404 de ruta y forma del sobre. |
| `EvaluationQueryIntegrationTest` | 6 | Listado con orden y filtros, lista vacía, parámetros inválidos, `/health` con contadores, fronteras exactas de ventana a 24 h y 24 h + 1 s para velocidad y rechazo previo, y cliente recurrente tras expirar las ventanas. |
| `RiskLensDemoTest` | 4 | Ejecuta `runDemo()` dos veces y compara la salida completa verificada; comprueba el mensaje raíz de `reportDemoFailure` con causa anidada, mensaje en blanco y mensaje nulo. |

Infraestructura de pruebas:

- `support.MutableClock` y `support.TestClockConfig` (`@TestConfiguration` con `@Primary`) permiten fijar y avanzar el reloj.
- `support.ApiIntegrationTestSupport` centraliza `MockMvc`, `ObjectMapper`, `JdbcClient`, el reloj y la limpieza de tablas (`DELETE FROM evaluation_rule_hits`, `DELETE FROM evaluations`) antes de cada prueba.
- `src/test/resources/application-test.yml` usa H2 en memoria con `DB_CLOSE_DELAY=-1`, banner desactivado y log `WARN`; `logback-test.xml` mantiene la salida de consola limpia.
- Las pruebas de integración comparten contexto Spring (mismas anotaciones) para ser rápidas.
- Resultado local: 59 pruebas superadas; cobertura 457/479 líneas (95,41 %) y 93/108 ramas (86,11 %). Clases con cobertura parcial: `RiskLensApplication` (16/23 líneas), `EvaluationService` (66/72), `ApiExceptionHandler` (18/21), `RiskProperties` (13/14), `HealthService` (17/17 líneas, 4/6 ramas), `ClockConfig` (4/4, 3/4), `EvaluationRepository` (98/98, 13/14), `PayloadHasher` (10/12), `ApiException` (11/12) y `DemoRunner` (50/52).

## 7. Scripts e integración continua

- `build.sh`: `mvn -q -DskipTests package` → `target/risklens-1.0.0.jar`.
- `check.sh`: `mvn -q verify` (pruebas, JaCoCo, Checkstyle).
- `run.sh`: ejecuta la demo con el JAR (lo construye si falta).
- `Makefile`: `build`, `check`, `run`, `serve` (`java -jar target/risklens-1.0.0.jar`) y `clean`.
- `.github/workflows/risklens-ci.yml`: `ubuntu-latest`, `actions/checkout@v4`, `actions/setup-java@v4` (Temurin 21, caché Maven), `bash ./build.sh` y `bash ./check.sh` en `RISKLENS`, con filtros de ruta `RISKLENS/**` y el propio workflow. No se ha ejecutado en GitHub desde este entorno; la verificación local fue en Windows.

## 8. Limitaciones de diseño

- H2 embebido en fichero para un único proceso; sin migraciones versionadas (el esquema es idempotente pero no evolutivo).
- Sin autenticación, TLS, cuotas ni rate limiting.
- `/health` no comprueba dependencias externas (no las hay) ni la conectividad de la base más allá de la consulta de contadores.
- La versión de reglas es manual; no se deriva de la configuración.
- El listado no tiene paginación por cursor.
- La demo no pasa por la capa HTTP: los códigos y validaciones HTTP se cubren en las pruebas de integración con MockMvc y en la prueba manual con `curl` sobre el servidor real.
