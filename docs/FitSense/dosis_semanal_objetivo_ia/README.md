# V29 · Dosis semanal objetivo de las propuestas de la IA, cuando es factible

Fecha: 23/12/2026. **Ninguna llamada a Replicate ni a otro proveedor: coste 0.** Nada desplegado; Railway y producción sin tocar.

## 1. Problema

Con `PLAN-REV-2.0`, `sessionMinutes` es un **máximo** y el contenido lo decide la dosis de `DosisSemanalPolicy`.

- El motor de reglas llena hasta el objetivo semanal cuando el tiempo lo permite (`ControlVolumen`).
- A la propuesta de la IA **nada le exige ese objetivo**. V28 solo impide sesiones `INSUFICIENTE`.
- Las sesiones de 45–60 min pedidos terminaban en 21–23 min (`cierre_tecnico_integral/10_VALIDACION_INTEGRAL_SINTETICA.md` §5.2).

Línea base de la etapa 1, con gpt-5.6-luna grabado y `CalidadDosis` de cada plan (`evidencia/linea_base_etapa1_dosis.json`):

| Planes de generación | `DOSIS_LIMITADA` | Grupos bajo objetivo más frecuentes | Aeróbico bajo |
|---|---|---|---|
| IA: 38 | **36 (95 %)** | shoulders 32, back 24, upper arms 13, chest 10 | 19 |
| Motor de reglas: 2 | 0 | — | 0 |

## 2. Qué hace V29 (y qué no)

| Aspecto | Decisión |
|---|---|
| Activación | `fitsense.ai.acceptance.weekly-dose=${FITSENSE_AI_WEEKLY_DOSE:OFF}`. Admite `OFF`, `OBSERVE` y `ENFORCE`. Un valor ausente o mal escrito es `OFF`, con un WARN al arrancar. **Por omisión no evalúa nada.** |
| Qué mide | Reutiliza `CalidadDosis.evaluar`: los grupos grandes bajo el objetivo de `DosisSemanalPolicy` y los minutos aeróbicos. **No cambia ningún objetivo, techo ni validador.** |
| Factibilidad | Un grupo solo se exige si lo alcanza un **testigo**: el borrador del motor de reglas para el mismo contexto. El testigo solo cuenta si pasa el validador completo (V1–V27). Así demuestra que el objetivo cabe en los mismos días, minutos máximos (V4 ≤ 100 %), techos (V19, V24, V26), material, restricciones de seguridad y conjunto elegible. Lo que el testigo tampoco alcanza se registra como `no_factibles` y **no se exige**. Sin testigo válido no se exige nada. |
| Dónde no aplica | Mismas excepciones que V28 (`AceptacionCalidadSesionIA.ordenDeReduccion`, una sola definición): la política histórica, cualquier orden de reducción, la adaptación localizada, los minutos o días forzados y un tipo de ajuste distinto de NONE. Tampoco aplica a los grupos que ninguna sesión admite: `CalidadDosis` ya los aparta. Solo se aplica a la propuesta de la IA en la generación (`PlanGenerationPipeline.validarPropuestaIA`). |
| `ENFORCE` | Rechaza con el reintento de siempre y suma sus motivos a los de V28 y del validador. El mensaje pide llegar **al** objetivo, nunca más. También recuerda el techo por sesión y semana, `constraints.max_colocaciones_dia` y los minutos, y pide no quitar trabajo de otros grupos. Si la IA no corrige, publica el motor de reglas. |
| Fallo cerrado | Si la propuesta no se puede evaluar (sin datos o mal formada) o el criterio lanza, `ENFORCE` la rechaza con `V29: no se pudo comprobar…`. |
| `OBSERVE` | No rechaza. Registra `DOSIS_SEMANAL_IA user= semana= intento= exigibles=[…] no_factibles=[…]`. El testigo se calcula una vez por generación, en local y sin red, y solo si la propuesta queda bajo objetivo. |

Código: `domain/services/AceptacionDosisSemanalIA.java` y `PlanGenerationPipeline` (`TestigoDosis`, `motivosV29`). Pruebas: `AceptacionDosisSemanalIATest` (11) y `PlanGenerationPipelineDosisSemanalIATest` (10).

## 3. Validación sin coste: replay de las propuestas grabadas

**Método.** Es el replay de `aceptacion_calidad_sesion_ia/02_REPRODUCCION_QINS.md`, sin red y con credencial de marcador. Se reprodujeron las 4 celdas del brazo B de la etapa 1 sobre esta rama (generation + V29), con V28 en OFF para aislar V29:

- R1_B_G y R2_B_G: O01, O04, O05, O06, O07, O08, O13, O14.
- R1_B_P y R2_B_P: O19 y O20, con progresión.

En total son 20 generaciones de semana 1.

