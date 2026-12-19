# V32 · registro de las progresiones sin paso (`progresion_sin_paso`)

**Fecha:** 19/12/2026. **Origen:** la propuesta `evaluacion_integral_O/oraculo_v1_5/PROPUESTA_BACKEND_REGISTRO_PROGRESION_BLOQUEADA.md` (PR del oráculo v1.5). La orden de cierre técnico, fase 4, autoriza implementarla.

**Restricción principal:** solo se registra. No cambia el límite del 5 % (`progression_increase_pct`), el 10 % de recuperación (`recovery_step_pct`), el techo de 1,10 × V_base, la reincorporación 1(a), el dolor, la seguridad ni V28. No se añade ninguna migración.

## 1. Qué cambia

| Pieza | Cambio |
|---|---|
| `ProgresionSinPaso` (nuevo, `domain/model/valueobjects`) | Un registro por sesión: `sesion_origen`, `motivo_sesion`, `motivos_previos`, `volumen`, `volumen_base`, `techo`, `limite_progresion_pct`, `limite_recuperacion_pct`, `pct_recuperacion_minimo` y `ejercicios[]`. Cada ejercicio lleva `exercise_id`, `motivo`, `dosis`, `paso`, `delta`, `pct_sesion`, `volumen_tras` y `tope`. Solo hay identificadores y números. |
| `ConservationReport` | Campo nuevo al final, `progresionSinPaso`, que se guarda en el JSONB como `progresion_sin_paso`. Por omisión es una lista vacía. El método `conProgresionSinPaso(...)` es inmutable. Los constructores anteriores se mantienen y `describe()` no cambia. |
| `ProgresionResolver` | `candidatos(...)` delega en `candidatosConDiagnostico(...).candidatos()` y devuelve la misma lista en el mismo orden. Mientras se buscan los candidatos, la clase `Diagnostico` anota el motivo de cada salida que viene después de `cumple(...)` y de cada `continue` de `progresiones(...)`. |
| `AdaptedWeekCommandService.continuidad` | Añade el registro en las tres salidas: sin candidatos, paso publicado y todos los pasos bloqueados. Si se publica el paso de otra sesión, las sesiones con candidato que no se llegaron a probar se marcan `NO_PRIORITARIO`. Las sesiones que se probaron ya figuran en `pasos_bloqueados`. Cuando la progresión está apagada y P-A1 deja activa solo la recuperación, solo se registran `RECUPERACION_SUPERA_LIMITE` y `LINAJE_NO_LEGIBLE`. |

Ningún validador, prompt ni regla lee el campo nuevo.

## 2. Motivos

**Por ejercicio:** `NO_SETS_REPS`, `SIN_RANGO`, `RANGO_AGOTADO`, `DOSIS_NO_ADMITIDA`, `PASO_SUPERA_LIMITE`, `SUPERA_TECHO` y `SUPERA_TECHO_CON_RESERVA`. Este último se usa cuando el tope es techo − V_ret con la reserva R2 PENDIENTE. El detalle que se guarda es el de la **última** búsqueda de progresión de la sesión, que es la que la dejó sin paso.

**Por sesión** (solo si `cumple(...)` es verdadero, es decir, si se esperaba progresión):

| Motivo | Cuándo |
|---|---|
| `SEMANAS_NO_PERFECTAS` | Las dos semanas no llegaron al 100 % real. |
| `RECUPERACION_SUPERA_LIMITE` | Había una reducción por recuperar y ningún paso cabía en `recovery_step_pct`. Se guarda el paso mínimo en `pct_recuperacion_minimo`. Tiene prioridad sobre `SEMANAS_NO_PERFECTAS`, porque la recuperación va primero. |
| `REINCORPORACION_SIN_PROGRESION_PREVIA` | Regla 1(a). |
| `REINCORPORACION_SUPERA_TECHO` | V + V_ret > techo. |
| `RESERVA_EN_ESPERA_DE_TIEMPO` | El retirado no cabe en la M vigente. |
| `SIN_CANDIDATO` | Ninguna vía produjo un candidato. El detalle está en `ejercicios`. |
| `NO_PRIORITARIO` | Hubo candidato, pero se publicó el de otra sesión. |
| `LINAJE_NO_LEGIBLE` | Se capturó un `RuntimeException`, que antes solo quedaba en el log. |

