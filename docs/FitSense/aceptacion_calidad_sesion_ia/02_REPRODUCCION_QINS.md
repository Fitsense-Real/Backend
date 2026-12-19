# 02 · Reproducción local de los 17 casos QINS (sin red y sin coste)

Fecha: 17/12/2026. **Ninguna llamada a Replicate ni a otro proveedor: coste 0.**

## 1. Método

Los 17 casos son las sesiones de semana 1 que la IA (gpt-5.6-luna, versión `243bda86…`) publicó en la etapa 1 con 2 ejercicios de trabajo y 4–6 series. Están repartidos en 10 celdas de 7 ejecuciones grabadas. Se reprodujeron con el **mismo arnés K20** de la etapa 1, contra un **servidor local** que devuelve las predicciones grabadas (`evidencia/servidor_replay.py`):

| Emparejamiento | Cuándo | Qué devuelve |
|---|---|---|
| `EXACTO` | El prompt coincide byte a byte con uno grabado | La salida grabada |
| `EQUIVALENTE_ORDEN` | Mismo contenido, salvo el orden de las listas del JSON (`available_exercises` sale de la base sin orden estable y cambia al ejecutar solo unos perfiles) | La salida grabada de ese prompt |
| `CONTINUACION_GRABADA` | Un reintento cuya «propuesta anterior» es la salida grabada del intento k | La salida grabada del intento k+1: lo que el modelo respondió de verdad a su reintento |
| `REPITE_ANTERIOR` | Un reintento nuevo (lo provoca V28) | **La misma propuesta rechazada**: el caso más desfavorable, en el que la IA no corrige |
| `NO_GRABADA` | Cualquier otro prompt | 503 (proveedor no disponible) |

Garantías de que no hubo red:

- La IA del backend y las consultas del arnés apuntan a `http://127.0.0.1:<puerto>`. Para eso, el host de la API de Replicate del arnés se hizo configurable (`-Dfitsense.evaluacion.k20.api-replicate`); por omisión sigue siendo el real.
- El proxy HTTPS de la JVM se apuntó a un puerto muerto (`127.0.0.1:9`).
- No había ninguna credencial real en el proceso: el token era un marcador.

Cada celda se ejecutó dos veces, con `FITSENSE_AI_SESSION_QUALITY=OFF` y con `ENFORCE`:

- brazo A (PR-1.7): `calidad/aceptacion-ia-calidad-dosis`;
- brazo B (PR-1.8): esa rama + #119 (`0ca8e1d2`), en una integración **local no publicada** (`3973c5d9`).

Guiones en `evidencia/`: `correr_replay.sh`, `todas.sh`, `comparar_replay.py`, `resumen_reproduccion.py`.

## 2. Resultado

| | OFF | ENFORCE |
|---|---|---|
| Celdas cuyo plan de semana 1 es **idéntico** al de la etapa 1 (origen, intentos, política, sesiones, ejercicios, series, repeticiones, duraciones y descansos) | **10 / 10** | 0 / 10 (por diseño) |
| Sesiones `INSUFICIENTE` publicadas | **17** (las de la etapa 1) | **0** |
| De las 17, rechazadas por V28 | — | **17 / 17** |
| Sesiones eximidas (excepción de disponibilidad) | — | 0 |
| Origen del plan publicado | IA en las 10 | Motor de reglas en las 10, tras 3 intentos de IA rechazados (`generation_attempts=4`) |
| `IA_ERROR_INESPERADO` / `IA_NO_INVOCADA` (cortacircuitos) en la generación | 0 / 0 | 0 / 0 |
| Oráculo v1.4 (sin cambios), A1 | FALLO en las 10 (17 hallazgos QINS) | APROBADO en 8; REQUIERE REVISIÓN en 2 (§4); **0 QINS** |

En las dos celdas en las que la etapa 1 publicó el **intento 2** (R2_A/O07 y R2_B/O20), el `CONTINUACION_GRABADA` sirvió esa misma propuesta y V28 la rechazó. Los 17 rechazos son, por tanto, sobre las propuestas que de verdad se publicaron.

### Las 17 sesiones

| Ejecución | Perfil | Fecha | Enfoque | Min. declarados | Ej. trabajo | Series efectivas | Clase (OFF = etapa 1) | V28 la rechaza en ENFORCE |
|---|---|---|---|---|---|---|---|---|
| R1_A | O01 | 2026-11-02 | FULL_BODY | 15 | 2 | 6 | INSUFICIENTE | SÍ (intento 1) |
| R1_A | O01 | 2026-11-04 | FULL_BODY | 15 | 2 | 6 | INSUFICIENTE | SÍ (intento 1) |
| R1_A | O01 | 2026-11-06 | FULL_BODY | 15 | 2 | 6 | INSUFICIENTE | SÍ (intento 1) |
| R1_A | O07 | 2026-11-02 | UPPER_BODY | 12 | 2 | 4 | INSUFICIENTE | SÍ (intento 1) |
| R1_A | O07 | 2026-11-05 | UPPER_BODY | 12 | 2 | 4 | INSUFICIENTE | SÍ (intento 1) |
| R1_A | O20 | 2026-11-06 | FULL_BODY | 15 | 2 | 5 | INSUFICIENTE | SÍ (intento 1) |
| R1_B | O01 | 2026-11-04 | FULL_BODY | 13 | 2 | 5 | INSUFICIENTE | SÍ (intento 1) |
| R2_A | O07 | 2026-11-02 | UPPER_BODY | 12 | 2 | 4 | INSUFICIENTE | SÍ (intento 2) |
| R2_A | O07 | 2026-11-05 | UPPER_BODY | 12 | 2 | 4 | INSUFICIENTE | SÍ (intento 2) |
| R2_A | O20 | 2026-11-04 | FULL_BODY | 18 | 2 | 6 | INSUFICIENTE | SÍ (intento 1) |
| R2_B | O05 | 2026-11-07 | LOWER_BODY | 13 | 2 | 5 | INSUFICIENTE | SÍ (intento 1) |
| R2_B | O07 | 2026-11-02 | UPPER_BODY | 12 | 2 | 4 | INSUFICIENTE | SÍ (intento 1) |
| R2_B | O07 | 2026-11-05 | UPPER_BODY | 12 | 2 | 4 | INSUFICIENTE | SÍ (intento 1) |
| R2_B | O13 | 2026-11-02 | FULL_BODY | 13 | 2 | 5 | INSUFICIENTE | SÍ (intento 1) |
| R2_B | O13 | 2026-11-06 | FULL_BODY | 13 | 2 | 5 | INSUFICIENTE | SÍ (intento 1) |
| R2_B | O20 | 2026-11-02 | FULL_BODY | 18 | 2 | 6 | INSUFICIENTE | SÍ (intento 2) |
| R2_B | O20 | 2026-11-06 | FULL_BODY | 18 | 2 | 6 | INSUFICIENTE | SÍ (intento 2) |

