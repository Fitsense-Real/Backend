# 09 — Registro controlado, cuentas sintéticas y cierre de staging

Orden del propietario del 2026-12-20. Kora es la aplicación de una tesis académica y se distribuye en privado con Firebase App Distribution. Se piden cuatro cosas y nada más:

- un interruptor de registro en el backend, cerrado por omisión en producción;
- aceptación obligatoria de los documentos legales vigentes;
- cuentas sintéticas identificadas por el servidor y excluidas de las exportaciones y las métricas de investigación;
- el inicio de sesión de las cuentas existentes, sin cambios.

**No se implementa:** aprobaciones individuales, verificación obligatoria del correo, invitaciones gestionadas por el backend ni flujos administrativos nuevos.

## 1. La distribución privada no protege la API

Que el APK solo se reparta por Firebase App Distribution **no restringe el acceso a la API**. La URL del backend es pública: cualquiera que la conozca puede llamar a `POST /api/v1/auth/register` sin la app. Por eso:

- **Mientras el registro esté abierto, la API puede recibir altas de personas ajenas al estudio.** El interruptor es la única barrera del servidor. Ni el canal de distribución ni la versión de la app lo son.
- Abrir el registro en producción es una decisión del propietario para el periodo de inscripción. Fuera de ese periodo debe quedar cerrado.
- Con el registro abierto siguen activos el límite de altas por conexión (`LimiteDeAutenticacion`) y la aceptación obligatoria de los documentos. Ninguno de los dos identifica a la persona.

## 2. Interruptor del registro (`ControlDeRegistro`)

Propiedad `fitsense.registration.enabled`, variable `FITSENSE_REGISTRATION_ENABLED`. El entorno lo decide `EntornoDeDespliegue`, no el perfil de Spring.

| Valor | DEVELOPMENT | STAGING (Render) | PRODUCTION (Railway) |
|---|---|---|---|
| sin valor | abierto | abierto | **cerrado** |
| `true` | abierto | abierto si hay documentos vigentes | abierto si hay documentos vigentes |
| `false` | cerrado | cerrado | cerrado |
| otro (`si`, `1`, `on`…) | **no arranca** | **no arranca** | **no arranca** |

- **Documentos vigentes:** en STAGING y PRODUCTION, abierto exige condiciones, privacidad y consentimiento informado publicados y en vigor. Sin ellos no hay nada que aceptar: el registro sigue cerrado (`SIN_DOCUMENTOS_VIGENTES`) y se abre solo cuando entran en vigor.
- **Registro cerrado:** `POST /api/v1/auth/register` responde **422** con `details=["REGISTRO_NO_DISPONIBLE", motivo]`. El motivo es `REGISTRO_DESHABILITADO` o `SIN_DOCUMENTOS_VIGENTES`. El mensaje es «El registro de cuentas nuevas no esta disponible en este momento. Si ya tienes una cuenta, inicia sesion.». No se crea ninguna cuenta y el cuerpo no se valida.
- **Lo que no cambia:** inicio de sesión, recuperación de contraseña, planes, sesiones, consentimientos y eliminación de cuentas existentes.
- **`GET /api/v1/legal-documents`:** añade al final `registrationOpen` (booleano). Es un campo nuevo y compatible.
- **Arranque:** registra `REGISTRO abierto=… interruptor=… entorno=… aceptacion_obligatoria=… [motivo=…]`.

Se usa 422, como el resto del contrato de registro, y no 403, a propósito. Mobile ya muestra el `message` de un 422 tal cual. Ante un 403 mostraría «No tienes acceso a este recurso», que confunde. El mensaje evita las frases con las que Mobile detecta un problema de documentos («tienes que aceptar», «no es la vigente», «no hay una version aprobada»).

## 3. Aceptación obligatoria de los documentos vigentes

