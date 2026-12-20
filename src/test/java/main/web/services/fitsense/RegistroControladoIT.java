package main.web.services.fitsense;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static main.web.services.fitsense.FlywayPorPerfilIT.arrancar;
import static main.web.services.fitsense.FlywayPorPerfilIT.causa;
import static main.web.services.fitsense.FlywayPorPerfilIT.falla;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Registro controlado con la aplicacion REAL (perfil {@code prod}, PostgreSQL desechable, datos sinteticos): el
 * interruptor {@code fitsense.registration.enabled} (cerrado por omision en PRODUCTION), la aceptacion obligatoria de
 * los documentos vigentes en STAGING/PRODUCTION, la marca de cuenta sintetica que decide el servidor y el inicio de
 * sesion de las cuentas existentes con el registro cerrado.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Registro controlado: interruptor, aceptacion obligatoria, cuentas sinteticas y login con el registro cerrado")
class RegistroControladoIT {

    static PostgreSQLContainer bd;
    static final ObjectMapper JSON = new ObjectMapper();
    static final String CLAVE = "Clave-Sintetica-123";

    @BeforeAll
    static void base() {
        bd = new PostgreSQLContainer("postgres:16-alpine");
        bd.start();
    }

    @AfterAll
    static void fin() {
        bd.stop();
    }

    static String[] con(List<String> docs, String... extra) {
        var a = new ArrayList<>(List.of("--fitsense.flyway.migrate=true",
                "--fitsense.cors.allowed-origins=https://panel.pruebas.invalid",
                // El valor por omision del jar (la configuracion de pruebas usa otro).
                "--fitsense.synthetic-accounts.email-suffixes=.invalid"));
        a.addAll(docs);
        a.addAll(List.of(extra));
        return a.toArray(String[]::new);
    }

    record Respuesta(int estado, JsonNode cuerpo) {}

