# 10 — Auditoría de los 10 casos A1/QINS de la etapa 1 (17/12/2026)

**Orden:** antes de crear un validador nuevo, auditar los 10 casos afectados por A1/QINS. Para cada sesión hay que mostrar:
- la duración pedida;
- el porcentaje mínimo del validador existente;
- la duración estimada;
- el contenido (ejercicios, series, repeticiones, tiempos de trabajo y descansos);
- el resultado del validador de duración;
- el motivo exacto del QINS.

Hay que explicar por qué una sesión de 2 ejercicios y 4–6 series pasó los validadores, y determinar si la causa es un error de cálculo, una omisión del validador o una diferencia de criterios entre el backend y el oráculo.

**Alcance:** solo lectura de las evidencias de la etapa 1 y del código. **No se ha implementado ninguna regla, no se ha tocado el prompt y no se ha hecho ninguna llamada de pago.** La configuración, el código y el oráculo son los mismos que en la etapa 1. Los ficheros del validador, el estimador, la política y `CalidadDosis` son idénticos en `generation` `7de50769` (PR-1.7) y en #119 `0ca8e1d2` (PR-1.8). El prompt solo difiere en `goal_text`.

## 1. Conclusión

**No hay error de cálculo.** La causa es una **omisión en la vía de la IA**: falta un piso de contenido. La raíz es una **diferencia de criterios, documentada, entre el backend y el oráculo**.

1. **El cálculo es correcto y coincide.**
   - El backend (`SessionDurationEstimator`) y el oráculo (`segundos_estimados`) usan la misma fórmula y los mismos parámetros (`MVP-1.8`: 300 s de calentamiento, 3 s por repetición, 60 s de transición y 60 s de descanso por defecto).
   - En las 34 sesiones de los 10 planes, los minutos declarados coinciden con los estimados (desvío de V17: 0 %).
   - El clasificador del propio backend, `CalidadDosis`, marca como `INSUFICIENTE` exactamente las 17 sesiones que el oráculo marca QINS. En las 197 sesiones de semana 1 de luna y gpt-5-mini medidas no hay **ningún desacuerdo**.
2. **El validador de duración no se ejecuta, por diseño.**
   - V20 (piso del 70 % de los minutos pedidos) está configurado en `MVP-1.8`. Pero la política `PLAN-REV-2.0` lo desactiva: `Duracion.DOSIS_SEMANAL` → `pisoV20() = false` → `minimumSessionMinutes = 0`.
   - Es la decisión P-G1, aprobada con condiciones: *M es el máximo disponible, no un objetivo*.
   - Con esta política, el **porcentaje mínimo exigido es 0 %**. V4 solo pone un techo (≤ 100 % de M).
3. **Lo que queda como piso no impide una sesión de 2 ejercicios y 4 series.**
   - V5 exige ≥ 2 ejercicios por sesión.
   - V9 exige ≥ 2 series por ejercicio. 2 × 2 = 4 series pasa.
   - V15 exige cubrir al menos 2 grupos del enfoque, y 2 ejercicios bastan.
   - V23 y V25 miden la cobertura semanal y la cumplen las demás sesiones de la semana.
   - V24 y V26 son techos.
4. **El piso de contenido existe, pero solo como clasificación.**
   - `CalidadDosis` define la sesión razonable con ≥ 3 ejercicios de trabajo y ≥ 6 series efectivas. Su comentario dice: *«No rechaza nada: informa (traza del plan y métricas)»*.
   - El oráculo REV2 convierte esa misma cifra en FALLO: *«el backend solo la clasifica; el oráculo la rechaza»* (`rediseno_politicas/03_ORACULO_VERSIONADO.md`). Es una diferencia de criterios **documentada y deliberada**.
