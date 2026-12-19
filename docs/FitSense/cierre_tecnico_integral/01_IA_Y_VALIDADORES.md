# 01 — Estado de la IA y de los validadores (cierre técnico, 19/12/2026)

Sin evaluaciones pagadas nuevas: todo lo que aparece aquí procede de corridas ya archivadas o de pruebas locales sin red.

## 1. Modelo

| Elemento | Estado |
|---|---|
| Modelo anterior | `openai/gpt-5-mini` en Replicate. **Retirado** por el proveedor entre el 10 y el 11/12/2026: 403/404 al crear la predicción (`modelo_sustituto/01`) |
| Modelo sustituto seleccionado | **`openai/gpt-5.6-luna`** en Replicate, formato `direct`, `reasoning_effort=medium`, `verbosity=low`, 16 000 tokens. Versión observada en todas las corridas: `243bda86…` (`modelo_sustituto/09` §8) |
| Valor por defecto en el código | Pasa a luna en la PR del paso 3 (`ia/modelo-por-defecto-gpt56-luna`). Ver [00](00_INFORME_CONSOLIDADO.md) para su número y estado |
| Tarifa para estimar el coste | 1,00 / 6,00 USD por millón (entrada / salida), confirmada por el equipo (`modelo_sustituto/05`) |
| Versión del modelo | El endpoint `/models/openai/gpt-5.6-luna/predictions` usa siempre la **última** versión publicada. La sonda de disponibilidad (observabilidad) registra la versión (`latest_version.id`): muestra `version` y `versionCambiada` en el panel y escribe `MODELO_VERSION_CAMBIADA` en el log si cambia entre dos comprobaciones. Es un aviso informativo, no bloquea. Las corridas de evaluación comprobaron que la versión `243bda86…` no cambió durante cada corrida |

## 2. Oráculo integral O

| Versión | Estado | Resultado de B′ (luna + V28 ENFORCE) |
|---|---|---|
| v1.4 | **Congelado y conservado** con todos sus resultados históricos (`generacion_ia_real/SHA256SUMS_CONGELACION.txt`) | **148/150**, resultado oficial. Los dos FALLO, O19 A7 y O20 A6, se atribuyeron al oráculo y no al modelo (`aceptacion_calidad_sesion_ia/07`) |
| v1.5 | Evaluación actualizada (PR #123, fusionada). Dos cambios acotados: D-OR-4 (A6 admite solo una SUST-SEG-1 que el oráculo verifica por su cuenta) y D-OR-5 (A7 distingue la progresión **bloqueada justificadamente**) | **150/150**. Reevaluación sin coste de las 10 corridas: solo cambian O19 A7 y O20 A6 de B′ R2. Los FALLO de la etapa 1 siguen siendo FALLO |

### Progresión ejecutada frente a progresión bloqueada (bloque P de B′, clase `A7_clase` de v1.5)

| Corrida | Perfil | Clase | Pasos ejecutados | Ciclos bloqueados justificados |
|---|---|---|---|---|
| B′ R1 | O14 | `PROGRESION_APAGADA_CON_RECUPERACION` | 1 (recuperación) | 0 |
| B′ R1 | O19 | `PROGRESION_EJECUTADA` | 8 | 0 |
| B′ R1 | O20 | `PROGRESION_EJECUTADA_Y_BLOQUEO_JUSTIFICADO` | 4 | 2 |
| B′ R2 | O14 | `PROGRESION_APAGADA_CON_RECUPERACION` | 1 (recuperación) | 0 |
| B′ R2 | O19 | **`PROGRESION_BLOQUEADA_JUSTIFICADA`** | **0** | 24 |
| B′ R2 | O20 | `PROGRESION_EJECUTADA` | 6 | 0 |

**Lectura correcta del 150/150:** en B′ R2, O19 **no progresó**. Aprueba A7 porque la cota independiente del oráculo demuestra que ningún paso cabía en las políticas vigentes: +3 de 42 = 7,1 % > 5 % y, en la recuperación, 10,5 % > 10 %. Esto no es una progresión ejecutada y no debe presentarse como tal. Las pruebas negativas N7-1…N7-4 muestran que, en cuanto un paso cabe y no se da, v1.5 vuelve a dar FALLO.

El backend registra ahora ese caso por su cuenta (`progresion_sin_paso` en `conservation_report`, PR de V32): ver §4.

## 3. Validadores

| Validador | Estado por defecto | Staging (propuesto) | Producción |
|---|---|---|---|
| V1–V27 (`PlanDraftValidator`), V24 dosis, capacidades, cobertura | `ENFORCE` / `ENFORCE_AI_ONLY`, sin cambios | Igual | Igual |
| **V28** (calidad mínima por sesión, `CalidadDosis`: < 3 ejercicios de trabajo o < 6 series efectivas) | **`OFF`** (PR #122, fusionada) | **`OBSERVE`** por variable (`FITSENSE_AI_SESSION_QUALITY=OBSERVE`): registra `CALIDAD_SESION_IA` y no rechaza | `OFF` hasta que el equipo valide las cifras (`aceptacion_calidad_sesion_ia/`) y decida activar `ENFORCE` |
| Límite del 5 %, techo, reincorporación, dolor, políticas de seguridad | Sin cambios | Sin cambios | Sin cambios |

## 4. Progresión sin paso (V32)

Cuando no existe ningún paso de progresión permitido, el informe V32 (`plan_adaptation_attempts.conservation_report`, JSONB) incluye `progresion_sin_paso`: sesión de origen, motivo de la sesión, volumen, base, techo, límites aplicados y, por ejercicio, el motivo, la dosis, el paso mínimo y el porcentaje. También se escribe la línea `PROGRESION_SIN_PASO` en el log. **El comportamiento no cambia:** las 150 líneas de decisión de las 6 ITs de progresión son idénticas antes y después (SHA-256 `53748ff2…6f2b21`). Detalle en `progresion_sin_paso/IMPLEMENTACION_V32_PROGRESION_SIN_PASO.md`.

## 5. Lo que falta para activar la IA con participantes

1. **Brecha QINS:** con luna, ≈ 1 de cada 4 planes trae alguna sesión delgada. V28 la corrige técnicamente en `ENFORCE` (B′), pero activarlo en producción es una **decisión del equipo** y requiere validar profesionalmente las cifras.
2. **D6/D7:** reconsentimiento ([03](03_RECONSENTIMIENTO_D6.md)) y transferencia internacional (mismo intermediario y fabricante que gpt-5-mini: D7 sin cambios de fondo, pero sigue siendo una decisión académica y legal).
3. **Observabilidad desplegada** en staging y comprobada con las alertas reales.
