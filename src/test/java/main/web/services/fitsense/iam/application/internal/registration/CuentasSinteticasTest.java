package main.web.services.fitsense.iam.application.internal.registration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Cuentas sinteticas: las decide el servidor por el sufijo del dominio (.invalid por omision)")
class CuentasSinteticasTest {

    final CuentasSinteticas porOmision = new CuentasSinteticas(".invalid");

    @ParameterizedTest
    @ValueSource(strings = {"val-staging-1@pruebas.invalid", "QA@Equipo.INVALID", " x@a.b.invalid ", "a@x.invalid"})
    @DisplayName("correo bajo .invalid (dominio reservado que no recibe correo): sintetica")
    void sinteticas(String email) {
        assertTrue(porOmision.esSintetica(email));
    }

    @ParameterizedTest
    @ValueSource(strings = {"persona@gmail.com", "x@koralabs.fit", "x@invalid", "x@.invalid", "x@invalid.com",
            "x@pruebas.invalid.com", "pruebas.invalid", "@pruebas.invalid", "x@pruebasinvalid", ""})
    @DisplayName("cualquier otro correo: NO sintetica (una persona real nunca queda fuera por error)")
    void reales(String email) {
        assertFalse(porOmision.esSintetica(email));
        assertFalse(porOmision.esSintetica(null));
    }

    @Test
    @DisplayName("varios sufijos, en minusculas y sin repetir; la condicion SQL usa el mismo criterio")
    void variosSufijos() {
        var c = new CuentasSinteticas(" .sintetica.invalid , .QA.example ,.sintetica.invalid");
        assertEquals(List.of(".sintetica.invalid", ".qa.example"), c.sufijos());
        assertTrue(c.esSintetica("x@equipo.qa.example"));
        assertFalse(c.esSintetica("x@pruebas.invalid"), "con otro sufijo, .invalid ya no es sintetico");
        assertEquals(" AND lower(u.email) NOT LIKE '%_@%_.sintetica.invalid'"
                + " AND lower(u.email) NOT LIKE '%_@%_.qa.example'", c.excluir("u"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " , ", "invalid", ".inv'alid", ".in%valid", ".in_valid", ".a..b", "@x.invalid",
            ".invalid;DROP"})
    @DisplayName("configuracion vacia o que no es un sufijo de dominio: no arranca (nada se inyecta en el SQL)")
    void configuracionInvalida(String valor) {
        assertThrows(IllegalStateException.class, () -> new CuentasSinteticas(valor));
    }
}