5. **Por qué antes no se veía.**
   - P-G1 decidió *clasificar y no rechazar* mirando las sesiones `CORTA_RAZONABLE`: cortas, pero con ≥ 3 ejercicios y ≥ 6 series.
   - Lo midió con el **motor de reglas**, que por construcción nunca produjo una `INSUFICIENTE` (0 sesiones < 3 ejercicios en 3.780 perfiles; `00_RESUMEN_Y_COMPUERTA.md`).
   - Para las propuestas de la **IA**, al quitar V20 no se puso ningún piso de contenido en su lugar. El prompt de REV2 le dice *«sin mínimo de duración en esta semana»*, `min_session_minutes: null`, `min_exercises_per_session: null` y *«Cada entrenamiento lleva al menos 2 ejercicios»*.
   - gpt-5-mini nunca bajó de 3 ejercicios ni de 9 series. luna sí lo hace (17 de 137 sesiones).

**Clasificación de la causa:**

| Hipótesis | Veredicto | Evidencia |
|---|---|---|
| Error de cálculo | **Descartada** | Misma fórmula y parámetros en el backend y el oráculo; V17 con desvío 0 en las 34 sesiones; `CalidadDosis` y QINS coinciden en 197/197 sesiones |
| Diferencia de criterios entre backend y oráculo | **Sí, es la raíz, documentada** | Mismo umbral (3 ejercicios, 6 series). El backend clasifica y publica; el oráculo rechaza. Cifras [HP][PRO], pendientes de validación profesional |
| Omisión del validador | **Sí, en la vía de la IA** | REV2 quitó el piso de duración (V20) sin poner un piso de contenido para las propuestas de la IA. El motor de reglas cumple el piso por construcción; la IA no tiene nada que se lo exija ni que la rechace |
| Defecto del modelo | **No es la causa, la expone** | luna se mueve dentro de lo que el contrato permite. gpt-5-mini cumplía el piso por costumbre, no porque se lo exigieran |

## 2. Por qué pasa los validadores: caso tipo (#4, R1_A · O07, 2/11, UPPER_BODY)

El perfil es INCREASE_STRENGTH principiante y pidió 50 minutos. La IA propone: flexión en pared 2×8 con 120 s de descanso y remo sentado a una mano 2×8 con 120 s de descanso.

| Validador | Qué exige con PLAN-REV-2.0 | Valor de la sesión | Resultado |
|---|---|---|---|
| V4 (techo) | segundos estimados ≤ 50 × 60 = 3.000 s | 696 s | PASA |
| V20 (piso de duración) | `pisoV20() = false` → piso 0 s (con 70 % sería 2.100 s) | — | **No se ejecuta** |
| V17 (declarado frente a estimado) | desvío ≤ 20 % | 12 min declarados, 12 estimados | PASA |
| V5 (mínimo de ejercicios) | ≥ 2 | 2 | PASA |
| V9 (mínimo de series y repeticiones) | ≥ 2 series y ≥ 6 repeticiones por ejercicio | 2×8 y 2×8 | PASA |
| V15 (cobertura del enfoque) | ≥ 2 grupos del enfoque | chest y back | PASA |
| V21 (descanso máximo) | ≤ 180 s | 120 s | PASA |
| V24, V26 (techos de colocaciones y series) | ≤ 6 colocaciones; techo de series por grupo | 2; 2 por grupo | PASA |
| V23, V25 (cobertura semanal) | la semana cubre los 4 patrones y la capacidad principal | las sesiones de piernas completan la semana | PASA |
| `CalidadDosis` (no valida) | ≥ 3 ejercicios de trabajo y ≥ 6 series efectivas | 2 y 4 | `INSUFICIENTE`, **se publica igual** |
| Oráculo v1.4 QINS | ≥ 3 ejercicios y ≥ 6 series | 2 y 4 | **FALLO** |

Duración estimada: 300 (calentamiento) + 2×8×3 + 1×120 (flexión) + 2×8×3 + 1×120 (remo) + 60 (transición) = **696 s (11 min 36 s), el 23,2 % de los 50 minutos pedidos.**

