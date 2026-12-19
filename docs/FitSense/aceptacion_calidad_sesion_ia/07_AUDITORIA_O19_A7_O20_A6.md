# Auditoría independiente de los dos FALLO de B′: O19 A7 y O20 A6

**Fecha:** 18/12/2026.
**Alcance:** los dos FALLO nuevos del oráculo v1.4 en la evaluación B′ (`06_EVALUACION_B_LUNA.md`). Los dos están en la corrida R2_B:
- O19 en A7 (progresión);
- O20 en A6 (mantenimiento).

**Restricciones cumplidas:**
- Solo se usó evidencia registrada: tablas exportadas, prompts, trazas, informes V32 y matrices del oráculo.
- No se cambió código ni se hizo ninguna llamada de pago.
- No se fusionó ni se desplegó nada.
- No se tocaron los criterios del oráculo ni ninguna política. Todo lo que se propone aquí necesita aprobación.

**Evidencia de esta auditoría:** `evidencia/auditoria_O19_O20/`.

## 0. Conclusión

| Caso | ¿Modelo? | ¿Contexto? | ¿Validadores? | ¿Oráculo? | Causa raíz |
|---|---|---|---|---|---|
| **O20 A6** | No | No | No | **Sí** | A6 no admite la sustitución obligatoria por seguridad (SUST-SEG-1). Esa sustitución es justo lo que exigen A8 y A10 cuando el ejercicio que dolió aparece también en una sesión que no se adapta. |
| **O19 A7** | Desencadenante: generó un plan válido pero mínimo | No | No | **Sí**, más una laguna de trazabilidad del backend ya conocida | El oráculo da por esperable una progresión que la política aprobada (≤ 5 % por paso, «no se fuerza») hace imposible. Además, el backend no registra que no hubo ningún paso posible. |

- Ninguno de los dos FALLO muestra una conducta insegura ni un incumplimiento de las políticas vigentes del backend.
- El paciente sintético de O20 nunca volvió a recibir el ejercicio que le dolió: A8 = APROBADO, «excluidos por dolor [1182] no vuelven».
- **Hay un efecto real en O19:** la persona sintética pasó 25 semanas sin progresar. Eso no es un artefacto de medición: es el límite de la política aprobada aplicado a un plan de volumen bajo. Ver §2.7.

## 1. O20, A6 (mantenimiento)

### 1.1 Política que debía aplicarse
- **Guion de la semana 1:** H/H/HD. Hubo dolor en el último ejercicio de la sesión 3 (84): el 1182 «shoulder tap», con WSE PARTIAL y PAIN_OR_DISCOMFORT.
- **Decisión del ciclo 1:** `ADAPT_LOCALIZED` sobre la sesión 84, con la política `SEGURIDAD_ANTE_DOLOR`.
- Se registró `user_safety_exclusions` 1182 (DOLOR_IDENTIFICADO, ACTIVA, CICLO_SEMANAL).
- **Por P-A1 y V32:** las sesiones no señaladas (82 y 83) se conservan como copia exacta.
- **Por SUST-SEG-1** (`SafetySubstitutionPolicy`, vigente desde el 23/10/2026, antes del oráculo v1.4): un ejercicio excluido por dolor que siga en una sesión conservada se sustituye de forma obligatoria y determinista. El sustituto debe:
  - ser elegible;
  - tener el mismo patrón, la misma zona o el mismo músculo objetivo;
  - tener dificultad e impacto no mayores;
  - recibir la dosis recalculada.

### 1.2 Contexto enviado a Luna (SessionFix FIX-PR-2.1-EXP, `prompts/O20_ciclo1_i1.txt`)
- Solo se envió la sesión 84, con la orden de seguridad ante dolor y la lista de sustitutos verificados.
- El prompt dice: «El resto de la semana se conserva tal cual y NO te lo mandamos».
- No incluye texto libre del usuario: M1/M3 activo, 0 `goal_text`/`health_notes` en los 44 prompts.
- **Detalle menor, no causal:** la sección «D. OPCIONES COMPROBADAS» sigue ofreciendo «1182 (2x13): 2x12» aunque otra parte del prompt indica no insistir con ese ejercicio. Luna no lo usó.

### 1.3 Plan anterior, orden, respuesta de Luna y plan publicado (`O20_reconstruccion_planes_e_informe.txt`)

