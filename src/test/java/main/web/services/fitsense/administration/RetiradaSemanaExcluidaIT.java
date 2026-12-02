package main.web.services.fitsense.administration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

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
}
