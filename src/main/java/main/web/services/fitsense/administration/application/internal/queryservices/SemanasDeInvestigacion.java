package main.web.services.fitsense.administration.application.internal.queryservices;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Que semanas medidas ({@code weekly_user_metrics}) forman parte de los RESULTADOS DEL ESTUDIO respecto a la retirada.
 * Lo usan la exportacion de investigacion y la analitica de administracion, para que una misma regla, verificable,
 * decida en todas partes. No cambia ninguna formula ni ninguna medicion: solo que semanas se leen.
 * <ul>
 *   <li><b>Semanas posteriores a la retirada</b> (empiezan despues de la fecha local de {@code withdrawn_at}): NUNCA
 *       entran. Regla adoptada: ninguna actividad posterior a la retirada en los resultados.</li>
 *   <li><b>Semana de la retirada</b> (contiene la fecha local de {@code withdrawn_at}): depende de
 *       {@code fitsense.research.withdrawal-week} ({@code FITSENSE_RESEARCH_WITHDRAWAL_WEEK}):
 *       <ul>
 *         <li>{@code FLAG} (por omision): se conserva, marcada como semana de retirada (incompleta), con el numero de
 *             sesiones iniciadas despues de la retirada, para que el analisis la trate como decida la metodologia;</li>
 *         <li>{@code EXCLUDE}: no entra. Activarlo es una decision metodologica pendiente: no se activa aqui.</li>
 *       </ul></li>
 * </ul>
 * La fecha de la retirada se toma en la zona horaria de la cuenta, la misma en la que se fijan las semanas.
 */
@Component
public class SemanasDeInvestigacion {

    public enum SemanaDeRetirada { FLAG, EXCLUDE }

    /** Fecha local de la retirada; requiere los alias {@code u} (users). */
    public static final String FECHA_RETIRADA = "(u.withdrawn_at AT TIME ZONE u.timezone)::date";

    /** Verdadero si la semana {@code m} contiene la retirada; requiere {@code m} y {@code u}. */
    public static final String ES_SEMANA_DE_RETIRADA = "(u.withdrawn_at IS NOT NULL AND m.week_start_date <= "
            + FECHA_RETIRADA + " AND " + FECHA_RETIRADA + " <= m.week_end_date)";

    /** Sesiones de la semana {@code m} iniciadas despues de la retirada (uso personal, nunca investigacion). */
    public static final String SESIONES_TRAS_RETIRADA = "(SELECT count(*) FROM workout_sessions s"
            + " WHERE s.user_id = m.user_id AND s.plan_id = m.plan_id AND u.withdrawn_at IS NOT NULL"
            + " AND s.started_at >= u.withdrawn_at)";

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
     * Condicion SQL (empieza por {@code AND}) que deja solo las semanas de investigacion. Requiere los alias {@code m}
     * (weekly_user_metrics) y {@code u} (users).
     */
    public String condicion() {
        String sinPosteriores = " AND (u.withdrawn_at IS NULL OR m.week_start_date <= " + FECHA_RETIRADA + ")";
        return semanaDeRetirada == SemanaDeRetirada.EXCLUDE
                ? sinPosteriores + " AND NOT " + ES_SEMANA_DE_RETIRADA
                : sinPosteriores;
    }
}
