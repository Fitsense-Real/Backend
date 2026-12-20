# 07 — Render: Blueprint, configuración de staging y despliegue controlado

Sustituye a los §4 y §5 de [02](02_STAGING_RENDER_Y_PR118.md) y amplía [05](05_DESPLIEGUE_Y_REVERSION.md), ahora que el propietario ha verificado la configuración efectiva. Desde esta sesión **no se ha sincronizado ni desplegado nada** en Render, Railway ni Neon.

## 1. Situación

### 1.1 Configuración de Render verificada por el propietario (19/12/2026)

| Campo | Valor |
|---|---|
| Blueprint | `kora-staging`, en estado **Failed sync**; el servicio sigue desplegado |
| Servicio | `kora-backend-staging`, **gestionado por el Blueprint** |
| Repositorio / rama | `Fitsense-Real/Backend` / `develop` |
| Región / plan | Ohio / Free |
| Blueprint Path | `render.yaml` |
| Dockerfile Path actual | `./Dockerfile` |
| Docker Build Context / Root Directory | `.` / vacío |
| Commit desplegado | `36a34d2` |
| Auto Sync y Auto-Deploy | **desactivados temporalmente** |

### 1.2 Estado después de esta sesión

| Rama | SHA | Contenido |
|---|---|---|
| `develop` | **46ad1621** | #118 (Dockerfile en `deploy/render/`) y #128 (código de `generation` y `render.yaml` de staging). CI en verde. **Sin desplegar** |
| `main` | 27800dce | Sin cambios. Railway, sin tocar |

**Comprobado desde aquí:**

- La API de despliegues de GitHub no registra ningún despliegue de Render después de las fusiones. El último sigue siendo `36a34d2f`, del 13/12/2026 a las 23:59 UTC. Confirma que Auto-Deploy está apagado.
- Railway solo ha desplegado commits de `main`: ninguno de sus despliegues es de un commit exclusivo de `develop`.

## 2. Por qué falla la sincronización del Blueprint

**No se puede leer el error desde esta sesión.** No hay clave de la API de Render (se declinó) y la documentación de `render.com` no es accesible desde la red de la sesión. Lo siguiente separa lo comprobado de lo supuesto.

### 2.1 Hechos comprobados

1. `render.yaml` **no ha cambiado en `develop` desde que se creó el Blueprint** (commit 50d2376c, 08/12/2026) hasta la fusión de #118. La sincronización fallida no la provocó un cambio del archivo.
2. Render desplegó `36a34d2f` con éxito seis veces entre el 08/12 y el 13/12 (API de despliegues de GitHub). La conexión con el repositorio y la construcción del Dockerfile funcionaban.
3. El Blueprint, `render.yaml` y el panel coinciden en el servicio, la rama, la región, el plan, el Dockerfile Path y el contexto (§1.1).
4. Antes de #118, el panel y `render.yaml` estaban de acuerdo en el Dockerfile Path. Después de #118, `render.yaml` dice `./deploy/render/Dockerfile` y el panel sigue en `./Dockerfile`, que ya no existe en `develop`. **Hasta que se sincronice, un despliegue manual de `develop` fallaría en la construcción**, aunque el servicio actual seguiría en marcha.

### 2.2 Hipótesis (sin verificar; ordenadas de más a menos probable según el código y el historial)

| # | Hipótesis | Por qué es plausible | Cómo confirmarla |
|---|---|---|---|
| H1 | **Variables `sync: false` sin valor o borradas en el panel.** `render.yaml` declara `FITSENSE_FLYWAY_MIGRATE` como `sync: false` y su comentario dice «después se borra». Si se borró del servicio, el Blueprint la declara y el servicio no la tiene | Es el único cambio del panel que el propio archivo pide | El detalle del error de la sincronización nombra la variable |
| H2 | **Ajustes cambiados a mano que el Blueprint no puede conciliar** (p. ej. Auto-Deploy apagado en el panel frente a `autoDeployTrigger: checksPass`) | Auto Sync y Auto-Deploy se apagaron a mano | El error o la vista previa de la sincronización muestran el campo |
| H3 | **Acceso de Render a GitHub** (permisos de la aplicación de GitHub de Render sobre la organización o el repositorio) | La sincronización lee `render.yaml` de GitHub; si la aplicación perdió acceso después del 13/12, falla aunque el servicio siga en marcha | Render → Account/Workspace settings → GitHub: el repositorio sigue autorizado |
| H4 | **Campo no admitido en el plan o con un valor que Render no acepta** (`healthCheckPath`, `autoDeployTrigger` o `generateValue` en Free) | Menos probable: el Blueprint se creó con este mismo archivo | El error menciona el campo |

