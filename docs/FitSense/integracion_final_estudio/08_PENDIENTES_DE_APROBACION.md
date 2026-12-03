# 08 · Pendientes, clasificados

Clasificación de la orden:
- **RESUELTO**: en una PR de esta orden o ya en `generation`;
- **PREPARADO SIN ACTIVAR**;
- **BLOQUEADO POR APROBACIÓN**;
- **BLOQUEADO POR INFRAESTRUCTURA**;
- **PENDIENTE**.

**Actualizado el 29/11/2026 (Backend-R3).** «RESUELTO (integrado)» quiere decir fusionado en `generation`: #96, #97, #98, #100, #101, #102, #103, #104, #105, #106, y en esta orden #107 (Backend-R2) y #108 (Backend-R1). «PREPARADO SIN ACTIVAR» quiere decir implementado pero apagado o sin configurar en ningún entorno real.

### Integración en `generation`

| PR | Contenido | Estado |
|---|---|---|
| [#101](https://github.com/Fitsense-Real/Backend/pull/101) | CORS: `Retry-After` legible desde el navegador | **Integrada** (`4e06a9c6`) |
| [#102](https://github.com/Fitsense-Real/Backend/pull/102) | Solo vale el código de recuperación más reciente | **Integrada** (`6f654039`) |
| [#103](https://github.com/Fitsense-Real/Backend/pull/103) | Errores públicos sin id interno | **Integrada** (`21cc5208`) |
| [#104](https://github.com/Fitsense-Real/Backend/pull/104) | Neon restaurado como base de datos por omisión | **Integrada** (`e397e74a`) |
| [#105](https://github.com/Fitsense-Real/Backend/pull/105) | Protección de migraciones: sin `FITSENSE_FLYWAY_MIGRATE=true` solo valida | **Integrada** (`a961b4a8`) |
| [#106](https://github.com/Fitsense-Real/Backend/pull/106) | Flyway por perfil: `local-dev` migra solo (base local), `prod` protegido | **Integrada** (`08dd99bf`) |
| [#107](https://github.com/Fitsense-Real/Backend/pull/107) | Backend-R2: prueba intermitente determinista | **Integrada** |
| [#108](https://github.com/Fitsense-Real/Backend/pull/108) | Backend-R1: recuperación con Resend (Reply-To, HTML, idempotencia, fallos) | **Integrada** |
| Mobile #37 | Términos y condiciones: casilla manual y lector sencillo | **Integrada** (commit `2eb0920` de MobileApp, comprobado en el clon) |
| Mobile #38 | — | **Integrada según el último informe del propietario**; no se pudo verificar desde la sesión del backend (sin acceso a la API de MobileApp) |
| #99 | C4, trazabilidad de recálculos (V67) | **Borrador, sin fusionar.** V67 no está en `generation` |

## A. Registro, documentos y consentimiento

| # | Pendiente | Clasificación | Qué falta | Quién |
|---|---|---|---|---|
| A-1 | Opción A: solo participantes reciben planes, por todas las rutas, también al publicar | **RESUELTO** (integrado: #96) | — | — |
| A-2 | Opción B desactivada y bloqueada en `prod` | **RESUELTO** (integrado: #96) | — | — |
| A-3 | Términos y condiciones, política de privacidad y consentimiento informado **aprobados** | **BLOQUEADO POR APROBACIÓN** | Texto final; aprobación del comité de ética para el consentimiento informado; referencia de aprobación; URL `https` estable con un contenido que no cambie sin cambiar de versión | Equipo del estudio y comité |
| A-4 | Protocolo del estudio aprobado | **BLOQUEADO POR APROBACIÓN** | Sin él no se inscribe a nadie | Comité |
| A-5 | Contrato de registro y errores con códigos, `requiredForSignup` y `PERFIL_INCOMPLETO` | **RESUELTO** (integrado: #96) | — | — |
| A-5b | Errores anteriores con el id interno de la propia cuenta («Perfil del usuario no encontrado: 5»…) | **RESUELTO** (integrado: [#103](https://github.com/Fitsense-Real/Backend/pull/103)) | — | — |
| A-5c | CORS: un navegador no puede leer `Retry-After` del 429 | **RESUELTO** (integrado: [#101](https://github.com/Fitsense-Real/Backend/pull/101)) | Mobile `2eb0920` aún muestra un mensaje fijo en el 429 de la recuperación (no lee `Retry-After`) | Mobile, opcional |
| A-6 | Registro definitivo (`enforce-on-signup=true`): participación obligatoria y solo consentimiento válido para planes | **PREPARADO SIN ACTIVAR** | A-3, A-7 y una fecha | Equipo y Mobile |
| A-7 | Compilación de Mobile que lea `/legal-documents`, envíe las tres versiones y trate los códigos | **BLOQUEADO POR APROBACIÓN** (depende de A-3) | Mobile `2eb0920` (#37) ya lo implementa y su contrato se comprobó contra el backend (58/58, `09`). Falta publicar los tres documentos aprobados; mientras no estén, Mobile mantiene el registro cerrado | Equipo del estudio |
| A-8 | Re-consentimiento si cambia la versión del consentimiento informado durante el estudio | **BLOQUEADO POR APROBACIÓN** | Decidir si las personas ya inscritas tienen que volver a aceptar. Hoy un consentimiento válido sigue valiendo con una versión posterior, y la participación solo se acepta al registrarse | Comité |
| A-9 | Verificación de correo, contra la enumeración en el registro | **PENDIENTE** (P1-10) | Necesita una migración | Backend |
| A-10 | D-1..D-7 del protocolo de datos: retirada, eliminación y evidencias, datos enviados a Replicate, `health_notes`, cribado de aptitud, criterios de exclusión, acceso seudonimizado | **PARCIAL:** D-1 y D-2 técnicamente cerrados (exportación sin semanas posteriores a la retirada, semana de la retirada marcada, eliminación web lista); el resto **BLOQUEADO POR APROBACIÓN** | Decisiones D-B1..D-B3, D-C1, D-UPC, D-IA y textos legales: `10_RETIRADA_PRIVACIDAD_ELIMINACION_WEB.md` §6 y `11_PROPUESTAS_PRIVACIDAD.md` | Comité y legal |

## B. Cierre semanal y medición

| # | Pendiente | Clasificación | Qué falta | Quién |
|---|---|---|---|---|
| B-1 | Detección y alerta de cierres de más de 24 h, también semana medida sin plan nuevo | **RESUELTO** (integrado: #98) | — | — |
| B-2 | Qué hacer con una semana `FUERA_DE_VENTANA`: no medida, medir tarde o publicar tarde | **BLOQUEADO POR APROBACIÓN** | Decisión metodológica (`04` §3). Mientras tanto: «no medida» y acta | Equipo del estudio |
| B-3 | Acción manual de cierre o publicación tardía | **PENDIENTE** | Solo si B-2 elige medir o publicar tarde | Backend |
| B-4 | Historial de recálculos (P1-09) | **BLOQUEADO POR APROBACIÓN** (#99, borrador; V67 **no** está en `generation`) | Validación metodológica (`06` §4 y §5) | Equipo del estudio |

## C. Correo

| # | Pendiente | Clasificación | Qué falta | Quién |
|---|---|---|---|---|
| C-1 | Flujo de recuperación y texto del correo | **RESUELTO** (integrado: #97) | — | — |
| C-1b | Solo vale el código de recuperación más reciente (hallazgo de Mobile) | **RESUELTO** (integrado: [#102](https://github.com/Fitsense-Real/Backend/pull/102)) | — | — |
| C-2 | Proveedor de correo | **DECIDIDO: Resend.** Dominio `koralabs.fit`, remitente `no-reply@koralabs.fit`, nombre «Kora». El propietario confirma dominio y remitente configurados en Resend | Las cabeceras SPF/DKIM/DMARC se comprueban en la prueba real (C-3) | Equipo |
| C-2b | Implementación en el backend | **IMPLEMENTACIÓN TERMINADA** (integrado: [#108](https://github.com/Fitsense-Real/Backend/pull/108)): Reply-To, HTML y texto, `Idempotency-Key`, reintentos acotados, estado de entrega en el log | — | — |
| C-2c | Configuración | **CONFIGURACIÓN PREPARADA**, sin cargar en ningún entorno: variables en `03` §9.2. La API key solo va en la variable privada del entorno de despliegue | Cargar las variables en el entorno donde se pruebe; la decisión de desplegar es del propietario | Propietario |
| C-3 | Prueba REAL con Resend y un buzón de prueba | **NO EJECUTADA.** El entorno del agente no tiene la API key y su red bloquea `api.resend.com`. Guion listo: `prueba_real_resend.sh` (`03` §9.4), ensayado contra un Resend simulado | Ejecutarla desde la computadora del propietario y anotar el bloque de resultado | Propietario |
| C-3b | Recepción en `support@koralabs.fit` (Reply-To) | **NO VERIFICADA.** Que el dominio esté verificado para enviar no garantiza que esa dirección reciba | Responder al correo de prueba y confirmar que llega a `support@`; si no hay buzón, dejar `FITSENSE_MAIL_REPLY_TO` vacía | Propietario |
| C-3c | Servicio habilitado para participantes | **NO HABILITADO.** Producción sigue con `FITSENSE_PASSWORD_RESET_DELIVERY=none` y Mobile sin `PASSWORD_RECOVERY_ENABLED` | C-3 y C-3b en el entorno correspondiente; después, la compilación de Mobile con `--dart-define=PASSWORD_RECOVERY_ENABLED=true` | Propietario y Mobile |
| C-4 | Cola de correo persistente (se pierde al reiniciar) | **PENDIENTE** (riesgo aceptado) | Migración, si se decide | Backend |

## D. Preproducción, copias y migraciones

| # | Pendiente | Clasificación | Qué falta | Quién |
|---|---|---|---|---|
| D-1 | Servicio y base de preproducción aislados | **BLOQUEADO POR INFRAESTRUCTURA** | Autorización de despliegue; crearlos (`05` §1) | Operación |
| D-2 | V66 en un entorno persistente | **V66 aplicada en Neon según confirmación del propietario** (29/11/2026); el agente no tiene acceso a Neon y no la verificó. Ensayada antes sobre una copia sintética (`05` §2) | En preproducción, cuando exista, tras una copia verificada | Operación |
| D-2b | Migraciones al arrancar | **RESUELTO** (integrado: #105 y #106): perfil por defecto y `prod` solo validan y no arrancan con pendientes; `local-dev` migra solo y nunca contra Neon | — | — |
| D-3 | Copias: cifrado, retención, acceso y eliminación | **BLOQUEADO POR APROBACIÓN** (P-14) | D3-1..D3-5 en `11_PROPUESTAS_PRIVACIDAD.md` §3: confirmar en el panel de Neon la ventana y los snapshots, decidir cómo evitar reintroducir cuentas eliminadas y fijar el plazo que se comunica | Propietario y legal |
| D-4 | `VALIDATE CONSTRAINT ck_pgo_lease` (P2-04) | **PENDIENTE** | Ejecutarlo en preproducción | Operación |
| D-5 | Proyecto de Firebase de pruebas y push en un dispositivo real (P1-13) | **BLOQUEADO POR INFRAESTRUCTURA** | Proyecto y credenciales de pruebas | Equipo |
| D-6 | Tope global de gasto de IA (P1-07) | **BLOQUEADO POR APROBACIÓN** | Presupuesto. Mientras tanto, IA apagada | Equipo |
| D-7 | Verificar el proxy de Railway y los rangos de confianza de Tomcat | **BLOQUEADO POR INFRAESTRUCTURA** | Acceso al panel | Operación |

## E2. Pruebas y CI

| # | Pendiente | Clasificación | Qué falta | Quién |
|---|---|---|---|---|
| F-1 | `RegeneracionPorColocacionRev2IT` intermitente cuando coincidía con `OverdueWorkoutScheduler` (minuto 30) | **RESUELTO** (integrado: [#107](https://github.com/Fitsense-Real/Backend/pull/107)): planificador aislado y prueba de regresión | — | — |
| F-2 | Otras 8 pruebas que usan `RelojPruebas.abrirVentanaDeEjecucion` sin aislar el planificador (`O12DolorBase`, `CatalogoV36IT`, `CicloCompletoHttpIT`, `EliminacionDeCuentaIT`, `ReparacionLinajeIT`, `ProgresionIT`, `SinSustitutoDolorBase`, `HerenciaD8IT`) | **PENDIENTE** (riesgo bajo, mismo patrón) | Revisar una por una si les afecta y aplicar el mismo aislamiento | Backend |

## E. Fuera de esta orden (sin cambios)

| # | Pendiente | Clasificación |
|---|---|---|
| E-1 | *Logout* y renovación de JWT (P1-03) | **PENDIENTE** |
| E-2 | Cambio de contraseña autenticado (P1-12) | **PENDIENTE** |
| E-3 | IA real reevaluada (después de H-1 y de C1) | **BLOQUEADO POR APROBACIÓN** (gasto) |
| E-4 | Pruebas físicas con personas y validación operativa del estudio | **BLOQUEADO POR APROBACIÓN** (A-4) |

**Observaciones del contrato, sin cambio en esta orden** (`09` §3.2):
- la generación síncrona no se excluye mientras una asíncrona espera `PENDING`; la app debe usar una sola ruta;
- una operación asíncrona anterior a la retirada se devuelve con 200 y termina en `FAILED NO_GENERABLE`.

Las dos existían antes y ninguna publica un plan indebido.

**El estudio no está listo.** Faltan, como mínimo, A-3, A-4, A-6/A-7, C-3 (prueba real de Resend), C-3b y D-1, además de las pruebas físicas y operativas. Que el backend tenga la opción A y el contrato preparados es condición necesaria, no suficiente.
