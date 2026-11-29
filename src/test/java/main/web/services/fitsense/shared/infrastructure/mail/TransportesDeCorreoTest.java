package main.web.services.fitsense.shared.infrastructure.mail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** Transportes HTTPS (Resend, Brevo) contra un servidor HTTP local simulado: nunca contra el proveedor real. */
@DisplayName("Correo · transportes resend y brevo contra un servidor simulado")
class TransportesDeCorreoTest {

    record Recibida(String metodo, String ruta, Map<String, List<String>> cabeceras, String cuerpo) {}

    HttpServer servidor;
    List<Recibida> recibidas = new CopyOnWriteArrayList<>();
    volatile int estado = 200;
    volatile String respuesta = "{\"message\":\"persona@pruebas.invalid rechazada\"}";
    /** Modos del servidor simulado: responde, tarda mas que el timeout o corta la conexion sin responder. */
    volatile String modo = "responde";
    URI base;
    final HttpClient http = HttpClient.newHttpClient();
    final TransportesDeCorreo.Remitente remitente = new TransportesDeCorreo.Remitente("no-reply@pruebas.invalid", "Kora");
    final TransportesDeCorreo.Remitente conRespuesta =
            new TransportesDeCorreo.Remitente("no-reply@pruebas.invalid", "Kora", "soporte@pruebas.invalid");
    final CorreoSaliente.Mensaje mensaje = new CorreoSaliente.Mensaje("PRUEBA", "persona@pruebas.invalid",
            "Asunto \"con comillas\"", "Linea 1\nCodigo: abc_DEF-123");
    final CorreoSaliente.Mensaje conHtml = new CorreoSaliente.Mensaje("PRUEBA", "persona@pruebas.invalid",
            "Recuperación de contraseña — Kora", "Codigo: abc_DEF-123", "<p>Codigo: <b>abc_DEF-123</b></p>");

