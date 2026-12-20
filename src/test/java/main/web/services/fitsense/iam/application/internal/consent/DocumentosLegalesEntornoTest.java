package main.web.services.fitsense.iam.application.internal.consent;

import main.web.services.fitsense.shared.infrastructure.config.EntornoDeDespliegue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static main.web.services.fitsense.iam.application.internal.consent.DocumentosLegalesTest.con;
import static main.web.services.fitsense.iam.application.internal.consent.DocumentosLegalesTest.doc;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Proteccion de los documentos legales de produccion: formato de version T-n/P-n/C-n (STAGING y PRODUCTION; STAGING
 * admite ademas sus versiones de prueba T-STG-x/P-STG-x/CI-STG-x, PRODUCTION nunca), URL de la
 * copia fija versionada en https://koralabs.fit (PRODUCTION), referencia de aprobacion que no sea plantilla ni de
 * pruebas (PRODUCTION), fechas de vigencia sin empates (todos) y arranque sin documentos (todos). Validar el formato no
 * es aprobar el documento.
 */
@DisplayName("Documentos legales por entorno real (no por perfil): formato, dominio, fechas y arranque sin documentos")
class DocumentosLegalesEntornoTest {

    static final ConsentimientoService.Tipo T = ConsentimientoService.Tipo.TERMS_OF_SERVICE;
    static final ConsentimientoService.Tipo P = ConsentimientoService.Tipo.PRIVACY_POLICY;
    static final ConsentimientoService.Tipo C = ConsentimientoService.Tipo.STUDY_PARTICIPATION;
    static final DocumentosLegales.Estado PUB = DocumentosLegales.Estado.PUBLISHED;
    static final DocumentosLegales.Estado DRAFT = DocumentosLegales.Estado.DRAFT;
    static final EntornoDeDespliegue.Tipo DEV = EntornoDeDespliegue.Tipo.DEVELOPMENT;
    static final EntornoDeDespliegue.Tipo STG = EntornoDeDespliegue.Tipo.STAGING;
    static final EntornoDeDespliegue.Tipo PRO = EntornoDeDespliegue.Tipo.PRODUCTION;
    static final String REF = "Acta CE-2027-03 del comite de etica, 2027-01-10";

    /** Lo que genera tools/versiones-legales.js --backend en Landing para T-1, P-1 y C-1 aprobados. */
    static DocumentosLegales landing() {
        return con(doc(T, "T-1", PUB, "2027-01-15", "https://koralabs.fit/terminos-T-1.html", REF),
                doc(P, "P-1", PUB, "2027-01-15", "https://koralabs.fit/privacidad-P-1.html", REF),
                doc(C, "C-1", PUB, "2027-01-15", "https://koralabs.fit/consentimiento-C-1.html", REF));
    }

    static void rechaza(DocumentosLegales d, EntornoDeDespliegue.Tipo e, String texto) {
        var ex = assertThrows(IllegalStateException.class, () -> d.validar(e));
        assertTrue(ex.getMessage().contains(texto), ex.getMessage());
    }

    // ------------------------------------------------------------------ positivos

    @Test
    @DisplayName("sin documentos: arranca en los tres entornos (registro cerrado en Mobile)")
    void sinDocumentosArranca() {
        for (var e : EntornoDeDespliegue.Tipo.values()) assertDoesNotThrow(() -> con().validar(e));
    }

    @Test
    @DisplayName("la configuracion que genera Landing pasa en PRODUCTION, STAGING y DEVELOPMENT")
    void configuracionDeLandingPasa() {
        for (var e : EntornoDeDespliegue.Tipo.values()) assertDoesNotThrow(() -> landing().validar(e));
        assertDoesNotThrow(() -> con(doc(T, " T-1 ", PUB, "2027-01-15", " https://koralabs.fit/terminos-T-1.html ",
                REF)).validar(PRO), "los espacios de los extremos se recortan, como en el resto de la validacion");
    }

    @Test
    @DisplayName("varias versiones con fechas distintas y numeros de varias cifras: pasa en PRODUCTION")
    void variasVersiones() {
        var d = con(doc(C, "C-1", PUB, "2027-01-15", "https://koralabs.fit/consentimiento-C-1.html", REF),
                doc(C, "C-2", PUB, "2027-04-01", "https://koralabs.fit/consentimiento-C-2.html", REF),
                doc(T, "T-12", PUB, "2027-01-15", "https://koralabs.fit/terminos-T-12.html", REF),
                doc(T, "T-13", DRAFT, null, null, null));
        assertDoesNotThrow(() -> d.validar(PRO));
    }

