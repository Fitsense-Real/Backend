# 08 — Informe consolidado: integración en `develop`, Render y protección de documentos legales

Fecha: 19/12/2026. Continúa [00](00_INFORME_CONSOLIDADO.md).

**Sin despliegues ni sincronizaciones en Render, sin cambios en Railway, `main` ni las bases de datos, y sin llamadas de pago, correos ni notificaciones.** Datos sintéticos únicamente.


## 0. Corrección del 2026-12-20 (estado efectivo de Render)

La validación de 46ad1621 en Render (ver [09](09_REGISTRO_CONTROLADO_Y_CIERRE.md)) mostró que este informe y el 07 partían de un dato falso: **staging sí tiene documentos legales**. El panel de Render declara tres documentos `PUBLISHED`, versiones `T-STG-2026-11-29`, `P-STG-2026-11-29` y `CI-STG-2026-11-29`, con las páginas vivas de `koralabs.fit` y `effective-from` 2026-12-13. No están en `render.yaml`.

- **Consecuencia:** con #130 tal cual, el siguiente despliegue de staging habría fallado al arrancar, porque STAGING exigía `T-n`/`P-n`/`C-n`. #131 se mantuvo sin fusionar.
- **Decisión del propietario:** no eliminar ni renombrar esos documentos ni tocar sus aceptaciones históricas. Se admiten `T-STG-x`, `P-STG-x` y `CI-STG-x` **solo en STAGING**. PRODUCTION mantiene todas sus reglas y los rechaza (06 §2).
- Donde abajo se dice «`/legal-documents` vacío» o «staging sin documentos», léase «con los tres documentos `*-STG-*`».

## 1. PR

| PR | Rama → base | Estado | SHA |
|---|---|---|---|
| #118 Dockerfile de Render en `deploy/render/` + guarda de Railway en la CI | `infra/dockerfile-render-ruta-propia` → `develop` | **Fusionada** | merge `8484e71c` (head 433abbb7) |
| #128 Código de `generation` en `develop` + `render.yaml` de staging | `release/develop-cierre-tecnico` → `develop` | **Fusionada** | merge `46ad1621` (head f9d7e1f2) |
| #130 Protección de documentos legales por entorno real | `legal/validacion-documentos-produccion` → `generation` | **Fusionada** | merge `b08c0385` (head c8f775b1) |
| #131 Promoción de #130 a `develop` | `release/develop-proteccion-legal` → `develop` | **Abierta, NO fusionar** hasta validar 46ad1621 en Render. CI en verde (`package`, guarda de Railway, imagen) | head 81ed58d8 |
| #132 Esta documentación (07, 08 y la evidencia) | `docs/cierre-render-develop` → `generation` | Se fusiona con la CI en verde | — |

**SHA finales:**

| Rama | SHA | Nota |
|---|---|---|
| `generation` | **b08c0385** | más la fusión de #132 (solo documentación) |
| `develop` | **46ad1621** | |
| `main` | 27800dce | sin cambios |

**Orden de las fusiones:**

1. #118, primero: la infraestructura. Con Auto Sync y Auto-Deploy apagados no tuvo efecto en Render; la API de despliegues de GitHub lo confirma.
2. #128 rehecha sobre `develop`+#118: fusión sin conflictos, `mvnw` en 100755 y `render.yaml` revisado.
3. #130 en `generation`, de forma independiente.

## 2. CI y pruebas

| Qué | Resultado |
|---|---|
| CI de #118 (head 433abbb7) y *push* de `develop` 8484e71c | verde |
| CI de #128 (head f9d7e1f2): `package`, guarda «Despliegue de Railway sin Dockerfile en la raíz», `docker build -f deploy/render/Dockerfile .` | verde, todos los pasos |
| *Push* de `develop` 46ad1621 | verde |
| CI de #130 (`verify -Pintegration`) | verde |
| Regresión local completa de #130 (`./mvnw verify -Pintegration`) | **1847 unitarias y 1038 IT, 0 fallos**, BUILD SUCCESS. Antes: 1790 + 1031 |
| Pruebas nuevas | `DocumentosLegalesEntornoTest` (53), `EntornoDeDespliegueTest` (4) y `DocumentosLegalesProduccionIT` (7, aplicación real con perfil `prod` y PostgreSQL desechable) |
| Ensayo de staging con el jar de `develop` 46ad1621 | 16/16 llamadas; Flyway V66 (69 aplicadas, 0 fallidas); plan `RULE_ENGINE`; 0 peticiones a Replicate; `CORREO transporte=none`; D6 `NOT_APPLICABLE`; 0 correos o tokens en el registro. Ver [07 §5](07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md) |

## 3. `render.yaml` final y valores para Render

Detalle y procedimiento en [07](07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md).

