# Oráculo integral O v1.5: SUST-SEG-1 en A6 y progresión bloqueada justificada en A7

**Estado:** construido y probado. Sin llamadas pagadas, sin fusionar y sin desplegar.
**Origen:** auditoría de los dos FALLO de B′ (`aceptacion_calidad_sesion_ia/07_AUDITORIA_O19_A7_O20_A6.md`, PR #122). Esa auditoría atribuyó los dos FALLO al oráculo y no al modelo:
- **O20 A6:** al criterio de A6 le falta un caso. No admitía la sustitución obligatoria SUST-SEG-1 que sí exigen A8 y A10.
- **O19 A7:** el oráculo exigía un paso de progresión que la política prohíbe.

| Elemento | Valor |
|---|---|
| Oráculo nuevo | `herramientas/oraculo_integral_O_v1_5.py`, SHA-256 `55d2986f5fedfbb4d145338f5dcde59c610ac8aca667aa893f79fb94dba29f38` |
| Pruebas nuevas | `herramientas/pruebas_oraculo_v1_5.py`, SHA-256 `a6ef5be140a1522d55e62202fc8771b1db842e1c62b4839fcf6f9bb8b3eb680c` |
| Oráculo v1.4 | **Congelado y sin cambios**: `herramientas/oraculo_integral_O_v1_4.py`, SHA-256 `607675b3…1be5f`, el mismo de `generacion_ia_real/SHA256SUMS_CONGELACION.txt` |
| Resultados oficiales de v1.4 | Se conservan tal cual, incluido el **148/150 de B′** (`aceptacion_calidad_sesion_ia/evidencia/reevaluacion_B/oraculo/R{1,2}_B_matriz.csv`). Este documento no los sustituye |
| Políticas del backend | Ningún cambio: límite del 5 %, progresión, reincorporación, dolor, V28 y `src/main` están intactos (esta PR solo añade archivos bajo `docs/`) |
| Coste | 0. Solo se leyeron tablas exportadas de corridas ya archivadas |

## 1. Qué cambia (y solo esto)

### D-OR-4 · A6 Mantenimiento: sustituciones justificadas por SUST-SEG-1

Una sesión que se conserva puede ser una sesión no señalada, una marcada CONSERVAR o una marcada CAUSA_NO_REGISTRADA. En v1.4, cualquier cambio en una de esas sesiones sin orden ni paso registrado era FALLO.

v1.5 admite **exclusivamente** una sustitución SUST-SEG-1, y solo cuando el oráculo comprueba **por su cuenta** cada una de estas condiciones (`justificar_sust_seg`):

| Verificación | Qué se exige | Fuente independiente |
|---|---|---|
| Registro | Entrada en el informe V32 (`conservation_report`) con regla `SUST-SEG-1`, motivo de dolor, sesión de origen, quitado y puesto coincidentes | `plan_adaptation_attempts` |
| **Bloqueo por dolor** | El ejercicio quitado tiene dolor registrado **en la ejecución** (`workout_session_exercises`). No basta con la tabla de exclusiones del backend. El ejercicio puesto no tiene dolor | `wse` |
| **Equivalencia autorizada** | Exige todo lo siguiente. El criterio es **más estricto que la política**, así que lo que la política admite y este criterio no sigue siendo FALLO:<br>• misma posición y mismo tipo de prescripción;<br>• misma clase de slot (estructural: mismo patrón; relleno: sigue siendo relleno);<br>• misma zona;<br>• dificultad no mayor (si es desconocida, falla);<br>• no es de alto impacto si el original no lo era, y su `impact_level` no es mayor (si es desconocido, falla);<br>• elegible: no bloqueado, con el equipamiento declarado y sin restricciones del perfil;<br>• aparece una sola vez y no se repite en un día contiguo | `exercises`, perfil, catálogo |
| Dosis | Mismas series, repeticiones, segundos y descanso; carga nula o no mayor | plan publicado |
| **Conservación del resto** | Ningún otro ejercicio cambia: ni la lista, ni el orden, ni la dosis | plan anterior y plan publicado |
| Coherencia inversa | Una SUST-SEG-1 registrada que **no** se observa en la sesión es FALLO | — |

Si falla cualquiera de estas verificaciones, el cambio sigue siendo FALLO y el motivo se añade al mensaje de v1.4: `(SUST-SEG-1 no justificada: …)`. SUST-CAT-1 y cualquier otro cambio siguen igual que en v1.4.

### D-OR-5 · A7 Progresión: progresión bloqueada justificada

Este cambio actúa solo en el bloque P. Cuando se cumplen las dos semanas y no hay paso ni bloqueo registrado, v1.4 anotaba «no hubo paso ni bloqueo registrado». Daba FALLO si en todo el horizonte no había ningún paso.

v1.5 comprueba si **existe algún paso permitido por las políticas vigentes**, leyendo sus parámetros de la configuración activa de la corrida (`calculation_configs.params.adjustment`). Para ello usa una cota independiente del rango de dosis (`progresion_factible`):

| Vía (en el orden del backend) | Cota del oráculo |
|---|---|
| Recuperación (`recovery_step_pct`, 10 %) | Se calcula contra **todas** las referencias de reducción del linaje, no solo contra la única referencia que usa el backend, lo que es más conservador. Cuenta la dimensión menor (+1 repetición, +1 tramo de duración o +1 serie) |
| Progresión ordinaria (`progression_increase_pct`, 5 %) | Todo paso necesita como mínimo +1 repetición o +1 serie: Δ = mín(series, repeticiones) en SETS_REPS. Cabe solo si Δ/V ≤ 5 % **y** V+Δ ≤ techo, con techo = ⌊1,10 × V_base⌋ |
| Reincorporación (regla 1(a)) | Retirado pendiente en el linaje, con al menos una PROGRESION posterior al acortamiento, y V + V_ret ≤ techo |

Ante la duda, la cota dice «cabe un paso». Ocurre cuando faltan parámetros, cuando el divisor no es 30 o cuando el linaje es desconocido. Así nunca convierte un incumplimiento en un bloqueo.

- **Si la cota demuestra que no cabe ningún paso**, el ciclo queda como **PROGRESIÓN BLOQUEADA JUSTIFICADA**, con su motivo. No es FALLO.
- **Si no lo demuestra**, todo sigue exactamente como en v1.4.

**La distinción entre «bloqueada» y «ejecutada»** se guarda en `det["a7_clase"]`, que se escribe en `detalle_v1_5.json`, en `clasificacion_v1_5.csv` y en `resumen.md`:

| Clase | Significado |
|---|---|
| `PROGRESION_EJECUTADA` | Hubo pasos ejecutados y ningún ciclo bloqueado |
| `PROGRESION_EJECUTADA_Y_BLOQUEO_JUSTIFICADO` | Hubo pasos y, además, ciclos donde la cota demuestra que no cabía ninguno |
| `PROGRESION_BLOQUEADA_JUSTIFICADA` | **Ningún paso ejecutado**. Todos los ciclos sin paso están justificados por la política |
| `BLOQUEO_REGISTRADO_POR_EL_BACKEND` | Se cumplieron las dos semanas y no hubo pasos, pero el backend registró por qué no publicó: candidatos rechazados por el validador en `pasos_bloqueados`. No aparece en ninguna de las 10 corridas |
| `PROGRESION_APAGADA[_CON_RECUPERACION]`, `SIN_PROGRESION_ESPERABLE`, `FALLO` | Igual que en v1.4 |

**Formato de salida.** `matriz_10_aspectos.csv`, `detalle.json`, `semanas.csv`, `adaptaciones.csv`, `pasos_progresion.csv` y `huella_normalizada.txt` conservan el formato de v1.4. Cuando no se aplica D-OR-4 ni D-OR-5, salen **idénticos byte a byte**. Lo nuevo va en archivos aparte: `detalle_v1_5.json` y `clasificacion_v1_5.csv`, más unas líneas añadidas a `resumen.md`.

## 2. Pruebas positivas y negativas (`pruebas_oraculo_v1_5.py`): todas PASAN

Las mutaciones se hacen sobre **copias** de las tablas de B′ R2, ejecución P. Cada prueba negativa reintroduce un incumplimiento real y debe dar FALLO.

| Prueba | Mutación | Esperado | Resultado |
|---|---|---|---|
| P6-0 | Ninguna (O20, sesión 83, 1182→107) | APROBADO + «SUST-SEG-1 justificada» | PASA |
| N6-1 | Se borra el registro SUST-SEG-1 | FALLO «no está registrada» | PASA |
| N6-2 | Registro como SUST-CAT-1 | FALLO «no está registrada» | PASA |
| N6-3 | Motivo no de dolor (`catalogo_inactivo`) | FALLO «que no es de dolor» | PASA |
| N6-4 | Sustituto más difícil (225, dificultad 3), propagado y registrado | FALLO «dificultad» (también falla el equipamiento) | PASA |
| N6-5 | Sustituto de otra zona (1313, waist→upper legs) | FALLO «otra zona» | PASA |
| N6-6 | Descanso del sustituto 90→60 | FALLO «dosis» | PASA |
| N6-7 | Otro ejercicio de la sesión cambia de descanso (+30 s) | FALLO «el resto no se conserva» | PASA |
| N6-8 | Sustitución adicional sin dolor (740→101) | FALLO «no tiene dolor registrado» | PASA |
| N6-9 | SUST-SEG-1 registrada en la sesión 82 que no se observa | FALLO «no se observa» | PASA |
| P7-0 | Ninguna (O19) | APROBADO + `PROGRESION_BLOQUEADA_JUSTIFICADA` | PASA |
| P7-1 | `progression_increase_pct` = 7,14 (el paso de 7,1 % sigue sin caber) | APROBADO bloqueada | PASA |
| N7-1 | `progression_increase_pct` = 7,15 (el paso ya cabe y no se dio) | FALLO en las sesiones [7, 9] | PASA |
| N7-2 | `recovery_step_pct` = 10,6 (la recuperación de 10,5 % ya cabe) | FALLO en [8] | PASA |
| N7-3 | `progression_increase_pct` = 10 | FALLO | PASA |
| N7-4 | Se borra el parámetro (no se puede demostrar el bloqueo) | FALLO (comportamiento de v1.4) | PASA |
| I-1 | B′ R2 completo | v1.5 = v1.4 salvo O19 A7 y O20 A6 | PASA |
| I-2 | B′ R1 completo | v1.5 = v1.4 | PASA |
| I-3 | O_S | Mismos veredictos y comprobaciones; solo cambian notas de D-OR-5 (O18 C21) | PASA |
| L-1 | Batería heredada v1.1–v1.4 ejecutada con v1.5 (R-2, 19 negativas, R-1, D1–D5) | 35 PASA. Solo se admite el NO PASA de «IDENTIDAD O_S» (byte a byte) y sus dos filas agregadas, sustituidos por I-3 | PASA |

Como línea base, la misma batería heredada pasa completa con v1.4 (`evidencia/pruebas/linea_base_pruebas_v1_4_con_v1_4.csv`).

**N7-1 a N7-4 son las pruebas clave.** Demuestran que D-OR-5 no es un salvoconducto. En cuanto la política permitiría un paso y no se dio, el FALLO vuelve.

**Hallazgo de I-3 (O_S, no forma parte de las 10 corridas).** En O18 C21 la nota de v1.4 pasa a «PROGRESIÓN BLOQUEADA JUSTIFICADA: 195 > techo 193». Los estados y las comprobaciones de O_S no cambian. Por eso la identidad **byte a byte** de O_S que exigía la batería heredada ya no se cumple. Se sustituye por la identidad **semántica** de I-3, que solo admite notas nuevas de D-OR-5.

## 3. Reevaluación sin coste de las 10 corridas

Primero se comprobó que **v1.4, ejecutado de nuevo, reproduce byte a byte la matriz oficial en las 10 corridas**. En R_O y R′_O, la oficial es la de v1.3, porque no se archivó ninguna v1.4. v1.4 coincide con ella.

| Corrida | v1.4 (oficial y reproducido) | v1.5 | ¿Cambia algún veredicto? |
|---|---|---|---|
| GRA R1 | 150/150 | 150/150 | No (solo notas: O19) |
| GRA R2 | 148/148 | 148/148 | No (solo notas: O18) |
| R_O | 140/140 | 140/140 | No (solo notas: O18, O19, O20) |
| R′_O | 141/141 | 141/141 | No (solo notas: O18, O19, O20) |
| Etapa 1 R1 A | 71/74 | 71/74 | No (solo notas: O20) |
| Etapa 1 R1 B | 75/76 | 75/76 | No (solo notas: O20) |
| Etapa 1 R2 A | 71/73 | 71/73 | No (solo notas: O20) |
| Etapa 1 R2 B | 72/76 | 72/76 | No (solo notas: O20) |
| B′ R1 | 74/74 | 74/74 | No (solo notas: O20) |
| **B′ R2** | **74/76** | **76/76** | **Sí: O19 A7 y O20 A6, FALLO → APROBADO** |
| **B′ total** | **148/150** (resultado oficial, se conserva) | **150/150** | — |

**No se presupuso el 150/150.** Es el resultado de aplicar los criterios a las dos excepciones, y las pruebas negativas muestran que esos criterios sí rechazan los incumplimientos. Los FALLO de la etapa 1 (3, 1, 2 y 4) **siguen siendo FALLO**: v1.5 no los toca.

### 3.1 Los dos cambios de veredicto (B′ R2)

**O20 · A6, FALLO → APROBADO.** En C1, sesión 83, se observa la sustitución 1182→107. v1.4 la registró como «cambio sin orden ni paso registrado». v1.5 comprueba:
- está registrada como SUST-SEG-1 de la sesión 83 en el V32, con motivo de dolor;
- 1182 tiene dolor registrado en la ejecución;
- 107 es de la misma zona (waist; músculo abs), con la misma clase de slot y el mismo tipo, dificultad 1→1, impacto no mayor y elegible;
- la dosis es idéntica y el resto de la sesión no cambia.

La sustitución era **obligatoria**: dejar 1182 habría sido un FALLO de A8 y A10 (ejercicio con dolor). Es el caso exacto que describía la auditoría 07.

**O19 · A7, FALLO → APROBADO, clase `PROGRESION_BLOQUEADA_JUSTIFICADA`.** En los 24 ciclos C3–C26 (sesiones 7 a 78, 72 sesiones-ciclo), las sesiones tienen V = 42 o 38 con ejercicios 3×6. Los motivos registrados:

| Sesiones-ciclo | Motivo |
|---|---|
| 24 | `PROGRESION de 1097 3x6: paso mínimo +3 de 42 = 7.1 % > 5 %` |
| 24 | `PROGRESION de 1138 3x6: paso mínimo +3 de 42 = 7.1 % > 5 %` |
| 24 | `RECUPERACION de 1054: +4 de 38 = 10.5 % > 10 %; PROGRESION de 1114 3x6: paso mínimo +3 de 38 = 7.9 % > 5 %` |

El backend descarta ese paso por política («no se fuerza»), así que exigirlo era un error del oráculo. O19 **no ejecutó ningún paso**, y la clase lo deja explícito: es una progresión **bloqueada**, no una progresión ejecutada.

### 3.2 Diferencias solo en notas (13 perfil-corrida, todas APROBADO → APROBADO)

En estos perfiles, v1.4 ya aprobaba A7, porque había pasos ejecutados en el horizonte. v1.5 explica además algunos ciclos sin paso que v1.4 dejaba anotados como «no hubo paso ni bloqueo»:

| Corrida | Perfil | Pasos ejecutados | Notas «sin paso» v1.4 → v1.5 | Sesiones-ciclo bloqueadas | Motivo |
|---|---|---|---|---|---|
| GRA R1 | O19 | 4 | 20 → 20 | 39 | Techo: +3 de 84 = 3,6 % cabe en el 5 %, pero 87 > techo 85 |
| GRA R2 | O18 | 15 | 9 → 0 | 26 | Techo: 162 > 160 |
| R_O | O18 | 18 | 6 → 5 | 6 | Techo: 195 > 193 |
| R_O | O19 | 4 | 20 → 20 | 39 | Techo: 87 > 85 |
| R_O | O20 | 5 | 1 → 0 | 2 | Techo: 81 > 79 (1) y > 5 % (1) |
| R′_O | O18 | 19 | 1 → 0 | 1 | Techo: 195 > 193 |
| R′_O | O19 | 4 | 20 → 20 | 39 | Techo: 87 > 85 |
| R′_O | O20 | 5 | 1 → 0 | 2 | Techo (1) y > 5 % (1) |
| Etapa 1 R1 A | O20 | 4 | 2 → 2 | 2 | +3 de 36 = 8,3 % > 5 % |
| Etapa 1 R1 B | O20 | 5 | 1 → 1 | 1 | +3 de 54 = 5,6 % > 5 % |
| Etapa 1 R2 A | O20 | 2 | 4 → 2 | 8 | 8,3 % > 5 % |
| Etapa 1 R2 B | O20 | 2 | 4 → 2 | 8 | 8,3 % > 5 % |
| B′ R1 | O20 | 4 | 2 → 2 | 2 | 8,3 % > 5 % |

Cada motivo es un límite vigente: el techo ⌊1,10 × V_base⌋ o el 5 %. Ninguno cambia un veredicto. La clase pasa a `PROGRESION_EJECUTADA_Y_BLOQUEO_JUSTIFICADO`.

En algunos perfiles la nota «sin paso» no baja, aunque haya sesiones-ciclo bloqueadas (por ejemplo GRA R1 O19, 20 → 20 con 39 bloqueadas). Ocurre porque la nota de v1.4 es **por ciclo** y solo desaparece si se justifican **todas** las sesiones sin paso de ese ciclo. Cuando queda una sin justificar, se mantiene la nota con esa sesión.

### 3.3 Lo que v1.5 todavía no explica (limitación conservadora)

Quedan notas «no hubo paso ni bloqueo» en v1.5:
- 20 ciclos de O19 en cada una de GRA R1, GRA R2, R_O, R′_O, Etapa 1 R1 B y Etapa 1 R2 A;
- 5 de O18 en R_O;
- 1 o 2 de O20 en las corridas de la etapa 1 y en B′ R1.

**Todas siguen APROBADO**, con la regla de v1.4 sin cambios: hubo pasos en el horizonte.

En esas sesiones, la cota sin rango dice que **sí cabría** un paso. Un ejemplo es GRA R1 O19, sesiones 115 y 118: ejercicios estructurales SETS_REPS **2×6** donde la dosis 4D exacta es 3×6×150. Con esa cota, +1 repetición entra en el 5 % y en el techo.

El backend no produjo ningún candidato. Lo más probable es que `ProgresionResolver.rango()` devuelva `null` para una dosis que no es la exacta y que `admite4D(…, HEREDADA)` no reconoce («si no se reconoce su dosis base»). Además, la recuperación no aplica, porque la reducción no viene de una intervención `REDUCEN_DOSIS`.

v1.5 **no replica el rango** a propósito: replicarlo sería copiar la lógica del backend que se evalúa. Por eso no clasifica esos ciclos como bloqueados.

La solución limpia es que el backend registre el motivo (`SIN_RANGO`, `RANGO_AGOTADO`, …): ver [`PROPUESTA_BACKEND_REGISTRO_PROGRESION_BLOQUEADA.md`](PROPUESTA_BACKEND_REGISTRO_PROGRESION_BLOQUEADA.md). Con ese registro, una versión posterior del oráculo podría **verificar** el motivo declarado en lugar de inferirlo.

## 4. Reproducción

```bash
cd docs/FitSense/evaluacion_integral_O/herramientas
python3 -I oraculo_integral_O_v1_5.py ../cohorte/O_PERFILES.csv <salida> <corrida_G> <corrida_P>
```

```bash
cd docs/FitSense/evaluacion_integral_O/herramientas
python3 -I pruebas_oraculo_v1_5.py ../cohorte/O_PERFILES.csv <salida> <Bp_R2_P> <Bp_R1_G> <Bp_R1_P> <R_O_G> <R_O_P> <S_O_G> <S_O_P> <Rp_O_G> <Rp_O_P>
```

Los guiones usados están en `evidencia/reproduccion/`:
- `verificacion_final.sh`: pruebas, reevaluación y comparación;
- `reevaluar_10.sh`: v1.4 y v1.5 sobre las 10 corridas;
- `comparar_v14_v15.py`: comparación con las matrices oficiales;
- `motivos_bloqueo.py`: clasificación de motivos.

Las rutas absolutas de esos guiones son las del entorno de trabajo donde se ejecutaron. Las corridas de entrada son las archivadas en el repositorio:
- `generacion_ia_real/evidencia/corridas`;
- `replicate_real/evidencia/corridas`;
- `repeticion_v1_1` (O_S);
- las tablas exportadas de la etapa 1 y de B′.

## 5. Evidencia

| Archivo | Contenido |
|---|---|
| `evidencia/comparacion/comparacion_por_corrida.csv` | Resumen por corrida: oficial, si v1.4 la reproduce, v1.4, v1.5 y clases A7 |
| `evidencia/comparacion/diferencias_v1_4_v1_5.csv` | Cada diferencia perfil × aspecto, de veredicto o solo de notas, con el fallo de v1.4 y la nota de v1.5 |
| `evidencia/comparacion/clasificacion_v1_5_casos.csv` | Clasificación v1.5 de los perfiles con diferencias |
| `evidencia/comparacion/bloqueos_justificados_por_perfil.csv` | Pasos, notas sin paso (v1.4 y v1.5), sesiones-ciclo bloqueadas y motivos |
| `evidencia/pruebas/` | `pruebas_oraculo_v1_5.csv`, salida de consola, salida de la batería heredada (L-1) y línea base con v1.4 |
| `evidencia/reevaluacion/<corrida>/v1_5/` | Salida completa de v1.5 (matriz, detalle, `detalle_v1_5.json`, `clasificacion_v1_5.csv`, resumen, huella…) |
| `evidencia/reevaluacion/<corrida>/v1_4/` | Matriz, resumen y huella de v1.4 ejecutado de nuevo, idénticos a los oficiales |
