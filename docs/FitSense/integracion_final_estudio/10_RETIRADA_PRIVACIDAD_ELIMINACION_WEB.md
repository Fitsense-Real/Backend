# 10 · Retirada, privacidad y eliminación web

Cierre técnico de los hallazgos de la auditoría de retirada y eliminación (02/12/2026, sobre `bea8de89`). Las **decisiones metodológicas y legales** quedan identificadas en §6 y **no se activan** aquí.

## 1. Qué cambia en el backend

| Hallazgo | Antes | Ahora | Tipo |
|---|---|---|---|
| H-3. Semanas posteriores a la retirada en los resultados | Se exportaban todas las semanas medidas del retirado | Las semanas que **empiezan después** de la retirada **nunca** entran en la exportación ni en la analítica (`SemanasDeInvestigacion`) | Corrección técnica (regla adoptada: nada posterior a la retirada en los resultados) |
| H-2. Semana de la retirada | Se exportaba como cualquier otra, mezclando la actividad posterior. Con la primera versión de esta PR (`FLAG`) quedaba marcada, pero **seguía entrando como semana válida** en el resumen, la distribución, las tendencias, los segmentos y la última semana del listado | Es **incompleta** y **nunca** es una observación válida (`primary_analysis_eligible=false`). Ningún indicador agregado la usa, con cualquier política. En los registros por semana (CSV y detalle) `FLAG` la muestra marcada con su valor medido (auditoría y sensibilidad) y `EXCLUDE` la quita. Sin ceros ni prorrateo; la fórmula no cambia | Corrección técnica; la política de los registros (`FLAG`/`EXCLUDE`) es la **decisión D-B2** |
| Semana anterior con actividad posterior | No se detectaba | Si alguna sesión que cuenta en una semana anterior empezó después de la retirada (un entrenamiento de esa semana hecho o reportado tarde), esa semana tampoco es válida | Corrección técnica |
| `post_withdrawal_sessions` | Primera versión: sesiones del **último** plan de la semana con `started_at >= withdrawn_at`, **incluidos intentos que no cuentan**, y sin las versiones anteriores del plan de la semana | Solo las sesiones que el cierre semanal cuenta en **esa** semana (las que cuentan para la adherencia, de entrenamientos no reemplazados de cualquier versión del plan de la semana) y que empezaron en o después de la retirada | Corrección técnica |
| H-1. Actividad tras la retirada | Se registraba sin distinción | Se sigue permitiendo (uso personal del plan ya publicado: **dato operativo**). Queda **identificada** por `started_at >= withdrawn_at` y nunca forma parte de una semana posterior exportada | Sin cambio funcional; bloquearla es la decisión D-B1 |
| H-4. «Datos que no identifican» | La exportación no decía qué era | Cabecera `X-Kora-Data-Classification: PSEUDONYMIZED_INDIVIDUAL_RECORDS` y documentación: **registros individuales seudonimizados, no anónimos** | Corrección técnica; el texto legal es la propuesta P-1 |
| Trazabilidad de exportaciones | `ADMIN_EXPORT adminId export filas` | Además `exportId` (también en la cabecera `X-Kora-Export-Id`), clasificación, rango y política | Corrección técnica |
| Exportaciones desactualizadas | No había forma de saberlo | `GET /api/v1/admin/exports/staleness?exportedAt=…` → eliminaciones completadas y retiradas posteriores, `mustReplace` y `mustReview`, sin datos de personas | Corrección técnica |
| Eliminación completa | Correcta | **Sin cambios** | — |

### 1.1 Regla única de semanas de investigación (`SemanasDeInvestigacion`)

Fecha de la retirada = fecha **local** de `withdrawn_at` en la zona de la cuenta (la misma con la que se fijan las semanas). Para un retirado, cada semana medida es:

| Tipo | Definición | ¿Elegible? |
|---|---|---|
| Anterior | Termina antes de la fecha local de la retirada | Sí, salvo que tenga alguna sesión suya iniciada tras la retirada |
| De la retirada | Contiene la fecha local de la retirada | **Nunca** (incompleta) |
| Posterior | Empieza después de la fecha local de la retirada | **Nunca**; además, nunca aparece |

| Salida | Con `FLAG` (activa) | Con `EXCLUDE` (preparada) |
|---|---|---|
| Resumen, distribución (gráficas), tendencias, segmentos, última semana del listado | Solo semanas elegibles | Solo semanas elegibles |
| CSV de investigación y detalle por participante | Elegibles y no elegibles no posteriores, **marcadas** | Solo semanas elegibles |
| Semanas posteriores | Nunca | Nunca |

**Atribución de sesiones a semanas.** Es la misma que usa el cierre semanal (`fetchWeekDenominator` y `fetchCountedSessionsOf`). Una sesión pertenece a la semana de su entrenamiento planificado, no a la fecha en que empezó; así lo exige ya la medición, para que los reportes retroactivos y la zona horaria no cambien de semana una sesión. Por eso:
- Un entrenamiento de la semana 2 hecho tarde, el jueves de la semana 3 y después de la retirada, cuenta en la semana 2. Esa semana deja de ser elegible.
- No cuenta en la semana 3, aunque ocurriera en sus fechas.
- Las sesiones de otra semana no cuentan nunca, aunque compartan plan o fechas.

