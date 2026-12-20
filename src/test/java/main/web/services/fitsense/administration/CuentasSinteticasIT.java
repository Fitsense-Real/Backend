package main.web.services.fitsense.administration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Cuentas SINTETICAS con la API real: el servidor las reconoce por el sufijo del correo (aqui
 * {@code .sintetica.invalid}, configuracion de pruebas; en el jar, {@code .invalid}) y las deja fuera de la exportacion
 * seudonimizada y de las metricas agregadas de investigacion. Inician sesion y usan la app como cualquier otra; la
 * peticion de registro no puede marcarse ni desmarcarse a si misma.
 */
@Testcontainers
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false",
        "fitsense.ai.api-token="
})
@DisplayName("Cuentas sinteticas: fuera de exportaciones y metricas de investigacion, decididas por el servidor")
class CuentasSinteticasIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    static final String CLAVE = "Clave-de-prueba-123";
    static final ObjectMapper JSON = new ObjectMapper();
    static final LocalDate SEMANA = LocalDate.of(2026, 11, 2);

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    MockMvc http;

    record Cuenta(long userId, String email, String token) {}

    @BeforeEach
    void http() {
        http = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    Cuenta cuenta(String dominio, String extra) throws Exception {
        String email = "sint-" + UUID.randomUUID().toString().substring(0, 8) + "@" + dominio;
        var r = http.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s","firstName":"Sintetico","lastName":"Cuenta","timezone":"UTC",
                 "acceptsStudyParticipation":true%s}""".formatted(email, CLAVE, extra))).andReturn();
        assertEquals(201, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        String res = http.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, CLAVE))).andReturn()
                .getResponse().getContentAsString();
        Matcher m = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"").matcher(res);
        assertTrue(m.find(), "una cuenta sintetica inicia sesion como cualquier otra: " + res);
        long id = jdbc.queryForObject("SELECT user_id FROM users WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO weekly_user_metrics (user_id, plan_id, week_number, week_start_date, week_end_date,"
                + " has_active_plan, calculation_version, weighted_adherence_pct) VALUES (?, NULL, 1, ?, ?, TRUE,"
                + " 'MVP-1.8', 50.00)", id, SEMANA, SEMANA.plusDays(6));
        return new Cuenta(id, email, m.group(1));
    }

    String codigo(Cuenta c) {
        return jdbc.queryForObject("SELECT participant_code FROM users WHERE user_id = ?", String.class, c.userId());
    }

    String como(Cuenta c, MockHttpServletRequestBuilder p) throws Exception {
        var r = http.perform(p.header("Authorization", "Bearer " + c.token())).andReturn();
        assertEquals(200, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        return r.getResponse().getContentAsString();
    }

    @Test
    @DisplayName("exportacion y resumen: el participante entra, la cuenta sintetica no; ambas usan la app")
    void fueraDeLaInvestigacion() throws Exception {
        var admin = cuenta("pruebas.invalid", "");
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE user_id = ?", admin.userId());
        JsonNode antes = JSON.readTree(como(admin, get("/api/v1/admin/analytics/overview")));

        var participante = cuenta("pruebas.invalid", "");
        var sintetica = cuenta("equipo.sintetica.invalid", "");
        // La peticion no decide: un campo inventado no la marca ni la desmarca.
        var pretende = cuenta("pruebas.invalid", ",\"synthetic\":true,\"isSynthetic\":true");
        var disimula = cuenta("otro.sintetica.invalid", ",\"synthetic\":false,\"isSynthetic\":false");

        assertNotNull(codigo(sintetica), "sigue siendo participante con su codigo: solo se excluye del analisis");
        String csv = como(admin, get("/api/v1/admin/exports/weekly-metrics"));
        assertTrue(csv.contains(codigo(participante) + ","), csv);
        assertTrue(csv.contains(codigo(pretende) + ","), csv);
        assertFalse(csv.contains(codigo(sintetica) + ","), csv);
        assertFalse(csv.contains(codigo(disimula) + ","), csv);

        JsonNode despues = JSON.readTree(como(admin, get("/api/v1/admin/analytics/overview")));
        assertEquals(antes.at("/enrollment/enrolled").asLong() + 2, despues.at("/enrollment/enrolled").asLong(),
                despues.toString());
        assertEquals(antes.at("/measurement/participantsMeasured").asLong() + 2,
                despues.at("/measurement/participantsMeasured").asLong(), despues.toString());

        // Aplicacion normal para la cuenta sintetica.
        var yo = http.perform(get("/api/v1/users/me/consents").header("Authorization", "Bearer " + sintetica.token()))
                .andReturn();
        assertEquals(200, yo.getResponse().getStatus(), yo.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("retiradas desde una exportacion: las sinteticas no cuentan")
    void retiradasSinSinteticas() throws Exception {
        var admin = cuenta("pruebas.invalid", "");
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE user_id = ?", admin.userId());
        String desde = "2026-01-01T00:00:00Z";
        long antes = JSON.readTree(como(admin, get("/api/v1/admin/exports/staleness").param("exportedAt", desde)))
                .get("withdrawalsSince").asLong();
        var participante = cuenta("pruebas.invalid", "");
        var sintetica = cuenta("equipo.sintetica.invalid", "");
        jdbc.update("UPDATE users SET withdrawn_at = now() WHERE user_id IN (?, ?)", participante.userId(),
                sintetica.userId());
        long despues = JSON.readTree(como(admin, get("/api/v1/admin/exports/staleness").param("exportedAt", desde)))
                .get("withdrawalsSince").asLong();
        assertEquals(antes + 1, despues);
    }
}
