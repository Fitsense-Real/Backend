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