Referencias del código (`generation` `7de50769`):
- `PlanDraftValidator.java:30-34`: constantes `MIN_EXERCISES_PER_SESSION = 2` y `MIN_SETS = 2`.
- `PlanDraftValidator.java:1043-1047`: V5.
- `PlanDraftValidator.java:1492-1525`: V20.
- `PlanDraftValidator.java:1539-1542`: piso 0 sin `pisoV20`.
- `PlanningPolicy.java:71-74`: REV2 con `DOSIS_SEMANAL`.
- `PlanningPolicy.java:93-95`: `pisoV20()`.
- `CalidadDosis.java:10-17` y `56-58`: «No rechaza nada».
- `PlanPromptBuilder.java:145`: regla 5, «al menos 2 ejercicios».
- `PlanPromptBuilder.java:428`: «sin minimo de duracion en esta semana».

## 3. Comparación con gpt-5-mini (misma política, mismo backend, mismos perfiles)

| Semana 1, planes de la IA | gpt-5-mini (G5M medium) | luna (etapa 1, ambos brazos) |
|---|---|---|
| Perfiles × corridas | 18 | 38 |
| Sesiones | 60 | 137 |
| Sesiones QINS / `INSUFICIENTE` | **0** | **17** (12,4 %), en 10 planes |
| Mínimo de ejercicios y de series en una sesión | 3 y 9 | 2 y 4 |
| Mediana de la duración estimada, en % de M | 58 % | 55 % |
| Sesiones por debajo del 70 % de M (fallarían un V20 histórico) | **47 de 60** | 106 de 137 |
| Sesiones por debajo del 50 % de M | 15 | 46 |
| Planes `DOSIS_LIMITADA` (dosis semanal bajo objetivo, solo informativo) | 13 de 18 | 36 de 38 |
| Desacuerdos entre `CalidadDosis` y el oráculo | 0 | 0 |

Lecturas:
- **El problema no es la duración.** Las sesiones cortas son una consecuencia buscada de P-G1, y gpt-5-mini también las producía: 47 de 60 por debajo del 70 %. Reactivar V20 rechazaría también la mayoría de los planes de gpt-5-mini, y contradiría una decisión de política aprobada.
- **El problema es el contenido mínimo por sesión.** Ese umbral solo lo hace cumplir el oráculo.
- La dosis semanal (`DOSIS_LIMITADA`) también es solo informativa en ambos modelos. Con luna aparece en casi todos los planes. No forma parte de QINS, pero es la misma clase de diferencia: se informa y no se rechaza.

## 4. Qué significa para la decisión (sin implementar nada)

- Cualquier corrección toca una **regla de negocio de PLAN-REV-2.0**. Además, las cifras de QINS (3 ejercicios, 6 series) son **[HP][PRO], pendientes de validación profesional** (`02_EVIDENCIA_DOSIS.md`). Ni esta auditoría ni la orden anterior las validan.
- Hay tres formas de alinear el backend con el oráculo:
  - rechazar en el validador lo que `CalidadDosis` ya clasifica como `INSUFICIENTE`, solo en la vía de la IA o en ambas, con el mismo umbral y sin código de cálculo nuevo;
  - comunicar el piso de contenido en el prompt de REV2, que hoy no lo comunica (`min_exercises_per_session: null`);
  - cambiar el oráculo para que trate QINS como en el backend, es decir, como aviso. Esto **no** se propone: ocultaría un defecto que un participante notaría.
- **No se recomienda reactivar V20** (§3).
- La elección queda pendiente de la decisión del equipo y, para las cifras, de la validación profesional. El texto de 09 §8.2 debe leerse con esta precisión: la regla «nueva» ya existe como clasificación; falta decidir si rechaza.

## 5. Evidencia ([`evidencia/auditoria_qins/`](evidencia/auditoria_qins/))

| Archivo | Contenido |
|---|---|
| `auditar_qins.py` | Extrae las 34 sesiones de los 10 planes desde las tablas de la etapa 1. Recalcula la duración con los parámetros activos y anota V4, V5, V9, V17, V20 (aplicado y si aplicara), `CalidadDosis` de la traza y el motivo del oráculo |
| `sesiones_qins.json` | Salida completa por sesión y por ejercicio, más los intentos de generación de cada plan |
| `resumen_s1.py`, `s1_todas.json` | Todas las sesiones de semana 1 de luna (etapa 1) y gpt-5-mini (G5M medium) con la misma métrica |