«Min. declarados» es `expected_duration_minutes` de la propuesta. Lo pedido por los perfiles es 40–60 min (ver 10_AUDITORIA_QINS.md de la PR #120).

### Plan publicado en ENFORCE (motor de reglas)

| Celda | Sesiones (enfoque · ej. trabajo · series efectivas · clase) |
|---|---|
| R1_A/O01, R1_B/O01 | FULL 6·18 COMPLETA · FULL 5·13 COMPLETA · FULL 5·14 COMPLETA |
| R1_A/O07, R2_A/O07, R2_B/O07 | UPPER 4·8 · LOWER 4·8 · UPPER 4·8 · LOWER 4·8, todas CORTA_RAZONABLE |
| R1_A/O20, R2_A/O20, R2_B/O20 | FULL 5·14 COMPLETA · FULL 4·12 COMPLETA · FULL 4·12 COMPLETA |
| R2_B/O05 | UPPER 6·15 · LOWER 6·14 · UPPER 6·15 · LOWER 6·14, todas COMPLETA |
| R2_B/O13 | FULL 7·18 COMPLETA · FULL 5·12 CORTA_RAZONABLE · FULL 5·12 CORTA_RAZONABLE |

## 3. El mensaje de corrección

El reintento lleva los motivos de V28 junto a los del validador (en R2_A/O07 el primer intento también tenía dos V24; en R2_B/O20, un V15). Extracto real (R1_B/O01, brazo PR-1.8):

```
INTENTO ANTERIOR RECHAZADO
Esta fue tu propuesta anterior:
{ [...] }

El backend la rechazo por estos motivos:
- V28: el entrenamiento del 2026-11-04 tiene 2 ejercicios de trabajo y 5 series efectivas, y el minimo tecnico de
  calidad de una sesion es 3 ejercicios de trabajo y 6 series efectivas (movilidad, estiramientos y complementos no
  cuentan). Anade un ejercicio de trabajo del enfoque FULL_BODY con la dosis de su clase y dentro de los techos. No
  subas series ni repeticiones de los que ya tiene ni alargues los descansos para llegar.
```

**M1/M3 se mantiene en los reintentos:** en el brazo PR-1.8, 0 de los 17 prompts (10 de ellos con V28) contienen `goal_text` o `health_notes`. En el brazo PR-1.7 aparecen, como en la etapa 1: ese brazo no lleva #119.

## 4. Lo que el oráculo marca en ENFORCE (sin ocultar)

R2_B/O05 y R2_B/O13 pasan de A1 = FALLO (QINS) a A1 = **REQUIERE REVISIÓN**. No es un fallo de V28. Es el criterio de revisión de catálogo E2 del oráculo, pendiente de revisión: «dosis de espalda u hombro solo de ejercicios no demostrados». Lo dispara el plan del motor de reglas. En OFF, O05 ya lo tenía, además del QINS. El criterio no se modificó ni se excluyó.

## 5. Límites de esta reproducción

- **No dice si Luna corrige la propuesta cuando recibe el motivo V28.** El servidor devuelve la misma propuesta rechazada (`REPITE_ANTERIOR`), así que en todas las celdas termina publicando el motor de reglas. Eso solo lo mide la reevaluación pagada (documento 04). Lo que sí demuestra es lo siguiente:
  - OFF no cambia nada;
  - ENFORCE rechaza exactamente las 17 sesiones, con el motivo correcto;
  - ninguna se exime indebidamente;
  - el reintento existente transporta el motivo;
  - el respaldo publica un plan sin sesiones insuficientes, sin errores y sin abrir el cortacircuitos.
- Solo se reproduce la **semana 1** de cada perfil. Los prompts de adaptación de semanas posteriores llevan identificadores de la base (`source_planned_workout_id`) que cambian al ejecutar solo unos perfiles, así que reciben `NO_GRABADA`. La adaptación está fuera del alcance de V28 (§2–3 del documento 01).
- `EQUIVALENTE_ORDEN` muestra que el orden de `available_exercises` en el prompt no es estable entre ejecuciones con distinto conjunto de usuarios. No afecta a V28. Se anota como observación para la reproducibilidad de las evaluaciones.
