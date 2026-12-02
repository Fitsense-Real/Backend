# 10 · Retirada, privacidad y eliminación web

Cierre técnico de los hallazgos de la auditoría de retirada y eliminación (02/12/2026, sobre `bea8de89`). Las **decisiones metodológicas y legales** quedan identificadas en §6 y **no se activan** aquí.

## 1. Qué cambia en el backend

| Hallazgo | Antes | Ahora | Tipo |
|---|---|---|---|
| H-3. Semanas posteriores a la retirada en los resultados | Se exportaban todas las semanas medidas del retirado | Las semanas que **empiezan después** de la retirada **nunca** entran en la exportación ni en la analítica (`SemanasDeInvestigacion`) | Corrección técnica (regla adoptada: nada posterior a la retirada en los resultados) |
| H-2. Semana de la retirada | Se exportaba como cualquier otra, mezclando la actividad posterior | Se exporta **marcada** (`withdrawal_week=true`), con `withdrawal_date` y `post_withdrawal_sessions`. Política `FITSENSE_RESEARCH_WITHDRAWAL_WEEK`: `FLAG` (por omisión, sin cambiar nada de la medición) o `EXCLUDE` (preparada, no activa) | Mecanismo técnico; elegir la política es una **decisión metodológica** |
| H-1. Actividad tras la retirada | Se registraba sin distinción | Se sigue permitiendo (uso personal del plan ya publicado: **dato operativo**). Queda **identificada** por `started_at >= withdrawn_at` y nunca forma parte de una semana posterior exportada | Sin cambio funcional; bloquearla es la decisión D-B1 |
| H-4. «Datos que no identifican» | La exportación no decía qué era | Cabecera `X-Kora-Data-Classification: PSEUDONYMIZED_INDIVIDUAL_RECORDS` y documentación: **registros individuales seudonimizados, no anónimos** | Corrección técnica; el texto legal es la propuesta P-1 |
| Trazabilidad de exportaciones | `ADMIN_EXPORT adminId export filas` | Además `exportId` (también en la cabecera `X-Kora-Export-Id`), clasificación, rango y política | Corrección técnica |
| Exportaciones desactualizadas | No había forma de saberlo | `GET /api/v1/admin/exports/staleness?exportedAt=…` → eliminaciones completadas y retiradas posteriores, `mustReplace` y `mustReview`, sin datos de personas | Corrección técnica |
| Eliminación completa | Correcta | **Sin cambios** | — |

Lo que **no** cambia:
- la fórmula de adherencia y lo que mide el cierre semanal;
- O20/V65 y el catálogo;
- la eliminación;
- Flyway y las migraciones: no hay ninguna nueva;
- la IA.

## 2. Exportación de investigación (`GET /api/v1/admin/exports/weekly-metrics`)

- **Acceso:** solo `ADMIN`; cada exportación se audita (`ADMIN_EXPORT`).
- **Columnas:** las 23 anteriores, sin cambios, más tres al final:

| Columna | Contenido |
|---|---|
| `withdrawal_date` | Fecha **local** de la retirada (zona de la cuenta), vacía si no se retiró |
| `withdrawal_week` | `true` en la semana que contiene la retirada: semana **incompleta** |
| `post_withdrawal_sessions` | Sesiones de esa semana iniciadas después de la retirada (uso personal; **no** deben analizarse) |

- **Clasificación:** registros individuales **seudonimizados**. `P-xxx` no anonimiza (`04_ANONIMIZACION.md` de la auditoría): no entregar a terceros sin una autorización expresa.
- **Procedimiento de supresión y actualización:**
  1. Cada archivo tiene su `X-Kora-Export-Id` y su hora en el registro `ADMIN_EXPORT`.
  2. Antes de usar o compartir un archivo, se consulta `GET /staleness?exportedAt=<hora de la exportación>`.
  3. Si `mustReplace=true` (hubo eliminaciones de cuenta después), **se destruye el archivo y se exporta de nuevo**. El archivo nuevo ya no contiene a las personas eliminadas: el registro de eliminaciones no guarda su código, por diseño, así que no se pueden borrar filas sueltas del archivo antiguo.
  4. Si `mustReview=true` (hubo retiradas), se revisa según la decisión sobre los datos de los retirados (D-B3).
  5. Las copias derivadas (hojas de cálculo, análisis) siguen la misma regla.

## 3. Contrato web definitivo (sin endpoints nuevos)

| Endpoint | Cuerpo | Respuestas |
|---|---|---|
| `POST /api/v1/account-deletion/requests` | `{"email":"…"}` | **202**, el mismo cuerpo exista o no la cuenta; 429 + `Retry-After` (`DEMASIADAS_SOLICITUDES`, por IP); 400 si el cuerpo es inválido. Como mucho 3 correos por hora y cuenta, sin cambiar la respuesta |
| `POST /api/v1/account-deletion/confirm` | `{"token":"…","confirm":true}` | **200 `DELETED`** o **202 `PENDING`** (`deletionId`, `requestedAt`, `completedAt`), con `Cache-Control: no-store`. 400 `CONFIRMACION_REQUERIDA`: sin `confirm=true`; el token **no** se gasta. 400 «El enlace de eliminacion no es valido o ha caducado.»: inventado, caducado o ya usado. 429. 503 `ELIMINACION_NO_REGISTRADA`: el mismo enlace sirve para reintentar |
| `GET /api/v1/account-deletion/requests/{deletionId}` | — | 200 `{status, deletionId, requestedAt, completedAt}`, **sin** nombre, correo ni salud; 404; 429 |

