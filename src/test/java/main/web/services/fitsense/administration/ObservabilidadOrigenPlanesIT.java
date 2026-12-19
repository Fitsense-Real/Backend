package main.web.services.fitsense.administration;

import com.fasterxml.jackson.databind.ObjectMapper;
import main.web.services.fitsense.administration.application.internal.operations.IndicadoresOperativosService;
import main.web.services.fitsense.administration.application.internal.operations.VigilanteOperativo;
import main.web.services.fitsense.iam.infrastructure.tokens.jwt.services.TokenServiceImpl;
import main.web.services.fitsense.shared.infrastructure.observability.ContadoresOperativos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * OBSERVABILIDAD (docs/FitSense/observabilidad_origen_planes) sobre PostgreSQL de Testcontainers: el bloque {@code ia}
 * de {@code GET /api/v1/admin/operations} (origen de los planes AI / RULE_ENGINE / CONSERVED en 24 h y 7 dias, por
 * modelo, y respuestas del proveedor del libro V59) y las alertas de IA del vigilante con datos reales.
 * <p>
 * La IA figura como UTILIZABLE (enabled + token falso) con una URL a un puerto cerrado de 127.0.0.1: ninguna prueba
 * llama a Replicate ni genera nada. La sonda no corre (cron diario, sin comprobacion al arrancar). Datos sinteticos.
 */
@Testcontainers
@SpringBootTest(properties = {
        "authorization.jwt.secret=" + ObservabilidadOrigenPlanesIT.SECRETO,
        "fitsense.ai.enabled=true",
        "fitsense.ai.api-token=token-falso-de-prueba",
        "fitsense.ai.base-url=http://127.0.0.1:9/v1/models/openai/gpt-5.6-luna/predictions",
        "fitsense.ai.availability-probe.on-startup=false",
        "fitsense.operations.alerts.enabled=false"
})
@DisplayName("Observabilidad · origen de los planes, modelo y rechazos del proveedor (PostgreSQL real)")
class ObservabilidadOrigenPlanesIT {

    static final String SECRETO = "clave-solo-para-pruebas-de-integracion-0123456789abcdef";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @MockitoBean main.web.services.fitsense.planning.infrastructure.scheduling.OverdueWorkoutScheduler vencidas;

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    @Autowired IndicadoresOperativosService indicadores;
    @Autowired VigilanteOperativo vigilante;
    @Autowired ContadoresOperativos contadores;
    MockMvc http;
    static final ObjectMapper JSON = new ObjectMapper();

    @BeforeEach
    void preparar() {
        http = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        jdbc.update("DELETE FROM plan_generation_predictions");
        jdbc.update("DELETE FROM plan_generation_operations");
        jdbc.update("DELETE FROM weekly_training_plans WHERE user_id IN (SELECT user_id FROM users WHERE email LIKE"
                + " 'obs-%@pruebas.invalid')");
    }

    long usuario(String rol) {
        String email = "obs-" + UUID.randomUUID() + "@pruebas.invalid";
        jdbc.update("INSERT INTO users (email, password_hash, first_name, role, is_study_participant) VALUES (?, 'x',"
                + " 'Sintetico', ?, FALSE)",
                email, rol);
        return jdbc.queryForObject("SELECT user_id FROM users WHERE email = ?", Long.class, email);
    }

    /** Un plan historico (REPLACED: no compite con el plan activo) creado hace {@code horas}. */
    void plan(long usuario, int semana, String origen, String modelo, int horas) {
        jdbc.update("INSERT INTO weekly_training_plans (user_id, week_number, week_start_date, week_end_date,"
                        + " planned_days_count, status, generation_source, model_name, input_snapshot, created_at)"
                        + " VALUES (?, ?, DATE '2026-01-05' + 7 * ?, DATE '2026-01-11' + 7 * ?, 3, 'REPLACED', ?, ?,"
                        + " '{}'::jsonb, now() - make_interval(hours => ?))",
                usuario, semana, semana, semana, origen, modelo, horas);
    }

    void envio(long usuario, int intento, String estado, String error) {
        var op = UUID.randomUUID();
        jdbc.update("INSERT INTO plan_generation_operations (operation_id, user_id, status, created_at, finished_at,"
                + " updated_at) VALUES (?, ?, 'FAILED', now(), now(), now())", op, usuario);
        jdbc.update("INSERT INTO plan_generation_predictions (operation_id, user_id, attempt, request_hash, status,"
                        + " error, requested_at) VALUES (?, ?, ?, repeat('a', 64), ?, ?, now() - interval '1 hour')",
                op, usuario, intento, estado, error);
    }