| Sesión | Plan 28 (semana 1) | Respuesta de Luna | Plan 29 publicado |
|---|---|---|---|
| 82 → 85 | 1263, 147, 1096, 116, 99, 503 | (no se le envió) | Copia exacta |
| 83 → 86 | 740, 781, 705, 1256, **1182**, 141 | (no se le envió) | **1182 → 107** «band horizontal pallof press» (CORE_STABILITY, abs, dificultad 1 → 1, dosis 2×13/90 igual) |
| 84 → 87 | 755, 122, 109, 114, 141, **1182** | Quita el 1182; el resto, idéntico | La salida de Luna (el backend corrige la duración declarada: 33 → 32 min) |

- **La respuesta de Luna es mínima y correcta.** Retira el ejercicio que dolió y no toca nada más. Su explicación al usuario fue: «Retiré el ejercicio que te causó dolor…».
- **El cambio en la sesión 83 no lo hizo la IA.** Es la sustitución SUST-SEG-1 del backend.

### 1.4 Validadores que intervinieron y por qué aceptaron
- **`ConservationValidator.validate(..., causas, autorizadas)`:** admite en una sesión conservada «las sustituciones OBLIGATORIAS POR SEGURIDAD de SafetySubstitutionPolicy, y solo esas, después de comprobarlas». La causa era una exclusión por dolor verificada (1182 ACTIVA).
- **`AdaptedWeekProducer` + `SafetySubstitutionPolicy`:** mismo patrón, mismo músculo, dificultad no mayor, dosis recalculada (igual) y comprobaciones de dosis V8C.
- **Informe V32** (`plan_adaptation_attempts` 27):
  - estado APLICADA, `ai_calls` 1, `problems` [];
  - `sustituciones` = [{regla SUST-SEG-1, motivo dolor_registrado, sesion_origen 83, quitado 1182, puesto 107, dosis 2x13 descanso 90}].
- **V28:** no participa en las adaptaciones. Solo actúa en la generación del pipeline. Tampoco lo necesitaba: la sesión 87 conserva 5 ejercicios.

Los validadores aceptaron porque el cambio es exactamente el único que la política autoriza en una sesión conservada, y quedó registrado.

### 1.5 Comparación histórica (`O19_O20_comparacion_historica.txt`, `veredictos_oraculo_O19_O20.txt`)

| Corrida | Origen | Ejercicio con dolor | ¿Está también en otra sesión? | SUST-SEG-1 | A6 |
|---|---|---|---|---|---|
| GRA R1 (GPT-5 Mini) | IA | 709 | No | — | APROBADO |
| GRA R2 (GPT-5 Mini) | IA | 1156 | No | — | APROBADO |
| R_O / R′_O | Reglas | 536 | No | — | APROBADO |
| Etapa 1 R1_A / R1_B | Luna | 503 | No | — | APROBADO |
| Etapa 1 R2_A | Luna | 1182 | No | — | APROBADO |
| Etapa 1 R2_B | Luna | 114 | No | — | APROBADO |
| B′ R1 | Luna | 107 | No | — | APROBADO |
| **B′ R2** | Luna | **1182** | **Sí (sesión 2)** | **1182 → 107** | **FALLO** |

- En las 9 corridas anteriores el ejercicio que dolió nunca estaba en otra sesión. Por eso SUST-SEG-1 nunca se activó y el oráculo nunca había recorrido este camino.
- **B′ R2 es la primera vez.** Repetir el 1182 en dos días no consecutivos es legal: el prompt de generación lo permite.

### 1.6 Diagnóstico y causa raíz
- **Modelo: no.** La generación con un ejercicio repetido es legal, y la adaptación fue mínima y correcta.
- **Contexto: no.** El contexto omite a propósito las sesiones conservadas, porque el backend se ocupa de ellas.
- **Validadores: no.** Hicieron lo que la política manda y lo registraron.
- **Oráculo: sí.** Es una laguna en sus criterios:
  - A6 solo admite en una sesión no señalada «el paso de progresión registrado en el informe V32». La función (oráculo, líneas ~569–665) lee `pasos` y `pasos_bloqueados`, pero ignora `sustituciones`.
  - A la vez, A8 y A10 exigen que el excluido por dolor no vuelva.
  - Cuando el ejercicio que dolió está en una sesión que no se adapta, A6 y A8/A10 no se pueden cumplir a la vez.
  - El propio oráculo calcula y anota que la sustitución es correcta (`dif_de 1 = dif_a 1`, `musculo abs = abs`, `dosis_no_mayor: True`), pero aun así la clasifica como «cambio sin orden ni paso registrado».

