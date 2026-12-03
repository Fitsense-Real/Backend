# 03 · Recuperación de contraseña con correo real

**PR:** [#97](https://github.com/Fitsense-Real/Backend/pull/97) (Backend-C2), solo el texto del correo, **fusionada** (`09a92028`). Además, [#102](https://github.com/Fitsense-Real/Backend/pull/102) (C6, abierta y sin fusionar) trata el hallazgo de §8.
**Antecedentes:** `cierre_preproduccion/05_CORREO_Y_RECUPERACION.md` (configuración y procedimiento) y `preparacion_google_play_backend/COMPARATIVA_PROVEEDORES_CORREO.md` (proveedores). No se repiten aquí.

**Estado: el correo NO está operativo.** No hay proveedor contratado ni credenciales, y no se ha hecho ninguna prueba de entrega real.

## 1. Lo que se reutiliza sin cambios

Todo lo que pide la orden ya existe y no se ha tocado:
- **Solicitud.** `POST /api/v1/auth/password-reset/request` responde siempre 202 con el mismo cuerpo, exista o no la cuenta.
- **Confirmación.** `POST /api/v1/auth/password-reset/confirm` responde 204, o 400 con un único mensaje para código incorrecto, usado o caducado.
- **Token.**
  - 256 bits aleatorios, en base64url de 43 caracteres;
  - de un solo uso; confirmar invalida los demás pendientes;
  - en la base solo se guarda su **SHA-256**;
  - la fila se bloquea, para que dos confirmaciones simultáneas no lo usen dos veces.
- **Caducidad.** `FITSENSE_PASSWORD_RESET_TTL_MINUTES`, 30 por omisión (entre 5 y 120).
- **Límites.**
  - 3 solicitudes por hora y cuenta (`FITSENSE_PASSWORD_RESET_MAX_PER_HOUR`); por encima, la respuesta no cambia y no se envía nada;
  - por IP, 429 con `Retry-After` en la séptima solicitud.
- **Revocación de sesiones.** Cambiar la contraseña incrementa la versión del token: los JWT anteriores reciben 401. Queda un aviso de seguridad en la misma transacción (V64).
- **Envío.** Después del commit y fuera del hilo de la petición, para que el tiempo de respuesta no revele si la cuenta existe.

## 2. Transportes compatibles

| Transporte | Requisitos técnicos para Kora | Valoración |
|---|---|---|
| `resend` (API HTTPS) | Clave de API; dominio verificado con SPF y DKIM (y DMARC recomendado); remitente de ese dominio | **Recomendado.** Funciona en Railway, que en el plan Hobby bloquea el SMTP saliente. El plan gratuito publicado (100 al día, unos 3.000 al mes; **a confirmar al contratar**) cubre de sobra un estudio de decenas de personas |
| `brevo` (API HTTPS) | Clave de API; remitente o dominio verificado | Alternativa. Más volumen gratuito, pero el plan gratuito añade su marca a los correos |
| `smtp` (Spring Mail) | Servidor, puerto, usuario y clave SMTP | Solo fuera de Railway Hobby. No recomendado para correo transaccional desde un buzón personal |

### 2.1 Configuración recomendada (sin secretos)

> **Actualizado el 29/11/2026:** el proveedor elegido es **Resend**, con el dominio `koralabs.fit`. La configuración definitiva está en §9.2.

```properties
FITSENSE_MAIL_TRANSPORT=resend
FITSENSE_MAIL_FROM=no-reply@koralabs.fit
FITSENSE_MAIL_FROM_NAME=Kora
FITSENSE_MAIL_REPLY_TO=support@koralabs.fit
FITSENSE_MAIL_API_KEY=<SECRETO: solo en las variables del entorno de despliegue>
FITSENSE_PASSWORD_RESET_DELIVERY=email
FITSENSE_PASSWORD_RESET_TTL_MINUTES=30
# Vacía: modalidad de CÓDIGO (no hay App Links nuevos en esta orden)
FITSENSE_PASSWORD_RESET_LINK_TEMPLATE=
```

Si la configuración es incoherente, la aplicación **no arranca**: `delivery=email` sin transporte, un remitente inválido o `dev-log` fuera de los perfiles locales.

## 3. El correo (C2)

> **Sustituido por Backend-R1 (#108):** la plantilla vigente, en texto y HTML, está en §9.3. Lo que sigue es el texto de C2, como referencia.

Antes el texto no tenía tildes («contrasena») y solo daba la caducidad en UTC. Ahora:

```text
Asunto: Kora: código para restablecer tu contraseña

Hola:

Recibimos una solicitud para restablecer la contraseña de tu cuenta de Kora.

Para elegir una contraseña nueva, copia este código y pégalo en la app, en «Restablecer contraseña»:

<código de 43 caracteres>

Caduca en 30 minutos (el 28/11/2026 a las 14:30 UTC) y solo sirve una vez. Al cambiar la contraseña se cierran las sesiones
abiertas en otros dispositivos.

Si no lo pediste tú, ignora este mensaje: tu contraseña no cambia.
Nunca te pediremos tu contraseña ni este código por correo, teléfono o mensaje.
```

Características:
- texto plano en UTF-8: los tres transportes lo envían así, y Spring Mail usa UTF-8 por omisión;
- no lleva la contraseña, el correo del destinatario en el cuerpo ni ningún otro dato de la cuenta;
- el código es largo (43 caracteres) a propósito: es lo que hace inútil probar códigos. Por eso el correo dice que se **copie y pegue**. Acortarlo exigiría limitar los intentos de confirmación por código, y **no se ha cambiado**.

## 4. Seguridad operativa

| Punto | Comprobación |
|---|---|
| Ningún código en los logs de producción | `dev-log`, que lo escribe, **no arranca** fuera de los perfiles `local` y `local-dev`. Con `none` y `email` solo se registra `CORREO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=…`, sin destinatario. Lo prueba `RecuperacionPorCorreoIT.flujoCompleto`: ni el código, ni el correo, ni las contraseñas aparecen en el log |
| Fallos de entrega | Como mucho dos intentos (2 s de pausa), y el segundo **solo** si el fallo puede ser pasajero: 429, 5xx, timeout o corte. Una clave incorrecta (401), un dominio no autorizado (403) o un mensaje inválido (422) no se reintentan. Cada intento fallido deja `CORREO_FALLIDO … causa=… reintentable=…`, sin el cuerpo de la respuesta del proveedor (que repite el destinatario); el estado final es `CORREO_NO_ENVIADO … intentos=N`. Siguen el contador `CORREO_FALLIDO` y `ALERTA_OPERATIVA tipo=CORREO_FALLIDO` (R1, #108) |
| Cola en memoria | Un hilo y una cola de 200. Si se llena: `CORREO_DESCARTADO`, el contador y la alerta |
| **Riesgo de reinicio** | La cola vive en memoria: **un reinicio o un despliegue pierde los correos pendientes**. El token sigue en la base, pero la persona no lo recibe y tiene que pedirlo otra vez (hasta 3 por hora). Para un estudio pequeño se acepta. Mitigación: no desplegar en horas de uso y mirar `CORREO_FALLIDO`. **No se cambia en esta orden**; una cola persistente necesitaría una migración |
| Compatibilidad con Mobile | Modalidad de código con las pantallas ya existentes: pedir el código con el correo, y después código más nueva contraseña. Respuestas: 202; 204 / 400 / 429. Tras el 204, Mobile descarta el JWT guardado, porque ya no vale. Ejemplos 11 y 12 en `02` §4 |

## 5. Pruebas

Con correo **simulado** (GreenMail para SMTP; un servidor HTTP local para Resend y Brevo):

| Caso que pide la orden | Prueba |
|---|---|
| Solicitud | `RecuperacionPorCorreoIT.flujoCompleto`, `RecuperacionContrasenaIT.sinEnumeracion` |
| Código correcto | `RecuperacionPorCorreoIT.flujoCompleto` |
| Código incorrecto | `RecuperacionContrasenaIT.caducadoEInventado` |
| Código ya utilizado | `RecuperacionContrasenaIT.unSoloUso`, `RecuperacionPorCorreoIT.flujoCompleto` |
| Caducidad | `RecuperacionContrasenaIT.caducadoEInventado` |
| Límites y 429 | `RecuperacionContrasenaIT.limite` (por cuenta), `RecuperacionPorCorreoIT.limitePorIp` (429 con `Retry-After`) |
| Contraseña actualizada | `RecuperacionPorCorreoIT.flujoCompleto` (login con la nueva) |
| JWT anterior revocado | `RecuperacionPorCorreoIT.flujoCompleto` (401 con el antiguo) |
| Texto del correo | `MensajeDeRecuperacionTest` |
| Transportes | `TransportesDeCorreoTest` (Resend y Brevo contra un servidor simulado: formato, Reply-To, HTML, `Idempotency-Key`, clasificación de errores, timeout y corte; R1) |
| Reintentos, duplicados y log | `EnvioDeCorreoTest` (R1) |
| Resend de punta a punta | `RecuperacionConResendIT` (R1): configuración de producción (`resend` + `email`) contra un Resend simulado |

Resultado en la rama C2: **11 unitarias y 14 de integración, 0 fallos**.

## 6. Prueba de entrega real (preparada, NO ejecutada)

> **Actualizado el 29/11/2026:** el procedimiento concreto con Resend y el guion están en §9.4. Las medidas de esta tabla siguen valiendo para la prueba en preproducción.

Se hace cuando haya un **proveedor autorizado** y credenciales de pruebas, **solo** en preproducción y **solo** con un buzón sintético del equipo. Se sigue el procedimiento de `cierre_preproduccion/05_CORREO_Y_RECUPERACION.md` §3, midiendo además:

| Medida | Cómo | Criterio |
|---|---|---|
| Tiempo de entrega | Hora del `CORREO_ENVIADO` en el log frente a la hora de llegada al buzón | < 2 min en 10 envíos |
| Bandeja | Bandeja de entrada, no spam, en al menos dos proveedores de buzón (p. ej. Gmail y Outlook) | 10/10 en bandeja de entrada |
| Autenticación | Cabeceras `Authentication-Results`: SPF, DKIM y DMARC | `pass` en los tres |
| Texto | Tildes, código completo y caducidad legibles en Android | Revisión visual |

**No se declara operativo el correo sin esta prueba y su acta.**

## 7. Estado

| Punto | Clasificación |
|---|---|
| Flujo de recuperación (código, límites, revocación) | **RESUELTO** (ya existía; probado) |
| Texto del correo apto para uso real | **RESUELTO** (integrado: #97) |
| Proveedor y dominio | **DECIDIDO: Resend**, `koralabs.fit`, `no-reply@koralabs.fit` (el propietario confirma la configuración en Resend) |
| Implementación de Resend (Reply-To, HTML, idempotencia, fallos) | **IMPLEMENTACIÓN TERMINADA** (integrado: #108) |
| Configuración | **CONFIGURACIÓN PREPARADA**, sin cargar en ningún entorno (§9.2) |
| Prueba real con Resend | **NO EJECUTADA** (sin API key ni acceso a `api.resend.com` desde el entorno del agente; guion en §9.4) |
| Servicio habilitado para participantes | **NO HABILITADO** |
| Cola de correo persistente | **PENDIENTE** (riesgo aceptado y documentado) |
| Solo vale el código más reciente | **RESUELTO** (integrado: #102; §8) |

## 8. Hallazgo de Mobile: el código anterior seguía valiendo

**Observación:** al pedir un código nuevo, el anterior seguía siendo válido hasta que se usaba uno de los dos.

**Diagnóstico** sobre el código de `generation`:
- `solicitar` creaba el token sin tocar los pendientes; solo `confirmar` invalidaba los demás.
- **No era una decisión del contrato:** ningún documento ni prueba lo exigía. `RecuperacionContrasenaIT.unSoloUso` confirma el segundo y solo después comprueba que el primero no vale.
- **Era una debilidad menor:** varios códigos válidos a la vez para la misma cuenta.

**Corrección**, en [#102](https://github.com/Fitsense-Real/Backend/pull/102) y **no fusionada**: esta orden no lo autoriza y no se mezcla con #97.

| Punto | Comportamiento con #102 |
|---|---|
| Política | **Solo vale el código más reciente.** Una solicitud nueva invalida los pendientes |
| Límite | Por encima de 3 por hora no se emite código ni se invalida nada: el último enviado sigue valiendo |
| Concurrencia | Solicitar y confirmar bloquean primero la cuenta y después los tokens: sin cruce de bloqueos, límite exacto, nunca dos códigos vigentes. Un código nunca sirve dos veces |
| Reenvíos | Si un correo anterior llega tarde, su código da 400. El correo nuevo lo avisa: «Si pediste más de un código, solo vale el del correo más reciente» |
| Disponibilidad | Si el correo más reciente se pierde (cola en memoria y reinicio), hay que pedir otro (§4) |
| Contrato HTTP | Sin cambios (202/204/400/429). Sin migración |
| Pruebas | `soloElMasReciente`, `porEncimaDelLimiteNoInvalida`, `simultaneas` (5 rondas en paralelo, sin 5xx) y las de recuperación existentes: 0 fallos |

**Mientras #102 no se fusione**, el comportamiento sigue siendo el anterior.

## 9. Resend: decisión definitiva (Backend-R1, #108)

### 9.1 Qué ya existía y qué cambió

- **Ya existía:** el transporte `resend` (`POST https://api.resend.com/emails`, `Authorization: Bearer`), la cola posterior al commit, la validación de la configuración al arrancar y los logs sin datos personales.
- **El envío real se activa con `FITSENSE_PASSWORD_RESET_DELIVERY=email`**, no con `resend`. `email` elige el canal de entrega; `FITSENSE_MAIL_TRANSPORT=resend` elige el proveedor.
- **Cambios de R1:**
  - Reply-To opcional (`FITSENSE_MAIL_REPLY_TO`);
  - plantilla nueva en texto y HTML;
  - `Idempotency-Key` propia de cada mensaje;
  - reintentos solo ante fallos pasajeros;
  - estado final `CORREO_NO_ENVIADO`;
  - `CORREO_ENVIADO` con el id de Resend.
- **No cambian:** el contrato HTTP de Mobile, el código (43 caracteres, 256 bits, guardado solo como hash), su vigencia, el límite de solicitudes ni la regla de #102.

### 9.2 Variables del entorno (sin secretos)

| Variable | Valor |
|---|---|
| `FITSENSE_PASSWORD_RESET_DELIVERY` | `email` |
| `FITSENSE_MAIL_TRANSPORT` | `resend` |
| `FITSENSE_MAIL_FROM` | `no-reply@koralabs.fit` |
| `FITSENSE_MAIL_FROM_NAME` | `Kora` |
| `FITSENSE_MAIL_REPLY_TO` | `support@koralabs.fit`, solo cuando se compruebe que esa dirección recibe; si no, vacía |
| `FITSENSE_MAIL_API_KEY` | **Secreto.** Solo en la variable privada del entorno. Clave de Resend con permiso *Sending access* limitada al dominio `koralabs.fit` |
| `FITSENSE_MAIL_API_BASE_URL` | No hace falta: por omisión `https://api.resend.com`. Solo admite `https`, o `http` contra localhost en pruebas |

Con una combinación incoherente la aplicación **no arranca**:
- `email` con transporte `none`;
- `resend` sin clave;
- un remitente o un Reply-To inválidos;
- `dev-log` fuera de `local` o `local-dev`.

La clave **nunca** va en `application.properties`, en Git, en las pruebas ni en la documentación.

### 9.3 Plantilla con la identidad oficial de Kora (29/11/2026)

- **Remitente:** `Kora <no-reply@koralabs.fit>`.
- **Responder a:** `support@koralabs.fit`.
- **Asunto:** «Recuperación de contraseña — Kora».

```text
Kora

Recupera tu contraseña

Hola,

Recibimos una solicitud para restablecer la contraseña de tu cuenta de Kora.
Introduce el siguiente código en la aplicación para continuar.

Tu código de recuperación es:

<código de 43 caracteres>

- Válido durante <N> minutos.
- Solo puede utilizarse una vez.
- Si solicitaste varios códigos, únicamente es válido el más reciente.

Si no solicitaste este cambio, puedes ignorar este correo. Por seguridad, nunca compartas tu código.

--
Equipo Kora
support@koralabs.fit
```

**Vigencia (`<N>`).** Sale de `fitsense.password-reset.ttl-minutes` (`FITSENSE_PASSWORD_RESET_TTL_MINUTES`), la **misma** propiedad con la que el servicio caduca el código. La plantilla no fija ni 10 ni 30. El valor por omisión del repositorio es 30; con 10 en el entorno, el correo dice 10 y el código caduca a los 10 minutos (`RecuperacionConResendIT`).

#### Fuente del logotipo

| Recurso | Dónde | Uso |
|---|---|---|
| Logotipo completo (símbolo y nombre), PNG 342×154 | MobileApp `assets/images/kora/logo.png` (widget `KoraLogo`) | Referencia visual. **No se usa en el correo**: es un archivo de Mobile y **no está publicado** en `koralabs.fit` (`/assets/logo.png` y `/assets/kora-logo.png` dan 404) |
| Símbolo oficial, PNG 180×180 | LandingPage `assets/apple-touch-icon.png`, publicado en **`https://koralabs.fit/assets/apple-touch-icon.png`** | **Se usa en el correo.** El 29/11/2026 devolvió `200 image/png` y es idéntico byte a byte al del repositorio LandingPage |
| Símbolo oficial, SVG | LandingPage `assets/kora-mark.svg` (`https://koralabs.fit/assets/kora-mark.svg`) | No se usa: Gmail y Outlook no muestran SVG |

La cabecera compone el logotipo **como lo hace la landing** (`.logo` = `kora-mark.svg` + el texto «kora»):
- el símbolo oficial en PNG, de 40×40 px, con el texto alternativo «Kora»;
- la palabra «kora» en texto, en verde bosque, peso 600 y espaciado `-0.04em` (Archivo, como la landing, o la letra sin serifa del sistema);
- con las imágenes bloqueadas, el nombre sigue a la vista.

La URL es configurable con `FITSENSE_MAIL_LOGO_URL` (`fitsense.mail.logo-url`). Por omisión es la de arriba. Solo admite `https`; vacía, la cabecera lleva solo el nombre.

**Para usar el logotipo completo** (símbolo y nombre en una sola imagen), hay que publicarlo antes en la landing. Por ejemplo, copiar `assets/images/kora/logo.png` de Mobile a LandingPage como `assets/kora-logo-email.png`, idealmente a doble resolución (684×308) y con fondo transparente. Después, poner esa URL en `FITSENSE_MAIL_LOGO_URL` y ajustar el ancho en la plantilla. No se ha publicado nada.

#### Diseño

| Elemento | Diseño |
|---|---|
| Fondo | Marfil `#F7F5ED` |
| Tarjeta | Blanca, de 560 px como máximo, borde `#E4E1D6`, radio de 16 px |
| Cabecera | Logotipo sobre fondo blanco y un separador fino. Sin cabecera verde (diferencia con #110) |
| Título | «Recupera tu contraseña» en verde bosque `#0F2E25` |
| Código | Etiqueta «CÓDIGO DE RECUPERACIÓN» y recuadro marfil con borde suave y radio de 12 px. Letra monoespaciada centrada de 20 px (18 px en pantallas estrechas) que se parte sin desbordar |
| Condiciones | Tres líneas cortas (vigencia, un solo uso, solo el más reciente) con un punto lima como único acento |
| Pie | Aviso para ignorar el correo, «Equipo Kora» y `support@koralabs.fit` (el `FITSENSE_MAIL_REPLY_TO` configurado; vacío, no se muestra) |
| Modo oscuro | `@media (prefers-color-scheme: dark)` y `[data-ogsc]` (Outlook) con los colores oscuros de Mobile (`#050708`, `#0D1112`, `#171A1B`, `#F5F7F7`, `#A7B0B0`) y el código en lima |

Compatibilidad:
- tablas y estilos en línea;
- un bloque `<style>` solo para el modo oscuro y las pantallas estrechas, que los clientes que no lo admiten ignoran;
- condicional para Outlook (`<!--[if mso]>`);
- sin JavaScript ni CSS externo;
- versión de texto plano con la misma estructura.

Contraste WCAG AA (≥ 4,5:1) en claro y en oscuro: `MensajeDeRecuperacionTest.contraste`.

**Revisión visual:** el HTML real se renderizó en Chromium. Capturas en `evidencia/`:
- `correo_recuperacion_escritorio_680.png`;
- `correo_recuperacion_movil_375.png`;
- `correo_recuperacion_movil_320.png`;
- `correo_recuperacion_imagenes_bloqueadas_680.png`;
- `correo_recuperacion_modo_oscuro_375.png`.

En todas: sin desplazamiento horizontal y con el código completo dentro de su recuadro. Muestra en `evidencia/correo_recuperacion_muestra.{txt,html}`.

No cambian el código, su vigencia, la validación, el contrato HTTP, la idempotencia, los reintentos, los límites ni la configuración de Resend.

### 9.4 Prueba real (pendiente, desde la computadora del propietario)

El entorno del agente no tiene la API key y su red bloquea `api.resend.com`, así que **no se envió ningún correo real**.

Guion: `prueba_real_resend.sh`, en esta carpeta. Qué hace:
- levanta un PostgreSQL **desechable** en Docker (puerto 55432) y el backend en `local-dev`;
- no puede usar Neon: `LocalProfileGuard` lo impide y el guion vacía `SPRING_DATASOURCE_*` y `DB_PASSWORD`;
- crea una cuenta **sintética** con el buzón de prueba;
- pide el código, lo que hace un envío real;
- deja que la persona compruebe la llegada, el remitente y el aspecto, y pegue el código;
- comprueba el cambio de contraseña, la sesión anterior revocada y el código usado rechazado;
- comprueba que ni la clave ni el código aparecen en el log;
- al terminar borra la base y para el backend.

```bash
export BUZON_PRUEBA="buzon-de-prueba@ejemplo.com"
bash docs/FitSense/integracion_final_estudio/prueba_real_resend.sh
```

La clave se lee de `FITSENSE_MAIL_API_KEY` o se pide sin mostrarla. El bloque «RESULTADO» que imprime no tiene secretos y es la evidencia que hay que guardar. Además:
- responder al correo recibido, para comprobar que `support@koralabs.fit` recibe (C-3b en `08`);
- en el panel de Resend (*Emails*), buscar el `id_proveedor` que imprime el guion y mirar el estado *Delivered*;
- en las cabeceras del correo recibido, comprobar SPF, DKIM y DMARC en `pass`.

**Ensayo del guion (no es la prueba real):** el 29/11/2026 se ejecutó completo en el entorno del agente contra un servidor local que imita a Resend. Resultado: 10 de 10 comprobaciones bien. La petición llevó `Authorization: Bearer`, `Idempotency-Key`, `from` `Kora <no-reply@koralabs.fit>`, `reply_to` `support@koralabs.fit`, el asunto correcto y la versión HTML. El código funcionó, la contraseña cambió, la sesión anterior quedó revocada, el código usado se rechazó y el log no tenía la clave ni el código.

### 9.5 Qué falta para habilitar la recuperación en Mobile

1. Ejecutar §9.4 con Resend real y guardar el resultado.
2. Comprobar que `support@koralabs.fit` recibe, o dejar el Reply-To vacío.
3. Cargar las variables de §9.2 en el entorno donde se vaya a usar. El despliegue lo decide el propietario.
4. Repetir allí una solicitud con el buzón de prueba.
5. Solo entonces, compilar Mobile con `--dart-define=PASSWORD_RECOVERY_ENABLED=true`. Mobile `2eb0920` ya tiene las pantallas y llama a `/auth/password-reset/request` y `/auth/password-reset/confirm`, sin cambios de contrato. Sin ese indicador, la app dice que la recuperación todavía no está disponible.

