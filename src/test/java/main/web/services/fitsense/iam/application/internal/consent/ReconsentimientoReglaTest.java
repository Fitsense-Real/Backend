package main.web.services.fitsense.iam.application.internal.consent;

import main.web.services.fitsense.administration.application.internal.queryservices.SemanasDeInvestigacion;
import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService.Consentimiento;
import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService.EstadoReconsentimiento;
import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService.Tipo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** D6 · la regla del reconsentimiento (B2, B8, B9, B11) sin base de datos. Documentos SINTETICOS. */
@DisplayName("D6 · regla del reconsentimiento y validacion de los documentos marcados")
class ReconsentimientoReglaTest {

    static DocumentosLegales.Documento ci(String version, String desde, boolean marcada, Integer plazo) {
        var d = new DocumentosLegales.Documento();
        d.setType(Tipo.STUDY_PARTICIPATION);
        d.setVersion(version);
        d.setTitle("Consentimiento " + version + " (sintetico)");
        d.setUrl("https://documentos.pruebas.invalid/" + version);
        d.setStatus(DocumentosLegales.Estado.PUBLISHED);
        d.setEffectiveFrom(LocalDate.parse(desde));
        d.setApprovalReference("SINTETICO-SOLO-PRUEBAS");
        d.setReconsentRequired(marcada);
        d.setReconsentGraceDays(plazo);
        return d;
    }

    static Consentimiento fila(String version, String accion, String cuando, boolean retirada) {
        var t = Instant.parse(cuando + "T12:00:00Z");
        return new Consentimiento(Tipo.STUDY_PARTICIPATION, version, t, accion, "APP", retirada ? t.plusSeconds(60) : null);
    }

    static final DocumentosLegales.Documento V1 = ci("V1", "2026-06-01", false, null);
    static final DocumentosLegales.Documento V2 = ci("V2", "2027-03-01", true, 30);
    static final DocumentosLegales.Documento V3 = ci("V3", "2027-06-01", false, null);

    @Test
    @DisplayName("PENDING con una version marcada sin aceptar: requiredSince = su effective-from, deadline = + plazo")
    void pendiente() {
        var r = ConsentimientoService.evaluar(true, List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", false)),
                List.of(V1, V2));
        assertEquals(EstadoReconsentimiento.PENDING, r.status());
        assertEquals("V1", r.acceptedVersion());
        assertEquals("V2", r.currentVersion());
        assertEquals(LocalDate.of(2027, 3, 1), r.requiredSince());
        assertEquals(LocalDate.of(2027, 3, 31), r.deadline());
        assertFalse(r.vencido(LocalDate.of(2027, 3, 31)), "el dia del plazo todavia cuenta");
        assertTrue(r.vencido(LocalDate.of(2027, 4, 1)));
    }

