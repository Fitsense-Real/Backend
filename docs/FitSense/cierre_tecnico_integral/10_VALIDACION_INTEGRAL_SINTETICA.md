# 10 · Validación técnica integral con datos sintéticos (22/12/2026)

**Orden del propietario (22/12):** validación técnica integral de Kora usando solo cuentas y datos sintéticos.
- **Backend:** reutilizar el entorno de pruebas con el mismo código funcional de `main`, con un presupuesto de USD 10 para Luna.
- **Mobile:** una compilación interna contra el entorno de pruebas, sin tocar Kora 19.
- **Landing:** conservar los documentos definitivos y el acta.

Lo que no se hizo, por orden expresa:
- ninguna excepción de seguridad en producción;
- no se abrió el registro público;
- no se distribuyó la aplicación a participantes.

## 0. Resultado

| Ámbito | Resultado | Dónde |
|---|---|---|
| Registro y consentimientos | **OK** | Staging (Render) y jar de `main` en local |
| Plan del motor de reglas, sesiones, dolor y omisiones | **OK** | Staging |
| Luna (generación inicial asíncrona) | **OK**: 2 de 2 planes `AI` con `gpt-5.6-luna` y ningún respaldo por reglas | Jar de `main` en local, llamadas reales |
| V28 en `OBSERVE` | **OK**: evaluó las 2 propuestas aceptadas y no marcó ninguna sesión insuficiente | Local |
| Adaptación semanal (ciclo real del lunes a las 03:00) | **OK**: A, adaptada por Luna (`CORRECCION_IA`); B, conservada (`SIN_EFECTO`) | Local, con el reloj adelantado (`faketime`) |
| Correo de recuperación y confirmación | **OK** con SMTP local. **Resend real: no probado** | Local |
| Push FCM | **OK hasta el transporte**: eventos detectados y entrega intentada. **Entrega real a FCM: no probada** | Local, con credenciales ficticias |
| Eliminación de cuenta | **OK**: 0 filas personales tras eliminar | Staging y local |
| Producción (Railway) | Sin cambios: UP, registro cerrado, sin documentos | `api.koralabs.fit` |
| Gasto de Luna | **6 predicciones**, con cota ≤ USD 1,1 (real estimado USD 0,2–0,4) | Panel de Replicate |

No se encontró ningún error en el código de la aplicación. Se encontró **un error real en una prueba**: una prueba de integración depende de la semana del calendario y hace fallar la CI durante esta semana (§5.0). Además hay dos hallazgos para decidir (§5) y dos comprobaciones que no se pudieron hacer porque faltan credenciales (§6).

## 1. Código validado

