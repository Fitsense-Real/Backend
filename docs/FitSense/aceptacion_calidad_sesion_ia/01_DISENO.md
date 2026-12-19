# 01 · V28: CalidadDosis como criterio de aceptación de las propuestas de la IA

Fecha: 17/12/2026. Rama `calidad/aceptacion-ia-calidad-dosis`, desde `generation` `7de50769`.
Origen: la auditoría de los casos A1/QINS de la etapa 1 (`docs/FitSense/modelo_sustituto/10_AUDITORIA_QINS.md`, PR #120).

**Estado: implementado y apagado (`OFF`) por omisión. No se activa en ningún entorno con esta PR.**

## 1. Qué autoriza la orden y cómo se cumple

| Punto de la orden | Cómo queda |
|---|---|
| Reutilizar `CalidadDosis` como criterio de aceptación de los planes de la IA | `AceptacionCalidadSesionIA` llama a `CalidadDosis.evaluar` y usa su clase de sesión. No recalcula nada. |
| Mantener V20 desactivado según PLAN-REV-2.0 | Sin cambios en V20 ni en `PlanningPolicy`: `REV2.pisoV20()` sigue en `false`. La prueba `rev2SinPisoV20` lo fija. |
| Rechazar las propuestas `INSUFICIENTE` y pedir su corrección con el reintento existente | En `ENFORCE`, cada sesión `INSUFICIENTE` no exenta produce un motivo `V28` en la misma `InvalidPlanDraftException` del validador. El bucle de la IA de siempre la reintenta (3 intentos, `AiRetryFeedback`). Si la IA no corrige, publica el motor de reglas. |
| No duplicar la lógica de `CalidadDosis` | La definición de «ejercicio de trabajo» se extrajo a `CalidadDosis.esTrabajo`. La usan `evaluar` y el recuento de disponibilidad. Las cifras son `CalidadDosis.MIN_EJERCICIOS` (3) y `MIN_SERIES_EFECTIVAS` (6). |
| Mantener sin cambios los criterios del oráculo | No se toca el oráculo v1.4, ni su QINS, ni sus umbrales. |
| Excepciones por seguridad, dolor, restricciones físicas y reducción durante la adaptación | Ver §3. |
| No aumentar artificialmente el volumen | El mínimo de ejercicios no se alcanza subiendo series: 2 ejercicios con 10 series siguen siendo `INSUFICIENTE`. El motivo pide añadir un ejercicio de trabajo del enfoque y prohíbe expresamente subir series, repeticiones o descansos. Los techos existentes (V4, V19, V24, V26) siguen igual. |
| Mantener M1/M3 y todos los validadores existentes | No se toca el prompt, ni el contexto enviado a la IA, ni ningún validador. `PlanDraftValidator.validate` se sigue llamando en cada intento. V28 se suma a sus motivos, no los sustituye. Integra sin conflictos con #119 (integración local verificada, §5). |
| Criterio técnico, no prescripción profesional | Ver §4. |
| No activar en producción hasta validar | `fitsense.ai.acceptance.session-quality=${FITSENSE_AI_SESSION_QUALITY:OFF}`. Un valor ausente o mal escrito también es `OFF`. |

## 2. Dónde actúa (y dónde no)

Actúa **solo** en el paso de aceptación de la propuesta de la IA, dentro de `PlanGenerationPipeline.run`. Ahí se sustituyó `validator.validate(...)` por `validarPropuestaIA(...)`, que hace lo siguiente:

1. si el modo no es `OFF`, evalúa la propuesta con `AceptacionCalidadSesionIA.evaluar`;
2. llama al validador como siempre;
3. en `ENFORCE`, junta los motivos del validador y los de V28 en una sola excepción. Así el reintento recibe todos a la vez;
4. en `OBSERVE`, no rechaza: deja `CALIDAD_SESION_IA … modo=OBSERVE insuficientes=N (no rechaza)` en WARN;
5. **fallo cerrado** (verificación previa del 17/12/2026, [05](05_VERIFICACION_PREVIA.md)): si V28 no puede verificar la propuesta (error interno del criterio, borrador sin datos o mal formado, clasificación incompleta), en `ENFORCE` la propuesta **se rechaza** con el motivo `V28: no se pudo comprobar la calidad técnica…` y sigue el reintento de siempre. Si nunca se puede verificar, publica el motor de reglas. Un error interno no puede aceptar en silencio una sesión insuficiente. En `OBSERVE` solo se registra (`no_verificable=…`); el error interno, además, en ERROR.

No actúa en:

- **el motor de reglas** (el respaldo y la generación sin IA), que no produce sesiones `INSUFICIENTE` por construcción (0 de 197 en la etapa 1);
- **la regeneración determinista** ni la **reparación de seguridad** de planes publicados;
- **la adaptación** de sesiones concretas (`SessionFix`), que tiene su propio camino. Su contexto, además, siempre lleva una orden de reducción (§3);
- **las políticas con piso de V20** (la histórica `PLAN-HIST-1`): ahí la duración mínima ya la exige V20.

Un rechazo de V28 es un `InvalidPlanDraftException`: **no cuenta para el cortacircuitos**, igual que cualquier otro rechazo de validación. No es una caída del proveedor.

## 3. Excepciones

| Excepción autorizada | Mecanismo | Registro |
|---|---|---|
| Políticas de reducción durante la adaptación | No aplica si el contexto trae una orden de reducción: volumen objetivo **a la baja** (`isActive` con porcentaje negativo), adaptación localizada (`adapta`), minutos o días forzados, o cualquier tipo de ajuste distinto de `NONE` (`REDUCE_VOLUME`, `REDUCE_DURATION`, `REDUCE_DAYS`, `LOWER_DIFFICULTY`, `LOWER_LOAD`). Mismo criterio que V20 ya seguía con orden de volumen: manda la reducción. | `noAplica=ORDEN_DE_REDUCCION` |
| Seguridad, dolor y restricciones físicas | **Excepción de disponibilidad por sesión**: si el conjunto elegible ofrece al enfoque de la sesión menos de 3 ejercicios de trabajo, la sesión se acepta aunque sea `INSUFICIENTE`. Ese conjunto ya viene filtrado por las exclusiones de seguridad (impacto, suelo, carga axial, rodillas, colgarse, por encima de la cabeza, inversión, suspensión), la memoria de dolor, los bloqueos, la edad y el material. Si no llega a 3 **y la sesión ya usa todos ellos**, ninguna propuesta puede cumplir el mínimo sin saltarse una restricción o inflar series. Si queda alguno elegible sin usar, no hay exención: se pide añadirlo. El cardio cuenta en cualquier enfoque, como en `CalidadDosis` (ningún validador lo ata a la zona). | INFO `CALIDAD_SESION_IA … exentas=[… (DISPONIBILIDAD)]` |
| ~~Propuesta mal formada~~ | **No es una excepción** (corregido en la verificación previa): lo que no se puede evaluar se devuelve como `noEvaluable` y `ENFORCE` lo rechaza (fallo cerrado, §2.5). | WARN `no_verificable=BORRADOR_MALFORMADO (rechaza)` |

No se añadió ninguna excepción «por criterio de la IA»: la IA no puede justificar una sesión corta por su cuenta. Las excepciones salen del contexto que el backend ya calculó.

## 4. Es un criterio técnico de calidad, no una prescripción

Las cifras (3 ejercicios de trabajo y 6 series efectivas) son las de `CalidadDosis`, marcadas [HP][PRO]: hipótesis pendientes de validación profesional. En esta PR se usan **como criterio técnico de calidad de la propuesta de un modelo**, no como prescripción universal. Lo que el criterio dice es que una sesión de 40–60 minutos pedidos con 2 ejercicios y 4–6 series indica que el modelo no aprovechó lo que tenía disponible. No dice que 3 y 6 sean la dosis correcta para cualquier persona. Por eso:

- no se aplica al motor de reglas, cuya dosis decide la política de capacidades;
- no se aplica cuando el contexto pide reducir;
- exime cuando el entorno elegible no permite más;
- el oráculo no cambia, y su QINS sigue siendo una medida de evaluación, no un requisito de producto.

Cualquier uso como prescripción (por ejemplo, exigirlo también al motor de reglas o bajarlo para perfiles concretos) requiere la validación profesional pendiente.

## 5. Configuración y activación

| Propiedad | Variable | Valores | Por omisión |
|---|---|---|---|
| `fitsense.ai.acceptance.session-quality` | `FITSENSE_AI_SESSION_QUALITY` | `OFF`, `OBSERVE`, `ENFORCE` (mayúsculas o minúsculas) | `OFF` |

Al arrancar, el pipeline deja en el log: `Aceptacion de propuestas de la IA: criterio de calidad de sesion (V28, CalidadDosis) en modo OFF`.

Secuencia propuesta, **ninguna de estas activaciones se hace en esta PR**:

1. reevaluación con Luna (documento 04), con autorización de gasto;
2. staging en `OBSERVE` para medir sin efecto;
3. staging en `ENFORCE`;
4. producción, solo con la aprobación expresa correspondiente.

Para volver atrás basta con `OFF`, sin despliegue de código ni migración.

## 6. Ficheros

| Fichero | Cambio |
|---|---|
| `planning/domain/services/AceptacionCalidadSesionIA.java` | Nuevo: modos, evaluación, excepciones y mensaje V28 |
| `planning/domain/services/CalidadDosis.java` | Extrae `esTrabajo` (misma clasificación) y añade `trabajoElegible` |
| `planning/application/internal/commandservices/PlanGenerationPipeline.java` | `validarPropuestaIA` en el bucle de la IA; propiedad y constructores (los de prueba anteriores quedan en `OFF`) |
| `src/main/resources/application.properties` | Propiedad con `OFF` por omisión |
| `orchestation/EvaluacionK20IT.java` (prueba) | Host de la API de Replicate configurable para la reproducción local (por omisión, el real); registra el modo de V28 en la configuración |
| `AceptacionCalidadSesionIATest`, `PlanGenerationPipelineCalidadSesionIATest` | Pruebas nuevas (documento 03) |

No hay migraciones, ni cambios de contrato con Mobile, ni de prompt, ni de oráculo.
