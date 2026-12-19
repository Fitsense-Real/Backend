# 03 · Pruebas y regresión

Fecha: 17/12/2026. Todo con Testcontainers `postgres:16-alpine` y Maven sin conexión. Sin llamadas a proveedores.

## 1. Pruebas nuevas

`AceptacionCalidadSesionIATest` (dominio, 14 pruebas):

- 2 ejercicios y 4 series (el caso QINS): rechazado con V28. El motivo pide añadir un ejercicio del enfoque y prohíbe subir series, repeticiones o descansos.
- **2 ejercicios con 5 series cada uno siguen rechazados**: no se pasa inflando series.
- La movilidad no cuenta como trabajo.
- 3 ejercicios y 6 series: aceptado. 3 ejercicios y 5 series: rechazado.
- Varias sesiones: un motivo por cada sesión `INSUFICIENTE`, exactamente las que clasifica `CalidadDosis.evaluar`.
- Política histórica (con piso de V20): no aplica. `REV2.pisoV20()` sigue siendo `false`.
- Órdenes de reducción (tipo de ajuste, volumen objetivo, minutos forzados, días forzados, adaptación localizada): no aplica.
- Borrador mal formado: no aplica (decide el validador).
- Disponibilidad: con 2 ejercicios de trabajo elegibles para el enfoque, la sesión queda exenta. Con 2 + 1 de cardio no: el cardio cuenta en cualquier enfoque. La disponibilidad se mide por enfoque.
- Modo: ausente, vacío o mal escrito equivale a `OFF`.

`PlanGenerationPipelineCalidadSesionIATest` (pipeline, 11 pruebas):

- `ENFORCE`: rechaza, el reintento lleva el motivo `V28:` en `AiRetryFeedback` y la propuesta corregida se publica como IA (2 intentos). El cortacircuitos no cuenta el rechazo.
- `ENFORCE` sin corrección: 3 intentos y publica el motor de reglas.
- `ENFORCE`: los motivos del validador y los de V28 van juntos en un solo rechazo. El validador se sigue llamando en cada intento.
- `ENFORCE`: una propuesta completa se acepta a la primera. Con una orden de reducción, también se acepta la sesión corta. Con disponibilidad insuficiente, se acepta y se registra `exentas … DISPONIBILIDAD`.
- `OBSERVE`: no rechaza; WARN `CALIDAD_SESION_IA … modo=OBSERVE insuficientes=1`.
- `OFF`: el mismo comportamiento que antes, sin ninguna línea `CALIDAD_SESION_IA`. Los constructores de prueba anteriores quedan en `OFF`.
- El plan del motor de reglas no pasa por V28.

Las pruebas existentes no se modificaron ni se debilitaron.

## 2. Regresión completa (`sh ./mvnw -o -B -ntp verify -Pintegration`)

Rama `calidad/aceptacion-ia-calidad-dosis` (`7c2e52e5`):

| Fase | Pruebas | Fallos | Errores | Omitidas |
|---|---|---|---|---|
| Unitarias (surefire) | 1731 | 0 | 0 | 1 |
| Integración (failsafe) | 1018 | 0 | 0 | 72 |

**BUILD SUCCESS**, 45:10 min. Las 72 omitidas son los laboratorios opt-in de siempre: rejillas, barridos, Replicate real y Neon. Las unitarias incluyen las 25 nuevas.

## 3. Integración local con #119 (PR-1.8, M1/M3)

Integración **no publicada** de esta rama con `privacidad/m1-m3-contexto-ia-sin-texto-libre` (`0ca8e1d2`): fusión sin conflictos (`3973c5d9`).

| Ejecución | Resultado |
|---|---|
| `sh ./mvnw -o -B -ntp test` | 1740 pruebas, 0 fallos, 0 errores, 1 omitida. BUILD SUCCESS |
| `ConfiguracionEvaluadaIT`, `LogsSinDatosSensiblesIT`, `ProteccionPlanesPublicadosIT` (las que toca #119) | 21 pruebas, 0 fallos. BUILD SUCCESS |

Además, en la reproducción (documento 02), los 17 prompts del brazo PR-1.8 (10 reintentos con V28) no contienen `goal_text` ni `health_notes`.

## 4. Arnés de evaluación

El único cambio en `EvaluacionK20IT` es que el host de la API de Replicate de sus consultas (cuenta, estado, métricas y cancelación) se lee de `-Dfitsense.evaluacion.k20.api-replicate`. **Por omisión es `https://api.replicate.com`, el de siempre.** Además, `00_configuracion.txt` registra el host usado y el modo de V28. No cambia ninguna comprobación ni ninguna compuerta de gasto.