    @Test
    @DisplayName("STAGING: version T-n obligatoria, pero cualquier URL https (documentos de pruebas)")
    void stagingAdmiteUrlsDePruebas() {
        var d = con(doc(T, "T-1", PUB, "2026-06-01", "https://documentos.pruebas.invalid/t1", "PRUEBA-STAGING"));
        assertDoesNotThrow(() -> d.validar(STG));
        rechaza(d, PRO, "no es la copia fija");
    }

    @Test
    @DisplayName("DEVELOPMENT conserva las versiones libres de las pruebas existentes (PRUEBA-T1, CI-1...)")
    void developmentSinFormato() {
        var d = con(doc(T, "PRUEBA-T1", PUB, "2026-06-01", "https://documentos.pruebas.invalid/t1", "A"));
        assertDoesNotThrow(() -> d.validar(DEV));
        assertDoesNotThrow(() -> d.validar(), "validar() sin entorno = reglas de DEVELOPMENT (compatibilidad)");
        rechaza(d, STG, "no tiene el formato T-n");
        rechaza(d, PRO, "no tiene el formato T-n");
    }

    // ------------------------------------------------------------------ versiones de prueba del staging (solo STAGING)

    /** Lo que tiene publicado hoy el staging de Render (panel): versiones *-STG-*, paginas vivas de koralabs.fit. */
    static DocumentosLegales stagingDeRender() {
        return con(doc(C, "CI-STG-2026-11-29", PUB, "2026-12-13", "https://koralabs.fit/consentimiento.html",
                        "PRUEBA-STAGING 2026-11-29"),
                doc(T, "T-STG-2026-11-29", PUB, "2026-12-13", "https://koralabs.fit/terminos.html",
                        "PRUEBA-STAGING 2026-11-29"),
                doc(P, "P-STG-2026-11-29", PUB, "2026-12-13", "https://koralabs.fit/privacidad.html",
                        "PRUEBA-STAGING 2026-11-29"));
    }

    @Test
    @DisplayName("la configuracion actual del staging (T-STG, P-STG, CI-STG): arranca en STAGING y en DEVELOPMENT")
    void stagingDeRenderArrancaEnStaging() {
        assertDoesNotThrow(() -> stagingDeRender().validar(STG));
        assertDoesNotThrow(() -> stagingDeRender().validar(DEV));
    }

    @Test
    @DisplayName("la configuracion del staging copiada a PRODUCTION: no arranca, y el mensaje dice que es de pruebas")
    void stagingDeRenderNoArrancaEnProduccion() {
        rechaza(stagingDeRender(), PRO, "version de pruebas del staging y no vale en produccion");
    }

    @ParameterizedTest
    @ValueSource(strings = {"T-STG-2026-11-29", "T-STG-1", "T-STG-a", "T-STG-2026.12.01", "T-STG-RC-2"})
    @DisplayName("T-STG-x: STAGING si, PRODUCTION no (tampoco en borrador)")
    void versionesDePruebaDeCondiciones(String v) {
        var d = con(doc(T, v, PUB, "2026-12-13", "https://koralabs.fit/terminos.html", "PRUEBA-STAGING"));
        assertDoesNotThrow(() -> d.validar(STG));
        rechaza(d, PRO, "formato T-n");
        rechaza(con(doc(T, v, DRAFT, null, null, null)), PRO, "version de pruebas del staging");
    }

    @Test
    @DisplayName("el prefijo de pruebas depende del tipo: T-STG, P-STG y CI-STG (no C-STG); cruzados, no arranca")
    void prefijoDePruebasPorTipo() {
        assertDoesNotThrow(() -> con(doc(P, "P-STG-1", DRAFT, null, null, null)).validar(STG));
        assertDoesNotThrow(() -> con(doc(C, "CI-STG-1", DRAFT, null, null, null)).validar(STG));
        rechaza(con(doc(C, "C-STG-1", DRAFT, null, null, null)), STG, "ni el de pruebas CI-STG-x");
        rechaza(con(doc(T, "P-STG-1", DRAFT, null, null, null)), STG, "ni el de pruebas T-STG-x");
        rechaza(con(doc(P, "CI-STG-1", DRAFT, null, null, null)), STG, "ni el de pruebas P-STG-x");
        rechaza(con(doc(C, "T-STG-1", DRAFT, null, null, null)), STG, "formato C-n");
    }