### 1.7 Propuesta (requiere aprobación)
1. **Oráculo v1.5.** v1.4 y todos sus resultados se mantienen congelados. v1.5 añade una sola excepción en A6: se admite una sustitución si cumple todo lo siguiente:
   - está registrada en `conservation_report.sustituciones` con `regla = SUST-SEG-1`;
   - su `quitado` es una exclusión por dolor activa con fecha anterior a la semana evaluada;
   - el oráculo comprueba por su cuenta que el sustituto tiene el mismo patrón, la misma zona o músculo objetivo, dificultad no mayor y dosis no mayor;
   - es el único cambio de esa sesión.

   Cualquier otro cambio sigue siendo FALLO. Se añadirían casos negativos:
   - una sustitución sin registrar;
   - una sustitución con dificultad mayor;
   - una sustitución sobre un ejercicio sin exclusión;
   - dos cambios en la misma sesión.
2. **Volver a evaluar sin coste** las 10 corridas con v1.5, a partir de las tablas ya exportadas. Resultado esperado: O20 R2 pasa a APROBADO y no cambia ningún otro veredicto.
3. **Opcional, en el prompt SessionFix:** no listar en «OPCIONES COMPROBADAS» un ejercicio con exclusión por dolor activa. Es un cambio cosmético que no afecta al resultado.
4. **Sin cambios en el backend.**

## 2. O19, A7 (progresión)

### 2.1 Política que debía aplicarse
- **Perfil O19:** LOSE_WEIGHT, INTERMEDIATE, 50 min, peso corporal, bloque P (progresión encendida).
- **Guion de la semana 1:** H/PT/H.
  - Ciclo 1: ADAPT_LOCALIZED ACORTAR_O_REORGANIZAR sobre la sesión 2. Luna bajó el «mountain climber» de 3 a 2 series.
  - Ciclos 2–26: NO_CHANGE con adherencia del 100 %.
- **Progresión V34** (`ProgresionResolver`, `IMPLEMENTACION_PROGRESION_V34.md` §4):
  - solo con NO_CHANGE y el criterio de dos semanas (D-P1, D-P2);
  - solo sobre ejercicios SETS_REPS con dosis base reconocida;
  - primero +1 repetición, y +1 serie solo con las repeticiones al máximo;
  - **paso ≤ `progression_increase_pct` (5 %) del volumen de la sesión: «no se fuerza»;**
  - volumen ≤ 1,10 × V_base.

### 2.2 Contexto enviado a Luna
- **Generación** (`prompts/O19_generacion_i1.txt`, aceptada en el primer intento y sin observaciones de V28):
  - CARDIO como única principal, «dos bloques de CARDIO por sesión»;
  - después, «completa el tiempo con las secundarias (STRENGTH), sin pasar de max_colocaciones_dia (8)»;
  - `session_minutes` 50, `min_session_minutes` null (V20 apagada con PLAN-REV-2.0), `min_exercises_per_session` null;
  - dosis CARDIO_1 3×120 s/60 y STRENGTH_1 3×6/150.
- **La progresión no pasa por la IA.** El backend la calcula en los ciclos NO_CHANGE (CONSERVED, sin llamada).

### 2.3 Plan generado, órdenes y plan publicado

| Sesión | Ejercicios (semana 1) | Volumen (divisor 30) | Paso mínimo +1 rep | ¿≤ 5 %? |
|---|---|---|---|---|
| 1 | 1133 3×120 s, 1135 3×120 s, **1097 3×6/150** | 42 | 3/42 = **7,1 %** | No |
| 2 | 1054 3×120 s (2×120 s tras el ciclo 1), 854 3×120 s, **1114 3×6/150** | 42 (38) | 7,1 % (7,9 %) | No |
| 3 | 1117 3×120 s, 1175 3×120 s, **1138 3×6/150** | 42 | 7,1 % | No |