    static Respuesta pedir(ConfigurableApplicationContext app, String metodo, String ruta, String cuerpo)
            throws Exception {
        int puerto = Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));
        var b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta))
                .header("X-Forwarded-Proto", "https").header("Content-Type", "application/json");
        b = cuerpo == null ? b.method(metodo, HttpRequest.BodyPublishers.noBody())
                : b.method(metodo, HttpRequest.BodyPublishers.ofString(cuerpo));
        var r = HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Respuesta(r.statusCode(), r.body().isBlank() ? null : JSON.readTree(r.body()));
    }

    static String correo(String dominio) {
        return "registro-" + UUID.randomUUID().toString().substring(0, 8) + "@" + dominio;
    }

    /** Registro como lo hace Mobile: participa y envia las tres versiones que leyo (o ninguna). */
    static Respuesta registrar(ConfigurableApplicationContext app, String email, String t, String p, String c)
            throws Exception {
        var versiones = t == null ? "" : ",\"acceptedTermsVersion\":\"%s\",\"acceptedPrivacyVersion\":\"%s\",\"acceptedStudyConsentVersion\":\"%s\""
                .formatted(t, p, c);
        return pedir(app, "POST", "/api/v1/auth/register", """
                {"email":"%s","password":"%s","firstName":"Sintetico","lastName":"Registro","timezone":"UTC",
                 "acceptsStudyParticipation":true%s}""".formatted(email, CLAVE, versiones));
    }

    static int login(ConfigurableApplicationContext app, String email) throws Exception {
        return pedir(app, "POST", "/api/v1/auth/login",
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, CLAVE)).estado();
    }

    static void cerrado(Respuesta r, String motivo) {
        assertEquals(422, r.estado(), String.valueOf(r.cuerpo()));
        assertEquals("REGISTRO_NO_DISPONIBLE", r.cuerpo().get("details").get(0).asText(), r.cuerpo().toString());
        assertEquals(motivo, r.cuerpo().get("details").get(1).asText());
        String m = r.cuerpo().get("message").asText();
        // Mobile muestra el mensaje tal cual y no debe confundirlo con un problema de documentos.
        assertFalse(m.contains("tienes que aceptar") || m.contains("no es la vigente")
                || m.toLowerCase().contains("no hay una version aprobada"), m);
    }

    long cuentas(String email) {
        var ds = new org.springframework.jdbc.datasource.DriverManagerDataSource(bd.getJdbcUrl(), bd.getUsername(),
                bd.getPassword());
        return new JdbcTemplate(ds).queryForObject("SELECT count(*) FROM users WHERE email = ?", Long.class, email);
    }

    static List<String> conEntorno(List<String> docs, String entorno) {
        var r = new ArrayList<>(docs);
        r.add("--fitsense.deployment.environment=" + entorno);
        return r;
    }

    // ------------------------------------------------------------------ PRODUCTION

    @Test
    @DisplayName("PRODUCTION sin interruptor ni documentos: registro cerrado (REGISTRO_DESHABILITADO), sin cuenta creada")
    void produccionCerradaPorOmision(CapturedOutput salida) throws Exception {
        try (var app = arrancar("prod", bd, con(List.of()))) {
            var docs = pedir(app, "GET", "/api/v1/legal-documents", null);
            assertFalse(docs.cuerpo().get("registrationOpen").asBoolean(), docs.cuerpo().toString());
            String email = correo("pruebas.invalid");
            cerrado(registrar(app, email, null, null, null), "REGISTRO_DESHABILITADO");
            assertEquals(0, cuentas(email));
        }
        assertTrue(salida.getAll().contains("REGISTRO abierto=false interruptor=false entorno=PRODUCTION"));
    }

    @Test
    @DisplayName("PRODUCTION con los documentos de Landing pero sin interruptor: sigue cerrado")
    void produccionConDocumentosSinInterruptor() throws Exception {
        try (var app = arrancar("prod", bd, con(DocumentosLegalesProduccionIT.landing()))) {
            assertFalse(pedir(app, "GET", "/api/v1/legal-documents", null).cuerpo().get("registrationOpen")
                    .asBoolean());
            cerrado(registrar(app, correo("pruebas.invalid"), "T-1", "P-1", "C-1"), "REGISTRO_DESHABILITADO");
        }
    }

    @Test
    @DisplayName("PRODUCTION con interruptor y sin documentos: cerrado (SIN_DOCUMENTOS_VIGENTES), no hay nada que aceptar")
    void produccionAbiertaSinDocumentos() throws Exception {
        try (var app = arrancar("prod", bd, con(List.of(), "--fitsense.registration.enabled=true"))) {
            assertFalse(pedir(app, "GET", "/api/v1/legal-documents", null).cuerpo().get("registrationOpen")
                    .asBoolean());
            cerrado(registrar(app, correo("pruebas.invalid"), null, null, null), "SIN_DOCUMENTOS_VIGENTES");
        }
    }

    @Test
    @DisplayName("PRODUCTION abierta: aceptar los tres documentos vigentes es OBLIGATORIO aunque enforce-on-signup=false")
    void produccionAbiertaExigeAceptacion() throws Exception {
        try (var app = arrancar("prod", bd, con(DocumentosLegalesProduccionIT.landing(),
                "--fitsense.registration.enabled=true", "--fitsense.consent.enforce-on-signup=false"))) {
            var docs = pedir(app, "GET", "/api/v1/legal-documents", null).cuerpo();
            assertTrue(docs.get("registrationOpen").asBoolean(), docs.toString());
            assertTrue(docs.get("enforcedOnSignup").asBoolean(), "la API informa la exigencia efectiva");
            for (var d : docs.get("documents")) assertTrue(d.get("requiredForSignup").asBoolean(), d.toString());

            String sin = correo("pruebas.invalid");
            var r = registrar(app, sin, null, null, null);
            assertEquals(422, r.estado());
            assertEquals("CONSENTIMIENTO_REQUERIDO", r.cuerpo().get("details").get(0).asText());
            assertEquals(0, cuentas(sin));

            var vieja = registrar(app, correo("pruebas.invalid"), "T-1", "P-1", "C-9");
            assertEquals("VERSION_NO_VIGENTE", vieja.cuerpo().get("details").get(0).asText());

            String email = correo("pruebas.invalid");
            assertEquals(201, registrar(app, email, "T-1", "P-1", "C-1").estado());
            assertEquals(200, login(app, email));
        }
    }

    @Test
    @DisplayName("las cuentas existentes inician sesion con el registro cerrado; las nuevas no se crean")
    void loginConRegistroCerrado() throws Exception {
        String email = correo("pruebas.invalid");
        try (var app = arrancar("prod", bd, con(DocumentosLegalesProduccionIT.landing(),
                "--fitsense.registration.enabled=true"))) {
            assertEquals(201, registrar(app, email, "T-1", "P-1", "C-1").estado());
        }
        try (var app = arrancar("prod", bd, con(DocumentosLegalesProduccionIT.landing(),
                "--fitsense.registration.enabled=false"))) {
            assertEquals(200, login(app, email), "cerrar el registro no toca a las cuentas existentes");
            cerrado(registrar(app, correo("pruebas.invalid"), "T-1", "P-1", "C-1"), "REGISTRO_DESHABILITADO");
        }
    }

    @Test
    @DisplayName("valor del interruptor que no es true/false: no arranca")
    void interruptorInvalido() {
        var t = falla(() -> arrancar("prod", bd, con(List.of(), "--fitsense.registration.enabled=si")).close());
        assertTrue(causa(t, "fitsense.registration.enabled=si no es valido"), String.valueOf(t));
    }

    // ------------------------------------------------------------------ STAGING (Render)

    @Test
    @DisplayName("STAGING con los documentos *-STG-* del panel: abierto por omision; exige aceptarlos y registra")
    void stagingDeRender(CapturedOutput salida) throws Exception {
        try (var app = arrancar("prod", bd, con(conEntorno(DocumentosLegalesProduccionIT.stagingDeRender(),
                "STAGING")))) {
            var docs = pedir(app, "GET", "/api/v1/legal-documents", null).cuerpo();
            assertTrue(docs.get("registrationOpen").asBoolean(), docs.toString());
            assertTrue(docs.get("enforcedOnSignup").asBoolean());
            var r = registrar(app, correo("pruebas.invalid"), null, null, null);
            assertEquals("CONSENTIMIENTO_REQUERIDO", r.cuerpo().get("details").get(0).asText());
            String email = correo("pruebas.invalid");
            assertEquals(201, registrar(app, email, "T-STG-2026-11-29", "P-STG-2026-11-29", "CI-STG-2026-11-29")
                    .estado());
            assertEquals(200, login(app, email));
        }
        assertTrue(salida.getAll().contains("REGISTRO abierto=true interruptor=true entorno=STAGING"
                + " aceptacion_obligatoria=true"));
        assertTrue(salida.getAll().contains("CUENTAS_SINTETICAS sufijos=.invalid"));
    }

    @Test
    @DisplayName("STAGING con FITSENSE_REGISTRATION_ENABLED=false: cerrado")
    void stagingCerrado() throws Exception {
        try (var app = arrancar("prod", bd, con(conEntorno(DocumentosLegalesProduccionIT.stagingDeRender(),
                "STAGING"), "--fitsense.registration.enabled=false"))) {
            cerrado(registrar(app, correo("pruebas.invalid"), "T-STG-2026-11-29", "P-STG-2026-11-29",
                    "CI-STG-2026-11-29"), "REGISTRO_DESHABILITADO");
        }
    }
}
