package main.web.services.fitsense.administration;

import main.web.services.fitsense.iam.application.internal.deletion.EliminacionDeCuentaService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * CIERRE DE RETIRADA E INVESTIGACION, politica por omision ({@code fitsense.research.withdrawal-week=FLAG}):
 * <ul>
 *   <li>la retirada conserva la cuenta y los datos previos, y bloquea toda generacion nueva;</li>
 *   <li>el plan ya publicado se puede seguir usando (uso personal: dato OPERATIVO), pero esa actividad se identifica y
 *       ninguna semana posterior a la retirada llega a la exportacion ni a la analitica;</li>
 *   <li>la semana de la retirada se exporta MARCADA (incompleta) con las sesiones iniciadas tras la retirada; la formula
 *       de adherencia no cambia;</li>
 *   <li>la exportacion se declara seudonimizada, lleva identificador y queda auditada; la vigencia de una exportacion
 *       anterior se puede comprobar sin datos de personas;</li>
 *   <li>la eliminacion sigue siendo completa, tambien tras retirarse, y no afecta a las demas cuentas.</li>
 * </ul>
 * Cuentas sinteticas, PostgreSQL desechable, IA apagada.
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false", "fitsense.ai.api-token=",
        "fitsense.plan-generation.worker.enabled=false",
        "fitsense.public-rate-limit.max-per-window=1000"
})
@DisplayName("Retirada e investigacion (FLAG): nada posterior a la retirada en los resultados; exportacion seudonimizada")
class RetiradaEInvestigacionIT extends RetiradaInvestigacionBase {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    static final ZoneId LIMA = ZoneId.of("America/Lima");

    @Autowired EliminacionDeCuentaService eliminacion;

    /**
     * El arnes de pruebas trabaja con semanas futuras (el cierre se invoca a mano); la hora de la retirada se fija
     * DENTRO de la semana vigente, como si la persona se hubiera retirado ese miercoles a mediodia.
     */
    OffsetDateTime retirarEnLaSemana(Cuenta c, LocalDate semana) throws Exception {
        var r = ok(c, post("/api/v1/users/me/withdraw"));
        assertFalse(r.get("withdrawnAt").isNull());
        var hora = semana.plusDays(2).atTime(12, 0).atZone(LIMA).toOffsetDateTime();
        jdbc.update("UPDATE users SET withdrawn_at = ? WHERE user_id = ?", hora, c.userId());
        return hora;
    }

    /** Fija la hora de inicio de la ultima sesion registrada (para situarla antes o despues de la retirada). */
    void ultimaSesionEmpezo(Cuenta c, OffsetDateTime cuando) {
        jdbc.update("UPDATE workout_sessions SET started_at = ?, ended_at = ? WHERE session_id = (SELECT max(session_id)"
                + " FROM workout_sessions WHERE user_id = ?)", cuando, cuando.plusMinutes(40), c.userId());
    }

    @Test
    @DisplayName("retirada con plan activo: datos previos intactos, sin generaciones, uso personal identificado, semana"
            + " de retirada marcada y ninguna semana posterior en la exportacion ni en la analitica")
    void retiradaConPlanActivo(CapturedOutput salida) throws Exception {
        var s = conSemanas(2);
        var c = s.cuenta();
        var admin = admin();
        String codigo = codigo(c);

        // Exportacion ANTES de la retirada
        var antes = exportar(admin);
        assertEquals("participant_code,study_status,week_number,week_start_date,has_active_plan,plan_generation_source,"
                + "plan_version,scheduled_workouts,valid_workouts,completed_workouts,skipped_workouts,"
                + "weighted_adherence_pct,frequency_adherence_pct,workout_adherence_pct,exercise_adherence_pct,"
                + "total_training_minutes,average_session_rpe,consecutive_skips,dominant_skip_reason,risk_level,"
                + "is_dropout,calculation_version,calculated_at,withdrawal_date,withdrawal_week,post_withdrawal_sessions,"
                + "primary_analysis_eligible,consent_version_at_week,reconsent_pending",
                antes.get(0), "columnas anteriores intactas y las nuevas al final (D6: version del consentimiento y"
                        + " reconsentimiento pendiente)");
        int estado = columna(antes, "study_status"), fecha = columna(antes, "withdrawal_date"),
                semanaRet = columna(antes, "withdrawal_week"), tras = columna(antes, "post_withdrawal_sessions"),
                elegible = columna(antes, "primary_analysis_eligible");
        var filasAntes = filasDe(antes, codigo);
        assertEquals(2, filasAntes.size());
        for (var f : filasAntes) {
            assertEquals("ENROLLED", f[estado]);
            assertEquals("", f[fecha]);
            assertEquals("false", f[semanaRet]);
            assertEquals("0", f[tras]);
            assertEquals("true", f[elegible]);
        }

        // Una sesion de la semana vigente ANTES de retirarse; la retirada a mitad de semana
        entrenarUnaDelPlan(c, s.planVigente());
        var horaRetirada = s.semanaVigente().plusDays(2).atTime(12, 0).atZone(LIMA).toOffsetDateTime();
        ultimaSesionEmpezo(c, horaRetirada.minusDays(1));
        int filasPrevias = jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE user_id = ?",
                Integer.class, c.userId());
        retirarEnLaSemana(c, s.semanaVigente());

