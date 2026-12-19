package main.web.services.fitsense.administration.application.internal.operations;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.MeterRegistry;
import main.web.services.fitsense.planning.infrastructure.generation.ai.SondaDisponibilidadModelo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * OBSERVABILIDAD §3.2 · alertas de IA de {@link VigilanteOperativo}: rechazo definitivo (incremental), respaldo
 * sostenido (proporcion con minimo de planes) y ningun plan de IA en 7 dias. Con la IA NO utilizable, ninguna: el
 * respaldo es lo esperado. Sin base de datos: los indicadores se fijan a mano.
 */
@DisplayName("Observabilidad · alertas de IA del vigilante operativo")
class VigilanteOperativoIaTest {

    private final IndicadoresOperativosService indicadores = mock(IndicadoresOperativosService.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(VigilanteOperativo.class);
    private VigilanteOperativo vigilante;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void preparar() {
        logs.start();
        logger.addAppender(logs);
        ObjectProvider<MeterRegistry> sinRegistro = mock(ObjectProvider.class);
        vigilante = new VigilanteOperativo(indicadores, sinRegistro, true, 3, 5);
        vigilante.setUmbralesRespaldo(3, 0.5);
    }

    @AfterEach
    void soltar() {
        logger.detachAppender(logs);
    }

    private static IndicadoresOperativosService.Indicadores con(boolean utilizable, long ia24, long reglas24,
                                                                 long ia7, long reglas7, long rechazos) {
        var sonda = new SondaDisponibilidadModelo.Estado(SondaDisponibilidadModelo.Resultado.SIN_COMPROBAR,
                "openai/gpt-5.6-luna", null, null, false, null);
        var ia = new IndicadoresOperativosService.OrigenIa(utilizable, "gpt-5.6-luna", ia24, reglas24, 0, ia7, reglas7,
                0, Map.of(), 0, Map.of(), rechazos, sonda);
        return new IndicadoresOperativosService.Indicadores(Instant.now(), 0, 0, 0, 0, 0, 0, 0, 0, false, false,
                Map.of(), ia);
    }

    private List<String> revisar(IndicadoresOperativosService.Indicadores i) {
        when(indicadores.calcular()).thenReturn(i);
        return vigilante.revisar();
    }

    @Test
    @DisplayName("IA no utilizable: ninguna alerta de IA aunque todo salga del motor de reglas")
    void iaApagada() {
        var a = revisar(con(false, 0, 10, 0, 50, 4));
        assertTrue(a.stream().noneMatch(t -> t.startsWith("IA_")), a.toString());
    }

    @Test
    @DisplayName("IA_PROVEEDOR_RECHAZO_DEFINITIVO: en el primer rechazo, una vez; no se repite sin rechazos nuevos")
    void rechazoDefinitivo() {
        assertTrue(revisar(con(true, 5, 0, 5, 0, 0)).isEmpty());
        var a = revisar(con(true, 5, 0, 5, 0, 1));
        assertEquals(List.of("IA_PROVEEDOR_RECHAZO_DEFINITIVO"), a);
        assertTrue(revisar(con(true, 5, 0, 5, 0, 1)).isEmpty(), "sin rechazos nuevos no se repite");
        assertEquals(List.of("IA_PROVEEDOR_RECHAZO_DEFINITIVO"), revisar(con(true, 5, 0, 5, 0, 3)));
        var l = logs.list.stream().filter(e -> e.getFormattedMessage().contains("IA_PROVEEDOR_RECHAZO_DEFINITIVO"))
                .toList();
        assertEquals(2, l.size());
        assertEquals(Level.ERROR, l.get(0).getLevel());
        assertTrue(l.get(1).getFormattedMessage().contains("valor=2"), l.get(1).getFormattedMessage());
        assertTrue(l.get(0).getFormattedMessage().contains("modelo=gpt-5.6-luna"));
    }

    @Test
    @DisplayName("IA_RESPALDO_SOSTENIDO: por debajo del minimo no; 3 de 3 de reglas si; en el umbral exacto no")
    void respaldoSostenido() {
        assertFalse(revisar(con(true, 0, 2, 1, 2, 0)).contains("IA_RESPALDO_SOSTENIDO"), "2 planes < minimo 3");
        assertTrue(revisar(con(true, 0, 3, 1, 3, 0)).contains("IA_RESPALDO_SOSTENIDO"), "3 de 3 de reglas");
        assertFalse(revisar(con(true, 2, 2, 2, 2, 0)).contains("IA_RESPALDO_SOSTENIDO"), "50 %: no supera 0,5");
        assertTrue(revisar(con(true, 1, 2, 1, 2, 0)).contains("IA_RESPALDO_SOSTENIDO"), "2 de 3 > 0,5");
        assertFalse(revisar(con(true, 9, 1, 9, 1, 0)).contains("IA_RESPALDO_SOSTENIDO"));
        var l = logs.list.stream().filter(e -> e.getFormattedMessage().startsWith(
                "ALERTA_OPERATIVA tipo=IA_RESPALDO_SOSTENIDO")).findFirst().orElseThrow();
        assertEquals(Level.WARN, l.getLevel());
        assertEquals("ALERTA_OPERATIVA tipo=IA_RESPALDO_SOSTENIDO valor=3 total=3 umbral=0.5 modelo=gpt-5.6-luna",
                l.getFormattedMessage());
    }

    @Test
    @DisplayName("IA_SIN_PLANES_IA_7D: un solo plan de reglas y ninguno de IA en 7 dias (trafico muy bajo)")
    void sinPlanesIa7d() {
        assertEquals(List.of("IA_SIN_PLANES_IA_7D"), revisar(con(true, 0, 1, 0, 1, 0)));
        assertFalse(revisar(con(true, 0, 1, 1, 1, 0)).contains("IA_SIN_PLANES_IA_7D"));
        assertFalse(revisar(con(true, 0, 0, 0, 0, 0)).contains("IA_SIN_PLANES_IA_7D"), "sin planes no hay nada");
    }

    @Test
    @DisplayName("umbrales invalidos: el arranque falla con un mensaje claro")
    void umbralesInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> vigilante.setUmbralesRespaldo(0, 0.5));
        assertThrows(IllegalArgumentException.class, () -> vigilante.setUmbralesRespaldo(3, 1.0));
        assertThrows(IllegalArgumentException.class, () -> vigilante.setUmbralesRespaldo(3, -0.1));
    }

    @Test
    @DisplayName("las alertas de IA no llevan datos de personas: solo tipo, recuentos y modelo")
    void sinDatosPersonales() {
        revisar(con(true, 0, 3, 0, 3, 2));
        assertTrue(logs.list.stream().map(ILoggingEvent::getFormattedMessage).filter(m -> m.contains("tipo=IA_"))
                .allMatch(m -> m.matches("ALERTA_OPERATIVA tipo=IA_[A-Z0-9_]+ valor=\\d+ [a-z= .0-9_\\-]*")),
                logs.list.toString());
    }
}
