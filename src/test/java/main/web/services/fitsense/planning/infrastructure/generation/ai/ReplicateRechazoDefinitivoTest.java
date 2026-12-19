package main.web.services.fitsense.planning.infrastructure.generation.ai;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import main.web.services.fitsense.planning.domain.exceptions.AiProviderUnavailableException;
import main.web.services.fitsense.shared.infrastructure.json.JsonSupport;
import main.web.services.fitsense.shared.infrastructure.observability.ContadoresOperativos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * OBSERVABILIDAD §3.2 · los errores DEFINITIVOS de Replicate (401, 403, 404, 422 en el POST) se registran
 * ({@code REPLICATE_RECHAZO_DEFINITIVO}, ERROR) y se cuentan; el resto de 4xx (429...) se cuentan aparte y no
 * disparan la alerta. El tratamiento NO cambia: sigue siendo un {@link AiProviderUnavailableException} y el respaldo.
 * Replicate falso sobre un socket real: sin red, sin credenciales, sin coste.
 */
@DisplayName("Observabilidad · registro de los rechazos definitivos de Replicate")
class ReplicateRechazoDefinitivoTest {

    private final List<AutoCloseable> abiertos = new ArrayList<>();
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(ReplicateTrainingPlanGenerator.class);

    @BeforeEach
    void capturar() {
        logs.start();
        logger.addAppender(logs);
        logger.setLevel(Level.INFO);
    }

    @AfterEach
    void cerrar() throws Exception {
        logger.detachAppender(logs);
        for (var a : abiertos) a.close();
    }

    private ReplicateTrainingPlanGenerator generador(int codigo, ContadoresOperativos contadores) throws Exception {
        var r = new ReplicateFalso((p, s, out) -> ReplicateFalso.json(out, codigo, "{\"detail\":\"x\"}"));
        abiertos.add(r);
        var p = new ReplicateProperties(true, "token-de-prueba", r.urlDelModelo(), "gpt-5-mini", "medium", 6, 1, 2, 3,
                2, 50);
        var g = new ReplicateTrainingPlanGenerator(p, null, null, new JsonSupport(), ReplicateHttp.post(p),
                ReplicateHttp.sondeo(p));
        g.setContadores(contadores);
        return g;
    }

    private List<ILoggingEvent> lineas(String prefijo) {
        return logs.list.stream().filter(l -> l.getFormattedMessage().startsWith(prefijo)).toList();
    }

    @Test
    @DisplayName("401, 403, 404 y 422: REPLICATE_RECHAZO_DEFINITIVO en ERROR, contados; mismo desenlace que antes")
    void definitivos() throws Exception {
        var c = new ContadoresOperativos();
        for (int codigo : new int[]{401, 403, 404, 422}) {
            var g = generador(codigo, c);
            assertThrows(AiProviderUnavailableException.class, () -> g.call("prompt", 1, 7L, (short) 1, 1));
        }
        assertEquals(4, c.valor(ContadoresOperativos.IA_RECHAZO_DEFINITIVO));
        assertEquals(0, c.valor(ContadoresOperativos.IA_RECHAZO_OTRO));
        var l = lineas("REPLICATE_RECHAZO_DEFINITIVO");
        assertEquals(4, l.size());
        assertTrue(l.stream().allMatch(e -> e.getLevel() == Level.ERROR));
        assertEquals("REPLICATE_RECHAZO_DEFINITIVO http=403 modelo=gpt-5-mini", l.get(1).getFormattedMessage());
        assertTrue(logs.list.stream().noneMatch(e -> e.getFormattedMessage().contains("token-de-prueba")));
        assertTrue(logs.list.stream().noneMatch(e -> e.getFormattedMessage().contains("prompt")
                && e.getFormattedMessage().startsWith("REPLICATE_RECHAZO")), "ni el prompt");
    }

    @Test
    @DisplayName("429 y 400: no son definitivos (IA_RECHAZO_OTRO), sin REPLICATE_RECHAZO_DEFINITIVO")
    void noDefinitivos() throws Exception {
        var c = new ContadoresOperativos();
        for (int codigo : new int[]{429, 400}) {
            var g = generador(codigo, c);
            assertThrows(AiProviderUnavailableException.class, () -> g.call("prompt", 1, 7L, (short) 1, 1));
        }
        assertEquals(0, c.valor(ContadoresOperativos.IA_RECHAZO_DEFINITIVO));
        assertEquals(2, c.valor(ContadoresOperativos.IA_RECHAZO_OTRO));
        assertTrue(lineas("REPLICATE_RECHAZO_DEFINITIVO").isEmpty());
    }

    @Test
    @DisplayName("sin contadores (contexto de prueba del cliente): el rechazo se sigue registrando y no falla")
    void sinContadores() throws Exception {
        var g = generador(403, null);
        assertThrows(AiProviderUnavailableException.class, () -> g.call("prompt", 1, 7L, (short) 1, 1));
        assertEquals(1, lineas("REPLICATE_RECHAZO_DEFINITIVO").size());
    }

    @Test
    @DisplayName("clasificacion: solo 401, 403, 404 y 422 son definitivos")
    void clasificacion() {
        for (int c = 400; c < 500; c++)
            assertEquals(c == 401 || c == 403 || c == 404 || c == 422,
                    ReplicateTrainingPlanGenerator.esRechazoDefinitivo(c), "http " + c);
    }
}