- **OBSERVE**: las 42 predicciones se sirvieron `EXACTO`, porque los prompts de generation son byte a byte los grabados. Los **20/20 planes de semana 1 son idénticos** a la etapa 1, así que V29 en OBSERVE no cambia nada.
- **ENFORCE**: es el peor caso. Un reintento nuevo recibe `REPITE_ANTERIOR`, es decir, la misma propuesta rechazada, porque la IA no corrige. `CONTINUACION_GRABADA` sirve la respuesta real del modelo a un reintento grabado. Los `NO_GRABADA` (7) son todos de semanas 2–3: son adaptaciones de un plan de semana 1 que ya cambió, un artefacto del replay que no afecta a la generación.

Guiones: `evidencia/todas_v29.sh`, `correr_replay.sh` (el de la reproducción, con `MODO29`) y `analizar_v29.py`. Resultados en `evidencia/analisis_v29.json` y `evidencia/observaciones/`.

### 3.1 Resultado

| Semana 1, 20 generaciones | OBSERVE (= grabado) | ENFORCE (peor caso) |
|---|---|---|
| `DOSIS_OBJETIVO` | **2 / 20** | **12 / 20** |
| `DOSIS_LIMITADA` con un déficit **factible** (el testigo lo alcanza) | 13 | **0** |
| `DOSIS_LIMITADA` solo por déficits **no factibles** | 5 | 8 |
| Origen publicado | IA 20 | IA 7, motor de reglas 13 (tras 3 intentos rechazados) |
| Sesiones dentro de V4 (≤ 100 % de los minutos pedidos) | todas (máx. 99,2 %) | todas (máx. 99,2 %) |
| Mediana de % de minutos pedidos por sesión | 55,1 % | 76,2 % |
| Predicciones de semana 1 | 29 | 50 (+21; +72 %) |
| Oráculo integral v1.5, sin cambios: FALLO | 5 (sesiones QINS de 2 ejercicios; V28 en OFF) | **0** |
| Oráculo v1.5: REQUIERE REVISIÓN (A1) | 10 | 14 |

Matrices en `evidencia/oraculo_v1_5/`.

Lectura:

- **Garantía.** Con ENFORCE, ningún plan publicado queda por debajo de un objetivo que el contexto permite alcanzar, ni siquiera si la IA no corrige nunca. Lo que queda en `DOSIS_LIMITADA` es exactamente lo que el testigo tampoco alcanza con los mismos límites:
  - O05: back, chest, shoulders y upper arms.
  - O06 y O19: back, shoulders y aeróbico.
  - O08: solo el aeróbico, 18 de 30 min.
- **Los minutos siguen siendo un máximo.** Ninguna sesión supera el 100 % y la mediana sube del 55 % al 76 %.
- **Seguridad y adaptaciones intactas.** Ninguna excepción cambia: V29 no aplica con órdenes de reducción ni adaptaciones. Las semanas 2–4 siguen el ciclo de siempre.
- **Revisión.** Las revisiones `E2 dosis de espalda u hombro solo de ejercicios no demostrados` pasan de 1 a 6 (O05, O08 y O13 en las dos ejecuciones). Para cerrar back/shoulders, el motor de reglas usa ejercicios del catálogo sin demostración: es una revisión de catálogo, no un fallo. Las revisiones `E4/E7 nombre o instrucciones` ya existían con el plan grabado.

### 3.2 Lo que el replay NO puede decir

- **Si Luna corrige con el mensaje V29.** En el peor caso medido, 13 de 20 semanas pasan al motor de reglas. Con una IA que corrige serían menos, pero medirlo requiere predicciones reales, es decir, **una evaluación pagada no autorizada**.
- **Coste y latencia reales.** Hasta 2 predicciones más por generación con déficit factible. En el replay, 29 → 50 predicciones de semana 1, la cota superior. Cada una añade su latencia de Luna. Con el presupuesto total desactivado por omisión (`fitsense.ai.generate.total-budget-seconds=0`), la generación puede alargarse esas dos predicciones.

## 4. Camino de activación propuesto (nada activado)

1. **Staging en OBSERVE** (`FITSENSE_AI_WEEKLY_DOSE=OBSERVE`): sin coste añadido, porque el testigo es local, y sin cambiar planes. Mide `exigibles` y `no_factibles` reales con `DOSIS_SEMANAL_IA`.
2. **Evaluación pareada pagada** de OFF frente a ENFORCE con Luna sobre las mismas celdas: tasa de corrección, coste y latencia. Requiere autorización. Cota con la tarifa observada: unas 50 predicciones de semana 1 por par de celdas, del orden de la evaluación B′.
3. Solo con esos datos, decidir ENFORCE. Si la tasa de corrección es baja, la palanca que falta es que el prompt **conozca** el objetivo por grupo. Hoy no viaja en `PlanInputSnapshot`. Añadirlo cambia la entrada de la IA (`AiInputAllowlist`, versión de prompt) y exige su propia evaluación. **No se ha implementado.**

## 5. Regresión

Local, sobre esta rama con generation al día (`e8cc003c`, incluye #139), `./mvnw -Pintegration verify`: unitarias **1925, 0 fallos** (1 omitida); integración **1054, 0 fallos** (72 omitidas); BUILD SUCCESS. Con V29 en OFF por omisión, el resto del comportamiento no cambia: los planes del replay en OBSERVE son idénticos a la etapa 1 (§3).
