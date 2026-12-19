# 07 — Plan de migración (propuesta; nada de esto se ha ejecutado)

**Principio:** el cambio de modelo es **de configuración**. Cada paso que gasta dinero o toca un entorno necesita autorización expresa. Producción no se toca sin una orden específica.

## Paso 0 — Prerrequisitos (sin coste)

1. Verificar en replicate.com la ficha y el precio de `openai/gpt-5.6-luna` y guardarlos con fecha en `evidencia/`.
2. Confirmar con quien gestiona Replicate que la cuenta no tiene restricciones para modelos de OpenAI: el 403 de gpt-5-mini venía de la retirada, no de la cuenta.
3. Revisar o cancelar la predicción del 14/12/2026 que sigue en `processing`.

## Paso 1 — Etapa 0 de la evaluación (autorización: ≤ USD 1 por cota) — HECHO el 17/12/2026, satisfactorio ([08](08_ETAPA0_RESULTADOS.md))

`ETAPA=0` en [`evidencia/correr_EVAL_PAREADA.sh`](evidencia/correr_EVAL_PAREADA.sh). Criterios en [04](04_EVALUACION_PAREADA.md). Si falla, se detiene y se informa.

## Paso 2 — Etapa 1: evaluación pareada (autorización: ≤ USD 16 por cota) — HECHO el 17/12/2026 ([09](09_ETAPA1_RESULTADOS.md))

Resultado: criterios duros OK, B no inferior, INCOMPLETA en 2 de 40 celdas sin efecto en los veredictos. Habilita los pasos 3 y 4 cuando se autoricen. **Antes del paso 5 y de activar la IA con participantes:** cerrar la brecha QINS (validador mínimo por sesión, recomendado, o refuerzo del prompt) con su propia PR y una corrida confirmatoria autorizada.

Informe con la misma estructura que `migracion_gpt5_mini/04_PERFILES_Y_COMPARACION.md`, decisión según la tabla de [04](04_EVALUACION_PAREADA.md) §4, y evidencia comprimida en `evidencia/corridas/`.

## Paso 3 — PR de configuración por defecto (tras una evaluación favorable)

Un PR pequeño a `generation`, independiente de #119:

| Archivo | Cambio |
|---|---|
| `application.properties` | Por defecto `fitsense.ai.base-url=…/openai/gpt-5.6-luna/predictions`, `fitsense.ai.model=gpt-5.6-luna`, `fitsense.ai.cost.input-usd-per-million=1.00`, `output…=6.00` (tarifas verificadas) |
| `ReplicateProperties` | `URL_GPT5_MINI` → constante del modelo nuevo; comentarios |
| `ConfiguracionEvaluadaTest` | Actualizar el valor fijado (hoy `gpt-5-mini`): es la prueba que obliga a que el cambio sea deliberado |
| Pruebas con *stubs* que nombran gpt-5-mini (`ReplicateGpt5MiniDirectoTest`, `Gpt5MiniConO20IT`, `ReplicateFalso`…) | Solo si comprueban la URL por defecto; no se relaja ninguna aserción |
| Documentación | `migracion_gpt5_mini/` se conserva tal cual (histórico). Resultados en `modelo_sustituto/08_ETAPA0_RESULTADOS.md` y `09_ETAPA1_RESULTADOS.md` |

Sin cambios en el formato de petición, el validador, el oráculo, el prompt ni las reglas de negocio. Regresión completa `verify -Pintegration` antes de pedir la revisión.

### Estado del paso 3 (19/12/2026)

Implementado en la rama `ia/modelo-por-defecto-gpt56-luna`, sin llamadas a Replicate:

- `application.properties`: `base-url` …/openai/gpt-5.6-luna/predictions, `model=gpt-5.6-luna`, tarifa 1,00 / 6,00. Formato `direct`, `reasoning_effort=medium`, `verbosity=low` y 16 000 tokens sin cambios: son los evaluados.
- `ReplicateProperties.URL_GPT56_LUNA` es la URL por omisión. `URL_GPT5_MINI` se conserva como histórico configurable.
- `ConfiguracionEvaluadaTest` fija ahora el modelo, la URL, el formato, los parámetros y la tarifa. `ReplicateGpt5MiniDirectoTest.configuracion` comprueba la URL por omisión y que el endpoint histórico sigue funcionando por variable.
- No se tocan las pruebas que fijan gpt-5-mini de forma explícita (*stubs*, arneses de evaluación y `A01AdaptacionRealIT`, que solo se activa a propósito): describen corridas históricas.
- **V28 sigue en `OFF` por omisión.** En staging se activa `OBSERVE` por variable (`FITSENSE_AI_SESSION_QUALITY=OBSERVE`); ver `docs/FitSense/cierre_tecnico_integral/`.

## Paso 4 — Staging (autorización: cambio de variables en Render)

1. Fijar `FITSENSE_AI_BASE_URL` y `FITSENSE_AI_MODEL` en staging, aunque el valor por defecto ya sea el nuevo: así queda explícito.
2. Generar 1–2 planes con usuarios sintéticos (`@pruebas.invalid`) y comprobar `generation_source=AI` y `model_name=gpt-5.6-luna` con la consulta de [06](06_FALLBACK_Y_SUPERVISION.md) §3.
3. Observar 48 h el coste en el panel de Replicate.

## Paso 5 — Producción (solo con orden expresa)

- No se fusiona a `main` ni se despliega en esta fase.
- Si producción mantiene `FITSENSE_AI_ENABLED=false`, la migración no tiene efecto allí hasta que se decida activar la IA, con D6/D7 resueltos.

## Reversión

- **Inmediata, sin despliegue:** `FITSENSE_AI_ENABLED=false` → todos los planes salen del motor de reglas (comportamiento probado).
- **De modelo:** volver a poner la URL anterior por variable (p. ej., terra) mientras se evalúa otro modelo.
- Los planes ya generados no cambian: `model_name` queda guardado por plan.

## Prevención de un nuevo incidente

- Implementar la sonda de disponibilidad y la alerta de rechazo definitivo de [06](06_FALLBACK_Y_SUPERVISION.md) §4 antes de la validación con participantes.
- Suscribirse a los avisos de retirada de OpenAI y revisar mensualmente la ficha del modelo en Replicate.
- Mantener esta auditoría como procedimiento: el modelo es una variable y cada cambio pasa por una evaluación pareada con la misma cohorte, el mismo oráculo y los mismos validadores.

## Relación con la PR #119

La PR #119 (M1/M3) **sigue independiente**: minimiza datos con cualquier modelo. Su fusión espera a la etapa 1, que mide su efecto sobre la calidad con el modelo sustituto. Si el comité decide fusionarla antes por razones de privacidad, la etapa 1 sigue siendo válida para la línea base PR-1.7, que es reproducible desde `7de50769`.
