package main.web.services.fitsense.shared.infrastructure.config;

import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.List;

/**
 * PROTECCION DE MIGRACIONES. Por omision el arranque NO migra la base: solo lee el historial de Flyway y lo valida
 * contra los scripts del repositorio. Si hay migraciones pendientes, una fallida, un checksum distinto o cualquier otra
 * inconsistencia, la aplicacion NO ARRANCA y la base queda exactamente como estaba (ninguna escritura: ni migrate, ni
 * repair, ni baseline).
 * <p>
 * Motivo: la configuracion por omision apunta a Neon (la base del proyecto). Arrancar el backend con una version mas
 * nueva que la de Neon aplicaria las migraciones pendientes sin que nadie lo decidiera.
 * <p>
 * Migrar es una decision explicita: {@code FITSENSE_FLYWAY_MIGRATE=true} ({@code fitsense.flyway.migrate=true}). Con
 * ella este bean no existe y Spring Boot migra como siempre. Hacerlo solo tras comprobar el historial (consulta de solo
 * lectura) y con una copia verificada de la base. Las pruebas la activan porque usan bases desechables (Testcontainers).
 */
@Configuration
public class ProteccionDeMigraciones {

    private static final Logger log = LoggerFactory.getLogger(ProteccionDeMigraciones.class);

    public static final String PROPIEDAD = "fitsense.flyway.migrate";

    /** El arranque se detiene sin tocar la base. */
    public static class MigracionesBloqueadasException extends IllegalStateException {
        public MigracionesBloqueadasException(String mensaje) {
            super(mensaje);
        }
    }

    @Bean
    @ConditionalOnProperty(name = PROPIEDAD, havingValue = "false", matchIfMissing = true)
    FlywayMigrationStrategy soloValidarSinMigrar() {
        return ProteccionDeMigraciones::comprobar;
    }

    /** Solo lecturas: {@code info()} y {@code validateWithResult()} no escriben en la base. */
    static void comprobar(Flyway flyway) {
        var info = flyway.info();
        String actual = info.current() == null || info.current().getVersion() == null ? "ninguna"
                : info.current().getVersion().getVersion();
        List<String> pendientes = Arrays.stream(info.pending())
                .map(m -> m.getVersion() == null ? m.getScript() : "V" + m.getVersion().getVersion())
                .toList();
        if (!pendientes.isEmpty())
            throw new MigracionesBloqueadasException(("FLYWAY_PROTEGIDO: la base esta en la version %s y hay %d migraciones"
                    + " pendientes (%s). No se aplica ninguna y el backend no arranca. Comprueba el historial con la consulta"
                    + " de solo lectura, haz una copia verificada y, solo entonces, arranca con FITSENSE_FLYWAY_MIGRATE=true.")
                    .formatted(actual, pendientes.size(), resumen(pendientes)));
        var validacion = flyway.validateWithResult();
        if (!validacion.validationSuccessful)
            throw new MigracionesBloqueadasException(("FLYWAY_PROTEGIDO: el historial de Flyway de la base (version %s) no"
                    + " coincide con los scripts del repositorio: %s. No se modifica nada (ni migrate ni repair) y el"
                    + " backend no arranca. Revisa la inconsistencia antes de continuar.")
                    .formatted(actual, validacion.getAllErrorMessages()));
        log.info("FLYWAY_PROTEGIDO version={} sin migraciones pendientes ni inconsistencias: no se migra"
                + " (FITSENSE_FLYWAY_MIGRATE=false).", actual);
    }

    private static String resumen(List<String> pendientes) {
        if (pendientes.size() <= 6) return String.join(", ", pendientes);
        return String.join(", ", pendientes.subList(0, 3)) + ", ..., "
                + String.join(", ", pendientes.subList(pendientes.size() - 2, pendientes.size()));
    }
}
