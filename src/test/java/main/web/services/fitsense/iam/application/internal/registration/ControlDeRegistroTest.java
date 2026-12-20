package main.web.services.fitsense.iam.application.internal.registration;

import main.web.services.fitsense.shared.infrastructure.config.EntornoDeDespliegue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static main.web.services.fitsense.shared.infrastructure.config.EntornoDeDespliegue.Tipo.*;
import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Interruptor del registro: cerrado por omision solo en PRODUCTION; true/false explicitos mandan")
class ControlDeRegistroTest {

    @Test
    @DisplayName("sin valor: PRODUCTION cerrado; STAGING y DEVELOPMENT abiertos")
    void porOmision() {
        assertFalse(ControlDeRegistro.resolver(null, PRODUCTION));
        assertFalse(ControlDeRegistro.resolver("  ", PRODUCTION));
        assertTrue(ControlDeRegistro.resolver("", STAGING));
        assertTrue(ControlDeRegistro.resolver("", DEVELOPMENT));
    }

    @Test
    @DisplayName("explicito: manda en cualquier entorno")
    void explicito() {
        for (var e : EntornoDeDespliegue.Tipo.values()) {
            assertTrue(ControlDeRegistro.resolver(" TRUE ", e));
            assertFalse(ControlDeRegistro.resolver("false", e));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"si", "1", "yes", "on", "abierto", "truee"})
    @DisplayName("otro valor: no arranca (un error de escritura no abre el registro)")
    void invalido(String v) {
        var ex = assertThrows(IllegalStateException.class, () -> ControlDeRegistro.resolver(v, PRODUCTION));
        assertTrue(ex.getMessage().contains("fitsense.registration.enabled"), ex.getMessage());
    }
}
