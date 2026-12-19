# M1 + M3 — Contexto de la IA sin texto libre del perfil

Fecha: 16/12/2026. Rama: `privacidad/m1-m3-contexto-ia-sin-texto-libre` → `generation` (sin fusionar).
Base: `generation` `7de50769`. No incluye M2 (generalizar antropometría), M4 (sustitución estructurada) ni el
registro de restauración de copias.

## 1. Qué cambia

| Contrato | Antes | Después | Diferencia |
|---|---|---|---|
| Esquema de entrada de generación | `GEN-IN-1.13` | `GEN-IN-1.14` | `user.goal_text` y `user.health_notes` dejan de viajar |
| Prompt de generación | `PR-1.7` | `PR-1.8` | La regla del objetivo cita solo `user.goal_type` (antes `user.goal_type y user.goal_text`). Ninguna otra instrucción cambia |
| Proyección de adaptación | `FIX-IN-1.0` | `FIX-IN-1.1` | `user` sin `goal_text` ni `health_notes` |
| Prompts de adaptación | `FIX-PR-1.3`, `FIX-PR-2.0-EXP`, `FIX-PR-2.1-EXP` | sin cambio | Su texto nunca citó esos campos; solo cambia el JSON incrustado |

Se conservan íntegros: `safety_notes`, `constraints` (incluidos `slots_exigibles`, capacidades, dosis y topes),
el filtrado por dolor y por exclusiones de `available_exercises`, y `user.age`, `biological_sex`, `height_cm`,
`weight_kg`, `target_weight_kg`, `fitness_level`, `goal_type` y `equipment_codes`.

Los datos siguen guardados en `user_profiles` y se devuelven al propio participante por la API: M1 solo deja de
**enviarlos al proveedor**.

## 2. Lista cerrada de claves (M3)

`AiInputAllowlist` declara literalmente las 119 rutas JSON de generación y las 50 de adaptación.

- **Antes de cada envío**, también en los reintentos, se comprueba el JSON serializado:
  `ReplicateTrainingPlanGenerator.requestOutput` (generación) y `SessionFixPromptBuilder.build` (adaptación).
- Una clave fuera de la lista, o una de `CLAVES_PROHIBIDAS` (`goal_text`, `health_notes`, `email`, nombres,
  `user_id`…), a cualquier profundidad e incluso como clave de un mapa de códigos, lanza `IllegalStateException`.
  El mensaje lleva solo la ruta, nunca el valor, y **no se envía nada**.
  - En generación, el pipeline lo trata como `IA_ERROR_INESPERADO` y la semana la hace el motor de reglas.
  - En adaptación sigue el contrato R-1: el ciclo lo captura, no publica y reintenta en el siguiente ciclo.
- `AiInputAllowlistTest` compara la lista con las rutas que **declaran** los records, por reflexión, con el
  nombrado de `JsonSupport` y respetando `@JsonIgnore`. Un campo nuevo rompe la prueba hasta que alguien lo añade a
  la lista de forma consciente.
- Los mapas (`no_factibles`, `candidatos_escasos`, `body_part_distribution`) tienen como claves códigos del sistema.
- Los valores de texto que quedan son códigos o catálogo, o texto generado por el sistema:
  - `skip_reason` (CHECK en V4/V5/V6), nombres de ejercicio del catálogo, `focus_code`, `training_location`;
  - `adjustment.reason` (mensaje de `AdjustmentDecisionTable`), `reduce_volume_caps[].reason` (COMPLETED/HOLD);
  - `safety_notes`.
  - Ninguno procede de texto escrito por el participante.

Prompts secundarios: solo existen los dos constructores (`PlanPromptBuilder`, `SessionFixPromptBuilder`).
El reintento añade la propuesta rechazada del propio modelo y los códigos de los validadores.
`PistasDeReintento` y `AiRetryFeedback` no llevan datos del perfil.

## 3. Snapshots y logs

- `input_snapshot` nuevo:
  - la generación inicial y la adaptada escriben la proyección recién construida, que ya no tiene las claves;
  - **la reparación de seguridad** (`PublishedPlanSafetyRepairService`) copiaba el snapshot del plan anterior: ahora
    lo pasa por `AiInputAllowlist.sinTextoLibreDelPerfil`, que quita las dos claves de un snapshot anterior a M1 y
    deja todo lo demás igual (mismo `schema_version` histórico; los decimales se conservan exactos).
    Un snapshot sin esas claves se devuelve sin tocar.
