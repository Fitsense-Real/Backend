package main.web.services.fitsense.planning.domain.services;

import main.web.services.fitsense.planning.domain.model.valueobjects.CandidateExercise;
import main.web.services.fitsense.planning.domain.model.valueobjects.PlanDraft;
import main.web.services.fitsense.planning.domain.model.valueobjects.PlanGenerationContext;
import main.web.services.fitsense.planning.domain.model.valueobjects.WorkoutFocus;

import java.util.*;

/**
 * Rediseno P-G1: distingue una sesion CORTA pero razonable de una INSUFICIENTE y compara la dosis semanal con su
 * objetivo, para no prometer lo que la dosis no respalda. No rechaza nada: informa (traza del plan y metricas).
 * <ul>
 *   <li>Sesion RAZONABLE: al menos 3 ejercicios de trabajo y 6 series efectivas (resistidas + bloques de cardio).
 *       Criterio de sesion corta eficaz: 3-5 multiarticulares y 6-12 series efectivas (Iversen 2021) [ER] + [HP];
 *       cifras [PRO]. CORTA si ademas dura menos de la mitad del maximo disponible.</li>
 *   <li>Semana: series directas por grupo grande con material frente al objetivo de DosisSemanalPolicy y minutos de
 *       trabajo aerobico frente a su objetivo. Por debajo: {@code DOSIS_LIMITADA} (la disponibilidad, el material o
 *       la politica no permiten la dosis objetivo; el mensaje al usuario no debe prometer resultados).</li>
 * </ul>
 */
public final class CalidadDosis {

    public enum ClaseSesion { INSUFICIENTE, CORTA_RAZONABLE, COMPLETA }

    public static final int MIN_EJERCICIOS = 3;
    public static final int MIN_SERIES_EFECTIVAS = 6;

    private CalidadDosis() {}

    /**
     * ¿Cuenta como ejercicio DE TRABAJO de una sesion? CARDIO siempre; ESTRUCTURAL o RESISTIDO si no es un
     * complemento del objetivo. Movilidad, equilibrio, estiramientos y complementos no cuentan. Es la unica definicion:
     * la usan {@link #evaluar} y el criterio de aceptacion de la IA ({@link AceptacionCalidadSesionIA}).
     */
    public static boolean esTrabajo(CandidateExercise c, Set<Long> complementos) {
        if (c == null) return false;
        var clase = CapabilityPrescriptionPolicy.claseDe(c);
        return clase == CapabilityPrescriptionPolicy.Clase.CARDIO
                || (!complementos.contains(c.exerciseId()) && (clase == CapabilityPrescriptionPolicy.Clase.ESTRUCTURAL
                || clase == CapabilityPrescriptionPolicy.Clase.RESISTIDO));
    }

    /**
     * Cuantos ejercicios DE TRABAJO distintos ofrece el conjunto elegible a una sesion con ese enfoque (todos, sin
     * enfoque). El CARDIO cuenta en cualquier enfoque, como en {@link #evaluar}: ningun validador lo ata a la zona.
     * El conjunto elegible ya excluye lo bloqueado, lo prohibido por seguridad o edad, lo que dolio y lo que el material
     * no permite: si no llega a {@link #MIN_EJERCICIOS}, ninguna propuesta puede cumplir el minimo.
     */
    public static long trabajoElegible(PlanGenerationContext ctx, WorkoutFocus foco) {
        if (ctx == null || ctx.availableExercises() == null || ctx.profile() == null) return 0;
        var comp = CatalogEligibilityPolicy.complementos(ctx.availableExercises(), ctx.profile().goalType());
        return ctx.availableExercises().stream()
                .filter(c -> esTrabajo(c, comp))
                .filter(c -> foco == null || foco.accepts(c.bodyPartCode())
                        || CapabilityPrescriptionPolicy.claseDe(c) == CapabilityPrescriptionPolicy.Clase.CARDIO)
                .map(CandidateExercise::exerciseId)
                .distinct()
                .count();
    }

