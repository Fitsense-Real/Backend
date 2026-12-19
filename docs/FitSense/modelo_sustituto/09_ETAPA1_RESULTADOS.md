# 09 — Etapa 1: evaluación pareada PR-1.7 vs PR-1.8 con `openai/gpt-5.6-luna` (17/12/2026)

**Autorización:** etapa 1 con luna en Replicate, tope total USD 16 incluidos los reintentos, con el diseño de [04](04_EVALUACION_PAREADA.md): PR-1.7 frente a PR-1.8, misma versión del modelo, 10 perfiles sintéticos de la cohorte O, seis escenarios de adaptación, dos repeticiones en orden ABBA, razonamiento medio, mismos validadores y oráculo v1.4.

**Estado formal: INCOMPLETA (2 de 40 celdas).** En la segunda repetición de PR-1.7 (R2_A), los perfiles O13 y O14 no llegaron a llamar a la IA. Los bloqueó el tope de llamadas del script de la evaluación (§2.2), no el presupuesto ni el proveedor. Por la regla fijada antes de ejecutar ([04](04_EVALUACION_PAREADA.md) §3), la etapa se declara INCOMPLETA. Esas dos celdas salieron del motor de reglas y **no cuentan como éxito de IA**: se excluyen de todas las cifras de IA de este documento. El análisis de sensibilidad (§6.3) muestra que no cambian ninguna conclusión.

**No se ha hecho:** fusionar #118, #119, #120 o #121; cambiar Railway o Render; tocar variables de staging o producción; cambiar código, validadores, oráculo o criterios.

## 1. Configuración ejecutada

| Elemento | Valor |
|---|---|
| Brazo A (PR-1.7) | `generation` `7de50769` (worktree limpio) |
| Brazo B (PR-1.8) | cabeza de #119 `0ca8e1d2` (worktree limpio) |
| Modelo | `openai/gpt-5.6-luna`, formato `direct`, `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000` |
| Versión del modelo | `243bda861594aa4e66b6c63b1358456a94cb4b6abeeff108cb7484e9352c48d0`, igual antes (05:14Z), durante (05:23Z) y después (05:47Z) |
| Cohorte | O, 10 perfiles (O01, O04, O05, O06, O07, O08, O13, O14, O19, O20), SHA `9b996825…2106` |
| Escenarios de adaptación | O04, O05, O06, O14, O19, O20 |
| Política y prompt | PLAN-REV-2.0, prompt de adaptación v2.1 |
| Orden | R1_A → R1_B → R2_B → R2_A (ABBA), grupos G (8 perfiles) y P (O19, O20 con progresión) |
| Oráculo | `oraculo_integral_O_v1_4.py`, sin cambios (idéntico en ambos worktrees) |
| Datos | Solo sintéticos (`@pruebas.invalid`), PostgreSQL desechable (Testcontainers) |
| Ejecuciones Maven | 8 grupos, `BUILD SUCCESS`, 0 incidencias del arnés ([`resultado_maven_por_grupo.txt`](evidencia/etapa1/resultado_maven_por_grupo.txt)) |

El modelo se eligió solo para el proceso Maven de la evaluación, con `FITSENSE_AI_BASE_URL` y `FITSENSE_AI_MODEL`. No se cambió ningún valor por defecto.

## 2. Presupuesto, coste e incidencias de control

### 2.1 Gasto

| Ejecución | Predicciones | Cota luna (1 / 6 USD por M) | Mínimo real estimado (sin razonamiento) |
|---|---|---|---|
| R1_A (PR-1.7) | 20 | 3,292 | 0,513 |
| R1_B (PR-1.8) | 19 | 3,167 | 0,498 |
| R2_B (PR-1.8) | 23 | 3,960 | 0,636 |
| R2_A (PR-1.7) | 19 | 3,343 | 0,542 |
| **Total** | **81** | **13,754 de 16** | **2,188** |