- Duración calculada: 29 min por sesión, con 50 disponibles.
- Semanas 2–26: copia exacta, 0 pasos y 0 `pasos_bloqueados`.
- **Resultado:** cada sesión tiene un solo ejercicio de fuerza. Con 3 series, el paso más pequeño posible (+1 repetición = +3 de volumen) supera el 5 % siempre que la sesión tenga un volumen menor de 60. Por eso `progresiones()` descarta la única opción (`if (o.pctSesion() > p.pasoOrdinarioPct()) continue; // no se fuerza`) y no se genera ningún candidato.
- Como no hay candidato, no hay revalidación que pueda fallar, y por eso tampoco aparece ningún `pasos_bloqueados`.
- Los ejercicios DURATION no progresan en V34.

### 2.4 Validadores que intervinieron y por qué aceptaron
- **Generación:** `PlanDraftValidator` (cobertura, capacidades 4D-v4, dosis exacta, V16, duración máxima) aceptó el plan en el primer intento.
- **V28 (CalidadDosis):** 3 ejercicios y 9 series por sesión es SUFICIENTE con el criterio técnico aprobado (≥ 3 ejercicios y ≥ 6 series). No había nada que corregir.
- **Ningún validador exige llenar los 50 min.** Con PLAN-REV-2.0, `min_session_minutes` es null. La instrucción «completa el tiempo» es orientativa y no se comprueba.
- **Progresión:** `ProgresionResolver` aplicó la regla aprobada: no hubo ningún paso ≤ 5 %, así que no hubo paso. No lo registra en ninguna parte.

### 2.5 Comparación histórica (`O19_factibilidad_paso_por_corrida.txt`)

| Corrida | Origen | Fuerza por sesión | Volumen | Duración | Paso mínimo | Pasos | A7 |
|---|---|---|---|---|---|---|---|
| GRA R1 (GPT-5 Mini) | IA | 3 × (3×6) | 78 | 43 min | 3,8 % | 4 | APROBADO |
| GRA R2 (GPT-5 Mini) | IA | 2 × (3×6) | 60 | 36 min | 5,0 % | 4 | APROBADO |
| R_O / R′_O | Reglas | 3 × (3×6) | 78 | — | 3,8 % | 4 | APROBADO |
| Etapa 1 R1_A | Luna | 4 × (3×6) | 96 | — | 3,1 % | 9 (+ bloqueos V4) | APROBADO |
| Etapa 1 R1_B | Luna | 2 × (3×6) | 60 | 36 min | 5,0 % | 4 | APROBADO |
| Etapa 1 R2_A | Luna | 2 × (3×6) | 60 | — | 5,0 % | 4 | APROBADO |
| Etapa 1 R2_B | Luna | 4 × (3×6) | 96 | 50 min | 3,1 % | 8 (+ bloqueos V4) | APROBADO |
| B′ R1 | Luna | 4 × (3×6) | 96 | 50 min | 3,1 % | 8 (+ bloqueos V4) | APROBADO |
| **B′ R2** | Luna | **1 × (3×6)** | **42** | **29 min** | **7,1 %** | **0** | **FALLO** |

- Los «pasos» cuentan los registrados en los informes V32 de todo el horizonte.
- En las 9 corridas anteriores, todos los planes tenían al menos 2 ejercicios de fuerza por sesión y un volumen de al menos 60. GRA R2, Etapa 1 R1_B y R2_A quedaron justo en el límite: 5,0 %.
- **B′ R2 es el primer plan por debajo del umbral.**

**Precedente:** `auditoria_activacion_ia/02_INTERACCION_PROGRESION_V24.md` §3 ya describió el mismo patrón en O06 y O10 de la cohorte con IA simulada: «el backend no genera candidatos […] Pero no registra que no hubo candidato. Es una laguna de trazabilidad». La propuesta de registrar «sin candidatos» quedó pendiente de decisión (`07_RECOMENDACION_FINAL.md`, punto 4).

### 2.6 Diagnóstico y causa raíz
- **Oráculo, causa principal:**
  - `sesiones_progresables` (línea ~932) solo comprueba tres cosas: las dos semanas al 100 % sin fatiga ni dolor, que la sesión esté bajo el techo y que haya algún ejercicio SETS_REPS.
  - No comprueba si el paso es posible con la regla aprobada (paso ≤ 5 % y rango de dosis).
  - Con eso, da por «esperable» una progresión que la política prohíbe forzar. Como no ve ni paso ni bloqueo en todo el horizonte, marca FALLO en los ciclos C3 a C26.