**Ninguna se da por cierta.** El paso 1 del procedimiento (§4) es leer el mensaje exacto del error antes de tocar nada.

## 3. Valores exactos para staging

### 3.1 `render.yaml` final (`develop` 46ad1621)

El servicio, la rama, la región, el plan, el contexto, el health check, `autoDeployTrigger`, las variables `sync: false` y `JWT_SECRET` **no cambian** respecto a la versión que creó el Blueprint. Cambia `dockerfilePath` y se añaden 9 variables con valor fijo:

| Variable / campo | Valor | Origen y efecto |
|---|---|---|
| `dockerfilePath` | `./deploy/render/Dockerfile` (contexto `.`, la raíz) | #118. Railway (producción) dejaría de usar su builder nativo si hubiera un `Dockerfile` en la raíz de `main` |
| `SPRING_PROFILES_ACTIVE` | `prod` | Sin cambios |
| `SERVER_PORT` / `TZ` | `10000` / `UTC` | Sin cambios |
| `FITSENSE_DEPLOYMENT_ENVIRONMENT` | `STAGING` | **Nueva.** Entorno real para la protección de documentos legales (#130). El código actual de `develop` la ignora. **No ponerla nunca en Railway** |
| `FITSENSE_MAIL_TRANSPORT` | `none` | **Nueva.** Sin correo de Resend: recuperación y eliminación web no envían nada (`CORREO transporte=none` al arrancar). Es el valor por defecto del código |
| `FITSENSE_PASSWORD_RESET_DELIVERY` | `none` | **Nueva.** Sin envío del código de recuperación. Es el valor por defecto |
| `FITSENSE_PUSH_ENABLED` | `"false"` | **Nueva.** Sin FCM. Es el valor por defecto |
| `FITSENSE_AI_ENABLED` | `"false"` | Sin cambios. **Sin llamadas de pago.** Ojo: el valor por defecto del código es `true`, así que esta línea tiene que seguir en `render.yaml` |
| `FITSENSE_AI_BASE_URL` | `https://api.replicate.com/v1/models/openai/gpt-5.6-luna/predictions` | **Nueva.** GPT-5.6 Luna, el modelo sustituto seleccionado. Explícita aunque coincide con el valor por defecto |
| `FITSENSE_AI_MODEL` | `gpt-5.6-luna` | **Nueva.** Etiqueta del modelo en el registro y en el panel |
| `FITSENSE_AI_SESSION_QUALITY` | `OBSERVE` | **Nueva.** V28 registra `CALIDAD_SESION_IA` sin rechazar. Con la IA apagada no hay nada que observar |
| `FITSENSE_AI_AVAILABILITY_PROBE_ON_STARTUP` | `"true"` | **Nueva.** Sonda gratuita (GET de la ficha del modelo) al arrancar. Con la IA apagada no se ejecuta |

**Versión de Luna:** el backend llama al endpoint oficial del modelo, que siempre usa la última versión publicada. No se fija ninguna versión, y fijarla cambiaría el formato de la llamada. La versión evaluada (B′ del 17/12/2026, `aceptacion_calidad_sesion_ia/evidencia/reevaluacion_B/versiones.txt`) es:

```
243bda861594aa4e66b6c63b1358456a94cb4b6abeeff108cb7484e9352c48d0
```

Cuando se active la IA, el arranque registra `MODELO_SONDA … version=<id>`. Si no coincide con la evaluada, la evaluación ya no describe exactamente lo que se despliega. Desde el segundo sondeo, el backend avisa de un cambio con `MODELO_VERSION_CAMBIADA`.

**D6:** no hay variable de activación en el backend. El reconsentimiento solo se pide si un documento `STUDY_PARTICIPATION` publicado lleva `reconsent-required=true`, y ninguno de los documentos de staging lo lleva. **Corrección (validación del 2026-12-20):** staging **sí** tiene documentos publicados, declarados en el panel (§3.2). `GET /users/me/consents` devuelve `studyReconsent.status=NOT_APPLICABLE` con `currentVersion=CI-STG-2026-11-29`. En Mobile sigue `STUDY_RECONSENT_ENABLED=false`.

### 3.2 Variables que solo viven en el panel (no están en `render.yaml`)

| Variable | Qué debe tener en staging |
|---|---|
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `DB_PASSWORD` | Neon, rama `staging`, conexión directa con `sslmode=require`. **No tocar** |
| `FITSENSE_FLYWAY_MIGRATE` | Vacía, `false` o borrada. **No hay migraciones nuevas** (sigue en V66), así que cualquiera de las tres arranca igual. Ver H1 |
| `JWT_SECRET` | El generado por Render. No tocar |
| `REPLICATE_API_TOKEN` | **No debe existir** mientras la IA esté apagada. Si existe, no hace nada con `FITSENSE_AI_ENABLED=false` |
| `FITSENSE_MAIL_API_KEY`, credenciales de Firebase | No deben existir en staging. Con `none` y `false` no se usan |
| `FITSENSE_CORS_ORIGINS` | La que tenga hoy (no la gestiona el Blueprint) |
| `FITSENSE_LEGALDOCUMENTS_*` | **Corrección (2026-12-20): existen.** Tres documentos `PUBLISHED`, versiones `T-STG-2026-11-29`, `P-STG-2026-11-29` y `CI-STG-2026-11-29`, URL `https://koralabs.fit/{consentimiento,terminos,privacidad}.html` (páginas vivas, sin versión) y `effective-from` 2026-12-13. **No se eliminan ni se renombran** (decisión del propietario): las aceptaciones históricas de staging remiten a ellas. El código las admite **solo en STAGING** (06 §2) |
| `FITSENSE_CONSENT_ENFORCE_ON_SIGNUP` | Sin definir o `false`: la API informa `enforcedOnSignup=false` |

## 4. Procedimiento: sincronizar, desplegar, validar

**Antes de empezar:** que nadie fusione nada en `develop` durante el procedimiento.

1. **Leer el error de la sincronización fallida.** Blueprints → `kora-staging` → el evento *Failed sync* → detalle. Anotarlo.
   - Si es **H1:** recrear la variable con un valor inocuo (`FITSENSE_FLYWAY_MIGRATE=false`).
   - Si es **H3:** reautorizar el repositorio en la integración de GitHub de Render.
   - Si nombra otra cosa: corregirla en el panel, **sin cambiar `render.yaml`**, y parar si no está claro.
2. **Copia de seguridad lógica de Neon staging**, por si acaso. No hay migraciones, así que el esquema no debería cambiar.
3. **Sincronización manual** (Blueprints → `kora-staging` → *Manual Sync*). Antes de aplicar, Render muestra los cambios. Comprobar que son **exactamente**:
   - `dockerfilePath` → `./deploy/render/Dockerfile`;
   - las 9 variables del §3.1 marcadas como nuevas;
   - y quizá Auto-Deploy → `checksPass`.

   **Si aparece algo más** (otra región o plan, un servicio o una base nuevos, la eliminación de una variable o de `kora-backend-staging`): **no aplicar** y revisar.
4. **Al aplicar**, Render puede desplegar el último commit de `develop` (46ad1621) y volver a activar Auto-Deploy en modo `checksPass`, porque `render.yaml` lo declara. Si no despliega solo: *Manual Deploy → Deploy latest commit*.
5. **Seguir el build:** debe usar `deploy/render/Dockerfile`, compilar con Maven dentro de la imagen y arrancar. El health check `/actuator/health` debe dar `UP`.
6. **Validación (sin coste):**
   - `GET https://kora-backend-staging.onrender.com/actuator/health` → 200 `UP`. El primer arranque del plan Free puede tardar más de 60 s.
   - Registro de arranque: `GUARDAS_SEGURIDAD perfil_prod=true`, `CORREO transporte=none`, `REGISTRO_NO_DEFINITIVO`. Sin `ERROR` ni `Flyway … migrat` pendiente.
   - `GET /api/v1/legal-documents` → 200 con los tres documentos `T-STG-2026-11-29`, `P-STG-2026-11-29` y `CI-STG-2026-11-29` (no vacío: ver la corrección del §3.2).
   - Flujo con un usuario sintético `@pruebas.invalid`: registro → login → `GET /users/me/consents` (`studyReconsent.status=NOT_APPLICABLE`) → perfil → `POST /users/me/plan/generate` (201, plan del motor de reglas) → sesión → dolor → adaptaciones. Es el guion de `evidencia/ensayo_staging/ensayo_staging_local.sh`. En el registro: `GENERACION_TIEMPOS … origen=RESPALDO motivo_respaldo=IA_APAGADA`.
   - `GET /api/v1/admin/operations` con una cuenta administradora sintética: el campo `ia` existe y muestra `iaUtilizable=false`, `modeloConfigurado=gpt-5.6-luna`, `modelo.resultado=DESACTIVADA` y `planesReglas24h` > 0.
   - Ningún correo ni push enviado; ninguna llamada a `api.replicate.com`.
7. **Decidir sobre Auto-Deploy.** Con `checksPass` activo, cada fusión en `develop` con la CI en verde despliega sola. Si se prefiere seguir con despliegues manuales, apagarlo en el panel; la siguiente sincronización lo volvería a encender. La alternativa duradera es una PR a `develop` con `autoDeployTrigger: off`, que no se ha hecho porque es una decisión del propietario.

## 5. Ensayo local equivalente (hecho en esta sesión)

Con el **jar de `develop` 46ad1621**, el perfil `prod`, las variables del §3.1 y PostgreSQL 16 vacío:

| Comprobación | Resultado |
|---|---|
| Arranque | 15,3 s |
| Flyway | V66, 69 aplicadas, 0 fallidas |
| Llamadas del flujo | **16/16** |
| Origen del plan | `RULE_ENGINE` (`IA_APAGADA`), 0 peticiones a Replicate |
| Correo | `CORREO transporte=none` |
| D6 | `studyReconsent.status=NOT_APPLICABLE` |
| Correos o tokens en el registro | 0 |

Además, la CI de `develop` 46ad1621 empaqueta el jar, comprueba que la raíz no tiene archivos que cambien el build de Railway y construye la imagen con `docker build -f deploy/render/Dockerfile .`.

## 6. Reversión

| Situación | Qué hacer | Efecto |
|---|---|---|
| El build falla (p. ej. si la sincronización no aplicó `dockerfilePath`) | Nada urgente: Render **mantiene en marcha el despliegue anterior** (`36a34d2`). Corregir el Dockerfile Path en el panel a `./deploy/render/Dockerfile` y volver a desplegar | Sin caída del servicio |
| El servicio nuevo arranca pero falla la validación | Render → Events → despliegue de `36a34d2` → **Rollback** | Vuelve el código anterior. Las variables nuevas siguen ahí, pero ese código las ignora o usa los mismos valores por defecto, así que no cambia su comportamiento |
| El servicio nuevo no arranca (health check) | Render no lo pone en servicio y mantiene el anterior. Leer el registro: lo más probable es una variable del panel (§3.2) | Sin caída |
| Revertir el código de `develop` de forma duradera | PR a `develop` que revierta la fusión de #128 (`git revert -m 1 46ad1621`) | **No** revertir #118 sin devolver antes el Dockerfile Path del panel a `./Dockerfile` |
| La sincronización aplica algo inesperado | Corregirlo en el panel. **Apagar Auto Sync** (sigue apagado) y avisar | — |

**Base de datos:** no hay migraciones nuevas, así que la reversión no toca Neon. Si alguna vez la hubiera, la vuelta atrás es la copia del paso 2, nunca un `flyway undo`.

## 7. Pendiente para después de staging (sin retrasar este despliegue)

- **#130** (protección de documentos legales) entra en `develop` con una PR de promoción posterior, igual que #128. `render.yaml` ya lleva `FITSENSE_DEPLOYMENT_ENVIRONMENT=STAGING`. **Corrección (2026-12-20):** con #130 tal cual, staging **no** habría arrancado, porque exigía `T-n`/`P-n`/`C-n` y el panel tiene `T-STG-2026-11-29`, `P-STG-2026-11-29` y `CI-STG-2026-11-29`. Por eso #131 no se fusionó hasta que STAGING admitió esas versiones de prueba (06 §2); PRODUCTION las sigue rechazando.
- Activar la IA en staging (1–2 planes con presupuesto) exige una **autorización expresa de gasto** y `REPLICATE_API_TOKEN` como secreto del panel.
