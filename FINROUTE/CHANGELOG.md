# Changelog — FINROUTE

## 1.0.0 — versión inicial

- Aplicación CLI en Java 21 con picocli, empaquetada como JAR sombreado ejecutable (`target/finroute-1.0.0.jar`).
- Carga estricta del CSV de rieles (`data/rails.csv`): cabecera exacta, 12 columnas, identificadores únicos, tarifas, límites, capacidad, liquidación y estado `active`; cualquier fila inválida aborta con línea y motivo.
- Carga del CSV de instrucciones (`data/instructions.csv`): cabecera exacta y rechazo por fila con motivos estables (`INVALID_COLUMNS`, `INVALID_INSTRUCTION_ID`, `INVALID_CLIENT_ID`, `INVALID_CURRENCY`, `INVALID_AMOUNT`, `INVALID_PRIORITY`, `DUPLICATE_INSTRUCTION_ID`).
- Numeración de líneas con la cabecera como línea 1, ignorando líneas vacías.
- Cálculo de comisiones en unidades menores enteras con redondeo *half-up* y límites mínimo y máximo por riel.
- Motor de enrutamiento determinista: orden por prioridad e identificador, elegibilidad por estado, divisa, importe y capacidad restante, selección por menor comisión con desempate por liquidación e identificador de riel, y rechazo `NO_ELIGIBLE_RAIL`.
- Consumo de capacidad diaria por riel y cálculo de capacidad restante (`unlimited` cuando la capacidad es `0`).
- Informe de texto de columnas fijas con secciones de enrutadas, rechazadas, uso por riel, totales por divisa y resumen.
- Informe JSON con sangría de dos espacios y claves estables (`routes`, `rejects`, `railUsage`, `summary`).
- Opciones `--rails`, `--instructions`, `--format text|json`, `--output FILE`, `--fail-on rejects|never`, `--help` y `--version`.
- Códigos de salida `0` correcto, `2` error de uso, `4` rechazos con la política por defecto y `12` error fatal con mensaje `error: ...` en `stderr`.
- Datos ficticios de ejemplo: 7 rieles (uno inactivo) y 17 instrucciones con 10 enrutadas y 7 rechazadas.
- Scripts `build.sh`, `check.sh`, `run.sh`, `Makefile` y `output/.gitkeep`.
- Pruebas JUnit 5 y AssertJ (66 pruebas) con cobertura JaCoCo mínima del 85 % en líneas y ramas y Checkstyle sobre fuentes principales y de prueba.
- Documentación en español e inglés, guía funcional, notas de arquitectura y catálogo de casos de prueba.
- Workflow de integración continua para Temurin 21 en Ubuntu.