En **STAGING y PRODUCTION** aceptar las versiones vigentes al registrarse es **siempre** obligatorio, sea cual sea `fitsense.consent.enforce-on-signup`. En DEVELOPMENT sigue mandando esa propiedad, como antes.

- El registro exige `acceptedTermsVersion`, `acceptedPrivacyVersion` y, con la opción A, participar y `acceptedStudyConsentVersion`, todas iguales a las vigentes. Si falta o no coincide alguna: `CONSENTIMIENTO_REQUERIDO`, `PARTICIPACION_REQUERIDA` o `VERSION_NO_VIGENTE` (sin cambios de contrato).
- `enforcedOnSignup` y `requiredForSignup` informan la exigencia **efectiva**: `true` en STAGING y PRODUCTION.
- **Solo afecta a las cuentas nuevas.** Que los planes exijan un consentimiento informado válido sigue dependiendo de la propiedad, así que las cuentas de staging creadas antes (`CASILLA_SIN_VERSION_CONFIRMADA`) no pierden sus planes.
- Mobile (`develop` 9363ea5) ya envía las tres versiones que leyó y `acceptsStudyParticipation=true`. Es compatible.

## 4. Cuentas sintéticas (`CuentasSinteticas`)

- **Regla, decidida por el servidor:** el correo termina en un sufijo de dominio de `fitsense.synthetic-accounts.email-suffixes` (variable `FITSENSE_SYNTHETIC_ACCOUNTS_EMAIL_SUFFIXES`). Por omisión es `.invalid`, el dominio de nivel superior reservado (RFC 2606/6761) que no existe ni recibe correo. Ninguna persona real puede tenerlo, así que la regla no saca a nadie del estudio por error.
- **La petición no decide.** Un campo `synthetic`/`isSynthetic` en el registro se ignora: no marca ni desmarca nada.
- **Quedan fuera de:**
  - la exportación seudonimizada `GET /admin/exports/weekly-metrics`;
  - el recuento de retiradas de `/admin/exports/staleness`;
  - las métricas agregadas de `/admin/analytics`: resumen (inscripción y medición), distribución, tendencias y segmentos.
- **Siguen dentro de:**
  - las vistas de una cuenta (listado, detalle y adherencia de un participante), que son de soporte;
  - los indicadores operativos (cierre semanal), que vigilan que el sistema funcione para todas las cuentas.
- **Funcionamiento normal:** una cuenta sintética inicia sesión, genera planes y entrena como cualquier otra. Conserva su código de participante.
- **Sin columna ni migración.** La regla se evalúa sobre `users.email` en cada consulta. Así:
  - el despliegue no tiene migraciones pendientes;
  - `ProteccionDeMigraciones` no bloquea el arranque y no hace falta `FITSENSE_FLYWAY_MIGRATE=true` en Render ni en Railway;
  - las cuentas sintéticas que ya existen en staging (`@pruebas.invalid`) quedan excluidas sin tocar datos.
- **Límite:** una cuenta de prueba con un correo de un dominio real no se reconoce. Las cuentas sintéticas deben usar `@<algo>.invalid`.
- **Pruebas:** la suite usa `@pruebas.invalid` para los participantes de sus escenarios, así que su configuración marca como sintético solo `.sintetica.invalid`. `RegistroControladoIT` arranca con el valor del jar (`.invalid`).

## 5. Variables

| Dónde | Qué hacer |
|---|---|
| **Render (staging)** | Nada obligatorio. Sin valor, STAGING queda abierto y con aceptación obligatoria. Para cerrarlo: `FITSENSE_REGISTRATION_ENABLED=false` en el panel |
| **Railway (producción), al promover** | Sin valor = **cerrado**. Para el periodo de inscripción: `FITSENSE_REGISTRATION_ENABLED=true` **y** los documentos aprobados `T-n`/`P-n`/`C-n` publicados en `koralabs.fit` (06). Sin documentos sigue cerrado. `FITSENSE_DEPLOYMENT_ENVIRONMENT` **no debe existir** |
| Ambos | `FITSENSE_SYNTHETIC_ACCOUNTS_EMAIL_SUFFIXES` solo si se quiere otro sufijo además de `.invalid` (p. ej. `.invalid,.qa.example`) |