- **Filas históricas:** los planes ya guardados conservan su snapshot con las claves. No se reescriben: son
  evidencia y no hay migración en esta PR. Se borran con la cuenta (eliminación) según D-1/D-2.
- `TrainingPlanController` solo lee `user.fitness_level` y tolera snapshots antiguos y nuevos.
  Nada deserializa `PlanInputSnapshot` desde la base.
- **Logs:** ninguna línea imprime el prompt, el perfil ni el snapshot. La línea "Salida de la IA" lleva versión y
  número de caracteres; la salida solo aparece con `DetalleSensible`, nunca en `prod`.
  `plan_generation_predictions` guarda `request_hash` y la salida, no el prompt.
- Los comentarios de columna de V1 (`goal_text` "Va al prompt de la IA", `health_notes` "Lo interpreta la IA")
  quedan desactualizados. Corregirlos exige una migración `COMMENT ON COLUMN`; se deja para una PR coordinada con
  la numeración de `main` (V66).

## 4. Seguridad funcional: lo que hoy solo se puede expresar en texto libre

Antes de M1, `health_notes` solo llegaba a la IA, **sin ninguna garantía**:
- ningún validador (V1…V27), la política de dolor ni el motor de reglas lo leían;
- el respaldo por reglas, que publica cuando la IA falla o está apagada, ya lo ignoraba.

M1 quita esa influencia blanda; no quita ninguna protección determinista.

Canales estructurados que existen:

| Canal | Efecto |
|---|---|
| Edad y nivel | ≥ 60 años o nivel BEGINNER: sin impacto; ≥ 65: sin carga axial ni invertidos; ≥ 70: sin suelo (`SafetyProfile.forAgeAndLevel`) |
| `allow_high_impact`, `allow_floor_exercises`, `allow_kneeling_exercises`, `allow_hanging_exercises`, `allow_overhead_exercises` | Exclusión del catálogo y `safety_notes` |
| `blocked_exercise_ids` | Exclusión de ejercicios concretos |
| Dolor registrado en sesión | `user_safety_exclusions` y filtrado de `available_exercises` |
| Nivel, minutos, días, equipamiento | Dificultad, volumen y elegibles |

**Restricciones relevantes sin canal estructurado** (riesgo):

| Caso | Por qué importa | Qué cubre hoy | Hueco |
|---|---|---|---|
| Embarazo o posparto | Tumbado boca arriba, impacto, presión abdominal | Impacto y suelo, solo si el participante los desactiva | No hay marca ni bloqueo |
| Enfermedad cardiovascular o hipertensión no controlada | Intensidad, isométricos, Valsalva | Nada | Sin tope de intensidad ni derivación |
| Cirugía o lesión reciente en una zona (rodilla, hombro, lumbar, cadera) | Patrones y cargas de esa zona | Bloqueo ejercicio a ejercicio, dolor tras una sesión | Sin exclusión por región |
| Osteoporosis o prótesis de cadera/rodilla | Carga axial, flexión de columna, rangos | Carga axial e invertidos solo por edad ≥ 65 | Sin marca propia (`excludeAxialLoad` y `excludeInversion` ya existen; falta un `allow_*` declarable) |
| Mareo, vértigo, problemas de equilibrio | Transiciones y equilibrio | Suelo, si se desactiva | Sin marca |
| Medicación que altera la respuesta (p. ej. betabloqueantes) | El RPE deja de ser fiable | Nada | Sin marca |

**Propuesta, antes de habilitar la generación para estos casos:**
1. **Cribado estructurado** (D-5), tipo PAR-Q+, versionado en `user_consents`. Una respuesta positiva
   (embarazo, cardiovascular, cirugía < 6 meses, etc.) **bloquea la generación** hasta que el equipo registre la
   autorización (marca fijada por el equipo, D-6). Requiere migración coordinada con V66 y cambio en Mobile.
2. **Restricciones por región corporal** (rodilla, hombro, lumbar, cadera, muñeca, cuello) mapeadas a
   `body_part`, `target_muscle` y `movement_pattern` del catálogo. Se aplicarían como las exclusiones por dolor
   (determinista, con V1) y, como texto fijo, en `safety_notes`.
