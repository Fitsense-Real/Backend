# Evaluación pareada reducida de V29 con gpt-5.6-luna real · resultados

Ejecutada el 25/12/2026 entre las 01:54:51Z y las 02:06:55Z, tras aprobarse el coste máximo (28 predicciones, USD 5,45). Se hizo con el diseño, las salvaguardas y el servidor híbrido de `00_PLAN_Y_COSTE_MAXIMO.md`, sin cambios.

- Brazo OFF: las propuestas grabadas de la etapa 1.
- Brazo ENFORCE: el mismo primer intento grabado. Los reintentos V29 de la generación de la semana 1 se pidieron a Luna real.
- V28 estuvo en OFF en los dos brazos.
- Solo datos sintéticos (cohorte O). Sin correo ni push. Railway, producción y staging no se tocaron.

## 1. Coste y latencia

| Medida | Valor |
|---|---|
| Predicciones reales | **18** (tope 28), todas `succeeded`. Ninguna se cortó por tope |
| Cota de gasto (peor caso, entrada × 1,10 + 16 000 tokens de salida) | **USD 3,44** (tope USD 5,45) |
| Importe exacto | Replicate no informa de los tokens de este modelo (`no_reportado`). Está en el panel de Replicate, y por construcción es ≤ la cota |
| Autorización de USD 10 | Gastado ≤ USD 1,1 + ≤ USD 3,44 = **≤ USD 4,54**. Quedan **≥ USD 5,46** |
| `predict_time` por reintento | Mediana 24,5 s, máximo 38,1 s (la base grabada da una mediana de 23,3 s por predicción) |
| Espera añadida por generación con déficit factible (14) | Mediana **26,7 s**, media 36,1 s, máximo **71,0 s** (dos reintentos) |
| Generaciones sin déficit factible (6) | Sin llamadas ni espera añadidas |

Las 18 predicciones salen de dos grupos:

- 10 generaciones corregidas con 1 reintento: 10 predicciones.
- 4 generaciones con 2 reintentos: 8 predicciones.

La prueba en seco (con la IA que no corrige) daba 28.

## 2. Volumen y origen del plan (semana 1, 20 generaciones)

| Medida | OFF | ENFORCE con Luna real | ENFORCE, peor caso (replay) |
|---|---|---|---|
| `DOSIS_OBJETIVO` | 2/20 | **12/20** | 12/20 |
| Origen IA | 20 | **19** | 7 |
| Origen motor de reglas | 0 | **1** | 13 |
| Mediana de % de minutos pedidos por sesión | 55,1 % | **71,4 %** | 76,2 % |
| Máximo de % de minutos por sesión (V4 ≤ 100 %) | 99,2 % | 99,2 %, V4 cumplido en todas | 99,2 % |

**De las 14 generaciones cuyo primer intento tenía un déficit factible:**

| Desenlace | n |
|---|---|
| La IA corrige al **primer** reintento | **10** |
| La IA corrige al **segundo** reintento | **3** (R2 O04 y R2 O08 corrigieron en parte y luego del todo; en R1 O13, V23 rechazó la corrección por cobertura LOWER_HIP y Luna la arregló) |
| Termina en el **motor de reglas** | **1** (R1 O08: corrigió hombros, pero no espalda en tres intentos) |
| Total que publica la IA tras corregir | **13/14 (93 %)** |
| Terminan en `DOSIS_OBJETIVO` | **11** (todas de la IA) |
| Terminan en `DOSIS_LIMITADA` | **3**: R2 O05 y R2 O08 (IA) y R1 O08 (motor de reglas). Solo conservan déficits **no factibles** según el testigo del motor de reglas: el aeróbico de O08 y el tren superior de O05 |

Ningún plan publicado tras V29 queda con un déficit factible. Las 6 generaciones sin déficit factible (O05 R1, O06 ×2, O07 R1 y O19 ×2) son idénticas al brazo OFF.

### Conciliación de 12/20 en objetivo con los «3 por debajo» (corrección del 25/12/2026)

La versión anterior de esta sección tenía dos defectos de redacción. Los datos y las métricas no cambian.

1. Los «3 por debajo» se referían **solo a las 14 generaciones con déficit factible**, no a las 20. Omitía las 5 generaciones sin déficit factible que tampoco alcanzan el objetivo.
2. Decía «de ellas, en `DOSIS_OBJETIVO`: 11; las otras 3…» como si las 3 formasen parte de las 13 que publica la IA. Una de las 3 (R1 O08) es del motor de reglas. Las 13 de la IA son 11 en objetivo y 2 limitadas.

