package main.web.services.fitsense.administration.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import main.web.services.fitsense.administration.application.internal.queryservices.SemanasDeInvestigacion;
import main.web.services.fitsense.administration.infrastructure.audit.AdminAudit;
import main.web.services.fitsense.iam.infrastructure.authorization.sfs.model.UserDetailsImpl;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * B5.3 (P1-05, P1-09): EXPORTACION SEUDONIMIZADA para el analisis de las 12 semanas, de SOLO LECTURA (transaccion
 * {@code readOnly}: no modifica ningun registro operativo). Una fila por participante y semana medida:
 * <ul>
 *   <li>identidad: solo {@code participant_code} (P-xxx) y el estado en el estudio; nunca correo, nombre, fecha de
 *       nacimiento, notas de salud ni el id interno;</li>
 *   <li>semana: las columnas de {@code weekly_user_metrics} tal como estan (las formulas no cambian), su
 *       {@code calculation_version} y {@code calculated_at} (fecha del PRIMER calculo, ADHERENCIA.md);</li>
 *   <li>el plan medido: su origen ({@code AI}, {@code RULE_ENGINE}, {@code CONSERVED}) y su version.</li>
 * </ul>
 * Solo participantes ({@code is_study_participant}) que no sean cuentas SINTETICAS ({@code CuentasSinteticas}, correo
 * {@code @*.invalid} por omision: pruebas del equipo); los retirados se incluyen con {@code study_status=WITHDRAWN}
 * porque que hacer con sus datos previos es una decision pendiente (P-2 / D-B3).
 * <p>
 * <b>Retirada</b> ({@link SemanasDeInvestigacion}): las semanas posteriores a la retirada NUNCA se exportan. Cada fila
 * dice si es la semana de la retirada ({@code withdrawal_week}), cuantas sesiones de su medicion empezaron tras la
 * retirada ({@code post_withdrawal_sessions}) y si es una observacion valida para el analisis principal
 * ({@code primary_analysis_eligible}). Con {@code FLAG} las filas no elegibles aparecen marcadas (auditoria y
 * sensibilidad: el analisis principal debe filtrar {@code primary_analysis_eligible=true}); con {@code EXCLUDE} no
 * aparecen. Las columnas nuevas van al final: los lectores anteriores no cambian.
 * <p>
 * <b>D6</b>: {@code consent_version_at_week} (la version del consentimiento informado aceptada al final de la semana)
 * y {@code reconsent_pending} (la semana empezo con un reconsentimiento pendiente), tambien al final. Si eso cambia la
 * elegibilidad lo decide {@code fitsense.research.reconsent-pending-week} (por omision, no la cambia).
 * <p>
 * <b>Clasificacion:</b> registros INDIVIDUALES SEUDONIMIZADOS ({@code X-Kora-Data-Classification}). {@code P-xxx} no
 * anonimiza: la serie semanal permite reidentificar en una cohorte pequena. No es un dato anonimo ni un agregado.
 * <p>
 * Cada exportacion queda en el registro de auditoria ({@code ADMIN_EXPORT}, con administrador, hora, filas,
 * identificador y parametros) y su identificador viaja en {@code X-Kora-Export-Id}.
 * {@code GET /staleness?exportedAt=} dice si desde entonces hubo eliminaciones o retiradas que dejan el archivo
 * desactualizado.
 */
@RestController
@RequestMapping(value = "/api/v1/admin/exports")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administracion · exportacion", description = "Exportacion seudonimizada para el analisis (ADMIN)")
public class AdminExportController {

    static final String CABECERA = "participant_code,study_status,week_number,week_start_date,has_active_plan,"
            + "plan_generation_source,plan_version,scheduled_workouts,valid_workouts,completed_workouts,"
            + "skipped_workouts,weighted_adherence_pct,frequency_adherence_pct,workout_adherence_pct,"
            + "exercise_adherence_pct,total_training_minutes,average_session_rpe,consecutive_skips,"
            + "dominant_skip_reason,risk_level,is_dropout,calculation_version,calculated_at,"
            + "withdrawal_date,withdrawal_week,post_withdrawal_sessions,primary_analysis_eligible,"
            + "consent_version_at_week,reconsent_pending";

    /** Que contiene el archivo: registros individuales seudonimizados (no anonimos, no agregados). */
    static final String CLASIFICACION = "PSEUDONYMIZED_INDIVIDUAL_RECORDS";

    private final NamedParameterJdbcTemplate jdbc;
    private final SemanasDeInvestigacion investigacion;
    private final main.web.services.fitsense.iam.application.internal.registration.CuentasSinteticas sinteticas;

    public AdminExportController(NamedParameterJdbcTemplate jdbc, SemanasDeInvestigacion investigacion,
                                 main.web.services.fitsense.iam.application.internal.registration.CuentasSinteticas sinteticas) {
        this.jdbc = jdbc;
        this.investigacion = investigacion;
        this.sinteticas = sinteticas;
    }

