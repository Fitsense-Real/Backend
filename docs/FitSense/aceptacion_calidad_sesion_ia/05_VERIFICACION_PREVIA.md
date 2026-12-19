# 05 · Verificación previa a la evaluación B' (17/12/2026)

La orden exigía cuatro comprobaciones antes de cualquier llamada pagada. Las cuatro se superaron. Dos de ellas **encontraron defectos**, que se corrigieron antes de seguir (commit `7a4f4bca`).

| # | Comprobación | Resultado |
|---|---|---|
| 0 | CI de #122 en verde | `verify -Pintegration` **success** en `0d3798fc` y en `7a4f4bca` (cabeza actual). PR *mergeable*, sin conflictos, sin fusionar |
| 1 | Integración de #119 y #122 en una rama temporal | `local/v28-integracion-119-122-temporal` = `7a4f4bca` + `0ca8e1d2` (#119) → `7435e82e`. Fusión limpia. **Solo local, no se publica** |
| 2 | Regresión completa sobre la combinación | `verify -Pintegration` en `7435e82e`: **BUILD SUCCESS** en 41:45 min. Unitarias **1748, 0 fallos**, 1 omitida. IT **1019, 0 fallos**, 72 omitidas (laboratorios opcionales) |
| 3 | Excepciones solo cuando están justificadas | Auditadas una a una (§1). **Dos se estrecharon** |
| 4 | Un error interno no acepta en silencio una sesión insuficiente en ENFORCE | **No se cumplía** (§2). Corregido: fallo cerrado |

## 1. Excepciones: auditoría

Para cada excepción se comprobó de dónde sale el dato en el código de producción y si puede activarse fuera del caso que la justifica.

| Excepción | ¿Puede eximir sin justificación? | Decisión |
|---|---|---|
| Política con piso V20 (`PLAN-HIST-1`) | No. La política nunca es `null`: `PlanGenerationContext` pone `HISTORICA` por omisión, y ahí V20 ya exige la duración. | Se mantiene |
| Tipo de ajuste ≠ `NONE` | No. `AdjustmentType` solo tiene tipos de reducción (`REDUCE_*`, `LOWER_*`). La progresión se expresa como `NONE`. | Se mantiene |
| Minutos o días forzados | No. `AdjustmentDecisionTable` solo los fija como reducción (`previous − reducción`, sesión más corta), y `sinAjustePorcentual` los deja en `null`. | Se mantiene |
| Adaptación localizada (`adapta`) | No en la práctica: las semanas adaptadas van por `AdaptedWeekCommandService` y `SessionFix`, no por `PlanGenerationPipeline`. Si una llegara, es una reducción autorizada. | Se mantiene |
| Volumen objetivo (`isActive`) | **En teoría sí.** `isActive()` solo significa `targetVolume != null`. Hoy `WeeklyCycleService.toAdjustment` solo lo envía junto a un tipo de reducción, pero nada impedía eximir un volumen objetivo al alza. | **Estrechada**: exime solo si `targetVolumeChangePct < 0` |
| Disponibilidad por sesión | **Sí.** Con menos de 3 ejercicios de trabajo elegibles para el enfoque eximía aunque la sesión usara 1 y quedara otro elegible sin usar. | **Estrechada**: exime solo si la sesión ya usa todos los elegibles |
| Borrador sin datos o mal formado | **Sí.** Se trataba como «no aplica» y decidía solo el validador. Una sesión nula se filtraba y el resto se evaluaba. | **Ya no es una excepción**: es `noEvaluable` y en ENFORCE se rechaza (§2) |

Un techo de dificultad (`maxDifficultyLevel`) sin orden de reducción **no** exime, y lo fija una prueba. Tampoco la IA puede justificar una sesión corta por su cuenta: todas las excepciones salen del contexto que calcula el backend.

## 2. Error interno de V28 en ENFORCE: fallo cerrado

**Antes:** `validarPropuestaIA` capturaba cualquier `RuntimeException` del criterio, la registraba en WARN y dejaba decidir al validador. El validador no conoce el mínimo de 3 ejercicios y 6 series, así que una propuesta con una sesión insuficiente **se publicaba como IA** si V28 fallaba por dentro. Pasaba lo mismo con un borrador «mal formado» que el validador aceptara.

**Ahora** (`AceptacionCalidadSesionIA`, `PlanGenerationPipeline.validarPropuestaIA`):

- `Evaluacion` separa `noAplica` (las excepciones justificadas de §1) de `noEvaluable`: `SIN_DATOS`, `BORRADOR_MALFORMADO` (también con una sesión o un ejercicio nulo) y `CLASIFICACION_INCOMPLETA` (la clasificación de `CalidadDosis` no tiene una entrada válida por sesión).
- En ENFORCE, un error interno o una propuesta `noEvaluable` **se rechaza** con `V28: no se pudo comprobar la calidad técnica de las sesiones de esta propuesta…`.
  - Sigue el reintento de siempre. Si nunca se puede verificar, publica el motor de reglas, que no produce sesiones insuficientes.
  - Registro: `CALIDAD_SESION_IA … no_verificable=… (rechaza)`, y además ERROR `error interno del criterio`.
- En OBSERVE solo se registra (`(no rechaza)`).
- Un valor del modo mal escrito sigue siendo OFF (no se activa nada por error), pero ahora se avisa en WARN al arrancar.

## 3. Pruebas añadidas

`AceptacionCalidadSesionIATest`: de 14 a 16 pruebas.
- Lo no evaluable no es una excepción: borrador nulo, ejercicio nulo y sesión nula junto a una insuficiente.
- Una progresión se evalúa (`NONE` con +10 %, volumen objetivo al alza, solo techo de dificultad).
- Con disponibilidad parcial no hay exención.

`PlanGenerationPipelineCalidadSesionIATest`: de 11 a 17 pruebas.
- Un error interno rechaza y el reintento corrige.
- Un error interno persistente acaba en el motor de reglas, nunca en la propuesta.
- Una propuesta no evaluable se rechaza aunque el validador la acepte.
- Con disponibilidad parcial no se exime.
- OBSERVE no rechaza ante un error.
- Un modo mal escrito avisa.

Junto con las del cortacircuitos, 43/43 en verde. Después vino la regresión completa de §0.

## 4. Simulacro sin coste del brazo B' sobre la integración

Antes de gastar se ejecutó el guion con `SOLO=B` contra el replay de la etapa 1, sobre `7435e82e`. Resultado:
- 4 grupos con BUILD SUCCESS y versión sin cambios;
- 20 generaciones, de ellas 5 con V28: exactamente las celdas QINS del brazo B en la etapa 1;
- 0 sesiones INSUFICIENTE publicadas y 0 infladas;
- `no_verificable` **0** veces: el fallo cerrado no se dispara en propuestas sanas;
- 50 llamadas, cota 8,43 USD: cabe en el tope de 11.

Evidencia: [`evidencia/reevaluacion_B/simulacro_previo_B.json`](evidencia/reevaluacion_B/simulacro_previo_B.json).

Con las cuatro comprobaciones superadas se ejecutó la evaluación B' autorizada: [06](06_EVALUACION_B_LUNA.md).
