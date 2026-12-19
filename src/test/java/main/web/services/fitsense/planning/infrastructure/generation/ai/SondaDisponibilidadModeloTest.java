package main.web.services.fitsense.planning.infrastructure.generation.ai;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static main.web.services.fitsense.planning.infrastructure.generation.ai.SondaDisponibilidadModelo.Resultado.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * OBSERVABILIDAD §3.3 · sonda de disponibilidad del modelo, contra un Replicate FALSO sobre un socket real (sin red,
 * sin credenciales, sin coste). Comprueba el desenlace de cada respuesta y, sobre todo, que NUNCA hace un POST.
 */
@DisplayName("Observabilidad · sonda diaria de disponibilidad del modelo (solo GET, sin coste)")
class SondaDisponibilidadModeloTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-19T06:17:00Z"), ZoneOffset.UTC);
    private final List<AutoCloseable> abiertos = new ArrayList<>();
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(SondaDisponibilidadModelo.class);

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

    private ReplicateFalso falso(ReplicateFalso.Guion g) throws Exception {
        var r = new ReplicateFalso(g);
        abiertos.add(r);
        return r;
    }

    private static String url(ReplicateFalso r) {
        return r.urlDelModelo().replace("/openai/gpt-5-mini/", "/openai/gpt-5.6-luna/");
    }

    private static SondaDisponibilidadModelo sonda(boolean enabled, String token, String url, boolean activada) {
        var p = new ReplicateProperties(enabled, token, url, "gpt-5.6-luna", "medium", 6, 1, 2, 3, 2, 50);
        return new SondaDisponibilidadModelo(p, activada, false, ReplicateHttp.sondeo(p), RELOJ);
    }

    private List<String> lineas(String prefijo) {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).filter(m -> m.startsWith(prefijo)).toList();
    }

    @Test
    @DisplayName("200: DISPONIBLE con la version; un GET a la ficha del modelo y ningun POST")
    void disponible() throws Exception {
        var r = falso((p, s, out) -> ReplicateFalso.json(out, 200,
                "{\"owner\":\"openai\",\"name\":\"gpt-5.6-luna\",\"latest_version\":{\"id\":\"v1abc\"}}"));
        var sonda = sonda(true, "token-de-prueba", url(r), true);
        assertEquals(SIN_COMPROBAR, sonda.estado().resultado());
        var e = sonda.comprobar();
        assertEquals(DISPONIBLE, e.resultado());
        assertEquals("openai/gpt-5.6-luna", e.modelo());
        assertEquals(200, e.http());
        assertEquals("v1abc", e.version());
        assertFalse(e.versionCambiada());
        assertEquals(RELOJ.instant(), e.comprobadoEn());
        assertEquals(1, r.cuantos("GET", "/v1/models/openai/gpt-5.6-luna"));
        assertEquals(0, r.posts(), "la sonda no crea predicciones");
        assertEquals(0, r.cuantos("POST", "/"), "ningun POST de ningun tipo");
        assertTrue(lineas("ALERTA_OPERATIVA").isEmpty());
    }

    @Test
    @DisplayName("la version cambia entre dos comprobaciones: MODELO_VERSION_CAMBIADA (INFO)")
    void versionCambiada() throws Exception {
        var n = new AtomicInteger();
        var r = falso((p, s, out) -> ReplicateFalso.json(out, 200,
                "{\"latest_version\":{\"id\":\"v" + n.incrementAndGet() + "\"}}"));
        var sonda = sonda(true, "token-de-prueba", url(r), true);
        assertFalse(sonda.comprobar().versionCambiada());
        var e = sonda.comprobar();
        assertTrue(e.versionCambiada());
        assertEquals("v2", e.version());
        assertEquals(1, lineas("MODELO_VERSION_CAMBIADA").size());
    }

    @Test
    @DisplayName("404 (modelo retirado): NO_DISPONIBLE y ALERTA_OPERATIVA MODELO_NO_DISPONIBLE en ERROR")
    void retirado() throws Exception {
        var r = falso((p, s, out) -> ReplicateFalso.json(out, 404, "{\"detail\":\"Not found\"}"));
        var e = sonda(true, "token-de-prueba", url(r), true).comprobar();
        assertEquals(NO_DISPONIBLE, e.resultado());
        assertEquals(404, e.http());
        var alerta = logs.list.stream().filter(l -> l.getFormattedMessage().startsWith(
                "ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE")).findFirst().orElseThrow();
        assertEquals(Level.ERROR, alerta.getLevel());
        assertTrue(alerta.getFormattedMessage().contains("modelo=openai/gpt-5.6-luna http=404"));
        assertFalse(alerta.getFormattedMessage().contains("token-de-prueba"), "nunca el token");
        assertEquals(0, r.posts());
    }

    @Test
    @DisplayName("401 y 403 (credencial o permiso): NO_DISPONIBLE con su codigo")
    void credencial() throws Exception {
        for (int codigo : new int[]{401, 403}) {
            var r = falso((p, s, out) -> ReplicateFalso.json(out, codigo, "{}"));
            var e = sonda(true, "token-de-prueba", url(r), true).comprobar();
            assertEquals(NO_DISPONIBLE, e.resultado());
            assertEquals(codigo, e.http());
        }
        assertEquals(2, lineas("ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE").size());
    }

    @Test
    @DisplayName("500, 429 y red caida: FALLO_SONDA en WARN, sin alarma grave")
    void falloDeSonda() throws Exception {
        for (int codigo : new int[]{500, 429}) {
            var r = falso((p, s, out) -> ReplicateFalso.json(out, codigo, "{}"));
            assertEquals(FALLO_SONDA, sonda(true, "token-de-prueba", url(r), true).comprobar().resultado());
        }
        var r = falso((p, s, out) -> s.close());   // cierra sin responder
        var e = sonda(true, "token-de-prueba", url(r), true).comprobar();
        assertEquals(FALLO_SONDA, e.resultado());
        assertNull(e.http());
        assertTrue(lineas("ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE").isEmpty());
        assertEquals(3, lineas("ALERTA_OPERATIVA tipo=MODELO_SONDA_FALLO").size());
        assertTrue(logs.list.stream().filter(l -> l.getFormattedMessage().contains("MODELO_SONDA_FALLO"))
                .allMatch(l -> l.getLevel() == Level.WARN));
    }

    @Test
    @DisplayName("IA apagada, sin token o sonda desactivada: DESACTIVADA y ninguna peticion")
    void desactivada() throws Exception {
        var r = falso((p, s, out) -> ReplicateFalso.json(out, 200, "{}"));
        for (var s : List.of(sonda(false, "token-de-prueba", url(r), true), sonda(true, "", url(r), true),
                sonda(true, "token-de-prueba", url(r), false))) {
            assertEquals(DESACTIVADA, s.estado().resultado());
            s.programada();
            s.alArrancar();
            assertEquals(DESACTIVADA, s.comprobar().resultado());
        }
        assertTrue(r.recibidas.isEmpty(), "sin IA utilizable no se llama a nadie");
    }

    @Test
    @DisplayName("URL que no es la de un modelo (structured u otra): NO_APLICA, sin peticiones")
    void noAplica() throws Exception {
        var r = falso((p, s, out) -> ReplicateFalso.json(out, 200, "{}"));
        var otra = r.urlDelModelo().replace("/v1/models/openai/gpt-5-mini/predictions", "/v1/predictions");
        assertEquals(NO_APLICA, sonda(true, "token-de-prueba", otra, true).comprobar().resultado());
        assertTrue(r.recibidas.isEmpty());
    }
}
