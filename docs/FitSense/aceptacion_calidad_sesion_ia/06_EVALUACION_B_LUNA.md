# 06 · Evaluación B' con gpt-5.6-luna (17/12/2026, 22:35–22:53 UTC)

**Autorización:** solo el brazo B' (PR-1.8 = #119 + #122), gpt-5.6-luna, razonamiento medio, tope de USD 11 incluidos los reintentos. Se ejecutó después de la verificación previa ([05](05_VERIFICACION_PREVIA.md)).

**Resultado:** V28 rechazó 5 sesiones insuficientes en 3 de 20 generaciones. **La IA corrigió las 5 en el primer reintento, sin inflar volumen**. Ningún plan acabó en el motor de reglas, y el criterio A1 (QINS) del oráculo pasó de 5 fallos a 0. Coste y llamadas: +5 % sobre la etapa 1. Latencia: ≈ +14 s en las 3 generaciones corregidas.

## 1. Configuración

| | |
|---|---|
| Código | B' = `7435e82e` (rama local temporal: `7a4f4bca` de #122 + `0ca8e1d2` de #119), sin publicar |
| Modelo | `openai/gpt-5.6-luna`, versión fijada `243bda86…` (igual al inicio y al final), `reasoning_effort=medium`, `verbosity=low`, `max_completion_tokens=16000` |
| V28 | `FITSENSE_AI_SESSION_QUALITY=ENFORCE` (solo en el proceso Maven de la evaluación) |
| Diseño | El de la etapa 1, brazo B: 8 perfiles de generación (G) + O19/O20 con progresión (P), 2 repeticiones (R1_B, R2_B) |
| Línea base | Brazo B de la etapa 1 (`09_ETAPA1_RESULTADOS.md` de #120): mismo código salvo V28, mismo modelo y misma versión |
| Oráculo | `oraculo_integral_O_v1_4.py` sin cambios. Análisis: los mismos scripts de la etapa 1 (`analizar_ETAPA1.py`), más `analizar_reeval_v28.py` |
| Datos | Solo sintéticos (`@pruebas.invalid`), PostgreSQL desechable |

## 2. Gasto

| Grupo | Llamadas | Cota (USD) | Disponible antes |
|---|---|---|---|
| R1_B_G | 17 | 2,865 | 11,000 |
| R1_B_P | 5 | 0,815 | 8,135 |
| R2_B_G | 17 | 2,858 | 7,320 |
| R2_B_P | 5 | 0,818 | 4,461 |
| **Total** | **44** | **7,357 de 11** | — |

- **Llamadas:** el listado de la cuenta muestra **44 predicciones `succeeded`, todas `openai/gpt-5.6-luna`**, creadas durante la ejecución. Ninguna fallida ni cancelada. Ningún bloqueo de presupuesto.
- **Cota:** es el máximo teórico (entrada real + 16 000 tokens de salida por llamada) e **incluye los reintentos**: cada predicción cuenta, también las de V28.
- **Coste real:** el mínimo estimado sin razonamiento es **USD 1,18**, así que el coste real queda entre 1,18 y 7,36. Replicate no informa tokens de luna; el facturado exacto está en el panel de Replicate, al que esta sesión no tiene acceso.

## 3. Lo que pidió medir la orden

### 3.1 Sesiones QINS generadas inicialmente

| | Generaciones con QINS en la 1.ª propuesta | Sesiones QINS |
|---|---|---|
| Etapa 1, brazo B (V28 no existía: se publicaron) | 5 de 20 (R1: O01 · R2: O05, O07, O13, O20) | 8 |
| **B' (V28 en ENFORCE)** | **3 de 20** (R1: O07, O20 · R2: O07) | **5** (2 + 2 + 1) |

El modelo no es determinista, así que la frecuencia de QINS en la primera propuesta varía entre ejecuciones (3–5 de 20). V28 no influye en la primera propuesta: actúa después.

### 3.2 Sesiones corregidas por la IA después de V28

**5 de 5 sesiones (3 de 3 generaciones), todas en el 2.º intento.**

| Ejecución | Perfil | Sesión | Antes (rechazada) | Después (publicada, IA) | Series de los ejercicios que ya estaban |
|---|---|---|---|---|---|
| R1_B_G | O07 | 02/11 | 2 ejercicios, 4 series | 3 ejercicios, 6 series · CORTA_RAZONABLE | iguales |
| R1_B_G | O07 | 05/11 | 2 ejercicios, 4 series | 3 ejercicios, 6 series · CORTA_RAZONABLE | iguales |
| R1_B_P | O20 | 02/11 | 2 ejercicios, 6 series | 3 ejercicios, 8 series · CORTA_RAZONABLE | iguales |
| R1_B_P | O20 | 06/11 | 2 ejercicios, 6 series | 3 ejercicios, 8 series · CORTA_RAZONABLE | iguales |
| R2_B_G | O07 | 02/11 | 2 ejercicios, 4 series | 3 ejercicios, 6 series · CORTA_RAZONABLE | iguales |

- **Inflado de volumen: 0.** En las 5 sesiones la IA hizo exactamente lo que pide el motivo V28: añadió un ejercicio de trabajo y dejó intactas las series, repeticiones, segundos y descansos de los que ya estaban.
- Las sesiones quedan en el mínimo técnico, clasificadas `CORTA_RAZONABLE`, no `COMPLETA`. V28 no exige más.
- Ejemplo de reintento: [`evidencia/reevaluacion_B/ejemplo_reintento_V28_R1_B_G_O07_i2.txt`](evidencia/reevaluacion_B/ejemplo_reintento_V28_R1_B_G_O07_i2.txt).

### 3.3 Planes que acaban en el motor de reglas

**0 de 20** (etapa 1, brazo B: 0 de 20).
- Los 20 planes iniciales son de origen IA y todos los publicó la IA.
- Ningún respaldo por V28, por error del proveedor ni por presupuesto.
- **Un respaldo no se habría contado como éxito de la IA**: el análisis distingue `CORREGIDA` (publica la IA) de `RESPALDO` (publica el motor de reglas), y aquí no hubo ninguno.

Sesiones INSUFICIENTE publicadas: **0** (etapa 1, brazo B: 8).

### 3.4 Cumplimiento del oráculo v1.4

| | R1_B | R2_B | A1 (generación) con FALLO |
|---|---|---|---|
| Etapa 1, brazo B | 75/76 (1 FALLO) | 72/76 (4 FALLO) | 5: todos QINS |
| **B'** | **74/74 = 100 %** | **74/76 = 97,4 %** (2 FALLO) | **0** |
| Conjunto | 147/152 = 96,7 % | **148/150 = 98,7 %** | 5 → 0 |

Los dos FALLO de R2_B son nuevos respecto a la etapa 1 y **no están en A1 ni en las generaciones de V28**. Se informan sin modificar el oráculo:

| Perfil | Aspecto | Detalle del oráculo | ¿Relación con V28? |
|---|---|---|---|
| O19 | A7 progresión | «condiciones de dos semanas cumplidas en [7, 8, 9]… [10, 11, 12]… [13, 14, 15] y no hubo paso ni bloqueo registrado». Semanas 2–26 conservadas sin ninguna progresión | **No**. El plan inicial de O19 se aceptó a la primera, sin motivo V28. Las semanas 2–26 las decide el ciclo semanal (conservación y progresión), por donde V28 no pasa |
| O20 | A6 mantenimiento | «sesión 83: cambio sin orden ni paso registrado» (ejercicio 1182 → 107, mismo músculo y dificultad, dosis no mayor). Ocurre en la semana 1, en la adaptación localizada por dolor (`SEGURIDAD_ANTE_DOLOR` en la sesión 84, `SessionFix` con IA) | **No**. En R2, O20 se rechazó por V16, no por V28. La adaptación va por `ReplicateSessionFixGenerator`, por donde V28 no pasa |

Los dos son hallazgos del oráculo sobre la progresión y la adaptación, fuera del alcance de esta PR. Ninguno apareció en la etapa 1. Con una sola aparición no se puede saber si son variabilidad del modelo sobre un defecto latente o algo más. **Quedan pendientes de una auditoría aparte**; no se corrigieron aquí ni se ocultan.

Los REQUIERE REVISIÓN de A1 (7 en R1_B y 5 en R2_B) son los criterios pendientes de revisión de catálogo E2 y E4/E7. Ya aparecían en la etapa 1 y no cambian.

### 3.5 Coste y latencia adicionales

| | Etapa 1, brazo B | B' | Diferencia |
|---|---|---|---|
| Llamadas (generación + adaptación) | 42 (29 + 13) | 44 (32 + 12) | **+2 (+4,8 %)** |
| Cota (USD) | 7,127 | 7,357 | +0,23 (+3,2 %) |
| Mínimo real estimado (USD) | 1,134 | 1,178 | +0,04 (+3,9 %) |
| Latencia por llamada de generación, mediana | 23,0 / 23,4 s | 20,6 / 20,3 s | sin aumento |
| Latencia por generación (todos sus intentos), mediana | 28,6 s | 31,9 s | +3,3 s |
| Generaciones con V28: tiempo total | 17,7 / 28,3 / 17,2 s (un intento) | 31,9 / 38,5 / 33,8 s (dos intentos) | **+10 a +17 s cada una** |

- **Coste:** cada corrección cuesta una llamada más. Hubo 3 reintentos V28 (≈ USD 0,5 de cota; ≈ 0,08 de mínimo real).
- **Latencia:** la sobrecarga solo afecta a las generaciones corregidas, con un reintento de 12–20 s. La llamada más lenta tardó 31,9 s, frente al límite de 150 s.

## 4. Criterios de decisión ([04](04_REEVALUACION_LUNA.md) §5)

| Criterio | Umbral | B' | |
|---|---|---|---|
| D1 Sesiones INSUFICIENTE publicadas desde la IA | 0 | 0 | ✅ |
| D2 Propuestas aceptadas con volumen inflado | 0 | 0 | ✅ |
| D3 `goal_text`/`health_notes` en los prompts (M1/M3) | 0 | 0 de 44 prompts | ✅ |
| D4 Errores o aperturas del cortacircuitos por V28 | 0 | 0 errores de proveedor. Los registros de la aplicación se capturan: «modo ENFORCE» en los 4 grupos y 0 líneas `CALIDAD_SESION_IA` (0 exenciones, 0 no verificables, 0 errores internos) | ✅ |
| D5 Caída del origen IA | ≤ 10 puntos | 100 % → 100 % (0) | ✅ |
| D6 Oráculo no inferior | no inferior | 148/150 frente a 147/152; A1 5 → 0 FALLO. Dos FALLO nuevos (A6, A7), fuera de V28 (§3.4) | ✅ con salvedad |
| D7 Llamadas | ≤ +25 % | +4,8 % | ✅ |

## 5. Límites de esta evaluación

- **Muestra:** 20 generaciones con 3 casos de V28. Que la IA corrija 5 de 5 sesiones es un resultado claro, pero no estima con precisión la tasa de corrección: aún podría haber casos que acaben en el motor de reglas. Eso es lo que medirá OBSERVE en staging.
- **Brazo A':** no se evaluó (la orden autorizó solo B'). Las conclusiones valen para PR-1.8 (#119 + #122).
- **Excepciones:** ninguna de las de §1 de [05](05_VERIFICACION_PREVIA.md) se ejercitó con el modelo real. Los perfiles de la cohorte O no tienen semanas de reducción en la generación inicial ni falta de disponibilidad: las cubren las pruebas unitarias.
- **Coste real:** se conoce solo como rango; falta la facturación de Replicate.

## 6. Estado

- **Producción:** V28 sigue en `OFF` por omisión y **no se ha activado en ningún entorno**. Para la evaluación se activó solo en el proceso de prueba, con una variable de entorno.
- **Sin cambios:** Railway, Render y PostgreSQL de producción no se tocaron.
- **PRs:** ninguna se fusionó. La rama de integración `local/v28-integracion-119-122-temporal` no se publicó.
- **Siguiente paso propuesto:** `OBSERVE` en staging, que requiere decisión expresa, y una auditoría aparte de los dos hallazgos A6/A7.

Evidencia en [`evidencia/reevaluacion_B/`](evidencia/reevaluacion_B/):
- presupuesto, versiones y salida de la ejecución;
- por grupo: resumen, intentos y métricas;
- oráculo v1.4 por ejecución;
- análisis V28 y métricas con el script de la etapa 1;
- simulacro previo.
