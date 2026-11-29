package main.web.services.fitsense.iam.infrastructure.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Correo de recuperacion: codigo o enlace, vigencia, texto y HTML, sin contrasena ni datos de la cuenta")
class MensajeDeRecuperacionTest {

    @Test
    @DisplayName("sin plantilla: el codigo; con plantilla: el enlace; vigencia, un solo uso, solo el mas reciente")
    void contenido() {
        var codigo = MensajeDeRecuperacion.crear("p@pruebas.invalid", "TOKEN_abc-1", Optional.empty(), "Kora", 30);
        assertEquals("Recuperación de contraseña — Kora", codigo.asunto());
        assertEquals("RECUPERACION_CONTRASENA", codigo.tipo());
        assertTrue(codigo.texto().startsWith("Hola,\n\nRecibimos una solicitud para restablecer la contraseña de tu"
                + " cuenta de Kora."), codigo.texto());
        assertTrue(codigo.texto().contains("Tu código de recuperación es:\n\nTOKEN_abc-1\n"));
        assertTrue(codigo.texto().contains("Este código estará disponible durante 30 minutos y solo podrá utilizarse"
                + " una vez."));
        assertTrue(codigo.texto().contains("solo es válido el más reciente"), "C6: solo el codigo mas reciente");
        assertTrue(codigo.texto().contains("Si no solicitaste este cambio, puedes ignorar este correo."));
        assertTrue(codigo.texto().contains("Por seguridad, no compartas el código con nadie."));
        assertTrue(codigo.texto().stripTrailing().endsWith("Equipo Kora"));
        assertTrue(MensajeDeRecuperacion.crear("p@pruebas.invalid", "T", Optional.empty(), "Kora", 15).texto()
                .contains("durante 15 minutos"), "la vigencia sale de la configuracion, no del texto");

        var enlace = MensajeDeRecuperacion.crear("p@pruebas.invalid", "TOKEN_abc-1",
                Optional.of("https://web.pruebas.invalid/restablecer?token={token}"), "Kora", 30);
        assertTrue(enlace.texto().contains("https://web.pruebas.invalid/restablecer?token=TOKEN_abc-1"));
        assertTrue(enlace.html().contains("href=\"https://web.pruebas.invalid/restablecer?token=TOKEN_abc-1\""));
    }

    @Test
    @DisplayName("HTML: fondo blanco, texto oscuro, sin imagenes ni recursos externos, codigo en su recuadro, escapado")
    void html() {
        var m = MensajeDeRecuperacion.crear("p@pruebas.invalid", "TOKEN_abc-1", Optional.empty(), "Kora", 30);
        String h = m.html();
        assertNotNull(h);
        assertTrue(h.contains("background-color:#ffffff"));
        assertTrue(h.contains("color:#1f2937"));
        assertFalse(h.contains("<img"), "sin imagenes");
        assertFalse(h.contains("<script"));
        assertFalse(h.contains("http"), "sin recursos ni enlaces externos cuando el correo lleva el codigo");
        assertTrue(h.contains("monospace") && h.contains(">TOKEN_abc-1</td>"), "codigo solo en su recuadro");
        assertTrue(h.contains("Recibimos una solicitud para restablecer la contraseña de tu cuenta de Kora."));
        assertTrue(h.contains("Este código estará disponible durante 30 minutos"));
        assertTrue(h.contains("Por seguridad, no compartas el código con nadie."));
        assertTrue(h.contains("Equipo Kora"));
        var raro = MensajeDeRecuperacion.crear("p@pruebas.invalid", "<b>", Optional.empty(), "K&<x>", 30);
        assertFalse(raro.html().contains("<b>") || raro.html().contains("<x>"), "todo lo variable va escapado");
    }

    @Test
    @DisplayName("nunca lleva la contrasena, el destinatario ni datos de salud o entrenamiento")
    void sinDatosDeLaCuenta() {
        var m = MensajeDeRecuperacion.crear("persona@pruebas.invalid", "TOKEN_abc-1", Optional.empty(), "Kora", 30);
        for (String cuerpo : new String[]{m.texto(), m.html()}) {
            assertFalse(cuerpo.contains("persona@pruebas.invalid"));
            assertFalse(cuerpo.toLowerCase().contains("contraseña actual"));
            for (String palabra : new String[]{"entren", "plan", "dolor", "salud", "peso"})
                assertFalse(cuerpo.toLowerCase().contains(palabra), palabra);
        }
    }

    @Test
    @DisplayName("plantilla: vacia vale; exige {token} y https (http solo en localhost)")
    void plantilla() {
        assertEquals(Optional.empty(), MensajeDeRecuperacion.validarPlantilla(" "));
        assertThrows(IllegalStateException.class,
                () -> MensajeDeRecuperacion.validarPlantilla("https://web.pruebas.invalid/restablecer"));
        assertThrows(IllegalStateException.class,
                () -> MensajeDeRecuperacion.validarPlantilla("http://web.pruebas.invalid/r?t={token}"));
        assertTrue(MensajeDeRecuperacion.validarPlantilla("http://localhost:8080/r?t={token}").isPresent());
    }
}