    @ParameterizedTest
    @ValueSource(strings = {"T-STG-", "T-STG", "TSTG-1", "t-stg-1", "T-stg-1", "T-STG--1", "T-STG-.1", "T-STG-a b",
            "T-STG-1_2", "T-STG-1/2", "T-STG-<x>", "X-T-STG-1"})
    @DisplayName("lo que se parece a T-STG-x pero no lo es: no arranca en STAGING")
    void versionesDePruebaMalFormadas(String v) {
        rechaza(con(doc(T, v, PUB, "2026-12-13", "https://koralabs.fit/terminos.html", "PRUEBA-STAGING")), STG,
                "formato T-n");
    }

    @Test
    @DisplayName("STAGING mezcla T-n y T-STG-x; el resto de reglas sigue igual (fecha repetida, version repetida)")
    void stagingMezclaYConservaElResto() {
        assertDoesNotThrow(() -> con(doc(T, "T-STG-2026-11-29", PUB, "2026-12-13", "https://koralabs.fit/terminos.html",
                        "PRUEBA-STAGING"),
                doc(T, "T-1", PUB, "2027-01-15", "https://koralabs.fit/terminos-T-1.html", REF)).validar(STG));
        rechaza(con(doc(T, "T-STG-1", PUB, "2026-12-13", "https://koralabs.fit/terminos.html", "A"),
                doc(T, "T-STG-2", PUB, "2026-12-13", "https://koralabs.fit/terminos.html", "A")), STG,
                "misma effective-from");
        rechaza(con(doc(T, "T-STG-1", PUB, "2026-12-13", "https://koralabs.fit/terminos.html", "A"),
                doc(T, "T-STG-1", PUB, "2026-12-14", "https://koralabs.fit/terminos.html", "A")), STG,
                "version publicada repetida");
        rechaza(con(doc(T, "T-STG-1", PUB, "2026-12-13", "http://koralabs.fit/terminos.html", "A")), STG, "URL https");
        rechaza(con(doc(T, "T-STG-1", PUB, "2026-12-13", "https://koralabs.fit/terminos.html", " ")), STG,
                "approval-reference");
    }

    @Test
    @DisplayName("PRODUCTION con un solo documento de pruebas entre los reales: no arranca")
    void unoDePruebasEntreLosReales() {
        var d = landing();
        var items = new java.util.ArrayList<>(d.getItems());
        items.add(doc(P, "P-STG-2026-11-29", DRAFT, null, null, null));
        d.setItems(items);
        rechaza(d, PRO, "version de pruebas del staging");
        assertDoesNotThrow(() -> d.validar(STG));
    }

    // ------------------------------------------------------------------ negativos: version

    @ParameterizedTest
    @ValueSource(strings = {"T1", "T-0", "T-01", "T-1.0", "t-1", "P-1", "C-1", "T-", "T-1a", "T--1", "V-1", "T-1234567"})
    @DisplayName("version de condiciones que no es T-n: no arranca en STAGING ni en PRODUCTION")
    void versionCondicionesInvalida(String v) {
        var d = con(doc(T, v, PUB, "2027-01-15", "https://koralabs.fit/terminos-" + v + ".html", REF));
        rechaza(d, STG, "formato T-n");
        rechaza(d, PRO, "formato T-n");
        assertDoesNotThrow(() -> d.validar(DEV));
    }

    @Test
    @DisplayName("el prefijo depende del tipo: P-n para privacidad y C-n para el consentimiento; tambien en borradores")
    void prefijoPorTipo() {
        rechaza(con(doc(P, "T-1", PUB, "2027-01-15", "https://koralabs.fit/privacidad-T-1.html", REF)), PRO, "P-n");
        rechaza(con(doc(C, "P-1", PUB, "2027-01-15", "https://koralabs.fit/consentimiento-P-1.html", REF)), PRO, "C-n");
        rechaza(con(doc(C, "BORRADOR-1", DRAFT, null, null, null)), STG, "C-n");
    }

    // ------------------------------------------------------------------ negativos: URL (PRODUCTION)