    @Test
    @DisplayName("B11: de V1 a V3 con V2 marcada sigue PENDING aunque V3 (vigente) sea editorial; aceptar V3 lo cubre")
    void versionSaltada() {
        var r = ConsentimientoService.evaluar(true, List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", false)),
                List.of(V1, V2, V3));
        assertEquals(EstadoReconsentimiento.PENDING, r.status());
        assertEquals("V3", r.currentVersion(), "se acepta siempre la vigente");
        assertEquals(LocalDate.of(2027, 3, 1), r.requiredSince());
        var tras = ConsentimientoService.evaluar(true, List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", false),
                fila("V3", "BOTON_RECONSENTIR", "2027-06-02", false)), List.of(V1, V2, V3));
        assertEquals(EstadoReconsentimiento.NOT_REQUIRED, tras.status());
        assertEquals("V3", tras.acceptedVersion());
    }

    @Test
    @DisplayName("R-20: un cambio editorial (no marcado) no pide nada")
    void cambioEditorial() {
        var r = ConsentimientoService.evaluar(true, List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", false)),
                List.of(V1, ci("V1.1", "2027-03-01", false, null)));
        assertEquals(EstadoReconsentimiento.NOT_REQUIRED, r.status());
        assertNull(r.deadline());
    }

    @Test
    @DisplayName("B9: sin un consentimiento VALIDO anterior (MVP-1.0, sin version confirmada o retirado) -> NOT_APPLICABLE")
    void sinConsentimientoValido() {
        for (var historial : List.of(
                List.of(fila("MVP-1.0", "CASILLA_SIN_DOCUMENTO_APROBADO", "2026-12-10", false)),
                List.of(fila("V1", "CASILLA_SIN_VERSION_CONFIRMADA", "2026-12-10", false)),
                List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", true)),
                List.<Consentimiento>of()))
            assertEquals(EstadoReconsentimiento.NOT_APPLICABLE,
                    ConsentimientoService.evaluar(true, historial, List.of(V1, V2)).status(), String.valueOf(historial));
        assertEquals(EstadoReconsentimiento.NOT_APPLICABLE, ConsentimientoService.evaluar(false,
                List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", false)), List.of(V1, V2)).status(),
                "retirada, no participante o inactiva");
    }

    @Test
    @DisplayName("sin plazo aprobado: PENDING que nunca vence")
    void sinPlazo() {
        var r = ConsentimientoService.evaluar(true, List.of(fila("V1", "CASILLA_REGISTRO", "2026-12-10", false)),
                List.of(V1, ci("V2", "2027-03-01", true, null)));
        assertEquals(EstadoReconsentimiento.PENDING, r.status());
        assertNull(r.deadline());
        assertFalse(r.vencido(LocalDate.of(2030, 1, 1)));
    }

    @Test
    @DisplayName("una version aceptada que ya no esta declarada no cubre la marcada")
    void versionDesconocida() {
        var r = ConsentimientoService.evaluar(true, List.of(fila("V0-RETIRADA", "CASILLA_REGISTRO", "2026-12-10", false)),
                List.of(V1, V2));
        assertEquals(EstadoReconsentimiento.PENDING, r.status());
    }

    @Test
    @DisplayName("B8: reconsent-required exige un documento PUBLISHED del consentimiento informado, con aprobacion")
    void validacionDelMarcado() {
        var borrador = ci("V2", "2027-03-01", true, null);
        borrador.setStatus(DocumentosLegales.Estado.DRAFT);
        assertThrows(IllegalStateException.class, () -> documentos(borrador).validar());

        var condiciones = ci("T2", "2027-03-01", true, null);
        condiciones.setType(Tipo.TERMS_OF_SERVICE);
        assertThrows(IllegalStateException.class, () -> documentos(condiciones).validar());

        assertThrows(IllegalStateException.class, () -> documentos(ci("V2", "2027-03-01", false, 30)).validar(),
                "un plazo sin marcado no tiene sentido");
        assertThrows(IllegalStateException.class, () -> documentos(ci("V2", "2027-03-01", true, -1)).validar());
        assertDoesNotThrow(() -> documentos(V1, V2).validar());
    }

    @Test
    @DisplayName("B13: sin versiones marcadas la condicion es FALSE y la elegibilidad es la de siempre")
    void analisisSinMarcadas() {
        var sin = new SemanasDeInvestigacion("FLAG", "FLAG", documentos(V1));
        assertEquals("FALSE", sin.reconsentimientoPendiente());
        assertEquals(SemanasDeInvestigacion.ELEGIBLE, sin.elegible());
        var ignorar = new SemanasDeInvestigacion("FLAG", "IGNORE", documentos(V1, V2));
        assertEquals(SemanasDeInvestigacion.ELEGIBLE, ignorar.elegible(), "IGNORE (por omision) no cambia nada");
        assertNotEquals("FALSE", ignorar.reconsentimientoPendiente(), "pero la columna se informa");
        assertThrows(IllegalStateException.class, () -> new SemanasDeInvestigacion("FLAG", "BORRAR", documentos(V1)));
    }

    private static DocumentosLegales documentos(DocumentosLegales.Documento... ds) {
        var d = new DocumentosLegales();
        d.setItems(new java.util.ArrayList<>(List.of(ds)));
        return d;
    }
}
