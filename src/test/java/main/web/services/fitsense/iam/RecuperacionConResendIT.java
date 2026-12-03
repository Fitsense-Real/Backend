package main.web.services.fitsense.iam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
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
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * R1 · Recuperacion de contrasena de punta a punta con {@code fitsense.mail.transport=resend} y
 * {@code fitsense.password-reset.delivery=email}, la configuracion de produccion, contra un servidor HTTP LOCAL que
 * imita la API de Resend: sin red, sin creditos y sin la clave real. Base PostgreSQL desechable y cuentas sinteticas.
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false",
        "fitsense.ai.api-token=",
        "fitsense.password-reset.delivery=email",
        "fitsense.mail.transport=resend",
        "fitsense.mail.from=no-reply@koralabs.fit",
        "fitsense.mail.from-name=Kora",
        "fitsense.mail.reply-to=support@koralabs.fit",
        "fitsense.mail.api-key=" + RecuperacionConResendIT.CLAVE_API,
        "fitsense.public-rate-limit.max-per-window=50",
        // La vigencia que el propietario usa en su entorno: el correo debe decir la misma que aplica el servicio.
        "fitsense.password-reset.ttl-minutes=10"
})
@DisplayName("R1 · recuperacion con Resend (simulado): correo, Reply-To, HTML, un solo codigo vigente, fallos y logs")
class RecuperacionConResendIT {

    static final String CLAVE_API = "re_sintetica_SOLO_PRUEBAS_no_es_una_clave_real";
    static final String CLAVE = "Clave-original-123";
    static final String NUEVA = "Clave-nueva-456";
    static final ObjectMapper JSON = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    record Peticion(String autorizacion, String idempotencia, JsonNode cuerpo) {}

    static final List<Peticion> RESEND = new CopyOnWriteArrayList<>();
    /** Respuestas programadas (codigo HTTP); vacia: 200 con un id. */
    static final ConcurrentLinkedQueue<Integer> GUION = new ConcurrentLinkedQueue<>();
    static final HttpServer SERVIDOR;