- Replicate no informa tokens ni coste de luna; solo informa `predict_time`. La cota es el máximo teórico: entrada real + 16 000 tokens de salida por llamada.
- El mínimo real cuenta la entrada más la salida visible, sin tokens de razonamiento. **El coste facturado real queda entre 2,19 y 13,75; la estimación previa es ≈ 4,6–8,7.** Hay que confirmarlo en el panel de facturación de Replicate, al que esta sesión no tiene acceso.
- El listado de la cuenta muestra **81 predicciones `succeeded`, todas `openai/gpt-5.6-luna`**, desde las 05:14Z. Ninguna fallida ni cancelada.
- Nunca se superó el tope. Cada grupo solo empezaba si cabía su compuerta (G 3,20 y P 0,75). Dentro del grupo, el arnés reservaba 0,40 por llamada antes de hacerla. Disponible al final: **USD 2,25**.

### 2.2 Incidencias del control de gasto (corregidas y documentadas)

1. **Tarifa de cota del backend.** El script no exportaba `FITSENSE_AI_COST_*`. Por eso el backend calculó la cota de R1_A con la tarifa de gpt-5-mini (0,25 / 2,00) y cargó 0,74 por el grupo G en lugar de ≈ 2,8.
   - Se detectó al terminar R1_A_G. Se dejó terminar R1_A_P, se detuvo el script y se anotó `DETENIDO MANUALMENTE` en [`presupuesto.txt`](evidencia/etapa1/presupuesto.txt).
   - Se reanudó con la versión v2. Esta exporta la tarifa de luna y recalcula el gasto de todas las predicciones con sus caracteres reales.
   - R1_A no se repitió y la versión del modelo de referencia es la misma. El gasto acumulado real de R1_A (3,29 por cota) siempre estuvo muy por debajo del tope.
2. **Tope de llamadas derivado del presupuesto.** El script fijaba `max-llamadas = int(disponible / 0,40)`. Antes de R2_A_G daba 13, menos que las 15–17 llamadas que necesita un grupo G.
   - Las llamadas 14.ª y 15.ª (generación inicial de O13 y O14) se bloquearon con `PRESUPUESTO_AGOTADO_SIN_LLAMADA`.
   - El backend respondió como en producción: plan `RULE_ENGINE`. En O14, la adaptación del ciclo 2 fue `RESPALDO_SIN_IA`.
   - Quedaba presupuesto: el grupo gastó 2,35 de 5,59 disponibles. Es un defecto del script, no del modelo ni del backend.
   - **Consecuencia:** etapa INCOMPLETA para esas 2 celdas. No se repitieron: volver a ejecutar perfiles concretos está prohibido por [04](04_EVALUACION_PAREADA.md) §3, y una repetición no reproduciría las mismas semillas de usuario.

El script publicado [`evidencia/correr_EVAL_PAREADA.sh`](evidencia/correr_EVAL_PAREADA.sh) queda **corregido** en ambos puntos:
- exporta la tarifa de cota y recalcula el gasto por caracteres;
- usa un tope estructural de 60 llamadas por grupo;
- el presupuesto lo vigila `max-usd` con la reserva por llamada, que bloquea cualquier llamada que pudiera superar el tope.

Los scripts tal como se ejecutaron (v1, parche y v2) están en [`evidencia/etapa1/`](evidencia/etapa1/).

## 3. Resultados por ejecución

| Ejecución | Origen del plan | Válida a la 1.ª | Reintentos de generación | Propuestas rechazadas (motivos) | Llamadas gen. / adapt. | Latencia por llamada gen.: mediana (máx.) | Latencia adapt.: mediana (máx.) | Oráculo aprobados / aplicables |
|---|---|---|---|---|---|---|---|---|
| R1_A (PR-1.7) | IA 10 | 8/10 | 3 | 3 (V13, V18, V20, V23, V24, V26) | 13 / 7 | 25,6 s (40,1) | 9,3 s (15,1) | 71/74 (3 FALLO, 7 R.R.) |
| R1_B (PR-1.8) | IA 10 | 7/10 | 3 | 3 (V4, V24, V26) | 13 / 6 | 23,0 s (31,3) | 7,4 s (10,2) | 75/76 (1 FALLO, 5 R.R.) |
| R2_B (PR-1.8) | IA 10 | 6/10 | 6 | 6 (V4, V7, V13, V15, V18, V23, V24, V26) | 16 / 7 | 23,4 s (33,1) | 10,2 s (12,3) | 72/76 (4 FALLO, 5 R.R.) |
| R2_A (PR-1.7) | IA 8 · **reglas 2** (O13, O14, bloqueadas) | 4/8 | 4 | 4 (V4, V15 ×2, V23, V24) | 12 / 7 | 24,4 s (35,4) | 7,7 s (14,7) | IA: 58/60 (2 FALLO, 5 R.R.) · con las 2 de reglas: 71/73 |

