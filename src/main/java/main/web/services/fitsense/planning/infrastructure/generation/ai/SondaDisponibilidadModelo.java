package main.web.services.fitsense.planning.infrastructure.generation.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * OBSERVABILIDAD (propuesta 17/12/2026, docs/FitSense/observabilidad_origen_planes, §3.3): SONDA DIARIA Y GRATUITA de
 * la disponibilidad del modelo configurado.
 * <p>
 * Hace UN {@code GET https://api.replicate.com/v1/models/{owner}/{model}} (la ficha del modelo). Ese endpoint no crea
 * predicciones ni factura: con {@code openai/gpt-5-mini} retirado respondia 404 y con {@code openai/gpt-5.6-luna}, 200.
 * NUNCA hace un POST. El resultado se guarda en memoria, se muestra en {@code GET /api/v1/admin/operations}
 * ({@code ia.modelo}) y, si el modelo no esta disponible, se escribe
 * {@code ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE} en ERROR.
 * <p>
 * Solo actua con la IA utilizable ({@code fitsense.ai.enabled=true} y token) y
 * {@code fitsense.ai.availability-probe.enabled=true}. No cambia la generacion, el respaldo ni el cortacircuitos.
 * <p>
 * Limite conocido: un 200 de la ficha no garantiza permiso de ejecucion. El rechazo real lo detecta
 * {@code IA_PROVEEDOR_RECHAZO_DEFINITIVO} en el primer POST ({@code REPLICATE_RECHAZO_DEFINITIVO}).
 */
@Component
public class SondaDisponibilidadModelo {

    private static final Logger log = LoggerFactory.getLogger(SondaDisponibilidadModelo.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** {@code https://host/v1/models/{owner}/{model}/predictions}: la forma "direct" de Replicate. */
    private static final Pattern URL_DEL_MODELO =
            Pattern.compile("^(https?://[^/]+)/v1/models/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)/predictions/?$");

    /** Desenlace de la ultima comprobacion. */
    public enum Resultado {
        /** Todavia no se comprobo desde el arranque (la sonda es diaria). */
        SIN_COMPROBAR,
        /** IA no utilizable o sonda desactivada: no se comprueba (el respaldo es lo esperado). */
        DESACTIVADA,
        /** La URL configurada no tiene la forma {@code /v1/models/{owner}/{model}/predictions} (p. ej. structured). */
        NO_APLICA,
        /** 200: la ficha existe. */
        DISPONIBLE,
        /** 404 (modelo retirado o mal escrito) o 401/403 (credencial o permiso). */
        NO_DISPONIBLE,
        /** Red, limite de lectura, 5xx, 429 u otra respuesta: no se sabe. */
        FALLO_SONDA
    }

    /**
     * Estado visible en el panel. Sin token ni URL con credenciales: solo el modelo, el codigo y la version.
     *
     * @param modelo          {@code owner/model} comprobado (o null si no aplica)
     * @param http            codigo HTTP recibido, o null si no hubo respuesta
     * @param version         {@code latest_version.id} de la ficha, si la trae
     * @param versionCambiada la version difiere de la de la comprobacion anterior (invalida evaluaciones en curso)
     */
    public record Estado(Resultado resultado, String modelo, Integer http, String version, boolean versionCambiada,
                         Instant comprobadoEn) {}

    private final ReplicateProperties properties;
    private final boolean activada;
    private final boolean alArrancar;
    private final RestClient cliente;
    private final Clock reloj;
    private final AtomicReference<Estado> ultimo = new AtomicReference<>();

    @org.springframework.beans.factory.annotation.Autowired
    public SondaDisponibilidadModelo(ReplicateProperties properties,
                                     @Value("${fitsense.ai.availability-probe.enabled:true}") boolean activada,
                                     @Value("${fitsense.ai.availability-probe.on-startup:false}") boolean alArrancar) {
        this(properties, activada, alArrancar, ReplicateHttp.sondeo(properties), Clock.systemUTC());
    }

    /** Costura para pruebas: el cliente del sondeo (limites R-3) y el reloj. */
    SondaDisponibilidadModelo(ReplicateProperties properties, boolean activada, boolean alArrancar,
                              RestClient.Builder cliente, Clock reloj) {
        this.properties = properties;
        this.activada = activada;
        this.alArrancar = alArrancar;
        this.cliente = cliente.build();
        this.reloj = reloj;
        ultimo.set(new Estado(aplica() ? Resultado.SIN_COMPROBAR : Resultado.DESACTIVADA, modeloDeLaUrl(), null, null,
                false, null));
    }

    /** Ultimo resultado (nunca null). */
    public Estado estado() {
        return ultimo.get();
    }

    @Scheduled(cron = "${fitsense.ai.availability-probe.cron:0 17 6 * * *}")
    public void programada() {
        if (!aplica()) return;
        comprobar();
    }

    /** Opcional ({@code on-startup=true}, p. ej. en staging): una comprobacion al arrancar, sin esperar al cron. */
    @EventListener(ApplicationReadyEvent.class)
    public void alArrancar() {
        if (alArrancar && aplica()) comprobar();
    }

    /** Hace la comprobacion (un GET) y devuelve el estado nuevo. Nunca lanza. */
    public Estado comprobar() {
        if (!aplica()) {
            ultimo.set(new Estado(Resultado.DESACTIVADA, modeloDeLaUrl(), null, null, false, reloj.instant()));
            return ultimo.get();
        }
        var m = URL_DEL_MODELO.matcher(properties.baseUrl() == null ? "" : properties.baseUrl());
        if (!m.matches()) {
            ultimo.set(new Estado(Resultado.NO_APLICA, null, null, null, false, reloj.instant()));
            log.info("MODELO_SONDA resultado=NO_APLICA: la URL configurada no es la de un modelo de Replicate");
            return ultimo.get();
        }
        String modelo = m.group(2) + "/" + m.group(3);
        String ficha = m.group(1) + "/v1/models/" + modelo;
        String anterior = ultimo.get().version();
        Estado nuevo;
        try {
            var r = cliente.get().uri(ficha)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((pet, resp) -> {
                        int codigo = resp.getStatusCode().value();
                        String cuerpo = new String(resp.getBody().readNBytes(256 * 1024),
                                java.nio.charset.StandardCharsets.UTF_8);
                        return new Object[]{codigo, cuerpo};
                    });
            int codigo = (Integer) r[0];
            if (codigo == 200) {
                String version = version((String) r[1]);
                boolean cambiada = anterior != null && version != null && !anterior.equals(version);
                nuevo = new Estado(Resultado.DISPONIBLE, modelo, codigo, version, cambiada, reloj.instant());
                log.info("MODELO_SONDA resultado=DISPONIBLE modelo={} http=200 version={}", modelo, version);
                if (cambiada)
                    log.info("MODELO_VERSION_CAMBIADA modelo={} anterior={} nueva={}", modelo, anterior, version);
            } else if (codigo == 404 || codigo == 401 || codigo == 403) {
                nuevo = new Estado(Resultado.NO_DISPONIBLE, modelo, codigo, null, false, reloj.instant());
                log.error("ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE modelo={} http={}", modelo, codigo);
            } else {
                nuevo = new Estado(Resultado.FALLO_SONDA, modelo, codigo, null, false, reloj.instant());
                log.warn("ALERTA_OPERATIVA tipo=MODELO_SONDA_FALLO modelo={} http={}", modelo, codigo);
            }
        } catch (RuntimeException e) {
            nuevo = new Estado(Resultado.FALLO_SONDA, modelo, null, null, false, reloj.instant());
            log.warn("ALERTA_OPERATIVA tipo=MODELO_SONDA_FALLO modelo={} causa={}", modelo,
                    e.getClass().getSimpleName());
        }
        ultimo.set(nuevo);
        return nuevo;
    }

    private boolean aplica() {
        return activada && properties.isUsable();
    }

    private String modeloDeLaUrl() {
        var m = URL_DEL_MODELO.matcher(properties.baseUrl() == null ? "" : properties.baseUrl());
        return m.matches() ? m.group(2) + "/" + m.group(3) : null;
    }

    private static String version(String cuerpo) {
        try {
            var v = JSON.readTree(cuerpo).path("latest_version").path("id");
            return v.isTextual() ? v.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
