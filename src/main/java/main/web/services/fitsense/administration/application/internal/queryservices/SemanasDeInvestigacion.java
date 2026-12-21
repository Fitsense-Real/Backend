package main.web.services.fitsense.administration.application.internal.queryservices;

import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService;
import main.web.services.fitsense.iam.application.internal.consent.DocumentosLegales;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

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
 * <p>
 * <b>D6 · reconsentimiento</b> (B13). Cada semana lleva la version del consentimiento informado que la persona tenia
 * aceptada al final de esa semana ({@link #versionEnSemana()}) y si tenia un reconsentimiento PENDIENTE al empezarla
 * ({@link #reconsentimientoPendiente()}): una version marcada con {@code reconsent-required} ya vigente ese dia y sin
 * aceptar antes de ese dia (la semana en que se acepta cuenta como pendiente, igual que la de la retirada). Solo las
 * versiones marcadas cuentan: un cambio editorial no marca nada. Que se haga con esas semanas es la decision
 * academica D6 (datos entre la version nueva y la aceptacion) y se elige con {@code fitsense.research.reconsent-pending-week}
 * ({@code FITSENSE_RESEARCH_RECONSENT_PENDING_WEEK}):
 * <ul>
 *   <li>{@code IGNORE} (por omision): solo se informa ({@code reconsent_pending}); la elegibilidad no cambia;</li>
 *   <li>{@code FLAG}: las semanas pendientes no son elegibles (aparecen marcadas en los registros);</li>
 *   <li>{@code EXCLUDE}: tampoco aparecen en los registros.</li>
 * </ul>
 * La linea temporal de versiones sale de {@code fitsense.legal-documents}: no hace falta una migracion.
 */
@Component
public class SemanasDeInvestigacion {

    public enum SemanaDeRetirada { FLAG, EXCLUDE }

    /** D6: que se hace con una semana con el reconsentimiento pendiente (decision academica pendiente). */
    public enum SemanaConReconsentimiento { IGNORE, FLAG, EXCLUDE }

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
    private final SemanaConReconsentimiento semanaConReconsentimiento;
    /** Condicion SQL del reconsentimiento pendiente, fijada al arrancar con la linea temporal de versiones. */
    private final String pendiente;

    /** Sin documentos ni politica de reconsentimiento (pruebas unitarias). */
    public SemanasDeInvestigacion(String semanaDeRetirada) {
        this(semanaDeRetirada, "IGNORE", null);
    }

    @Autowired
    public SemanasDeInvestigacion(@Value("${fitsense.research.withdrawal-week:FLAG}") String semanaDeRetirada,
                                  @Value("${fitsense.research.reconsent-pending-week:IGNORE}") String reconsentimiento,
                                  DocumentosLegales documentos) {
        try {
            this.semanaDeRetirada = SemanaDeRetirada.valueOf(semanaDeRetirada.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("fitsense.research.withdrawal-week debe ser FLAG o EXCLUDE (era "
                    + semanaDeRetirada + ")");
        }
        try {
            this.semanaConReconsentimiento = SemanaConReconsentimiento.valueOf(
                    reconsentimiento.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("fitsense.research.reconsent-pending-week debe ser IGNORE, FLAG o EXCLUDE"
                    + " (era " + reconsentimiento + ")");
        }
        this.pendiente = condicionPendiente(documentos == null ? List.of()
                : documentos.publicados(ConsentimientoService.Tipo.STUDY_PARTICIPATION));
    }

    /**
     * La condicion SQL "reconsentimiento pendiente al empezar la semana {@code m}" para esta linea temporal. Las
     * versiones y fechas vienen de la configuracion validada (no de una peticion); aun asi se escapan como literales.
     * Requiere los alias {@code m} y {@code u}.
     */
    static String condicionPendiente(List<DocumentosLegales.Documento> publicados) {
        var marcadas = publicados.stream().filter(DocumentosLegales.Documento::isReconsentRequired).toList();
        if (marcadas.isEmpty()) return "FALSE";
        String validas = ConsentimientoService.EVIDENCIAS_VALIDAS.stream().sorted().map(SemanasDeInvestigacion::texto)
                .collect(Collectors.joining(", "));
        String linea = publicados.stream().map(d -> "(" + texto(d.getVersion().trim()) + ", DATE "
                + texto(d.getEffectiveFrom().toString()) + ")").collect(Collectors.joining(", "));
        String desdes = marcadas.stream().map(d -> "(DATE " + texto(d.getEffectiveFrom().toString()) + ")")
                .collect(Collectors.joining(", "));
        String antesDeLaSemana = "(%s.granted_at AT TIME ZONE u.timezone)::date < m.week_start_date";
        return "(EXISTS (SELECT 1 FROM user_consents c0 WHERE c0.user_id = m.user_id"
                + " AND c0.consent_type = 'STUDY_PARTICIPATION' AND c0.affirmative_action IN (" + validas + ")"
                + " AND " + antesDeLaSemana.formatted("c0") + ")"
                + " AND EXISTS (SELECT 1 FROM (VALUES " + desdes + ") AS r(desde) WHERE r.desde <= m.week_start_date"
                + " AND NOT EXISTS (SELECT 1 FROM user_consents c JOIN (VALUES " + linea + ") AS t(version, desde)"
                + " ON t.version = c.document_version WHERE c.user_id = m.user_id"
                + " AND c.consent_type = 'STUDY_PARTICIPATION' AND c.affirmative_action IN (" + validas + ")"
                + " AND t.desde >= r.desde AND " + antesDeLaSemana.formatted("c") + ")))";
    }

    private static String texto(String s) {
        return "'" + s.replace("'", "''") + "'";
    }

    public SemanaConReconsentimiento semanaConReconsentimiento() {
        return semanaConReconsentimiento;
    }

    /** D6: la version del consentimiento informado aceptada al final de la semana {@code m} (alias {@code m}, {@code u}). */
    public String versionEnSemana() {
        return "(SELECT c.document_version FROM user_consents c WHERE c.user_id = m.user_id"
                + " AND c.consent_type = 'STUDY_PARTICIPATION'"
                + " AND (c.granted_at AT TIME ZONE u.timezone)::date <= m.week_end_date"
                + " ORDER BY c.granted_at DESC, c.consent_id DESC LIMIT 1)";
    }

    /** D6: verdadero si la semana {@code m} empezo con un reconsentimiento pendiente (alias {@code m}, {@code u}). */
    public String reconsentimientoPendiente() {
        return pendiente;
    }

    /**
     * Elegible para el analisis principal: la regla de la retirada ({@link #ELEGIBLE}) y, con la politica de
     * reconsentimiento FLAG o EXCLUDE, sin reconsentimiento pendiente. Con IGNORE (por omision) es {@link #ELEGIBLE}.
     */
    public String elegible() {
        return semanaConReconsentimiento == SemanaConReconsentimiento.IGNORE || "FALSE".equals(pendiente) ? ELEGIBLE
                : "(" + ELEGIBLE + " AND NOT " + pendiente + ")";
    }

    public SemanaDeRetirada semanaDeRetirada() {
        return semanaDeRetirada;
    }

    /**
     * Condicion SQL (empieza por {@code AND}) para los INDICADORES AGREGADOS: solo semanas elegibles, con cualquier
     * politica. Requiere los alias {@code m} (weekly_user_metrics) y {@code u} (users).
     */
    public String condicionAgregados() {
        return " AND " + elegible();
    }

    /**
     * Condicion SQL (empieza por {@code AND}) para los REGISTROS POR SEMANA (exportacion y detalle): nunca semanas
     * posteriores; con {@code EXCLUDE}, solo las elegibles. Requiere los alias {@code m} y {@code u}.
     */
    public String condicionRegistros() {
        String retirada = semanaDeRetirada == SemanaDeRetirada.EXCLUDE ? " AND " + ELEGIBLE
                : " AND NOT " + ES_SEMANA_POSTERIOR;
        return semanaConReconsentimiento == SemanaConReconsentimiento.EXCLUDE && !"FALSE".equals(pendiente)
                ? retirada + " AND NOT " + pendiente : retirada;
    }
}
