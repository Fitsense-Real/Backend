# 00 — Informe consolidado del cierre técnico integral del Backend de Kora (19/12/2026)

> **Continuación (20/12/2026):** versiones de prueba de staging, registro controlado, cuentas sintéticas y cierre en [09](09_REGISTRO_CONTROLADO_Y_CIERRE.md).
> **Validación integral con datos sintéticos (22/12/2026):** promoción a `main` y Railway, Luna, V28, adaptación semanal, recuperación, push y eliminación en [10](10_VALIDACION_INTEGRAL_SINTETICA.md).
>
> **Continuación (19/12/2026):** integración en `develop`, Render y protección de documentos legales en [08](08_INFORME_CONSOLIDADO_STAGING_Y_LEGALES.md). El procedimiento de Render de [07](07_RENDER_BLUEPRINT_Y_DESPLIEGUE_CONTROLADO.md) sustituye a los §4 y §5 de [02](02_STAGING_RENDER_Y_PR118.md).

**Alcance:** cierre de la evaluación de la IA, integración de las PR pendientes, observabilidad, registro de la progresión bloqueada, preparación del reconsentimiento D6 y preparación de staging.

**Condiciones respetadas:**
- datos sintéticos (`@pruebas.invalid`);
- **0 llamadas de pago**;
- sin cambios en las políticas de seguridad, el límite del 5 %, los techos ni la reincorporación;
- sin fusiones a `main` ni a `develop`;
- sin tocar Railway ni ninguna base de datos de producción o staging;
- sin despliegues.

**Documentos:**

- [01](01_IA_Y_VALIDADORES.md): IA y validadores
- [02](02_STAGING_RENDER_Y_PR118.md): staging y #118
- [03](03_RECONSENTIMIENTO_D6.md): D6
- [04](04_VERIFICACION_LOCAL.md): verificación local
- [05](05_DESPLIEGUE_Y_REVERSION.md): despliegue y reversión
- `evidencia/ensayo_staging/`

## 1. PR fusionadas en `generation` (merge commits, en este orden)

| PR | Contenido | SHA del merge | CI de la PR (sobre la base vigente) |
|---|---|---|---|
| #119 | Minimización M1+M3: la IA ya no recibe `goal_text` ni `health_notes` (PR-1.8) | `eadf5588` | verde |
| #120 | Auditoría y evaluación del modelo sustituto (solo `docs/`) | `a1298a77` | verde |
| #123 | Oráculo integral O v1.5 (solo `docs/`); v1.4 y sus resultados se conservan | `bd3c2d13` | verde |
| #122 | V28: calidad mínima por sesión, `OFF` por defecto | `028141cc` | verde (re-ejecutada tras actualizar con `generation`) |
| #126 | D6: preparación técnica del reconsentimiento, apagado por defecto | `f645d936` | verde |
| #127 | gpt-5.6-luna como modelo por defecto (paso 3 de la migración) | `93a60f8b` | verde (re-ejecutada) |
| #125 | V32: registro de la progresión sin paso permitido | `98e24d7d` | verde (re-ejecutada) |
| #124 | Observabilidad: origen de los planes, modelo y disponibilidad del proveedor. Implementa e incluye #121, que GitHub marca como fusionada | `64635583` | verde (re-ejecutada sobre 98e24d7d) |
| (esta PR) | Documentación del cierre (`docs/FitSense/cierre_tecnico_integral/`) | ver §1.1 | — |

Las PR #119–#123 no tienen archivos en común. Las únicas interacciones reales fueron:

