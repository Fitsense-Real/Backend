package main.web.services.fitsense.administration.application.internal.queryservices;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Semanas de investigacion: posteriores a la retirada siempre fuera; la de la retirada segun la politica")
class SemanasDeInvestigacionTest {

    @Test
    @DisplayName("FLAG (por omision) excluye solo las semanas posteriores; EXCLUDE tambien la de la retirada")
    void politicas() {
        var flag = new SemanasDeInvestigacion("FLAG");
        assertEquals(SemanasDeInvestigacion.SemanaDeRetirada.FLAG, flag.semanaDeRetirada());
        assertTrue(flag.condicion().contains("m.week_start_date <= " + SemanasDeInvestigacion.FECHA_RETIRADA));
        assertFalse(flag.condicion().contains("NOT "));

        var excluir = new SemanasDeInvestigacion(" exclude ");
        assertEquals(SemanasDeInvestigacion.SemanaDeRetirada.EXCLUDE, excluir.semanaDeRetirada());
        assertTrue(excluir.condicion().contains("NOT " + SemanasDeInvestigacion.ES_SEMANA_DE_RETIRADA));
        assertTrue(excluir.condicion().startsWith(flag.condicion()), "EXCLUDE es FLAG mas la semana de la retirada");
    }

    @Test
    @DisplayName("un valor desconocido impide arrancar (no se cae en silencio a otra regla)")
    void valorInvalido() {
        var e = assertThrows(IllegalStateException.class, () -> new SemanasDeInvestigacion("TODO"));
        assertTrue(e.getMessage().contains("FLAG o EXCLUDE"));
    }

    @Test
    @DisplayName("la fecha de la retirada se toma en la zona horaria de la cuenta, como las semanas")
    void zonaHoraria() {
        assertEquals("(u.withdrawn_at AT TIME ZONE u.timezone)::date", SemanasDeInvestigacion.FECHA_RETIRADA);
        assertTrue(SemanasDeInvestigacion.SESIONES_TRAS_RETIRADA.contains("s.started_at >= u.withdrawn_at"));
    }
}
