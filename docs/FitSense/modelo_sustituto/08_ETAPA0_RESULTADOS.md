# 08 — Etapa 0 (humo) con `openai/gpt-5.6-luna`: resultados

**Autorización:** orden del 17/12/2026, "exclusivamente la etapa 0 … presupuesto máximo de USD 1". Perfil sintético representativo, PR-1.8, razonamiento medio y parámetros de generación previstos para producción.
**Resultado: SATISFACTORIA.** Todos los puntos de verificación se cumplen (tabla del §2).
**Gasto:** 1 predicción. Coste cargado por cota: **USD 0,1226** (tope del arnés: USD 1,00). El coste real es menor y solo se ve en el panel de facturación de Replicate (§3).
**No se hizo:** ni la evaluación pareada, ni cambios en Railway o Render, ni fusiones.

## 1. Configuración ejecutada

| Elemento | Valor |
|---|---|
| Código | PR-1.8 = cabeza de la PR #119, `0ca8e1d26aee2aa0007e67a6556d70d309177d69` (árbol limpio) |
| Modelo | `openai/gpt-5.6-luna` en Replicate, formato `direct`. Versión `243bda861594aa4e66b6c63b1358456a94cb4b6abeeff108cb7484e9352c48d0` (10/11/2026), igual antes y después de la ejecución |
| Parámetros | `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000`: los valores por defecto de `application.properties`, sin tocar. Política PLAN-REV-2.0, adaptación v2.1 |
| Selección del modelo | Variables de entorno **solo del proceso Maven** (`FITSENSE_AI_BASE_URL`, `FITSENSE_AI_MODEL`, tarifas 1,00 / 6,00). Ninguna variable de staging ni de producción cambiada |
| Perfil | **O02** de la cohorte O, fuera de los 10 de la pareada. Representativo del público de Kora: principiante, en casa sin material, 2 días de 30 min, objetivo perder peso, mujer de 35 años, `America/Lima`. Integral de 4 semanas |
| Marcadores de privacidad | Copia del perfil con `notas_salud = "CANARIO-NOTAS-SALUD-ZX41 sin antecedentes relevantes"` ([`evidencia/etapa0/O02_canario.csv`](evidencia/etapa0/O02_canario.csv), SHA-256 `bfcaea10…bead7`). El arnés pone `goal_text = "Evaluacion K20 O02"`, nombre "Sintetico" y correo `k20-…@pruebas.invalid` |
| Presupuesto | `max-usd=1.00`, `coste-por-llamada=0.25`, `max-llamadas=4`, `sin-metricas=COTA_POR_TOPE` |
| Ensayo previo gratuito | Modo SIMULADA con el mismo CSV: BUILD SUCCESS, 0 llamadas |

## 2. Verificaciones pedidas