- `main` = `a6422505`, que es la fusión de PR #136; producción en Railway lo ejecuta.
- Staging (Render) = `develop` `02b84dbc`.
- `git diff origin/develop origin/main -- src/main/java` está **vacío**: el código Java es el mismo. Solo cambia la forma de la configuración: `main` fuerza el perfil `prod` en un único `application.properties` (#115).
- El jar local se construyó desde `2c15da47`, cuyo árbol es idéntico al de `a6422505`.

## 2. Staging (Render, `kora-backend-staging.onrender.com`)

Guion: [`evidencia/validacion_integral_2026-12-22/staging_integral.sh`](evidencia/validacion_integral_2026-12-22/staging_integral.sh). Consola: [`staging_consola.txt`](evidencia/validacion_integral_2026-12-22/staging_consola.txt).

Resultado: **47 comprobaciones, 46 OK**. La única que falló era una expectativa mal escrita en el guion: borrar la cuenta con una contraseña incorrecta devuelve **403 `REAUTENTICACION_FALLIDA`** (se esperaba 400), y la cuenta no se elimina, que es el comportamiento correcto.

| Paso | Resultado |
|---|---|
| Health, redirección de HTTP a HTTPS y `/legal-documents` | UP; `enforcedOnSignup=true`; `registrationOpen=true`; documentos T-, P- y CI-STG-2026-11-29 |
| Registro sin versiones de documentos | 422 `CONSENTIMIENTO_REQUERIDO` |
| Registro con versiones; correo duplicado | 201; 422 |
| Login con contraseña correcta, incorrecta y sin token | 200; 401; 401 |
| Consentimientos | Los 3 con `CASILLA_REGISTRO`; D6 inactivo |
| Perfil y plan | 201; plan `RULE_ENGINE` de 3 entrenamientos |
| Sesión con un ejercicio con dolor y dos omisiones | 201, 200, 200, 204, 204; exclusiones por dolor y adaptaciones 200 |
| Persistencia después de un login nuevo | Mismo `planId` |
| `/admin/operations` con cuenta de usuario | 403 |
| Dispositivo push: alta, renovación, listado y baja | 201, 200, 200, 204 |
| Preferencias de notificación | 200 |
| Petición de recuperación con cuenta existente e inexistente | 202 con **respuesta idéntica** (no revela si la cuenta existe) |
| Confirmación de recuperación con código falso | 400 |
| Eliminación | 200 `DELETED`; después, login 401 y token anterior 401 |

Precisión de Landing: los documentos `*-STG-*` apuntan a los textos de koralabs.fit del 29/11, que todavía nombran Neon. En staging se valida el **mecanismo** del consentimiento, no el contenido definitivo.

## 3. Jar de `main` en local con Luna real (presupuesto de USD 10)

Staging tiene Luna, el correo y el push apagados en `render.yaml`, y esta sesión no tiene acceso al panel de Render. Por eso Luna, V28, la adaptación, el correo y el push se probaron con **el mismo jar de `main`** en local:
- PostgreSQL 16 local, vacío y migrado hasta V66;
- configuración del entorno de pruebas: `STAGING`, registro abierto, los mismos documentos STG;
- `FITSENSE_AI_ENABLED=true` y `FITSENSE_AI_SESSION_QUALITY=OBSERVE` (los valores propuestos para Railway);
- el token de Replicate lo inyecta el proxy de red de la sesión y no aparece en ningún archivo.

La única relajación es local: `require-https=false`, declarada en `guard-overrides`, porque la prueba local no tiene TLS. Producción no se tocó.

Arranque: [`arrancar_local.sh`](evidencia/validacion_integral_2026-12-22/arrancar_local.sh). Extracto de logs: [`local_extracto_logs.txt`](evidencia/validacion_integral_2026-12-22/local_extracto_logs.txt).

### 3.1 Generación inicial (hora real; lunes 21/12 a las 23:47 en Lima)

Guion: [`fase1_luna.sh`](evidencia/validacion_integral_2026-12-22/fase1_luna.sh). Resultado: **22 comprobaciones, 0 fallos**.

| Cuenta | Perfil | Operación | Plan |
|---|---|---|---|
| A, `integral-a@pruebas.invalid` | GENERAL_FITNESS, principiante, casa, 3 días de 45 min | `POST /users/me/plan/generation` → 202 → `COMPLETED` | `AI`, `gpt-5.6-luna`, semana 21/12, 3 entrenamientos |
| B, `integral-b@pruebas.invalid` | GAIN_MUSCLE, intermedio, gimnasio, 4 días de 60 min | 202 → `COMPLETED` | `AI`, `gpt-5.6-luna`, semana 21/12, 4 entrenamientos |

- En A, el primer intento se rechazó por **V23**: la semana no cubría `LOWER_KNEE` ni `LOWER_HIP`. El reintento corrigió la propuesta y se publicó como `AI`.
- En B se publicó al primer intento, con la dosis 4D comprobada (16 de 16) en modo `ENFORCE`.
- V28 (`OBSERVE`) evaluó las dos propuestas aceptadas y no registró ninguna línea `CALIDAD_SESION_IA`. El criterio solo escribe cuando hay sesiones insuficientes, exentas o no verificables.
- Minimización: en todas las llamadas actuó `AiInputAllowlist` (M3). No viajan ni `goal_text` ni `health_notes` (M1).

### 3.2 Semana y ciclo semanal real (reloj adelantado al lunes 28/12, 03:00 en Lima)

Durante la semana:
- **A:** sesión con dolor en un ejercicio y RPE 9; una omisión por dolor y otra por falta de tiempo.
- **B:** 3 sesiones completas con RPE 5 y una omisión por falta de tiempo.

Para simular el lunes, la JVM y PostgreSQL se arrancaron con `faketime @2026-12-28 07:56` UTC. El `WeeklyCycleScheduler` de producción hizo el cierre en su tic de las 08:00 UTC (03:00 en Lima). No se usó ningún disparo manual.

| | A | B |
|---|---|---|
| Orden | `ADAPT_EXPANDED`: 3 sesiones señaladas (2 por `SEGURIDAD_ANTE_DOLOR`, 1 por `ACORTAR_O_REORGANIZAR`) | `ADAPT_EXPANDED`: sesiones `CAUSA_NO_REGISTRADA` (ver la nota) |
| Llamadas a Luna | 3 (dos intentos rechazados, por V8C y por V23) | 0 |
| Resultado | `ADAPTACION_APLICADA` / `CORRECCION_IA`: 1 aplicada, 4 sustituciones por seguridad; plan 3 `AI` para la semana 28/12 | `CONSERVACION_DELIBERADA` / `SIN_EFECTO`; plan 4 `CONSERVED` para la semana 28/12 |
| Memoria de dolor | `DOLOR_REGISTRADO` por `CICLO_SEMANAL` | — |
| Aviso push detectado | `PLAN_ADAPTED` | `WEEKLY_PLAN_READY` |

Nota sobre B: las sesiones se registraron el 21/12, antes de la fecha programada, para ajustar la prueba al tiempo disponible. Por eso cuentan como `countsTowardAdherence=false` y el ciclo las trata como no hechas. Es un efecto del montaje de la prueba, no un defecto: la regla de adherencia exige hacer la sesión en su día.

### 3.3 Push (FCM) hasta el transporte

- Se registró un dispositivo sintético para A y se arrancó con `FITSENSE_PUSH_ENABLED=true` y una cuenta de servicio con **clave RSA ficticia** del proyecto `kora-fitpe`.
- Arranque: `Notificaciones push activas: proyecto kora-fitpe, paquete pe.fit.kora`.
- `notification_events` contiene `PLAN_ADAPTED` (A) y `WEEKLY_PLAN_READY` (B).
- `notification_deliveries` registra dos intentos de entrega al dispositivo de A, rechazados con `UNKNOWN` y clasificados como `ERROR_TEMPORAL`, con reintento. Es lo esperado con credenciales ficticias.
- B no tiene dispositivo, así que no hubo entrega.

**La entrega real a un teléfono no se probó:** hacen falta las credenciales reales de `kora-fitpe` y un dispositivo con Kora 19, que solo habla con producción (§6).

### 3.4 Correo de recuperación (SMTP local) y confirmación

Se arrancó con `FITSENSE_MAIL_TRANSPORT=smtp` hacia un buzón SMTP local, `FITSENSE_MAIL_FROM=no-reply@koralabs.fit`, `FITSENSE_MAIL_REPLY_TO=support@koralabs.fit` y `FITSENSE_PASSWORD_RESET_DELIVERY=email`.

| Paso | Resultado |
|---|---|
| `POST /auth/password-reset/request` (B) | 202 con el mensaje genérico; `CORREO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=smtp intento=1` |
| Correo recibido | Remitente `Kora <no-reply@koralabs.fit>`, Reply-To `support@koralabs.fit`, asunto «Recuperación de contraseña — Kora», versiones de texto y HTML, validez de 30 min y un solo uso |
| Confirmación con código falso, con el código real y repitiendo el real | 400; **204**; 400 «no es valido o ha caducado» |
| Login con la contraseña antigua y con la nueva | 401; 200 |

### 3.5 Eliminación

- A y B: `DELETE /users/me` devuelve 200 `DELETED`; después, el login y el token anterior dan 401.
- En la base, antes: 2 usuarios, 2 perfiles, 4 planes y 1 dispositivo. Después: **0 / 0 / 0 / 0**, sin eventos de notificación y con `account_deletions` en `COMPLETADA` ×2.

### 3.6 Gasto de Luna

En `GET api.replicate.com/v1/predictions` aparecen **6 predicciones nuevas** el 22/12, todas `succeeded`, con 102 s de `predict_time` en total:
- 3 de la generación inicial: 2 de A y 1 de B;
- 3 de la adaptación de A.

La cota máxima es de USD 0,18 por predicción, así que el gasto queda **por debajo de USD 1,1** (el real estimado es USD 0,2–0,4). Replicate no informa del importe: el dato exacto está en su panel. Quedan ≥ USD 8,9 de los 10 autorizados.

## 4. Producción (Railway) y otros equipos

- **Producción:** `api.koralabs.fit` sigue con `main` `a6422505`. Health UP; `documents: []`; `registrationOpen: false`; `enforcedOnSignup: true`. Sin ningún cambio en esta validación.
- **Mobile**, según su informe, que es información de esa sesión:
  - Kora 19 está compilada desde `main` `c93ac15` y cubre sin cambios el push por FID, la recuperación con código, la eliminación y el registro.
  - **Compilación interna «Kora Staging»**, sin distribuir:
    - `pe.fit.kora.staging`, versionCode 4, de MobileApp `develop` `ec885ff` (PR #59), compilada desde `88cb166`.
    - Artefacto `kora-staging-1.0.0-4.apk`, SHA-256 `dbdb3571…690ff`, con firma de depuración.
    - API solo de Render, sin Firebase, D6 apagado y recuperación activada.
    - `flutter test`: 721 pasan; parámetros de staging: 26 pasan.
  - **Pruebas en vivo contra Render**, con 0 USD:
    - Consentimientos 11/11: `VERSION_NO_VIGENTE`, `CONSENTIMIENTO_REQUERIDO`, `PARTICIPACION_REQUERIDA`, 201 y generación tras la retirada → `PARTICIPACION_NO_VIGENTE`.
    - Login con claves erróneas repetidas → 429.
    - Privacidad 1/1: retirada idempotente; eliminación con 403 y luego 200.
    - Contrato de push 1/1 y recuperación con 202 neutro y 400.
  - **Errores reales en la app: ninguno.** Corrigió en #59 un detalle del script de staging: la recuperación ahora solo se activa con «true».
  - En staging no se puede validar FCM: `pe.fit.kora.staging` no está registrado en Firebase.
  - Quedan en Render algunas cuentas sintéticas `@pruebas.invalid` de Mobile (I-04, I-11 a I-13 y «otra-cuenta»).
- **Landing**, según su informe, que es información de esa sesión:
  - T-1, P-1 y C-1 siguen en BORRADOR y son coherentes, en la rama `eliminar-cuenta` `fb63788` (PR #1 sin fusionar).
  - Faltan: en T-1 y C-1, la revisión legal (el acta); en P-1, D4-IDENTIFICACION, D4-ANPD, D7-GARANTIAS, D7-MODELO y la revisión legal. La inscripción en el RNPD está pendiente porque la plataforma de la ANPD no funciona.
  - El acta y la ficha del RNPD están en `docs/aprobacion/`.
  - Pruebas: versiones 33/33, rutas 25/25, traslado 9/9, eliminación 31/31 y API de producción 24/24, no destructiva.
  - koralabs.fit no ha cambiado: las copias fijas y `/eliminar-cuenta.html` dan 404.

## 5. Error real en las pruebas y hallazgos (seguimiento del 23/12)

### 5.0 Error real: `PendientesProgresionIT.serieNoRecuperableYProgresionDeOtros` depende del calendario

**Qué pasa:** la CI de esta PR de documentación (`a27f9c71`) falló con 1050 pruebas y **1 fallo**, en la línea 149: «devolver la serie supera el 10 %: no hay recuperacion».

**Causa:**
- La prueba fija `S1 = TrainingWeek.containing(LocalDate.now()).startDate().plusWeeks(1)`.
- El motor de reglas toma como semilla `userId * 1_000_003 + weekStartDate.toEpochDay()`, así que **el plan cambia según la semana real** en que corre la prueba.
- Con S1 = 28/12/2026, la IA simulada quita una serie de un ejercicio 3×6. Devolverla supone el 4,3 % de la sesión (6/140), que **cabe** en el 10 %, y el motor la recupera **correctamente**.
- La premisa aritmética que la prueba da por cumplida (que el ejercicio sea 3×18, un 16,8 %) no se cumple en esa semana.

El producto se comporta bien. Lo que falla es que la prueba no fija su propia premisa.

**Reproducción** en local, con la misma prueba (Testcontainers y PostgreSQL 16), cambiando solo el reloj de la JVM:

| Reloj | S1 | Resultado |
|---|---|---|
| Real (22/12) | 28/12 | **FALLA** (mismo mensaje que en la CI) |
| −7 días | 21/12 | Pasa (la CI del 20/12 en `generation` pasó) |
| +7 días | 04/01 | Pasa |
| +14 días | 11/01 | Pasa |

**Efecto:** **cualquier** PR o push que ejecute `verify -Pintegration` hasta el domingo 27/12 (UTC) saldrá en rojo por esta prueba. Desde el lunes 28/12 vuelve a pasar sola.

**No afecta** a producción, a `main` ya desplegado ni a la validación de este informe.

**Corregido (23/12, autorizado) en [Fitsense-Real/Backend#138](https://github.com/Fitsense-Real/Backend/pull/138)**, solo en la prueba:
- S1 es ahora un lunes **fijo**, el 07/01/2036.
- No puede ser una fecha pasada: `PlannedWorkout.isExpired(now)` usa el reloj real y rechazaría iniciar las sesiones.
- Una prueba nueva, `s1SigueSiendoFutura`, falla con un mensaje claro si algún día S1 deja de quedar en el futuro.
- Ninguna aserción cambia y no se toca código de producción.
- La clase pasa 7/7 con el reloj real, a −7 días, a +14 días y a +200 días.
- Hay otras 41 pruebas que calculan su semana desde `LocalDate.now()`. Hoy pasan, pero comparten el mismo patrón.

### 5.1 Recuperación: copiar y pegar el código (revisado el 23/12)

**Problema real, medido:**
- El código va en base64url, así que incluye `-` y `_`. Aparece al menos un `-` en cerca de la **mitad** de los códigos: 1−(63/64)^43 ≈ 49 %.
- El guion corta la selección por palabras. En el HTML real del correo (Chromium de escritorio y móvil Pixel 7), un doble clic, el equivalente a tocar y mantener, seleccionaba **38 de 43** caracteres.
- Al pegar ese tramo, la confirmación da 400.

**Lo que ya estaba bien:**
- `confirmar` quitaba los espacios de los extremos.
- La versión de texto pone el código solo en su línea.
- El HTML lo pone en una celda monoespaciada que se parte sin desbordar en 320 px.

**Cambio propuesto en [Fitsense-Real/Backend#139](https://github.com/Fitsense-Real/Backend/pull/139)**, pendiente de tu aprobación (no se ha fusionado):

| | Antes | Después |
|---|---|---|
| Alfabeto | base64url (`A-Z a-z 0-9 - _`) | `A-Z a-z 0-9`, subconjunto del anterior: el contrato `[A-Za-z0-9_-]{43}` de Mobile y Landing no cambia |
| Longitud y entropía | 43 caracteres, 256 bits | 43 caracteres, 43·log2(62) = **256,03 bits** |
| Espacios y saltos de línea al pegar | Solo se quitaban los de los extremos | Se quitan todos: el código no tiene ninguno, así que no se acepta nada nuevo, porque el hash tiene que coincidir |
| Celda del código en el HTML | — | `user-select:all`: un toque lo selecciona entero |
| Doble clic / un clic en el navegador | 38/43 / — | **43/43** / **43/43** |

**No cambian:** vigencia de 30 min, un solo uso, solo vale el más reciente, límite por hora, hash SHA-256 y respuesta neutra. Los códigos ya emitidos siguen valiendo.

**Pruebas:**
- Unitarias nuevas: formato, uniformidad en 20 000 códigos, entropía y espacios.
- Integración nueva: el código pegado con saltos de línea da 204; un código alterado, 400.
- Todas las de recuperación siguen en verde.

### 5.2 Duración: por qué 45–60 min se quedan en 21–23 min (explicación; la política no se cambia)

**1. Los minutos son un máximo, no un objetivo.** Con `PLAN-REV-2.0` (diseño A, `DOSIS_SEMANAL`):
- `sessionMinutes` es el **tiempo máximo disponible**;
- el piso del 70 % (V20) está desactivado;
- V4 solo limita por arriba (≤ 100 %);
- el contenido lo deciden la cobertura de patrones y una **dosis semanal por objetivo**, no el reloj (`DosisSemanalPolicy`).

**2. La duración se calcula sobre el contenido** (`SessionDurationEstimator`: 5 min de calentamiento, 3 s por repetición, descansos y 60 s por transición). Una sesión de A, recalculada a mano:

| Ejercicio | Trabajo | Descansos |
|---|---|---|
| Pecho 2×8 | 48 s | 120 s |
| Piernas 2×15 | 90 s | 45 s |
| Cardio 3×90 s | 270 s | 120 s |
| Piernas 2×30 s | 60 s | 15 s |

300 s de calentamiento + 468 s de trabajo + 300 s de descanso + 180 s de transiciones = **1248 s = 20,8 min**, que se declara como 21. B, con 4 ejercicios y descansos más largos, da 22,0–22,6 min. Lo declarado coincide con el contenido.

**3. La diferencia la marca el generador, no la política.** Con la **misma política** y un perfil casi igual al de A (GENERAL_FITNESS, principiante, casa, 3 días de 45 min), el motor de reglas de staging:
- generó sesiones de **39–42 min**, con 8 ejercicios y 18–19 series;
- llegó a la dosis objetivo: 6 series semanales en pecho, espalda y hombros (objetivo 4) y 36 min de trabajo aeróbico (objetivo 30).

Las propuestas de Luna, en cambio, se quedaron por **debajo de la dosis semanal objetivo**:

| Plan | Series/semana por grupo grande (objetivo) | Aeróbico/semana (objetivo) | Ejercicios por sesión (máximo permitido) |
|---|---|---|---|
| A, Luna | Pecho 4, piernas 8, hombros 2, espalda 2, brazos 0 (4) | 13,5 min (30) | 4 (6) |
| B, Luna | Pecho 6, espalda 6, hombros 4, brazos 4, piernas 12 (10) | — | 4 (7) |
| Motor de reglas (perfil casi igual a A) | Pecho 6, espalda 6, hombros 6, piernas 12 (4) | 36 min (30) | 8 (8) |

**4. Por qué ningún validador lo detecta:**
- Con la IA, la dosis objetivo **solo se clasifica**: `CalidadDosis` marca la semana como `DOSIS_LIMITADA`, pero no rechaza.
- V28 solo rechaza sesiones **insuficientes** (menos de 3 ejercicios de trabajo o menos de 6 series efectivas). Las de A tienen 4 ejercicios y 9 series y las de B, 4 ejercicios y 10 series. Ambas son `CORTA_RAZONABLE`: duran menos de la mitad del máximo, pero son eficaces según el criterio [HP][PRO].
- El motor de reglas sí llena hasta la dosis objetivo cuando hay tiempo.

**Consecuencia para el estudio:** con estos perfiles, el brazo de IA prescribe aproximadamente la **mitad del volumen** y del tiempo que el brazo de reglas, con la misma política. No es un fallo de código: es el comportamiento de cada generador dentro de lo que la política permite.

**Decisiones posibles** (no se ha aplicado ninguna):
- **(a)** Aceptarlo y explicar a los participantes que la duración es «hasta» sus minutos.
- **(b)** Pedir en el prompt que la IA llegue a la dosis semanal objetivo.
- **(c)** Añadir un criterio que rechace `DOSIS_LIMITADA` cuando hay ejercicios y tiempo disponibles.

(b) y (c) cambian la planificación y requerirían una evaluación pareada antes de activarse.

## 6. Lo que no se pudo verificar, por falta de credenciales

| Pendiente | Por qué | Cómo cerrarlo |
|---|---|---|
| **Resend real** | La clave de Resend no está disponible en esta sesión ni en Render, y en staging el correo está en `none` | En producción, cuando se abra la ventana de prueba: `FITSENSE_MAIL_TRANSPORT=resend` y recuperación con el buzón real del propietario. El código ya está validado con SMTP |
| **Entrega real de FCM** | Faltan las credenciales de `kora-fitpe`; la app de staging no está en Firebase | En producción con Kora 19 en un teléfono: tras generar el plan llega `PLAN_GENERATED`, y el lunes `PLAN_ADAPTED` o `WEEKLY_PLAN_READY` |
| **Registro en producción con los documentos definitivos** | T-1, P-1 y C-1 no están aprobados ni publicados | Aprobación del propietario, fusión de la PR #1 de Landing, variables `FITSENSE_LEGALDOCUMENTS_ITEMS_*` en Railway y una ventana de registro cerrada al terminar |
| **Variables de IA en Railway** (pregunta D7-MODELO de Landing) | Esta sesión no puede leer Railway | El propietario confirma que `FITSENSE_AI_MODEL`, `FITSENSE_AI_BASE_URL` y `FITSENSE_AI_API_FORMAT` no están definidas o apuntan a Luna |
