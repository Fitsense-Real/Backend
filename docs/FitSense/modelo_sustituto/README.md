# Selección de un modelo sustituto de `gpt-5-mini` — auditoría independiente (17/12/2026)

**Origen:** retirada de `openai/gpt-5-mini` en Replicate, registrada como **incidente de disponibilidad del proveedor** ([01](01_INCIDENTE_RETIRADA_GPT5_MINI.md)). La reevaluación prevista de la PR #119 queda cerrada como **NO EJECUTABLE por retirada del modelo**. No es una evaluación aprobada.

**Alcance y límites respetados:** solo documentación. No se cambiaron variables de staging ni de producción, ni el modelo por defecto, ni el código. **No se hizo ninguna llamada de pago** (solo `GET` gratuitos a la API de modelos de Replicate y sondas rechazadas antes de crear predicción; gasto USD 0). No se fusiona nada a `main`. PR independiente de la #119, que sigue siendo un cambio aparte de minimización de datos.

## Recomendación

**Sustituto principal: `openai/gpt-5.6-luna` en Replicate**, formato `direct`, `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000`, **sujeto a superar la evaluación pareada** ([04](04_EVALUACION_PAREADA.md)).

Razones:

1. **Conserva la arquitectura entera.** Su esquema de entrada es idéntico al formato `direct` actual (`system_prompt`, `prompt`, `reasoning_effort`, `verbosity`, `max_completion_tokens`). Se cambia por configuración: `FITSENSE_AI_BASE_URL`, `FITSENSE_AI_MODEL` y las tarifas. El diario de predicciones, la reanudación, el cortacircuitos, el validador y el oráculo no cambian.
2. **Mismo régimen de razonamiento:** admite `medium`, como la serie medida con gpt-5-mini.
3. **Familia actual (5.6), la más reciente en Replicate:** menor riesgo de una nueva retirada a corto plazo que 5.1, 5.2 o 5.4.
4. **D7 sin cambios:** mismo intermediario (Replicate) y mismo fabricante (OpenAI) que hoy. No añade destinatarios.
5. **Coste asumible:** unas 3,4 veces gpt-5-mini por llamada. La pareada cuesta unos USD 4,6–8,7 reales (tope del arnés 16); una validación con 30 participantes durante 12 semanas, unos USD 53–81 ([05](05_PRESUPUESTO.md)).

**Segunda opción:** `openai/gpt-5.6-terra` en Replicate (misma arquitectura, unas 10 veces luna), solo si luna no supera los criterios duros.

**Alternativa documentada, no recomendada ahora:** OpenAI API directa con luna. Es unas 5 veces más barata que luna en Replicate, pero **exige un cliente nuevo** y rediseñar el diario y la reanudación, una clave y un DPA nuevos, y cambiar la lista de destinatarios de D7, lo que con D6 sin resolver puede bloquear el reconsentimiento ([03](03_ALTERNATIVA_OPENAI_DIRECTA_Y_D7.md)).

**Descartados:** gpt-4.1-mini (sin control de razonamiento, salida de 4096 por defecto); Gemini, Claude, DeepSeek, Qwen y gpt-oss (otro esquema y, en Gemini y Claude, otro encargado final) ([02](02_INVENTARIO_Y_COMPARACION.md)).

## Etapa 0 (17/12/2026): SATISFACTORIA

Una predicción con O02 y PR-1.8 ([08](08_ETAPA0_RESULTADOS.md)): la cuenta puede ejecutar luna (versión `243bda86…`), *request* y *response* compatibles sin cambios, JSON válido al primer intento, plan publicado **desde la IA** (`generation_source=AI`, `model_name=gpt-5.6-luna`), oráculo 6/6 sin fallos, 20,2 s. **Ni `goal_text`, ni `health_notes`, ni otros textos libres** en el `input` real que recibió Replicate. No informa tokens: cota cargada USD 0,1226; coste real estimado ≈ 0,03–0,05.

## Hallazgo operativo relevante

Con la IA activa y el modelo retirado, **todos los planes salen del motor de reglas sin que ningún indicador lo muestre**: el respaldo cuenta como `COMPLETED` y el cortacircuitos solo alerta si está abierto en el instante del muestreo. Se proponen un indicador de origen IA/reglas, la alerta `IA_RESPALDO_SOSTENIDO`, una alerta inmediata ante 403/404/422 y una sonda diaria gratuita de disponibilidad del modelo ([06](06_FALLBACK_Y_SUPERVISION.md)). Hay una consulta SQL de solo lectura para comprobar staging hoy mismo.

## Documentos

| # | Documento | Punto de la orden |
|---|---|---|
| 01 | [Incidente: retirada de gpt-5-mini](01_INCIDENTE_RETIRADA_GPT5_MINI.md) | Registro del incidente y cierre NO EJECUTABLE |
| 02 | [Inventario y comparación](02_INVENTARIO_Y_COMPARACION.md) | 1, 2, 3 |
| 03 | [OpenAI API directa y D7](03_ALTERNATIVA_OPENAI_DIRECTA_Y_D7.md) | 4 |
| 04 | [Evaluación pareada PR-1.7 vs PR-1.8](04_EVALUACION_PAREADA.md) | 5 |
| 05 | [Presupuesto](05_PRESUPUESTO.md) | 6 |
| 06 | [Respaldo en staging y supervisión](06_FALLBACK_Y_SUPERVISION.md) | 7 |
| 07 | [Plan de migración](07_PLAN_DE_MIGRACION.md) | Plan de migración y reversión |
| 08 | [Etapa 0: resultados](08_ETAPA0_RESULTADOS.md) | Humo autorizado el 17/12/2026 |
| — | [`evidencia/`](evidencia/) | Sondas, esquemas, script de evaluación (no ejecutado) y cálculo de presupuesto |

## Decisiones que quedan para el equipo

1. ~~Etapa 0~~ (hecha, satisfactoria). Autorizar por separado la etapa 1 (≤ USD 16 por cota del arnés; gasto real esperado ≈ 4,6–8,7).
2. Verificar en las páginas oficiales los precios y el ciclo de vida marcados "por verificar".
3. Decidir si se implementa la supervisión de [06](06_FALLBACK_Y_SUPERVISION.md) §4 antes de la validación con participantes (recomendado).
4. Confirmar el valor real de `FITSENSE_AI_ENABLED` en staging y producción.