    @ParameterizedTest
    @ValueSource(strings = {
            "https://www.koralabs.fit/terminos-T-1.html",        // subdominio
            "https://koralabs.fit.evil.example/terminos-T-1.html",
            "https://evil.example/koralabs.fit/terminos-T-1.html",
            "https://koralabs.fit@evil.example/terminos-T-1.html",
            "https://evil.example@koralabs.fit/terminos-T-1.html", // con credenciales
            "http://koralabs.fit/terminos-T-1.html",             // sin https
            "https://koralabs.fit:8443/terminos-T-1.html",       // puerto
            "https://koralabs.fit/terminos.html",                // pagina viva, no la copia fija
            "https://koralabs.fit/terminos-T-2.html",            // otra version
            "https://koralabs.fit/privacidad-T-1.html",          // otro documento
            "https://koralabs.fit/en/terms-T-1.html",
            "https://koralabs.fit/terminos-T-1.html?v=1",
            "https://koralabs.fit/terminos-T-1.html#x",
            "https://KORALABS.FIT/terminos-T-1.html",
            "https://kora-backend-staging.onrender.com/terminos-T-1.html",
            "https://documentos.pruebas.invalid/terminos-T-1.html"})
    @DisplayName("PRODUCTION: solo https://koralabs.fit/terminos-T-n.html de esa misma version")
    void urlDeProduccion(String url) {
        var d = con(doc(T, "T-1", PUB, "2027-01-15", url, REF));
        rechaza(d, PRO, ".url");
        if (url.startsWith("https://")) assertDoesNotThrow(() -> d.validar(STG), "en STAGING basta https");
        else rechaza(d, STG, "URL https");
    }

    @Test
    @DisplayName("PRODUCTION: un borrador o retirado no necesita URL de produccion (no se publica)")
    void borradorSinUrl() {
        assertDoesNotThrow(() -> con(doc(T, "T-2", DRAFT, null, "https://documentos.pruebas.invalid/x", null))
                .validar(PRO));
        assertDoesNotThrow(() -> con(doc(T, "T-1", DocumentosLegales.Estado.RETIRED, "2026-01-01",
                "https://koralabs.fit/terminos.html", "A")).validar(PRO));
    }

    // ------------------------------------------------------------------ negativos: aprobacion (PRODUCTION)

    @ParameterizedTest
    @ValueSource(strings = {"<referencia real: quien aprobo y cuando>", "PRUEBA-STAGING", "staging",
            "Acta ficticia ejemplo.invalid", "placeholder", "datos sinteticos", "Synthetic", "XXX", "TBD", "test",
            "Acta demo"})
    @DisplayName("PRODUCTION: la referencia de aprobacion no puede ser la plantilla ni una marca de pruebas")
    void aprobacionNoReal(String ref) {
        var d = con(doc(T, "T-1", PUB, "2027-01-15", "https://koralabs.fit/terminos-T-1.html", ref));
        rechaza(d, PRO, "approval-reference");
        assertDoesNotThrow(() -> d.validar(STG));
    }

    @ParameterizedTest
    @ValueSource(strings = {REF, "Aprobado en la prueba piloto por el comite, acta 7", "Resolucion 12/2027 (atestado)",
            "Acta aprobada por todos los miembros", "Comité de Ética, sesión 4"})
    @DisplayName("PRODUCTION: referencias legitimas con palabras comunes no se bloquean")
    void aprobacionLegitima(String ref) {
        assertDoesNotThrow(() -> con(doc(T, "T-1", PUB, "2027-01-15", "https://koralabs.fit/terminos-T-1.html", ref))
                .validar(PRO));
    }

    // ------------------------------------------------------------------ negativos: fechas

    @Test
    @DisplayName("dos publicados del mismo tipo con la misma effective-from: no arranca en ningun entorno")
    void fechaDuplicada() {
        var d = con(doc(C, "C-1", PUB, "2027-01-15", "https://koralabs.fit/consentimiento-C-1.html", REF),
                doc(C, "C-2", PUB, "2027-01-15", "https://koralabs.fit/consentimiento-C-2.html", REF));
        for (var e : EntornoDeDespliegue.Tipo.values()) rechaza(d, e, "misma effective-from");
    }

    @Test
    @DisplayName("la misma fecha en tipos distintos, o un borrador/retirado con la misma fecha: permitido")
    void fechaRepetidaPermitida() {
        assertDoesNotThrow(() -> landing().validar(PRO));
        var d = con(doc(C, "C-1", PUB, "2027-01-15", "https://koralabs.fit/consentimiento-C-1.html", REF),
                doc(C, "C-2", DocumentosLegales.Estado.RETIRED, "2027-01-15", "https://koralabs.fit/x.html", REF),
                doc(C, "C-3", DRAFT, null, null, null));
        assertDoesNotThrow(() -> d.validar(PRO));
    }
}
