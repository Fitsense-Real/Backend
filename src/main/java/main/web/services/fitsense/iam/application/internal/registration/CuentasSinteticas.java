package main.web.services.fitsense.iam.application.internal.registration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Cuentas SINTETICAS (pruebas del equipo): las decide el SERVIDOR, nunca la app ni la peticion. Una cuenta es sintetica
 * si su correo termina en uno de los sufijos de dominio de {@code fitsense.synthetic-accounts.email-suffixes}
 * (variable {@code FITSENSE_SYNTHETIC_ACCOUNTS_EMAIL_SUFFIXES}); por omision {@code .invalid}, el dominio de nivel
 * superior reservado por la RFC 2606/6761, que no existe ni recibe correo (p. ej. {@code @pruebas.invalid}). Ninguna
 * persona real puede registrarse con uno, asi que la regla no saca a nadie del estudio por error.
 * <p>
 * Se evalua en cada consulta a partir de {@code users.email}: no hay columna ni migracion (el despliegue no exige
 * {@code FITSENSE_FLYWAY_MIGRATE}) y las cuentas sinteticas ya existentes quedan excluidas sin tocar datos. Una cuenta
 * sintetica inicia sesion, genera planes y entrena como cualquier otra; solo queda FUERA de las exportaciones y de las
 * metricas agregadas de investigacion ({@link #excluir(String)}).
 */
@Component
public class CuentasSinteticas {

    public static final String PROPIEDAD = "fitsense.synthetic-accounts.email-suffixes";

    /** Un sufijo de dominio: empieza por punto; solo letras minusculas, cifras, guion y punto (seguro dentro de LIKE). */
    private static final Pattern SUFIJO = Pattern.compile("\\.[a-z0-9-]+(\\.[a-z0-9-]+)*");

    private static final Logger log = LoggerFactory.getLogger(CuentasSinteticas.class);

    private final List<String> sufijos;

    public CuentasSinteticas(@Value("${" + PROPIEDAD + ":.invalid}") String valor) {
        this.sufijos = Arrays.stream(valor == null ? new String[0] : valor.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).distinct().toList();
        if (sufijos.isEmpty())
            throw new IllegalStateException(PROPIEDAD + " no puede quedar vacio: sin el, las cuentas de prueba entrarian"
                    + " en las metricas del estudio. Por omision: .invalid");
        for (var s : sufijos)
            if (!SUFIJO.matcher(s).matches())
                throw new IllegalStateException(PROPIEDAD + ": '" + s + "' no es un sufijo de dominio (p. ej. .invalid)");
        log.info("CUENTAS_SINTETICAS sufijos={} (fuera de exportaciones y metricas de investigacion)",
                String.join(",", sufijos));
    }

    public List<String> sufijos() {
        return sufijos;
    }

    public boolean esSintetica(String email) {
        if (email == null) return false;
        String e = email.trim().toLowerCase(Locale.ROOT);
        int arroba = e.lastIndexOf('@');
        if (arroba <= 0) return false;
        String dominio = e.substring(arroba + 1);
        return sufijos.stream().anyMatch(s -> dominio.endsWith(s) && dominio.length() > s.length());
    }

    /**
     * Condicion SQL que deja fuera las cuentas sinteticas de la tabla {@code users} con ese alias, con el mismo criterio
     * que {@link #esSintetica}: {@code " AND lower(u.email) NOT LIKE '%_@%_.invalid'"}. Los sufijos estan validados
     * (sin comillas, {@code %} ni {@code _}), asi que pueden ir literales.
     */
    public String excluir(String alias) {
        return sufijos.stream().map(s -> " AND lower(" + alias + ".email) NOT LIKE '%_@%_" + s + "'")
                .collect(Collectors.joining());
    }
}
