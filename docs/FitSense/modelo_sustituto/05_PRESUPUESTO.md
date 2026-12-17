# 05 — Presupuesto: pruebas y futura validación con participantes

## 1. Método

- **Tokens:** se usan los **medidos** con `gpt-5-mini` en GRA-R1/R2 (06/11/2026, 74 predicciones con métricas). Origen: `docs/FitSense/evaluacion_integral_O/generacion_ia_real/evidencia/corridas/GRA_R{1,2}_{G,P}.tar.gz`, archivo `predicciones_metricas.csv`.
  - Generación (n = 54): entrada media 34 900 / p90 73 872; salida media 7 072 / p90 9 468 / máx. 13 545.
  - Adaptación (n = 20): entrada media 33 462; salida media 2 513 / máx. 4 101.
  - Con solo los 10 perfiles de la evaluación las medias son menores (entrada ≈ 20 000). Se usa la media de todas las llamadas, la más conservadora.
- **Supuesto clave:** luna usa una cantidad de tokens parecida a la de gpt-5-mini con razonamiento medio. "Salida ×2" cubre que razone más.
- **Volumen por ejecución de los 10 perfiles:** 15 generaciones y 6 adaptaciones (G5M medium).
- **Tarifas** (USD por millón, entrada / salida; de búsqueda, **por verificar**): gpt-5-mini 0,25 / 2,00 · luna en Replicate 1,00 / 6,00 · luna en OpenAI 0,20 / 1,20 · terra en OpenAI 2,00 / 12,00 · gpt-4.1-mini en Replicate 0,40 / 1,60.
- Cálculo reproducible: [`evidencia/calculo_presupuesto.py`](evidencia/calculo_presupuesto.py) → [`evidencia/calculo_presupuesto_salida.txt`](evidencia/calculo_presupuesto_salida.txt).

## 2. Pruebas

| USD | Central | Salida ×2 | Cota por tokens (p90 entrada + 16 000 salida) |
|---|---|---|---|
| **1 ejecución (10 perfiles)**, luna en Replicate | 1,45 | 2,18 | 3,57 |
| **Pareada (4 ejecuciones)**, luna en Replicate | **5,80** | **8,71** | 14,27 |
| Pareada, luna en OpenAI directa | 1,16 | 1,74 | 2,85 |
| Pareada, terra en OpenAI directa | 11,61 | 17,43 | 28,54 |
| Pareada, gpt-5-mini (referencia histórica) | 1,69 | 2,66 | 4,24 |

**Cota del arnés.** Si el modelo no informa tokens, `ControlPresupuestoK20` carga cada predicción como **bytes de entrada + 256 + 16 000 de salida**. Cuenta bytes como tokens: unas 3,4 veces la entrada real. Con los ≈ 124 000 bytes por llamada que implica la cota de G5M (USD 2,6717 en 42 llamadas), sale ≈ 0,22 USD por llamada con luna, ≈ 4,6 USD por ejecución y **≈ 18,5 USD por la pareada**. Es un tope de seguridad, no el gasto esperado.

**Autorización que se propone (no se pide ejecutarla aquí):**

| Etapa | Tope del arnés | Gasto real esperado |
|---|---|---|
| 0 — humo (O02, brazo A) | USD 1,00 | ≈ 0,15–0,30 |
| 1 — pareada | USD 20 (cota) si no informa tokens · USD 10 (medido) si los informa | ≈ 6 (central) – 9 (salida ×2) |
| **Total máximo** | **USD 21** | ≈ 6–9 |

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
