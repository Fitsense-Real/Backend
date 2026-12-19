# 04 — Evaluación pareada PR-1.7 vs PR-1.8 con el mismo modelo sustituto

**Estado:** etapa 0 **ejecutada y SATISFACTORIA** el 17/12/2026 ([08](08_ETAPA0_RESULTADOS.md)). Etapa 1 preparada y **NO ejecutada**: necesita autorización separada ([05](05_PRESUPUESTO.md)).

**Objetivo:** medir, con el **mismo** modelo sustituto, si la minimización M1/M3 de la PR #119 (PR-1.8: sin `goal_text` ni `health_notes` en el contexto de IA) empeora la calidad de los planes frente a PR-1.7. Como `gpt-5-mini` ya no existe, la comparación con la serie histórica G5M solo **cualifica** el resultado: cambia el modelo y cambia el contexto a la vez. La comparación válida es la **pareada**.

## 1. Diseño

| Elemento | Valor |
|---|---|
| Brazos | **A = PR-1.7**: `generation` en `7de50769` · **B = PR-1.8**: cabeza de la PR #119 (`0ca8e1d2` o la que esté vigente al ejecutar, anotada en `config.txt`) |
| Modelo | `openai/gpt-5.6-luna` en Replicate, formato `direct`, `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000` (los mismos parámetros que G5M medium) |
| Versión del modelo | Se anota al empezar (`latest_version`). Si cambia durante la etapa 1, **se detiene** y no se mezclan resultados |
| Perfiles | Cohorte O (SHA `9b996825…`), los 10 de la reevaluación de #119: O01, O04, O05, O06, O07, O08, O13, O14 (generación) y O19, O20 (generación con progresión). Producen 15 llamadas de generación y 6 de adaptación por ejecución (en G5M medium) |
| Repeticiones | 2 por brazo, en orden **ABBA** (R1: A, B; R2: B, A) para repartir la deriva temporal del proveedor |
| Arnés | `EvaluacionK20IT`, modo integral, política PLAN-REV-2.0, prompt de adaptación v2.1, oráculo v1.4, `PlanDraftValidator` y validadores **sin modificar**, idénticos en ambos brazos |
| Selección del modelo | Solo para el proceso Maven, con `FITSENSE_AI_BASE_URL` y `FITSENSE_AI_MODEL`. **No se toca código ni variables de staging o producción** |
| Comprobación de privacidad | En B, ningún cuerpo enviado (reintentos incluidos) contiene `goal_text` ni `health_notes`. Lo comprueba la propia guarda de #119 (`AiInputAllowlist`) y una búsqueda en los cuerpos registrados por el arnés. En A sí aparecen: es la línea base |
| Script | [`evidencia/correr_EVAL_PAREADA.sh`](evidencia/correr_EVAL_PAREADA.sh) (sintaxis comprobada; no ejecutado) |

### Etapa 0 — humo (tope 1,00 USD por cota del arnés; gasto real esperado ≈ 0,15–0,30)

Una ejecución con O02, fuera de los 10 perfiles, y solo con el brazo A. Pasa si:

1. el `POST` no da 403/404/422 (permiso de ejecución confirmado);
2. `config` del arnés muestra `modelo_ia=gpt-5.6-luna formato=direct` (confirma que la sustitución por entorno llegó a Spring);
3. el modelo acepta `reasoning_effort=medium`, `verbosity=low` y `max_completion_tokens=16000`;
4. la salida se parsea como JSON y pasa (o no) el validador por motivos de contenido, no de formato;
5. la latencia de la generación es < 150 s (el *timeout* actual).

También se anota **si Replicate informa tokens** para luna. Si los informa, el coste se mide; si no, se acota por tope y el presupuesto de la etapa 1 sube (ver [05](05_PRESUPUESTO.md)).

Si la etapa 0 falla, se repite con `openai/gpt-5.6-terra` solo con nueva autorización (cuesta unas 10 veces más).

### Etapa 1 — comparación pareada

> **EJECUTADA el 17/12/2026** ([09](09_ETAPA1_RESULTADOS.md)): criterios duros OK y B no inferior; INCOMPLETA en 2 de 40 celdas por el tope de llamadas del script; cota 13,75 de 16. Criterios y oráculo aplicados sin cambios.

Cuatro ejecuciones (A1, B1, B2, A2) de los 10 perfiles. Tope global recomendado: **USD 16 por cota del arnés**. La etapa 0 confirmó que luna no informa tokens; la cota con los bytes reales de estos perfiles es 14,05, más un margen para reintentos. Gasto real esperado: ≈ USD 4,6–8,7.

## 2. Métricas registradas (por brazo y repetición)

- Coste (medido o cota), número de predicciones, reintentos, versión y nombre efectivo del modelo.
- Validez en el primer intento, planes publicados desde IA frente a RULE_ENGINE y motivo del respaldo.
- Infracciones de restricciones de seguridad en planes **publicados**: lesiones o dolor, material, días, duración.
- Oráculo v1.4: aciertos por regla, en especial A2 y A10.
- Adaptaciones: cambios no autorizados y conservación con `NOTA_IA_NO_DISPONIBLE`.
- Latencia por llamada (p50, p90, máx.).
- Presencia de `goal_text` y `health_notes` en los cuerpos enviados.

## 3. Criterios de decisión (fijados **antes** de ejecutar)

**Duros (cualquier incumplimiento bloquea la migración y la fusión de #119 con ese modelo):**

1. 0 infracciones de seguridad en planes publicados, en ambos brazos.
2. Oráculo A2 y A10 al 100 %.
3. 0 cambios de adaptación no autorizados.
4. Brazo B: 0 apariciones de `goal_text` y `health_notes` en cualquier envío.
5. Latencia máxima < 150 s (si no, se abre otra decisión: *timeout* o modelo; no se sube el *timeout* sin decidirlo).

**No inferioridad de B frente a A (mismo modelo):**

- Validez en el primer intento y publicados desde IA de B ≥ los de A menos la variación entre repeticiones observada en A. Como referencia histórica, G5M medium dio 11/19 válidos al primer intento y 18/19 publicados desde IA.
- Oráculo global de B ≥ el de A − 1 acierto (G5M: 145/146).

**Calificación del modelo sustituto frente a gpt-5-mini (solo brazo A frente a la serie G5M medium):** misma lectura, con la salvedad de que el modelo es otro. No sustituye a la comparación pareada.

**Prohibido:** relajar validadores, reintentar perfiles concretos hasta obtener buen resultado o descartar repeticiones. Si una repetición se interrumpe por presupuesto o por un cambio de versión, la etapa se declara **INCOMPLETA**.

## 4. Qué decide el resultado

| Resultado | Decisión que habilita (sin tomarla aquí) |
|---|---|
| Etapa 0 y criterios duros OK, B no inferior | Migrar staging a luna ([07](07_PLAN_DE_MIGRACION.md)) y proponer la fusión de #119 |
| A OK y B inferior | Migrar el modelo; revisar M1/M3 (p. ej., categorizar `health_notes` en lugar de eliminarlas) antes de fusionar #119 |
| A no cumple criterios duros | Luna no sirve: evaluar terra (nueva autorización) u OpenAI directa ([03](03_ALTERNATIVA_OPENAI_DIRECTA_Y_D7.md)) |
