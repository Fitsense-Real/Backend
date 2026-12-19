# 05 — Presupuesto: pruebas y futura validación con participantes

## 1. Método

- **Tokens:** se usan los **medidos** con `gpt-5-mini` en GRA-R1/R2 (06/11/2026, 74 predicciones con métricas). Origen: `docs/FitSense/evaluacion_integral_O/generacion_ia_real/evidencia/corridas/GRA_R{1,2}_{G,P}.tar.gz`, archivo `predicciones_metricas.csv`.
  - Generación (n = 54): entrada media 34 900 / p90 73 872; salida media 7 072 / p90 9 468 / máx. 13 545.
  - Adaptación (n = 20): entrada media 33 462; salida media 2 513 / máx. 4 101.
  - Con solo los 10 perfiles de la evaluación las medias son menores (entrada ≈ 20 000). Se usa la media de todas las llamadas, la más conservadora.
- **Supuesto clave:** luna usa una cantidad de tokens parecida a la de gpt-5-mini con razonamiento medio. "Salida ×2" cubre que razone más.
- **Volumen por ejecución de los 10 perfiles:** 15 generaciones y 6 adaptaciones (G5M medium).
- **Tarifas** (USD por millón, entrada / salida): **luna en Replicate 1,00 / 6,00, precio oficial confirmado por el equipo el 17/12/2026**. Resto, de búsqueda y **por verificar**: gpt-5-mini 0,25 / 2,00 (histórico) · luna en OpenAI 0,20 / 1,20 · terra en OpenAI 2,00 / 12,00 · gpt-4.1-mini en Replicate 0,40 / 1,60.
- **Etapa 0 (17/12/2026):** luna en Replicate **no informa tokens** ([08](08_ETAPA0_RESULTADOS.md)). El arnés acotará cada llamada por tope.
- Cálculo reproducible: [`evidencia/calculo_presupuesto.py`](evidencia/calculo_presupuesto.py) → [`evidencia/calculo_presupuesto_salida.txt`](evidencia/calculo_presupuesto_salida.txt).

## 2. Pruebas

| USD | Central | Salida ×2 | Cota por tokens (p90 entrada + 16 000 salida) |
|---|---|---|---|
| **1 ejecución (10 perfiles)**, luna en Replicate | 1,45 | 2,18 | 3,57 |
| **Pareada (4 ejecuciones)**, luna en Replicate | **5,80** | **8,71** | 14,27 |
| Pareada, luna en OpenAI directa | 1,16 | 1,74 | 2,85 |
| Pareada, terra en OpenAI directa | 11,61 | 17,43 | 28,54 |
| Pareada, gpt-5-mini (referencia histórica) | 1,69 | 2,66 | 4,24 |

**Cota del arnés (la que controla el tope, porque luna no informa tokens).** `ControlPresupuestoK20` carga cada predicción como (bytes de entrada + 256) × 1 USD/M + 16 000 × 6 USD/M. Recalculada con los bytes **reales por perfil** de G5M medium (mismos 10 perfiles, 15 generaciones + 6 adaptaciones): **USD 3,51 por ejecución y USD 14,05 la pareada**. Por perfil: O01 0,20 · O04 0,43 · O05 0,29 · O06 0,59 · O07 0,48 · O08 0,47 · O13 0,14 · O14 0,30 · O19 0,26 · O20 0,37. (Sustituye a la estimación de ≈ 18,5 de la versión anterior, que usaba la media de todos los perfiles.) Si luna necesita más reintentos que gpt-5-mini, la cota sube: se deja un 15 % de margen.

**Presupuesto actualizado para autorizar por separado:**

| Etapa | Tope del arnés | Gasto real esperado |
|---|---|---|
| 0 — humo (O02, PR-1.8) | USD 1,00 | **Hecha:** cota 0,1226; real estimado ≈ 0,03–0,05 |
| 1 — pareada (10 perfiles × PR-1.7/PR-1.8 × 2, ABBA) | **USD 16** (14,05 + margen de reintentos) | **Hecha:** 81 predicciones, cota 13,754 (3,29 / 3,17 / 3,96 / 3,34); mínimo real 2,19; real estimado ≈ 4,6–8,7, por confirmar en la facturación ([09](09_ETAPA1_RESULTADOS.md) §2) |

Compuertas del script ([`evidencia/correr_EVAL_PAREADA.sh`](evidencia/correr_EVAL_PAREADA.sh)): grupo G (8 perfiles) 3,20 y grupo P (O19, O20) 0,75 por ejecución.

Si luna fallara y hubiera que evaluar terra en Replicate: unas 10 veces más (precio no encontrado). Necesitaría autorización aparte.

## 3. Futura validación con participantes

Supuestos: 12 semanas; 1,74 generaciones y 0,25 adaptaciones por participante y semana (como en `cierre_preproduccion/07`, que estimó 30 participantes ≈ 540 llamadas ≈ USD 11 con gpt-5-mini).

| USD, 12 semanas | N = 20 | N = 30 | N = 40 | N = 30, salida ×2 |
|---|---|---|---|---|
| gpt-5-mini (histórico) | 10,4 | 15,5 | 20,7 | 24,8 |
| **luna en Replicate** | **35,2** | **52,8** | **70,4** | **80,7** |
| luna en OpenAI directa | 7,0 | 10,6 | 14,1 | 16,1 |
| terra en OpenAI directa | 70,4 | 105,6 | 140,8 | 161,5 |

**Recomendaciones de control (para cuando se decida activar la IA):**

- Límite de gasto mensual en el panel de Replicate: p. ej., USD 25/mes para N = 30. Lo configura una persona con acceso; no se hizo aquí.
- `FITSENSE_AI_GENERATE_MAX_PER_HOUR` ya existe. Ajustarlo a la cohorte.
- Fijar la tarifa en la configuración (`fitsense.ai.cost.input-usd-per-million=1.00`, `output…=6.00`) para que las estimaciones de coste de los logs y de los indicadores sean correctas.
- Si el presupuesto del estudio no admite unos 50–80 USD, reconsiderar OpenAI directa ([03](03_ALTERNATIVA_OPENAI_DIRECTA_Y_D7.md)), con su coste de desarrollo y su impacto en D7 y D6.
