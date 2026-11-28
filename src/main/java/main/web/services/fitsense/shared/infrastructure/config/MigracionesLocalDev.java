package main.web.services.fitsense.shared.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Perfil {@code local-dev}: las migraciones pendientes se APLICAN SOLAS al arrancar, como antes, y se registra cuales.
 * Es seguro porque {@link LocalProfileGuard} impide arrancar este perfil contra una base que no sea local (Neon, Railway
 * o cualquier host remoto): nunca migra una base real.
 * <p>
 * Flyway valida antes de migrar ({@code validateOnMigrate}): con un checksum distinto o una migracion fallida NO aplica
 * nada y el arranque se detiene; no se repara nada automaticamente. {@code FITSENSE_FLYWAY_MIGRATE=false} lo apaga
 * tambien en local-dev (entonces rige {@link ProteccionDeMigraciones}).
 */
@Configuration
@Profile("local-dev")
public class MigracionesLocalDev {

    private static final Logger log = LoggerFactory.getLogger(MigracionesLocalDev.class);

    @Bean
    @ConditionalOnProperty(name = ProteccionDeMigraciones.PROPIEDAD, havingValue = "true")
    FlywayMigrationStrategy migrarYRegistrarEnLocal() {
        return flyway -> {
            var resultado = flyway.migrate();
            var aplicadas = resultado.migrations.stream().map(m -> "V" + m.version + " (" + m.description + ")").toList();
            if (aplicadas.isEmpty())
                log.info("FLYWAY_LOCAL_DEV sin migraciones pendientes: base local en la version {}.",
                        resultado.initialSchemaVersion);
            else
                log.warn("FLYWAY_LOCAL_DEV aplicadas {} migraciones sobre la base LOCAL (de {} a {}): {}", aplicadas.size(),
                        resultado.initialSchemaVersion == null ? "vacia" : resultado.initialSchemaVersion,
                        resultado.targetSchemaVersion, String.join(", ", aplicadas));
        };
    }
}