    static {
        try {
            SERVIDOR = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        SERVIDOR.createContext("/emails", ex -> {
            var cuerpo = JSON.readTree(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            RESEND.add(new Peticion(ex.getRequestHeaders().getFirst("Authorization"),
                    ex.getRequestHeaders().getFirst("Idempotency-Key"), cuerpo));
            Integer estado = GUION.poll();
            int e = estado == null ? 200 : estado;
            byte[] r = (e == 200 ? "{\"id\":\"re_sim_" + RESEND.size() + "\"}"
                    : "{\"statusCode\":" + e + ",\"message\":\"rechazado para " + cuerpo.get("to").get(0).asText()
                    + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(e, r.length);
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

    static final AtomicInteger SECUENCIA = new AtomicInteger();

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    @Autowired EnvioDeCorreo envio;
    MockMvc http;

    @BeforeEach
    void preparar() {
        http = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        RESEND.clear();
        GUION.clear();
    }

    MvcResult json(MockHttpServletRequestBuilder p, String cuerpo) throws Exception {
        return http.perform(p.contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn();
    }

    String cuenta() throws Exception {
        String email = "resend" + SECUENCIA.incrementAndGet() + "@pruebas.invalid";
        assertEquals(201, json(post("/api/v1/auth/register"), """
                {"email":"%s","password":"%s","firstName":"Sintetico","lastName":"Resend",
                 "timezone":"America/Lima","acceptsStudyParticipation":false}""".formatted(email, CLAVE))
                .getResponse().getStatus());
        return email;
    }

    String login(String email, String clave) throws Exception {
        var r = json(post("/api/v1/auth/login"), "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, clave));
        if (r.getResponse().getStatus() != 200) return null;
        return JSON.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    MvcResult solicitar(String email) throws Exception {
        return json(post("/api/v1/auth/password-reset/request"), "{\"email\":\"%s\"}".formatted(email));
    }

    MvcResult confirmar(String codigo, String clave) throws Exception {
        return json(post("/api/v1/auth/password-reset/confirm"),
                "{\"token\":\"%s\",\"newPassword\":\"%s\"}".formatted(codigo, clave));
    }

    void esperar() throws Exception {
        assertTrue(envio.esperarVacio(20_000), "la cola de envio termina");
    }

    static String codigo(Peticion p) {
        Matcher m = Pattern.compile("Tu código de recuperación es:\\s+([A-Za-z0-9_-]{43})")
                .matcher(p.cuerpo().get("text").asText());
        assertTrue(m.find(), "el texto plano lleva el codigo");
        return m.group(1);
    }

    void logSeguro(CapturedOutput salida, String email, String... codigos) {
        String log = salida.getAll();
        assertFalse(log.contains(CLAVE_API), "la API key nunca sale en el log");
        assertFalse(log.contains(email), "el destinatario nunca sale en el log");
        for (String c : codigos) assertFalse(log.contains(c), "el codigo nunca sale en el log");
        assertFalse(log.contains(CLAVE) || log.contains(NUEVA), "ninguna contrasena sale en el log");
    }

    @Test
    @DisplayName("flujo completo: correo de Kora con Reply-To, texto y HTML; solo vale el ultimo codigo; un solo uso;"
            + " sesiones anteriores revocadas")
    void flujoCompleto(CapturedOutput salida) throws Exception {
        String email = cuenta();
        String antiguo = login(email, CLAVE);

        var r1 = solicitar(email);
        var r2 = solicitar(email);
        assertEquals(202, r1.getResponse().getStatus());
        assertEquals(202, r2.getResponse().getStatus());
        esperar();
        assertEquals(2, RESEND.size(), "un correo por solicitud, sin duplicados");

        var p = RESEND.get(1);
        assertEquals("Bearer " + CLAVE_API, p.autorizacion());
        assertEquals("Kora <no-reply@koralabs.fit>", p.cuerpo().get("from").asText());
        assertEquals(List.of(email), JSON.convertValue(p.cuerpo().get("to"), List.class));
        assertEquals("support@koralabs.fit", p.cuerpo().get("reply_to").asText());
        assertEquals("Recuperación de contraseña — Kora", p.cuerpo().get("subject").asText());
        String primero = codigo(RESEND.get(0));
        String segundo = codigo(p);
        assertNotEquals(primero, segundo);
        String html = p.cuerpo().get("html").asText();
        assertTrue(html.contains(">" + segundo + "</td>"), "el mismo codigo en el HTML");
        assertTrue(html.contains("Recupera tu contraseña") && html.contains("background-color:#FFFFFF"));
        assertEquals(1, html.split("<img", -1).length - 1, "una sola imagen: el simbolo oficial");
        assertTrue(html.contains("href=\"mailto:support@koralabs.fit\""), "pie con el contacto (el Reply-To)");
        assertTrue(p.cuerpo().get("text").asText().contains("Válido durante 10 minutos.")
                && html.contains("Válido durante 10 minutos."), "la vigencia configurada, en los dos");
        assertTrue(html.contains("<img src=\"https://koralabs.fit/assets/apple-touch-icon.png\"")
                && html.contains("alt=\"Kora\""), "simbolo oficial de Kora (URL publica por omision) con texto alternativo");
        assertEquals(600, jdbc.queryForObject("SELECT round(extract(epoch FROM t.expires_at - t.created_at))::int FROM"
                + " password_reset_tokens t JOIN users u USING (user_id) WHERE u.email = ? ORDER BY t.token_id DESC LIMIT 1",
                Integer.class, email), "y el codigo caduca de verdad a los 10 minutos");
        assertNotNull(RESEND.get(0).idempotencia());
        assertNotEquals(RESEND.get(0).idempotencia(), p.idempotencia(), "dos codigos, dos claves de idempotencia");

        assertEquals(400, confirmar(primero, NUEVA).getResponse().getStatus(), "#102: el anterior ya no vale");
        assertEquals(204, confirmar(segundo, NUEVA).getResponse().getStatus());
        assertEquals(401, http.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + antiguo))
                .andReturn().getResponse().getStatus(), "las sesiones anteriores se revocan");
        assertNull(login(email, CLAVE));
        assertNotNull(login(email, NUEVA), "la contrasena se actualizo");
        var reuso = confirmar(segundo, "Otra-clave-789");
        assertEquals(400, reuso.getResponse().getStatus(), "el codigo usado ya no vale");
        assertEquals("El codigo de recuperacion no es valido o ha caducado.",
                JSON.readTree(reuso.getResponse().getContentAsString()).get("message").asText());

        for (var r : List.of(r1, r2, reuso)) {
            String publico = r.getResponse().getContentAsString() + r.getResponse().getHeaderNames();
            assertFalse(publico.contains(CLAVE_API) || publico.toLowerCase().contains("resend"),
                    "las respuestas publicas no dicen nada del proveedor ni de su clave");
        }
        assertTrue(salida.getAll().contains("CORREO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend intento=1"
                + " id_proveedor=re_sim_"));
        logSeguro(salida, email, primero, segundo);
    }

    @Test
    @DisplayName("correo inexistente: misma respuesta y ninguna llamada a Resend")
    void sinEnumeracion() throws Exception {
        String email = cuenta();
        var existe = solicitar(email);
        var noExiste = solicitar("nadie" + SECUENCIA.incrementAndGet() + "@pruebas.invalid");
        esperar();
        assertEquals(existe.getResponse().getStatus(), noExiste.getResponse().getStatus());
        assertEquals(existe.getResponse().getContentAsString(), noExiste.getResponse().getContentAsString());
        assertEquals(1, RESEND.size(), "solo la cuenta real genera un envio");
    }

    @Test
    @DisplayName("Resend responde 429 y luego acepta: un reintento con la MISMA Idempotency-Key y el codigo funciona")
    void limiteDeResend(CapturedOutput salida) throws Exception {
        String email = cuenta();
        GUION.add(429);
        assertEquals(202, solicitar(email).getResponse().getStatus());
        esperar();
        assertEquals(2, RESEND.size());
        assertEquals(RESEND.get(0).idempotencia(), RESEND.get(1).idempotencia(), "el reintento no duplica el correo");
        String c = codigo(RESEND.get(1));
        assertEquals(204, confirmar(c, NUEVA).getResponse().getStatus());
        logSeguro(salida, email, c);
    }

    @Test
    @DisplayName("Resend rechaza la clave (401) o falla (500): 202 igual, sin reintentos infinitos, CORREO_NO_ENVIADO")
    void resendFalla(CapturedOutput salida) throws Exception {
        String email = cuenta();
        GUION.add(401);
        var r = solicitar(email);
        esperar();
        assertEquals(202, r.getResponse().getStatus(), "la respuesta no depende del proveedor (no enumera)");
        assertEquals(1, RESEND.size(), "una clave incorrecta no se reintenta");
        assertTrue(salida.getAll().contains("causa=resend: HTTP 401 reintentable=false"));

        RESEND.clear();
        GUION.add(500);
        GUION.add(500);
        GUION.add(500);
        assertEquals(202, solicitar(email).getResponse().getStatus());
        esperar();
        assertEquals(2, RESEND.size(), "como mucho dos intentos");
        assertTrue(salida.getAll().contains("CORREO_NO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend"
                + " intentos=2"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens t JOIN users u USING (user_id)"
                + " WHERE u.email = ? AND used_at IS NULL", Integer.class, email), "un unico codigo vigente");
        logSeguro(salida, email, codigo(RESEND.get(0)));
    }
}