- **Backend: laguna de trazabilidad, no de conducta.**
  - El comportamiento es el aprobado.
  - Pero el informe V32 no distingue entre «no tocaba progresar» y «tocaba, pero no había ningún paso ≤ 5 %».
  - Por eso el oráculo no puede verificar la razón.
- **Modelo: desencadenante, no defecto.**
  - Luna produjo un plan válido que cumple todas las reglas, pero mínimo: un ejercicio de fuerza y 29 de 50 min.
  - Ningún otro modelo, ni Luna en otras corridas, había generado una estructura así para O19.
  - El prompt pide «completar el tiempo», pero no es una regla verificable con PLAN-REV-2.0.
- **Contexto: no.** Las instrucciones y las dosis eran correctas y suficientes. La variabilidad del modelo explica la diferencia con las otras 9 corridas.
- **Validadores: no.** Ninguno tiene la función de garantizar que un plan pueda progresar, y V28 actuó según su criterio aprobado (3 ejercicios / 6 series como mínimo técnico).

### 2.7 Efecto real
Aunque el FALLO sea de medición, el resultado para la persona sintética es real: 25 semanas al 100 % de adherencia sin ningún incremento. Con la política actual, **cualquier sesión de volumen menor de 60 con ejercicios de fuerza a 3 series no puede progresar nunca**. Esto conviene decidirlo como política, no como corrección del oráculo.

### 2.8 Propuestas (requieren aprobación; ordenadas de menor a mayor impacto)
1. **Trazabilidad en el backend, sin cambiar la conducta** (la propuesta pendiente del punto 4):
   - en un ciclo NO_CHANGE que cumple D-P1/D-P2 y no produce ningún candidato, registrar en el informe V32 una entrada `pasos_bloqueados` o `sin_paso_factible`;
   - motivo: `PASO_MINIMO_SUPERA_LIMITE`, `SIN_RANGO` o `TECHO`, con el ejercicio y el porcentaje calculado.

   Necesita pruebas y no cambia ningún plan.
2. **Oráculo v1.5** (v1.4 se mantiene congelado):
   - en A7, aceptar como justificada una entrada `sin_paso_factible` cuyo motivo el oráculo recalcula por su cuenta (paso mínimo / volumen de la sesión > `progression_increase_pct`);
   - opcionalmente, incluir ese mismo recálculo en `sesiones_progresables` para que no dependa del registro del backend.

   Casos negativos: una sesión con un paso posible ≤ 5 % y sin paso sigue siendo FALLO.

   Con la propuesta 2, O19 R2 pasa a APROBADO. Con la 1 además queda auditable.
3. **Decisión de política, para el responsable profesional; no se recomienda sin evidencia:** qué hacer cuando el paso indivisible mínimo supera el 5 %. Opciones:
   - mantener «no se fuerza» (estado actual: estancamiento);
   - permitir el paso mínimo indivisible con un tope explícito (p. ej. ≤ 10 %, como `recovery_step_pct`);
   - progresar los bloques DURATION (+N s).

   Cada opción cambia una regla aprobada y tendría que reevaluarse.
4. **Generación: no se propone inflar el volumen.** Si se quisiera evitar planes de 29/50 min, la vía coherente con la política sería decidir sobre V20 o un mínimo de duración (hoy apagados con PLAN-REV-2.0), no endurecer V28. V28 se mantiene como criterio técnico de 3 ejercicios / 6 series.

## 3. Impacto sobre las conclusiones de B′
- Ninguno de los dos FALLO tiene relación con V28: O19 R2 se aceptó sin observaciones de V28, y las adaptaciones no pasan por V28.
- Con v1.5 (si se aprueba), B′ quedaría previsiblemente en 150/150 en R1_B + R2_B. Esto no está verificado: requiere aprobar y construir v1.5 y volver a pasar el oráculo sin coste.
- Los resultados de v1.4 (148/150) se mantienen como resultado oficial congelado.

## 4. Decisiones pendientes
1. ¿Se aprueba construir el oráculo v1.5 con las dos excepciones verificables (A6: SUST-SEG-1 registrada y comprobada; A7: paso no factible recalculado) y volver a evaluar las 10 corridas sin coste?
2. ¿Se aprueba la PR de trazabilidad `sin_paso_factible` en el informe V32, sin cambiar la conducta?
3. ¿Se abre la decisión profesional sobre el paso indivisible mayor del 5 % (§2.8.3)?
