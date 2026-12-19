package main.web.services.fitsense.planning.infrastructure.generation.ai;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * M3 (16/12/2026): LISTA CERRADA de las claves JSON que pueden viajar al
 * proveedor de IA dentro de los datos de entrada, en generacion
 * ({@link PlanInputSnapshot}, GEN-IN-1.14) y en adaptacion
 * ({@link SessionFixInputSnapshot}, FIX-IN-1.1).
 * <p>
 * Notacion: {@code a.b} es la clave {@code b} dentro del objeto {@code a};
 * {@code a[]} recorre los elementos de la lista {@code a}; {@code a.*} es un
 * mapa cuyas claves son codigos del sistema (capacidades, grupos musculares),
 * nunca texto del participante.
 * <p>
 * POR QUE EXISTE. El texto libre del perfil ({@code goal_text},
 * {@code health_notes}) dejo de viajar en M1. Esta lista evita que vuelva por
 * accidente: un campo nuevo en un record, un {@code @JsonProperty} renombrado
 * o un mapa con claves inesperadas hacen que {@link #exigir} lance ANTES de
 * enviar nada. En generacion, ese error lo recoge el pipeline como
 * {@code IA_ERROR_INESPERADO} y la semana la hace el motor de reglas; en
 * adaptacion sigue el contrato R-1 de errores inesperados (el ciclo semanal lo
 * captura, no publica y lo reintenta en el siguiente ciclo). Es un defecto de
 * programacion que AiInputAllowlistTest detecta antes de desplegar. Nunca se
 * envia una entrada no revisada.
 * <p>
 * Anadir una clave aqui es una decision de privacidad, no de estilo: exige
 * comprobar que su valor no puede contener texto escrito por el participante,
 * subir la version del esquema y actualizar AiInputAllowlistTest.
 */
public final class AiInputAllowlist {

    /** Claves que NUNCA pueden aparecer, a cualquier profundidad. Doble cerrojo sobre M1. */
    public static final Set<String> CLAVES_PROHIBIDAS = Set.of(
            "goal_text", "health_notes", "goalText", "healthNotes",
            "email", "first_name", "last_name", "full_name", "phone", "user_id", "userId");

    /** Generacion: {@link PlanInputSnapshot} serializado por JsonSupport. */
    public static final Set<String> GENERACION = Set.of(
            "adjustment",
            "adjustment.distribution_hint",
            "adjustment.dominant_skip_reason",
            "adjustment.load_change_pct",
            "adjustment.max_difficulty_level",
            "adjustment.reason",
            "adjustment.target_volume",
            "adjustment.target_volume_change_pct",
            "adjustment.target_volume_max",
            "adjustment.target_volume_min",
            "adjustment.types",
            "available_exercises",
            "available_exercises[].body_part",
            "available_exercises[].clase_dosis",
            "available_exercises[].difficulty",
            "available_exercises[].dosis",
            "available_exercises[].equipment",
            "available_exercises[].exercise_id",
            "available_exercises[].min_reps",
            "available_exercises[].movement_pattern",
            "available_exercises[].name",
            "available_exercises[].prescription_type",
            "available_exercises[].slot",
            "available_exercises[].target_muscle",
            "constraints",
            "constraints.available_days",
            "constraints.capacidades",
            "constraints.capacidades.candidatos_escasos",
            "constraints.capacidades.candidatos_escasos.*",
            "constraints.capacidades.dosis",
            "constraints.capacidades.dosis[].capacidad",
            "constraints.capacidades.dosis[].codigo",
            "constraints.capacidades.dosis[].descanso_segundos",
            "constraints.capacidades.dosis[].reps",
            "constraints.capacidades.dosis[].segundos",
            "constraints.capacidades.dosis[].series",
            "constraints.capacidades.dosis[].series_max",
            "constraints.capacidades.no_factibles",
            "constraints.capacidades.no_factibles.*",
            "constraints.capacidades.principales",
            "constraints.capacidades.principales_factibles",
            "constraints.capacidades.secundarias",
            "constraints.capacidades.version",
            "constraints.days_per_week",
            "constraints.dosis_por_clase",
            "constraints.dosis_por_clase[].clase",
            "constraints.dosis_por_clase[].coste_minutos",
            "constraints.dosis_por_clase[].descanso_segundos",
            "constraints.dosis_por_clase[].reps",
            "constraints.dosis_por_clase[].series",
            "constraints.dosis_por_clase[].series_max",
            "constraints.max_colocaciones_dia",
            "constraints.max_difficulty_level",
            "constraints.max_reps",
            "constraints.max_rest_seconds",
            "constraints.max_session_seconds",
            "constraints.min_exercises_per_session",
            "constraints.min_session_minutes",
            "constraints.minutos_utiles_dia",
            "constraints.reduce_volume_caps",
            "constraints.reduce_volume_caps[].exercise_id",
            "constraints.reduce_volume_caps[].max_reps",
            "constraints.reduce_volume_caps[].max_sets",
            "constraints.reduce_volume_caps[].reason",
            "constraints.session_minutes",
            "constraints.slots_exigibles",
            "constraints.suggested_split",
            "constraints.suggested_split[].body_parts",
            "constraints.suggested_split[].focus_code",
            "constraints.suggested_split[].max_per_body_part",
            "constraints.suggested_split[].min_body_parts",
            "constraints.suggested_split[].scheduled_date",
            "constraints.target_reps",
            "constraints.target_sets",
            "constraints.training_location",
            "constraints.week_end_date",
            "constraints.week_number",
            "constraints.week_start_date",
            "previous_week",
            "previous_week.average_session_rpe",
            "previous_week.body_part_distribution",
            "previous_week.body_part_distribution.*",
            "previous_week.total_volume",
            "previous_week.weighted_adherence_pct",
            "previous_week.workouts",
            "previous_week.workouts[].completion_pct",
            "previous_week.workouts[].exercises",
            "previous_week.workouts[].exercises[].actual_duration_seconds",
            "previous_week.workouts[].exercises[].actual_load_kg",
            "previous_week.workouts[].exercises[].actual_reps_total",
            "previous_week.workouts[].exercises[].actual_sets",
            "previous_week.workouts[].exercises[].completion_pct",
            "previous_week.workouts[].exercises[].exercise_id",
            "previous_week.workouts[].exercises[].exercise_status",
            "previous_week.workouts[].exercises[].name",
            "previous_week.workouts[].exercises[].planned_duration_seconds",
            "previous_week.workouts[].exercises[].planned_reps",
            "previous_week.workouts[].exercises[].planned_sets",
            "previous_week.workouts[].exercises[].prescription_type",
            "previous_week.workouts[].exercises[].skip_reason",
            "previous_week.workouts[].focus_code",
            "previous_week.workouts[].recorded",
            "previous_week.workouts[].scheduled_date",
            "previous_week.workouts[].session_rpe",
            "previous_week.workouts[].skip_reason",
            "previous_week.workouts[].workout_status",
            "principles_version",
            "prompt_version",
            "safety_notes",
            "schema_version",
            "user",
            "user.age",
            "user.biological_sex",
            "user.equipment_codes",
            "user.fitness_level",
            "user.goal_type",
            "user.height_cm",
            "user.target_weight_kg",
            "user.weight_kg");

    /** Adaptacion: {@link SessionFixInputSnapshot} serializado por JsonSupport. */
    public static final Set<String> ADAPTACION = Set.of(
            "available_exercises",
            "available_exercises[].body_part",
            "available_exercises[].clase_dosis",
            "available_exercises[].difficulty",
            "available_exercises[].dosis",
            "available_exercises[].equipment",
            "available_exercises[].exercise_id",
            "available_exercises[].min_reps",
            "available_exercises[].movement_pattern",
            "available_exercises[].name",
            "available_exercises[].prescription_type",
            "available_exercises[].slot",
            "available_exercises[].target_muscle",
            "constraints",
            "constraints.available_days",
            "constraints.dosis_por_clase",
            "constraints.dosis_por_clase[].clase",
            "constraints.dosis_por_clase[].coste_minutos",
            "constraints.dosis_por_clase[].descanso_segundos",
            "constraints.dosis_por_clase[].reps",
            "constraints.dosis_por_clase[].series",
            "constraints.dosis_por_clase[].series_max",
            "constraints.max_colocaciones_dia",
            "constraints.max_difficulty_level",
            "constraints.max_reps",
            "constraints.max_rest_seconds",
            "constraints.max_session_seconds",
            "constraints.min_exercises_per_session",
            "constraints.min_session_minutes",
            "constraints.minutos_utiles_dia",
            "constraints.session_minutes",
            "constraints.target_reps",
            "constraints.target_sets",
            "constraints.training_location",
            "constraints.week_end_date",
            "constraints.week_number",
            "constraints.week_start_date",
            "principles_version",
            "prompt_version",
            "safety_notes",
            "schema_version",
            "user",
            "user.age",
            "user.biological_sex",
            "user.equipment_codes",
            "user.fitness_level",
            "user.goal_type",
            "user.height_cm",
            "user.target_weight_kg",
            "user.weight_kg");

    /** Las claves de texto libre del perfil que viajaban hasta GEN-IN-1.13 / FIX-IN-1.0. */
    static final Set<String> TEXTO_LIBRE_DEL_PERFIL = Set.of("goal_text", "health_notes");

    private static final ObjectMapper LECTOR = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            // 72.50 sigue siendo 72.50: depurar un snapshot no debe cambiar ningun numero.
            .setNodeFactory(JsonNodeFactory.withExactBigDecimals(true));

    private AiInputAllowlist() {
    }

    /**
     * Comprueba que {@code json} solo contiene rutas de {@code permitidas} y
     * ninguna clave de {@link #CLAVES_PROHIBIDAS}.
     *
     * @throws IllegalStateException con las RUTAS fuera de la lista, nunca con
     *         sus valores: el mensaje acaba en los logs.
     */
    public static void exigir(String json, Set<String> permitidas) {
        var fuera = rutasNoPermitidas(json, permitidas);
        if (!fuera.isEmpty()) {
            throw new IllegalStateException(
                    "Entrada para la IA con claves fuera de la lista permitida (no se envia): " + fuera);
        }
    }

    /** Las rutas de {@code json} que no estan en {@code permitidas} o que usan una clave prohibida. */
    public static List<String> rutasNoPermitidas(String json, Set<String> permitidas) {
        JsonNode raiz;
        try {
            raiz = LECTOR.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException("La entrada para la IA no es JSON valido; no se envia.");
        }
        var fuera = new ArrayList<String>();
        recorrer(raiz, "", permitidas, fuera);
        return fuera;
    }

    /**
     * M1: un {@code input_snapshot} GUARDADO antes de GEN-IN-1.14 todavia lleva {@code goal_text} y
     * {@code health_notes}. Quien lo copie a una fila NUEVA (la reparacion de seguridad crea una version nueva del
     * plan con el snapshot de la anterior) debe pasarlo por aqui: se quitan esas dos claves, a cualquier
     * profundidad, y todo lo demas queda igual. Si no las tiene, devuelve la MISMA cadena.
     * <p>
     * Ningun validador ni el motor de reglas lee esas claves (TrainingPlanController solo lee
     * {@code user.fitness_level}), asi que quitarlas no cambia ninguna decision.
     */
    public static String sinTextoLibreDelPerfil(String snapshotJson) {
        if (snapshotJson == null
                || TEXTO_LIBRE_DEL_PERFIL.stream().noneMatch(k -> snapshotJson.contains("\"" + k + "\"")))
            return snapshotJson;
        try {
            var raiz = LECTOR.readTree(snapshotJson);
            return quitar(raiz) ? LECTOR.writeValueAsString(raiz) : snapshotJson;
        } catch (Exception e) {
            // Sin poder leerlo no se puede depurar, y copiarlo tal cual seria copiar el texto libre.
            throw new IllegalStateException("No se pudo depurar el input_snapshot anterior; no se copia.");
        }
    }

    private static boolean quitar(JsonNode nodo) {
        boolean quitado = false;
        if (nodo instanceof ObjectNode objeto) {
            for (var clave : TEXTO_LIBRE_DEL_PERFIL) quitado |= objeto.remove(clave) != null;
            for (var hijo : objeto) quitado |= quitar(hijo);
        } else if (nodo.isArray()) {
            for (var hijo : nodo) quitado |= quitar(hijo);
        }
        return quitado;
    }

    private static void recorrer(JsonNode nodo, String ruta, Set<String> permitidas, List<String> fuera) {
        if (nodo.isArray()) {
            for (var elemento : nodo) {
                recorrer(elemento, ruta + "[]", permitidas, fuera);
            }
            return;
        }
        if (!nodo.isObject()) {
            return;
        }
        var comodin = ruta + ".*";
        var esMapa = permitidas.contains(comodin);
        var campos = nodo.fields();
        while (campos.hasNext()) {
            var campo = campos.next();
            var clave = campo.getKey();
            if (CLAVES_PROHIBIDAS.contains(clave)) {
                fuera.add(ruta.isEmpty() ? clave : ruta + "." + clave);
                continue;
            }
            var hija = esMapa ? comodin : (ruta.isEmpty() ? clave : ruta + "." + clave);
            if (!esMapa && !permitidas.contains(hija)) {
                fuera.add(hija);
                continue;
            }
            recorrer(campo.getValue(), hija, permitidas, fuera);
        }
    }
}
