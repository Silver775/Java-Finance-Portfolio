# Changelog — RISKLENS

## 1.0.0 — versión inicial

- Servicio REST Spring Boot 3.5.16 sobre Java 21 con API de evaluaciones de riesgo y endpoint `/health`.
- Motor de reglas puro y ordenado con cinco reglas: `HIGH_AMOUNT` (+30), `CROSS_BORDER` (+20), `NEW_CUSTOMER_HIGH_AMOUNT` (+25), `VELOCITY_24H` (+20) y `PRIOR_DECLINE_24H` (+15).
- Puntuación con tope en 100 y decisiones `ALLOW` (< 30), `REVIEW` (>= 30) y `DECLINE` (>= 70), con umbrales, puntos y ventanas configurables y validados al arrancar.
- Historial por cliente calculado antes de insertar: total histórico de evaluaciones previas, evaluaciones previas dentro de la ventana de velocidad y rechazos previos dentro de la ventana de rechazo, con frontera inclusiva.
- `POST /evaluations` con validación Bean Validation, rechazo de propiedades desconocidas, `201` con cabecera `Location` y respuesta con `score`, `decision`, `rulesVersion`, `createdAt`, `ruleHits` ordenados y `replayed`.
- Idempotencia opcional con `Idempotency-Key` (1–80 caracteres `[A-Za-z0-9][A-Za-z0-9_.:-]*`): `200` con `replayed: true` para misma clave y mismo pago, `409 IDEMPOTENCY_KEY_REUSED` para misma clave y pago distinto, y hash SHA-256 del pago en forma canónica.
- `GET /evaluations/{id}` con `404 EVALUATION_NOT_FOUND`.
- `GET /evaluations` con filtros `decision` y `customerId`, `limit` 1–200 (por defecto 50), orden por `createdAt` descendente y secuencia descendente y respuesta `{"items":[...],"count":n}`.
- `GET /health` con estado, versión de build (`1.0.0`), versión de reglas y contadores `ALLOW`, `REVIEW`, `DECLINE` y `total`.
- Sobre de error uniforme `{"error":{"code","message"}}` con manejadores para validación, cuerpo ilegible, parámetros inválidos, método no permitido, contenido no soportado, ruta desconocida y error interno.
- Persistencia H2 con `schema.sql`: tablas `evaluations` y `evaluation_rule_hits`, `CHECK` de decisión, claves únicas de identificador y clave de idempotencia, índices por cliente/fecha y por fecha/secuencia, y clave foránea con borrado en cascada.
- Generación de identificadores `evl_<24 hex>` con `SecureRandom` en ejecución normal y secuencial en el perfil `demo`.
- Perfil `demo` determinista: sin servidor web, H2 en memoria, reloj fijo `2026-01-15T10:00:00Z`, IDs secuenciales y recorrido de 10 pasos con replay, conflicto, `REVIEW`, `DECLINE` y resumen de salud; código de salida `12` con `error: <causa>` en `stderr` ante fallo.
- Datos ficticios de ejemplo en `data/sample_payments.json`.
- Scripts `build.sh`, `check.sh`, `run.sh`, `Makefile` y `output/.gitkeep`.
- Pruebas JUnit 5, AssertJ, Spring Boot Test y MockMvc (59 pruebas) con reloj mutable para fronteras de ventana, cobertura JaCoCo mínima del 85 % en líneas y ramas y Checkstyle sobre fuentes principales y de prueba.
- Documentación en español e inglés, guía funcional, notas de arquitectura y catálogo de casos de prueba.
- Workflow de integración continua para Temurin 21 en Ubuntu.
