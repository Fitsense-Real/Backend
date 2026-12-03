# 11 · Propuestas de privacidad, consentimiento, copias (D-3), IA y A-10

**Estado: PROPUESTAS.** El texto legal lo aprueban el equipo del estudio, el comité de ética y el asesor legal, y se publica en la landing, que es otro repositorio. Los plazos de terceros **no se inventan**: los que aparecen salen de la documentación pública, consultada el 02/12/2026 y pendiente de verificar en la página original. Los que dependen del plan contratado figuran como `<confirmar en el panel>`.

## 1. H-4: la privacidad dice que la UPC recibe datos «que no identifican a ninguna persona»

**Problema:** la exportación de investigación son registros **individuales seudonimizados** (código P-xxx y serie semanal). En una cohorte pequeña la serie reidentifica, así que **no son anónimos**.

**Propuesta A** (si la UPC recibe registros individuales):

> La UPC evalúa los resultados de la investigación académica. Recibe datos del estudio **seudonimizados**: en lugar de tu nombre o tu correo figura un código de participante (por ejemplo, P-012). Estos datos siguen siendo datos personales, se usan solo para la investigación y su acceso está limitado a las personas autorizadas del equipo. La UPC no administra la aplicación ni su base de datos y no recibe tu nombre, tu correo ni tus notas de salud.

**Propuesta B** (si solo recibe agregados; es la recomendada mientras no haya autorización expresa):

> La UPC solo recibe estadísticas agregadas del estudio (por ejemplo, medias de adherencia por semana de grupos de al menos N personas), que no permiten identificar a nadie.

## 2. H-10: qué pasa con los datos al retirarse y al eliminar la cuenta

**Consentimiento, §5 (sustitución propuesta):**