## 6. Pruebas

| Suite | Pruebas | Qué cubre |
|---|---|---|
| `ControlDeRegistroTest` | 8 | Valor por omisión por entorno; `true`/`false` explícitos; valores inválidos no arrancan |
| `CuentasSinteticasTest` | 24 | Correos sintéticos y reales (incluidos `x@invalid`, `x@.invalid`, `x@pruebas.invalid.com`); varios sufijos; condición SQL; configuración vacía o inyectable rechazada |
| `RegistroControladoIT` | 8 | Aplicación real con perfil `prod`: PRODUCTION cerrado por omisión (sin cuenta creada), con documentos y sin interruptor, con interruptor y sin documentos; abierto con aceptación obligatoria aunque `enforce-on-signup=false`; login de cuentas existentes con el registro cerrado; STAGING con los documentos `*-STG-*` del panel, abierto y cerrado; interruptor inválido |
| `CuentasSinteticasIT` | 2 | Exportación y resumen sin la cuenta sintética y con el participante; campo `synthetic` de la petición ignorado; recuento de retiradas |
| `DocumentosLegalesEntornoTest` / `DocumentosLegalesProduccionIT` | 75 / 9 | Versiones `*-STG-*` solo en STAGING ([#133](https://github.com/Fitsense-Real/Backend/pull/133), 06 §2) |

## 7. Integración y despliegue

| Paso | Resultado |
|---|---|
| [#133](https://github.com/Fitsense-Real/Backend/pull/133) → `generation` | CI `verify -Pintegration` en verde; fusionada como `f124364a` |
| [#134](https://github.com/Fitsense-Real/Backend/pull/134) → `generation` | CI en verde; fusionada como `b3c5e1e1` |
| Regresión local completa de #133 + #134 | **1901 unitarias y 1050 IT, 0 fallos** (BUILD SUCCESS, 29 min) |
| [#131](https://github.com/Fitsense-Real/Backend/pull/131) → `develop` | Actualizada con `src/main` y `pom.xml` de `generation` b3c5e1e1, sin `application-local-dev.properties` (head `3d34107b`). CI de `develop` en verde: empaquetado, guarda de Railway e imagen Docker. Fusionada como `02b84dbc` |
| Condiciones de Render | `render.yaml`, Dockerfile y CI iguales a los de `develop` anterior: `branch: develop`, `autoDeployTrigger: checksPass`, IA, correo, recuperación y push desactivados, `STAGING`. Sin migraciones, así que `FITSENSE_FLYWAY_MIGRATE` no influye |
| Auto-Deploy | **Activo.** Con los checks en verde, Render creó el despliegue 8698392550 de `02b84dbc`: `in_progress` 03:36:54Z, `success` 03:39:30Z |

## 8. Validación funcional de staging (`02b84dbc`, 2026-12-20)

Guion `evidencia/validacion_staging_02b84dbc/validar_staging.sh`, con cuentas sintéticas `@pruebas.invalid` y sin coste. Resultado: **33 comprobaciones, 32 correctas y 1 expectativa mal planteada**, corregida después en el guion.

| Área | Resultado |
|---|---|
| Commit desplegado | `/legal-documents` devuelve `registrationOpen=true` y `enforcedOnSignup=true`, campos y valores que solo produce el código nuevo. Los documentos `*-STG-*` arrancan, así que el panel declara `STAGING` |
| Salud | `/actuator/health` 200 `UP`; `http://` → 301 |
| Documentos | Los tres del panel, sin cambios: `T-STG-2026-11-29`, `P-STG-2026-11-29`, `CI-STG-2026-11-29` |
| Aceptación obligatoria | Registro sin versiones → 422 `CONSENTIMIENTO_REQUERIDO` y sin cuenta. Con las tres versiones → 201. El historial guarda `CASILLA_REGISTRO` en los tres tipos |
| Autenticación | Correo repetido 422. Contraseña incorrecta 401. Login 200. Token ausente o inválido 401 |
| Motor de reglas | `POST /plan/generate` 201. Plan con `generationSource=RULE_ENGINE`, `modelName` nulo y 3 entrenamientos con ejercicios |
| Sesión y dolor | Inicio 201, ejercicio con dolor 200, fin 200. Saltos por dolor y por falta de tiempo 204. Exclusiones por dolor y efectivas 200 |
| Adaptación | `/plan/adaptations` 200 (sin ciclo semanal todavía) |
| Neon | El mismo plan tras un nuevo login |
| Roles | `/admin/operations` 403 para USER |
| D6 | **Inactivo.** `studyReconsent.status=NOT_REQUIRED` (consentimiento válido, nada pendiente) y `requiredSince` nulo. El guion esperaba `NOT_APPLICABLE`, que solo corresponde a cuentas sin consentimiento válido, como las anteriores a este cambio. Ningún documento lleva `reconsent-required` |
| IA | **Desactivada.** Plan del motor de reglas, sin modelo. Ninguna llamada de pago |
| Resend y FCM | `render.yaml` no cambia (`FITSENSE_MAIL_TRANSPORT=none`, `FITSENSE_PASSWORD_RESET_DELIVERY=none`, `FITSENSE_PUSH_ENABLED=false`) y el despliegue aplica esas variables. **No se puede observar por la API.** Queda confirmarlo en el registro de arranque (`CORREO transporte=none`) o en Environment del panel |

**No verificado en remoto:** la exclusión de las cuentas sintéticas en la exportación y las métricas. Requiere una cuenta administradora en staging y no se tocó la base. Lo cubren `CuentasSinteticasIT` y `RegistroControladoIT`.

## 9. Estado final

| Rama | SHA |
|---|---|
| `generation` | `b3c5e1e1`, más la PR de esta documentación |
| `develop` (desplegado en Render staging) | `02b84dbc` |
| `main` (Railway, producción) | `27800dce`, **sin cambios** |

**No se tocó:** Railway, `main`, la base de producción ni la de staging (ninguna migración, ningún dato), Replicate, ni ningún envío de correo o push.

## 10. Bloqueos reales restantes

| # | Bloqueo | Quién |
|---|---|---|
| 1 | **Documentos legales aprobados para producción:** `T-1`, `P-1` y `C-1` con referencia de aprobación real, publicados como copias fijas en `koralabs.fit`. Sin ellos, el registro de producción sigue cerrado aunque se encienda el interruptor | Responsable del estudio y Landing |
| 2 | **Confirmar en Render** `CORREO transporte=none` y el push desactivado (registro de arranque o Environment) | Propietario |
| 3 | **Promover a `main`** (Railway): `FITSENSE_DEPLOYMENT_ENVIRONMENT` no debe existir; `FITSENSE_AI_ENABLED` explícito; abrir el registro (`FITSENSE_REGISTRATION_ENABLED=true`) solo para el periodo de inscripción. Las variables de documentos deben ser exactamente las que genera la herramienta de Landing | Propietario |
| 4 | **Decisiones del estudio pendientes:** D6 (si un cambio exige reconsentimiento y con qué plazo); qué hacer con los datos de los retirados (D-B3); activar la IA en staging (requiere autorización de gasto) | Responsable del estudio |
| 5 | **Mobile:** su sesión informa `develop` 0644469, pero `origin/develop` de Mobile está en 9363ea5 y 0644469 no es antecesor suyo. El registro es compatible en 9363ea5, porque se leyó ese código. Conviene que Mobile aclare de qué rama sale el APK | Mobile |
| 6 | **Opcional, sin orden:** que Mobile use `registrationOpen` para avisar antes del formulario | Propietario |
