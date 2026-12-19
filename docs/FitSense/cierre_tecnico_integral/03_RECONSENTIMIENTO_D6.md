# 03 — Reconsentimiento D6: preparado técnicamente y decisiones pendientes

Detalle completo: `docs/FitSense/d6_reconsentimiento/PREPARACION_TECNICA_D6.md` (llega con la PR de D6). Contrato de Mobile: Mobile PR #55, `docs/estudio/D6_RECONSENTIMIENTO.md` (B1–B13, pruebas R-16…R-23).

## 1. Lo técnico, ya implementado (apagado por defecto)

| Requisito | Implementación |
|---|---|
| Aceptación expresa y versionada | `reconsent-required` por versión de `STUDY_PARTICIPATION`, con validación al arrancar: publicada y con `approval-reference`. Evidencia `BOTON_RECONSENTIR`. Solo se acepta la versión vigente |
| Participantes pendientes | `GET /api/v1/consents` → `studyReconsent` {`status`, `acceptedVersion`, `currentVersion`, `requiredSince`, `deadline`} |
| No reactivar retirados | La aceptación de una cuenta retirada o inactiva da `REINCORPORACION_NO_PERMITIDA`. La retirada bloquea primero la fila del usuario |
| Idempotencia y concurrencia | `FOR UPDATE` sobre el usuario. `INSERT … ON CONFLICT DO NOTHING` sobre el índice único parcial existente. Repetir la aceptación devuelve la misma fila. Probado con 5 peticiones simultáneas (R-22) |
| Trazabilidad para exportaciones y analítica | Columnas `consent_version_at_week` y `reconsent_pending` al final del CSV, cabecera `X-Kora-Reconsent-Pending-Week` y política registrada en la auditoría de la exportación. La misma regla de elegibilidad para la exportación y la analítica |

Sin ninguna versión marcada, el comportamiento es **idéntico** al actual: la regresión completa lo confirma.

## 2. Decisiones técnicas tomadas (revisables): T-1…T-5

La principal: **sin plazo aprobado, nadie pierde los planes** (`PENDING` no vence nunca). Dejar a alguien sin planes es una política, no una decisión técnica.

## 3. Decisiones académicas pendientes (el backend no las toma)

| Id | Decisión | Mecanismo preparado |
|---|---|---|
| D6-a | Qué cambio del consentimiento es sustancial | `reconsent-required` + `approval-reference` por versión |
| D6-b | Plazo, y de cuántos días | `reconsent-grace-days` (vacío) |
| D6-c | Qué pasa con el plan al vencer el plazo | Hoy: no se genera ni se publica ningún plan nuevo, y el publicado no se toca |
| D6-d | Uso de los datos entre la versión nueva y la aceptación | `fitsense.research.reconsent-pending-week` = `IGNORE` (por omisión) / `FLAG` / `EXCLUDE` |
| D6-e | Avisos por correo o push, y sus textos | No implementado: no se envía nada |
| D6-g | Cuentas `MVP-1.0` o `CASILLA_SIN_VERSION_CONFIRMADA` | `NOT_APPLICABLE`: ni se les pide nada ni se las inscribe |

Ninguna de estas decisiones se ha tomado unilateralmente. Para activar D6 hace falta:

1. una versión nueva del consentimiento aprobada, con su referencia;
2. las decisiones D6-a, b, c y d;
3. la configuración correspondiente;
4. la versión de Mobile que implemente la pantalla de reconsentimiento.
