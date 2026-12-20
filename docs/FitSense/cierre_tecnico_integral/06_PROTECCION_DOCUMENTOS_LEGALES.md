# 06 — Protección de los documentos legales de producción

**Alcance:** comprobaciones de **formato y procedencia** al arrancar. **No son una aprobación legal.** La aprobación de cada documento la da el responsable del estudio. El backend solo exige que esté declarada (`approval-reference`) y que el documento publicado sea la copia fija versionada de Landing.

## 1. Entorno real ≠ perfil de Spring

Staging (Render) también usa `SPRING_PROFILES_ACTIVE=prod`, así que el perfil no indica si hay participantes reales. La nueva propiedad `fitsense.deployment.environment` (variable de entorno `FITSENSE_DEPLOYMENT_ENVIRONMENT`), leída por `EntornoDeDespliegue`, sí lo indica:

| Perfil | Variable | Entorno efectivo |
|---|---|---|
| `prod` | sin declarar o vacía (**Railway**: no hay que tocar nada) | `PRODUCTION` |
| `prod` | `STAGING` (**Render**, en `render.yaml`) | `STAGING` |
| `prod` | `DEVELOPMENT` | **no arranca**: el perfil de publicación nunca relaja reglas |
| otro (pruebas, `local-dev`) | sin declarar | `DEVELOPMENT` |
| cualquiera | valor desconocido | **no arranca** |

Al arrancar se registra `ENTORNO_DESPLIEGUE entorno=… perfil_prod=…`.

Que el valor por defecto sea `PRODUCTION` es a propósito: si alguien olvida la variable, se aplican las reglas estrictas, no las laxas. Copiar por error `STAGING` en Railway desactivaría las reglas de URL. Por eso la variable **no debe existir en Railway**: es una comprobación del propietario (§5).

## 2. Reglas

| Regla | DEVELOPMENT | STAGING | PRODUCTION |
|---|---|---|---|
| Publicado: título, `approval-reference`, `effective-from`, URL `https` (existentes) | sí | sí | sí |
| Versión `T-n` (condiciones), `P-n` (privacidad), `C-n` (consentimiento); n de 1 a 999999, sin ceros a la izquierda. Todos los estados | no | **sí** (o la de pruebas de la fila siguiente) | **sí** |
| Versión de pruebas `T-STG-x`, `P-STG-x`, `CI-STG-x` (x: letras, cifras, punto o guion; empieza por letra o cifra), la que ya publica el staging de Render | se admite (sin formato) | **se admite** | **no arranca** (mensaje: «es una versión de pruebas del staging y no vale en producción»), también en borrador |
| Publicado: URL exacta `https://koralabs.fit/terminos-T-n.html`, `/privacidad-P-n.html` o `/consentimiento-C-n.html`, con la **misma versión** del documento. Sin `www`, puerto, credenciales, consulta ni fragmento | no | no (cualquier `https`) | **sí** |
| Publicado: `approval-reference` sin la plantilla (`<…>`) ni marcas de pruebas (`staging`, `.invalid`, `placeholder`, `sintético`/`synthetic`, `xxx`, `tbd`, y `test`/`demo` como palabras sueltas) | no | no | **sí** |
| Dos publicados del mismo tipo con la misma `effective-from` | **no arranca** | **no arranca** | **no arranca** |
| Ningún documento publicado | arranca | arranca | arranca |

**Consecuencias:**

- **Documentos de staging en producción:** sus URL no son la copia fija de `koralabs.fit` (p. ej. `*.pruebas.invalid`, `onrender.com` o las páginas vivas `koralabs.fit/terminos.html`). Las versiones `PRUEBA-…` no tienen el formato, y las `*-STG-*` solo valen en STAGING. La plantilla de la referencia de aprobación de Landing se detecta. En los tres casos **la aplicación no arranca**, con un mensaje que dice qué falta.
- **Sin documentos:** `GET /api/v1/legal-documents` devuelve la lista vacía y Mobile mantiene el registro cerrado (A-7 de `integracion_final_estudio/08`). No cambia `enforce-on-signup`: con `true` y sin documentos sigue sin arrancar, como antes.
- **La lista de marcas es corta a propósito.** Una referencia legítima como «prueba piloto», «atestado» o «todos los miembros» no se bloquea. La protección principal es la URL y la versión.

