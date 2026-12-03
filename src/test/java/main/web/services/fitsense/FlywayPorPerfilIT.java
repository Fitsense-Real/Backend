package main.web.services.fitsense;

import main.web.services.fitsense.shared.infrastructure.config.ProteccionDeMigraciones;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FLYWAY POR PERFIL, con la aplicacion real contra bases PostgreSQL locales DESECHABLES (nunca Neon):
 * <ul>
 *   <li>{@code local-dev}: aplica las pendientes solo y registra cuales; con checksum distinto o migracion fallida se
 *       detiene sin reparar; contra un host remoto (Neon) no llega a conectar;</li>
 *   <li>{@code prod}: no migra; con pendientes no arranca y la base no cambia; solo migra con FITSENSE_FLYWAY_MIGRATE=true;</li>
 *   <li>pruebas (configuracion de test): migran sus bases desechables.</li>
 * </ul>
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Flyway por perfil: local-dev migra solo (base local), prod protegido, pruebas con bases desechables")
class FlywayPorPerfilIT {

    static final String NEON = "jdbc:postgresql://ep-dark-brook-b4emftmn-pooler.c-6.us-east-2.aws.neon.tech/neondb?sslmode=require";

    static Flyway flyway(PostgreSQLContainer bd, String objetivo) {
        return Flyway.configure().dataSource(bd.getJdbcUrl(), bd.getUsername(), bd.getPassword())
                .locations("classpath:db/migration").placeholderReplacement(false).target(objetivo).load();
    }

    static JdbcTemplate jdbc(PostgreSQLContainer bd) {
        return new JdbcTemplate(new DriverManagerDataSource(bd.getJdbcUrl(), bd.getUsername(), bd.getPassword()));
    }

    static List<Map<String, Object>> historial(PostgreSQLContainer bd) {
        return jdbc(bd).queryForList("SELECT installed_rank, version, checksum, success FROM flyway_schema_history"
                + " ORDER BY installed_rank");
    }

    static String ultima(PostgreSQLContainer bd) {
        return jdbc(bd).queryForObject("SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank"
                + " DESC LIMIT 1", String.class);
    }

    /** La aplicacion real con un perfil; los argumentos de linea de comandos ganan a la configuracion de pruebas. */
    static ConfigurableApplicationContext arrancar(String perfil, String url, String usuario, String clave,
                                                   String... extra) {
        var args = new ArrayList<>(List.of(
                "--spring.datasource.url=" + url, "--spring.datasource.username=" + usuario,
                "--spring.datasource.password=" + clave,
                "--authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
                "--fitsense.ai.enabled=false", "--fitsense.ai.api-token=", "--server.port=0",
                "--spring.main.banner-mode=off", "--fitsense.plan-generation.worker.enabled=false",
                "--fitsense.ai-operations.recovery.enabled=false", "--fitsense.operations.alerts.enabled=false"));
        if (perfil != null) args.add("--spring.profiles.active=" + perfil);
        args.addAll(List.of(extra));
        return SpringApplication.run(FitsenseApplication.class, args.toArray(String[]::new));
    }

    static ConfigurableApplicationContext arrancar(String perfil, PostgreSQLContainer bd, String... extra) {
        return arrancar(perfil, bd.getJdbcUrl(), bd.getUsername(), bd.getPassword(), extra);
    }

    static Throwable falla(Runnable arranque) {
        return assertThrows(Throwable.class, arranque::run);
    }

    static boolean causa(Throwable t, String texto) {
        for (; t != null; t = t.getCause()) if (String.valueOf(t.getMessage()).contains(texto)) return true;
        return false;
    }

    // ------------------------------------------------------------------ local-dev

    @Test
    @DisplayName("local-dev: V65 -> aplica V66 sola al arrancar y registra cual aplico")
    void localDevMigraYRegistra(CapturedOutput salida) {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            try (var app = arrancar("local-dev", bd)) {
                assertTrue(app.isActive());
            }
            assertEquals("66", ultima(bd));
            assertTrue(salida.getAll().contains("FLYWAY_LOCAL_DEV aplicadas 1 migraciones sobre la base LOCAL (de 65 a 66)"),
                    "registra que migraciones aplico");
            assertTrue(salida.getAll().contains("V66 (operaciones ia sincrona y ciclo semanal)"));
        }
    }

    @Test
    @DisplayName("local-dev: base vacia -> la crea entera (V1..V66), como antes")
    void localDevBaseVacia() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            try (var app = arrancar("local-dev", bd)) {
                assertTrue(app.isActive());
            }
            assertEquals("66", ultima(bd));
        }
    }

    @Test
    @DisplayName("local-dev: checksum distinto -> se detiene sin aplicar ni reparar")
    void localDevChecksum() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            jdbc(bd).update("UPDATE flyway_schema_history SET checksum = checksum + 1 WHERE version = '60'");
            var antes = historial(bd);
            var error = falla(() -> arrancar("local-dev", bd).close());
            assertTrue(causa(error, "checksum") || causa(error, "Checksum"), String.valueOf(error));
            assertEquals(antes, historial(bd), "ni V66 ni repair");
        }
    }

    @Test
    @DisplayName("local-dev: migracion fallida en el historial -> se detiene sin reintentar ni reparar")
    void localDevFallida() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            jdbc(bd).update("UPDATE flyway_schema_history SET success = FALSE WHERE version = '65'");
            var antes = historial(bd);
            falla(() -> arrancar("local-dev", bd).close());
            assertEquals(antes, historial(bd));
        }
    }

    @Test
    @DisplayName("local-dev contra el host de Neon: se niega antes de abrir ninguna conexion")
    void localDevNuncaNeon() {
        var error = falla(() -> arrancar("local-dev", NEON, "neondb_owner", "no-es-la-clave").close());
        assertTrue(causa(error, "la base de datos debe ser local"), String.valueOf(error));
    }

    // ------------------------------------------------------------------ prod

    @Test
    @DisplayName("prod: V65 con V66 pendiente -> no arranca y la base no cambia")
    void prodProtegido() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            var antes = historial(bd);
            var error = falla(() -> arrancar("prod", bd).close());
            boolean bloqueo = false;
            for (Throwable t = error; t != null; t = t.getCause())
                bloqueo |= t instanceof ProteccionDeMigraciones.MigracionesBloqueadasException;
            assertTrue(bloqueo, String.valueOf(error));
            assertEquals(antes, historial(bd));
        }
    }

    @Test
    @DisplayName("prod: solo migra con FITSENSE_FLYWAY_MIGRATE=true, explicito")
    void prodMigracionExplicita() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            try (var app = arrancar("prod", bd, "--fitsense.flyway.migrate=true")) {
                assertTrue(app.isActive());
            }
            assertEquals("66", ultima(bd));
        }
    }

    // ------------------------------------------------------------------ pruebas

    @Test
    @DisplayName("pruebas (sin perfil, configuracion de test): migran su base desechable")
    void pruebasMigranSuBaseDesechable() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            try (var app = arrancar(null, bd)) {
                assertEquals("true", app.getEnvironment().getProperty(ProteccionDeMigraciones.PROPIEDAD));
            }
            assertEquals("66", ultima(bd));
        }
    }
}
