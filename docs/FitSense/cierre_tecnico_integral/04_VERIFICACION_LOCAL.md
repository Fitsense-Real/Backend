# 04 — Verificación local previa a staging (sin Render, Neon ni Replicate)

Todo con datos sintéticos (`@pruebas.invalid`), PostgreSQL 16 desechable (Testcontainers o Docker) y **ninguna llamada de pago**.

## 1. Regresiones completas (`./mvnw verify -Pintegration`)

| Árbol | Unitarias | Integración | Resultado |
|---|---|---|---|
| `generation` 7de50769 + #119 + #120 + #122 + #123 (integración temporal, mismo árbol que `generation` 028141cc tras las fusiones) | 1748, 0 fallos, 1 omitida | 1019, 0 fallos, 72 omitidas (opt-in: Replicate real, K20, etc.) | **BUILD SUCCESS** |
| 028141cc + observabilidad (#124) + V32 (#125) + D6 (#126) | 1790, 0 fallos, 1 omitida | 1031, **1 fallo**, 72 omitidas | Un único fallo: `RetiradaEInvestigacionIT.retiradaConPlanActivo` fijaba la cabecera exacta de la exportación, y D6 añade dos columnas al final. Corregido en #126. Con la corrección, `RetiradaEInvestigacionIT`, `SemanaDeRetiradaIT`, `RetiradaSemanaExcluidaIT`, `ReconsentimientoD6IT` y `ConsentimientoYEdadIT` dan 20/20 |
| Tras cada fusión | CI de GitHub (`verify -Pintegration`) en cada PR sobre la base vigente y en el push a `generation` | — | Ver [00](00_INFORME_CONSOLIDADO.md) |

## 2. Cobertura por área (pruebas de la regresión)

| Área | Pruebas representativas | Estado |
|---|---|---|
| Flyway y PostgreSQL | Todas las IT arrancan sobre PostgreSQL 16 vacío con V1…V66. Ensayo (§3): 69 migraciones aplicadas hasta V66, ninguna fallida | OK |
| Generación | `PlanGenerationPipeline*`, `Plan55/58/60*IT`, `OperacionesIaV66IT`, `ReanudacionConReplicateSimuladoIT` | OK |
| Adaptación | `AdaptedWeek*`, `A01*` (sin red), `RedisenoFatigaGmIT`, `ReparacionLinajeIT` | OK |
| Validadores | `PlanDraftValidator*`, V24/V25/V27, **V28** (`CalidadSesion*`, OFF/OBSERVE/ENFORCE), `ConfiguracionEvaluadaTest` | OK |
| Dolor | `O12DolorProgresionEncendidaIT`, `DolorFamiliaEquivalenteIT`, exclusiones SUST-SEG-1 | OK |
| Progresión | `ProgresionIT`, `ProgresionReservaIT`, `ProgresionFactibilidadIT`, `ProgresionCienPorCienIT` (+2 de V32). **Equivalencia:** 150 líneas de decisión idénticas en 6 ITs, y el bloque P de K20 idéntico en DETERMINISTA y SIMULADA (`progresion_sin_paso/`) | OK |
| Motor de respaldo | `PlanGenerationPipelineCircuitBreakerTest`, `ReanudacionConReplicateSimuladoIT#errorDefinitivoDelProveedor`, `ReplicateRechazoDefinitivoTest`, `ObservabilidadOrigenPlanesIT` | OK |
| Logs sin datos sensibles | `LogsSinDatosSensiblesIT` | OK |

## 3. Ensayo de staging con el jar real (`evidencia/ensayo_staging/`)

`ensayo_staging_local.sh` arranca el **jar empaquetado del árbol final** (`generation` 98e24d7d + #124, el contenido de `generation` tras la última fusión) con:

- el perfil `prod` y las variables propuestas para staging ([02](02_STAGING_RENDER_Y_PR118.md) §5), con la IA **encendida**: `FITSENSE_AI_SESSION_QUALITY=OBSERVE` y la sonda al arrancar;
- un PostgreSQL 16 vacío;
- un **Replicate falso** en 127.0.0.1 que simula un modelo retirado (404 en la ficha y en el POST).

La única desviación del entorno real es que el ensayo usa HTTP local con `X-Forwarded-Proto: https`.

| Comprobación | Resultado |
|---|---|
| Arranque en perfil `prod` | OK (≈ 12 s) |
| Flyway sobre base vacía | 69 migraciones aplicadas, ahora en **V66**, 0 fallidas |
| Sonda al arrancar | `ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE modelo=openai/gpt-5.6-luna http=404`. Un único GET a la ficha y ningún POST de la sonda |
| Generación con el proveedor rechazando | Un solo POST, `REPLICATE_RECHAZO_DEFINITIVO http=404 modelo=gpt-5.6-luna`, sin reintentos. `GENERACION_TIEMPOS … origen=RESPALDO motivo_respaldo=PROVEEDOR`. El plan se publica con `generation_source=RULE_ENGINE`. **El usuario recibe 201 y un plan válido** |
| Flujo de usuario | Registro, login, consentimientos (`studyReconsent.status=NOT_APPLICABLE`: D6 apagado), perfil, generación, plan actual, inicio y fin de sesión con un ejercicio omitido por dolor, omisión de sesión, exclusiones por dolor y adaptaciones: **16/16 llamadas con el código esperado** |
| Panel `GET /api/v1/admin/operations` | Los campos existentes no cambian. El campo nuevo `ia` trae `iaUtilizable=true`, `modeloConfigurado=gpt-5.6-luna`, `planesReglas24h=1`, `planesIa24h=0`, `enviosRechazadosDefinitivos24h=1` y `modelo.resultado=NO_DISPONIBLE http=404` |
| Datos sensibles en el log | 0 apariciones de correos, del token ficticio y de `Bearer` |

Segunda ejecución con **`IA_ENSAYO=false`**, la configuración recomendada para staging mientras no se autorice gasto (`ia_apagada/`):

- 16/16 llamadas.
- **Ninguna petición** al Replicate falso: ni sonda ni POST.
- `GENERACION_TIEMPOS … motivo_respaldo=IA_APAGADA` y plan `RULE_ENGINE`.
- Panel: `iaUtilizable=false`, `modelo.resultado=DESACTIVADA`.
- 0 líneas `ERROR`.

Evidencia: `evidencia/ensayo_staging/ia_encendida_modelo_retirado/` e `ia_apagada/`, con consola, panel, consentimientos, peticiones al Replicate falso y log del backend sin secretos.

**Límites del ensayo:**

- No sustituye a Render: ni su red, ni Neon, ni los secretos reales.
- No ejerce el cierre semanal real (depende del reloj). La adaptación, el dolor y la progresión semana a semana los cubren las IT de §2, que mueven el reloj.
- No llama al Replicate real, por orden: sin gasto.
