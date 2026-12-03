package main.web.services.fitsense.administration.application.internal.queryservices;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Semanas de investigacion: agregados solo con semanas elegibles; registros segun la politica")
class SemanasDeInvestigacionTest {

    @Test
    @DisplayName("los agregados usan solo semanas elegibles con cualquier politica; los registros, FLAG o EXCLUDE")
    void politicas() {
        var flag = new SemanasDeInvestigacion("FLAG");
        var excluir = new SemanasDeInvestigacion(" exclude ");
        assertEquals(SemanasDeInvestigacion.SemanaDeRetirada.FLAG, flag.semanaDeRetirada());
        assertEquals(SemanasDeInvestigacion.SemanaDeRetirada.EXCLUDE, excluir.semanaDeRetirada());

        assertEquals(" AND " + SemanasDeInvestigacion.ELEGIBLE, flag.condicionAgregados());
        assertEquals(flag.condicionAgregados(), excluir.condicionAgregados(),
                "la politica no cambia los agregados: la semana incompleta nunca entra en ellos");

        assertEquals(" AND NOT " + SemanasDeInvestigacion.ES_SEMANA_POSTERIOR, flag.condicionRegistros(),
                "FLAG: todo salvo las semanas posteriores, con las no elegibles marcadas");
        assertEquals(excluir.condicionAgregados(), excluir.condicionRegistros(), "EXCLUDE: solo las elegibles");
    }

    @Test
    @DisplayName("un valor desconocido impide arrancar (no se cae en silencio a otra regla)")
    void valorInvalido() {
        var e = assertThrows(IllegalStateException.class, () -> new SemanasDeInvestigacion("TODO"));
        assertTrue(e.getMessage().contains("FLAG o EXCLUDE"));
    }

    @Test
    @DisplayName("la fecha de la retirada va en la zona de la cuenta; las sesiones se comparan por instante y con la"
            + " misma atribucion que el cierre semanal")
    void zonaHorariaYAtribucion() {
        assertEquals("(u.withdrawn_at AT TIME ZONE u.timezone)::date", SemanasDeInvestigacion.FECHA_RETIRADA);
        String s = SemanasDeInvestigacion.SESIONES_TRAS_RETIRADA;
        assertTrue(s.contains("s.started_at >= u.withdrawn_at"));
        assertTrue(s.contains("wp.week_start_date = m.week_start_date"), "solo sesiones de esa semana");
        assertTrue(s.contains("s.counts_toward_adherence"), "solo las que cuentan en la medicion");
        assertTrue(s.contains("pw.status <> 'REPLACED'"), "sin entrenamientos reemplazados");
        assertFalse(s.contains("m.plan_id"), "no por plan: la semana es la unidad");
        assertTrue(SemanasDeInvestigacion.ELEGIBLE.contains("m.week_end_date < " + SemanasDeInvestigacion.FECHA_RETIRADA),
                "la semana de la retirada nunca es elegible");
    }
}