    public static Map<String, Object> evaluar(PlanGenerationContext ctx, List<PlanDraft.DraftWorkout> sesiones,
                                              SessionDurationEstimator estimador) {
        var porId = new HashMap<Long, CandidateExercise>();
        ctx.availableExercises().forEach(c -> porId.put(c.exerciseId(), c));
        var comp = CatalogEligibilityPolicy.complementos(ctx.availableExercises(), ctx.profile().goalType());
        String obj = ctx.profile().goalType(), nivel = ctx.profile().fitnessLevel();
        var semana = new TreeMap<String, Integer>();
        long aerobico = 0;
        var clases = new ArrayList<Map<String, Object>>();
        for (var w : sesiones) {
            int trabajo = 0, efectivas = 0;
            for (var e : w.exercises()) {
                var c = porId.get(e.exerciseId());
                if (c == null) continue;
                if (!esTrabajo(c, comp)) continue;
                int series = e.plannedSets() == null ? 0 : e.plannedSets();
                trabajo++;
                efectivas += series;
                if (CapabilityPrescriptionPolicy.claseDe(c) == CapabilityPrescriptionPolicy.Clase.CARDIO) {
                    if (e.plannedDurationSeconds() != null) aerobico += (long) series * e.plannedDurationSeconds();
                } else if (c.bodyPartCode() != null) semana.merge(c.bodyPartCode(), series, Integer::sum);
            }
            Long s = ctx.prescription() == null ? null : estimador.estimateSeconds(w, ctx.prescription());
            ClaseSesion clase = trabajo < MIN_EJERCICIOS || efectivas < MIN_SERIES_EFECTIVAS ? ClaseSesion.INSUFICIENTE
                    : s != null && s * 2 < ctx.profile().sessionMinutes() * 60L ? ClaseSesion.CORTA_RAZONABLE
                    : ClaseSesion.COMPLETA;
            var x = new LinkedHashMap<String, Object>();
            x.put("fecha", String.valueOf(w.scheduledDate()));
            x.put("ejercicios_trabajo", trabajo);
            x.put("series_efectivas", efectivas);
            x.put("clase", clase.name());
            clases.add(x);
        }
        var conMaterial = new TreeSet<String>();
        ctx.availableExercises().stream().filter(c -> !comp.contains(c.exerciseId()))
                .map(CandidateExercise::bodyPartCode).filter(DosisSemanalPolicy.GRUPOS_GRANDES::contains)
                .forEach(conMaterial::add);
        // Cierre REV2, fase 5: un grupo que NINGUNA sesion de la semana admite (p. ej. upper arms en FULL_BODY, tabla
        // 20.2) no es una falta de dosis sino una consecuencia de la division: se informa aparte y no marca la semana
        // como DOSIS_LIMITADA (en el barrido era el unico motivo en 487 planes de 1-3 dias). No cambia ningun plan.
        var admitidos = new TreeSet<String>();
        sesiones.stream().filter(w -> w.focus() != null).forEach(w -> admitidos.addAll(w.focus().bodyPartCodes()));
        var bajo = new ArrayList<String>();
        var noEvaluables = new ArrayList<String>();
        for (var g : conMaterial) {
            if (!admitidos.contains(g)) {
                noEvaluables.add(g);
                continue;
            }
            if (semana.getOrDefault(g, 0) < DosisSemanalPolicy.objetivoSeriesSemana(obj, nivel, g)) bajo.add(g);
        }
        long objetivoAerobico = DosisSemanalPolicy.objetivoAerobicoMinutosSemana(obj, nivel) * 60L;
        boolean aerobicoBajo = objetivoAerobico > 0 && aerobico < objetivoAerobico;
        var r = new LinkedHashMap<String, Object>();
        r.put("series_por_grupo", semana);
        r.put("grupos_bajo_objetivo", bajo);
        r.put("grupos_no_evaluables_por_division", noEvaluables);
        r.put("aerobico_trabajo_minutos", aerobico / 60);
        r.put("aerobico_objetivo_minutos", objetivoAerobico / 60);
        r.put("sesiones", clases);
        r.put("estado", !bajo.isEmpty() || aerobicoBajo ? "DOSIS_LIMITADA" : "DOSIS_OBJETIVO");
        return r;
    }
}