Se reproduce con `python3 -I auditar_qins.py <R> <ORA> <salida>` sobre [`etapa1/corridas_etapa1.tar.gz`](evidencia/etapa1/corridas_etapa1.tar.gz).

## 6. Las 34 sesiones de los 10 planes afectados

Todas proceden de la IA (`generation_source=AI`). Columnas:
- **M:** minutos que pidió el perfil.
- **Piso V20 configurado:** `session_minutes_floor_pct` de `MVP-1.8`.
- **Piso aplicado:** el que ejecuta PLAN-REV-2.0.
- **Estimada:** la fórmula del backend, idéntica a la del oráculo.
- **Declarada:** `expected_duration_minutes` publicado.

| # | Ejecución · perfil | Fecha · enfoque | Objetivo · nivel | Pedido (M) | Piso V20 configurado | Piso aplicado (REV2) | Estimada | % de M | Declarada | V20 | V4 (≤ M) | V5 (≥ 2 ej.) | V9 (≥ 2 series) | CalidadDosis del backend | Oráculo |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | R1_A · O01 | 11-02 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 900 s (15:00) | 33,3 % | 15 min | no se ejecuta (con 70 % fallaría por 990 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 6 series) | **FALLO: QINS 2 ejercicios y 6 series** |
| 2 | R1_A · O01 | 11-04 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 900 s (15:00) | 33,3 % | 15 min | no se ejecuta (con 70 % fallaría por 990 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 6 series) | **FALLO: QINS 2 ejercicios y 6 series** |
| 3 | R1_A · O01 | 11-06 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 900 s (15:00) | 33,3 % | 15 min | no se ejecuta (con 70 % fallaría por 990 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 6 series) | **FALLO: QINS 2 ejercicios y 6 series** |
| 4 | R1_A · O07 | 11-02 · UPPER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 696 s (11:36) | 23,2 % | 12 min | no se ejecuta (con 70 % fallaría por 1404 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 4 series) | **FALLO: QINS 2 ejercicios y 4 series** |
| 5 | R1_A · O07 | 11-04 · LOWER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 1152 s (19:12) | 38,4 % | 19 min | no se ejecuta (con 70 % fallaría por 948 s) | PASA | PASA | PASA | CORTA_RAZONABLE (4 ej., 8 series) | sin QINS |
| 6 | R1_A · O07 | 11-05 · UPPER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 696 s (11:36) | 23,2 % | 12 min | no se ejecuta (con 70 % fallaría por 1404 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 4 series) | **FALLO: QINS 2 ejercicios y 4 series** |
| 7 | R1_A · O07 | 11-07 · LOWER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 1152 s (19:12) | 38,4 % | 19 min | no se ejecuta (con 70 % fallaría por 948 s) | PASA | PASA | PASA | CORTA_RAZONABLE (4 ej., 8 series) | sin QINS |
| 8 | R1_A · O20 | 11-02 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1296 s (21:36) | 48,0 % | 22 min | no se ejecuta (con 70 % fallaría por 594 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 9 | R1_A · O20 | 11-04 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1296 s (21:36) | 48,0 % | 22 min | no se ejecuta (con 70 % fallaría por 594 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 10 | R1_A · O20 | 11-06 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 882 s (14:42) | 32,7 % | 15 min | no se ejecuta (con 70 % fallaría por 1008 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 5 series) | **FALLO: QINS 2 ejercicios y 5 series** |
| 11 | R2_A · O07 | 11-02 · UPPER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 696 s (11:36) | 23,2 % | 12 min | no se ejecuta (con 70 % fallaría por 1404 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 4 series) | **FALLO: QINS 2 ejercicios y 4 series** |
| 12 | R2_A · O07 | 11-04 · LOWER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 924 s (15:24) | 30,8 % | 15 min | no se ejecuta (con 70 % fallaría por 1176 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 6 series) | sin QINS |
| 13 | R2_A · O07 | 11-05 · UPPER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 696 s (11:36) | 23,2 % | 12 min | no se ejecuta (con 70 % fallaría por 1404 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 4 series) | **FALLO: QINS 2 ejercicios y 4 series** |
| 14 | R2_A · O07 | 11-07 · LOWER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 924 s (15:24) | 30,8 % | 15 min | no se ejecuta (con 70 % fallaría por 1176 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 6 series) | sin QINS |
| 15 | R2_A · O20 | 11-02 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1296 s (21:36) | 48,0 % | 22 min | no se ejecuta (con 70 % fallaría por 594 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 16 | R2_A · O20 | 11-04 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1068 s (17:48) | 39,6 % | 18 min | no se ejecuta (con 70 % fallaría por 822 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 6 series) | **FALLO: QINS 2 ejercicios y 6 series** |
| 17 | R2_A · O20 | 11-06 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1296 s (21:36) | 48,0 % | 22 min | no se ejecuta (con 70 % fallaría por 594 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 18 | R1_B · O01 | 11-02 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1560 s (26:00) | 57,8 % | 26 min | no se ejecuta (con 70 % fallaría por 330 s) | PASA | PASA | PASA | COMPLETA (4 ej., 12 series) | sin QINS |
| 19 | R1_B · O01 | 11-04 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 798 s (13:18) | 29,6 % | 13 min | no se ejecuta (con 70 % fallaría por 1092 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 5 series) | **FALLO: QINS 2 ejercicios y 5 series** |
| 20 | R1_B · O01 | 11-06 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1560 s (26:00) | 57,8 % | 26 min | no se ejecuta (con 70 % fallaría por 330 s) | PASA | PASA | PASA | COMPLETA (4 ej., 12 series) | sin QINS |
| 21 | R2_B · O05 | 11-02 · UPPER_BODY | GAIN_MUSCLE · INTERMEDIATE | 40 min | 70 % = 1680 s | **0 % (no aplica)** | 990 s (16:30) | 41,2 % | 17 min | no se ejecuta (con 70 % fallaría por 690 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 7 series) | sin QINS |
| 22 | R2_B · O05 | 11-03 · LOWER_BODY | GAIN_MUSCLE · INTERMEDIATE | 40 min | 70 % = 1680 s | **0 % (no aplica)** | 1128 s (18:48) | 47,0 % | 19 min | no se ejecuta (con 70 % fallaría por 552 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 23 | R2_B · O05 | 11-05 · UPPER_BODY | GAIN_MUSCLE · INTERMEDIATE | 40 min | 70 % = 1680 s | **0 % (no aplica)** | 990 s (16:30) | 41,2 % | 17 min | no se ejecuta (con 70 % fallaría por 690 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 7 series) | sin QINS |
| 24 | R2_B · O05 | 11-07 · LOWER_BODY | GAIN_MUSCLE · INTERMEDIATE | 40 min | 70 % = 1680 s | **0 % (no aplica)** | 798 s (13:18) | 33,2 % | 13 min | no se ejecuta (con 70 % fallaría por 882 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 5 series) | **FALLO: QINS 2 ejercicios y 5 series** |
| 25 | R2_B · O07 | 11-02 · UPPER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 696 s (11:36) | 23,2 % | 12 min | no se ejecuta (con 70 % fallaría por 1404 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 4 series) | **FALLO: QINS 2 ejercicios y 4 series** |
| 26 | R2_B · O07 | 11-04 · LOWER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 924 s (15:24) | 30,8 % | 15 min | no se ejecuta (con 70 % fallaría por 1176 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 6 series) | sin QINS |
| 27 | R2_B · O07 | 11-05 · UPPER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 696 s (11:36) | 23,2 % | 12 min | no se ejecuta (con 70 % fallaría por 1404 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 4 series) | **FALLO: QINS 2 ejercicios y 4 series** |
| 28 | R2_B · O07 | 11-07 · LOWER_BODY | INCREASE_STRENGTH · BEGINNER | 50 min | 70 % = 2100 s | **0 % (no aplica)** | 924 s (15:24) | 30,8 % | 15 min | no se ejecuta (con 70 % fallaría por 1176 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 6 series) | sin QINS |
| 29 | R2_B · O13 | 11-02 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 60 min | 70 % = 2520 s | **0 % (no aplica)** | 798 s (13:18) | 22,2 % | 13 min | no se ejecuta (con 70 % fallaría por 1722 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 5 series) | **FALLO: QINS 2 ejercicios y 5 series** |
| 30 | R2_B · O13 | 11-04 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 60 min | 70 % = 2520 s | **0 % (no aplica)** | 1128 s (18:48) | 31,3 % | 19 min | no se ejecuta (con 70 % fallaría por 1392 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 31 | R2_B · O13 | 11-06 · FULL_BODY | GAIN_MUSCLE · BEGINNER | 60 min | 70 % = 2520 s | **0 % (no aplica)** | 798 s (13:18) | 22,2 % | 13 min | no se ejecuta (con 70 % fallaría por 1722 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 5 series) | **FALLO: QINS 2 ejercicios y 5 series** |
| 32 | R2_B · O20 | 11-02 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1068 s (17:48) | 39,6 % | 18 min | no se ejecuta (con 70 % fallaría por 822 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 6 series) | **FALLO: QINS 2 ejercicios y 6 series** |
| 33 | R2_B · O20 | 11-04 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1296 s (21:36) | 48,0 % | 22 min | no se ejecuta (con 70 % fallaría por 594 s) | PASA | PASA | PASA | CORTA_RAZONABLE (3 ej., 8 series) | sin QINS |
| 34 | R2_B · O20 | 11-06 · FULL_BODY | INCREASE_STRENGTH · INTERMEDIATE | 45 min | 70 % = 1890 s | **0 % (no aplica)** | 1068 s (17:48) | 39,6 % | 18 min | no se ejecuta (con 70 % fallaría por 822 s) | PASA | PASA | PASA | INSUFICIENTE (2 ej., 6 series) | **FALLO: QINS 2 ejercicios y 6 series** |

## 7. Detalle de las 17 sesiones con QINS

**#1 · R1_A · O01 · 2026-11-02 · FULL_BODY** · pedido 45 min · estimada 900 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 6 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1017 Prensa de piernas sentado en máquina | KNEE_DOMINANT · upper legs | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 991 Press de pecho inclinado con palanca | HORIZONTAL_PUSH · chest | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |

**#2 · R1_A · O01 · 2026-11-04 · FULL_BODY** · pedido 45 min · estimada 900 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 6 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 75 Dominada asistida | VERTICAL_PULL · back | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 135 Remo de deltoides traseros con banda, de pie | HORIZONTAL_PULL · shoulders | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |

**#3 · R1_A · O01 · 2026-11-06 · FULL_BODY** · pedido 45 min · estimada 900 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 6 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1157 Puente de cadera con banda en rodillas | HIP_EXTENSION · upper legs | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 739 Press de hombro sentado con mancuerna | VERTICAL_PUSH · shoulders | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |

**#4 · R1_A · O07 · 2026-11-02 · UPPER_BODY** · pedido 50 min · estimada 696 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 4 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1097 Flexión en pared | HORIZONTAL_PUSH · chest | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |
| 119 Remo sentado a una mano con giro | HORIZONTAL_PULL · back | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |

**#6 · R1_A · O07 · 2026-11-05 · UPPER_BODY** · pedido 50 min · estimada 696 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 4 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 739 Press de hombro sentado con mancuerna | VERTICAL_PUSH · shoulders | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |
| 114 Jalón con agarre cerrado | VERTICAL_PULL · back | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |

**#10 · R1_A · O20 · 2026-11-06 · FULL_BODY** · pedido 45 min · estimada 882 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 5 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 740 Press de hombro sentado con mancuerna, agarre paralelo | VERTICAL_PUSH · shoulders | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |
| 503 Dead bug | CORE_STABILITY · waist | SETS_REPS | 2 | 13 | — | 90 s | 78 s | 90 s |

**#11 · R2_A · O07 · 2026-11-02 · UPPER_BODY** · pedido 50 min · estimada 696 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 2 · motivo del oráculo: «QINS 2 ejercicios y 4 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1097 Flexión en pared | HORIZONTAL_PUSH · chest | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |
| 119 Remo sentado a una mano con giro | HORIZONTAL_PULL · back | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |

**#13 · R2_A · O07 · 2026-11-05 · UPPER_BODY** · pedido 50 min · estimada 696 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 2 · motivo del oráculo: «QINS 2 ejercicios y 4 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 136 Press por encima de la cabeza con giro y banda | VERTICAL_PUSH · shoulders | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |
| 114 Jalón con agarre cerrado | VERTICAL_PULL · back | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |

**#16 · R2_A · O20 · 2026-11-04 · FULL_BODY** · pedido 45 min · estimada 1068 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 6 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1096 Flexión | HORIZONTAL_PUSH · chest | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |
| 116 Jalón sentado con banda anclada en alto | VERTICAL_PULL · back | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |

**#19 · R1_B · O01 · 2026-11-04 · FULL_BODY** · pedido 45 min · estimada 798 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 5 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 739 Press de hombro sentado con mancuerna | VERTICAL_PUSH · shoulders | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 503 Dead bug | CORE_STABILITY · waist | SETS_REPS | 2 | 13 | — | 90 s | 78 s | 90 s |

**#24 · R2_B · O05 · 2026-11-07 · LOWER_BODY** · pedido 40 min · estimada 798 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 5 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 878 Marcha en puente de glúteos | HIP_EXTENSION · upper legs | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 503 Dead bug | CORE_STABILITY · waist | SETS_REPS | 2 | 13 | — | 90 s | 78 s | 90 s |

**#25 · R2_B · O07 · 2026-11-02 · UPPER_BODY** · pedido 50 min · estimada 696 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 4 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1097 Flexión en pared | HORIZONTAL_PUSH · chest | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |
| 114 Jalón con agarre cerrado | VERTICAL_PULL · back | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |

**#27 · R2_B · O07 · 2026-11-05 · UPPER_BODY** · pedido 50 min · estimada 696 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 4 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1155 Press de pecho sentado con banda | HORIZONTAL_PUSH · chest | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |
| 119 Remo sentado a una mano con giro | HORIZONTAL_PULL · back | SETS_REPS | 2 | 8 | — | 120 s | 48 s | 120 s |

**#29 · R2_B · O13 · 2026-11-02 · FULL_BODY** · pedido 60 min · estimada 798 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 5 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1098 Flexión en pared versión 2 | HORIZONTAL_PUSH · chest | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 503 Dead bug | CORE_STABILITY · waist | SETS_REPS | 2 | 13 | — | 90 s | 78 s | 90 s |

**#31 · R2_B · O13 · 2026-11-06 · FULL_BODY** · pedido 60 min · estimada 798 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 1 · motivo del oráculo: «QINS 2 ejercicios y 5 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1097 Flexión en pared | HORIZONTAL_PUSH · chest | SETS_REPS | 3 | 10 | — | 90 s | 90 s | 180 s |
| 1101 Inclinación pélvica | TRUNK_FLEXION · waist | SETS_REPS | 2 | 13 | — | 90 s | 78 s | 90 s |

**#32 · R2_B · O20 · 2026-11-02 · FULL_BODY** · pedido 45 min · estimada 1068 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 2 · motivo del oráculo: «QINS 2 ejercicios y 6 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1155 Press de pecho sentado con banda | HORIZONTAL_PUSH · chest | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |
| 116 Jalón sentado con banda anclada en alto | VERTICAL_PULL · back | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |

**#34 · R2_B · O20 · 2026-11-06 · FULL_BODY** · pedido 45 min · estimada 1068 s = 300 s calentamiento + trabajo + descansos + 60 s transición · plan publicado en el intento 2 · motivo del oráculo: «QINS 2 ejercicios y 6 series» (umbral: ≥ 3 ejercicios y ≥ 6 series)

| Ejercicio | Patrón · zona | Tipo | Series | Reps | Seg./serie | Descanso | Trabajo | Descansos |
|---|---|---|---|---|---|---|---|---|
| 1096 Flexión | HORIZONTAL_PUSH · chest | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |
| 114 Jalón con agarre cerrado | VERTICAL_PULL · back | SETS_REPS | 3 | 6 | — | 150 s | 54 s | 300 s |