`motivos_previos` recoge los demás motivos de sesión que aparecieron en el mismo camino, por ejemplo `SEMANAS_NO_PERFECTAS` junto a un motivo de la reincorporación.

## 3. Pruebas

| Tipo | Prueba | Resultado |
|---|---|---|
| Unitarias | `ProgresionSinPasoTest` (21). Cubren los 7 motivos por ejercicio con su condición mínima (2×13 con V = 26 da `PASO_SUPERA_LIMITE` al 7,69 %), la prioridad de los motivos de sesión, `pasoMinimoDeRecuperacionPct` y la compatibilidad: un informe sin el campo se lee con la lista vacía, el campo se serializa en snake_case y los constructores y métodos `con*` lo conservan. | 21/21 |
| Integración | `ProgresionCienPorCienIT`, con 2 pruebas nuevas: con dos semanas al 100 %, cada sesión de la semana medida queda explicada por un paso, un bloqueo o `progresion_sin_paso`; con una semana entre el 80 % y el 99 %, se registra `SEMANAS_NO_PERFECTAS`. | 7/7 |
| **Equivalencia** | Se ejecutaron las mismas 6 ITs de progresión (34 pruebas) sobre `generation` 7de50769 sin el cambio y sobre la rama: `ProgresionIT`, `ProgresionReservaIT`, `ProgresionFactibilidadIT`, `RedisenoFatigaGmIT`, `ReparacionLinajeIT` y `O12DolorProgresionEncendidaIT`. Se compararon las 150 líneas de decisión: candidatos (`PROGRESION_CANDIDATOS`), pasos publicados (`PROGRESION usuario … sesion …`), bloqueos (`PROGRESION_BLOQUEADA`) y los volúmenes que imprime `ProgresionIT`. | **Idénticas** (SHA-256 `53748ff2…6f2b21` en los dos archivos de `evidencia/`) |
| Regresión | `./mvnw verify -Pintegration` completa (ver la PR). | — |

**Equivalencia con el bloque P de `EvaluacionK20IT`** (O15–O20, progresión encendida, modos `DETERMINISTA` y `SIMULADA`, gratuitos y sin red). Se ejecutó el 19/12/2026 sobre `generation` 028141cc, que ya incluye #122, y sobre la rama. Se comparan **todas** las tablas exportadas tras normalizar las marcas de tiempo y los UUID, y tras quitar `progresion_sin_paso` de `conservation_report` (`evidencia/k20_bloque_P/`):

| Modo | Filas comparadas | SHA-256 normalizado (base = rama) | `progresion_sin_paso` en la rama |
|---|---|---|---|
| DETERMINISTA | 6625 | `d781e14b6754…` = `d781e14b6754…` | 111 entradas en 60 informes: `SIN_CANDIDATO` 70 y `NO_PRIORITARIO` 41. Por ejercicio: `NO_SETS_REPS` 162, `SUPERA_TECHO` 102, `RANGO_AGOTADO` 85 y `PASO_SUPERA_LIMITE` 17 |
| SIMULADA | 5532 | `82e6ed709f91…` = `82e6ed709f91…` | 44 entradas en 37 informes: `NO_PRIORITARIO` 41 y `SIN_CANDIDATO` 3 |

Los planes, las sesiones, las adaptaciones y las métricas son **idénticos**. Lo único nuevo es el registro.

## 4. Lo que no hace

- No cambia ninguna regla, parámetro ni constante (`TECHO`, `REPS_EXTRA`, `progression_increase_pct`, `recovery_step_pct`).
- No muestra el motivo a la persona ni lo envía al prompt de la IA. Hacerlo necesitaría una decisión aparte.
- El oráculo v1.6, que verificaría los motivos registrados en vez de inferirlos, sigue siendo una propuesta por autorizar.
