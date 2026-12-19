# 04 · Reevaluación de V28 con gpt-5.6-luna: preparada, NO ejecutada

Fecha: 17/12/2026. **Estado: preparada. No se ha hecho ninguna llamada pagada.** Ejecutarla exige una autorización expresa de gasto con un tope en USD. El guion se niega a llamar sin `AUTORIZACION_GASTO=SI` y `MAXUSD`.

## 1. Qué tiene que responder

La reproducción local (documento 02) demuestra que V28 rechaza las 17 sesiones con el motivo correcto. No puede decir **qué hace Luna cuando recibe ese motivo**. La reevaluación mide:

1. **Corrección.** De las propuestas rechazadas por V28, cuántas corrige Luna dentro de los 3 intentos (publica la IA) y cuántas acaban en el motor de reglas.
2. **Sin inflado.** En las sesiones corregidas, los ejercicios que ya estaban no suben series, repeticiones, segundos ni descanso. El mínimo se alcanza añadiendo ejercicios, como pide la orden.
3. **Sin regresiones.** Mismos validadores y oráculo v1.4 sin cambios, con la etapa 1 como línea base pareada.
4. **Coste y latencia** de los reintentos adicionales.
5. **M1/M3.** Cero textos libres prohibidos en los prompts PR-1.8, también en los reintentos V28.

## 2. Diseño

