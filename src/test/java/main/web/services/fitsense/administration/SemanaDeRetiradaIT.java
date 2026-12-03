package main.web.services.fitsense.administration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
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
 * SEMANA DE LA RETIRADA con la politica por omision ({@code FLAG}). Comprueba que:
 * <ul>
 *   <li>la semana de la retirada se identifica como INCOMPLETA y nunca es una observacion valida
 *       ({@code primary_analysis_eligible=false}), conservando su valor MEDIDO (sin ceros, sin prorrateo, formula
 *       intacta);</li>
 *   <li>{@code post_withdrawal_sessions} cuenta solo las sesiones que el cierre semanal atribuye a ESA semana y que
 *       empezaron en o despues de la retirada: no las previas, ni las de otra semana, ni los intentos que no cuentan;</li>
 *   <li>una semana anterior con una sesion suya hecha tarde, despues de la retirada, tampoco es valida;</li>
 *   <li>la fecha de la retirada se fija en la zona horaria de la cuenta (cruce de medianoche y zonas distintas);</li>
 *   <li>la exportacion y toda la analitica de administracion aplican la misma regla, sin tocar a los activos.</li>
 * </ul>
 * Cuentas sinteticas por la API real, cierre semanal real, PostgreSQL desechable, IA apagada.
 */
@Testcontainers
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false", "fitsense.ai.api-token=",
        "fitsense.plan-generation.worker.enabled=false",
        "fitsense.public-rate-limit.max-per-window=1000"
})
@DisplayName("Semana de la retirada (FLAG): incompleta, nunca valida, y sesiones posteriores bien contadas")
class SemanaDeRetiradaIT extends RetiradaInvestigacionBase {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    static final ZoneId LIMA = ZoneId.of("America/Lima");
    static final ZoneId TOKIO = ZoneId.of("Asia/Tokyo");

    static OffsetDateTime en(LocalDate dia, int hora, int minuto, ZoneId zona) {
        return dia.atTime(hora, minuto).atZone(zona).toOffsetDateTime();
    }

    void comprobarSemana(java.util.Map<String, String> f, String fecha, boolean deRetirada, int tras, boolean elegible) {
        assertEquals(fecha, f.get("withdrawal_date"), "fecha local de la retirada");
        assertEquals(String.valueOf(deRetirada), f.get("withdrawal_week"), "marca de semana de la retirada");
        assertEquals(String.valueOf(tras), f.get("post_withdrawal_sessions"), "sesiones posteriores de ESA semana");
        assertEquals(String.valueOf(elegible), f.get("primary_analysis_eligible"), "elegible para el analisis");
    }