**Se conserva:**

- servicio `kora-backend-staging`, rama `develop`, región `ohio`, plan `free`;
- contexto `.` (la raíz), health check `/actuator/health`, `autoDeployTrigger: checksPass`;
- conexión a Neon (`SPRING_DATASOURCE_*` y `DB_PASSWORD` como `sync: false`), `JWT_SECRET` generado y `FITSENSE_FLYWAY_MIGRATE` como `sync: false`.

**Cambia:** `dockerfilePath: ./deploy/render/Dockerfile`.

**Se añade:**

| Variable | Valor |
|---|---|
| `FITSENSE_DEPLOYMENT_ENVIRONMENT` | `STAGING` |
| `FITSENSE_MAIL_TRANSPORT` | `none` |
| `FITSENSE_PASSWORD_RESET_DELIVERY` | `none` |
| `FITSENSE_PUSH_ENABLED` | `"false"` |
| `FITSENSE_AI_BASE_URL` | `https://api.replicate.com/v1/models/openai/gpt-5.6-luna/predictions` |
| `FITSENSE_AI_MODEL` | `gpt-5.6-luna` |
| `FITSENSE_AI_SESSION_QUALITY` | `OBSERVE` |
| `FITSENSE_AI_AVAILABILITY_PROBE_ON_STARTUP` | `"true"` |

**Se mantiene** `FITSENSE_AI_ENABLED="false"`: es la primera validación, sin coste.

**Otros puntos:**

- **Versión evaluada de Luna:** `243bda861594aa4e66b6c63b1358456a94cb4b6abeeff108cb7484e9352c48d0`. El endpoint oficial no la fija; la sonda la registra cuando la IA está activa.
- **D6:** desactivado. No hay variable en el backend y no hay documentos con `reconsent-required`. En Mobile sigue `STUDY_RECONSENT_ENABLED=false`.
- **Variables que solo están en el panel** ([07 §3.2](07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md)):
  - deben **no existir**: `REPLICATE_API_TOKEN`, `FITSENSE_MAIL_API_KEY`, las credenciales de Firebase, `FITSENSE_LEGALDOCUMENTS_*` y `FITSENSE_CONSENT_ENFORCE_ON_SIGNUP`;
  - `FITSENSE_FLYWAY_MIGRATE` debe estar en `false`, vacía o borrada.

## 4. *Failed sync* del Blueprint

**Comprobado:**

- `render.yaml` no cambió entre la creación del Blueprint (50d2376c) y #118.
- Render desplegó `36a34d2f` con éxito seis veces, del 08/12 al 13/12.
- La configuración del panel coincide con `render.yaml` en el servicio, la región, el plan, la rama, el Dockerfile Path y el contexto.
- Tras #118, el Dockerfile Path del panel (`./Dockerfile`) ya no existe en `develop`. Hay que sincronizar o cambiarlo a mano antes de cualquier despliegue de `develop`.

**Hipótesis (sin verificar):** no hay clave de la API de Render y la documentación de Render no es accesible desde la sesión.

- **H1:** `FITSENSE_FLYWAY_MIGRATE` (`sync: false`) se borró del panel, como indicaba su comentario.
- **H2:** ajustes cambiados a mano (Auto-Deploy) frente a `autoDeployTrigger: checksPass`.
- **H3:** la aplicación de GitHub de Render perdió acceso al repositorio.
- **H4:** un campo que no se admite en el plan Free.

**El primer paso del procedimiento es leer el mensaje exacto del error.**

## 5. Procedimiento: resumen de [07 §4 y §6](07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md)

1. Leer el error del *Failed sync* y corregir la causa en el panel.
2. Hacer una copia de Neon staging.
3. *Manual Sync*, comprobando que los cambios son **solo** `dockerfilePath`, las 9 variables nuevas y, quizá, Auto-Deploy. Si aparece cualquier otra cosa, no aplicar.
4. La sincronización puede desplegar 46ad1621 y volver a activar Auto-Deploy (`checksPass`). Si no despliega: *Deploy latest commit*.
5. Comprobar que el build usa `deploy/render/Dockerfile` y que el health check queda en `UP`.
6. Validación sin coste:
   - health;
   - `/legal-documents` con los tres documentos de prueba del panel (`T-STG-2026-11-29`, `P-STG-2026-11-29` y `CI-STG-2026-11-29`; corrección del 2026-12-20, ver §0);
   - flujo con un usuario sintético (registro, consentimientos `NOT_APPLICABLE`, plan del motor de reglas, sesión, dolor, adaptaciones);
   - `/admin/operations` con `ia.iaUtilizable=false` y `modelo.resultado=DESACTIVADA`;
   - sin correo, sin push y sin llamadas a Replicate.
7. Decidir si Auto-Deploy queda activo.