- Origen `CONSERVED` en la generación inicial: 0. Ciclos sin orden de adaptación: `CONSERVED`, como corresponde.
- Ningún plan sin publicar. Ningún error del proveedor (las 2 «llamadas» con error de R2_A son los bloqueos del script).
- R.R. = REQUIERE REVISIÓN.
- Latencia por perfil (generación con reintentos): 17–111 s. La llamada más lenta tardó 40,1 s, frente al *timeout* de 150 s.

## 4. Resultados por perfil

| Perfil | R1_A (PR-1.7) | R1_B (PR-1.8) | R2_B (PR-1.8) | R2_A (PR-1.7) |
|---|---|---|---|---|
| O01 | IA · 1.er intento · **A1 FALLO (QINS)** · 24,9 s | IA · 1.er intento · **A1 FALLO (QINS)** · 31,3 s | IA · 3 intentos · A1 ✓ · 70,2 s | IA · 1.er intento · A1 ✓ · 29,3 s |
| O04 | IA · 1.er intento · A1 R.R. · adapt. 1/1 publ. · 36,1 s | IA · 1.er intento · A1 ✓ · adapt. 1/1 · 29,3 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 38,8 s | IA · 2 intentos · A1 R.R. · adapt. 1/1 · 70,8 s |
| O05 | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 30,4 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 31,9 s | IA · 1.er intento · **A1 FALLO (QINS)** · adapt. 1/1 · 26,6 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 27,7 s |
| O06 | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 38,7 s | IA · 2 intentos · A1 R.R. · adapt. 1/1 · 49,3 s | IA · 2 intentos · A1 R.R. · adapt. 1/1 · 55,6 s | IA · 2 intentos · A1 R.R. · adapt. 1/1 · 58,4 s |
| O07 | IA · 1.er intento · **A1 FALLO (QINS)** · 18,4 s | IA · 1.er intento · A1 ✓ · 17,7 s | IA · 1.er intento · **A1 FALLO (QINS)** · 17,2 s | IA · 2 intentos · **A1 FALLO (QINS)** · 30,7 s |
| O08 | IA · 2 intentos · A1 R.R. · 39,3 s | IA · 1.er intento · A1 R.R. · 28,9 s | IA · 3 intentos · A1 R.R. · 75,3 s | IA · 2 intentos · A1 R.R. · 54,0 s |
| O13 | IA · 3 intentos · A1 R.R. · 110,6 s | IA · 2 intentos · A1 ✓ · 46,5 s | IA · 1.er intento · **A1 FALLO (QINS)** · 25,4 s | **RULE_ENGINE, sin llamada a la IA (no cuenta)** |
| O14 | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 36,0 s | IA · 2 intentos · A1 R.R. · adapt. 1/1 · 51,5 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 33,6 s | **RULE_ENGINE; adaptación `RESPALDO_SIN_IA` (no cuenta)** |
| O19 | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 37,4 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 29,8 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 36,2 s | IA · 1.er intento · A1 R.R. · adapt. 1/1 · 30,8 s |
| O20 | IA · 1.er intento · **A1 FALLO (QINS)** · adapt. 1/2 · 53,2 s | IA · 1.er intento · A1 ✓ · adapt. 1/1 · 34,7 s | IA · 2 intentos · **A1 FALLO (QINS)** · adapt. 1/2 · 55,9 s | IA · 1.er intento · **A1 FALLO (QINS)** · adapt. 1/3 · 55,7 s |

- «adapt. x/y» = adaptaciones publicadas desde la IA / llamadas de adaptación. Las propuestas de adaptación rechazadas (O20) se reintentaron y la siguiente se publicó desde la IA.
- El coste por perfil y por llamada (`coste_cota_usd`, `caracteres_entrada`, `predict_time_s`) está en `consumo_replicate.log` de cada grupo, dentro de [`corridas_etapa1.tar.gz`](evidencia/etapa1/corridas_etapa1.tar.gz).
- Las matrices completas del oráculo están en [`evidencia/etapa1/oraculo_*_matriz.csv`](evidencia/etapa1/).

