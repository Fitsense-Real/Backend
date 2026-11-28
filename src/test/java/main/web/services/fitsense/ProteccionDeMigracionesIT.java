package main.web.services.fitsense;

import main.web.services.fitsense.shared.infrastructure.config.ProteccionDeMigraciones;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PROTECCION DE MIGRACIONES con la aplicacion REAL arrancada contra bases locales DESECHABLES (una por escenario): nunca
 * Neon. Sin {@code FITSENSE_FLYWAY_MIGRATE=true}, el arranque solo valida: con migraciones pendientes o inconsistencias
 * no arranca y la base queda identica; con la base al dia arranca sin escribir nada. Con la autorizacion, migra.
 */
@DisplayName("Proteccion de migraciones: sin autorizacion no se migra; pendientes o inconsistencias detienen el arranque")
class ProteccionDeMigracionesIT {

    static Flyway flyway(PostgreSQLContainer bd, String objetivo) {
        return Flyway.configure().dataSource(bd.getJdbcUrl(), bd.getUsername(), bd.getPassword())
                .locations("classpath:db/migration").placeholderReplacement(false).target(objetivo).load();
    }

    static JdbcTemplate jdbc(PostgreSQLContainer bd) {
        return new JdbcTemplate(new DriverManagerDataSource(bd.getJdbcUrl(), bd.getUsername(), bd.getPassword()));
    }

    /** La foto de la base: historial de Flyway completo y lista de tablas. Si no cambia, no se escribio nada relevante. */
    static Map<String, Object> foto(PostgreSQLContainer bd) {
        var j = jdbc(bd);
        boolean hay = Boolean.TRUE.equals(j.queryForObject(
                "SELECT to_regclass('public.flyway_schema_history') IS NOT NULL", Boolean.class));
        List<Map<String, Object>> historial = hay ? j.queryForList("SELECT installed_rank, version, checksum, success"
                + " FROM flyway_schema_history ORDER BY installed_rank") : List.of();
        var tablas = j.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
                + " ORDER BY 1", String.class);
        return Map.of("historial", historial, "tablas", tablas);
    }

    /** La aplicacion real, con argumentos de linea de comandos (ganan a cualquier configuracion de pruebas). */
    static ConfigurableApplicationContext arrancar(PostgreSQLContainer bd, boolean migrar) {
        return SpringApplication.run(FitsenseApplication.class,
                "--spring.datasource.url=" + bd.getJdbcUrl(),
                "--spring.datasource.username=" + bd.getUsername(),
                "--spring.datasource.password=" + bd.getPassword(),
                "--" + ProteccionDeMigraciones.PROPIEDAD + "=" + migrar,
                "--authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
                "--fitsense.ai.enabled=false", "--fitsense.ai.api-token=",
                "--server.port=0", "--spring.main.banner-mode=off",
                "--fitsense.plan-generation.worker.enabled=false",
                "--fitsense.ai-operations.recovery.enabled=false",
                "--fitsense.operations.alerts.enabled=false");
    }

    static String bloqueo(PostgreSQLContainer bd) {
        var error = assertThrows(Throwable.class, () -> arrancar(bd, false).close());
        for (Throwable t = error; t != null; t = t.getCause())
            if (t instanceof ProteccionDeMigraciones.MigracionesBloqueadasException) return t.getMessage();
        fail("El arranque fallo por otro motivo: " + error);
        return null;
    }

    @Test
    @DisplayName("base vacia: no arranca y no crea nada (ni la tabla de Flyway)")
    void baseVacia() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            var antes = foto(bd);
            var mensaje = bloqueo(bd);
            assertTrue(mensaje.contains("version ninguna") && mensaje.contains("pendientes"), mensaje);
            assertEquals(antes, foto(bd), "la base sigue vacia");
            assertEquals(List.of(), foto(bd).get("tablas"));
        }
    }

    @Test
    @DisplayName("base en V65 con V66 pendiente: no arranca, no aplica V66 y la base queda identica")
    void migracionPendiente() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            var antes = foto(bd);
            var mensaje = bloqueo(bd);
            assertTrue(mensaje.contains("version 65") && mensaje.contains("V66")
                    && mensaje.contains("FITSENSE_FLYWAY_MIGRATE=true"), mensaje);
            assertEquals(antes, foto(bd), "ni V66 ni ningun otro cambio");
            assertEquals(0, jdbc(bd).queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name ="
                    + " 'plan_generation_operations' AND column_name = 'operation_key'", Integer.class), "V66 no se aplico");
        }
    }

    @Test
    @DisplayName("base muy atrasada (V33): no arranca y lista las pendientes, sin tocar nada")
    void muyAtrasada() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "33").migrate();
            var antes = foto(bd);
            var mensaje = bloqueo(bd);
            assertTrue(mensaje.contains("version 33") && mensaje.contains("V34") && mensaje.contains("V66"), mensaje);
            assertEquals(antes, foto(bd));
        }
    }

    @Test
    @DisplayName("checksum distinto (script cambiado tras aplicarse): no arranca, sin repair ni migrate")
    void checksumDistinto() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "66").migrate();
            jdbc(bd).update("UPDATE flyway_schema_history SET checksum = checksum + 1 WHERE version = '60'");
            var antes = foto(bd);
            var mensaje = bloqueo(bd);
            assertTrue(mensaje.contains("no coincide") && mensaje.toLowerCase().contains("checksum"), mensaje);
            assertEquals(antes, foto(bd), "el historial sigue con el checksum distinto: no se repara solo");
        }
    }

    @Test
    @DisplayName("migracion fallida registrada en el historial: no arranca y no se reintenta")
    void migracionFallida() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "66").migrate();
            jdbc(bd).update("UPDATE flyway_schema_history SET success = FALSE WHERE version = '66'");
            var antes = foto(bd);
            var mensaje = bloqueo(bd);
            assertTrue(mensaje.contains("FLYWAY_PROTEGIDO"), mensaje);
            assertEquals(antes, foto(bd));
        }
    }

    @Test
    @DisplayName("base al dia (V66): arranca sin migrar ni escribir en el historial")
    void alDia() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "66").migrate();
            var antes = foto(bd);
            try (var app = arrancar(bd, false)) {
                assertTrue(app.isActive());
                assertTrue(app.getBeanNamesForType(org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy.class)
                        .length == 1, "la estrategia de solo validacion esta activa");
            }
            assertEquals(antes.get("historial"), foto(bd).get("historial"), "el historial de Flyway no cambia");
        }
    }

    @Test
    @DisplayName("con FITSENSE_FLYWAY_MIGRATE=true se migra de forma explicita (V65 -> V66) y arranca")
    void migracionAutorizada() {
        try (var bd = new PostgreSQLContainer("postgres:16-alpine")) {
            bd.start();
            flyway(bd, "65").migrate();
            try (var app = arrancar(bd, true)) {
                assertTrue(app.isActive());
                assertEquals(0, app.getBeanNamesForType(
                        org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy.class).length);
            }
            assertEquals("66", jdbc(bd).queryForObject("SELECT version FROM flyway_schema_history WHERE success ORDER BY"
                    + " installed_rank DESC LIMIT 1", String.class));
        }
    }
}
