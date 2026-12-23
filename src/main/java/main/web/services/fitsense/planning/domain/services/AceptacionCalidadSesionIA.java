package main.web.services.fitsense.planning.domain.services;

import main.web.services.fitsense.planning.domain.model.valueobjects.AdjustmentType;
import main.web.services.fitsense.planning.domain.model.valueobjects.PlanDraft;
import main.web.services.fitsense.planning.domain.model.valueobjects.PlanGenerationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * V28 · CRITERIO TECNICO DE ACEPTACION DE LAS PROPUESTAS DE LA IA (orden del 17/12/2026; causa auditada en
 * {@code docs/FitSense/modelo_sustituto/10_AUDITORIA_QINS.md}).
 * <p>
 * Con {@code PLAN-REV-2.0} el piso de duracion (V20) no rige (P-G1) y {@link CalidadDosis} solo CLASIFICA las
 * sesiones. El motor de reglas no produce sesiones {@code INSUFICIENTE} por construccion, pero la IA si puede: con
 * gpt-5.6-luna, 17 de 137 sesiones de semana 1 (2 ejercicios y 4-6 series en sesiones de 40-60 min pedidos). Este
 * criterio REUTILIZA la clasificacion de {@link CalidadDosis} (no recalcula nada) y, en modo ENFORCE, rechaza la
 * propuesta para que la IA la corrija con el reintento de siempre; si no la corrige, publica el motor de reglas.
 * <p>
 * ES UN CRITERIO TECNICO DE CALIDAD, NO UNA PRESCRIPCION: las cifras (3 ejercicios de trabajo, 6 series efectivas) son
 * las de {@link CalidadDosis}, [HP][PRO], pendientes de validacion profesional. No cambia V20, que sigue desactivado
 * con PLAN-REV-2.0, ni ningun otro validador, ni el oraculo.
 * <p>
 * DONDE NO APLICA (devuelve sin problemas):
 * <ul>
 *   <li>Fuera de la generacion con IA: el motor de reglas, la regeneracion determinista y la adaptacion no lo llaman
 *       ({@code PlanGenerationPipeline} solo lo aplica a la propuesta de la IA). En la adaptacion la IA solo puede
 *       quitar o sustituir trabajo de las sesiones senaladas: exigirle anadir ejercicios contradiria la reduccion
 *       autorizada.</li>
 *   <li>Con una politica que tiene piso de V20 (la historica): ahi la duracion minima ya la exige V20.</li>
 *   <li>Con cualquier orden de reduccion en el contexto: orden de volumen ({@code isActive}), adaptacion localizada
 *       ({@code adapta}), minutos o dias forzados, o un tipo de ajuste distinto de NONE. Mismo motivo que V20 no se
 *       aplica con orden de volumen: el volumen manda.</li>
 *   <li>Por sesion, EXCEPCION DE DISPONIBILIDAD: si el conjunto elegible ofrece al enfoque de la sesion menos de
 *       {@link CalidadDosis#MIN_EJERCICIOS} ejercicios de trabajo Y la sesion ya usa todos ellos. Ese conjunto ya
 *       excluye lo bloqueado, lo prohibido por seguridad, edad o restricciones declaradas, lo que dolio y lo que el
 *       material no permite: la sesion no puede cumplir el minimo sin saltarse una restriccion o inflar series, asi
 *       que se acepta y se registra. Si queda algun ejercicio de trabajo elegible sin usar, NO esta exenta.</li>
 * </ul>
 * FALLO CERRADO (verificacion del 17/12/2026): lo que impide evaluar (sin datos, borrador mal formado, clasificacion
 * incompleta) NO es una excepcion: se devuelve como {@link Evaluacion#noEvaluable()} y, en ENFORCE, el pipeline rechaza
 * la propuesta igual que si fuera insuficiente (y lo mismo si este criterio lanza). Asi un error interno no puede
 * dejar pasar en silencio una sesion insuficiente: en el peor caso publica el motor de reglas.
 * NO AUMENTA EL VOLUMEN ARTIFICIALMENTE: el minimo de ejercicios no se alcanza subiendo series, y el mensaje pide
 * anadir un ejercicio de trabajo del enfoque con la dosis de su clase, sin subir series ni repeticiones de los que ya
 * tiene ni alargar descansos. Los techos existentes (V4, V19, V24, V26) siguen rechazando cualquier exceso.
 */
public final class AceptacionCalidadSesionIA {

    /** Codigo del motivo de rechazo, en la misma serie que los del validador. */
    public static final String CODIGO = "V28";

    /** {@code fitsense.ai.acceptance.session-quality}. */
    public enum Modo {
        /** No evalua (por omision: no se activa en produccion hasta validarlo). */
        OFF,
        /** Evalua y registra; no rechaza. */
        OBSERVE,
        /** Rechaza la propuesta de la IA y pide su correccion con el reintento existente. */
        ENFORCE;

        /** Ante la duda NO rechaza: un valor ausente o mal escrito es OFF. */
        public static Modo parse(String valor) {
            if (valor == null || valor.isBlank()) return OFF;
            try {
                return valueOf(valor.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return OFF;
            }
        }
    }

    /**
     * Motivo con el que ENFORCE rechaza una propuesta que no se pudo verificar (fallo cerrado). Se dirige a la IA:
     * lo unico que ella puede corregir es entregar la semana completa y bien formada.
     */
    public static final String MOTIVO_NO_VERIFICABLE = CODIGO + ": no se pudo comprobar la calidad tecnica de las"
            + " sesiones de esta propuesta. Devuelve la semana completa: cada sesion con su lista de ejercicios, sin"
            + " entradas vacias y solo con ejercicios de available_exercises.";

    /**
     * @param problemas   un motivo {@value #CODIGO} por sesion insuficiente no exenta
     * @param exentas     sesiones insuficientes aceptadas por la excepcion de disponibilidad (para el registro)
     * @param noAplica    excepcion JUSTIFICADA por la que no se evalua (null si se evaluo o si no se pudo evaluar)
     * @param noEvaluable por que NO SE PUDO evaluar (null si se pudo): no es una excepcion; ENFORCE rechaza
     */
    public record Evaluacion(List<String> problemas, List<String> exentas, String noAplica, String noEvaluable) {
        static Evaluacion noAplica(String motivo) {
            return new Evaluacion(List.of(), List.of(), motivo, null);
        }

        static Evaluacion noEvaluable(String motivo) {
            return new Evaluacion(List.of(), List.of(), null, motivo);
        }

        public boolean rechaza() {
            return !problemas.isEmpty();
        }
    }

    private AceptacionCalidadSesionIA() {
    }

    /**
     * ¿Lleva el contexto alguna orden de REDUCCION? Orden de volumen negativa, adaptacion localizada, minutos o dias
     * forzados o un tipo de ajuste distinto de NONE. Con cualquiera de ellas, los criterios de aceptacion que piden
     * MAS trabajo a la IA (V28 y V29) no aplican: la reduccion autorizada manda.
     */
    static boolean ordenDeReduccion(main.web.services.fitsense.planning.domain.model.valueobjects.PlanAdjustment ajuste) {
        return ajuste != null && ((ajuste.isActive() && ajuste.targetVolumeChangePct() < 0) || ajuste.adapta()
                || ajuste.forcedSessionMinutes() != null || ajuste.forcedDaysPerWeek() != null
                || (ajuste.types() != null && ajuste.types().stream().anyMatch(t -> t != AdjustmentType.NONE)));
    }

    public static Evaluacion evaluar(PlanDraft draft, PlanGenerationContext ctx, SessionDurationEstimator estimador) {
        if (draft == null || draft.workouts() == null || ctx == null || ctx.profile() == null
                || ctx.availableExercises() == null) return Evaluacion.noEvaluable("SIN_DATOS");
        // Excepciones justificadas. La politica nunca es null en un contexto real (el constructor pone HISTORICA).
        if (ctx.policy() == null || ctx.policy().pisoV20()) return Evaluacion.noAplica("POLITICA_CON_PISO_V20");
        // Solo hay tipos de reduccion: la progresion es NONE, y entonces el volumen objetivo y los minutos o dias
        // forzados no viajan (WeeklyCycleService.toAdjustment, AdjustmentDecisionTable). Una semana de progresion SE
        // evalua, y un volumen objetivo solo exime si es una reduccion.
        if (ordenDeReduccion(ctx.adjustment())) return Evaluacion.noAplica("ORDEN_DE_REDUCCION");

        var sesiones = draft.workouts();
        if (sesiones.stream().anyMatch(w -> w == null || w.exercises() == null
                || w.exercises().stream().anyMatch(Objects::isNull)))
            return Evaluacion.noEvaluable("BORRADOR_MALFORMADO");
        @SuppressWarnings("unchecked")
        var clases = (List<Map<String, Object>>) CalidadDosis.evaluar(ctx, sesiones, estimador).get("sesiones");
        if (clases == null || clases.size() != sesiones.size() || clases.stream().anyMatch(
                c -> c == null || !(c.get("clase") instanceof String) || !(c.get("ejercicios_trabajo") instanceof Number)))
            return Evaluacion.noEvaluable("CLASIFICACION_INCOMPLETA");
        var problemas = new ArrayList<String>();
        var exentas = new ArrayList<String>();
        for (int i = 0; i < sesiones.size(); i++) {
            var clase = clases.get(i);
            if (!CalidadDosis.ClaseSesion.INSUFICIENTE.name().equals(clase.get("clase"))) continue;
            var w = sesiones.get(i);
            long elegibles = CalidadDosis.trabajoElegible(ctx, w.focus());
            long usados = ((Number) clase.get("ejercicios_trabajo")).longValue();
            if (elegibles < CalidadDosis.MIN_EJERCICIOS && usados >= elegibles) {
                exentas.add("%s: %s con %d ejercicios de trabajo elegibles para %s, todos usados (DISPONIBILIDAD)"
                        .formatted(w.scheduledDate(), clase.get("clase"), elegibles, w.focus()));
                continue;
            }
            problemas.add(("%s: el entrenamiento del %s tiene %s ejercicios de trabajo y %s series efectivas, y el"
                    + " minimo tecnico de calidad de una sesion es %d ejercicios de trabajo y %d series efectivas"
                    + " (movilidad, estiramientos y complementos no cuentan). Anade un ejercicio de trabajo del enfoque"
                    + " %s con la dosis de su clase y dentro de los techos. No subas series ni repeticiones de los que ya"
                    + " tiene ni alargues los descansos para llegar.")
                    .formatted(CODIGO, w.scheduledDate(), clase.get("ejercicios_trabajo"),
                            clase.get("series_efectivas"), CalidadDosis.MIN_EJERCICIOS,
                            CalidadDosis.MIN_SERIES_EFECTIVAS, w.focus()));
        }
        return new Evaluacion(List.copyOf(problemas), List.copyOf(exentas), null, null);
    }
}