    @GetMapping(value = "/weekly-metrics", produces = "text/csv")
    @Transactional(readOnly = true)
    @Operation(summary = "CSV seudonimizado de las semanas medidas de los participantes (solo lectura, auditado)")
    public ResponseEntity<String> semanas(@AuthenticationPrincipal UserDetailsImpl admin,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var p = new MapSqlParameterSource("desde", from == null ? LocalDate.of(2000, 1, 1) : from)
                .addValue("hasta", to == null ? LocalDate.of(2999, 12, 31) : to);
        var csv = new StringBuilder(CABECERA).append('\n');
        int[] filas = {0};
        jdbc.query("""
                SELECT u.participant_code,
                       CASE WHEN u.withdrawn_at IS NULL THEN 'ENROLLED' ELSE 'WITHDRAWN' END AS study_status,
                       m.week_number, m.week_start_date, m.has_active_plan, w.generation_source, w.plan_version,
                       m.scheduled_workouts, m.valid_workouts, m.completed_workouts, m.skipped_workouts,
                       m.weighted_adherence_pct, m.frequency_adherence_pct, m.workout_adherence_pct,
                       m.exercise_adherence_pct, m.total_training_minutes, m.average_session_rpe,
                       m.consecutive_skips, m.dominant_skip_reason, m.risk_level, m.is_dropout,
                       m.calculation_version, m.calculated_at,
                       %s AS withdrawal_date, %s AS withdrawal_week, %s AS post_withdrawal_sessions,
                       %s AS primary_analysis_eligible,
                       %s AS consent_version_at_week, %s AS reconsent_pending
                  FROM weekly_user_metrics m
                  JOIN users u ON u.user_id = m.user_id
                  LEFT JOIN weekly_training_plans w ON w.plan_id = m.plan_id
                 WHERE u.is_study_participant AND u.role = 'USER'
                   AND m.week_start_date BETWEEN :desde AND :hasta
                   %s %s
                 ORDER BY u.participant_code, m.week_start_date
                """.formatted(SemanasDeInvestigacion.FECHA_RETIRADA, SemanasDeInvestigacion.ES_SEMANA_DE_RETIRADA,
                SemanasDeInvestigacion.SESIONES_TRAS_RETIRADA, investigacion.elegible(),
                investigacion.versionEnSemana(), investigacion.reconsentimientoPendiente(),
                investigacion.condicionRegistros(), sinteticas.excluir("u")), p, rs -> {
            filas[0]++;
            int n = rs.getMetaData().getColumnCount();
            for (int c = 1; c <= n; c++) {
                if (c > 1) csv.append(',');
                Object v = rs.getObject(c);
                if (v instanceof OffsetDateTime t) v = t.withOffsetSameInstant(ZoneOffset.UTC);
                else if (v instanceof java.sql.Timestamp t) v = t.toInstant();
                csv.append(campo(v));
            }
            csv.append('\n');
        });
        var exportId = UUID.randomUUID();
        AdminAudit.exported(admin.getUserId(), "weekly-metrics", filas[0], exportId, CLASIFICACION,
                "desde=" + p.getValue("desde") + " hasta=" + p.getValue("hasta") + " semanaDeRetirada="
                        + investigacion.semanaDeRetirada() + " semanaConReconsentimiento="
                        + investigacion.semanaConReconsentimiento());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"weekly_metrics.csv\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Kora-Data-Classification", CLASIFICACION)
                .header("X-Kora-Export-Id", exportId.toString())
                .header("X-Kora-Withdrawal-Week", investigacion.semanaDeRetirada().name())
                .header("X-Kora-Reconsent-Pending-Week", investigacion.semanaConReconsentimiento().name())
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(csv.toString());
    }

    /**
     * ¿Puede un archivo exportado en {@code exportedAt} contener datos que ya no deberian usarse? Cuenta, SIN DATOS DE
     * PERSONAS, las eliminaciones de cuenta completadas y las retiradas posteriores. Con eliminaciones, el archivo
     * contiene datos de cuentas eliminadas: hay que sustituirlo por una exportacion nueva y destruir el anterior. Con
     * retiradas, hay que revisarlo segun la decision sobre los datos de los retirados (D-B3).
     */
    @GetMapping(value = "/staleness", produces = "application/json")
    @Transactional(readOnly = true)
    @Operation(summary = "Si una exportacion anterior quedo desactualizada por eliminaciones o retiradas (sin datos)")
    public ResponseEntity<Map<String, Object>> vigencia(@AuthenticationPrincipal UserDetailsImpl admin,
                                                        @RequestParam
                                                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                                        OffsetDateTime exportedAt) {
        var p = new MapSqlParameterSource("t", exportedAt);
        long eliminaciones = jdbc.queryForObject("SELECT count(*) FROM account_deletions WHERE status = 'COMPLETADA'"
                + " AND completed_at > :t", p, Long.class);
        long retiradas = jdbc.queryForObject("SELECT count(*) FROM users u WHERE u.is_study_participant"
                + " AND u.role = 'USER' AND u.withdrawn_at > :t" + sinteticas.excluir("u"), p, Long.class);
        AdminAudit.exportStalenessChecked(admin.getUserId(), exportedAt.toString());
        var r = new LinkedHashMap<String, Object>();
        r.put("exportedAt", exportedAt.withOffsetSameInstant(ZoneOffset.UTC).toInstant());
        r.put("completedDeletionsSince", eliminaciones);
        r.put("withdrawalsSince", retiradas);
        r.put("mustReplace", eliminaciones > 0);
        r.put("mustReview", retiradas > 0);
        r.put("checkedAt", Instant.now());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(r);
    }

    /** RFC 4180; ademas, un valor que empiece por = + - @ se prefija con ' (inyeccion de formulas en hojas). */
    static String campo(Object v) {
        if (v == null) return "";
        String s = v.toString();
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r"))
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
