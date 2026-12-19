# Selección de un modelo sustituto de `gpt-5-mini` — auditoría independiente (17/12/2026)

**Origen:** retirada de `openai/gpt-5-mini` en Replicate, registrada como **incidente de disponibilidad del proveedor** ([01](01_INCIDENTE_RETIRADA_GPT5_MINI.md)). La reevaluación prevista de la PR #119 queda cerrada como **NO EJECUTABLE por retirada del modelo**. No es una evaluación aprobada.

**Alcance y límites respetados:** solo documentación. No se cambiaron variables de staging ni de producción, ni el modelo por defecto, ni el código. La auditoría inicial no hizo llamadas de pago. Después, con autorización expresa, se ejecutaron la etapa 0 (1 predicción, tope USD 1) y la etapa 1 (81 predicciones, cota USD 13,75 de un tope de 16), ambas con datos sintéticos en una base desechable. No se fusiona nada a `main`. PR independiente de la #119, que sigue siendo un cambio aparte de minimización de datos.

## Recomendación definitiva (tras la etapa 1)

**Sustituto: `openai/gpt-5.6-luna` en Replicate, versión fijada `243bda86…`**, formato `direct`, `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000`.

- **Apto para migrar staging.** Cumple los cinco criterios duros y PR-1.8 es no inferior a PR-1.7 ([09](09_ETAPA1_RESULTADOS.md)).
- **No activar la IA con participantes hasta cerrar la brecha QINS** (§ Etapa 1). Recomendado: un validador de contenido mínimo por sesión en el backend, con PR propia y corrida confirmatoria; es una decisión del equipo.

Razones de la elección (de la auditoría inicial, confirmadas por las etapas 0 y 1):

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

## Etapa 1 (17/12/2026): criterios duros OK, B no inferior; INCOMPLETA en 2 de 40 celdas

PR-1.7 frente a PR-1.8, 10 perfiles de la cohorte O, 2 repeticiones ABBA, misma versión del modelo y oráculo v1.4 sin cambios ([09](09_ETAPA1_RESULTADOS.md)).

- **Criterios duros:** A2, A5 y A10 al 100 % en ambos brazos. 0 `goal_text` y 0 `health_notes` en las 42 peticiones reales de PR-1.8, frente a 39 con `health_notes` en PR-1.7, el control. Llamada más lenta: 40,1 s.
- **No inferioridad:** oráculo 96,7 % (B) frente a 96,3 % (A). Válidas al primer intento: 65 % frente a 67 %. Plan desde la IA: 20/20 frente a 18/18.
- **Regresión frente a gpt-5-mini:** 10 de 38 celdas con una sesión delgada en la semana 1 (QINS: 2 ejercicios, 4–6 series), que los validadores aceptan. gpt-5-mini tenía 0. Oráculo 96,5 % frente a 99,3 %.
- **Causa de QINS auditada ([10](10_AUDITORIA_QINS.md)):** no hay error de cálculo. El backend clasifica esas sesiones como `INSUFICIENTE` (`CalidadDosis`), coincidiendo con el oráculo en 197/197 sesiones, pero no las rechaza. Desde que PLAN-REV-2.0 desactivó V20, la vía de la IA no tiene piso de contenido. Reactivar V20 no es la solución: rechazaría 47 de 60 sesiones de gpt-5-mini.
- **INCOMPLETA:** el script bloqueó por su tope de llamadas la generación de O13 y O14 en R2_A. Salieron del motor de reglas, no cuentan como IA y no alteran los veredictos (sensibilidad en 09 §6.3). El script queda corregido.
- **Coste:** cota USD 13,75 de 16. Mínimo real estimado 2,19; el real se confirma en la facturación de Replicate.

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
| 09 | [Etapa 1: resultados y recomendación definitiva](09_ETAPA1_RESULTADOS.md) | Pareada autorizada el 17/12/2026 |
| 10 | [Auditoría de los casos A1/QINS](10_AUDITORIA_QINS.md) | Causa de las sesiones delgadas, antes de cualquier regla nueva |
| — | [`evidencia/`](evidencia/) | Sondas, esquemas, script de evaluación (corregido tras la etapa 1), cálculo de presupuesto y corridas de las etapas 0 y 1 |

## Decisiones que quedan para el equipo

1. ~~Etapas 0 y 1~~ (hechas). **Decidir cómo cerrar la brecha QINS** antes de participantes, a la vista de [10](10_AUDITORIA_QINS.md): hacer que el rechazo use la clasificación `CalidadDosis` existente, comunicar el piso en el prompt de REV2 o evaluar terra. Las cifras de QINS están pendientes de validación profesional. Cualquier corrida confirmatoria necesita su propia autorización de gasto.
2. Autorizar la migración de staging a luna ([07](07_PLAN_DE_MIGRACION.md), pasos 3 y 4) y decidir la fusión de #119.
3. Confirmar el coste real de las etapas en la facturación de Replicate.
4. Verificar en las páginas oficiales el ciclo de vida marcado "por verificar".
5. Decidir si se implementa la supervisión de [06](06_FALLBACK_Y_SUPERVISION.md) §4 o de #121 antes de la validación con participantes (recomendado).
6. Confirmar el valor real de `FITSENSE_AI_ENABLED` en staging y producción.