3. **Tope de intensidad** opcional (máximo de dificultad o de RPE) para casos cardiovasculares o con medicación.
4. Mientras no existan, en estudio con participantes reales:
   - mantener el criterio de inclusión fuera de la app (lo revisa el equipo);
   - revisar manualmente las `health_notes` al alta;
   - mantener `FITSENSE_AI_ENABLED=false` salvo autorización.

## 5. Validación

| Comprobación | Resultado |
|---|---|
| `AiInputAllowlistTest` (8): lista = records, sin claves prohibidas, rechazo sin valor, mapas, depuración de snapshots históricos, `safety_notes` solo con frases fijas (256 combinaciones) | Pasa |
| `LogsSinDatosSensiblesIT` ampliada: captura **todos los cuerpos** enviados al Replicate local (generación síncrona con 3 intentos, asíncrona con reintento, HTTP 500, adaptación con dolor) y el `input_snapshot` | Pasa en la rama; **en `7de50769` falla en los 4 casos** ("nota de salud enviada a la IA"), así que la prueba detecta la fuga |
| `ProteccionPlanesPublicadosIT.reparacionNoCopiaTextoLibreHistorico` | Un snapshot anterior a M1 se repara sin las dos claves; el resto es idéntico (`jsonb`) |
| `PromptHistoricoHuellaTest` | Al deshacer solo M1 en el texto nuevo, las 18 huellas (6 escenarios × v1/v2/v2.1) son **las de la base `be825f9`**; se fijan además las 18 nuevas |
| Prompts reales base frente a rama (temporal, no se sube) | 18 cuerpos (15 de generación con reintentos y 3 de adaptación): **idénticos byte a byte** tras quitar las dos claves, cambiar las tres versiones y la regla del objetivo. `system_prompt` y resto de parámetros, iguales |
| Motor de reglas base frente a rama (temporal, no se sube) | 8 perfiles sintéticos (4 objetivos, casa y gimnasio, 2–5 días, 58–74 años, con y sin restricciones y notas): huellas **idénticas** (146 filas de ejercicios) |
| Suite completa `./mvnw -Pintegration verify` | Ver la PR |

## 6. Impacto sobre las evaluaciones históricas

- En los aproximadamente 2.000 prompts guardados (`PR-1.7`: 148, `FIX-PR-1.3`: 516, `FIX-PR-2.x-EXP`: 912):
  - `health_notes` era siempre "Ninguna";
  - `goal_text`, una etiqueta ("Evaluacion K20 U03", "evaluacion pareada H2").
  - **Ninguna evaluación midió el efecto de texto libre real.**
- La diferencia de entrada es determinista y acotada:
  - dos claves constantes y una frase de la regla del objetivo;
  - unos 94 caracteres menos en generación y unos 77 en adaptación, sobre unos 165 000.
- Un LLM no es invariante ante cualquier cambio de texto. Las evaluaciones siguen siendo de `PR-1.7` / `FIX-IN-1.0`
  y **no se pueden atribuir sin más a `PR-1.8` / `FIX-IN-1.1`**. Por eso `ConfiguracionEvaluadaTest`/`IT` lo dicen
  explícitamente.

## 7. Reevaluación acotada: NO EJECUTABLE por retirada del modelo

> **Estado (17/12/2026): NO EJECUTABLE. No es una evaluación aprobada.**
>
> **Autorización:** la reevaluación se autorizó el 16/12/2026 con estas condiciones:
> - tope de USD 2;
> - 10 perfiles × 2 en generación y 6 escenarios × 2 en adaptación;
> - mismos criterios, validadores y oráculo que la evidencia histórica de `PR-1.7`.
>
> **Por qué no se ejecutó.** Antes de la primera llamada de la evaluación, Replicate respondió con estas sondas:
> - `GET /v1/models/openai/gpt-5-mini` → **404**;
> - `POST /v1/models/openai/gpt-5-mini/predictions`, con un prompt mínimo → **403** «You do not have permission to run model 'openai/gpt-5-mini'»;
> - `openai/gpt-5-structured` con `model=gpt-5-mini` → **422** «This model has been deprecated and is no longer available… No replacement is selected automatically».
>
> **Gasto:** USD 0. Ninguna sonda creó una predicción.
>
> La cuenta es la misma que hizo las corridas G5M del 23/11/2026: lee sus predicciones. Las últimas predicciones `succeeded` de gpt-5-mini son del 10/12/2026.
>
> **Clasificación:** incidente de disponibilidad del proveedor. El incidente, las sondas y la selección de un modelo sustituto están en una PR independiente (`docs/FitSense/modelo_sustituto/`). **Esta PR no cambia de modelo.**
>
> **Evidencia de M1/M3 que sigue en pie:** es determinista (§5):
> - prompts idénticos salvo las dos claves;
> - centinelas;
> - huella del motor de reglas sin cambios;
> - regresión completa.
>
> **Lo que queda sin medir:** el efecto de M1 sobre la calidad de la IA. Se medirá con la evaluación pareada `PR-1.7` frente a `PR-1.8` sobre el modelo sustituto que se elija.
>
> **Evidencia histórica:** se conserva íntegra (GRA-R1/R2, CONF-IA, G5M), sin cambios.