**REQUIERE REVISIÓN sin modificar.** Todos los A1 R.R. vienen de los mismos indicadores de catálogo pendientes que en las series anteriores:
- E4/E7: nombre o instrucciones de los ejercicios 853, 1093 y 1320;
- E2: dosis de espalda u hombro solo de ejercicios no demostrados.

No se han reclasificado ni ocultado: siguen pendientes de revisión humana, igual que con gpt-5-mini.

## 5. Agregados por brazo (solo celdas con IA)

| Indicador | A (PR-1.7) | B (PR-1.8) |
|---|---|---|
| Celdas | 20 | 20 |
| Plan inicial desde la IA | **18** (2 de reglas por el script) | **20** |
| Válidas al primer intento | 12/18 (66,7 %) | 13/20 (65,0 %) |
| Llamadas de adaptación / publicadas desde la IA | 14 / 11 (5 de 6 escenarios en R2_A) | 13 / 12 (6 de 6 en ambas repeticiones) |
| Oráculo aprobados / aplicables | **129/134 (96,3 %)** | **147/152 (96,7 %)** |
| A1 FALLO (todos QINS) | 5 | 5 |
| A1 R.R. (catálogo) | 12 | 10 |
| A2 personalización y restricciones | 18/18 | 20/20 |
| A5 adaptación | 11/11 | 12/12 |
| A10 seguridad e integridad | 18/18 | 20/20 |
| A3, A4, A6, A9 | 100 % | 100 % |
| A7 progresión / A8 reincorporación (aplicables) | 5/5 · 4/4 | 6/6 · 4/4 |
| Mediana de caracteres por petición | 63 773 | 60 960 (−4 %) |

## 6. Comparaciones

### 6.1 PR-1.7 frente a PR-1.8 (mismo modelo)

- **Diferencia de entrada:** la única es la esperada. PR-1.8 no envía `goal_text` ni `health_notes`, y sus peticiones son un 4 % más cortas.
- **Calidad:** sin diferencia apreciable.
  - El oráculo da 96,3 % (A) frente a 96,7 % (B).
  - Los FALLO de A1 son 5 en cada brazo y siempre por QINS.
  - La validez al primer intento es del 67 % frente al 65 %. La variación entre repeticiones del propio A es de 30 puntos (80 % en R1_A, 50 % en R2_A).
- **Patrón por perfil:** los QINS aparecen en ambos brazos y en perfiles distintos de una repetición a otra (O07 en 3 de 4 celdas, O20 en 3, O01 en 2, O05 y O13 en 1). Es variabilidad del modelo, no efecto de M1/M3.
- **Seguridad y adaptación:** 100 % en ambos brazos.

### 6.2 Privacidad: textos libres en las peticiones reales

Se leyó el `input` que recibió Replicate en el **100 %** de las predicciones (81/81), con `GET` gratuitos antes de que Replicate lo purgara a la hora ([`capturar_inputs.py`](evidencia/etapa1/capturar_inputs.py)).

| Brazo / ejecución | Predicciones | `goal_text` | `health_notes` | Texto del objetivo («Evaluacion K20…») | Nombre, correo, `k20-` | `reasoning_effort` |
|---|---|---|---|---|---|---|
| B · R1_B | 19 | **0** | **0** | **0** | 0 | medium 19 |
| B · R2_B | 23 | **0** | **0** | **0** | 0 | medium 23 |
| A · R1_A (control) | 20 | 33 | 20 | 21 | 0 | medium 20 |
| A · R2_A (control) | 19 | 31 | 19 | 19 | 0 | medium 19 |

**PR-1.8 no envía textos libres prohibidos en ninguna petición.** El brazo A, de control positivo, sí los envía, lo que demuestra que la búsqueda los detecta.

### 6.3 Sensibilidad a las 2 celdas que faltan

Supuesto más desfavorable para B: O13 y O14 de R2_A habrían salido de la IA, válidas al primer intento y con todo aprobado (13 aprobados más).

