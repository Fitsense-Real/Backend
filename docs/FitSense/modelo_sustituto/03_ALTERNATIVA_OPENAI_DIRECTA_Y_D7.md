# 03 — Alternativa: OpenAI API directa (impacto técnico y sobre D7)

Se evalúa **solo como alternativa**, según la orden. No es la recomendación principal.

## 1. Ventajas

- **Coste:** luna en OpenAI directa cuesta 0,20 / 1,20 USD por millón (entrada / salida) [búsqueda, rebaja del 30/07/2026; por verificar], unas **5 veces menos** que en Replicate (1,00 / 6,00). Ver [05](05_PRESUPUESTO.md).
- **Tokens exactos** en `usage`: el coste se mide, no hay que acotarlo por tope.
- **Un intermediario menos:** hoy el flujo es Kora → Replicate → OpenAI [INF]; pasaría a Kora → OpenAI.
- Avisos de retirada directos del fabricante, con calendario publicado.

## 2. Impacto técnico (no es un cambio de configuración)

| Pieza | Situación actual (Replicate) | Con OpenAI directa |
|---|---|---|
| Cliente HTTP | `ReplicateTrainingPlanGenerator`: `POST /predictions`, `Prefer: wait`, *polling* `GET /predictions/{id}`, `cancel` | Cliente nuevo (Responses o Chat Completions). Respuesta síncrona o *background*, con otra forma de *polling* |
| Diario de predicciones y reanudación (V59/V66) | Guarda el `prediction_id` de Replicate para reanudar tras un reinicio sin pagar dos veces | Hay que rediseñarlo: el id de respuesta de OpenAI y su semántica son distintos. Con `store=false` no se puede recuperar una respuesta en curso |
| `request_hash` / idempotencia | Por cuerpo de Replicate | Por cuerpo de OpenAI. Hay que revisar las pruebas de idempotencia |
| Errores | 4xx → `EnvioNoAceptado`; 5xx y tiempo → reintentos | Tabla de errores de OpenAI (429 por cuota, 400 por esquema…). Hay que mapearla |
| Costes | Tarifa configurable; tokens no informados | Tokens en `usage`. Simplifica el control |
| Pruebas | `ReplicateFalso`, ~15 pruebas con *stubs* de Replicate, `EvaluacionK20IT` | Doble falso nuevo, adaptar el arnés K20 y las pruebas de reanudación |
| Configuración | `FITSENSE_AI_BASE_URL`, `REPLICATE_API_TOKEN` | Clave nueva `OPENAI_API_KEY` y host `api.openai.com` (el entorno de esta sesión no lo permite) |
| Retención en OpenAI | Desconocida para tráfico vía Replicate | Por defecto, registros de abuso hasta 30 días. La Responses API guarda estado 30 días salvo `store=false`. ZDR requiere aprobación de OpenAI [docs OpenAI] |

**Estimación:** un PR mediano (cliente nuevo detrás de la interfaz del generador, adaptación del diario y de las pruebas), más una evaluación completa propia. No es un cambio de configuración y contradice la prioridad 3 de la orden ("conservar la arquitectura actual").

## 3. Impacto sobre D7 (transferencias internacionales)

Es una decisión legal. Aquí solo se documentan los hechos técnicos.

1. **Cambia la lista de destinatarios:** sale Replicate y OpenAI pasa a ser encargado directo de Kora. Hace falta un **DPA con OpenAI** (hoy no consta) y retirar Replicate de los textos donde figure.
2. **La transferencia internacional sigue existiendo:** OpenAI procesa en EE. UU. Para un participante en Perú, el análisis de flujo transfronterizo de la Ley 29733 se mantiene (auditoría D2/D7 del 16/12/2026, entregada aparte).
3. **Retención:** con OpenAI directa se puede pedir `store=false` y, si se aprueba, ZDR. Hoy es Replicate 1 h más OpenAI "desconocido".
4. **Interacción con D6 (reconsentimiento):** si la hoja de información o el consentimiento nombran a Replicate como destinatario, cambiar de proveedor podría exigir **una nueva versión del consentimiento**. D6 confirmó que hoy **no hay camino de reaceptación** de `STUDY_PARTICIPATION` (422). Por tanto, la alternativa directa **depende de resolver D6 primero**.
5. Con M1/M3 (PR #119) el volumen de datos sensibles enviado baja igual en ambos proveedores: sin `goal_text` ni `health_notes`.

**Con luna en Replicate, nada de lo anterior cambia** (mismo intermediario y mismo fabricante que con gpt-5-mini). Esa es la razón principal por la que es la opción preferente.

## 4. Cuándo reconsiderarla

- Si la validación con participantes necesita más de USD 100 en luna vía Replicate, o si el proyecto pasa a producción sostenida (el ahorro de unas 5 veces compensa el PR).
- Si Replicate retira también la familia 5.6 o deja de ofrecer modelos de OpenAI.
- Si el comité exige ZDR o un DPA directo con el fabricante.
