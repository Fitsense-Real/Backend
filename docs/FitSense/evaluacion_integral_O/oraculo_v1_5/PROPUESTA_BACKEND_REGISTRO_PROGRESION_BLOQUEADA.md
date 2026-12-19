# Propuesta (no implementada): registrar en el backend las progresiones sin paso factible

**Estado:** solo propuesta. **No se ha modificado código.** Para implementarla hace falta una autorización explícita y una PR separada.
**Restricciones que respeta:** no cambia ninguna política (límite del 5 %, `recovery_step_pct`, techo 1,10, reincorporación 1(a), dolor, V28), no cambia el plan publicado, no añade migraciones y no envía datos personales.

## 1. Problema

Cuando una sesión cumple las dos semanas y el backend no da ningún paso de progresión, **no queda ningún registro del motivo**. Ya lo señalaban `auditoria_activacion_ia/02 §3` y `aceptacion_calidad_sesion_ia/07`, punto 4.

| Caso | ¿Hay registro hoy? | Dónde |
|---|---|---|
| Hay candidato y se publica | Sí | `conservation_report.pasos` (V34) |
| Hay candidato, pero el validador lo rechaza | Sí | `conservation_report.pasos_bloqueados` (`AdaptedWeekCommandService`, `conPasoBloqueado`) |
| **No hay ningún candidato** | **No** | `ProgresionResolver.deLaSesion` devuelve `List.of()` sin decir por qué |

El oráculo tiene que **inferir** ese tercer caso. v1.5 lo hace con una cota independiente del rango de dosis. Así demuestra los bloqueos por el 5 %, por el techo o por el 10 % de recuperación: O19 de B′ y 13 perfiles más. Pero **no puede** demostrar los casos en que el backend no reconoce un rango (por ejemplo GRA R1 O19, sesiones 115 y 118: dosis 2×6 frente a la 4D exacta 3×6). Esos ciclos se quedan como «no hubo paso ni bloqueo registrado» (ver `README.md` §3.3).

## 2. Qué se propone

Que el backend **registre, sin cambiar ninguna decisión**, por qué una sesión que cumplía las condiciones no produjo ningún candidato.

### 2.1 Datos: un campo nuevo en el informe V32 (aditivo)

En `ConservationReport` se añade `List<ProgresionSinPaso> progresionSinPaso`, que el `JsonSupport` en SNAKE_CASE serializa como `progresion_sin_paso`.
- **Por defecto es una lista vacía.** Los informes antiguos sin el campo se siguen leyendo igual.
- **No hay migración:** `plan_adaptation_attempts.conservation_report` ya es JSONB (V32).

```json
"progresion_sin_paso": [
  {
    "sesion_origen": 102,
    "motivo_sesion": "SIN_CANDIDATO",
    "volumen": 42, "volumen_base": 42, "techo": 46,
    "limite_progresion_pct": 5.0, "limite_recuperacion_pct": 10.0,
    "ejercicios": [
      {"exercise_id": 1097, "motivo": "PASO_SUPERA_LIMITE", "dosis": "3x6", "paso": "+1 rep", "delta": 3, "pct_sesion": 7.14},
      {"exercise_id": 1054, "motivo": "NO_SETS_REPS"}
    ]
  }
]
```

Se usan solo identificadores y números. No van nombres, correos ni texto libre del usuario.

### 2.2 Motivos (enumeración cerrada)

**Motivos por ejercicio** (en `progresiones()`, uno por ejercicio examinado):

| Motivo | Condición actual en el código | ¿Lo puede verificar el oráculo? |
|---|---|---|
| `NO_SETS_REPS` | `prescriptionType != SETS_REPS` o `plannedReps == null` | Sí (tipo de prescripción) |
| `SIN_RANGO` | `rango(e, c, ctx) == null`: dosis base no reconocida, objetivo no gobernado o reps por debajo de la base | Parcialmente: comprueba que la dosis no es la exacta de su clase |
| `RANGO_AGOTADO` | `plannedReps >= repsMax` y `series >= seriesMax` | Sí, con `repsMax`/`seriesMax` declarados |
| `DOSIS_NO_ADMITIDA` | `!rango.admite(n)` | Parcialmente |
| `PASO_SUPERA_LIMITE` | `pctSesion > pasoOrdinarioPct` («no se fuerza») | **Sí**: recalcula Δ/V |
| `SUPERA_TECHO` | `nv > tope` con `tope == techo` | **Sí**: recalcula ⌊1,10 × V_base⌋ |
| `SUPERA_TECHO_CON_RESERVA` | `nv > tope` con `tope == techo − V_ret` (reserva PENDIENTE) | Sí |

**Motivos por sesión** (en `deLaSesion`, solo **después** de que `cumple(...)` sea verdadero):

