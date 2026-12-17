# Aceptación de las propuestas de la IA con CalidadDosis (V28)

PR independiente, autorizada el 17/12/2026, tras la auditoría de los casos A1/QINS (`docs/FitSense/modelo_sustituto/10_AUDITORIA_QINS.md`, PR #120).

**Estado: implementado, `OFF` por omisión, no activado en ningún entorno. Sin fusionar, sin desplegar y sin llamadas pagadas.**

| Documento | Contenido |
|---|---|
| [01_DISENO.md](01_DISENO.md) | Qué hace V28, dónde actúa, excepciones, por qué es un criterio técnico y no una prescripción, configuración y activación |
| [02_REPRODUCCION_QINS.md](02_REPRODUCCION_QINS.md) | Los 17 casos QINS reproducidos en local sin red: OFF idéntico a la etapa 1 (10/10); ENFORCE rechaza los 17 |
| [03_REGRESION.md](03_REGRESION.md) | Pruebas nuevas, regresión completa e integración local con #119 |
| [04_REEVALUACION_LUNA.md](04_REEVALUACION_LUNA.md) | Reevaluación con gpt-5.6-luna preparada y NO ejecutada: diseño, presupuesto, criterios, guion y simulacro |
| `evidencia/` | Servidor de replay, guiones, resultados por celda, análisis y ejemplo de reintento |
