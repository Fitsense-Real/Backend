# 06 — Comportamiento del respaldo en staging y supervisión de "IA o reglas"

## 1. Qué se pudo comprobar y qué no

| Comprobación | Resultado |
|---|---|
| Staging `/actuator/health` | 200 `UP` (17/12/2026) |
| Staging `/api/v1/health`, `/actuator/info` | 401: requieren autenticación |
| Variables de staging (`FITSENSE_AI_ENABLED`, `FITSENSE_AI_BASE_URL`) | **No verificables**: sin clave de Render (declinada) ni credenciales de administración |
| Logs de staging y `GET /api/v1/admin/operations` | **No accesibles** desde esta sesión |
| Producción | El documento productivo recomendaba `FITSENSE_AI_ENABLED=false`. El valor real es desconocido |

Por tanto, el comportamiento en staging se deduce **del código y de las pruebas**, no de la observación directa.

## 2. Comportamiento actual (código de `generation`, comprobado con pruebas el 17/12/2026)

Pruebas ejecutadas en local (Testcontainers):

- `PlanGenerationPipelineCircuitBreakerTest`: 10 pruebas, 0 fallos.
- `ReanudacionConReplicateSimuladoIT#errorDefinitivoDelProveedor`: 1 prueba, 0 fallos.

Con el modelo retirado y `FITSENSE_AI_ENABLED=true`:

1. **Generación:** `POST` → 403. Pasa a `EnvioNoAceptado`, sin predicción, sin reintento y sin coste. El plan se publica con `generation_source=RULE_ENGINE` y la operación termina `COMPLETED`. El diario registra 1 intento fallido.
2. **Cortacircuitos:** 3 fallos consecutivos lo abren 10 minutos. Mientras está abierto no se llama a Replicate (`IA_NO_INVOCADA … motivo=CIRCUIT_BREAKER_OPEN destino=RULE_ENGINE`). Después se reintenta y vuelve a abrirse.
3. **Adaptación:** se conserva la semana con `NOTA_IA_NO_DISPONIBLE`.
4. **Usuario:** siempre recibe un plan válido de reglas. **No ve ningún error.**

### Puntos ciegos actuales

| Señal | ¿Detecta el respaldo sostenido? |
|---|---|
| `weekly_training_plans.generation_source` / `model_name` (V4) | **Sí está guardado**, pero ningún indicador lo agrega |
| `plan_generation_operations.status` (V58) | No: el respaldo cuenta como `COMPLETED`. `reason_code` solo existe para FAILED/NO_FACTIBLE |
| `IndicadoresOperativosService.generacionesFallidas24h` | No: solo cuenta FAILED/NO_FACTIBLE |
| `cortacircuitos` (booleano) y `VigilanteOperativo` `ALERTA_OPERATIVA CORTACIRCUITOS_GENERACION_ABIERTO` | Solo si está abierto **en el instante del muestreo**. Con poco tráfico (el caso del estudio) puede no abrirse nunca: hacen falta 3 fallos seguidos |
| Motivo del respaldo | Solo en logs (`GENERACION_TIEMPOS … origen= motivo_respaldo=`). No se persiste |
| 403/404/422 frente a errores transitorios | No se distinguen en los indicadores |

**Conclusión:** la retirada de gpt-5-mini habría pasado (o está pasando) **desapercibida** en staging si la IA está activa. Todos los planes salen de reglas y ningún indicador lo muestra.

## 3. Consulta inmediata (solo lectura) para quien tenga acceso a la base de staging

```sql
-- Origen de los planes de los últimos 7 días
SELECT generation_source, model_name, date_trunc('day', created_at) AS dia, count(*)
FROM weekly_training_plans
WHERE created_at > now() - interval '7 days'
GROUP BY 1, 2, 3 ORDER BY 3, 1;
```

Si la IA está activa y **todo** es `RULE_ENGINE` desde el 10–11/12/2026, el respaldo está actuando por la retirada. (`CONSERVED`, añadido en V32, son semanas copiadas o conservadas: no cuentan como generación.) La propuesta detallada de observabilidad está en una PR aparte (`docs/FitSense/observabilidad_origen_planes/`).

## 4. Propuesta de supervisión (para un PR futuro; no implementada aquí)

Cambios pequeños, sin migración, sobre piezas existentes:

1. **Indicador de origen** en `GET /api/v1/admin/operations`: recuento de planes por `generation_source` y `model_name` en 24 h y 7 días, más `porcentajeIa7d`. Sale de una agregación sobre `weekly_training_plans`, que ya tiene los datos.
2. **Alerta `IA_RESPALDO_SOSTENIDO`** en `VigilanteOperativo`: con `fitsense.ai.enabled=true`, si en 24 h hay ≥ N planes (p. ej., 3) y el porcentaje desde IA es < umbral (p. ej., 50 %). No depende del instante del muestreo.
3. **Distinguir fallos definitivos:** que un 403, 404 o 422 de Replicate en el `POST` emita de inmediato `ALERTA_OPERATIVA tipo=IA_PROVEEDOR_RECHAZO_DEFINITIVO status=…`, separado de los 5xx y del *timeout*. Así una retirada o un permiso revocado se ve en la **primera** petición.
4. **Sonda de disponibilidad del modelo:** diaria y gratuita, `GET /v1/models/{owner}/{model}` con el modelo efectivo de `ReplicateProperties`. Si responde 404, `ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE`. Detecta la retirada **antes** de que llegue un usuario. Usa la API de modelos, que no factura.
5. **(Opcional, con migración)** Persistir `fallback_reason` en `plan_generation_operations` para medir los motivos sin depender de logs. Requiere una migración V67: fuera del alcance de esta auditoría.

Pruebas que debería traer ese PR: indicador con planes mixtos, alerta con y sin IA activa, 403 frente a 503 en el `POST`, y la sonda con 200 y con 404 (servidor falso), sin red real.