        // Datos previos intactos; cuenta activa
        assertEquals(filasPrevias, jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE user_id = ?",
                Integer.class, c.userId()));
        assertEquals(2, semanasMedidas(c));
        assertEquals(200, login(c.email()));

        // Bloqueo de nuevas generaciones (sincrona y asincrona)
        var sinc = como(c, post("/api/v1/users/me/plan/generate"));
        var asinc = como(c, post("/api/v1/users/me/plan/generation"));
        assertEquals(422, sinc.getResponse().getStatus());
        assertEquals(422, asinc.getResponse().getStatus());
        assertTrue(sinc.getResponse().getContentAsString().contains("PARTICIPACION_NO_VIGENTE"));
        assertTrue(asinc.getResponse().getContentAsString().contains("PARTICIPACION_NO_VIGENTE"));

        // Actividad POSTERIOR: el plan publicado sigue utilizable (uso personal) y se registra como dato operativo
        var w = ok(c, get("/api/v1/users/me/plan/{id}", s.planVigente())).get("workouts").get(2);
        entrenar(c, w);
        ultimaSesionEmpezo(c, horaRetirada.plusHours(3));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM workout_sessions s JOIN users u USING (user_id)"
                + " WHERE s.user_id = ? AND s.started_at >= u.withdrawn_at", Integer.class, c.userId()));

        // Semana de retirada: el cierre no publica plan nuevo y mide la semana (formula intacta)
        assertTrue(ciclo.runFor(c.userId(), s.semanaVigente(), s.semanaVigente().plusWeeks(1)).isEmpty());
        assertEquals(3, semanasMedidas(c));

        // Exportacion DESPUES: retirada, semana de retirada marcada, sesiones posteriores contadas
        var r = exportacion(admin);
        assertEquals("PSEUDONYMIZED_INDIVIDUAL_RECORDS", r.getResponse().getHeader("X-Kora-Data-Classification"));
        assertEquals("FLAG", r.getResponse().getHeader("X-Kora-Withdrawal-Week"));
        String exportId = r.getResponse().getHeader("X-Kora-Export-Id");
        assertNotNull(exportId);
        var despues = r.getResponse().getContentAsString().lines().toList();
        var filas = filasDe(despues, codigo);
        assertEquals(3, filas.size());
        for (var f : filas) {
            assertEquals("WITHDRAWN", f[estado]);
            assertEquals(s.semanaVigente().plusDays(2).toString(), f[fecha]);
        }
        assertEquals("false", filas.get(0)[semanaRet]);
        assertEquals("false", filas.get(1)[semanaRet]);
        assertEquals("true", filas.get(2)[semanaRet], "la semana de la retirada va marcada como incompleta");
        assertEquals("1", filas.get(2)[tras], "la sesion de uso personal tras la retirada queda identificada");
        assertEquals("0", filas.get(1)[tras]);
        assertEquals("true", filas.get(0)[elegible]);
        assertEquals("true", filas.get(1)[elegible]);
        assertEquals("false", filas.get(2)[elegible], "la semana incompleta no es una observacion valida");
        assertTrue(salida.getAll().contains("exportId=" + exportId + " clasificacion=PSEUDONYMIZED_INDIVIDUAL_RECORDS"),
                "la exportacion queda auditada con su identificador");
        assertTrue(salida.getAll().contains("ADMIN_EXPORT adminId=" + admin.userId() + " export=weekly-metrics"));

        // Una semana medida POSTERIOR a la retirada nunca llega a los resultados
        semanaMedidaPosterior(c);
        assertEquals(4, semanasMedidas(c));
        assertEquals(3, filasDe(exportar(admin), codigo).size(), "ni en la exportacion");
        var detalle = ok(admin, get("/api/v1/admin/participants/{id}/adherence", c.userId()));
        assertEquals(3, detalle.get("weeks").size(), "ni en la analitica por participante");
        var tendencia = ok(admin, get("/api/v1/admin/analytics/adherence/trends"));
        var posterior = s.semanaVigente().plusWeeks(1).toString();
        tendencia.get("weeks").forEach(x -> assertNotEquals(posterior, x.get("weekStartDate").asText(),
                "ni en las tendencias agregadas"));
        var lista = ok(admin, get("/api/v1/admin/participants").param("studyStatus", "WITHDRAWN"));
        lista.get("items").forEach(x -> {
            if (x.get("participantId").asLong() == c.userId())
                assertEquals(s.semanaVigente().minusWeeks(1).toString(), x.get("lastWeekStartDate").asText(),
                        "la ultima semana del listado es la ultima valida: ni la posterior ni la incompleta");
        });
    }

    @Test
    @DisplayName("vigencia de una exportacion anterior: cuenta eliminaciones y retiradas posteriores, sin datos de"
            + " personas, y solo para administradores")
    void vigenciaDeExportaciones() throws Exception {
        var admin = admin();
        var t0 = OffsetDateTime.now().minusSeconds(1);
        var limpia = ok(admin, get("/api/v1/admin/exports/staleness").param("exportedAt", t0.toString()));
        assertFalse(limpia.get("mustReplace").asBoolean());

        var retira = cuenta(true);
        ok(retira, post("/api/v1/users/me/withdraw"));
        var elimina = cuenta(true);
        assertEquals(200, como(elimina, delete("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"%s\",\"confirm\":true}".formatted(CLAVE))).getResponse().getStatus());

        var r = como(admin, get("/api/v1/admin/exports/staleness").param("exportedAt", t0.toString()));
        var v = JSON.readTree(r.getResponse().getContentAsString());
        assertTrue(v.get("completedDeletionsSince").asLong() >= 1);
        assertTrue(v.get("withdrawalsSince").asLong() >= 1);
        assertTrue(v.get("mustReplace").asBoolean(), "con eliminaciones, el archivo debe sustituirse");
        assertTrue(v.get("mustReview").asBoolean());
        String cuerpo = r.getResponse().getContentAsString();
        assertFalse(cuerpo.contains("@") || cuerpo.contains("P-"), "sin correos ni codigos de participante");
        assertEquals(403, como(retira, get("/api/v1/admin/exports/staleness").param("exportedAt", t0.toString()))
                .getResponse().getStatus(), "solo administradores");
        assertEquals(403, como(retira, get("/api/v1/admin/exports/weekly-metrics")).getResponse().getStatus());
    }

    @Test
    @DisplayName("eliminacion de una cuenta activa y de una retirada: borrado completo, fuera de la exportacion, y las"
            + " demas cuentas intactas")
    void eliminacionTrasRetiradaYOtrasCuentas() throws Exception {
        var admin = admin();
        var testigo = conSemanas(1);
        var retirada = conSemanas(1);
        var activa = conSemanas(1);
        String codTestigo = codigo(testigo.cuenta()), codRetirada = codigo(retirada.cuenta()),
                codActiva = codigo(activa.cuenta());
        long filasTestigo = filasTotales(testigo.cuenta().userId());
        var antes = exportar(admin);
        assertEquals(1, filasDe(antes, codRetirada).size());
        assertEquals(1, filasDe(antes, codActiva).size());

        retirarEnLaSemana(retirada.cuenta(), retirada.semanaVigente());
        for (var c : new Cuenta[]{retirada.cuenta(), activa.cuenta()}) {
            var r = como(c, delete("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"%s\",\"confirm\":true}".formatted(CLAVE)));
            assertEquals(200, r.getResponse().getStatus(), r.getResponse().getContentAsString());
            assertEquals(0, filasTotales(c.userId()), "borrado completo");
            assertEquals(401, login(c.email()));
        }
        var despues = exportar(admin);
        assertTrue(filasDe(despues, codRetirada).isEmpty() && filasDe(despues, codActiva).isEmpty());
        assertEquals(filasDe(antes, codTestigo).size(), filasDe(despues, codTestigo).size());
        assertEquals(filasTestigo, filasTotales(testigo.cuenta().userId()), "la otra cuenta queda intacta");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM account_deletions WHERE status = 'PENDIENTE'",
                Integer.class));
    }

    long filasTotales(long userId) {
        long n = 0;
        for (var t : jdbc.queryForList("SELECT table_name FROM information_schema.columns WHERE table_schema ="
                + " 'public' AND column_name = 'user_id' AND table_name <> 'account_deletions'", String.class))
            n += jdbc.queryForObject("SELECT count(*) FROM " + t + " WHERE user_id = ?", Long.class, userId);
        return n;
    }
}