- `application.properties`, entre V28 (#122) y la observabilidad: conflicto textual resuelto conservando los dos bloques.
- La cabecera fijada de la exportación, entre D6 y `RetiradaEInvestigacionIT`: corregida en #126.

### 1.1 Estado final

- **`generation` con todo el código del cierre: `64635583`.** Esta PR de documentación se fusiona encima; no toca código.
- CI de *push* de `generation`: verde en 028141cc y en 98e24d7d. El *push* de 64635583 y el de esta PR lo comprueba la CI de GitHub.
- `develop` = `36a34d2f` y `main` = `27800dce`, **sin cambios**.

## 2. PR pendientes (no fusionadas)

| PR | Base | Motivo |
|---|---|---|
| #118 | `develop` | Lista y en verde. Fusionarla requiere que el propietario verifique antes la configuración efectiva de Render ([02](02_STAGING_RENDER_Y_PR118.md) §4) |
| **#128**, promoción `release/develop-cierre-tecnico` (fa4dfb45) | `develop` | Preparada y marcada «NO FUSIONAR hasta verificar Render». Va después de #118 y despliega staging al fusionarse ([05](05_DESPLIEGUE_Y_REVERSION.md) A.1) |
| #99 | `generation` | Borrador: pendiente de validación metodológica (C4) |
| #17, #28, #29, #30, #32, #33, #39 | ramas experimentales | Marcadas «NO FUSIONAR» o experimentales. Fuera de alcance |

## 3. Resultados de las pruebas

| Ejecución | Resultado |
|---|---|
| Regresión completa local de #119 + #120 + #122 + #123 (árbol = `generation` 028141cc) | Unitarias 1748/0 fallos (1 omitida). Integración 1019/0 fallos (72 omitidas, opt-in). **BUILD SUCCESS** |
| Regresión completa local de 028141cc + #124 + #125 + #126 | Unitarias 1790/0. Integración 1031 con 1 fallo (la cabecera de la exportación), corregido. Con la corrección, las 5 ITs de exportación y consentimiento dan 20/20 |
| Luna (dirigidas) | 21/21 |
| V32: equivalencia | 150 líneas de decisión idénticas en 6 ITs. Bloque P de K20 idéntico (DETERMINISTA: 6625 filas; SIMULADA: 5532), salvo el registro nuevo (111 y 44 entradas) |
| Ensayo de staging con el jar real, el perfil `prod` y PostgreSQL vacío | IA encendida con el modelo retirado simulado: 16/16, respaldo correcto y alertas emitidas. IA apagada: 16/16, sin peticiones externas ([04](04_VERIFICACION_LOCAL.md)) |
| CI de GitHub (`verify -Pintegration`) | Verde en cada PR sobre su base vigente y en el *push* a `generation` 028141cc. El último, en la respuesta de cierre |

## 4. Estado de la IA y de los validadores

Detalle en [01](01_IA_Y_VALIDADORES.md).

- **Modelo:** `gpt-5.6-luna`, por defecto en el código. gpt-5-mini está retirado.
- **Oráculo:** v1.4 se conserva (B′ = 148/150, oficial). v1.5 da **150/150**.
  - En B′ R2, O19 es una **progresión bloqueada justificada** (0 pasos: ningún paso cabía en el 5 % ni en el 10 % de recuperación). No es una progresión ejecutada.
  - O20 en R2 y O19/O20 en R1 sí ejecutaron pasos.
- **V28:** `OFF` por defecto, `OBSERVE` propuesto para staging y `ENFORCE` pendiente de decisión del equipo (brecha QINS).
- **V1–V27, dosis, capacidades y cobertura:** sin cambios.
- **Observabilidad:** origen IA / reglas / conservación por modelo en el panel, sonda diaria gratuita, rechazos definitivos y alertas de respaldo sostenido y de ausencia de planes de IA en 7 días.
- **Progresión sin paso:** registrada en `conservation_report.progresion_sin_paso` y en el log, sin cambiar los planes.
- **D6:** implementado y apagado. Las decisiones académicas están separadas en [03](03_RECONSENTIMIENTO_D6.md).

## 5. Estado de staging

- **Render `kora-backend-staging`:** `/actuator/health` 200 `UP` (19/12/2026, tras el arranque en frío). Despliega `develop`, que **todavía no** contiene nada de este cierre.
- **No verificable desde aquí:** el *Dockerfile Path*, el Blueprint y las variables efectivas (sin clave de Render ni acceso al panel).
- **Preparado:**
  - #118;
  - la rama de promoción;
  - las variables de luna y V28 (IA apagada hasta que se autorice gasto);
  - el procedimiento de despliegue y reversión ([05](05_DESPLIEGUE_Y_REVERSION.md)).
- **Esquema:** sin migraciones nuevas (V66), así que Neon staging no cambia.

## 6. Bloqueos reales para producción

1. **Configuración efectiva de Render sin verificar** ([02](02_STAGING_RENDER_Y_PR118.md) §4). Bloquea #118 y, con ella, la promoción a `develop`. A su vez bloquea la validación en staging y Firebase App Distribution contra el código nuevo.
2. **Staging sin desplegar ni observar** con el código de este cierre. La promoción a producción debe ir **después** de comprobarlo en staging.
3. **IA con participantes reales:** requiere la decisión del equipo sobre V28 `ENFORCE` (brecha QINS), D7 (transferencia internacional) y un presupuesto de Replicate. Mientras tanto, **producción con `FITSENSE_AI_ENABLED=false`**: todo por el motor de reglas, el comportamiento evaluado.
4. **D6 sin activar:** necesita una versión nueva aprobada y las decisiones D6-a, b, c y d. No bloquea un lanzamiento con la versión de consentimiento actual.
5. **Respaldo de PostgreSQL de Railway** antes de cualquier promoción a `main` (`cierre_preproduccion/06`). Es una operación del propietario.

## 7. Acciones del propietario

1. En el panel de Render, comprobar el *Dockerfile Path* y el Blueprint de `kora-backend-staging`. Después, fusionar #118 (o cambiar la ruta y fusionar), siguiendo [02](02_STAGING_RENDER_Y_PR118.md) §4.
2. Fusionar la PR de promoción **#128** a `develop` y comprobar staging según [05](05_DESPLIEGUE_Y_REVERSION.md) A.1. Variables: luna, `FITSENSE_AI_SESSION_QUALITY=OBSERVE`, sonda al arrancar e **IA apagada**.
3. Decidir si se autoriza un gasto acotado en staging (1–2 planes con luna) para ver `generation_source=AI` de punta a punta.
4. Validar con Mobile, mediante Firebase App Distribution, contra staging y con cuentas sintéticas.
5. El equipo del estudio debe decidir sobre V28 `ENFORCE`, D6 (a, b, c, d, e, g) y D7.
6. Cuando se ordene la promoción a producción: respaldo de Railway, PR `develop` → `main` y `FITSENSE_AI_ENABLED=false` ([05](05_DESPLIEGUE_Y_REVERSION.md) B).