    @Test
    @DisplayName("retirada al inicio, a mitad y al final de la semana: incompleta, marcada, con su valor medido, y"
            + " solo cuentan las sesiones posteriores de esa semana")
    void inicioMitadYFinDeSemana() throws Exception {
        var admin = admin();
        var inicio = conSemanas(1);
        var mitad = conSemanas(1);
        var fin = conSemanas(1);

        // 1. Al INICIO: lunes 00:05. Una sesion despues (lunes 10:00).
        LocalDate wi = inicio.semanaVigente();
        retirarA(inicio.cuenta(), en(wi, 0, 5, LIMA));
        entrenarA(inicio.cuenta(), inicio.planVigente(), 1, en(wi, 10, 0, LIMA));

        // 2. A MITAD: miercoles 12:00. Una antes (martes), una despues (jueves) y un intento que NO cuenta, despues.
        LocalDate wm = mitad.semanaVigente();
        entrenarA(mitad.cuenta(), mitad.planVigente(), 1, en(wm.plusDays(1), 10, 0, LIMA));
        retirarA(mitad.cuenta(), en(wm.plusDays(2), 12, 0, LIMA));
        entrenarA(mitad.cuenta(), mitad.planVigente(), 2, en(wm.plusDays(3), 10, 0, LIMA));
        long desplazado = entrenarA(mitad.cuenta(), mitad.planVigente(), 0, en(wm.plusDays(3), 18, 0, LIMA));
        jdbc.update("UPDATE workout_sessions SET counts_toward_adherence = false WHERE session_id = ?", desplazado);

        // 3. Al FINAL: domingo 23:55. Dos sesiones antes, ninguna despues.
        LocalDate wf = fin.semanaVigente();
        entrenarA(fin.cuenta(), fin.planVigente(), 1, en(wf, 10, 0, LIMA));
        entrenarA(fin.cuenta(), fin.planVigente(), 2, en(wf.plusDays(4), 10, 0, LIMA));
        retirarA(fin.cuenta(), en(wf.plusDays(6), 23, 55, LIMA));

        // El cierre real mide la semana de la retirada y no publica plan nuevo
        for (var s : new Semanas[]{inicio, mitad, fin})
            assertTrue(ciclo.runFor(s.cuenta().userId(), s.semanaVigente(), s.semanaVigente().plusWeeks(1)).isEmpty());
        semanaMedidaPosterior(fin.cuenta());

        var csv = exportar(admin);
        for (var x : new Object[][]{{"inicio", inicio}, {"mitad", mitad}, {"fin", fin}})
            evidencia("1-3_" + x[0], csv, codigo(((Semanas) x[1]).cuenta()));

        var ri = porSemana(csv, codigo(inicio.cuenta()));
        assertEquals(2, ri.size());
        comprobarSemana(ri.get(wi.minusWeeks(1).toString()), wi.toString(), false, 0, true);
        comprobarSemana(ri.get(wi.toString()), wi.toString(), true, 1, false);

        var rm = porSemana(csv, codigo(mitad.cuenta()));
        comprobarSemana(rm.get(wm.minusWeeks(1).toString()), wm.plusDays(2).toString(), false, 0, true);
        comprobarSemana(rm.get(wm.toString()), wm.plusDays(2).toString(), true, 1, false);
        valorMedidoIntacto(mitad.cuenta(), rm.get(wm.toString()));
        assertNotEquals("", rm.get(wm.toString()).get("weighted_adherence_pct"),
                "la semana incompleta conserva su valor medido: no se anula ni se pone a cero");

        var rf = porSemana(csv, codigo(fin.cuenta()));
        assertEquals(2, rf.size(), "la semana medida posterior no aparece");
        comprobarSemana(rf.get(wf.toString()), wf.plusDays(6).toString(), true, 0, false);
        valorMedidoIntacto(fin.cuenta(), rf.get(wf.toString()));

        exportacionYAnaliticaCoinciden(admin);
    }

