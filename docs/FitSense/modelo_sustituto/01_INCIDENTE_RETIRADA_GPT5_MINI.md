# 01 — Incidente de disponibilidad del proveedor: retirada de `openai/gpt-5-mini`

**Clasificación:** incidente de disponibilidad del proveedor (no es un defecto de Kora ni de la PR #119).
**Detectado:** 17/12/2026, al preparar la reevaluación acotada de la PR #119 (orden del 16/12/2026).
**Impacto en la reevaluación de #119:** NO EJECUTABLE por retirada del modelo. No es una evaluación aprobada.
**Gasto:** USD 0. Ninguna predicción creada (las sondas fueron rechazadas antes de crear predicción).

## 1. Evidencia (sondas del 17/12/2026, misma cuenta de Replicate que ejecutó G5M el 23/11/2026)

| # | Petición | Respuesta | Lectura |
|---|---|---|---|
| S0 | `GET /v1/account` | 200 (tipo `user`) | El token es válido y es la misma cuenta de la serie histórica |
| S1 | `GET /v1/models/openai/gpt-5-mini` | **404** | El modelo ya no se publica |
| S1 | `POST /v1/models/openai/gpt-5-mini/predictions` (formato `direct`, el de producción) | **403** `"You do not have permission to run model 'openai/gpt-5-mini'."` | El endpoint ya no acepta ejecuciones |
| S2 | `POST` a `openai/gpt-5-structured` con `model=gpt-5-mini` | **422** `"Version disabled … This model has been deprecated and is no longer available. Choose another supported model explicitly. No replacement is selected automatically."` | Retirada explícita. Replicate no elige sustituto |
| — | `GET` de `openai/gpt-5`, `gpt-5-nano`, `gpt-5.1-mini`, `gpt-5.4-mini`, `gpt-5.4-nano`, `gpt-5.5`, `gpt-5.6` | 404 | Tampoco existen con esos nombres |
| — | `GET /v1/predictions` (listado, gratuito) | Última predicción `succeeded` de gpt-5-mini: **10/12/2026** (×3). Una del **14/12/2026** sigue en `processing` | La retirada efectiva ocurrió entre el 10/12 y el 17/12/2026 |

Respuestas literales: [`evidencia/sonda_S1_gpt5mini_directo.txt`](evidencia/sonda_S1_gpt5mini_directo.txt) y [`evidencia/sonda_S2_gpt5_structured.txt`](evidencia/sonda_S2_gpt5_structured.txt).

Contexto público (resultados de búsqueda, **por verificar en la página oficial**): OpenAI anunció la retirada de `gpt-5-mini` con apagado hacia el 10–11/12/2026. El sustituto recomendado no es unívoco en las fuentes consultadas (`gpt-5.4-mini` o `gpt-5.6-terra`). Ninguno de los dos aparece hoy en Replicate con esos nombres, salvo `gpt-5.6-terra`.

## 2. Efecto en el sistema (sin cambios de código)

Con `FITSENSE_AI_ENABLED=true` y la URL por defecto (`…/openai/gpt-5-mini/predictions`):

1. El `POST` devuelve 403. `ReplicateTrainingPlanGenerator` lo trata como `EnvioNoAceptado`: no se crea predicción, no se reintenta y no hay coste.
2. La operación termina `COMPLETED` con un plan `generation_source=RULE_ENGINE`. Así lo comprueba `ReanudacionConReplicateSimuladoIT#errorDefinitivoDelProveedor`, ejecutada el 17/12/2026: 1/0, BUILD SUCCESS.
3. Tras 3 fallos seguidos se abre el cortacircuitos 10 minutos (`IA_NO_INVOCADA motivo=CIRCUIT_BREAKER_OPEN destino=RULE_ENGINE`). Al cerrarse se vuelve a intentar y a fallar.
4. Las adaptaciones conservan la semana con `NOTA_IA_NO_DISPONIBLE`.

**El usuario siempre recibe plan.** Lo que se pierde, en silencio, es la generación por IA: ver [06](06_FALLBACK_Y_SUPERVISION.md).

## 3. Qué se conserva

- Toda la evidencia histórica de PR-1.7 (GRA-R1/R2 del 06/11, G5M del 23/11/2026, `migracion_gpt5_mini/`, `cierre_gpt5_mini_h2/`) queda **sin modificar**. Sigue siendo la referencia de calidad de `gpt-5-mini`.
- La evidencia determinista de M1/M3 de la PR #119 sigue en pie: allowlist, prompt sin `goal_text`/`health_notes` y pruebas. **El efecto de M1/M3 sobre la calidad de la IA queda sin medir.**
- La PR #119 sigue como cambio independiente de minimización de datos. Su §7 registra el cierre como NO EJECUTABLE (commit `0ca8e1d2`).

## 4. Pendiente de confirmar por una persona con acceso al panel

- Cancelar o confirmar el estado de la predicción del 14/12/2026 que sigue en `processing`. Esta auditoría no la canceló: escribir no estaba autorizado.
- Valor real de `FITSENSE_AI_ENABLED` y de `FITSENSE_AI_BASE_URL` en staging y producción. No hay acceso desde esta sesión.