| Verificación | Resultado | Evidencia |
|---|---|---|
| **Disponibilidad efectiva** | ✅ `POST` aceptado, predicción `succeeded`. La cuenta **sí puede ejecutar** luna (gpt-5-mini daba 403) | `prediccion_1j3d9jwyj1rzw0d2g7nrsbh8c0.json` |
| **Modelo y versión** | ✅ `model=openai/gpt-5.6-luna`. La predicción muestra `version: hidden` (modelo oficial), así que la versión se fija con `latest_version` antes y después: `243bda86…`, sin cambios. El backend registra `modelo=gpt-5.6-luna formato=direct` y el plan guarda `model_name=gpt-5.6-luna` | `version_modelo_antes_despues.txt`, `consumo_replicate.log`, `generacion_ia.csv` |
| **Compatibilidad del *request*** | ✅ El `input` que guarda Replicate tiene exactamente `system_prompt`, `prompt`, `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000`. Sin 422 | `input` de la predicción (leído a los 16 s de terminar, antes de que Replicate lo purgue) |
| **Compatibilidad de la *response*** | ✅ `output` llegó como **una cadena** (gpt-5-mini devolvía un *array* de fragmentos). El cliente actual lo admitió sin cambios | Predicción y traza `RESPUESTA` |
| **JSON válido** | ✅ JSON parseable de primeras, `schema_version: GEN-IN-1.14`, 2 sesiones de 4 ejercicios | Salida de la predicción |
| **Validadores** | ✅ `PlanDraftValidator` y el *pipeline*: **válido al primer intento** (`generacion_validaciones=1`, `generacion_rechazos=0`, `rechazada_por_el_backend=NO`). Plan **publicado** | `resultados_20.csv`, `generacion_ia.csv` |
| **Oráculo v1.4** | ✅ 6/6 aplicables APROBADO, 0 FALLO. A2 (personalización y restricciones) y A10 (seguridad e integridad, con R-2) APROBADO. A1 "REQUIERE REVISION" solo por la marca de catálogo E4/E7 de los ejercicios 853/1093. **Es el mismo estado que tuvo O02 con gpt-5-mini en GRA-R1 y GRA-R2**: no es un defecto del modelo | `oraculo/resumen.md`, `entregables/MATRIZ_10_ASPECTOS.csv` (histórico) |
| **El plan procede de la IA, no del respaldo** | ✅ `generation_source=AI`, `generation_attempts=1`, `model_name=gpt-5.6-luna`. Oráculo: "PROPUESTA DE LA IA VALIDA (Replicate)". Sin `IA_NO_INVOCADA` ni respaldo | `generacion_ia.csv`, `detalle.json` |
| **Latencia** | ✅ `predict_time` **20,2 s**; `POST` síncrono total 20,5 s, sin *polling*. La misma generación de O02 con gpt-5-mini en G5M: 54,6 s. Muy por debajo del *timeout* de 150 s | `tiempos_replicate.log`, predicción |
| **Tokens disponibles** | ⚠️ **No.** Replicate solo informa `predict_time` y `total_time`, como con gpt-5-mini. El coste no se puede medir por API: se acota por tope | `metrics` de la predicción |
| **Coste** | Cota cargada USD 0,1226 = (26 298 caracteres de entrada + 256) × 1 USD/M + 16 000 × 6 USD/M. Estimación real en el §3 | `predicciones_metricas.csv` |
| **Sin `goal_text`, `health_notes` ni otros textos libres** | ✅ En el `input` **real** recibido por Replicate: 0 apariciones de `CANARIO`, `ZX41`, `Evaluacion K20`, `goal_text`, `health_notes`, `notas_salud`, `antecedentes`, `Sintetico`, `@pruebas.invalid` y `k20-`. El prompt guardado por el arnés es **idéntico byte a byte** al enviado, y `AiInputAllowlist` no se disparó | Predicción y `prompts/O02_generacion_i1.txt` |
| **Una sola predicción** | ✅ El listado de la cuenta muestra solo `1j3d9jwyj1rzw0d2g7nrsbh8c0` creada hoy. No hubo reintentos | `predicciones_cuenta_despues.txt` |

Las semanas 2 a 4 de O02 no pidieron adaptación por IA (CONSERVED / NO_CHANGE, decidido por el oráculo y el backend), como en la serie histórica. **La adaptación con luna sigue sin probarse**: la cubre la evaluación pareada (O04, O05, O06, O14, O19 y O20 sí la usan).

## 3. Coste real estimado de esta predicción

- **Entrada:** 26 298 caracteres ≈ 7 600 tokens (a 3,44 caracteres por token, la relación medida en GRA) → ≈ USD 0,008.
- **Salida visible:** 2 816 caracteres ≈ 820 tokens. Los tokens de razonamiento (medio) no se informan; con 2 000–6 000 de razonamiento → ≈ USD 0,017–0,041.
- **Total estimado: ≈ USD 0,03–0,05.** Cota cargada: 0,1226. Para conocer el importe exacto hay que consultar el panel de facturación de Replicate (lo hace una persona con acceso).

## 4. Limitaciones

- Es **una** predicción de **un** perfil: confirma la viabilidad técnica, no la calidad. La calidad la mide la etapa 1.
- La predicción del 14/12 de gpt-5-mini sigue en `processing` en la cuenta (sin cambios, no se tocó).
- Esta etapa usó PR-1.8 por orden expresa. El plan original de [04](04_EVALUACION_PAREADA.md) preveía el brazo A; no afecta a la validez de la etapa 0.

## 5. Siguiente paso (requiere autorización separada)

Etapa 1: evaluación pareada. Presupuesto actualizado en [05](05_PRESUPUESTO.md) §2: **tope del arnés USD 16**, gasto real esperado **≈ USD 5–9**.
