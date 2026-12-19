# 02 — Staging (Render, rama `develop`) y PR #118

## 1. Situación de partida

| Rama / entorno | Contenido | Despliegue |
|---|---|---|
| `generation` | Desarrollo completo: código, pruebas, documentación y evidencias | Ninguno |
| `develop` | **Solo el código de despliegue** (`src/main`, `pom.xml`, wrapper, CI de empaquetado, `Dockerfile`, `render.yaml`), sin `src/test` ni `docs/` (PR #114) | **Render**, servicio `kora-backend-staging`, Neon rama «staging». `autoDeployTrigger: checksPass` en `render.yaml` |
| `main` | Producción. Sin `Dockerfile` en la raíz | **Railway** con su builder nativo, que arranca con `-Dserver.port=$PORT` |

Comprobado desde esta sesión el 19/12/2026:

- `GET https://kora-backend-staging.onrender.com/actuator/health` responde **200 `UP`** tras el arranque en frío del plan gratuito (las dos primeras peticiones superaron los 60 s).
- Los endpoints autenticados responden 401, como se espera.
- **No se puede verificar la configuración efectiva del servicio en Render**: si está vinculado al Blueprint (`render.yaml`) o se creó a mano, qué *Dockerfile Path* usa y qué variables tiene. La clave de la API de Render no está disponible (se declinó) y esta sesión no tiene acceso al panel.

## 2. Revisión de la PR #118 (`infra/dockerfile-render-ruta-propia` → `develop`)

| Cambio | Valoración |
|---|---|
| `Dockerfile` → `deploy/render/Dockerfile` (mismo contenido y comentarios ampliados) | Correcto. Si `develop` se promueve a `main` con un `Dockerfile` en la raíz, Railway lo usaría en lugar de su builder nativo. Esa imagen escucha en `SERVER_PORT` (8080 por omisión), no en `$PORT`, y producción dejaría de responder |
| `.dockerignore` de la raíz → `deploy/render/Dockerfile.dockerignore` | Correcto con BuildKit: el archivo `<Dockerfile>.dockerignore` junto al Dockerfile sustituye al de la raíz. Excluye `deploy`, lo que no impide construir: con BuildKit, el Dockerfile no se lee del contexto. Si Render no usara BuildKit, la imagen se construiría igual, solo que con un contexto mayor (incluiría `.git` y `target`) |
| `render.yaml`: `dockerfilePath: ./deploy/render/Dockerfile` | Solo tiene efecto si el servicio está **gestionado por el Blueprint**. Si se creó a mano, el panel conserva `./Dockerfile` y **el siguiente build de Render fallará** porque ya no existe |
| CI: guarda que falla si aparece en la raíz un `Dockerfile`, `.dockerignore`, `railway.json/toml`, `nixpacks.toml`, `railpack.json` o `Procfile`, y si `render.yaml` apunta a otra ruta; build con `-f deploy/render/Dockerfile` | Correcto y barato. Protege la promoción a `main` |

**Compatibilidad:**

- **Railway (producción):** mejora la seguridad de la futura promoción a `main`. No toca Railway ni `main`.
- **Render:**
  - Con Blueprint, se sincroniza solo.
  - Sin Blueprint, hay que cambiar el *Dockerfile Path* en el panel **antes** de fusionar.
  - Si no se cambia, el build falla y Render mantiene en marcha el último despliegue correcto. Es una caída de despliegue, no de servicio, pero `develop` quedaría sin desplegar hasta corregirlo.

**Estado:**

- CI en verde, sin conflictos con `develop` (`mergeable_state=clean`).
- **No se fusiona en este cierre:** la orden exige verificar antes la configuración efectiva de Render y esa verificación no es posible desde aquí. Es una **acción del propietario** (§4).

## 3. Integración segura en `develop` (preparada, sin fusionar)

Orden propuesto, de una PR a la vez y cada una con su CI:

1. **#118** (infraestructura), tras la verificación del §4.
2. **Promoción del código de `generation` a `develop`.** Rama `release/develop-cierre-tecnico`, **PR #128** a `develop`, preparada y sin fusionar:
   - Copia de `src/main` y `pom.xml` desde `generation`, sin `application-local-dev.properties`, que `develop` excluye a propósito.
   - `develop` sigue sin `src/test` ni `docs/`.
   - **Sin migraciones nuevas:** la última sigue siendo V66, así que Neon staging no cambia de esquema.
   - Al fusionarla, Render despliega solo (`checksPass`). Por eso va después de #118 y de la decisión del propietario sobre las variables (§5).

## 4. Lo que debe comprobar el propietario en el panel de Render (antes de fusionar #118)

1. Servicio `kora-backend-staging` → **Settings → Build & Deploy → Dockerfile Path**.
2. ¿El servicio aparece bajo un **Blueprint** (Blueprints → el del repositorio Backend)?
   - **Sí:** fusionar #118. Render aplica `dockerfilePath` del `render.yaml` en la sincronización.
   - **No:** cambiar *Dockerfile Path* a `./deploy/render/Dockerfile` y, en el mismo momento, fusionar #118. Entre los dos pasos, un build de un commit anterior fallaría por la ruta. No pasa nada si no hay commits nuevos en `develop` en ese intervalo.
3. Revisar el log del primer build: debe construir con `deploy/render/Dockerfile` y el health check debe quedar en `UP`.

## 5. Configuración propuesta para staging (luna + V28)

Variables del servicio de Render. **Solo** las nuevas o las que cambian; el resto sigue como está en `render.yaml`:

| Variable | Valor | Motivo |
|---|---|---|
| `FITSENSE_AI_BASE_URL` | `https://api.replicate.com/v1/models/openai/gpt-5.6-luna/predictions` | Explícita aunque ya sea el valor por defecto (paso 4 de `modelo_sustituto/07`) |
| `FITSENSE_AI_MODEL` | `gpt-5.6-luna` | Etiqueta de respaldo, coherente con la URL |
| `FITSENSE_AI_SESSION_QUALITY` | `OBSERVE` | V28 registra `CALIDAD_SESION_IA` sin rechazar. **No `ENFORCE`** hasta su validación |
| `FITSENSE_AI_AVAILABILITY_PROBE_ON_STARTUP` | `true` | La sonda gratuita comprueba el modelo al arrancar, además de la diaria |
| `FITSENSE_AI_ENABLED` | **`false` (sin cambios)** mientras no se autorice gasto | Con `true` y un token, **cada plan de un usuario sintético es una llamada de pago**. Activarla requiere una autorización expresa con presupuesto (paso 4.2 de `07`: 1–2 planes) |
| `REPLICATE_API_TOKEN` | Solo si se activa la IA, como secreto del panel (`sync: false`). Nunca en el repositorio | — |

Con `FITSENSE_AI_ENABLED=false`, las variables de luna y V28 quedan preparadas pero inactivas. El backend funciona entero con el motor de reglas, que es el comportamiento probado.

Si el servicio usa el Blueprint, la PR de promoción puede llevar estas variables en `render.yaml` (sin el token y con la IA apagada). Si no lo usa, se ponen a mano en el panel.

## 6. Verificación local realizada (sin Render, sin Neon y sin Replicate)

Ver [04](04_VERIFICACION_LOCAL.md): regresión completa más un ensayo de staging con el jar real, el perfil `prod` y PostgreSQL 16 vacío.