    @BeforeEach
    void arrancar() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        servidor.createContext("/", ex -> {
            var cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            recibidas.add(new Recibida(ex.getRequestMethod(), ex.getRequestURI().getPath(), ex.getRequestHeaders(),
                    cuerpo));
            switch (modo) {
                case "corta" -> {
                    ex.close(); // sin cabeceras de respuesta: el cliente ve la conexion cortada
                    return;
                }
                case "tarda" -> {
                    try {
                        Thread.sleep(3000);
                    } catch (InterruptedException ignorada) {
                        Thread.currentThread().interrupt();
                    }
                }
                default -> {
                }
            }
            byte[] r = respuesta.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(estado, r.length);
            ex.getResponseBody().write(r);
            ex.close();
        });
        servidor.start();
        base = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort());
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    JsonNode json(String s) throws Exception {
        return new ObjectMapper().readTree(s);
    }

    CorreoSaliente resend(Duration timeout) {
        return TransportesDeCorreo.resend(http, base, "clave-sintetica", conRespuesta, timeout);
    }

    @Test
    @DisplayName("resend: POST /emails con Bearer y JSON escapado")
    void resend() throws Exception {
        var c = TransportesDeCorreo.resend(http, base, "clave-sintetica", remitente, Duration.ofSeconds(5));
        c.enviar(mensaje);
        var r = recibidas.get(0);
        assertEquals("POST", r.metodo());
        assertEquals("/emails", r.ruta());
        assertEquals("Bearer clave-sintetica", r.cabeceras().get("Authorization").get(0));
        var j = json(r.cuerpo());
        assertEquals("Kora <no-reply@pruebas.invalid>", j.get("from").asText());
        assertEquals("persona@pruebas.invalid", j.get("to").get(0).asText());
        assertEquals("Asunto \"con comillas\"", j.get("subject").asText());
        assertEquals("Linea 1\nCodigo: abc_DEF-123", j.get("text").asText());
        assertFalse(j.has("reply_to"), "sin Reply-To configurado no se envia");
        assertFalse(j.has("html"), "sin HTML, solo texto");
        assertEquals("resend", c.transporte());
        assertTrue(c.entregaReal());
    }

    @Test
    @DisplayName("resend: Reply-To, HTML y texto, Idempotency-Key del mensaje; devuelve el id de Resend")
    void resendCompleto() throws Exception {
        respuesta = "{\"id\":\"4ef9a417-02e9-4d39-ad75-9611e0fcc33c\"}";
        var c = resend(Duration.ofSeconds(5));
        assertEquals("4ef9a417-02e9-4d39-ad75-9611e0fcc33c", c.enviar(conHtml));
        var r = recibidas.get(0);
        var j = json(r.cuerpo());
        assertEquals("soporte@pruebas.invalid", j.get("reply_to").asText());
        assertEquals("<p>Codigo: <b>abc_DEF-123</b></p>", j.get("html").asText());
        assertEquals("Codigo: abc_DEF-123", j.get("text").asText());
        assertEquals("Recuperación de contraseña — Kora", j.get("subject").asText(), "UTF-8 intacto");
        assertEquals(conHtml.idempotencia(), r.cabeceras().get("Idempotency-key").get(0));
        assertTrue(conHtml.idempotencia().startsWith("PRUEBA/") && conHtml.idempotencia().length() <= 256);
    }

    @Test
    @DisplayName("idempotencia: el mismo mensaje repite su clave; dos mensajes (dos codigos) nunca la comparten")
    void idempotencia() {
        var c = resend(Duration.ofSeconds(5));
        var otro = new CorreoSaliente.Mensaje("PRUEBA", "persona@pruebas.invalid", "A", "Codigo: OTRO", null);
        c.enviar(conHtml);
        c.enviar(conHtml);
        c.enviar(otro);
        var claves = recibidas.stream().map(r -> r.cabeceras().get("Idempotency-key").get(0)).toList();
        assertEquals(claves.get(0), claves.get(1));
        assertNotEquals(claves.get(0), claves.get(2));
    }

    @Test
    @DisplayName("brevo: POST /v3/smtp/email con api-key y el formato de Brevo")
    void brevo() throws Exception {
        estado = 201;
        var c = TransportesDeCorreo.brevo(http, base, "clave-sintetica", remitente, Duration.ofSeconds(5));
        c.enviar(mensaje);
        var r = recibidas.get(0);
        assertEquals("/v3/smtp/email", r.ruta());
        assertEquals("clave-sintetica", r.cabeceras().get("Api-key").get(0));
        var j = json(r.cuerpo());
        assertEquals("no-reply@pruebas.invalid", j.get("sender").get("email").asText());
        assertEquals("Kora", j.get("sender").get("name").asText());
        assertEquals("persona@pruebas.invalid", j.get("to").get(0).get("email").asText());
        assertEquals("Linea 1\nCodigo: abc_DEF-123", j.get("textContent").asText());
        TransportesDeCorreo.brevo(http, base, "k", conRespuesta, Duration.ofSeconds(5)).enviar(conHtml);
        var j2 = json(recibidas.get(1).cuerpo());
        assertEquals("soporte@pruebas.invalid", j2.get("replyTo").get("email").asText());
        assertEquals("<p>Codigo: <b>abc_DEF-123</b></p>", j2.get("htmlContent").asText());
    }

    @Test
    @DisplayName("rechazo del proveedor: excepcion con el codigo HTTP y sin el cuerpo (que repite el destinatario)")
    void rechazo() {
        estado = 422;
        var c = TransportesDeCorreo.resend(http, base, "k", remitente, Duration.ofSeconds(5));
        var e = assertThrows(CorreoSaliente.CorreoNoEnviadoException.class, () -> c.enviar(mensaje));
        assertEquals("resend: HTTP 422", e.getMessage());
        assertFalse(e.getMessage().contains("@"));
    }

    @Test
    @DisplayName("clasificacion: 401, 403 (dominio no autorizado) y 422 definitivos; 429 y 5xx se pueden reintentar")
    void clasificacion() {
        var c = resend(Duration.ofSeconds(5));
        for (int codigo : new int[]{400, 401, 403, 404, 409, 422, 429, 500, 502, 503}) {
            estado = codigo;
            var e = assertThrows(CorreoSaliente.CorreoNoEnviadoException.class, () -> c.enviar(conHtml));
            assertEquals("resend: HTTP " + codigo, e.getMessage());
            assertEquals(codigo == 429 || codigo >= 500, e.reintentable(), "HTTP " + codigo);
            assertFalse(e.getMessage().contains("clave-sintetica"));
        }
    }

    @Test
    @DisplayName("timeout: excepcion reintentable y sin datos")
    void timeout() {
        modo = "tarda";
        var c = resend(Duration.ofMillis(500));
        var e = assertThrows(CorreoSaliente.CorreoNoEnviadoException.class, () -> c.enviar(conHtml));
        assertEquals("resend: HttpTimeoutException", e.getMessage());
        assertTrue(e.reintentable());
    }

    @Test
    @DisplayName("corte de conexion sin respuesta: excepcion reintentable y sin datos")
    void corte() {
        modo = "corta";
        var c = resend(Duration.ofSeconds(5));
        var e = assertThrows(CorreoSaliente.CorreoNoEnviadoException.class, () -> c.enviar(conHtml));
        assertTrue(e.getMessage().startsWith("resend: ") && e.reintentable(), e.getMessage());
        assertFalse(e.getMessage().contains("@"));
    }

    @Test
    @DisplayName("proveedor inalcanzable: excepcion sin datos")
    void inalcanzable() {
        servidor.stop(0);
        var c = TransportesDeCorreo.brevo(http, base, "k", remitente, Duration.ofSeconds(2));
        var e = assertThrows(CorreoSaliente.CorreoNoEnviadoException.class, () -> c.enviar(mensaje));
        assertTrue(e.getMessage().startsWith("brevo: "), e.getMessage());
        assertTrue(e.reintentable());
    }

    @Test
    @DisplayName("el id del proveedor solo se devuelve si es seguro registrarlo")
    void identificador() {
        assertEquals("re_123-abc", TransportesDeCorreo.identificador("{\"id\":\"re_123-abc\"}"));
        assertEquals("<1@relay.invalid>", TransportesDeCorreo.identificador("{\"messageId\":\"<1@relay.invalid>\"}"));
        assertNull(TransportesDeCorreo.identificador("{\"id\":\"a\\nCORREO_ENVIADO falso\"}"), "nada que altere el log");
        assertNull(TransportesDeCorreo.identificador("no es json"));
        assertNull(TransportesDeCorreo.identificador(""));
    }

    @Test
    @DisplayName("el mensaje no muestra destinatario ni cuerpo en toString (logs)")
    void toStringSinDatos() {
        assertFalse(mensaje.toString().contains("persona@"));
        assertFalse(mensaje.toString().contains("abc_DEF"));
        assertFalse(conHtml.toString().contains("abc_DEF"));
    }

    @Test
    @DisplayName("none no entrega; la configuracion incompleta o un Reply-To invalido impiden arrancar")
    void configuracion() {
        var conf = new CorreoConfiguracion();
        var none = conf.correoSaliente("none", "", "Kora", "", "", "", 10, null);
        assertFalse(none.entregaReal());
        assertThrows(IllegalStateException.class,
                () -> conf.correoSaliente("resend", "no-reply@pruebas.invalid", "Kora", "", "", "", 10, null));
        assertThrows(IllegalStateException.class,
                () -> conf.correoSaliente("resend", "no-es-correo", "Kora", "k", "", "", 10, null));
        assertThrows(IllegalStateException.class,
                () -> conf.correoSaliente("brevo", "no-reply@pruebas.invalid", "Kora", "k", "http://otro.invalid", "",
                        10, null));
        assertThrows(IllegalStateException.class,
                () -> conf.correoSaliente("sendgrid", "no-reply@pruebas.invalid", "Kora", "k", "", "", 10, null));
        var e = assertThrows(IllegalStateException.class,
                () -> conf.correoSaliente("resend", "no-reply@pruebas.invalid", "Kora", "k", "", "no-es-correo", 10,
                        null));
        assertTrue(e.getMessage().contains("FITSENSE_MAIL_REPLY_TO"));
        assertEquals("resend",
                conf.correoSaliente("resend", "no-reply@pruebas.invalid", "Kora", "k", "", "", 10, null).transporte());
        assertEquals("resend", conf.correoSaliente("resend", "no-reply@pruebas.invalid", "Kora", "k", "",
                " soporte@pruebas.invalid ", 10, null).transporte());
    }
}
