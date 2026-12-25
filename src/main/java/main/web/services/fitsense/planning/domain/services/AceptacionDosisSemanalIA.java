package main.web.services.fitsense.planning.domain.services;

import main.web.services.fitsense.planning.domain.model.valueobjects.PlanDraft;
import main.web.services.fitsense.planning.domain.model.valueobjects.PlanGenerationContext;
import main.web.services.fitsense.planning.domain.model.valueobjects.PlanningPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * V29 · DOSIS SEMANAL OBJETIVO DE LAS PROPUESTAS DE LA IA, CUANDO ES FACTIBLE (orden del 23/12/2026; causa en
 * {@code docs/FitSense/cierre_tecnico_integral/10_VALIDACION_INTEGRAL_SINTETICA.md} §5.2 y en
 * {@code docs/FitSense/dosis_semanal_objetivo_ia/}).
 * <p>
 * Con {@code PLAN-REV-2.0} ({@link PlanningPolicy.Duracion#DOSIS_SEMANAL}) {@code sessionMinutes} es un MAXIMO y el
 * contenido lo decide la dosis de {@link DosisSemanalPolicy}. El motor de reglas llena hasta el objetivo semanal cuando
 * el tiempo lo permite ({@code ControlVolumen}); a la propuesta de la IA, en cambio, nada se lo exige: en la etapa 1,
 * 36 de los 38 planes de generacion de gpt-5.6-luna quedaron en {@code DOSIS_LIMITADA}. Este criterio REUTILIZA la
 * evaluacion de {@link CalidadDosis} (no recalcula nada) y no cambia ningun objetivo ni techo.
 * <p>
 * FACTIBILIDAD: un grupo bajo objetivo solo se EXIGE si un TESTIGO, el borrador del motor de reglas para el mismo
 * contexto y ya aprobado por el validador completo (V1-V27), lo alcanza. El testigo prueba que el objetivo cabe en los
 * mismos dias, minutos maximos (V4), techos (V19, V24, V26), material, restricciones de seguridad y conjunto elegible.
 * Lo que el testigo tampoco alcanza no es exigible: se informa como no factible y no se rechaza. Sin testigo valido no
 * hay prueba de factibilidad y no se exige nada.
 * <p>
 * DONDE NO APLICA (devuelve sin problemas), como V28 ({@link AceptacionCalidadSesionIA}):
 * <ul>
 *   <li>Fuera de la generacion con IA: solo lo llama {@code PlanGenerationPipeline} con la propuesta de la IA.</li>
 *   <li>Con una politica sin dosis objetivo (la historica).</li>
 *   <li>Con cualquier orden de reduccion en el contexto (adaptaciones justificadas, volumen, minutos o dias
 *       forzados): la reduccion autorizada manda.</li>
 *   <li>Grupos que ninguna sesion de la propuesta admite: ya los aparta {@link CalidadDosis} como no evaluables por
 *       la division.</li>
 * </ul>
 * FALLO CERRADO: lo que impide evaluar la PROPUESTA (sin datos, borrador mal formado) es {@link Evaluacion#noEvaluable()}
 * y ENFORCE la rechaza. NO INFLA EL VOLUMEN: nunca pide pasar del objetivo, y el mensaje recuerda los techos; los
 * validadores siguen rechazando cualquier exceso.
 */
public final class AceptacionDosisSemanalIA {

    /** Codigo del motivo de rechazo, en la misma serie que los del validador. */
    public static final String CODIGO = "V29";

    /** Mismos modos que V28 y el mismo criterio ante la duda (ausente o mal escrito = OFF). */
    public static AceptacionCalidadSesionIA.Modo parse(String valor) {
        return AceptacionCalidadSesionIA.Modo.parse(valor);
    }

    public static final String MOTIVO_NO_VERIFICABLE = CODIGO + ": no se pudo comprobar la dosis semanal de esta"
            + " propuesta. Devuelve la semana completa: cada sesion con su lista de ejercicios, sin entradas vacias y"
            + " solo con ejercicios de available_exercises.";

    /**
     * @param problemas   un motivo {@value #CODIGO} por grupo o aerobico bajo objetivo y factible
     * @param exigibles   grupos (y "aerobico") bajo objetivo que el testigo alcanza
     * @param noFactibles grupos (y "aerobico") bajo objetivo que el testigo tampoco alcanza: no se exigen
     * @param noAplica    excepcion JUSTIFICADA por la que no se evalua (null si se evaluo o no se pudo)
     * @param noEvaluable por que NO SE PUDO evaluar la propuesta (null si se pudo); ENFORCE rechaza
     */
    public record Evaluacion(List<String> problemas, List<String> exigibles, List<String> noFactibles,
                             String noAplica, String noEvaluable) {
        static Evaluacion noAplica(String motivo) {
            return new Evaluacion(List.of(), List.of(), List.of(), motivo, null);
        }

        static Evaluacion noEvaluable(String motivo) {
            return new Evaluacion(List.of(), List.of(), List.of(), null, motivo);
        }

        public boolean rechaza() {
            return !problemas.isEmpty();
        }
    }

    private AceptacionDosisSemanalIA() {
    }

    /** {@link Evaluacion#noAplica()} cuando la propuesta queda bajo su objetivo y no se dio testigo: hay que buscarlo. */
    public static final String SIN_TESTIGO = "SIN_TESTIGO_FACTIBLE";

    /**
     * @param testigo borrador del motor de reglas para el MISMO contexto que ya paso el validador completo, o
     *                {@code null} si no lo hay (entonces no se exige nada)
     */
    @SuppressWarnings("unchecked")
    public static Evaluacion evaluar(PlanDraft draft, PlanGenerationContext ctx, SessionDurationEstimator estimador,
                                     PlanDraft testigo) {
        if (draft == null || draft.workouts() == null || ctx == null || ctx.profile() == null
                || ctx.availableExercises() == null) return Evaluacion.noEvaluable("SIN_DATOS");
        if (ctx.policy() == null || ctx.policy().duracion() != PlanningPolicy.Duracion.DOSIS_SEMANAL)
            return Evaluacion.noAplica("POLITICA_SIN_DOSIS_OBJETIVO");
        if (AceptacionCalidadSesionIA.ordenDeReduccion(ctx.adjustment()))
            return Evaluacion.noAplica("ORDEN_DE_REDUCCION");
        if (draft.workouts().stream().anyMatch(w -> w == null || w.exercises() == null
                || w.exercises().stream().anyMatch(Objects::isNull)))
            return Evaluacion.noEvaluable("BORRADOR_MALFORMADO");

        var dosis = CalidadDosis.evaluar(ctx, draft.workouts(), estimador);
        if (!(dosis.get("grupos_bajo_objetivo") instanceof List<?> bajoRaw)
                || !(dosis.get("series_por_grupo") instanceof Map<?, ?> seriesRaw)
                || !(dosis.get("aerobico_trabajo_minutos") instanceof Number aer)
                || !(dosis.get("aerobico_objetivo_minutos") instanceof Number aerObj))
            return Evaluacion.noEvaluable("CLASIFICACION_INCOMPLETA");
        var bajo = (List<String>) bajoRaw;
        var series = (Map<String, Integer>) seriesRaw;
        boolean aerobicoBajo = aerObj.longValue() > 0 && aer.longValue() < aerObj.longValue();
        if (bajo.isEmpty() && !aerobicoBajo) return new Evaluacion(List.of(), List.of(), List.of(), null, null);

        if (testigo == null || testigo.workouts() == null
                || testigo.workouts().stream().anyMatch(w -> w == null || w.exercises() == null))
            return Evaluacion.noAplica(SIN_TESTIGO);
        var dosisT = CalidadDosis.evaluar(ctx, testigo.workouts(), estimador);
        var seriesT = (Map<String, Integer>) dosisT.get("series_por_grupo");
        long aerT = ((Number) dosisT.get("aerobico_trabajo_minutos")).longValue();

        String obj = ctx.profile().goalType(), nivel = ctx.profile().fitnessLevel();
        var problemas = new ArrayList<String>();
        var exigibles = new ArrayList<String>();
        var noFactibles = new ArrayList<String>();
        for (var g : new TreeSet<>(bajo)) {
            int objetivo = DosisSemanalPolicy.objetivoSeriesSemana(obj, nivel, g);
            if (seriesT == null || seriesT.getOrDefault(g, 0) < objetivo) {
                noFactibles.add(g);
                continue;
            }
            exigibles.add(g);
            var enfoques = new TreeSet<String>();
            draft.workouts().stream().filter(w -> w.focus() != null && w.focus().accepts(g))
                    .forEach(w -> enfoques.add(w.scheduledDate() + " " + w.focus()));
            problemas.add(("%s: el grupo %s suma %d series directas en la semana y su objetivo semanal es %d; con estos"
                    + " dias, minutos, material y restricciones el objetivo es alcanzable. Anade trabajo directo de %s"
                    + " en las sesiones cuyo enfoque lo admite (%s) hasta llegar a %d series en la semana: un ejercicio"
                    + " de available_exercises de ese grupo o series dentro de la dosis de su clase. No pases de %d"
                    + " series del grupo por sesion ni de %d por semana, ni de constraints.max_colocaciones_dia, ni de"
                    + " los minutos de la sesion, y no quites trabajo de otros grupos.")
                    .formatted(CODIGO, g, series.getOrDefault(g, 0), objetivo, g, String.join(", ", enfoques),
                            objetivo, DosisSemanalPolicy.techoSeriesSesion(nivel),
                            DosisSemanalPolicy.techoSeriesSemana(nivel)));
        }
        if (aerobicoBajo) {
            if (aerT < aerObj.longValue()) noFactibles.add("aerobico");
            else {
                exigibles.add("aerobico");
                problemas.add(("%s: la semana suma %d minutos de trabajo aerobico (series x segundos de los ejercicios"
                        + " de cardio) y su objetivo es %d; con estos dias, minutos, material y restricciones es"
                        + " alcanzable. Anade o alarga bloques de cardio de available_exercises hasta %d minutos de"
                        + " trabajo en la semana, sin pasar de los minutos de la sesion ni de"
                        + " constraints.max_colocaciones_dia, y sin quitar el trabajo de fuerza.")
                        .formatted(CODIGO, aer.longValue(), aerObj.longValue(), aerObj.longValue()));
            }
        }
        return new Evaluacion(List.copyOf(problemas), List.copyOf(exigibles), List.copyOf(noFactibles), null, null);
    }
}