    @Test
    @DisplayName("recuentos por origen y modelo en 24 h y 7 dias; CONSERVED aparte; fuera de ventana no cuentan")
    void recuentos() {
        long u = usuario("USER");
        plan(u, 1, "AI", "gpt-5.6-luna", 1);
        plan(u, 2, "AI", "gpt-5.6-luna", 2);
        plan(u, 3, "AI", "gpt-5-mini", 30);          // 7 d, no 24 h
        plan(u, 4, "RULE_ENGINE", null, 3);
        plan(u, 5, "RULE_ENGINE", null, 50);         // 7 d, no 24 h
        plan(u, 6, "CONSERVED", null, 4);
        plan(u, 7, "AI", "gpt-5-mini", 24 * 10);     // fuera de las dos ventanas
        plan(u, 8, "RULE_ENGINE", null, 24 * 9);     // fuera de las dos ventanas

        var ia = indicadores.calcular().ia();
        assertTrue(ia.iaUtilizable());
        assertEquals("gpt-5.6-luna", ia.modeloConfigurado());
        assertEquals(2, ia.planesIa24h());
        assertEquals(1, ia.planesReglas24h());
        assertEquals(1, ia.planesConservados24h());
        assertEquals(3, ia.planesIa7d());
        assertEquals(2, ia.planesReglas7d());
        assertEquals(1, ia.planesConservados7d());
        assertEquals(java.util.Map.of("gpt-5.6-luna", 2L, "gpt-5-mini", 1L), ia.planesPorModelo7d());
    }

    @Test
    @DisplayName("envios: los 401/403/404/422 son definitivos; 429 y FAILED no; por resultado en 24 h")
    void envios() {
        long u = usuario("USER");
        envio(u, 1, "ERROR_ENVIO", "Replicate rechazo la peticion (http 403)");
        envio(u, 1, "ERROR_ENVIO", "Replicate rechazo la peticion (http 404)");
        envio(u, 1, "ERROR_ENVIO", "Replicate rechazo la peticion (http 429)");
        envio(u, 1, "ERROR_ENVIO", "no se pudo conectar con Replicate: Connection refused");
        envio(u, 1, "FAILED", "la prediccion fallo");
        var ia = indicadores.calcular().ia();
        assertEquals(2, ia.enviosRechazadosDefinitivos24h());
        assertEquals(java.util.Map.of("ERROR_ENVIO", 4L, "FAILED", 1L), ia.enviosPorResultado24h());
    }

    @Test
    @DisplayName("GET /admin/operations: bloque ia para ADMIN, sin correos ni token; USER, 403")
    void endpoint() throws Exception {
        long admin = usuario("ADMIN");
        long u = usuario("USER");
        plan(u, 1, "AI", "gpt-5.6-luna", 1);
        String tokenAdmin = new TokenServiceImpl(SECRETO, 7).generateToken(admin, "obs-admin@pruebas.invalid", 0);
        var r = http.perform(get("/api/v1/admin/operations").header("Authorization", "Bearer " + tokenAdmin))
                .andReturn().getResponse();
        assertEquals(200, r.getStatus(), r.getContentAsString());
        var cuerpo = JSON.readTree(r.getContentAsString());
        assertTrue(cuerpo.has("participantesSinPlanVigente"), "los campos de antes siguen");
        assertTrue(cuerpo.has("contadores"));
        var ia = cuerpo.get("ia");
        assertNotNull(ia, r.getContentAsString());
        assertEquals(1, ia.get("planesIa24h").asLong());
        assertEquals("gpt-5.6-luna", ia.get("modeloConfigurado").asText());
        assertEquals("SIN_COMPROBAR", ia.get("modelo").get("resultado").asText());
        assertEquals("openai/gpt-5.6-luna", ia.get("modelo").get("modelo").asText());
        assertFalse(r.getContentAsString().contains("@"), "ningun correo");
        assertFalse(r.getContentAsString().contains("token-falso-de-prueba"), "nunca el token");
        String tokenUser = new TokenServiceImpl(SECRETO, 7).generateToken(u, "obs-user@pruebas.invalid", 0);
        assertEquals(403, http.perform(get("/api/v1/admin/operations").header("Authorization", "Bearer " + tokenUser))
                .andReturn().getResponse().getStatus());
    }

    @Test
    @DisplayName("vigilante con datos reales: respaldo sostenido, sin planes de IA en 7 d y rechazo definitivo")
    void alertas() {
        long u = usuario("USER");
        plan(u, 1, "RULE_ENGINE", null, 1);
        plan(u, 2, "RULE_ENGINE", null, 2);
        plan(u, 3, "RULE_ENGINE", null, 3);
        var a = vigilante.revisar();
        assertTrue(a.contains("IA_RESPALDO_SOSTENIDO"), a.toString());
        assertTrue(a.contains("IA_SIN_PLANES_IA_7D"), a.toString());

        contadores.sumar(ContadoresOperativos.IA_RECHAZO_DEFINITIVO);
        assertTrue(vigilante.revisar().contains("IA_PROVEEDOR_RECHAZO_DEFINITIVO"));
        assertFalse(vigilante.revisar().contains("IA_PROVEEDOR_RECHAZO_DEFINITIVO"), "solo una vez por rechazo");

        plan(u, 4, "AI", "gpt-5.6-luna", 1);
        plan(u, 5, "AI", "gpt-5.6-luna", 1);
        plan(u, 6, "AI", "gpt-5.6-luna", 1);
        plan(u, 7, "AI", "gpt-5.6-luna", 1);
        var b = vigilante.revisar();
        assertFalse(b.contains("IA_RESPALDO_SOSTENIDO"), "3 de 7 de reglas no supera 0,5: " + b);
        assertFalse(b.contains("IA_SIN_PLANES_IA_7D"), b.toString());
    }
}
