# 02 — Modelos disponibles en Replicate y comparación

**Método.** Solo `GET` gratuitos a la API de Replicate con el token de la cuenta (17/12/2026): colecciones oficiales, la ficha de cada modelo y el `openapi_schema` de su última versión. **No se creó ninguna predicción.** Los esquemas de entrada están en [`evidencia/esquemas_replicate_2026-12-17.txt`](evidencia/esquemas_replicate_2026-12-17.txt).

> **Limitación importante.** Un `GET` 200 prueba que el modelo está publicado, **no que esta cuenta pueda ejecutarlo**: gpt-5-mini respondió 403 al `POST`. El permiso de ejecución solo se confirma con una predicción real, prevista en la etapa 0 de la evaluación ([04](04_EVALUACION_PAREADA.md)).
>
> **Precios.** Proceden de resultados de búsqueda y agregadores, porque las páginas de replicate.com y openai.com no se pueden abrir desde este entorno. **Hay que verificarlos en la página oficial antes de aprobar presupuesto.**

## 1. Arquitectura actual (lo que hay que conservar)

- `ReplicateProperties.apiFormat=direct` (se deduce de la URL `…/v1/models/{owner}/{model}/predictions`).
- Cuerpo enviado: `system_prompt` (instrucción SYS-JSON-1.0 con el esquema), `prompt`, `reasoning_effort`, `verbosity` y `max_completion_tokens`.
- Salida: un *array* de cadenas que se concatena y se valida contra el esquema JSON en el backend: parser, `PlanDraftValidator` y oráculo. **No depende de *structured outputs* del proveedor.**
- Diario de predicciones, reanudación y cancelación (V59/V66), `request_hash`, cortacircuitos y respaldo RULE_ENGINE: todo es específico de la API de predicciones de Replicate.

Un modelo que acepte **exactamente** esos cinco campos se cambia **solo con configuración**.

## 2. Inventario (modelos oficiales, `GET` 200 el 17/12/2026)

| Modelo | Versión (fecha) | Esquema de entrada | ¿Cambio solo de configuración? |
|---|---|---|---|
| `openai/gpt-5.6-luna` | `243bda86` (10/11/2026) | `prompt`, `messages`, `system_prompt`, `reasoning_effort` [none…xhigh, def. none], `verbosity` [low/medium/high, def. medium], `max_completion_tokens`, `image_input` | **Sí**: idéntico al formato `direct` |
| `openai/gpt-5.6-terra` | `e9a000a5` (10/11/2026) | Ídem | **Sí** |
| `openai/gpt-5.6-sol` | `9f83a34e` (10/11/2026) | Ídem | **Sí** |
| `openai/gpt-5.4` | `1b109592` (10/11/2026) | Ídem | **Sí** |
| `openai/gpt-5.2` | `8156e5e8` (10/11/2026) | Ídem (effort def. low) | **Sí** |
| `openai/gpt-5.1` | `c1ec35e0` (10/11/2026) | Ídem, sin `xhigh` | **Sí** |
| `openai/o4-mini` | (200) | Esquema propio de la serie o | No evaluado a fondo |
| `openai/gpt-4.1-mini`, `gpt-4.1` | `0ad309fc` / `45909249` (10/11/2026) | Sin `reasoning_effort` ni `verbosity`; `max_completion_tokens` def. 4096; `temperature` | Casi (hay que dejar de enviar 2 campos): **requiere código** |
| `google/gemini-3-flash`, `gemini-3-pro` (08/12), `gemini-2.5-flash` | 2026-10/12 | `system_instruction`, `thinking_level`/`thinking_budget`, `max_output_tokens` 65535 | **No**: otros nombres de campo |
| `anthropic/claude-4.5-haiku`, `claude-4.5-sonnet` | 2025-10 / 2025-09 | `prompt`, `system_prompt`, `max_tokens` (haiku: máx. 8192) | **No**: otros campos; haiku corta la salida |
| `openai/gpt-oss-120b`/`20b`, `qwen3-235b`, `deepseek-v3.1` | 2026-11 | `prompt`, `max_tokens` (def. 1024–2048), sin `system_prompt` | **No** |
| `openai/gpt-5`, `gpt-5-mini`, `gpt-5-nano`, `gpt-5.4-mini`, `gpt-5.4-nano`, `gpt-5.5` | — | 404 | No disponibles |

## 3. Comparación de los candidatos que conservan la arquitectura