    @Test
    @DisplayName("sesiones posteriores en otra semana y en un plan de la semana anterior: cada una cuenta solo en la"
            + " semana a la que la atribuye el cierre, y ninguna llega a los resultados")
    void otrasSemanasYPlanesDeVariasSemanas() throws Exception {
        var admin = admin();

        // 6. Retirada el domingo 22:00 de la semana 2; el plan de la semana 3 ya estaba publicado y se usa despues.
        var otra = conSemanas(2);
        LocalDate w3 = otra.semanaVigente(), w2 = w3.minusWeeks(1);
        retirarA(otra.cuenta(), en(w2.plusDays(6), 22, 0, LIMA));
        entrenarA(otra.cuenta(), otra.planVigente(), 1, en(w3.plusDays(1), 10, 0, LIMA));
        assertTrue(ciclo.runFor(otra.cuenta().userId(), w3, w3.plusWeeks(1)).isEmpty());
        assertEquals(3, semanasMedidas(otra.cuenta()), "la semana 3 se mide (operativo), pero es posterior");

        // 7. Retirada el miercoles de la semana 3. Un entrenamiento de la semana 2 hecho tarde (jueves de la semana 3)
        //    pertenece a la medicion de la semana 2, no a la 3.
        var plan = conSemanas(2);
        LocalDate p3 = plan.semanaVigente(), p2 = p3.minusWeeks(1);
        entrenarA(plan.cuenta(), plan.planVigente(), 1, en(p3.plusDays(1), 10, 0, LIMA));
        retirarA(plan.cuenta(), en(p3.plusDays(2), 12, 0, LIMA));
        entrenarA(plan.cuenta(), plan.planVigente(), 2, en(p3.plusDays(3), 15, 0, LIMA));
        entrenarA(plan.cuenta(), planDeLaSemana(plan.cuenta(), p2), 0, en(p3.plusDays(3), 16, 0, LIMA));
        assertTrue(ciclo.runFor(plan.cuenta().userId(), p3, p3.plusWeeks(1)).isEmpty());
        semanaMedidaPosterior(plan.cuenta());

        var csv = exportar(admin);
        evidencia("6_otra_semana", csv, codigo(otra.cuenta()));
        evidencia("7_plan_anterior", csv, codigo(plan.cuenta()));

        var ro = porSemana(csv, codigo(otra.cuenta()));
        assertEquals(2, ro.size(), "la semana 3 (posterior) nunca se exporta");
        assertFalse(ro.containsKey(w3.toString()));
        comprobarSemana(ro.get(w2.toString()), w2.plusDays(6).toString(), true, 0, false);

        var rp = porSemana(csv, codigo(plan.cuenta()));
        assertEquals(3, rp.size());
        comprobarSemana(rp.get(p2.minusWeeks(1).toString()), p3.plusDays(2).toString(), false, 0, true);
        comprobarSemana(rp.get(p2.toString()), p3.plusDays(2).toString(), false, 1, false);
        comprobarSemana(rp.get(p3.toString()), p3.plusDays(2).toString(), true, 1, false);

        var detalle = ok(admin, get("/api/v1/admin/participants/{id}/adherence", otra.cuenta().userId())).get("weeks");
        assertEquals(2, detalle.size(), "tampoco en el detalle");
        exportacionYAnaliticaCoinciden(admin);
    }

    @Test
    @DisplayName("cruce de medianoche y zonas horarias: la semana de la retirada es la de la fecha LOCAL de la cuenta")
    void medianocheYZonaHoraria() throws Exception {
        var admin = admin();

        // 8. Lima, domingo 23:30 (lunes 04:30 UTC): sigue siendo la semana del domingo.
        var lima = conSemanas(1);
        LocalDate wl = lima.semanaVigente();
        entrenarA(lima.cuenta(), lima.planVigente(), 1, en(wl.plusDays(6), 20, 0, LIMA));
        retirarA(lima.cuenta(), en(wl.plusDays(6), 23, 30, LIMA));
        entrenarA(lima.cuenta(), lima.planVigente(), 2, en(wl.plusDays(6), 23, 45, LIMA));
        assertTrue(ciclo.runFor(lima.cuenta().userId(), wl, wl.plusWeeks(1)).isEmpty());

        // 9. Tokio, lunes 00:30 (domingo 15:30 UTC): la retirada es de la semana del lunes; la anterior queda valida.
        var tokio = conSemanas(2, "Asia/Tokyo");
        LocalDate wt = tokio.semanaVigente();
        entrenarA(tokio.cuenta(), tokio.planVigente(), 1, en(wt, 0, 10, TOKIO));
        retirarA(tokio.cuenta(), en(wt, 0, 30, TOKIO));
        entrenarA(tokio.cuenta(), tokio.planVigente(), 2, en(wt, 9, 0, TOKIO));
        assertTrue(ciclo.runFor(tokio.cuenta().userId(), wt, wt.plusWeeks(1)).isEmpty());

        var csv = exportar(admin);
        evidencia("8_medianoche_lima", csv, codigo(lima.cuenta()));
        evidencia("9_zona_tokio", csv, codigo(tokio.cuenta()));

        var rl = porSemana(csv, codigo(lima.cuenta()));
        assertEquals(wl.plusDays(7), en(wl.plusDays(6), 23, 30, LIMA).atZoneSameInstant(ZoneId.of("UTC"))
                .toLocalDate(), "en UTC ya es lunes");
        comprobarSemana(rl.get(wl.toString()), wl.plusDays(6).toString(), true, 1, false);

        var rt = porSemana(csv, codigo(tokio.cuenta()));
        assertEquals(wt.minusDays(1), en(wt, 0, 30, TOKIO).atZoneSameInstant(ZoneId.of("UTC")).toLocalDate(),
                "en UTC aun es domingo de la semana anterior");
        comprobarSemana(rt.get(wt.minusWeeks(1).toString()), wt.toString(), false, 0, true);
        comprobarSemana(rt.get(wt.toString()), wt.toString(), true, 1, false);

        exportacionYAnaliticaCoinciden(admin);
    }

