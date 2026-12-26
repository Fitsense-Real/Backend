# Validación conjunta de V28 y V29 en ENFORCE · 25/12/2026

Orden: validar V28 (sesión insuficiente) y V29 (dosis semanal objetivo cuando es factible) juntos en ENFORCE. Primero sin coste y después con una prueba real reducida, con un máximo adicional de USD 2.

**Sin cambios** en el prompt (PR-1.8 P-1.3), en los criterios del oráculo (v1.5) ni en Railway.

## 1. Dónde se validó cada cosa

| Capa | Dónde | Por qué |
|---|---|---|
| Código promovido | `develop` 849c110b (PR #142). `src/main` es idéntico a generation a8e1fed6 | Es el código que despliega staging |
| Despliegue y flujos sin IA | **Staging real** (Render, `kora-backend-staging`), desplegado el 25/12 a las 08:26Z. Sin coste | Comprueba que la promoción arranca y no rompe nada |
| V28 + V29 en ENFORCE, sin coste | **Replay local** del mismo código, con `FITSENSE_AI_SESSION_QUALITY=ENFORCE` y `FITSENSE_AI_WEEKLY_DOSE=ENFORCE`, que son los mismos valores que `render.yaml` | En staging la IA está apagada (`FITSENSE_AI_ENABLED=false`) y no hay `REPLICATE_API_TOKEN`: allí V28 y V29 no llegan a ejecutarse |
| V28 + V29 en ENFORCE con Luna real | **Servidor híbrido local**: replay de lo grabado, y solo los reintentos V28/V29 de la semana 1 van a gpt-5.6-luna real (`CODIGOS_REENVIO=V28:,V29:`) | Mismo motivo. Además, este proceso no puede leer los registros de Render ni cambiar su panel |

Para repetir la prueba real **dentro de Render** hace falta que el propietario haga estos cambios en el panel:

1. Añadir `REPLICATE_API_TOKEN` como secreto.
2. Poner `FITSENSE_AI_ENABLED=true` durante la prueba y devolverlo a `false` al terminar.
3. Sincronizar el Blueprint, para que se apliquen `FITSENSE_AI_SESSION_QUALITY=ENFORCE` y `FITSENSE_AI_WEEKLY_DOSE=ENFORCE` de `render.yaml`. Auto Sync estaba apagado ([07](../../cierre_tecnico_integral/07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md)).

Una generación cuesta como máximo unos USD 0,6 de cota: 3 predicciones.

## 2. Sin coste: replay con V28 y V29 en ENFORCE (peor caso, la IA nunca corrige)

20 generaciones de la semana 1 (R1/R2 × B_G/B_P). Sin red y sin coste.

| Medida | OFF (grabado) | V28 + V29 ENFORCE, peor caso |
|---|---|---|
| `DOSIS_OBJETIVO` | 2/20 | 12/20 |
| Sesiones INSUFICIENTE publicadas | 8 | **0** |
| Origen IA / motor de reglas | 20 / 0 | 7 / 13 |
| Oráculo v1.5: FALLO | 5 | **0** |
| Oráculo v1.5: REQUIERE REVISIÓN | 10 | 14 |
| V4 (≤ 100 % de los minutos pedidos) | Sí | Sí, máximo 91,8 % |

Con una IA que no corrige, todo rechazo termina en el motor de reglas. Ninguna sesión insuficiente ni ningún déficit factible llega a publicarse, y las 4 celdas terminaron con `BUILD SUCCESS`.

Las semanas 2–4 incluyen peticiones no grabadas (503 → motor de reglas), un artefacto del replay.

## 3. Real reducida: V28 + V29 ENFORCE con Luna real

**Selección.** Las 4 generaciones en las que el primer intento grabado viola **a la vez** V28 (sesiones de 2 ejercicios) y V29 (déficit factible): R2 O05, R2 O07, R2 O13 y R2 O20. En O20 se suma V15.

**Coste.**

- Topes: 8 predicciones y USD 1,75, inferiores al máximo autorizado de USD 2.
- Prueba en seco previa con un upstream falso: 8 llamadas como máximo y una cota de USD 1,39.
- Ejecución: 08:24:55Z–08:27:57Z.

| Medida | Valor |
|---|---|
| Predicciones reales | **4**, todas `succeeded` |
| Cota de gasto | **USD 0,69**. El importe exacto está en el panel de Replicate, porque el modelo no informa de los tokens |
| Espera añadida por generación | 17,0 / 20,7 / 25,8 / 26,4 s (mediana 23,3 s) |

**Resultado por generación.**

| Generación | OFF (grabado) | V28 + V29 ENFORCE con Luna real |
|---|---|---|
| R2 O05 | IA, 1 sesión INSUFICIENTE, `DOSIS_LIMITADA` (5 grupos bajo objetivo) | IA al 2.º intento, **0 INSUFICIENTE**, `DOSIS_LIMITADA` solo por grupos no factibles (piernas corregidas) |
| R2 O07 | IA, 2 INSUFICIENTE, `DOSIS_LIMITADA` | IA al 2.º intento, **0 INSUFICIENTE, `DOSIS_OBJETIVO`** |
| R2 O13 | IA, 2 INSUFICIENTE, `DOSIS_LIMITADA` | IA al 2.º intento, **0 INSUFICIENTE, `DOSIS_OBJETIVO`** |
| R2 O20 | IA, 2 INSUFICIENTE, `DOSIS_LIMITADA` | IA al 2.º intento (V15 + V28 + V29 corregidos a la vez), **0 INSUFICIENTE, `DOSIS_OBJETIVO`** |

- Luna corrige **los dos rechazos en un solo reintento en 4 de 4**. Ninguna generación termina en el motor de reglas.
- V4 se cumple en todas: máximo 54,9 % de los minutos.
- **R2 O20** es el caso que, con V29 solo, dejaba una sesión QINS (`01_RESULTADOS.md` §3). Con V28 en ENFORCE queda corregido.

## 4. Staging real (Render, develop 849c110b), sin coste

Validación funcional con cuentas sintéticas `@pruebas.invalid`, con el mismo guion que la del 22/12 más una comprobación de la recuperación (`resultados_conjunta/staging/staging_v29.sh`): **49 comprobaciones, 47 correctas, 2 marcadas FALLO**. Las dos son **errores del guion, no del Backend**:

1. **Código de recuperación con espacios y saltos de línea.** La respuesta es el mismo 400 genérico («El código de recuperación no es válido o ha caducado.») que con un código falso. El guion comparaba los cuerpos byte a byte y estos solo difieren en `timestamp`.
2. **Eliminación con una contraseña incorrecta.** Devuelve 403 `REAUTENTICACION_FALLIDA` y la cuenta no se elimina. El guion esperaba 400, pero el contrato es 403 desde cd07435e, y staging respondió igual el 22/12, en la validación T1.

**Guion corregido (26/12/2026), sin cambiar la aplicación.** Ahora compara estado, mensaje y detalles sin `timestamp`. También espera 403 y comprueba `REAUTENTICACION_FALLIDA`. Repetido en staging (develop 849c110b, cuentas sintéticas, sin coste): **50 comprobaciones, 0 fallos**. Son 50 porque se añade la comprobación del detalle.

Comprobado en staging:

- salud UP;
- documentos `*-STG-*`, aceptación obligatoria y registro abierto en STAGING;
- consentimientos y D6 inactivo;
- plan del motor de reglas (la IA sigue apagada);
- sesión, saltos, exclusiones por dolor y adaptaciones;
- persistencia en Neon y 403 en administración;
- push-devices;
- recuperación con la misma respuesta exista o no la cuenta;
- eliminación y bloqueo posterior.

Sin correo ni push reales (`FITSENSE_MAIL_TRANSPORT=none`, `FITSENSE_PASSWORD_RESET_DELIVERY=none`).

El código de recuperación nuevo (#139: 43 caracteres alfanuméricos sin `-` ni `_` y espacios ignorados) no se puede recibir en staging porque la entrega está apagada. Lo cubren las pruebas unitarias y de integración de #139, que forman parte de la CI de generation.

## 5. Presupuesto

| Concepto | Cota |
|---|---|
| Validación 22/12 | ≤ USD 1,1 |
| Evaluación pareada V29 (24–25/12) | ≤ USD 3,44 |
| Esta prueba real reducida | ≤ USD 0,69 (de los USD 2 adicionales) |
| **Total sobre la autorización de USD 10** | **≤ USD 5,23**, quedan **≥ USD 4,77** |

## 6. Conclusión

V28 y V29 funcionan juntos en ENFORCE:

- **Sin coste:** 0 sesiones insuficientes, 0 déficits factibles publicados y 0 FALLO del oráculo, también con la IA que no corrige.
- **Con Luna real:** la IA corrige los dos rechazos en un reintento (4/4) y sigue publicando ella el plan.

El código promovido funciona en staging. Por omisión siguen en OFF en `application.properties`. Para producción hay que fijar los dos explícitamente en Railway, `FITSENSE_AI_SESSION_QUALITY=ENFORCE` y `FITSENSE_AI_WEEKLY_DOSE=ENFORCE`, solo con una orden expresa y después de desplegar.

## 7. Despliegue en producción (26/12/2026)

Con la autorización del 26/12, la PR #144 se fusionó en `main` como ec1cac02 (CI en verde, sha fijado). Railway desplegó ese commit entre las 02:21:50Z y las 02:23:03Z, con el estado `success`.

**Configuración de Railway conservada.** La promoción no incluye archivos de Railway ni Dockerfile en la raíz. Mantiene un único `application.properties` con el perfil `prod`, y solo añade `fitsense.ai.acceptance.weekly-dose` (OFF por omisión). No se tocó ninguna variable de Railway, así que V28 y V29 siguen en OFF en producción.

Verificación pública con una cuenta sintética inexistente, sin correo ni coste, antes y después:

| Comprobación | Antes (a6422505) | Después (ec1cac02) |
|---|---|---|
| `GET /actuator/health` | 200 `UP` | 200 `UP` |
| `GET /api/v1/legal-documents` | `registrationOpen=false`, `enforcedOnSignup=true` | Igual |
| `POST /auth/register` | 422 `REGISTRO_NO_DISPONIBLE`, `REGISTRO_DESHABILITADO` | Igual: **el registro sigue cerrado** |
| `POST /auth/login`, cuenta inexistente (consulta a PostgreSQL) | 401 | 401: **la conexión con PostgreSQL responde** |
| `POST /auth/password-reset/confirm`, código falso | — | 400 genérico |
| Rutas protegidas (plan, administración, Swagger) sin token | 401 | 401 |
| `http://` | — | 301 a HTTPS |