Plan original (conservado como referencia):

- **Entradas:** sintéticas (`@pruebas.invalid`), las mismas del arnés K20 / campaña MVP.
- **Muestra:**
  - generación: 10 perfiles × 2 repeticiones con `PR-1.8`;
  - adaptación: los 6 escenarios de referencia (U03, U04, U08, U09, U18, U19) con `v2.1` × 2 repeticiones.
- **Coste máximo:**
  - generación: 20 × 3 intentos × ~USD 0,023 ≈ USD 1,4;
  - adaptación: 12 × 3 × ~USD 0,013 ≈ USD 0,5;
  - **techo ≈ USD 2**, con `FITSENSE_AI_GENERATE_MAX_PER_HOUR` y un presupuesto explícito.
- **Métricas comparadas con `PR-1.7`/`FIX-PR-2.1-EXP` históricos:**
  - validez a la primera;
  - intentos medios;
  - tasa de respaldo;
  - códigos de rechazo (V1…V27, V25);
  - cobertura de slots y capacidades;
  - conservación en adaptación.
- **Criterio:** sin empeoramiento fuera del intervalo observado entre repeticiones históricas. Si empeora, se
  revisa la frase del objetivo antes de reintroducir cualquier dato.

## 8. Integración posterior en `develop`

- `develop` es rama de despliegue. Su `src/main` es idéntico al de `generation` salvo
  `application-local-dev.properties`; merge-base `642bcf84`.
- Se sigue el patrón de las PR 113/114:
  1. Rama `release/m1-m3` desde `develop` con **solo los cambios de `src/main`** de esta PR: 7 archivos más
     `AiInputAllowlist.java`. Sin pruebas ni documentación.
  2. CI de `develop` (compilación y unitarias de esa rama) y validación en Render staging con IA apagada; con IA
     encendida, solo con la reevaluación autorizada.
  3. PR de `develop` a `main`, sin fusionar hasta la decisión del responsable.
- **Despliegue sin generaciones en curso.** Una operación asíncrona que abarque el despliegue tendrá otro
  `request_hash`. El diario descarta su fila y pide otra predicción: como máximo una llamada extra (~USD 0,023);
  con la IA apagada, ninguna.
- PR 118 (Dockerfile) es independiente: no toca estos archivos.

## 9. Mobile y textos legales

- Mobile `2eb0920` (solo lectura): el campo dice "Notas de salud (opcional)" y "Las notas son informativas. Usa los
  interruptores para excluir movimientos". **No las presenta como consideradas por la IA.**
  - Recomendado: añadir "No se usan para generar tu plan".
  - En el objetivo libre ("Cuéntanos qué quieres lograr"), aclarar que el plan se basa en el objetivo elegido.
- Política de privacidad y consentimiento:
  - la lista de datos enviados a Replicate (D-3) debe quitar el objetivo en texto libre y las notas de salud
    cuando esta versión llegue a producción;
  - no antes: hasta entonces `main` sí los envía.

## 10. Riesgos pendientes

1. `PR-1.8` sin evaluación propia con Replicate real (sección 7).
2. Restricciones de salud sin canal estructurado (sección 4). La generación para esos casos no debería habilitarse
   sin cribado.
3. Snapshots históricos con texto libre hasta la eliminación de la cuenta.
4. Comentarios de columna de V1 desactualizados (necesita migración).
5. `main` y `develop` siguen enviando el texto libre hasta que se integre esta PR.