    @Test
    @DisplayName("exportacion frente a analitica, eliminacion tras la retirada y participante activo intacto")
    void exportacionAnaliticaEliminacionYActivo() throws Exception {
        var admin = admin();
        var activo = conSemanas(2);
        entrenarA(activo.cuenta(), activo.planVigente(), 1,
                en(activo.semanaVigente().plusDays(3), 10, 0, LIMA));
        assertTrue(ciclo.runFor(activo.cuenta().userId(), activo.semanaVigente(),
                activo.semanaVigente().plusWeeks(1)).isPresent());

        var retirado = conSemanas(2);
        LocalDate w = retirado.semanaVigente();
        retirarA(retirado.cuenta(), en(w.plusDays(2), 12, 0, LIMA));
        entrenarA(retirado.cuenta(), retirado.planVigente(), 1, en(w.plusDays(4), 10, 0, LIMA));
        assertTrue(ciclo.runFor(retirado.cuenta().userId(), w, w.plusWeeks(1)).isEmpty());

        // 12. Exportacion frente a analitica
        exportacionYAnaliticaCoinciden(admin);
        var antes = exportar(admin);
        var filasActivo = filasDe(antes, codigo(activo.cuenta())).stream().map(f -> String.join(",", f)).toList();
        evidencia("12_activo", antes, codigo(activo.cuenta()));
        evidencia("12_retirado", antes, codigo(retirado.cuenta()));
        assertEquals(3, filasActivo.size());
        porSemana(antes, codigo(activo.cuenta())).values().forEach(f -> comprobarSemana(f, "", false, 0, true));
        assertEquals("false", porSemana(antes, codigo(retirado.cuenta())).get(w.toString())
                .get("primary_analysis_eligible"));

        // 13. Eliminacion despues de la retirada: fuera de todo, y la exportacion anterior queda desactualizada
        String codRetirado = codigo(retirado.cuenta());
        var t0 = OffsetDateTime.now().minusSeconds(1);
        var r = como(retirado.cuenta(), delete("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"%s\",\"confirm\":true}".formatted(CLAVE)));
        assertEquals(200, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        var despues = exportar(admin);
        assertTrue(filasDe(despues, codRetirado).isEmpty());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM weekly_user_metrics WHERE user_id = ?", Integer.class,
                retirado.cuenta().userId()));
        assertTrue(ok(admin, get("/api/v1/admin/exports/staleness").param("exportedAt", t0.toString()))
                .get("mustReplace").asBoolean());
        exportacionYAnaliticaCoinciden(admin);

        // 14. El participante activo no cambia
        assertEquals(filasActivo, filasDe(despues, codigo(activo.cuenta())).stream().map(f -> String.join(",", f))
                .toList(), "filas del activo identicas");
        var detalle = ok(admin, get("/api/v1/admin/participants/{id}/adherence", activo.cuenta().userId()));
        assertEquals(3, detalle.get("weeks").size());
        detalle.get("weeks").forEach(x -> assertTrue(x.get("primaryAnalysisEligible").asBoolean()));
    }
}