Los instantes (`started_at` y `withdrawn_at`) se comparan como instantes, así que la zona horaria no altera el orden.

**Por qué la semana incompleta sale de los agregados también con `FLAG`.** Un agregado no puede llevar marcas, y la orden pide que la semana marcada no se use por accidente en resultados finales. `FLAG` se mantiene como mecanismo de identificación y auditoría en los registros por semana. No se activa ninguna política nueva de medición: el cierre mide igual y el valor medido se conserva.

Lo que **no** cambia:
- la fórmula de adherencia y lo que mide el cierre semanal;
- O20/V65 y el catálogo;
- la eliminación;
- Flyway y las migraciones: no hay ninguna nueva;
- la IA.

## 2. Exportación de investigación (`GET /api/v1/admin/exports/weekly-metrics`)

- **Acceso:** solo `ADMIN`; cada exportación se audita (`ADMIN_EXPORT`).
- **Columnas:** las 23 anteriores, sin cambios, más cuatro al final:

| Columna | Contenido |
|---|---|
| `withdrawal_date` | Fecha **local** de la retirada (zona de la cuenta), vacía si no se retiró |
| `withdrawal_week` | `true` en la semana que contiene la retirada: semana **incompleta** |
| `post_withdrawal_sessions` | Sesiones que cuentan en la medición de esa semana y empezaron en o después de la retirada (uso personal; **no** deben analizarse) |
| `primary_analysis_eligible` | `true` si la fila es una observación válida del estudio. **El análisis principal debe filtrar `primary_analysis_eligible=true`** (con `EXCLUDE` todas las filas lo son) |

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
| `POST /api/v1/account-deletion/requests` | `{"email":"…"}` | **202** `{"message":"Si el correo corresponde a una cuenta, recibiras un enlace para confirmar la eliminacion."}`, el mismo cuerpo exista o no la cuenta; 429 + `Retry-After` (`DEMASIADAS_SOLICITUDES`; 20 por IP cada 15 minutos); 400 si el cuerpo es inválido. Como mucho 3 correos por hora y cuenta, sin cambiar la respuesta |
| `POST /api/v1/account-deletion/confirm` | `{"token":"…","confirm":true}` | **200 `DELETED`** o **202 `PENDING`** (`deletionId`, `requestedAt`, `completedAt`), con `Cache-Control: no-store`. 400 `CONFIRMACION_REQUERIDA`: sin `confirm=true`; el token **no** se gasta. 400 «El enlace de eliminacion no es valido o ha caducado.»: inventado, caducado o ya usado. 429. 503 `ELIMINACION_NO_REGISTRADA`: el mismo enlace sirve para reintentar |
| `GET /api/v1/account-deletion/requests/{deletionId}` | — | 200 `{status, deletionId, requestedAt, completedAt}`, **sin** nombre, correo ni salud; 404; 429 |

**Formato real de los errores** (comprobado contra el Backend real):

```json
{"timestamp":"…","status":400,"error":"Bad Request","message":"…","details":["CONFIRMACION_REQUERIDA"]}
```

El código, cuando existe, va en `details[0]`; no hay un campo `code`. Ejemplos reales:
- `details:["CONFIRMACION_REQUERIDA"]`;
- `details:["DEMASIADAS_SOLICITUDES"]` (429, con `Retry-After` en segundos, expuesto por CORS);
- `details:["email: must not be blank"]`;
- 404 con `details:[]`;
- 400 con `details:[]` para un `deletionId` que no es un UUID.

Un GET a `/confirm` responde 405.

Comportamiento del token:
- 256 bits aleatorios, de un solo uso, con caducidad de 30 minutos (`FITSENSE_ACCOUNT_DELETION_WEB_TTL_MINUTES`, **entre 5 y 120**: fuera de ese rango el Backend no arranca);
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

## 4.1 Prueba REAL de extremo a extremo con la Landing (02/12/2026)