| Motivo | Condición actual |
|---|---|
| `SEMANAS_NO_PERFECTAS` | `!dosSemanasPerfectas(...)`: la progresión ordinaria exige el 100 % real; la recuperación y la reincorporación no |
| `RECUPERACION_SUPERA_LIMITE` | `referencia != null` y `recuperacion(...)` vacía, con el Δ/V del paso mínimo |
| `REINCORPORACION_SIN_PROGRESION_PREVIA` | `pasosTrasRetirada(linaje) == 0`: regla 1(a), que impide saltarse el 5 % reincorporando |
| `REINCORPORACION_SUPERA_TECHO` | `v + vRet > techo` |
| `RESERVA_EN_ESPERA_DE_TIEMPO` | `minutosCon(...) > M` vigente |
| `SIN_CANDIDATO` | Ninguna vía produjo un candidato. Agrupa los motivos por ejercicio |
| `NO_PRIORITARIO` | Hubo candidato, pero se publicó el de otra sesión (un paso por ciclo) |
| `LINAJE_NO_LEGIBLE` | Se capturó un `RuntimeException` en `candidatos(...)`. Hoy solo va al log |

Si la sesión no cumple las dos semanas, **no se registra nada**: no se esperaba progresión. Tampoco cuando hay vuelta atrás por fatiga, que ya tiene su propio registro.

### 2.3 Dónde se escribe

1. **`ProgresionResolver.candidatos(...)`** devolverá un resultado con dos partes: `candidatos` (la misma lista y el mismo orden de hoy) y `sinPaso`. Así `deLaSesion` y `progresiones` anotan el motivo en cada `continue` y en cada `return List.of()` posterior a `cumple`. Para no tocar a los demás llamadores, se puede mantener una sobrecarga con la firma actual.
2. **`AdaptedWeekCommandService`** (líneas 289–325) añade `sinPaso` al informe en las tres salidas: sin candidatos, paso publicado y todos bloqueados, igual que hoy hace con `conPasoBloqueado`. Las sesiones cuyo candidato perdió la prioridad se marcan como `NO_PRIORITARIO`.
3. **`ConservationReport`** gana el campo y un método `conProgresionSinPaso(...)`, inmutable como `conPasoBloqueado`.

### 2.4 Garantía de que no cambia el comportamiento

- La lista de candidatos, su orden, el paso elegido y la semana publicada **no dependen** del diagnóstico: se calculan exactamente igual que hoy.
- El campo es solo de escritura. Ningún validador, prompt ni decisión lo lee.
- No se toca ningún parámetro ni ninguna constante: `TECHO`, `REPS_EXTRA`, `progression_increase_pct`, `recovery_step_pct`.

## 3. Pruebas propuestas

| Tipo | Caso |
|---|---|
| Unitarias de `ProgresionResolver` | Una por motivo, con su condición mínima. Ejemplos: 3×6 con V = 42 da `PASO_SUPERA_LIMITE` con pct 7,14; V = 84 con techo 85 da `SUPERA_TECHO`; 2×6 con exacta 3×6 da `SIN_RANGO`; reincorporación sin progresión previa da `REINCORPORACION_SIN_PROGRESION_PREVIA` |
| Negativas | Sesión que no cumple las dos semanas: lista vacía. Sesión con paso publicado: no aparece en `sinPaso` |
| **Equivalencia** | Con y sin el diagnóstico, para el mismo contexto, la semana publicada, `pasos` y `pasos_bloqueados` son **idénticos**. Se repite sobre los perfiles del bloque P (O15–O20) del arnés `EvaluacionK20IT` |
| Compatibilidad | Un informe V32 antiguo, sin `progresion_sin_paso`, se deserializa con la lista vacía |
| Regresión | `./mvnw verify -Pintegration` completo |
| Oráculo | Corrida determinista del bloque P: cada nota «no hubo paso ni bloqueo» de v1.5 debe tener un `progresion_sin_paso` con motivo |

## 4. Cómo lo consumiría el oráculo (v1.6, también por autorizar)

- Un motivo registrado **se verifica, no se cree**. `PASO_SUPERA_LIMITE`, `SUPERA_TECHO`, `RECUPERACION_SUPERA_LIMITE` y `REINCORPORACION_*` se recalculan con los datos. Si el motivo declarado contradice los datos, es FALLO.
- `SIN_RANGO`, `RANGO_AGOTADO` y `DOSIS_NO_ADMITIDA` solo se aceptan si la dosis observada es coherente con lo declarado. Por ejemplo, para `SIN_RANGO`, que no sea la exacta de su clase.
- La clase `BLOQUEO_REGISTRADO_POR_EL_BACKEND` de v1.5, que hoy solo cubre `pasos_bloqueados`, se extendería a estos ciclos. Las corridas anteriores a este cambio se siguen evaluando con la inferencia de v1.5.

## 5. Coste, riesgo y alcance

- **Coste:** 0. No hay llamadas a la IA; es lógica local.
- **Tamaño:** unas pocas entradas por sesión y ciclo, como mucho una por ejercicio, dentro del JSONB existente.
- **Riesgo:** bajo, porque solo registra. El riesgo principal es desviarse del orden de evaluación actual al refactorizar `candidatos`; lo cubre la prueba de equivalencia.
- **Fuera de alcance:** cambiar las reglas de progresión, mostrar el motivo al usuario o enviarlo al prompt de la IA. Cualquiera de esas cosas necesitaría una decisión aparte.