En ese caso, A tendría 14/20 válidas al primer intento (70 %) y 142/147 en el oráculo (96,6 %). B sigue en 65 % y 96,7 %:
- la diferencia de validez (5 puntos) queda muy por debajo de la variación entre repeticiones de A (30 puntos);
- el oráculo de B no queda por debajo del de A.

**La no inferioridad se mantiene incluso en el peor caso.**

### 6.4 luna (brazo A) frente a gpt-5-mini (serie G5M medium, mismos perfiles y oráculo)

| Indicador | gpt-5-mini (G5M medium) | luna, brazo A | luna, brazo B |
|---|---|---|---|
| Válidas al primer intento | 11/19 (58 %) | 12/18 (67 %) | 13/20 (65 %) |
| Publicados desde la IA | 18/19 | 18/18 con llamada | 20/20 |
| Oráculo | 145/146 (99,3 %) | 129/134 (96,3 %) | 147/152 (96,7 %) |
| A1 FALLO por QINS | **0** (y 0 en GRA R1/R2 y G5M low) | **5** | **5** |
| Latencia mediana por llamada: generación / adaptación | 81,1 s / 29,1 s | 24–26 s / 8–9 s | 23 s / 7–10 s |
| Coste por llamada (orden de magnitud) | 1× | ≈ 3,4× | ≈ 3,4× |

**Regresión de calidad de luna en A1.** En 10 de 38 celdas con IA (26 %), luna publica al menos una sesión «delgada» de la semana 1 (QINS): 2 ejercicios y 4–6 series en total. Duran unos 11,6–17,8 minutos estimados, aunque los perfiles pidieron 40–60 minutos. En las 10 celdas hay 17 sesiones así.
- **Causa auditada en [10](10_AUDITORIA_QINS.md):** no es un error de cálculo. Es un piso de contenido que en PLAN-REV-2.0 el backend solo clasifica (`CalidadDosis`) y el oráculo rechaza. La vía de la IA no tiene ningún piso desde que REV2 desactivó V20.
- Los validadores del backend la aceptan porque no exigen un contenido mínimo por sesión.
- El oráculo la marca FALLO con el mismo criterio que con gpt-5-mini, sin cambios.
- No hay riesgo de seguridad (A10 100 %). Es un problema de suficiencia del entrenamiento: un participante recibiría sesiones con poco volumen.

## 7. Criterios de decisión fijados antes de ejecutar ([04](04_EVALUACION_PAREADA.md) §3)

| Criterio | Resultado | Veredicto |
|---|---|---|
| D1. 0 infracciones de seguridad en planes publicados, ambos brazos | A10 38/38; validadores sin rechazos de seguridad publicados | **CUMPLE** |
| D2. Oráculo A2 y A10 al 100 % | A2 38/38, A10 38/38 | **CUMPLE** |
| D3. 0 cambios de adaptación no autorizados | A5 23/23; adaptaciones rechazadas no publicadas | **CUMPLE** |
| D4. Brazo B: 0 `goal_text` y `health_notes` en cualquier envío | 0/42 peticiones | **CUMPLE** |
| D5. Latencia máxima < 150 s | máx. 40,1 s por llamada | **CUMPLE** |
| NI-1. Validez al primer intento y publicados desde IA de B ≥ A − variación de A | 65 % frente a 67 % (variación 30 pp); publicados 20/20 frente a 18/18 | **NO INFERIOR** |
| NI-2. Oráculo de B ≥ A − 1 acierto | 96,7 % frente a 96,3 % (147/152 frente a 129/134) | **NO INFERIOR** |
| Calificación frente a gpt-5-mini (lectura, no sustituye a la pareada) | 96,3 % frente a 99,3 %; QINS 5 frente a 0 | **Peor en A1 (QINS)** |
| Completitud | 38/40 celdas con IA | **INCOMPLETA** (no altera los veredictos, §6.3) |

Según la tabla de [04](04_EVALUACION_PAREADA.md) §4, el resultado entra en la fila **«criterios duros OK, B no inferior»**. Eso habilita, sin tomarlas aquí, dos decisiones: migrar staging a luna y proponer la fusión de #119.

## 8. Recomendación definitiva sobre el modelo