**Reversión:**

- Si el build falla, Render mantiene `36a34d2` en marcha; se corrige el Dockerfile Path y se vuelve a desplegar.
- Si la validación falla, *Rollback* a `36a34d2`.
- Para revertir el código, `git revert -m 1 46ad1621` en una PR. **No** revertir #118 sin devolver antes el Dockerfile Path a `./Dockerfile`.
- Neon no se toca: no hay migraciones.

## 6. Protección de documentos legales (#130)

Detalle en [06](06_PROTECCION_DOCUMENTOS_LEGALES.md).

- **Entorno real** (`FITSENSE_DEPLOYMENT_ENVIRONMENT`):
  - con el perfil `prod` y sin declarar, el entorno es `PRODUCTION` (Railway no cambia nada);
  - Render declara `STAGING`;
  - `DEVELOPMENT` con `prod` no arranca.
- **STAGING y PRODUCTION:** versiones `T-n`, `P-n` o `C-n` según el tipo.
- **PRODUCTION:**
  - URL exacta `https://koralabs.fit/{terminos|privacidad|consentimiento}-<versión>.html`;
  - referencia de aprobación sin plantilla ni marcas de pruebas.
  - Un documento de staging copiado a producción **no arranca**.
- **Todos los entornos:**
  - sin empates de `effective-from` por tipo;
  - sin documentos, la aplicación arranca y Mobile mantiene el registro cerrado.
- **Validar el formato no es una aprobación legal.** El backend solo exige que la aprobación del responsable del estudio esté declarada.

## 7. Coordinación entre repositorios

**Mobile #57**, integrada en `develop` como `0644469`, y **#48**, la promoción de esa `develop` (head `0644469`) a `main`:

- Compatibles con el Backend actual y con #130.
- Lee `/legal-documents` sin suponer ningún formato de versión. Exige `https` y un host, que la URL de `koralabs.fit` cumple.
- `apiErrorCode` toma el primer código de `details`, así que los 422 de `POST /users/me/consents` (`details[0]`: `RECONSENTIMIENTO_NO_REQUERIDO`, `VERSION_NO_VIGENTE`, `REINCORPORACION_NO_PERMITIDA`) se reconocen.
- `apiErrorReason` lee `details[1]` solo para `RECONSENTIMIENTO_PENDIENTE` en la generación. Coincide con el `GlobalExceptionHandler`.
- D6 sigue apagado por `STUDY_RECONSENT_ENABLED`. **No hay discrepancias.**

**Landing:**

- Se le informaron los controles definitivos de versión y URL.
- Su herramienta `tools/versiones-legales.js --backend` genera exactamente la forma exigida.

## 8. Bloqueos reales para la promoción a producción

| # | Bloqueo | Quién |
|---|---|---|
| P1 | **Validar staging** (46ad1621) con el procedimiento de 07, incluida la causa del *Failed sync* | Propietario |
| P2 | **Documentos legales aprobados** (T-1, P-1, C-1) con referencia real, publicados como copias fijas en `koralabs.fit`. Sin ellos, el registro sigue cerrado en Mobile | Responsable del estudio y Landing |
| P3 | **Railway, antes de promover a `main`:**<br>– que `FITSENSE_DEPLOYMENT_ENVIRONMENT` **no exista**;<br>– `FITSENSE_AI_ENABLED` explícito (el valor por defecto del código es `true`);<br>– si la IA se activa, `REPLICATE_API_TOKEN` y la autorización de gasto;<br>– `FITSENSE_LEGALDOCUMENTS_*` solo con la salida de la herramienta de Landing;<br>– una copia de PostgreSQL verificada antes de desplegar. `main` y `develop` están ya en V66, así que la promoción no migra; si una migración nueva llegara antes, se activa `FITSENSE_FLYWAY_MIGRATE=true` solo en ese despliegue | Propietario |
| P4 | Decisiones académicas de D6 (D6-a…g) antes de activarlo | Comité o responsable |
| P5 | Autorización de gasto para validar la IA real (Luna) en staging o producción | Propietario |
| P6 | `main` no contiene nada de esto: la promoción `develop` → `main` es una operación sobre producción y queda fuera de esta orden | Propietario |

## 9. Acciones del propietario, en orden

1. Seguir [07 §4](07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md) en Render: leer el error, copia de Neon, sincronización manual con revisión de cambios, despliegue y validación.
2. Si staging valida: fusionar **#131** en `develop` y desplegar. Comprobar `ENTORNO_DESPLIEGUE entorno=STAGING perfil_prod=true` en el registro.
3. Decidir si Auto-Deploy queda en `checksPass` o pasa a `off`.
4. Pasar el procedimiento de promoción a producción (P3) cuando los documentos estén aprobados (P2).
