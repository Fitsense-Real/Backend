package main.web.services.fitsense.iam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import main.web.services.fitsense.iam.application.internal.deletion.EliminacionDeCuentaService;
import main.web.services.fitsense.shared.infrastructure.mail.EnvioDeCorreo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * ELIMINACION WEB con la configuracion prevista para la landing: correo por Resend (servidor LOCAL que imita la API, sin
 * red ni creditos), enlace con el token en el FRAGMENTO ({@code https://koralabs.fit/eliminar-cuenta.html#token=…}, la ruta definitiva de la landing, que el
 * navegador no envia al servidor de la pagina) y CORS solo para {@code koralabs.fit} y {@code www.koralabs.fit}.
 * Completa {@code EliminacionWebIT} (SMTP): confirmacion cancelada, borrado pendiente y reanudacion, CORS y fugas del
 * token. Cuentas sinteticas, PostgreSQL desechable.
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false", "fitsense.ai.api-token=",
        "fitsense.mail.transport=resend",
        "fitsense.mail.from=no-reply@koralabs.fit",
        "fitsense.mail.from-name=Kora",
        "fitsense.mail.reply-to=support@koralabs.fit",
        "fitsense.mail.api-key=re_sintetica_SOLO_PRUEBAS_no_es_una_clave_real",
        "fitsense.account-deletion.web.link-template=https://koralabs.fit/eliminar-cuenta.html#token={token}",
        "fitsense.cors.allowed-origins=https://koralabs.fit,https://www.koralabs.fit",
        "fitsense.public-rate-limit.max-per-window=1000",
        "fitsense.account-deletion.retry-initial-delay-ms=3600000"
})
@DisplayName("Eliminacion web para la landing: Resend, token en el fragmento, CORS exacto, cancelacion, pendiente y"
        + " reintento, sin fugas")
class EliminacionWebLandingIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<JsonNode> RESEND = new CopyOnWriteArrayList<>();
    static final HttpServer SERVIDOR;

    static {
        try {
            SERVIDOR = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        SERVIDOR.createContext("/emails", ex -> {
            RESEND.add(JSON.readTree(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] r = ("{\"id\":\"re_sim_" + RESEND.size() + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            ex.getResponseBody().write(r);
            ex.close();
        });
        SERVIDOR.start();
    }

    @DynamicPropertySource
    static void resend(DynamicPropertyRegistry r) {
        r.add("fitsense.mail.api-base-url", () -> "http://127.0.0.1:" + SERVIDOR.getAddress().getPort());
    }

    @AfterAll
    static void parar() {
        SERVIDOR.stop(0);
    }

    static final String CLAVE = "Clave-web-123";
    static final AtomicInteger SEC = new AtomicInteger();
    static final Pattern ENLACE = Pattern.compile("https://koralabs\\.fit/eliminar-cuenta\\.html#token=([A-Za-z0-9_-]{43})");

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    @Autowired EnvioDeCorreo envio;
    @Autowired EliminacionDeCuentaService eliminacion;
    @Autowired PlatformTransactionManager transacciones;
    MockMvc http;

    @BeforeEach
    void preparar() {
        http = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        RESEND.clear();
    }

    MvcResult json(MockHttpServletRequestBuilder p, String cuerpo) throws Exception {
        return http.perform(p.contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn();
    }

    String cuenta() throws Exception {
        String email = "landing" + SEC.incrementAndGet() + "@pruebas.invalid";
        assertEquals(201, json(post("/api/v1/auth/register"), """
                {"email":"%s","password":"%s","firstName":"Sintetico","lastName":"Landing",
                 "timezone":"America/Lima","acceptsStudyParticipation":true}""".formatted(email, CLAVE))
                .getResponse().getStatus());
        return email;
    }

    int login(String email) throws Exception {
        return json(post("/api/v1/auth/login"), "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, CLAVE))
                .getResponse().getStatus();
    }

    MvcResult solicitar(String email) throws Exception {
        return json(post("/api/v1/account-deletion/requests"), "{\"email\":\"%s\"}".formatted(email));
    }

    MvcResult confirmar(String token, Boolean confirm) throws Exception {
        return json(post("/api/v1/account-deletion/confirm"), confirm == null ? "{\"token\":\"%s\"}".formatted(token)
                : "{\"token\":\"%s\",\"confirm\":%s}".formatted(token, confirm));
    }

    /** Pide el enlace y lo saca del correo enviado por Resend. */
    String enlaceDe(String email) throws Exception {
        assertEquals(202, solicitar(email).getResponse().getStatus());
        assertTrue(envio.esperarVacio(20_000));
        var correo = RESEND.get(RESEND.size() - 1);
        assertEquals(List.of(email), JSON.convertValue(correo.get("to"), List.class));
        Matcher m = ENLACE.matcher(correo.get("text").asText());
        assertTrue(m.find(), "el enlace lleva el token en el fragmento: " + correo.get("text").asText());
        return m.group(1);
    }

    int existe(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ? AND status = 'ACTIVE'", Integer.class,
                email);
    }

    @Test
    @DisplayName("correo existente: 202 y correo de Kora por Resend con el enlace #token=; inexistente: el mismo 202 y"
            + " ningun envio; solo se guarda el hash")
    void solicitudExistenteEInexistente(CapturedOutput salida) throws Exception {
        String email = cuenta();
        var existe = solicitar(email);
        assertTrue(envio.esperarVacio(20_000));
        assertEquals(1, RESEND.size());
        var correo = RESEND.get(0);
        assertEquals("Kora <no-reply@koralabs.fit>", correo.get("from").asText());
        assertEquals("support@koralabs.fit", correo.get("reply_to").asText());
        String texto = correo.get("text").asText();
        Matcher m = ENLACE.matcher(texto);
        assertTrue(m.find(), texto);
        assertFalse(texto.contains("?token="), "el token no va en la consulta (que llegaria al servidor de la landing)");
        String token = m.group(1);
        assertNotEquals(token, jdbc.queryForObject("SELECT token_hash FROM account_deletion_tokens t JOIN users u"
                + " USING (user_id) WHERE u.email = ?", String.class, email), "solo el hash");

        var noExiste = solicitar("nadie" + SEC.incrementAndGet() + "@pruebas.invalid");
        assertTrue(envio.esperarVacio(20_000));
        assertEquals(existe.getResponse().getStatus(), noExiste.getResponse().getStatus());
        assertEquals(existe.getResponse().getContentAsString(), noExiste.getResponse().getContentAsString());
        assertEquals(1, RESEND.size(), "ningun correo para una cuenta inexistente");
        assertFalse(salida.getAll().contains(token), "el token no llega al log");
        assertFalse(salida.getAll().contains(email), "el correo no llega al log");
    }

    @Test
    @DisplayName("token valido con confirmacion explicita: 200 DELETED y estado por referencia sin datos; reutilizado y"
            + " vencido: 400; abrir el enlace (GET) no borra")
    void tokenValidoReutilizadoYVencido() throws Exception {
        String email = cuenta();
        String token = enlaceDe(email);
        int abrir = http.perform(get("/api/v1/account-deletion/confirm").param("token", token)).andReturn()
                .getResponse().getStatus();
        assertTrue(abrir == 405 || abrir == 404 || abrir == 401 || abrir == 403, "GET no confirma: " + abrir);
        assertEquals(1, existe(email), "abrir o previsualizar el enlace no borra nada");
        var hecho = confirmar(token, true);
        assertEquals(200, hecho.getResponse().getStatus(), hecho.getResponse().getContentAsString());
        var cuerpo = JSON.readTree(hecho.getResponse().getContentAsString());
        assertEquals("DELETED", cuerpo.get("status").asText());
        assertEquals("no-store", hecho.getResponse().getHeader("Cache-Control"));
        var estado = http.perform(get("/api/v1/account-deletion/requests/{id}", cuerpo.get("deletionId").asText()))
                .andReturn().getResponse().getContentAsString();
        assertTrue(estado.contains("DELETED") && !estado.contains("@") && !estado.contains("Sintetico"),
                "el estado no expone datos de la cuenta: " + estado);
        assertEquals(400, confirmar(token, true).getResponse().getStatus(), "reutilizado");

        String otro = cuenta();
        String vencido = enlaceDe(otro);
        // Vencido: emitido hace 2 h con 30 min de vigencia (ck_adt_caducidad exige expires_at > created_at).
        jdbc.update("UPDATE account_deletion_tokens SET created_at = now() - interval '2 hours', expires_at = now()"
                + " - interval '90 minutes' WHERE user_id = (SELECT user_id FROM users WHERE email = ?)", otro);
        var r = confirmar(vencido, true);
        assertEquals(400, r.getResponse().getStatus());
        assertTrue(r.getResponse().getContentAsString().contains("no es valido o ha caducado"));
        assertEquals(1, existe(otro), "con un token vencido la cuenta sigue");
    }

    @Test
    @DisplayName("confirmacion cancelada: sin confirm=true, 400 CONFIRMACION_REQUERIDA, la cuenta sigue y el MISMO"
            + " enlace sirve despues")
    void confirmacionCancelada() throws Exception {
        String email = cuenta();
        String token = enlaceDe(email);
        for (Boolean confirm : new Boolean[]{null, false}) {
            var r = confirmar(token, confirm);
            assertEquals(400, r.getResponse().getStatus());
            assertTrue(r.getResponse().getContentAsString().contains("CONFIRMACION_REQUERIDA"));
        }
        assertEquals(1, existe(email));
        assertEquals(200, login(email), "la cuenta sigue funcionando");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM account_deletion_tokens t JOIN users u USING"
                + " (user_id) WHERE u.email = ? AND used_at IS NOT NULL", Integer.class, email), "el token no se gasto");
        assertEquals(200, confirmar(token, true).getResponse().getStatus(), "y despues sirve para confirmar");
    }

    @Test
    @DisplayName("borrado que falla a mitad: 202 PENDING, la cuenta ya no entra, el estado dice PENDING y la reanudacion"
            + " lo completa (DELETED)")
    void pendienteYReintento() throws Exception {
        String email = cuenta();
        String token = enlaceDe(email);
        long userId = jdbc.queryForObject("SELECT user_id FROM users WHERE email = ?", Long.class, email);
        var bloqueado = new CountDownLatch(1);
        var soltar = new CountDownLatch(1);
        var hilo = new Thread(() -> new TransactionTemplate(transacciones).executeWithoutResult(s -> {
            jdbc.queryForList("SELECT 1 FROM user_consents WHERE user_id = ? FOR UPDATE", userId);
            bloqueado.countDown();
            try {
                soltar.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        hilo.start();
        assertTrue(bloqueado.await(10, TimeUnit.SECONDS));
        var r = confirmar(token, true);
        soltar.countDown();
        hilo.join();
        assertEquals(202, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        var cuerpo = JSON.readTree(r.getResponse().getContentAsString());
        assertEquals("PENDING", cuerpo.get("status").asText());
        assertEquals(401, login(email), "con el borrado pendiente la cuenta ya no entra");
        String ref = cuerpo.get("deletionId").asText();
        assertTrue(http.perform(get("/api/v1/account-deletion/requests/{id}", ref)).andReturn().getResponse()
                .getContentAsString().contains("PENDING"));
        assertEquals(1, eliminacion.reanudarPendientes(Duration.ZERO));
        assertTrue(http.perform(get("/api/v1/account-deletion/requests/{id}", ref)).andReturn().getResponse()
                .getContentAsString().contains("DELETED"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM users WHERE user_id = ?", Integer.class, userId));
        assertEquals(400, confirmar(token, true).getResponse().getStatus(), "el enlace ya no sirve");
    }

    @Test
    @DisplayName("CORS: koralabs.fit y www.koralabs.fit pueden llamar; cualquier otro origen (o http) no")
    void cors() throws Exception {
        for (String origen : List.of("https://koralabs.fit", "https://www.koralabs.fit")) {
            var r = http.perform(options("/api/v1/account-deletion/confirm").header("Origin", origen)
                    .header("Access-Control-Request-Method", "POST")
                    .header("Access-Control-Request-Headers", "content-type")).andReturn().getResponse();
            assertEquals(200, r.getStatus(), origen);
            assertEquals(origen, r.getHeader("Access-Control-Allow-Origin"));
            assertNull(r.getHeader("Access-Control-Allow-Credentials"), "sin credenciales (no hay cookies)");
            var s = http.perform(post("/api/v1/account-deletion/requests").header("Origin", origen)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nadie@pruebas.invalid\"}"))
                    .andReturn().getResponse();
            assertEquals(202, s.getStatus());
            assertEquals(origen, s.getHeader("Access-Control-Allow-Origin"));
        }
        for (String origen : List.of("https://evil.example", "http://koralabs.fit", "https://koralabs.fit.evil.example")) {
            var r = http.perform(options("/api/v1/account-deletion/confirm").header("Origin", origen)
                    .header("Access-Control-Request-Method", "POST")).andReturn().getResponse();
            assertEquals(403, r.getStatus(), origen);
            assertNull(r.getHeader("Access-Control-Allow-Origin"), origen);
        }
    }
}