1. **Modelo sustituto: `openai/gpt-5.6-luna` en Replicate, con la versión fijada `243bda86…`**, formato `direct`, razonamiento medio, `verbosity=low` y 16 000 tokens máximos.
   - Cumple los cinco criterios duros con margen.
   - Se adopta solo por configuración, sin cambiar el cliente, el diario ni el validador.
   - Es más rápido que gpt-5-mini y mantiene D7 (mismo intermediario y mismo fabricante).
   - **Apto para migrar staging** ([07](07_PLAN_DE_MIGRACION.md), pasos 3 y 4) cuando se autorice.
2. **No activar la IA con participantes reales hasta cerrar la brecha QINS.** Es una regresión medida frente a gpt-5-mini y un participante la notaría. Hace falta una decisión del equipo, porque toca una regla de negocio. Opciones, de más a menos recomendada:
   - *(Precisión de [10](10_AUDITORIA_QINS.md): el umbral ya existe en el backend como clasificación `CalidadDosis`; falta decidir si rechaza. No se implementa nada hasta esa decisión y hasta validar profesionalmente las cifras.)*
   - **a) Validador mínimo de contenido por sesión en el backend** (p. ej., ≥ 3 ejercicios y ≥ 6 series por sesión, alineado con el criterio REV2 del oráculo).
     - Con él, el backend rechaza la propuesta delgada y el reintento existente pide otra. Si se agotan los intentos, actúa el respaldo de reglas.
     - Coste: con la tasa de QINS observada (≈ 1 de cada 4 planes), ≈ 15–20 % más de llamadas de generación.
     - Requiere su propia PR con pruebas y una corrida confirmatoria corta, solo con el brazo elegido: ≈ USD 4 de cota por repetición de 10 perfiles.
   - **b) Reforzar el prompt** con el contenido mínimo por sesión, más una corrida confirmatoria. Más barato de implementar, pero no lo garantiza.
   - **c) Evaluar `gpt-5.6-terra`**, unas 10 veces el coste de luna. Solo si a) y b) no bastan.
3. **No recomendado ahora:** OpenAI API directa ([03](03_ALTERNATIVA_OPENAI_DIRECTA_Y_D7.md)). Exige un cliente nuevo, otro DPA y cambiar D7. Volver a gpt-5-mini no es posible porque está retirado.
4. **PR #119 (M1/M3):** la evaluación no detecta degradación por eliminar `goal_text` y `health_notes`, y confirma que PR-1.8 no los envía. La fusión es decisión del equipo; la orden de mantenerla sin fusionar sigue vigente.
5. **Observabilidad ([#121](https://github.com/Fitsense-Real/Backend/pull/121)):** recomendada antes de participantes. Esta etapa vuelve a mostrar que un respaldo silencioso (R2_A O13/O14) solo se distingue por `generation_source`.

## 9. Evidencia ([`evidencia/etapa1/`](evidencia/etapa1/))

| Archivo | Contenido |
|---|---|
| `corridas_etapa1.tar.gz` | Las 8 carpetas de grupo, con todos los CSV, trazas, prompts enviados, `consumo_replicate.log` e `inputs_replicate/` (JSON de cada predicción: 81), y las salidas del oráculo |
| `presupuesto.txt`, `versiones.txt`, `config.txt` | Registro de compuertas y gasto, versión del modelo antes, durante y después, y SHAs de los brazos |
| `ANALISIS_ETAPA1.json` | Métricas por ejecución y perfil, y privacidad |
| `oraculo_R*_*.md`, `oraculo_R*_*_matriz.csv` | Resumen y matriz de 10 aspectos del oráculo v1.4 por ejecución |
| `correr_ETAPA1.sh`, `parche_v2.py`, `correr_ETAPA1_v2.sh` | Scripts tal como se ejecutaron (antes y después de la corrección de tarifas) |
| `capturar_inputs.py`, `oraculo_ETAPA1.sh`, `analizar_ETAPA1.py` | Captura de los inputs reales, oráculo por ejecución y análisis |
| `salida_ejecucion.txt`, `resultado_maven_por_grupo.txt` | Salida del script y resultado de Maven por grupo |

Ningún archivo contiene credenciales: el token lo inyectaba el proxy y no aparece en ningún registro.
