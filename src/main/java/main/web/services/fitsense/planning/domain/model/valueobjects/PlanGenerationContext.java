package main.web.services.fitsense.planning.domain.model.valueobjects;

import main.web.services.fitsense.configuration.domain.model.valueobjects.PrescriptionParams;

import java.time.LocalDate;
import java.util.List;

/**
 * Todo lo que el generador recibe, sea la IA o el motor de reglas.
 * <p>
 * Se serializa a input_snapshot con el formato exacto de 19.1: si un plan se
 * cuestiona meses despues, esta estructura es la evidencia de con que datos se
 * produjo, y permite reproducir la generacion.
 */
public record PlanGenerationContext(
        Long userId,
        short weekNumber,
        LocalDate weekStartDate,
        LocalDate weekEndDate,
        PlanningProfile profile,
        PlanAdjustment adjustment,
        PreviousWeekSummary previousWeek,
        List<CandidateExercise> availableExercises,
        SafetyProfile safety,
        PrescriptionParams prescription,
        /**
         * Version de la politica de planificacion (generacion y validacion). Nunca null: el constructor de diez
         * argumentos, el de toda la base anterior, la fija en {@link PlanningPolicy#HISTORICA}. NO viaja en
         * input_snapshot (que tiene su propio DTO): solo cambia el contrato de la IA si la version activa V4-C.
         */
        PlanningPolicy policy
) {
    public PlanGenerationContext {
        if (policy == null) policy = PlanningPolicy.HISTORICA;
    }

    /** El de siempre: politica historica. */
    public PlanGenerationContext(Long userId, short weekNumber, LocalDate weekStartDate, LocalDate weekEndDate,
                                 PlanningProfile profile, PlanAdjustment adjustment, PreviousWeekSummary previousWeek,
                                 List<CandidateExercise> availableExercises, SafetyProfile safety,
                                 PrescriptionParams prescription) {
        this(userId, weekNumber, weekStartDate, weekEndDate, profile, adjustment, previousWeek, availableExercises,
                safety, prescription, PlanningPolicy.HISTORICA);
    }

    /** Copia con otra politica (mismo contenido). */
    public PlanGenerationContext conPolitica(PlanningPolicy otra) {
        return new PlanGenerationContext(userId, weekNumber, weekStartDate, weekEndDate, profile, adjustment,
                previousWeek, availableExercises, safety, prescription, otra);
    }

    /**
     * GEN-IN-1.1 (V18, principios P-1.0): input_snapshot suma principles_version,
     * user.equipment_codes y available_exercises[].prescription_type, y cambia
     * constraints.rep_range (por objetivo) por constraints.rep_limits (amplio).
     * <p>
     * GEN-IN-1.2 (principios P-1.1): previous_week pasa de una lista plana de lo
     * prescrito a workouts[] por dia, con RPE de la sesion, y exercises[] con lo
     * prescrito y lo hecho (actual_*, completion_pct, exercise_status,
     * skip_reason).
     * <p>
     * P-1.2 no cambia el formato: solo el texto de principios y V11.
     * <p>
     * GEN-IN-1.3 (migracion V20): constraints suma min_session_minutes y
     * max_rest_seconds, y rep_limits suma min_reps_by_body_part.
     * <p>
     * GEN-IN-1.4: suggested_split (fecha y enfoque por sesion) y target_muscle en
     * cada ejercicio; days_per_week ya viene con el tope por nivel.
     * <p>
     * GEN-IN-1.5: reduce_volume_caps y min_reps_for_level en constraints.
     * <p>
     * GEN-IN-1.8: cada suggested_split suma body_parts, min_body_parts y
     * max_per_body_part (las cuotas de V15, ya calculadas).
     * <p>
     * GEN-IN-1.7: constraints suma target_reps, target_sets y
     * min_exercises_per_session.
     * <p>
     * GEN-IN-1.6: min_reps calculado en cada available_exercise (zona y nivel,
     * lo mismo que verifica V16); constraints.rep_limits pasa a max_reps y se
     * retira min_reps_for_level; se suma prompt_version.
     * <p>
     * GEN-IN-1.9: cada available_exercise suma movement_pattern (V26, Step 3A).
     * Es un campo ANADIDO: nada se quita ni cambia de nombre, asi que un lector
     * de GEN-IN-1.8 sigue entendiendo un snapshot 1.9 y al contrario. Sube la
     * version porque el VALIDADOR lo usa para la cobertura de los cuatro slots
     * de 4C, y el contrato de input_snapshot es que una validacion se pueda
     * reproducir meses despues con lo que el snapshot guarda.
     * <p>
     * NO sube principles_version ni prompt_version: el texto que recibe la IA no
     * cambia. Consecuencia conocida y aceptada: la IA ve el dato pero no una
     * instruccion de cubrir los cuatro slots, asi que la cobertura al primer
     * intento queda al azar y es el mensaje de rechazo del reintento el que se
     * la ensena. Cambiar eso exige subir P-1.2, que esta congelado.
     * <p>
     * Los snapshots antiguos siguen siendo legibles con su version.
     * <p>
     * GEN-IN-1.10 (P-1.3, 16/10/2026): cada available_exercise suma slot y
     * clase_dosis, y constraints suma dosis_por_clase, max_colocaciones_dia,
     * minutos_utiles_dia y slots_exigibles. Todo sale de MvpDosePolicy y de
     * SlotCoveragePolicy; ningun numero se escribe a mano en el contrato.
     * <p>
     * Esta version SI sube principles_version y prompt_version, y cierra lo que
     * el parrafo de 1.9 dejo declarado: la IA pasa a recibir una instruccion
     * sobre esos campos. La decision se tomo con la medicion del plan 15
     * delante -36, 12 y 30 incumplimientos en tres intentos, y los 11 del
     * intento 2 todos de inversion estructural/relleno- y la aprobaron Juan el
     * 16/10 y Daniel ese mismo dia.
     * <p>
     * Campos ANADIDOS otra vez: nada se quita ni cambia de nombre. Pero la
     * compatibilidad en las dos direcciones NO se da por supuesta, que es lo
     * que esta clase afirmo en 1.9 sin probarlo: la fijan las dos pruebas de
     * {@code PlanInputSnapshotDosisTest}, una por direccion.
     * <p>
     * Solo con GAIN_MUSCLE llevan valor. Con los otros cuatro objetivos los
     * campos viajan en null, porque el ObjectMapper de JsonSupport no tiene
     * NON_NULL configurado: el CONTRATO cambia para los cinco, aunque la
     * instruccion solo aparezca en uno.
     * <p>
     * GEN-IN-1.12 (24/10/2026): mas corto sin quitar ningun ejercicio. Las
     * dosis por capacidad viajan una vez, en {@code capacidades.dosis}, y cada
     * ejercicio cita sus codigos; los campos nulos de cada ejercicio ya no se
     * envian; {@code capacidades.candidatos_escasos} lista las principales con
     * pocos candidatos. El prompt de GENERAL_FITNESS en gimnasio bajaba de
     * 466 000 caracteres.
     * <p>
     * GEN-IN-1.13 (26/10/2026): {@code slot} viaja tambien en los objetivos por
     * capacidades que exigen los slots de 4C (INCREASE_STRENGTH, GENERAL_FITNESS).
     * <p>
     * GEN-IN-1.14 (16/12/2026): minimizacion M1. {@code user.goal_text} y
     * {@code user.health_notes} (texto libre del participante) dejan de viajar.
     * El objetivo llega solo como {@code user.goal_type}. Ningun otro campo
     * cambia; la lista cerrada de claves esta en {@code AiInputAllowlist}.
     */
    public static final String SCHEMA_VERSION = "GEN-IN-1.14";

    /**
     * Dificultad maxima efectiva: la del perfil, salvo que el ajuste ordene
     * LOWER_DIFFICULTY, que baja un nivel con piso en 1 (20.5).
     */
    public int effectiveMaxDifficulty() {
        if (adjustment != null && adjustment.maxDifficultyLevel() != null)
            return Math.max(1, adjustment.maxDifficultyLevel());
        return profile.maxDifficultyLevel();
    }

    /** Tope de sesiones de fuerza por semana segun nivel (division semanal, P3). */
    public static final int MAX_SESSIONS_BEGINNER =
            main.web.services.fitsense.shared.domain.model.valueobjects.FrecuenciaSemanal.TOPE_PRINCIPIANTE;
    public static final int MAX_SESSIONS_OTHERS =
            main.web.services.fitsense.shared.domain.model.valueobjects.FrecuenciaSemanal.TOPE_RESTO;

    /**
     * Sesiones de la semana: las del perfil (o las forzadas por REDUCE_DAYS),
     * con tope por nivel. ACSM 2009 recomienda 2-3 dias para principiantes y
     * nadie recibe 7 dias de fuerza sin descanso. Una principiante que marca 6
     * dias recibe 4; la adherencia se mide contra lo planificado, asi que no la
     * penaliza.
     */
    public int effectiveDaysPerWeek() {
        int requested = adjustment != null && adjustment.forcedDaysPerWeek() != null
                ? adjustment.forcedDaysPerWeek() : profile.daysPerWeek();
        return main.web.services.fitsense.shared.domain.model.valueobjects.FrecuenciaSemanal
                .conTope(requested, profile.fitnessLevel());
    }

    /** Division sugerida para la semana, igual para IA, motor de reglas y validador. */
    public java.util.List<main.web.services.fitsense.planning.domain.services.WeeklySplitPlanner.PlannedSession>
    suggestedSplit() {
        int sessions = Math.min(effectiveDaysPerWeek(), profile.availableDays().size());
        return main.web.services.fitsense.planning.domain.services.WeeklySplitPlanner.plan(
                weekStartDate, profile.availableDays(), sessions, weekNumber, sinTraccionReal());
    }

    /**
     * P-G3 (rediseno R/R'): con la politica que lo activa, ¿falta el patron de traccion (HORIZONTAL_PULL o
     * VERTICAL_PULL) en el conjunto elegible? Entonces la division no crea sesiones PULL sin traccion. Con la
     * politica historica, siempre false: la division no cambia.
     */
    public boolean sinTraccionReal() {
        if (policy == null || !policy.pullReal() || availableExercises == null) return false;
        return availableExercises.stream().noneMatch(c -> MandatorySlot.of(c).filter(s -> s == MandatorySlot.UPPER_PULL)
                .isPresent());
    }

    public int effectiveSessionMinutes() {
        if (adjustment != null && adjustment.forcedSessionMinutes() != null)
            return adjustment.forcedSessionMinutes();
        return profile.sessionMinutes();
    }
}