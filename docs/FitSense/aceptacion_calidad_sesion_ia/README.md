# Aceptación de las propuestas de la IA con CalidadDosis (V28)

PR independiente, autorizada el 17/12/2026, tras la auditoría de los casos A1/QINS (`docs/FitSense/modelo_sustituto/10_AUDITORIA_QINS.md`, PR #120).

**Estado: implementado, `OFF` por omisión, no activado en ningún entorno. Sin fusionar y sin desplegar.** La evaluación B' autorizada (USD 11) se ejecutó el 17/12/2026: [06](06_EVALUACION_B_LUNA.md).

| Documento | Contenido |
|---|---|
| [01_DISENO.md](01_DISENO.md) | Qué hace V28, dónde actúa, excepciones, por qué es un criterio técnico y no una prescripción, configuración y activación |
| [02_REPRODUCCION_QINS.md](02_REPRODUCCION_QINS.md) | Los 17 casos QINS reproducidos en local sin red: OFF idéntico a la etapa 1 (10/10); ENFORCE rechaza los 17 |
| [03_REGRESION.md](03_REGRESION.md) | Pruebas nuevas, regresión completa e integración local con #119 |
| [04_REEVALUACION_LUNA.md](04_REEVALUACION_LUNA.md) | Reevaluación con gpt-5.6-luna preparada y NO ejecutada: diseño, presupuesto, criterios, guion y simulacro |
| [05_VERIFICACION_PREVIA.md](05_VERIFICACION_PREVIA.md) | Comprobaciones previas a la evaluación B': CI, integración #119+#122, regresión combinada, excepciones justificadas y fallo cerrado |
| [06_EVALUACION_B_LUNA.md](06_EVALUACION_B_LUNA.md) | Evaluación B' con gpt-5.6-luna (USD 11 autorizados, cota 7,36): QINS iniciales, correcciones de la IA, respaldo, oráculo, coste y latencia |
| [07_AUDITORIA_O19_A7_O20_A6.md](07_AUDITORIA_O19_A7_O20_A6.md) | Auditoría de los dos FALLO de B' (O19 A7, O20 A6): causa en los criterios del oráculo y en la trazabilidad de la progresión, no en el modelo ni en V28; propuestas pendientes de aprobación |
| `evidencia/` | Servidor de replay, guiones, resultados por celda, análisis y ejemplo de reintento |
