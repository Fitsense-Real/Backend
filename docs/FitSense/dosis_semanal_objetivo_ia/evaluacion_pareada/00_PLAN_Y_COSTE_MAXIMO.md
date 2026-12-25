# Evaluación pareada reducida de V29 con gpt-5.6-luna real · plan y coste máximo

Fecha: 24/12/2026. Preparado y probado en seco; aprobado y ejecutado el 25/12/2026 (resultados en `01_RESULTADOS.md`).

## 1. Diseño

| | Brazo OFF | Brazo ENFORCE |
|---|---|---|
| Propuestas de la IA | Las grabadas de la etapa 1 | Primer intento: el mismo grabado (prompt byte a byte idéntico). **Reintentos V29: Luna real** |
| Modelo | gpt-5.6-luna `243bda86…` | El mismo (comprobado hoy con un GET gratuito a la ficha del modelo) |
| Coste | 0 (ya medido: replay OBSERVE 20/20 idéntico) | Solo los reintentos V29 de la generación de la semana 1 |
| V28 | OFF | OFF (para aislar V29) |
| Celdas | R1_B_G, R2_B_G (8 perfiles cada una), R1_B_P, R2_B_P (O19 y O20, con progresión) | Las mismas |

El emparejamiento es exacto. Las dos ramas parten de la misma primera propuesta y solo difieren en lo que pasa tras un rechazo V29. Las semanas 2–4 siguen sirviéndose del replay. Lo no grabado recibe un 503 y el plan sale del motor de reglas, sin llamadas.

Se medirá:

1. **Volumen**: `DOSIS_OBJETIVO`, series por grupo frente a objetivo, minutos aeróbicos y % de minutos pedidos. Las sesiones deben quedar ≤ 100 % (V4).
2. **Correcciones de la IA**: de las 14 generaciones con un déficit factible, cuántas publica la IA tras corregir (intento 2 o 3), cuántas terminan en el motor de reglas y si la IA corrige parcialmente.
3. **Coste**: el número de predicciones reales y su cota. El importe exacto está en el panel de Replicate.
4. **Latencia**: `predict_time` y espera real de cada reintento, más el tiempo añadido por generación frente a la base grabada (mediana 28,6 s por generación y 23,3 s por predicción).
5. **Calidad**: el oráculo integral v1.5 sin cambios sobre las dos ramas.

## 2. Coste máximo (antes de ejecutar)

Cota por predicción, el mismo criterio que `ControlPresupuestoK20`: bytes de entrada × 1,10 como tokens a USD 1/M, más el tope de salida (16 000 tokens) a USD 6/M. Se reserva antes de enviar.

| Celda | Predicciones reales (máx.) | Cota (prueba en seco) | Tope duro |
|---|---|---|---|
| R1_B_G | 10 | USD 1,84 | USD 1,95 |
| R1_B_P | 2 | USD 0,40 | USD 0,45 |
| R2_B_G | 14 | USD 2,48 | USD 2,60 |
| R2_B_P | 2 | USD 0,40 | USD 0,45 |
| **Total** | **28** | **USD 5,12** | **USD 5,45** |

- **Autorización de USD 10**: gastado ≤ USD 1,1, con 6 predicciones el 22/12. Quedan **≥ USD 8,9**. Tras esta evaluación quedarían **≥ USD 3,45**.
- **Máximo**: 28 predicciones (10 + 2 + 14 + 2, contadas en la prueba en seco). Si Luna corrige al segundo intento, no hay tercero y el gasto baja.
- **Latencia máxima añadida**: unos 2 × 30 s por generación con déficit (p90 de una predicción grabada: 29,5 s). La espera de la evaluación es de unos 20 min.

## 3. Salvaguardas comprobadas en seco (upstream falso local, coste 0)

- Solo se reenvía un POST que es un reintento de la generación de la semana 1 con un motivo `V29:`. En las 4 celdas fueron exactamente 28. Los `NO_GRABADA` de las semanas 2–3 siguen recibiendo un 503.
- Con el upstream falso, que responde la misma propuesta, los planes coinciden con el replay ENFORCE en 19/20. La diferencia esperada es O01 R2: allí el replay sirvió una continuación grabada, mientras que el servidor híbrido envía a Luna todo reintento V29.
- **Tope de predicciones**: con `MAX_REAL=1` se hace una llamada y la siguiente recibe `TOPE_REAL_AGOTADO`. Sale el motor de reglas y no hay reintento contra el proveedor.
- **Tope de USD**: con `MAX_USD_REAL=0.3`, una llamada (cota 0,21) y después `TOPE_REAL_AGOTADO`. Por omisión es 0: sin la variable no hay ninguna llamada real.
- El orquestador `todas_eval.sh` no arranca sin `CONFIRMO=SI` y no repite una celda ya ejecutada.
- La credencial la inyecta el proxy de la sesión: en el proceso solo hay un marcador. Datos solo sintéticos (cohorte O). Sin correo ni push. Railway, producción y staging no se tocan.
- Transporte comprobado con un GET gratuito a la ficha del modelo. El agente por omisión de urllib lo rechaza Cloudflare (1010), así que se envía un User-Agent genérico.

## 4. Si Luna recurre a menudo al motor de reglas

**Criterio**: si en más de la mitad de las 14 generaciones con déficit factible publica el motor de reglas, V29 en ENFORCE sería sobre todo un respaldo caro. Antes de activarlo habría que evaluar que el prompt **conozca** el objetivo por grupo.

- **Palanca**: un campo nuevo en `PlanInputSnapshot` (constraints), detrás de una opción OFF por omisión: objetivo semanal de series por grupo grande y minutos aeróbicos, de `DosisSemanalPolicy`, sin cambiar las cifras. Exige actualizar `AiInputAllowlist` y la versión de prompt. No lleva datos personales nuevos: son cifras derivadas del objetivo y el nivel.
- **Coste de evaluarla**: cambia el primer intento, así que no se puede reutilizar lo grabado. La variante mínima dentro del presupuesto restante (≥ USD 3,45) es medir **solo el primer intento** de las 14 generaciones con déficit factible, con V29 en OBSERVE: 14 predicciones, cota ≈ USD 2,6. Una evaluación con reintentos (hasta 42 predicciones, ≈ USD 8) excede lo que queda y necesitaría otra autorización.