Comportamiento del token:
- 256 bits aleatorios, de un solo uso, con caducidad de 30 minutos (`FITSENSE_ACCOUNT_DELETION_WEB_TTL_MINUTES`);
- solo se guarda su SHA-256;
- **solo un POST borra**: un GET del enlace no hace nada.

Pruebas: `EliminacionWebIT` (6, SMTP) y `EliminacionWebLandingIT` (5: Resend, `#token=`, CORS, cancelación, pendiente y reintento).

## 4. Configuración para la landing (ejemplo, sin secretos; no activado)

```properties
# Enlace con el token en el FRAGMENTO: el navegador no lo envía al servidor de la landing (ni en logs ni en Referer).
FITSENSE_ACCOUNT_DELETION_WEB_LINK_TEMPLATE=https://koralabs.fit/eliminar-cuenta.html#token={token}
FITSENSE_ACCOUNT_DELETION_WEB_TTL_MINUTES=30
# Orígenes exactos, sin comodines (CorsOrigins los rechaza). Sin credenciales: no hay cookies.
FITSENSE_CORS_ORIGINS=https://koralabs.fit,https://www.koralabs.fit
# Correo por Resend (como la recuperación); la clave solo como secreto del entorno.
FITSENSE_MAIL_TRANSPORT=resend
FITSENSE_MAIL_FROM=no-reply@koralabs.fit
FITSENSE_MAIL_FROM_NAME=Kora
FITSENSE_MAIL_REPLY_TO=support@koralabs.fit
FITSENSE_MAIL_API_KEY=<secreto>
```

- **Ruta definitiva acordada con la Landing (rama `eliminar-cuenta`, Fitsense-Real/LandingPage#1):** `/eliminar-cuenta.html`. `vercel.json` no tiene `cleanUrls`, así que `/eliminar-cuenta` daría 404. Para pruebas locales: plantilla `http://localhost:5173/eliminar-cuenta.html#token={token}` (http solo se admite con localhost) y `FITSENSE_CORS_ORIGINS=http://localhost:5173`.
- Comportamiento de la página según la Landing:
  - consulta el estado con el `deletionId` de `/confirm` (como mucho 3 veces);
  - trata el 400 de `/confirm` como «enlace no válido» sin distinguir la causa;
  - con un 503 permite reintentar con el mismo enlace;
  - valida que el token sea base64url;
  - lo quita de la barra (`history.replaceState`);
  - solo hace el POST al pulsar;
  - no carga analítica.
- El backend admite el fragmento: la plantilla solo exige `https` y `{token}`, y `EliminacionWebLandingIT` lo prueba.
- **Alternativa con parámetro de consulta** (`?token={token}`), si la página no pudiera leer el fragmento: `<meta name="referrer" content="no-referrer">`, quitar el token de la barra con `history.replaceState` nada más leerlo, y sin analítica en esa página.
- **Requisitos de la página:**
  - leer `location.hash`;
  - mostrar «¿Eliminar definitivamente?» y hacer el `POST /confirm` solo al pulsar;
  - **sin `analytics.js`** en esas pantallas y sin registrar el token;
  - sin secretos en el JavaScript: la API es pública y no lleva clave.
- **Antes de producción:** una prueba aislada con Resend real hacia un buzón propio (`prueba_real_resend.sh`), con la página en un entorno de prueba.

## 5. Datos operativos frente a datos de investigación tras la retirada

| Dato tras la retirada | Se registra | ¿Investigación? |
|---|---|---|
| Ver el historial y el plan publicado | Lectura | No |
| Sesiones, ejercicios, omisiones y dolor del plan vigente | Sí (operativo: uso personal y seguridad) | **No**. Identificado (`started_at >= withdrawn_at`); fuera de las semanas posteriores; marcado en la semana de la retirada |
| Planes nuevos, adaptaciones, intervenciones | **No** (bloqueados) | — |
| Medición de la semana de la retirada | Sí (el cierre la mide, sin cambios) | Según la política: `FLAG` (marcada) o `EXCLUDE` |
| Semanas posteriores | No (el ciclo no las mide) y, si existieran, nunca se exportan | **No** |

## 6. Decisiones sujetas a aprobación (no activadas)

| Id | Decisión | Opciones | Recomendación |
|---|---|---|---|
| D-B1 | Uso del plan vigente tras la retirada | Permitir (hoy) / bloquear el registro | Permitir como uso personal, fuera de la investigación |
| D-B2 | Semana de la retirada | `FLAG` (hoy) / `EXCLUDE` / medir hasta `withdrawn_at` (cambia la medición) | Tratarla como **incompleta y fuera del análisis principal** (`EXCLUDE`, o `FLAG` con exclusión en el plan de análisis). Sin ceros artificiales |
| D-B3 | Datos previos del retirado | Conservar con base explícita / excluir / elige el participante | Conservar solo si el consentimiento lo dice y el comité lo aprueba |
| D-UPC | Qué recibe la UPC | Registros seudonimizados con autorización / solo agregados | Solo agregados mientras no haya autorización expresa |
| D-IA | IA con datos reales (H-8) | Ver `11_PROPUESTAS_PRIVACIDAD.md` | Bloquear el uso con datos reales hasta tener garantías escritas de Replicate |
| D-3 | Copias | Ver `11_PROPUESTAS_PRIVACIDAD.md` | — |