| Grupo (semana 1, ENFORCE con Luna real) | n | `DOSIS_OBJETIVO` | `DOSIS_LIMITADA` (solo déficits no factibles) |
|---|---|---|---|
| Con déficit factible en el primer intento | 14 | 11 | 3: R1 O08 (motor), R2 O05, R2 O08 |
| Sin déficit factible en el primer intento | 6 | 1: R1 O07 | 5: R1 O05, R1 O06, R2 O06, R1 O19, R2 O19 |
| **Total** | **20** | **12** | **8** |

Los 8 planes limitados lo están solo por grupos o minutos aeróbicos que **el motor de reglas tampoco alcanza** con ese catálogo, esos días y esos minutos. Son estos:

- O05: tren superior;
- O06: espalda, hombros, piernas y aeróbico;
- O08: aeróbico;
- O19: espalda, hombros y aeróbico.

V29, por diseño, no los exige. La fuente es `resultados/pareada.json`: `estado`, `bajo` y `no_factibles_intento1` por generación. En R2 O06, la espalda aparece como no factible en el segundo intento, según la línea V29 de `resultados/celdas/R2_B_G_v29_y_tiempos.log`.

## 3. Oráculo integral v1.5 (sin cambios)

| Veredicto | OFF | ENFORCE con Luna real | ENFORCE, peor caso |
|---|---|---|---|
| FALLO (QINS, sesiones de 2 ejercicios) | 5 | **1** | 0 |
| REQUIERE REVISIÓN | 10 | 14 | 14 |
| … de ellas E2: dosis de espalda u hombro solo de ejercicios no demostrados | 2 | 6 (O05, O08 y O13 en R1 y R2) | 6 |

- **El FALLO que queda es R2 O20.** En OFF tenía dos sesiones QINS. Con V29 queda una: el 06/11, con 2 ejercicios y 6 series. V28 (sesión insuficiente) estaba en OFF a propósito, para aislar V29. Con V28 en ENFORCE esa propuesta se rechazaría. **V29 no debe activarse sin V28.**
- **E2 sube de 2 a 6 en los dos brazos ENFORCE.** El volumen añadido de espalda y hombro sale de ejercicios del catálogo sin demostración. Es una limitación del catálogo, no de V29. Se revisa con el catálogo y no bloquea.
- Las semanas 2–4 de los brazos ENFORCE incluyen peticiones no grabadas (503 → motor de reglas), un artefacto del replay. Por eso el oráculo de semanas posteriores es orientativo. Las métricas de las secciones 1 y 2 son solo de la semana 1, que está emparejada exactamente.

## 4. ¿Hace falta poner los objetivos semanales en el prompt antes de activar V29?

**No es necesario para activarlo.** El criterio fijado era más de la mitad de las 14 en el motor de reglas, y el resultado fue 1/14 (7 %). Luna corrige casi siempre con el mensaje de V29, que ya lleva el objetivo, las series actuales y los techos.

Sí sería una **optimización de coste y latencia**, no de calidad. 14 de los 20 primeros intentos se rechazan, lo que añade una mediana de 27 s por generación afectada y unos USD 0,19 de cota por reintento. Que el prompt conozca el objetivo podría evitar ese primer rechazo. Medirlo cuesta unos USD 2,6 (14 primeros intentos nuevos) y cabe en lo que queda. No se ha hecho: queda como opción.

## 5. Conclusión y camino de activación propuesto (no ejecutado)

1. V29 cumple lo pedido. El volumen objetivo se alcanza cuando es factible (2 → 12 de 20 en objetivo, 0 déficits factibles publicados). Respeta los minutos como máximo (V4 ≤ 100 %). La IA sigue publicando el 95 % de los planes (19/20), frente al 35 % del peor caso.
2. Coste: unos +1,3 predicciones por generación con déficit factible. Latencia: unos +27 s de mediana y +71 s como máximo.
3. Antes de producción: V29 en **OBSERVE** en staging, luego **ENFORCE** en staging junto a **V28 ENFORCE**. Railway solo con una orden expresa. Ninguno de los dos cambia de valor por omisión (OFF).

Evidencias:

- `resultados/tabla_pareada.txt`
- `resultados/pareada.json`
- `resultados/celdas/*` (predicciones reales con id y tiempos, peticiones, líneas V29 y tiempos por generación)
- `resultados/oraculo_v1_5/*`
- Herramientas en `herramientas/`
