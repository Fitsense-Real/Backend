package main.web.services.fitsense.shared.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Entorno REAL de despliegue, distinto del perfil de Spring: staging (Render) tambien usa el perfil {@code prod}, asi
 * que el perfil no basta para saber si se esta sirviendo a participantes reales.
 * <p>
 * {@code fitsense.deployment.environment} ({@code FITSENSE_DEPLOYMENT_ENVIRONMENT}):
 * <ul>
 *   <li>con el perfil {@code prod}, por omision {@link Tipo#PRODUCTION}: si nadie declara nada (Railway), se aplican
 *       las reglas de produccion. Staging lo declara a proposito ({@code STAGING}, en {@code render.yaml});</li>
 *   <li>fuera de {@code prod}, por omision {@link Tipo#DEVELOPMENT} (pruebas y laboratorio local);</li>
 *   <li>{@code DEVELOPMENT} con el perfil {@code prod} no arranca: el perfil de publicacion nunca relaja reglas;</li>
 *   <li>un valor desconocido no arranca.</li>
 * </ul>
 * Solo informa; no cambia ninguna regla de negocio ni de seguridad.
 */
@Component
public class EntornoDeDespliegue {

    public enum Tipo { DEVELOPMENT, STAGING, PRODUCTION }

    public static final String PROPIEDAD = "fitsense.deployment.environment";

    private static final Logger log = LoggerFactory.getLogger(EntornoDeDespliegue.class);

    private final Tipo tipo;

    public EntornoDeDespliegue(Environment entorno) {
        this.tipo = resolver(entorno);
        log.info("ENTORNO_DESPLIEGUE entorno={} perfil_prod={}", tipo, entorno.matchesProfiles("prod"));
    }

    public Tipo tipo() {
        return tipo;
    }

    static Tipo resolver(Environment entorno) {
        boolean prod = entorno.matchesProfiles("prod");
        String valor = entorno.getProperty(PROPIEDAD, "");
        valor = valor == null ? "" : valor.trim();
        Tipo t;
        if (valor.isEmpty()) {
            t = prod ? Tipo.PRODUCTION : Tipo.DEVELOPMENT;
        } else {
            try {
                t = Tipo.valueOf(valor.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(PROPIEDAD + "=" + valor + " no es valido: DEVELOPMENT, STAGING o"
                        + " PRODUCTION.");
            }
        }
        if (prod && t == Tipo.DEVELOPMENT)
            throw new IllegalStateException(PROPIEDAD + "=DEVELOPMENT no se admite con el perfil prod: declara STAGING"
                    + " (Render) o dejalo vacio (produccion).");
        return t;
    }
}