El de la etapa 1 (09_ETAPA1_RESULTADOS.md, PR #120), con **V28 en `ENFORCE` como única diferencia**:

| | Etapa 1 (línea base, ya ejecutada) | Reevaluación V28 |
|---|---|---|
| Modelo | openai/gpt-5.6-luna, versión `243bda861594aa4e66b6c63b1358456a94cb4b6abeeff108cb7484e9352c48d0` | La misma. Si Replicate publica otra, el guion se detiene antes de llamar |
| Perfiles | 10 sintéticos de la cohorte O (O01, O04–O08, O13, O14; O19 y O20 con progresión) | Los mismos |
| Brazos | A = PR-1.7, B = PR-1.8 | A' = PR-1.7 + V28; B' = PR-1.8 (#119) + V28 |
| Repeticiones y orden | 2, ABBA | 2, ABBA, con los mismos nombres de grupo para parear (`R1_A_G`…) |
| Razonamiento, salida | medio, `verbosity=low`, `max_completion_tokens=16000` | Igual |
| Validadores, oráculo | Los de `generation` y oráculo v1.4 | Iguales; V28 se suma |
| `FITSENSE_AI_SESSION_QUALITY` | (no existía: equivale a `OFF`) | `ENFORCE` |

**Opción reducida:** solo el brazo B' (`SOLO=B`), si se decide fusionar #119 antes de activar V28, porque producción usaría PR-1.8.

## 3. Presupuesto (cota del arnés)

La cota es la misma que vigila el arnés: caracteres de entrada + 16 000 tokens de salida al tope, a 1,00 / 6,00 USD por millón. Es un **techo**, no el coste real. En la etapa 1 el coste mínimo real fue el 16 % de la cota: 2,188 USD de 13,754.

| | Llamadas | Cota (USD) | Coste real estimado (USD) |
|---|---|---|---|
| Etapa 1, medida | 81 (54 de generación) | 13,754 | ≥ 2,188 |
| Reintentos V28 si Luna **no corrige nunca** las 10 celdas QINS de la etapa 1 | +18 | +3,2 | +0,5 |
| **Reevaluación completa (A' + B'), esperada** | 81–99 | 14–17 | 2,3–2,8 |
| Reevaluación reducida (solo B'), esperada | 42–51 | 7,1–8,8 | 1,2–1,4 |

Los 18 reintentos salen de 8 celdas publicadas al primer intento (+2 cada una) y 2 publicadas al segundo (+1 cada una). La cota por llamada es de ~0,17–0,18 (los reintentos llevan unos 7 000 caracteres más).

**Topes que se proponen para la autorización:**

| Opción | Tope |
|---|---|
| Completa (A' + B') | **USD 20** |
| Reducida (solo B') | **USD 11** |

Como en la etapa 1, el guion comprueba antes de cada grupo que su compuerta (3,20 G / 0,75 P) cabe en lo que queda. Si no cabe, se detiene (`exit 3`) y la etapa se declara INCOMPLETA: no se publican comparaciones con repeticiones desequilibradas. El arnés bloquea además cualquier llamada que pudiera superar `max-usd`, con una reserva de 0,40 por llamada. Si las generaciones con QINS fueran muchas más que en la etapa 1, la parada se produce antes de superar el tope.

Duración estimada: ~35 min (la etapa 1 tardó 33).

## 4. Criterios de decisión que se proponen

Para **activar `ENFORCE` en staging**. Producción queda para una aprobación aparte.

| # | Criterio | Umbral propuesto |
|---|---|---|
| D1 | Sesiones `INSUFICIENTE` publicadas desde la IA | 0 (por construcción; se verifica) |
| D2 | Correcciones infladas (`analizar_reeval_v28.py`, campo `inflado`) | 0 |
| D3 | M1/M3: `goal_text` / `health_notes` en prompts PR-1.8, reintentos incluidos | 0 |
| D4 | `IA_ERROR_INESPERADO`; aperturas del cortacircuitos causadas por V28 | 0; 0 |
| D5 | Planes publicados por la IA (no por el motor de reglas), por brazo | Caída ≤ 10 puntos frente a la etapa 1 |
| D6 | Oráculo v1.4: no inferioridad frente a la etapa 1 | La regla de la etapa 1: ninguna celda empeora salvo las que pasan de QINS a otra revisión pendiente, que se informan |
| D7 | Llamadas totales | ≤ +25 % frente a la etapa 1 |

Si D5 falla, la IA no corrige lo suficiente y la propuesta sería mantener `OBSERVE`. La alternativa sería revisar el prompt en una PR aparte y autorizada, porque esta PR no toca el prompt. Si fallan D1–D4, no se activa.

## 5. Cómo se ejecutaría (cuando se autorice)

```bash
# A' = esta rama; B' = esta rama + #119, integracion LOCAL (no se publica)
git worktree add ../v28_a calidad/aceptacion-ia-calidad-dosis
git worktree add -b local/v28-b ../v28_b calidad/aceptacion-ia-calidad-dosis
git -C ../v28_b merge --no-edit origin/privacidad/m1-m3-contexto-ia-sin-texto-libre
```

```bash
A=../v28_a B=../v28_b R=<salida> MAXUSD=20 AUTORIZACION_GASTO=SI \
  bash docs/FitSense/aceptacion_calidad_sesion_ia/evidencia/correr_REEVAL_V28.sh
```

```bash
python3 -I docs/FitSense/aceptacion_calidad_sesion_ia/evidencia/analizar_reeval_v28.py <salida> <salida>/v28.json
```

Después hay que pasar el oráculo v1.4 por ejecución, como en la etapa 1, y comparar con la línea base.

## 6. Simulacro ejecutado (sin coste)

El guion tiene un modo `SIMULACRO=1` que hace exactamente el recorrido de la reevaluación: los mismos grupos ABBA, perfiles, propiedades y compuertas. La diferencia es que lo hace contra el servidor de replay de la etapa 1, con el proxy de la JVM a un puerto muerto y sin credenciales. Sirve para comprobar el guion y el análisis de punta a punta antes de gastar. Resultado en §7.

## 7. Resultado del simulacro (17/12/2026, 15:59–16:09 UTC, sin coste)

`SIMULACRO=1` con A' = `f61af8a0` (esta rama) y B' = `3973c5d9` (integración local con #119). Los 8 grupos ABBA se completaron con BUILD SUCCESS y sin bloqueo de presupuesto. La versión fijada era la misma al inicio y al final. No hubo ningún `IA_ERROR_INESPERADO`.

| Medida | Simulacro | Etapa 1 (línea base) |
|---|---|---|
| Generaciones de semana 1 | 40 | 40 |
| Con algún rechazo V28 | **10**: exactamente las 10 celdas QINS | — |
| De ellas, corregidas por la IA / publicadas por el motor de reglas | 0 / 10 (el replay no corrige: §5 del documento 02) | — |
| Las otras 30 generaciones | **las 30 con el mismo origen e intentos que en la etapa 1** | — |
| Sesiones `INSUFICIENTE` publicadas | **0** | 17 |
| Correcciones infladas | 0 (no hubo correcciones) | — |
| `goal_text` / `health_notes` en prompts del brazo B' | 0 | 0 |
| Llamadas | 98 | 81 |
| Cota | **USD 16,588** | USD 13,754 |

El simulacro es, en coste, el **peor caso**: Luna no corrige nunca y cada celda QINS gasta sus 3 intentos. Su cota (16,59) queda dentro del tope de USD 20 que se propone, en línea con la estimación del §3 (14–17). Si Luna corrige en el primer reintento, el coste baja. Si aparecen celdas QINS nuevas por la variabilidad del modelo, las compuertas detienen la etapa antes de superar el tope.

Evidencia en `evidencia/simulacro/`: presupuesto, configuración, versiones, análisis (`simulacro_v28.json`) y emparejamientos del replay por grupo.
