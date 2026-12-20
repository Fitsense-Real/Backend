package main.web.services.fitsense;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static main.web.services.fitsense.FlywayPorPerfilIT.arrancar;
import static main.web.services.fitsense.FlywayPorPerfilIT.causa;
import static main.web.services.fitsense.FlywayPorPerfilIT.falla;
import static org.junit.jupiter.api.Assertions.*;

/**
 * La aplicacion REAL con el perfil {@code prod} y una base PostgreSQL desechable: el entorno real (no el perfil) decide
 * las reglas de los documentos legales. Railway no declara nada (PRODUCTION); Render declara STAGING. Datos sinteticos.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Documentos legales con el perfil prod: produccion exige koralabs.fit y T/P/C-n; staging no; sin documentos arranca")
class DocumentosLegalesProduccionIT {

    static PostgreSQLContainer bd;
    static final String REF = "Acta CE-2027-03 del comite de etica, 2027-01-10";

    @BeforeAll
    static void base() {
        bd = new PostgreSQLContainer("postgres:16-alpine");
        bd.start();
    }

    @AfterAll
    static void fin() {
        bd.stop();
    }

    static String[] con(String... extra) {
        var a = new ArrayList<>(List.of("--fitsense.flyway.migrate=true",
                "--fitsense.cors.allowed-origins=https://panel.pruebas.invalid"));
        a.addAll(List.of(extra));
        return a.toArray(String[]::new);
    }

    static List<String> documento(int i, String tipo, String version, String url, String desde, String ref) {
        String p = "--fitsense.legal-documents.items[" + i + "].";
        return List.of(p + "type=" + tipo, p + "version=" + version, p + "title=Titulo " + version, p + "url=" + url,
                p + "status=PUBLISHED", p + "effective-from=" + desde, p + "approval-reference=" + ref);
    }

    /** Lo que genera tools/versiones-legales.js --backend en Landing. */
    static List<String> landing() {
        var r = new ArrayList<String>();
        r.addAll(documento(0, "TERMS_OF_SERVICE", "T-1", "https://koralabs.fit/terminos-T-1.html", "2026-01-15", REF));
        r.addAll(documento(1, "PRIVACY_POLICY", "P-1", "https://koralabs.fit/privacidad-P-1.html", "2026-01-15", REF));
        r.addAll(documento(2, "STUDY_PARTICIPATION", "C-1", "https://koralabs.fit/consentimiento-C-1.html", "2026-01-15",
                REF));
        return r;
    }

    /** Lo que tendria un staging con documentos de pruebas. */
    static List<String> deStaging() {
        var r = new ArrayList<String>();
        r.addAll(documento(0, "TERMS_OF_SERVICE", "T-1", "https://documentos.pruebas.invalid/t1", "2026-01-15",
                "PRUEBA-STAGING"));
        r.addAll(documento(1, "PRIVACY_POLICY", "P-1", "https://documentos.pruebas.invalid/p1", "2026-01-15",
                "PRUEBA-STAGING"));
        return r;
    }

    static String get(org.springframework.context.ConfigurableApplicationContext app, String ruta) throws Exception {
        int puerto = Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));
        var r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta))
                .header("X-Forwarded-Proto", "https").GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode(), r.body());
        return r.body();
    }

    @Test
    @DisplayName("PRODUCTION sin documentos: arranca y /legal-documents queda vacio (registro cerrado en Mobile)")
    void produccionSinDocumentos(CapturedOutput salida) throws Exception {
        try (var app = arrancar("prod", bd, con())) {
            assertTrue(app.isActive());
            String cuerpo = get(app, "/api/v1/legal-documents");
            assertFalse(cuerpo.contains("\"version\""), cuerpo);
        }
        assertTrue(salida.getAll().contains("ENTORNO_DESPLIEGUE entorno=PRODUCTION perfil_prod=true"));
    }

    @Test
    @DisplayName("PRODUCTION con la configuracion de Landing (T-1, P-1, C-1 en koralabs.fit): arranca y los publica")
    void produccionConLanding() throws Exception {
        try (var app = arrancar("prod", bd, con(landing().toArray(String[]::new)))) {
            String cuerpo = get(app, "/api/v1/legal-documents");
            for (var v : List.of("T-1", "P-1", "C-1")) assertTrue(cuerpo.contains("\"" + v + "\""), cuerpo);
            assertTrue(cuerpo.contains("https://koralabs.fit/consentimiento-C-1.html"), cuerpo);
            assertFalse(cuerpo.contains(REF), "la referencia de aprobacion es interna y no se publica");
        }
    }

    @Test
    @DisplayName("documentos de staging copiados a PRODUCTION (Railway no declara entorno): NO arranca")
    void stagingEnProduccionNoArranca() {
        var t = falla(() -> arrancar("prod", bd, con(deStaging().toArray(String[]::new))).close());
        assertTrue(causa(t, "no es la copia fija de esta version en https://koralabs.fit"), String.valueOf(t));
    }

    @Test
    @DisplayName("los mismos documentos con FITSENSE_DEPLOYMENT_ENVIRONMENT=STAGING (Render): arranca")
    void stagingDeclaradoArranca(CapturedOutput salida) throws Exception {
        var a = new ArrayList<>(deStaging());
        a.add("--fitsense.deployment.environment=STAGING");
        try (var app = arrancar("prod", bd, con(a.toArray(String[]::new)))) {
            assertTrue(get(app, "/api/v1/legal-documents").contains("\"T-1\""));
        }
        assertTrue(salida.getAll().contains("ENTORNO_DESPLIEGUE entorno=STAGING perfil_prod=true"));
    }

    @Test
    @DisplayName("STAGING con versiones de prueba sin formato (PRUEBA-T1): no arranca")
    void stagingSinFormatoNoArranca() {
        var a = new ArrayList<>(documento(0, "TERMS_OF_SERVICE", "PRUEBA-T1", "https://documentos.pruebas.invalid/t1",
                "2026-01-15", "A"));
        a.add("--fitsense.deployment.environment=STAGING");
        var t = falla(() -> arrancar("prod", bd, con(a.toArray(String[]::new))).close());
        assertTrue(causa(t, "no tiene el formato T-n"), String.valueOf(t));
    }

    /** Lo que tiene publicado hoy el staging de Render (panel): versiones *-STG-* y paginas vivas de koralabs.fit. */
    static List<String> stagingDeRender() {
        var r = new ArrayList<String>();
        r.addAll(documento(0, "STUDY_PARTICIPATION", "CI-STG-2026-11-29", "https://koralabs.fit/consentimiento.html",
                "2026-12-13", "PRUEBA-STAGING 2026-11-29"));
        r.addAll(documento(1, "TERMS_OF_SERVICE", "T-STG-2026-11-29", "https://koralabs.fit/terminos.html",
                "2026-12-13", "PRUEBA-STAGING 2026-11-29"));
        r.addAll(documento(2, "PRIVACY_POLICY", "P-STG-2026-11-29", "https://koralabs.fit/privacidad.html",
                "2026-12-13", "PRUEBA-STAGING 2026-11-29"));
        return r;
    }

    @Test
    @DisplayName("la configuracion actual del staging de Render con STAGING: arranca y publica T-STG, P-STG y CI-STG")
    void stagingDeRenderArranca(CapturedOutput salida) throws Exception {
        var a = new ArrayList<>(stagingDeRender());
        a.add("--fitsense.deployment.environment=STAGING");
        try (var app = arrancar("prod", bd, con(a.toArray(String[]::new)))) {
            String cuerpo = get(app, "/api/v1/legal-documents");
            for (var v : List.of("T-STG-2026-11-29", "P-STG-2026-11-29", "CI-STG-2026-11-29"))
                assertTrue(cuerpo.contains("\"" + v + "\""), cuerpo);
        }
        assertTrue(salida.getAll().contains("ENTORNO_DESPLIEGUE entorno=STAGING perfil_prod=true"));
    }

    @Test
    @DisplayName("la misma configuracion del staging sin declarar entorno (PRODUCTION, como Railway): NO arranca")
    void stagingDeRenderEnProduccionNoArranca() {
        var t = falla(() -> arrancar("prod", bd, con(stagingDeRender().toArray(String[]::new))).close());
        assertTrue(causa(t, "version de pruebas del staging y no vale en produccion"), String.valueOf(t));
    }

    @Test
    @DisplayName("dos versiones del consentimiento con la misma fecha: no arranca")
    void fechaDuplicadaNoArranca() {
        var a = new ArrayList<>(landing());
        a.addAll(documento(3, "STUDY_PARTICIPATION", "C-2", "https://koralabs.fit/consentimiento-C-2.html", "2026-01-15",
                REF));
        var t = falla(() -> arrancar("prod", bd, con(a.toArray(String[]::new))).close());
        assertTrue(causa(t, "misma effective-from"), String.valueOf(t));
    }

    @Test
    @DisplayName("perfil prod con FITSENSE_DEPLOYMENT_ENVIRONMENT=DEVELOPMENT: no arranca (prod nunca relaja reglas)")
    void developmentConProdNoArranca() {
        var t = falla(() -> arrancar("prod", bd, con("--fitsense.deployment.environment=DEVELOPMENT")).close());
        assertTrue(causa(t, "DEVELOPMENT no se admite con el perfil prod"), String.valueOf(t));
    }
}
