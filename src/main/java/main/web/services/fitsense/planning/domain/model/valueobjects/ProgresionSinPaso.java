package main.web.services.fitsense.planning.domain.model.valueobjects;

import java.util.List;

/**
 * V32 · POR QUE UNA SESION QUE CUMPLIA LAS DOS SEMANAS NO TUVO NINGUN PASO DE PROGRESION
 * (oraculo v1.5, PROPUESTA_BACKEND_REGISTRO_PROGRESION_BLOQUEADA).
 * <p>
 * SOLO REGISTRA. Se calcula a la vez que los candidatos de {@code ProgresionResolver}, con
 * los mismos datos y sin cambiar ninguna decision: ningun validador, prompt ni regla lo
 * lee. Va en {@code conservation_report.progresion_sin_paso} (JSONB, sin migracion).
 * <p>
 * Solo identificadores y numeros: ni nombres, ni correos, ni texto libre del usuario.
 *
 * @param sesionOrigen           la sesion de la semana medida (S)
 * @param motivoSesion           el motivo que cerro la sesion sin paso
 * @param motivosPrevios         otros motivos de sesion encontrados antes en el mismo camino
 *                               (por ejemplo, una recuperacion pendiente que superaba su limite)
 * @param volumen                el volumen de la sesion derivada; null si no se llego a calcular
 * @param volumenBase            V_base del linaje; null si no se llego a calcular
 * @param techo                  floor(1,10 x V_base); null si no se llego a calcular
 * @param limiteProgresionPct    progression_increase_pct vigente
 * @param limiteRecuperacionPct  recovery_step_pct vigente
 * @param pctRecuperacionMinimo  con RECUPERACION_SUPERA_LIMITE: el menor paso hacia la referencia, en % de V
 * @param ejercicios             el motivo de cada ejercicio examinado en la ultima busqueda de progresion
 */
public record ProgresionSinPaso(Long sesionOrigen, MotivoSesion motivoSesion, List<MotivoSesion> motivosPrevios,
                                Integer volumen, Integer volumenBase, Integer techo,
                                Double limiteProgresionPct, Double limiteRecuperacionPct,
                                Double pctRecuperacionMinimo, List<Ejercicio> ejercicios) {

    /** Motivos por sesion (enumeracion cerrada). */
    public enum MotivoSesion {
        /** La progresion ordinaria exige el 100 % real en las dos semanas; no lo hubo. */
        SEMANAS_NO_PERFECTAS,
        /** Habia una reduccion por recuperar y ningun paso hacia la referencia cabia en recovery_step_pct. */
        RECUPERACION_SUPERA_LIMITE,
        /** Regla 1(a): sin una progresion dada despues de la retirada, no se reincorpora. */
        REINCORPORACION_SIN_PROGRESION_PREVIA,
        /** El retirado no cabe: V + V_ret supera el techo. */
        REINCORPORACION_SUPERA_TECHO,
        /** El retirado no cabe en la disponibilidad M vigente: la reserva queda EN ESPERA DE TIEMPO. */
        RESERVA_EN_ESPERA_DE_TIEMPO,
        /** Ninguna via produjo un candidato; el detalle esta en los ejercicios. */
        SIN_CANDIDATO,
        /** Hubo candidato, pero en este ciclo se publico el de otra sesion (un paso por ciclo). */
        NO_PRIORITARIO,
        /** Fallo leyendo el linaje (excepcion capturada); antes solo constaba en el log. */
        LINAJE_NO_LEGIBLE
    }

    /** Motivos por ejercicio (enumeracion cerrada). */
    public enum MotivoEjercicio {
        NO_SETS_REPS, SIN_RANGO, RANGO_AGOTADO, DOSIS_NO_ADMITIDA,
        PASO_SUPERA_LIMITE, SUPERA_TECHO, SUPERA_TECHO_CON_RESERVA
    }

    /**
     * @param dosis    la dosis actual, "SxR"; null si no es de series y repeticiones
     * @param paso     el paso examinado ("+1 rep" o "+1 serie"); null si no se llego a proponer
     * @param delta    el aumento de volumen del paso; null si no se llego a proponer
     * @param pctSesion el aumento en % del volumen de la sesion; null si no se llego a proponer
     * @param volumenTras el volumen de la sesion con el paso (con SUPERA_TECHO*); null en otro caso
     * @param tope     el tope aplicado (techo, o techo - V_ret con reserva); null en otro caso
     */
    public record Ejercicio(Long exerciseId, MotivoEjercicio motivo, String dosis, String paso, Integer delta,
                            Double pctSesion, Integer volumenTras, Integer tope) {
        public static Ejercicio sinPaso(Long exerciseId, MotivoEjercicio motivo, String dosis) {
            return new Ejercicio(exerciseId, motivo, dosis, null, null, null, null, null);
        }
    }

    public ProgresionSinPaso {
        motivosPrevios = motivosPrevios == null ? List.of() : List.copyOf(motivosPrevios);
        ejercicios = ejercicios == null ? List.of() : List.copyOf(ejercicios);
    }

    /** Dos decimales: lo que se compara despues es el porcentaje, no su representacion binaria. */
    public static Double redondeo(double pct) {
        return Math.round(pct * 100.0) / 100.0;
    }
}