| Criterio | **gpt-5.6-luna** | gpt-5.6-terra | gpt-5.6-sol | gpt-5.4 / 5.2 / 5.1 | gpt-4.1-mini | gpt-5-mini (histórico) |
|---|---|---|---|---|---|---|
| Disponibilidad en Replicate | 200, oficial | 200, oficial | 200, oficial | 200, oficial | 200, oficial | **Retirado** |
| Ciclo de vida | Familia actual (5.6), la más reciente. Sin fecha de retirada publicada [búsqueda] | Ídem | Ídem | Generaciones anteriores: **más riesgo de retirada próxima** | Generación anterior | Retirado 10–11/12/2026 |
| Razonamiento | `reasoning_effort` none…xhigh: se puede fijar **medium** como hoy | Ídem | Ídem | Ídem (5.1 sin xhigh) | **No configurable** | medium |
| Compatibilidad JSON | Mismo canal `system_prompt` + validación propia. *Structured outputs* nativos sin confirmar en Replicate (no se usan) | Ídem | Ídem | Ídem | Ídem | Ídem |
| Límite de salida | Contexto ~1,05 M y salida máx. ~128 k [búsqueda, docs OpenAI]: los 16 000 actuales caben | Similar [por verificar] | Similar [por verificar] | ≥ 16 000 [por verificar] | **Def. 4096**; hay que subirlo y comprobar el máximo | 16 000 |
| Privacidad / encargados | Igual que hoy: Replicate (EE. UU.) → OpenAI (EE. UU.) [INF]. **No cambia la lista de destinatarios de D7** | Igual | Igual | Igual | Igual | Replicate → OpenAI |
| Latencia | **Desconocida**: se mide en la etapa 0. Riesgo con el timeout de 150 s | Probablemente mayor (modelo más grande) | Mayor | Desconocida | Probablemente baja (sin razonamiento) | Mediana 81,1 s (generación), 29,1 s (adaptación) en G5M |
| Coste en Replicate (USD/M entrada / salida) | **1,00 / 6,00** [búsqueda; caché 0,10] | No encontrado. En OpenAI directa 2 / 12 → previsiblemente ×10 luna | En OpenAI directa 4 / 20 | No encontrado | 0,40 / 1,60 [agregador] | 0,25 / 2,00 |
| Coste por ejecución de 10 perfiles (central / cota por tokens) | **1,45 / 3,57** | ≈ 14,5 / 36 si cuesta ×10 luna [no encontrado en Replicate] (en OpenAI directa: 2,90 / 7,13) | Mayor | — | 0,48 / 1,16 (salida de un modelo con razonamiento: sobreestimada) | 0,42 / 1,06 |
| ¿Informa tokens? | Desconocido (gpt-5-mini no los informaba) → la etapa 0 lo comprueba | — | — | — | — | No (solo `predict_time`) |

Cálculo de costes: [05](05_PRESUPUESTO.md).

## 4. Candidatos descartados como primera opción

- **terra / sol:** conservan la arquitectura, pero cuestan unas 10 y 20 veces más que luna. Su ventaja de capacidad no está justificada: con gpt-5-mini el oráculo ya daba 145/146. Quedan como **segunda opción** si luna no supera la evaluación.
- **gpt-5.4 / 5.2 / 5.1:** compatibles, pero de generaciones anteriores. Retirarían antes y repetiríamos este incidente.
- **gpt-4.1-mini:** barato, pero sin control de razonamiento y con 4096 de salida por defecto. Necesita cambiar código (`entrada`) y supone otro régimen del modelo frente a la serie medida.
- **Gemini, Claude, DeepSeek, Qwen, gpt-oss:** otros nombres de campo (requieren código en `ReplicateTrainingPlanGenerator` y en las pruebas). Para Gemini y Claude, además, **cambia el encargado final** (Google o Anthropic en lugar de OpenAI), y eso **sí afecta a D7**. Claude Haiku corta a 8192 tokens; los modelos abiertos, a 1024–2048 por defecto.

## 5. Fuentes (consultadas por búsqueda el 17/12/2026; por verificar en la página oficial)

- Replicate, ficha y precios: https://replicate.com/openai/gpt-5.6-luna · https://replicate.com/pricing
- OpenAI, modelos y precios: https://platform.openai.com/docs/models · https://openai.com/api/pricing/
- OpenAI, retiradas: https://platform.openai.com/docs/deprecations
- Replicate, retención de datos: https://replicate.com/docs/topics/predictions/data-retention (entradas, salidas y logs por API se purgan a la hora; coherente con lo observado: la predicción del 23/11 leída hoy tiene `input` vacío)