## 3. Compatibilidad

- **Landing (`tools/versiones-legales.js --backend`):** genera exactamente lo que se exige: versiones `T-n`/`P-n`/`C-n`, URL `https://koralabs.fit/<nombre>-<versión>.html` y la referencia real que escribe el responsable. Su herramienta ya rechaza fechas empatadas. El backend también, por si la configuración se escribe a mano.
- **Mobile (PR #57 y #48):** sin cambios de contrato. `/legal-documents`, `/users/me/consents` y los códigos 422 no cambian. Mobile sigue usando la versión que recibe tal cual.
- **Pruebas existentes:** `DEVELOPMENT` conserva las versiones libres (`PRUEBA-T1`, `CI-1`). `validar()` sin argumentos aplica esas reglas.
- **Staging:** necesita `FITSENSE_DEPLOYMENT_ENVIRONMENT=STAGING` antes de recibir este código. Va en `render.yaml` de `develop` (PR #128) y no tiene efecto en el código que hay ahora en `develop`.

## 4. Pruebas

| Suite | Pruebas | Qué cubre |
|---|---|---|
| `DocumentosLegalesEntornoTest` | 75 | Positivas: configuración de Landing en los tres entornos, varias versiones, espacios recortados, referencias legítimas. Negativas: 12 versiones mal formadas, prefijo por tipo, 16 URL rechazadas (subdominio, dominio parecido, credenciales, `http`, puerto, página viva, otra versión, otro documento, `/en/`, consulta, fragmento, mayúsculas, `onrender.com`, `.invalid`), 11 referencias de plantilla o de pruebas, fechas empatadas. Versiones de prueba del staging: la configuración actual de Render pasa en STAGING y no en PRODUCTION; `T-STG-x` en borrador tampoco; prefijo por tipo (`CI-STG`, no `C-STG`); 12 formas mal escritas; mezcla `T-n`/`T-STG-x`; fechas y versiones repetidas y https siguen exigidos |
| `EntornoDeDespliegueTest` | 4 | Resolución por perfil y variable; `DEVELOPMENT` con `prod` y valores desconocidos no arrancan |
| `DocumentosLegalesProduccionIT` | 9 | Aplicación real con perfil `prod` y PostgreSQL desechable: arranque sin documentos, configuración de Landing publicada (sin la referencia de aprobación), documentos de staging en PRODUCTION no arrancan, con STAGING declarado sí, versión sin formato en STAGING no arranca, fecha empatada no arranca, `DEVELOPMENT`+`prod` no arranca. La configuración actual del staging de Render: arranca con `STAGING` y no arranca sin entorno declarado (PRODUCTION) |
| Regresión dirigida | 72 unitarias + 35 IT, 0 fallos | `DocumentosLegalesTest`, `ReconsentimientoReglaTest`, `GuardasDeSeguridadEnProduccionTest`, `FlywayPorPerfilIT`, `DespliegueHttpsIT`, `ConsentimientoExigidoIT`, `ReconsentimientoD6IT` |

## 5. Antes de promover a producción (propietario)

1. En Railway: comprobar que **no existe** `FITSENSE_DEPLOYMENT_ENVIRONMENT` (o que vale `PRODUCTION`).
2. En Railway: si hay variables `FITSENSE_LEGALDOCUMENTS_ITEMS_*`, deben ser **exactamente** las que genera la herramienta de Landing para versiones aprobadas. Con otra forma, la nueva versión **no arrancará**: es lo que se busca, pero hay que saberlo antes de desplegar. Sin documentos, arranca.
3. Publicar en Landing las copias fijas (`terminos-T-n.html`…) **antes** de declarar los documentos en el backend. El backend no comprueba que la página exista: no hace llamadas de red al arrancar.
