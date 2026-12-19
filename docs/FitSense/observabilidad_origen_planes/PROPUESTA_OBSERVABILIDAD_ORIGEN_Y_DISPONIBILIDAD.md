# Propuesta: observabilidad del origen de los planes y alertas de indisponibilidad del modelo

**Estado:** propuesta del 17/12/2026, **implementada el 19/12/2026** (§3.1–§3.3) en la rama `observabilidad/origen-planes-y-proveedor-ia`; ver §8. La opción §3.4 (columna `fallback_reason`, migración) **no** se implementó. Independiente de las PR #118, #119 y #120 y del modelo que se elija.
**Motivo:** al retirarse `openai/gpt-5-mini` (incidente de disponibilidad del proveedor, 10–17/12/2026), el respaldo al motor de reglas funcionó, pero **en silencio**. Con la IA activa, cada plan habría salido de reglas y ningún indicador ni alerta lo habría mostrado (análisis en `docs/FitSense/modelo_sustituto/06_FALLBACK_Y_SUPERVISION.md`, PR #120).

## 1. Objetivos

1. Saber en todo momento **qué parte de los planes procede de la IA y qué parte del motor de reglas**, y con qué modelo.
2. Enterarse en la **primera** petición rechazada de forma definitiva (403, 404, 422), no tras horas de respaldo.
3. Detectar la retirada de un modelo **antes** de que la note un participante, con una sonda gratuita.
4. Sin datos personales: solo recuentos, códigos de estado y nombres de modelo. Sin texto de prompts ni respuestas.

## 2. Qué existe hoy (código de `generation`, `7de50769`)

| Dato | Dónde | ¿Se usa para vigilar? |
|---|---|---|
| Origen y modelo de cada plan | `weekly_training_plans.generation_source` (`AI` / `RULE_ENGINE` desde V4; `CONSERVED` desde V32 para semanas copiadas o conservadas) y `model_name` | **No** |
| Cada envío a Replicate y su resultado | `plan_generation_predictions` (V59): `status` (`ERROR_ENVIO`, `SUCCEEDED`, `FAILED`, `TIMEOUT`…), `error` (p. ej., `Replicate rechazo la peticion (http 403)`), `requested_at` | **No** |
| Operación de generación | `plan_generation_operations.status`: el respaldo cuenta como `COMPLETED` | Solo FAILED/NO_FACTIBLE (`generacionesFallidas24h`) |
| Cortacircuitos | Booleano en el instante del muestreo (`VigilanteOperativo`, cada 15 min) | Sí, pero con poco tráfico puede no abrirse nunca |
| Motivo del respaldo | Log `GENERACION_TIEMPOS … origen= motivo_respaldo=` | Solo en logs |

**Conclusión:** los datos necesarios **ya se guardan**. Falta agregarlos y alertar. No hace falta migración para lo esencial.

## 3. Diseño propuesto

### 3.1 Indicador de origen de los planes (sin migración)

En `IndicadoresOperativosService.Indicadores` se añaden campos y aparecen en `GET /api/v1/admin/operations` (solo ADMIN, como hoy):

```java
long planesIa24h, planesReglas24h, planesIa7d, planesReglas7d, planesConservados7d,
Map<String, Long> planesPorModelo7d,      // model_name -> recuento (solo origen AI)
long enviosRechazadosDefinitivos24h,      // ERROR_ENVIO con http 401/403/404/422
Map<String, Long> enviosPorResultado24h   // status del diario -> recuento
```

Consultas (de solo lectura, sobre índices existentes o con un escaneo acotado por fecha):

```sql
-- Origen de los planes generados. CONSERVED (semana copiada o conservada, V32) se informa aparte y NO entra
-- en la proporción IA/reglas: no es una generación.
SELECT generation_source, count(*) FROM weekly_training_plans
 WHERE created_at > now() - interval '24 hours' GROUP BY 1;   -- proporción: solo AI y RULE_ENGINE

SELECT coalesce(model_name, '-'), count(*) FROM weekly_training_plans
 WHERE generation_source = 'AI' AND created_at > now() - interval '7 days' GROUP BY 1;

-- Rechazos definitivos del proveedor (los guarda ya ReplicateTrainingPlanGenerator)
SELECT count(*) FROM plan_generation_predictions
 WHERE status = 'ERROR_ENVIO' AND requested_at > now() - interval '24 hours'
   AND error ~ 'http (401|403|404|422)\)';
```

El 429 (límite de ritmo) **no** cuenta como definitivo: es transitorio. Aparece en `enviosPorResultado24h`.

### 3.2 Alertas nuevas en `VigilanteOperativo` (formato actual `ALERTA_OPERATIVA tipo=…`)

| Tipo | Condición | Nivel | Por qué |
|---|---|---|---|
| `IA_PROVEEDOR_RECHAZO_DEFINITIVO` | `fitsense.ai.enabled=true` y `enviosRechazadosDefinitivos24h > visto` (contador incremental, como `CORREO_FALLIDO`) | **ERROR** | Un 403/404/422 indica configuración, permiso o **modelo retirado**: no se arregla reintentando |
| `IA_RESPALDO_SOSTENIDO` | `fitsense.ai.enabled=true`, `planesIa24h + planesReglas24h ≥ min-planes` (def. 3) y `planesIa24h / total < umbral` (def. 0,5) | WARN | Ve el respaldo aunque el cortacircuitos nunca llegue a abrirse |
| `IA_SIN_PLANES_IA_7D` | `fitsense.ai.enabled=true`, `planesReglas7d ≥ 1` y `planesIa7d = 0` | ERROR | Último recurso con tráfico muy bajo (el caso del estudio) |
| `MODELO_NO_DISPONIBLE` | Resultado de la sonda (§3.3) distinto de 200 | ERROR | Aviso anticipado, sin participantes afectados |

Propiedades nuevas (con valores por defecto seguros; no cambian el comportamiento de la generación):

```properties
fitsense.operations.alerts.ai-fallback-min-plans-24h=${FITSENSE_ALERT_AI_FALLBACK_MIN_PLANS:3}
fitsense.operations.alerts.ai-fallback-max-rule-share=${FITSENSE_ALERT_AI_FALLBACK_SHARE:0.5}
fitsense.ai.availability-probe.enabled=${FITSENSE_AI_AVAILABILITY_PROBE_ENABLED:true}
fitsense.ai.availability-probe.cron=${FITSENSE_AI_AVAILABILITY_PROBE_CRON:0 17 6 * * *}
```

Con `fitsense.ai.enabled=false` (recomendado hoy en producción) **ninguna** alerta de IA se emite: el respaldo es el comportamiento deseado.

### 3.3 Sonda diaria de disponibilidad del modelo (gratuita)

- Clase nueva `SondaDisponibilidadModelo` (paquete `generation.ai`), `@Scheduled(cron = …)`, activa solo si `fitsense.ai.enabled=true` y hay token.
- Llama a `GET https://api.replicate.com/v1/models/{owner}/{model}`, con owner y model sacados de `ReplicateProperties.modeloEfectivo()` y de la URL configurada. **Este endpoint no crea predicciones ni factura** (comprobado el 17/12/2026: 200 con luna, 404 con gpt-5-mini).
- Guarda en memoria el último resultado (`estado`, `http`, `latest_version`, `comprobadoEn`) y lo muestra en `GET /api/v1/admin/operations` como `modeloIa`.
- 404 → `ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE modelo=openai/… http=404`. 401/403 → mismo tipo con `http=` (credencial). Error de red → `MODELO_SONDA_FALLO` en WARN, sin alarma grave.
- Opcional: si `latest_version` cambia respecto a la anterior, `INFO MODELO_VERSION_CAMBIADA`. Sirve para invalidar evaluaciones en curso (la evaluación pareada exige versión fija).
- **Límite conocido:** un 200 no garantiza permiso de ejecución. El rechazo real lo detecta `IA_PROVEEDOR_RECHAZO_DEFINITIVO` en el primer `POST`.

### 3.4 (Opcional, con migración) Motivo del respaldo persistido

V67 compatible: `ALTER TABLE plan_generation_operations ADD COLUMN fallback_reason VARCHAR(40)` (nulo salvo respaldo; valores `PROVIDER_REJECTED`, `PROVIDER_TIMEOUT`, `CIRCUIT_OPEN`, `INVALID_PROPOSAL`, `AI_DISABLED`…). Permitiría analizar el estudio sin logs. **No es necesaria** para las alertas de 3.1–3.3. Se propone aparte porque implica migración.

## 4. Consultas de solo lectura utilizables hoy (sin desplegar nada)

Para quien tenga acceso a la base de staging o producción:

```sql
-- 1) Origen de los planes por día (14 días)
SELECT date_trunc('day', created_at) AS dia, generation_source, coalesce(model_name,'-') AS modelo, count(*)
  FROM weekly_training_plans WHERE created_at > now() - interval '14 days'
 GROUP BY 1,2,3 ORDER BY 1,2;

-- 2) Envíos al proveedor por resultado y código (14 días)
SELECT date_trunc('day', requested_at) AS dia, status,
       substring(error from 'http ([0-9]{3})') AS http, count(*)
  FROM plan_generation_predictions WHERE requested_at > now() - interval '14 days'
 GROUP BY 1,2,3 ORDER BY 1,2;
```

Si la IA está activa y la consulta 2 muestra `ERROR_ENVIO http=403` desde el 10–11/12/2026, el incidente afectó a ese entorno.

## 5. Pruebas que debe traer el PR de implementación

Todas sin red real (Testcontainers y servidor HTTP falso, como `ReplicateFalso`):

1. Indicador con planes mixtos AI / RULE_ENGINE / CONSERVED / dos modelos → recuentos correctos en 24 h y 7 días; CONSERVED no altera la proporción; fuera de ventana no cuentan.
2. `IA_PROVEEDOR_RECHAZO_DEFINITIVO`: con 403 en el `POST` se emite una vez, y no se repite si no hay rechazos nuevos. 429 y 503 **no** la emiten.
3. `IA_RESPALDO_SOSTENIDO`: por debajo de `min-plans` no se emite; con 3 de 3 de reglas sí; con la IA desactivada nunca.
4. `IA_SIN_PLANES_IA_7D` con un solo plan de reglas y ninguno de IA.
5. Sonda: 200 → estado OK y versión guardada; 404 → `MODELO_NO_DISPONIBLE`; 403 → `MODELO_NO_DISPONIBLE http=403`; *timeout* → `MODELO_SONDA_FALLO`. Además: no hace ningún `POST`.
6. `LogsSinDatosSensiblesIT` sigue pasando: las alertas nuevas no llevan correo, id de usuario, prompt ni salida.
7. El endpoint de operaciones sigue siendo solo ADMIN (prueba existente ampliada).

## 6. Alcance, riesgos y esfuerzo

- **Cambios:** `IndicadoresOperativosService` (consultas y campos), `VigilanteOperativo` (4 alertas), clase nueva de sonda, propiedades y pruebas. **No cambia** la generación, el respaldo, el cortacircuitos, el validador, el prompt ni las reglas de negocio.
- **Contrato:** el JSON de `/api/v1/admin/operations` gana campos; ninguno desaparece. Retrocompatible con el panel actual.
- **Riesgo:** consultas `count(*)` acotadas a 24 h o 7 días cada 15 min, con volumen del estudio (decenas de planes por semana): despreciable. Si crece, índice parcial sobre `created_at`.
- **Coste de proveedor:** 0. La sonda usa solo la API de modelos (`GET`).
- **Esfuerzo estimado:** PR pequeño-mediano (≈ 300–400 líneas con pruebas), sin migración. La opción 3.4 se haría aparte.

## 7. Decisiones para el equipo

1. Aprobar el diseño 3.1–3.3 para implementarlo en un PR a `generation`, **antes** de cualquier activación de la IA con participantes.
2. Umbrales iniciales (`min-plans=3`, `share=0,5`) y hora de la sonda.
3. Dónde se reciben las alertas: regla sobre `ALERTA_OPERATIVA` en la herramienta de logs del entorno. Lo configura quien administre Railway o Render; **esta propuesta no lo cambia**.
4. Si se quiere además la columna `fallback_reason` (V67).

## 8. Implementación (19/12/2026)

Sin migración y sin cambios en la generación, el respaldo, el cortacircuitos, los validadores, el prompt ni las reglas de negocio. Ninguna prueba llama a Replicate.

| Pieza | Dónde | Qué hace |
|---|---|---|
| Origen de los planes y modelo | `IndicadoresOperativosService.OrigenIa` (campo nuevo `ia` de `GET /api/v1/admin/operations`, solo ADMIN) | Planes `AI` / `RULE_ENGINE` / `CONSERVED` creados en 24 h y 7 días; planes de IA por `model_name` en 7 días; `modeloConfigurado` (modelo efectivo) e `iaUtilizable` |
| Respuestas del proveedor | Mismo bloque | `enviosPorResultado24h` (estado del libro V59), `enviosRechazadosDefinitivos24h` (`ERROR_ENVIO` con http 401/403/404/422) y `rechazosDefinitivosDesdeArranque` (incluye las correcciones de sesión de la adaptación, que no pasan por el libro) |
| Errores definitivos de Replicate | `ReplicateTrainingPlanGenerator.enviar` (transporte común de generación y adaptación) | Un 401, 403, 404 o 422 escribe `REPLICATE_RECHAZO_DEFINITIVO http=… modelo=…` en ERROR y suma `ia.rechazo_definitivo`. Los demás 4xx (429…) suman `ia.rechazo_otro`. El desenlace no cambia: el mismo `AiProviderUnavailableException` y el mismo respaldo |
| Alertas | `VigilanteOperativo` (cada 15 min, formato `ALERTA_OPERATIVA tipo=…`) | `IA_PROVEEDOR_RECHAZO_DEFINITIVO` (ERROR, incremental, una vez por rechazo nuevo), `IA_RESPALDO_SOSTENIDO` (WARN: ≥ `min-plans` planes en 24 h y proporción de reglas > `max-rule-share`), `IA_SIN_PLANES_IA_7D` (ERROR). Ninguna con la IA no utilizable |
| Sonda de disponibilidad | `SondaDisponibilidadModelo` (cron diario 06:17; opcional al arrancar) | Un `GET /v1/models/{owner}/{model}`, **nunca un POST**. 200 → `DISPONIBLE` con `latest_version` (`MODELO_VERSION_CAMBIADA` si cambia); 404/401/403 → `MODELO_NO_DISPONIBLE` en ERROR; red, 5xx o 429 → `MODELO_SONDA_FALLO` en WARN. Resultado en `ia.modelo` |
| Medidores | Micrometer `fitsense.operaciones.planes_ia_24h`, `planes_reglas_24h`, `planes_ia_7d`, `planes_reglas_7d`, `ia_rechazos_definitivos_24h` | Sin endpoint nuevo expuesto (sigue solo `health`) |

**Propiedades nuevas** (valores por defecto seguros):

| Propiedad | Variable | Por defecto |
|---|---|---|
| `fitsense.ai.availability-probe.enabled` | `FITSENSE_AI_AVAILABILITY_PROBE_ENABLED` | `true` (solo actúa con la IA utilizable) |
| `fitsense.ai.availability-probe.cron` | `FITSENSE_AI_AVAILABILITY_PROBE_CRON` | `0 17 6 * * *` |
| `fitsense.ai.availability-probe.on-startup` | `FITSENSE_AI_AVAILABILITY_PROBE_ON_STARTUP` | `false` (recomendado `true` en staging) |
| `fitsense.operations.alerts.ai-fallback-min-plans-24h` | `FITSENSE_ALERT_AI_FALLBACK_MIN_PLANS` | `3` |
| `fitsense.operations.alerts.ai-fallback-max-rule-share` | `FITSENSE_ALERT_AI_FALLBACK_SHARE` | `0.5` |

**Contrato del panel.** `GET /api/v1/admin/operations` solo **gana** el objeto `ia` y dos claves en `contadores` (`ia.rechazo_definitivo`, `ia.rechazo_otro`); no desaparece ni cambia ningún campo. El panel de administración no vive en este repositorio: puede mostrar `ia` cuando se actualice, y el actual sigue funcionando sin cambios.

```json
"ia": {
  "iaUtilizable": true, "modeloConfigurado": "gpt-5.6-luna",
  "planesIa24h": 2, "planesReglas24h": 1, "planesConservados24h": 0,
  "planesIa7d": 9, "planesReglas7d": 2, "planesConservados7d": 3,
  "planesPorModelo7d": {"gpt-5.6-luna": 9},
  "enviosRechazadosDefinitivos24h": 0, "enviosPorResultado24h": {"SUCCEEDED": 3},
  "rechazosDefinitivosDesdeArranque": 0,
  "modelo": {"resultado": "DISPONIBLE", "modelo": "openai/gpt-5.6-luna", "http": 200, "version": "…",
             "versionCambiada": false, "comprobadoEn": "2026-12-19T06:17:00Z"}
}
```

**Pruebas** (todas sin red real):
- `SondaDisponibilidadModeloTest` (7): 200 con versión, cambio de versión, 404, 401/403, 500/429/red, desactivada y URL que no aplica. Ninguna hace POST.
- `ReplicateRechazoDefinitivoTest` (4): 401/403/404/422 definitivos y contados; 429/400 no; sin contadores no falla; clasificación de 400–499.
- `VigilanteOperativoIaTest` (6): IA apagada, rechazo incremental, respaldo sostenido con mínimo y umbral exacto, 7 días, umbrales inválidos y alertas sin datos personales.
- `ObservabilidadOrigenPlanesIT` (4, PostgreSQL real): recuentos por ventana, origen y modelo; rechazos definitivos del libro V59; endpoint ADMIN con el bloque `ia` sin correos ni token y 403 para USER; vigilante con datos reales.
- Siguen pasando `OperacionYExportacionIT`, `ReplicateRecuperacionTransporteTest`, `LogsSinDatosSensiblesIT` y la regresión completa.

**Pendiente del propietario:** crear en la herramienta de logs de Render o Railway la regla sobre `ALERTA_OPERATIVA` (tipos nuevos `IA_*` y `MODELO_*`). Esta implementación no lo configura.