> **Participación voluntaria, retiro y eliminación.** Tu participación es voluntaria.
>
> **Retirarte del estudio** (desde la aplicación) detiene tu participación: no recibirás nuevos planes y la actividad que registres después ya no se usará en la investigación. Retirarte no borra tu cuenta. Los datos que registraste mientras participabas **[opción a: se conservan para la investigación, seudonimizados, según este consentimiento] / [opción b: dejan de usarse en la investigación]**.
>
> **Eliminar tu cuenta** (desde la aplicación o desde https://koralabs.fit/eliminar-cuenta.html) borra tu cuenta y todos tus datos de Kora de forma irreversible. No conservamos registros individuales tuyos después de eliminar la cuenta. Puede quedar una copia durante un tiempo limitado en las copias de seguridad, sin usarse y hasta que se sustituyan (`<N días, ver §3>`), y en los registros de nuestros proveedores durante sus plazos (§4).

**Privacidad, §8 (sustitución propuesta):**

> **Conservación y eliminación de tus datos.** Conservamos tus datos mientras tu cuenta esté activa. Si te retiras del estudio, tu cuenta sigue activa y [opción a o b del consentimiento]. Puedes eliminar tu cuenta desde la aplicación o desde https://koralabs.fit/eliminar-cuenta.html: se eliminan tu cuenta y todos los datos asociados. Las copias de seguridad conservan los datos como mucho `<N días>`, sin usarse, hasta que se sustituyen. Los resultados ya publicados del estudio solo contienen estadísticas agregadas.

## 3. D-3: copias de seguridad

| Medida | Estado |
|---|---|
| D3-1. Ventana de historial de Neon corta y documentada | Pendiente: **confirmar en el panel** el plan y la ventana actual. Documentación pública: Free hasta 6 h, Launch hasta 7 días, Scale hasta 30 días, por defecto 1 día en pago, configurable por proyecto |
| D3-1b. Snapshots y ramas `_old_` | Pendiente: inventariar en el panel y fijar un plazo de borrado |
| D3-2. Evitar reintroducir cuentas eliminadas al restaurar | Pendiente de decisión. Opciones: (a) lista de supresión con un hash con sal (necesita migración y aprobación); (b) restaurar solo dentro de la ventana y reaplicar las eliminaciones posteriores al instante restaurado, a partir de `account_deletions` y de los logs `ELIMINACION_CUENTA_*`; (c) no restaurar nunca a un instante anterior a una eliminación sin revisión manual. **Recomendación:** (c) con una ventana corta, y (a) si la ventana debe ser larga |
| D3-3. Copias propias (`pg_dump`) | Pendiente: confirmar si existen; si existen, cifradas y con el mismo plazo |
| D3-4. Acceso nominal con MFA | Parcial (las exportaciones ya se auditan) |
| D3-5. Informar del plazo al participante | Texto en §2, con `<N días>` = el plazo confirmado |

**D-3 se cierra** cuando D3-1, D3-1b y D3-2 estén decididos y aplicados, y `<N días>` sustituido por el valor real.

## 4. Terceros

| Proveedor | Qué recibe | Plazo (documentación pública, por verificar) | Acción propuesta |
|---|---|---|---|
| Resend | Destinatario, asunto y cuerpo (código de recuperación; enlace de eliminación) | 30 días en Free, Pro y Scale (`<confirmar plan>`); sin API para borrar un envío; a petición de soporte | Aceptar 30 días e informarlo, o pedir el borrado a soporte |
| Replicate | Edad, sexo, talla, peso, objetivo y **notas de salud en texto libre** | Entradas y salidas: 1 h por defecto en predicciones por API; el registro de la predicción permanece. Reenvío a OpenAI y su retención: **no documentados**. DPA público: no encontrado | Ver §5 |
| Firebase | FID, título, cuerpo y datos de la notificación | El FID se conserva hasta que se llama a `deleteInstallation`; mensajes no entregados hasta su TTL (4 semanas por defecto) | Mobile: `FirebaseInstallations.delete()` al eliminar la cuenta. Push está apagado por omisión |
| Railway (logs) | Logs de la aplicación: sin correos, nombres, códigos ni tokens (probado) | `<confirmar en el panel>` | Documentar el plazo |

## 5. H-8: notas de salud en texto libre enviadas a la IA

- **Estado actual:** `FITSENSE_AI_ENABLED` vale **true por omisión**. Con un token configurado, `PlanInputSnapshot.User` envía `health_notes` y `goal_text` tal cual, además de edad, sexo, talla y peso.
- **Bloqueo propuesto (sin cambiar la IA ahora):** **no usar la IA con datos de participantes reales** (`FITSENSE_AI_ENABLED=false` en ese entorno, el valor que se usa en las pruebas) hasta tener por escrito de Replicate:
  1. la retención real en la cuenta;
  2. si el contenido se reenvía a OpenAI y con qué retención y uso;
  3. un DPA.

  El generador por reglas cubre la generación sin IA (es el respaldo actual).
- **Minimización propuesta, para cuando se reactive:**
  1. **No enviar `health_notes` ni `goal_text` en texto libre.** Las restricciones de seguridad ya viajan estructuradas (`allow_*`, exclusiones por dolor y lista de ejercicios elegibles filtrada): el texto libre no es necesario para la seguridad del plan.
  2. Edad en tramos de 5 años; talla y peso solo si un principio de prescripción los usa (hoy no hay ninguno que dependa del peso exacto: hay que revisarlo con el responsable del motor).
  3. Medir el impacto antes de activar: comparar planes con y sin texto libre sobre la cohorte sintética (`Estudio12SemanasIT`) y las pruebas de seguridad (O20/V65), sin llamadas pagadas (IA simulada).

  Es un cambio de código: no se implementa sin aprobación.

## 6. A-10 (D-1..D-7 del protocolo de datos)

| Punto | Estado tras esta PR |
|---|---|
| D-1 Retirada | **Técnicamente cerrado:** nada posterior a la retirada en los resultados; la semana de la retirada (incompleta) y cualquier semana con actividad posterior nunca son observaciones válidas. Quedan las decisiones D-B2 (registros por semana), D-B3 (datos previos) y D-B4, y el texto §2 |
| D-2 Eliminación y evidencias | **Técnicamente cerrado:** eliminación completa; registro mínimo sin datos; flujo web **probado de extremo a extremo con la página real de la Landing** (doc 10 §4.1). Quedan publicar la página, el entorno de pruebas con Resend real, D-3 y la prueba del consentimiento (D-C1) |
| D-3 Datos a Replicate | **Bloqueo propuesto** (§5) |
| D-4 `health_notes` | Minimización propuesta (§5). `input_snapshot` duplica datos de salud en cada plan: pendiente de decidir si se deja de copiar o se borra al cerrar el estudio |
| D-5 Cribado / D-6 Exclusión | Sin cambios (fuera de alcance) |
| D-7 Acceso seudonimizado | Exportación clasificada y auditada, con comprobación de vigencia. Queda corregir el texto (§1) y decidir D-UPC |
