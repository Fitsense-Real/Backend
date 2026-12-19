# D6 · preparación técnica del reconsentimiento

**Fecha:** 19/12/2026. **Orden:** cierre técnico integral, fase 5, «Preparar el reconsentimiento D6».
**Contrato:** el que se acordó con Mobile (Mobile PR #55, `docs/estudio/D6_RECONSENTIMIENTO.md`, commit 190829f, B1–B13), después de la auditoría D6 del 17/12/2026.

**Estado:** el mecanismo está implementado, pero **apagado por omisión**. Mientras ninguna versión del consentimiento informado se publique con `reconsent-required=true`, el comportamiento es el de siempre. Marcar una versión exige un documento `PUBLISHED` con su referencia de aprobación. El backend **no decide** qué cambio es sustancial, qué plazo hay ni qué se hace con los datos.

## 1. Qué hace el backend

| Contrato | Implementación |
|---|---|
| B1, B8 | Dos campos nuevos en `fitsense.legal-documents.items[i]`: `reconsent-required` (false por omisión) y `reconsent-grace-days` (opcional). Si una versión marcada no es un `STUDY_PARTICIPATION` `PUBLISHED` con `approval-reference`, la aplicación **no arranca**. Tampoco arranca si hay un plazo sin marcado o un plazo negativo. |
| B2 | `GET /users/me/consents` añade al final `studyReconsent: {status, acceptedVersion, currentVersion, requiredSince, deadline}`. Los valores de `status` son `NOT_APPLICABLE`, `NOT_REQUIRED` y `PENDING`. |
| B3, B12 | `POST /users/me/consents {STUDY_PARTICIPATION, documentVersion}` se acepta **solo con `PENDING`** y solo para la versión vigente. Crea una fila nueva con `BOTON_RECONSENTIR` y `APP`; la fila anterior se conserva. Es idempotente: repetir la petición devuelve la misma fila con 201. Bajo concurrencia también queda una sola fila (`ON CONFLICT … DO NOTHING` sobre `ux_uc_vigente`, nunca un 409). |
| B4 | Códigos 422 en `details[0]`: `REINCORPORACION_NO_PERMITIDA` (cuenta retirada, no participante, inactiva o sin un consentimiento válido anterior; `withdrawn_at` no cambia nunca), `RECONSENTIMIENTO_NO_REQUERIDO`, `VERSION_NO_VIGENTE` y `DOCUMENTO_NO_PUBLICADO`. |
| B5 | `users.consent_version` se actualiza en la misma transacción. `consentimientoValido` acepta `CASILLA_REGISTRO` y `BOTON_RECONSENTIR`. Solo deja de valer el consentimiento anterior si hay un **plazo aprobado y vencido** (el día del plazo todavía cuenta), y solo con el registro definitivo (opción A con `enforce-on-signup=true`). |
| B6 | `ParticipacionNoVigenteException` añade `details[1] = RECONSENTIMIENTO_PENDIENTE` cuando esa es la causa. `details[0]` sigue igual. |
| B7 | No hay un endpoint de rechazo. Quien no acepta puede retirarse o eliminar su cuenta con los flujos existentes. |
| B9 | `PENDING` solo se da si la persona tiene un consentimiento **válido** anterior. Las cuentas con `MVP-1.0`, con `CASILLA_SIN_VERSION_CONFIRMADA` o retiradas reciben `NOT_APPLICABLE`. El reconsentimiento nunca sirve para inscribirse. |
| B10 | La aceptación y la retirada bloquean la fila de `users` con `FOR UPDATE` dentro de su transacción. Una retirada y una aceptación simultáneas no dejan ningún consentimiento vigente después de la retirada (R-22, cinco repeticiones). |
| B11 | Versiones saltadas: se acepta siempre la vigente. `requiredSince` es la fecha `effective-from` de la versión **marcada más antigua** que no se ha aceptado (ver la decisión técnica T-2). |
| B13 | Exportación seudonimizada: dos columnas nuevas al final, `consent_version_at_week` (la versión aceptada al terminar la semana) y `reconsent_pending` (la semana empezó con un reconsentimiento pendiente; la semana en que se acepta cuenta como pendiente). Que esto cambie o no `primary_analysis_eligible` lo decide `fitsense.research.reconsent-pending-week`, que es `IGNORE` por omisión. La cabecera `X-Kora-Reconsent-Pending-Week` y el registro `ADMIN_EXPORT` indican qué política se aplicó. |

No hay ninguna migración: V63 ya tiene todo lo necesario.

## 2. Decisiones técnicas tomadas aquí (revisables)

| # | Decisión | Por qué |
|---|---|---|
| T-1 | Sin `reconsent-grace-days`, nadie pierde los planes: `PENDING` no vence nunca. | Dejar a alguien sin planes es una política. Sin un plazo aprobado, el backend solo informa. |
| T-2 | Una versión marcada se considera cubierta si se aceptó esa versión o una posterior, según `effective-from`. `requiredSince` y `deadline` se calculan sobre la marcada más antigua sin cubrir. | Así, de v1 a v3 con v2 marcada y v3 editorial, sigue pendiente. Con la regla «solo la vigente», v3 lo habría dejado en `NOT_REQUIRED`, y eso sería una puerta trasera. Si la vigente está marcada, el resultado es el mismo que el de B11. |
| T-3 | Una versión aceptada que ya no está declarada en `fitsense.legal-documents` no cubre ninguna versión marcada. | No tiene fecha con la que compararse: lo prudente es pedirla. |
| T-4 | La aceptación tiene que ser **anterior** al día en que empieza la semana; la semana de la aceptación sale como `reconsent_pending=true`. | Es lo mismo que con la retirada: esa semana está incompleta. |
| T-5 | Para el historial de la exportación no se tiene en cuenta `withdrawn_at` de la fila de consentimiento. | Las semanas posteriores a la retirada ya las excluye la regla de la retirada (`SemanasDeInvestigacion`). |

## 3. Decisiones académicas pendientes (no las toma el backend)

| # | Decisión | Mecanismo preparado |
|---|---|---|
| D6-a | Qué cambio del consentimiento es sustancial y obliga a volver a aceptar | `reconsent-required` por versión, con `approval-reference` |
| D6-b | Si hay plazo y de cuántos días | `reconsent-grace-days`, vacío por omisión |
| D6-c | Qué pasa con el plan de la semana en curso cuando vence el plazo | Hoy no se genera ni se publica ningún plan nuevo, y el que ya está publicado no se toca |
| D6-d | Qué datos se usan entre la versión nueva y la aceptación | `fitsense.research.reconsent-pending-week`: `IGNORE` (por omisión), `FLAG` o `EXCLUDE` |
| D6-e | Si se avisa por correo o push, y con qué textos | Nada implementado: no se envía nada |
| D6-g | Qué hacer con las cuentas `MVP-1.0` o `CASILLA_SIN_VERSION_CONFIRMADA` | `NOT_APPLICABLE`: ni se les pide nada ni se las inscribe |

## 4. Pruebas

| Prueba | Qué comprueba | Resultado |
|---|---|---|
| `ReconsentimientoReglaTest` (8) | La regla sin base de datos: `PENDING`, el plazo, las versiones saltadas, un cambio editorial, B9, una versión desconocida, la validación B8 y la condición SQL sin versiones marcadas | 8/8 |
| `ReconsentimientoD6IT` R-16 | Una cuenta retirada recibe 422 `REINCORPORACION_NO_PERMITIDA` antes y después de CI2, y `withdrawn_at` no cambia | OK |
| R-17 | Antes de CI2: `NOT_REQUIRED`. Después: `PENDING`, luego 201, la fila v1 se conserva, la respuesta es idempotente y `consent_version` cambia | OK |
| R-18 | Sigue siendo elegible dentro del plazo. Al vencer deja de serlo y `details[1]` vale `RECONSENTIMIENTO_PENDIENTE`. Vencer el plazo no es una retirada, y aceptar después le devuelve la elegibilidad | OK |
| R-21 | Dos aceptaciones simultáneas dejan una sola fila, con la misma respuesta | OK |
| R-22 | Retirada y aceptación simultáneas (×5): la cuenta acaba retirada y sin ningún consentimiento vigente | OK |
| R-20/B13 | La exportación lleva las dos columnas al final. Con `IGNORE` la elegibilidad no cambia; con `FLAG` y `EXCLUDE` funciona como se espera | OK |
| Regresión | `./mvnw verify -Pintegration` completa | Ver la PR |

Todos los documentos (`PRUEBA-CI1`, `PRUEBA-CI2`) y todas las cuentas (`@pruebas.invalid`) son sintéticos. No se envía ningún correo ni ningún push.

## 5. Mobile

El contrato no cambia respecto de B1–B13: se usan los mismos nombres (`studyReconsent`, `REINCORPORACION_NO_PERMITIDA`, `BOTON_RECONSENTIR`) y el mismo `POST /users/me/consents`. Mobile no tiene que implementar nada hasta que el responsable del proyecto autorice activar una versión marcada.
