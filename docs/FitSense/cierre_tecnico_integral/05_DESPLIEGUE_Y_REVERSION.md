# 05 — Procedimiento de despliegue y reversión

**Nada de esto se ha ejecutado.** Es el procedimiento para que el propietario lo siga. No se ha desplegado en Render ni en Railway, y no se ha fusionado nada a `develop` ni a `main`.

## A. Staging (Render, `develop`)

### A.0 Condiciones previas (todas obligatorias)

1. La CI de `generation` está en verde en el SHA que se promueve.
2. El propietario ha comprobado el *Dockerfile Path* y el Blueprint en el panel de Render ([02](02_STAGING_RENDER_Y_PR118.md) §4).
3. Hay un respaldo de Neon staging, o se acepta perderla: es una base de pruebas con datos sintéticos.
4. **No hay migraciones nuevas** (la última es V66), así que `FITSENSE_FLYWAY_MIGRATE` sigue vacía o en `false`.

### A.1 Despliegue

1. Fusionar **#118** en `develop`. Esperar a la CI de `develop` y al build de Render: el log debe mostrar `deploy/render/Dockerfile` y el health check `UP`.
2. Ajustar las variables del servicio ([02](02_STAGING_RENDER_Y_PR118.md) §5):
   - `FITSENSE_AI_BASE_URL`, `FITSENSE_AI_MODEL`, `FITSENSE_AI_SESSION_QUALITY=OBSERVE` y `FITSENSE_AI_AVAILABILITY_PROBE_ON_STARTUP=true`;
   - **`FITSENSE_AI_ENABLED=false`** salvo autorización de gasto.
3. Fusionar la PR de promoción **#128** (`release/develop-cierre-tecnico`) en `develop`. Render despliega solo cuando la CI pasa (`checksPass`).
4. Comprobaciones tras el despliegue (usuarios `@pruebas.invalid`):
   - `GET /actuator/health` → `UP`. El primer arranque del plan gratuito tarda más de 60 s.
   - En el log de arranque: Flyway **sin** migraciones pendientes (`Schema "public" is up to date`) y, si la IA está activa, la línea de la sonda.
   - Registro, perfil y `POST /api/v1/users/me/plan/generate` → 201. Con la IA apagada: `generation_source=RULE_ENGINE`.
   - `GET /api/v1/admin/operations` (cuenta ADMIN de pruebas) → el campo `ia` aparece y los demás campos siguen igual.
5. **Solo si se autoriza el gasto** (paso 4 de `modelo_sustituto/07`):
   - `REPLICATE_API_TOKEN` como secreto y `FITSENSE_AI_ENABLED=true`;
   - 1–2 planes sintéticos y comprobar `generation_source=AI` y `model_name=gpt-5.6-luna`;
   - observar el coste 48 h en el panel de Replicate.

### A.2 Reversión de staging

| Problema | Acción | Tiempo |
|---|---|---|
| La IA falla o sale cara | `FITSENSE_AI_ENABLED=false`: todo pasa al motor de reglas, sin despliegue | Minutos (reinicio del servicio) |
| V28 da problemas | `FITSENSE_AI_SESSION_QUALITY=OFF` | Minutos |
| La sonda genera ruido | `FITSENSE_AI_AVAILABILITY_PROBE_ENABLED=false` | Minutos |
| El código nuevo falla | Render → *Deploys* → **Rollback** al despliegue anterior. O revertir la PR de promoción en `develop` (`git revert -m 1 <merge>`) | Minutos |
| El build falla tras #118 | Render mantiene el despliegue anterior. Corregir el *Dockerfile Path* (`./deploy/render/Dockerfile`) o revertir #118 | Minutos |
| Datos | No hay migraciones, así que no hay nada que revertir en el esquema. Los planes guardados conservan su `model_name` | — |

## B. Producción (Railway, `main`): fuera de este cierre

Requiere una **orden expresa** y las condiciones de [00](00_INFORME_CONSOLIDADO.md) §6. Procedimiento previsto:

1. Respaldo de PostgreSQL de Railway (`cierre_preproduccion/06`).
2. PR `develop` → `main`.
   - La CI de #118 garantiza que no llegue un `Dockerfile` a la raíz.
   - Railway sigue con su builder nativo y con `$PORT`.
3. Variables de Railway:
   - `FITSENSE_AI_ENABLED=false` mientras no se resuelvan D6, D7 y la brecha QINS;
   - V28 en `OFF`;
   - sin variables de D6 (D6 queda apagado).
4. Comprobación: `https://api.koralabs.fit/actuator/health`, inicio de sesión de una cuenta de pruebas y Flyway sin migraciones pendientes.
5. **Reversión:** *Rollback* del despliegue en Railway, o `git revert` del merge en `main`. Sin migraciones nuevas, el esquema no cambia.

## C. Firebase App Distribution (validación de Kora)

El backend está listo para que Mobile apunte a staging en cuanto se complete A.1. La app de prueba debe:

- usar la URL de staging;
- usar solo cuentas `@pruebas.invalid`;
- recordar que con `FITSENSE_AI_ENABLED=false` todos los planes salen del motor de reglas, el comportamiento evaluado y seguro.