**Entorno aislado:**
- Backend real (jar de esta rama, perfil `local-dev`, Flyway sobre una base nueva: 69 migraciones hasta V66);
- PostgreSQL 16 desechable;
- Mailpit v1.21.8 (binario oficial; Docker Hub limitaba las descargas);
- la página real de la rama `eliminar-cuenta` (LandingPage#1, `63c1a12`) servida en `localhost:5173` y manejada con Chromium;
- solo cuentas sintéticas `@e2e.local`.

**Sin:** Neon, Replicate ni correos reales. Ningún endpoint simulado.

| Ejecución | Resultado |
|---|---|
| `tests/integracion-real.test.js` sin cambios (TTL 5) | **7/7** |
| Versión ajustada, con caducidad real (5 min) y límite por IP | **9/9** |
| `tests/integracion-real-extra.test.js`: token inventado, formato de errores, token caducado, 503 con reintento del mismo enlace, 202 con estado por `deletionId` y reanudación, residuos y cuenta testigo | **6/6** |
| Pasos 1–14 por la API real, sobre una base nueva: sobre todo el 12, el **JWT emitido antes del borrado** | **14/14**: 401 en `GET /users/me`, `GET /users/me/plan/current` y `POST /users/me/profile`; la otra cuenta sigue con 200 |

**Base de datos tras los borrados:**
- el correo de cada cuenta eliminada no aparece en ninguna de las 133 columnas de texto o JSON;
- `account_deletions` solo guarda recuentos, sin `user_id`;
- de los tokens solo se guarda el hash;
- la cuenta testigo (con perfil y plan) queda con las mismas filas.

**Logs** (`sensitive-detail=false`, como en producción): ninguno de los 11 tokens enviados ni ninguno de los 11 correos aparece en ellos.

**CORS:**
- `https://koralabs.fit` y `https://www.koralabs.fit`: 200 y `Allow-Origin` exacto, sin credenciales;
- `http://koralabs.fit`, subdominios y dominios falsos: 403.

**Ajuste necesario del arnés:** documentaba `FITSENSE_ACCOUNT_DELETION_WEB_TTL_MINUTES=1`, pero el Backend exige un TTL entre 5 y 120 minutos. La versión ajustada espera el TTL configurado. No hubo más diferencias de contrato.

## 4.2 Qué versión contiene el flujo web y qué hace falta para un entorno de pruebas

- **`main` (`7b8a6d34`) NO contiene el flujo.** Le faltan los endpoints, el servicio de eliminación, Resend y CORS, y llega solo hasta la migración V24. Producción no debe asumirse compatible.
- **El flujo existe en `generation` (`bea8de89`) y en esta PR.**
  - Depende de las migraciones V60 (eliminaciones) y V62 (solicitudes web), y del resto hasta V66, que está ordenado y versionado.
  - No se puede aislar en unos pocos commits: son 401 commits por delante de `main`.
- **Entorno de pruebas propuesto (no desplegado):**
  1. un servicio de Railway aparte con la cabeza de esta PR;
  2. una base **nueva** o una rama de Neon creada para pruebas, nunca la de producción, con `FITSENSE_FLYWAY_MIGRATE=true` solo en el primer arranque;
  3. la configuración del §4, con la plantilla apuntando a la Landing de prueba y CORS solo con su origen;
  4. Resend con un buzón propio.

  El salto de `main` a `generation` en producción es otra decisión, con su copia verificada (ver `05` y `07` de esta carpeta).

## 5. Datos operativos frente a datos de investigación tras la retirada

| Dato tras la retirada | Se registra | ¿Investigación? |
|---|---|---|
| Ver el historial y el plan publicado | Lectura | No |
| Sesiones, ejercicios, omisiones y dolor del plan vigente | Sí (operativo: uso personal y seguridad) | **No**. Identificadas (`started_at >= withdrawn_at`); la semana que las contiene nunca es elegible |
| Planes nuevos, adaptaciones, intervenciones | **No** (bloqueados) | — |
| Medición de la semana de la retirada | Sí (el cierre la mide, sin cambios) | **No** en ningún agregado. En los registros, marcada (`FLAG`) o ausente (`EXCLUDE`) |
| Semanas posteriores | No (el ciclo no las mide) y, si existieran, nunca se exportan | **No** |

## 6. Decisiones sujetas a aprobación (no activadas)

| Id | Decisión | Opciones | Recomendación |
|---|---|---|---|
| D-B1 | Uso del plan vigente tras la retirada | Permitir (hoy) / bloquear el registro | Permitir como uso personal, fuera de la investigación |
| D-B2 | Semana de la retirada en los registros por semana (ya fuera de todos los agregados) | `FLAG` (hoy: marcada, para auditoría y sensibilidad) / `EXCLUDE` (ausente) / medir hasta `withdrawn_at` (cambia la medición; no recomendado) | **`EXCLUDE` en el análisis principal**, y `FLAG` solo para análisis de sensibilidad. Sin ceros ni prorrateo |
| D-B4 | Reportes retroactivos registrados tras la retirada con `started_at` anterior a ella (actividad durante la participación, registrada después) | Contarlos como la medición (hoy, por `started_at`) / tratarlos como posteriores por la hora de registro | Confirmar con el comité. Hoy cuentan como actividad previa, igual que en el cierre |
| D-B3 | Datos previos del retirado | Conservar con base explícita / excluir / elige el participante | Conservar solo si el consentimiento lo dice y el comité lo aprueba |
| D-UPC | Qué recibe la UPC | Registros seudonimizados con autorización / solo agregados | Solo agregados mientras no haya autorización expresa |
| D-IA | IA con datos reales (H-8) | Ver `11_PROPUESTAS_PRIVACIDAD.md` | Bloquear el uso con datos reales hasta tener garantías escritas de Replicate |
| D-3 | Copias | Ver `11_PROPUESTAS_PRIVACIDAD.md` | — |
