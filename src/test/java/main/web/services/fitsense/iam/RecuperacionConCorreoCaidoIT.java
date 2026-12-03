package main.web.services.fitsense.iam;

import main.web.services.fitsense.shared.infrastructure.mail.EnvioDeCorreo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * C6 · El servicio de correo FALLA (SMTP inalcanzable) cuando se pide un codigo nuevo. El correo se envia despues del
 * commit y fuera de la peticion: la respuesta sigue siendo 202 identica, el fallo queda registrado como CORREO_FALLIDO
 * sin el destinatario, y el codigo nuevo queda como el UNICO vigente (el anterior ya no vale). La persona, que no recibe
 * nada, vuelve a pedirlo cuando el correo funcione (dentro del limite por hora).
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false",
        "fitsense.ai.api-token=",
        "fitsense.password-reset.delivery=email",
        "fitsense.mail.transport=smtp",
        "fitsense.mail.from=no-reply@pruebas.invalid",
        "spring.mail.host=127.0.0.1",
        "spring.mail.port=1",
        "fitsense.public-rate-limit.max-per-window=50"
})
@DisplayName("C6 · recuperacion con el correo caido: 202 igual, fallo registrado sin datos, un solo codigo vigente")
class RecuperacionConCorreoCaidoIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    @Autowired EnvioDeCorreo envio;

    @Test
    @DisplayName("dos solicitudes con el SMTP caido: 202 las dos, CORREO_FALLIDO en el log y solo el ultimo codigo vigente")
    void correoCaido(CapturedOutput salida) throws Exception {
        var http = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        String email = "correo-caido@pruebas.invalid";
        assertEquals(201, http.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(
                "{\"email\":\"" + email + "\",\"password\":\"Clave-caida-1\",\"firstName\":\"S\",\"timezone\":"
                        + "\"America/Lima\",\"acceptsStudyParticipation\":false}")).andReturn().getResponse().getStatus());

        for (int i = 0; i < 2; i++) {
            var r = http.perform(post("/api/v1/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\"}")).andReturn().getResponse();
            assertEquals(202, r.getStatus(), "el fallo del correo no cambia la respuesta (no revela nada)");
        }
        assertTrue(envio.esperarVacio(30_000), "la cola de correo termina (con fallos)");

        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens t JOIN users u USING (user_id)"
                + " WHERE u.email = ?", Integer.class, email));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens t JOIN users u USING (user_id)"
                + " WHERE u.email = ? AND used_at IS NULL", Integer.class, email), "solo el ultimo codigo sigue vigente");
        String log = salida.getAll();
        assertTrue(log.contains("CORREO_FALLIDO tipo=RECUPERACION_CONTRASENA transporte=smtp"), "el fallo queda registrado");
        assertFalse(log.contains(email), "el log no lleva el correo de la persona");
    }
}
