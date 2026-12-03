package main.web.services.fitsense.administration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Politica ALTERNATIVA preparada, NO activa por omision ({@code fitsense.research.withdrawal-week=EXCLUDE}): la semana
 * de la retirada tampoco entra en la exportacion ni en la analitica. Activarla es una decision metodologica pendiente;
 * esta prueba solo demuestra que, si se aprueba, funciona.
 */
@Testcontainers
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false", "fitsense.ai.api-token=",
        "fitsense.plan-generation.worker.enabled=false",
        "fitsense.public-rate-limit.max-per-window=1000",
        "fitsense.research.withdrawal-week=EXCLUDE"
})
@DisplayName("Retirada e investigacion (EXCLUDE, preparada): ni la semana de la retirada ni las posteriores")
class RetiradaSemanaExcluidaIT extends RetiradaInvestigacionBase {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Test
    @DisplayName("con EXCLUDE la semana de la retirada sale de la exportacion y de la analitica; las previas se quedan")
    void semanaDeRetiradaExcluida() throws Exception {
        var s = conSemanas(2);
        var c = s.cuenta();
        var admin = admin();
        ok(c, post("/api/v1/users/me/withdraw"));
        jdbc.update("UPDATE users SET withdrawn_at = ? WHERE user_id = ?",
                s.semanaVigente().plusDays(2).atTime(12, 0).atZone(ZoneId.of("America/Lima")).toOffsetDateTime(),
                c.userId());
        assertTrue(ciclo.runFor(c.userId(), s.semanaVigente(), s.semanaVigente().plusWeeks(1)).isEmpty());
        semanaMedidaPosterior(c);
        assertEquals(4, semanasMedidas(c), "las mediciones no se tocan: solo cambia lo que se lee");

        var r = exportacion(admin);
        assertEquals("EXCLUDE", r.getResponse().getHeader("X-Kora-Withdrawal-Week"));
        var csv = r.getResponse().getContentAsString().lines().toList();
        var filas = filasDe(csv, codigo(c));
        assertEquals(2, filas.size(), "solo las dos semanas previas a la retirada");
        int semanaRet = columna(csv, "withdrawal_week");
        filas.forEach(f -> assertEquals("false", f[semanaRet]));
        assertEquals(2, ok(admin, get("/api/v1/admin/participants/{id}/adherence", c.userId())).get("weeks").size());
    }

    @Test
    @DisplayName("con EXCLUDE solo quedan las semanas elegibles (sin la incompleta ni la anterior con actividad"
            + " posterior), y la exportacion y la analitica coinciden; el activo no cambia")
    void soloSemanasElegibles() throws Exception {
        var admin = admin();
        var activo = conSemanas(1);
        var s = conSemanas(2);
        var c = s.cuenta();
        var lima = ZoneId.of("America/Lima");
        LocalDate w3 = s.semanaVigente(), w2 = w3.minusWeeks(1);
        entrenarA(c, s.planVigente(), 1, w3.plusDays(1).atTime(10, 0).atZone(lima).toOffsetDateTime());
        retirarA(c, w3.plusDays(2).atTime(12, 0).atZone(lima).toOffsetDateTime());
        entrenarA(c, s.planVigente(), 2, w3.plusDays(3).atTime(15, 0).atZone(lima).toOffsetDateTime());
        entrenarA(c, planDeLaSemana(c, w2), 0, w3.plusDays(3).atTime(16, 0).atZone(lima).toOffsetDateTime());
        assertTrue(ciclo.runFor(c.userId(), w3, w3.plusWeeks(1)).isEmpty());
        assertEquals(3, semanasMedidas(c), "se mide todo; solo cambia lo que se lee");

        var csv = exportar(admin);
        evidencia("11_exclude", csv, codigo(c));
        var filas = porSemana(csv, codigo(c));
        assertEquals(java.util.Set.of(w2.minusWeeks(1).toString()), filas.keySet(),
                "solo la semana 1: la 2 tiene una sesion suya posterior a la retirada y la 3 es la incompleta");
        filas.values().forEach(f -> assertEquals("true", f.get("primary_analysis_eligible")));
        assertEquals(1, ok(admin, get("/api/v1/admin/participants/{id}/adherence", c.userId())).get("weeks").size());
        porSemana(csv, codigo(activo.cuenta())).values()
                .forEach(f -> assertEquals("true", f.get("primary_analysis_eligible")));
        exportacionYAnaliticaCoinciden(admin);
    }
}
