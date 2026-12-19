package main.web.services.fitsense.shared.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Entorno real de despliegue: PRODUCTION por omision con prod; STAGING declarado; DEVELOPMENT nunca con prod")
class EntornoDeDespliegueTest {

    static MockEnvironment entorno(boolean prod, String valor) {
        var e = new MockEnvironment();
        if (prod) e.setActiveProfiles("prod");
        if (valor != null) e.setProperty(EntornoDeDespliegue.PROPIEDAD, valor);
        return e;
    }

    @Test
    @DisplayName("perfil prod sin declarar (Railway) = PRODUCTION; vacio tambien")
    void prodPorOmision() {
        assertEquals(EntornoDeDespliegue.Tipo.PRODUCTION, EntornoDeDespliegue.resolver(entorno(true, null)));
        assertEquals(EntornoDeDespliegue.Tipo.PRODUCTION, EntornoDeDespliegue.resolver(entorno(true, "  ")));
    }

    @Test
    @DisplayName("perfil prod con STAGING declarado (Render) = STAGING; mayusculas indiferentes")
    void staging() {
        assertEquals(EntornoDeDespliegue.Tipo.STAGING, EntornoDeDespliegue.resolver(entorno(true, "STAGING")));
        assertEquals(EntornoDeDespliegue.Tipo.STAGING, EntornoDeDespliegue.resolver(entorno(true, " staging ")));
        assertEquals(EntornoDeDespliegue.Tipo.PRODUCTION, EntornoDeDespliegue.resolver(entorno(true, "production")));
    }

    @Test
    @DisplayName("fuera de prod (pruebas, local) = DEVELOPMENT por omision")
    void fueraDeProd() {
        assertEquals(EntornoDeDespliegue.Tipo.DEVELOPMENT, EntornoDeDespliegue.resolver(entorno(false, null)));
        assertEquals(EntornoDeDespliegue.Tipo.STAGING, EntornoDeDespliegue.resolver(entorno(false, "STAGING")));
    }

    @Test
    @DisplayName("DEVELOPMENT con el perfil prod, o un valor desconocido: no arranca")
    void invalidos() {
        assertThrows(IllegalStateException.class, () -> EntornoDeDespliegue.resolver(entorno(true, "DEVELOPMENT")));
        assertThrows(IllegalStateException.class, () -> EntornoDeDespliegue.resolver(entorno(true, "PROD")));
        assertThrows(IllegalStateException.class, () -> EntornoDeDespliegue.resolver(entorno(false, "staging-1")));
    }
}
