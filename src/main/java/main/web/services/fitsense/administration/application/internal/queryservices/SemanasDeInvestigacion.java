package main.web.services.fitsense.administration.application.internal.queryservices;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Que semanas medidas ({@code weekly_user_metrics}) son OBSERVACIONES DEL ESTUDIO respecto a la retirada. Una sola regla,
 * verificable, para la exportacion de investigacion y para toda la analitica de administracion. No cambia ninguna
 * formula ni ninguna medicion: el cierre semanal sigue midiendo igual; aqui solo se decide que semanas se leen y como se
 * marcan.
 * <p>
 * Para un participante retirado, cada semana medida es de uno de estos tres tipos (fecha de la retirada en la zona
 * horaria de la cuenta, la misma con la que se fijan las semanas):
 * <ol>
 *   <li><b>Posterior</b>: empieza despues de la fecha local de {@code withdrawn_at}. NUNCA entra en ningun resultado.</li>
 *   <li><b>Semana de la retirada</b>: contiene la fecha local de {@code withdrawn_at}. Es INCOMPLETA (la participacion
 *       acaba a mitad de semana y la adherencia medida mezcla lo previsto despues de la retirada y, si la hay, la
 *       actividad de uso personal). Nunca es una semana valida para el analisis principal.</li>
 *   <li><b>Anterior</b>: termina antes de la fecha local de la retirada. Es valida, salvo que alguna sesion que cuenta en
 *       su medicion empezara despues de la retirada (un entrenamiento de esa semana hecho o reportado tarde): entonces
 *       tampoco es valida, porque contiene actividad posterior a la retirada.</li>
 * </ol>
 * <b>Elegible para el analisis principal</b> = no retirado, o semana anterior sin sesiones posteriores a la retirada.
 * <ul>
 *   <li><b>Indicadores agregados</b> (resumen, distribucion, tendencias, segmentos, ultima semana del listado): SOLO
 *       semanas elegibles, con cualquier politica. Un agregado no puede llevar marcas, asi que una semana incompleta o
 *       con actividad posterior nunca se mezcla con las demas.</li>
 *   <li><b>Registros por semana</b> (exportacion CSV y detalle por participante): segun
 *       {@code fitsense.research.withdrawal-week} ({@code FITSENSE_RESEARCH_WITHDRAWAL_WEEK}):
 *       <ul>
 *         <li>{@code FLAG} (por omision): las semanas no elegibles que no son posteriores (la de la retirada y, en su
 *             caso, una anterior con actividad posterior) aparecen MARCADAS ({@code primary_analysis_eligible=false}) con
 *             sus valores medidos, para auditoria y analisis de sensibilidad;</li>
 *         <li>{@code EXCLUDE}: solo aparecen las semanas elegibles. Es la opcion recomendada para el analisis principal;
 *             activarla es la decision metodologica D-B2 y no se activa aqui.</li>
 *       </ul></li>
 * </ul>
 * <b>Sesion posterior a la retirada</b> de una semana: una de las sesiones que el cierre semanal cuenta en ESA semana
 * (las que cuentan para la adherencia, de entrenamientos no reemplazados de cualquier version del plan de esa semana:
 * la misma atribucion que {@code PlanningContextFacade.fetchWeekDenominator} y
 * {@code ExecutionContextFacade.fetchCountedSessionsOf}) cuyo {@code started_at} es igual o posterior a
 * {@code withdrawn_at}. Se comparan instantes, asi que la zona horaria no altera el orden. No se cuentan sesiones de
 * otra semana, intentos desplazados ni entrenamientos reemplazados.
 */
@Component
public class SemanasDeInvestigacion {

    public enum SemanaDeRetirada { FLAG, EXCLUDE }

    /** Fecha local de la retirada; requiere el alias {@code u} (users). */
    public static final String FECHA_RETIRADA = "(u.withdrawn_at AT TIME ZONE u.timezone)::date";

    /** Verdadero si la semana {@code m} contiene la retirada; requiere {@code m} y {@code u}. */
    public static final String ES_SEMANA_DE_RETIRADA = "(u.withdrawn_at IS NOT NULL AND m.week_start_date <= "
            + FECHA_RETIRADA + " AND " + FECHA_RETIRADA + " <= m.week_end_date)";

    /** Verdadero si la semana {@code m} empieza despues de la retirada; requiere {@code m} y {@code u}. */
    public static final String ES_SEMANA_POSTERIOR = "(u.withdrawn_at IS NOT NULL AND m.week_start_date > "
            + FECHA_RETIRADA + ")";

    /**
     * Sesiones que cuentan en la medicion de la semana {@code m} y empezaron en o despues de la retirada (uso personal,
     * nunca investigacion). Misma atribucion de sesiones a semanas que el cierre semanal.
     */
    public static final String SESIONES_TRAS_RETIRADA = "(SELECT count(*) FROM workout_sessions s"
            + " JOIN planned_workouts pw ON pw.planned_workout_id = s.planned_workout_id"
            + " JOIN weekly_training_plans wp ON wp.plan_id = pw.plan_id"
            + " WHERE wp.user_id = m.user_id AND wp.week_start_date = m.week_start_date"
            + " AND pw.status <> 'REPLACED' AND s.counts_toward_adherence"
            + " AND u.withdrawn_at IS NOT NULL AND s.started_at >= u.withdrawn_at)";

    /** Verdadero si la semana {@code m} es una observacion valida para el analisis principal. */
    public static final String ELEGIBLE = "(u.withdrawn_at IS NULL OR (m.week_end_date < " + FECHA_RETIRADA
            + " AND " + SESIONES_TRAS_RETIRADA + " = 0))";

    private final SemanaDeRetirada semanaDeRetirada;

    public SemanasDeInvestigacion(@Value("${fitsense.research.withdrawal-week:FLAG}") String semanaDeRetirada) {
        try {
            this.semanaDeRetirada = SemanaDeRetirada.valueOf(semanaDeRetirada.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("fitsense.research.withdrawal-week debe ser FLAG o EXCLUDE (era "
                    + semanaDeRetirada + ")");
        }
    }

    public SemanaDeRetirada semanaDeRetirada() {
        return semanaDeRetirada;
    }

    /**
     * Condicion SQL (empieza por {@code AND}) para los INDICADORES AGREGADOS: solo semanas elegibles, con cualquier
     * politica. Requiere los alias {@code m} (weekly_user_metrics) y {@code u} (users).
     */
    public String condicionAgregados() {
        return " AND " + ELEGIBLE;
    }

    /**
     * Condicion SQL (empieza por {@code AND}) para los REGISTROS POR SEMANA (exportacion y detalle): nunca semanas
     * posteriores; con {@code EXCLUDE}, solo las elegibles. Requiere los alias {@code m} y {@code u}.
     */
    public String condicionRegistros() {
        return semanaDeRetirada == SemanaDeRetirada.EXCLUDE ? condicionAgregados() : " AND NOT " + ES_SEMANA_POSTERIOR;
    }
}
