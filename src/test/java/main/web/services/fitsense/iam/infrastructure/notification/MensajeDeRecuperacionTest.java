package main.web.services.fitsense.iam.infrastructure.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Correo de recuperacion: diseno de Kora, codigo, vigencia configurada, texto y HTML, sin datos de la cuenta")
class MensajeDeRecuperacionTest {

    static final String LARGO = "Xq3vT9-kLm2_Pz8aB4cD6eF1gH5iJ7kL0mN2oP4qR6s"; // 43 caracteres, como los reales
    static final Optional<String> AYUDA = Optional.of("support@koralabs.fit");

    static main.web.services.fitsense.shared.infrastructure.mail.CorreoSaliente.Mensaje correo(String token, long min,
                                                                                               Optional<String> ayuda) {
        return MensajeDeRecuperacion.crear("p@pruebas.invalid", token, Optional.empty(), "Kora", min, ayuda);
    }

    @Test
    @DisplayName("texto plano: estructura pedida, el codigo, la vigencia configurada, solo el mas reciente, pie")
    void textoPlano() {
        var m = correo("TOKEN_abc-1", 10, AYUDA);
        assertEquals("Recuperación de contraseña — Kora", m.asunto());
        assertEquals("RECUPERACION_CONTRASENA", m.tipo());
        String t = m.texto();
        assertTrue(t.startsWith("Kora\n\nRecupera tu contraseña\n\nHola,\n\nRecibimos una solicitud para restablecer la"
                + " contraseña de tu cuenta de Kora.\nIntroduce el siguiente código en la aplicación para continuar."), t);
        assertTrue(t.contains("Tu código de recuperación es:\n\nTOKEN_abc-1\n"));
        assertTrue(t.contains("Este código es válido durante 10 minutos y solo puede utilizarse una vez."));
        assertTrue(t.contains("Si solicitaste varios códigos, únicamente será válido el más reciente."), "C6");
        assertTrue(t.contains("Si no solicitaste este cambio, puedes ignorar este correo."));
        assertTrue(t.contains("Por seguridad, nunca compartas tu código de recuperación."));
        assertTrue(t.endsWith("Equipo Kora\nsupport@koralabs.fit\n"), t);
        assertTrue(correo("T", 30, AYUDA).texto().contains("durante 30 minutos"),
                "la vigencia sale de la configuracion (la misma que usa el servicio), no se fija en la plantilla");
        assertTrue(correo("T", 10, Optional.empty()).texto().endsWith("Equipo Kora\n"), "sin contacto configurado");
    }

    @Test
    @DisplayName("HTML: estructura y colores de Kora, sin imagenes, CSS externo ni JavaScript, todo en linea")
    void html() {
        String h = correo(LARGO, 10, AYUDA).html();
        for (String parte : new String[]{"Recupera tu contraseña", "Hola,",
                "Recibimos una solicitud para restablecer la contraseña de tu cuenta de Kora.",
                "Introduce el siguiente código en la aplicación para continuar.", "Tu código de recuperación",
                "Este código es válido durante 10 minutos y solo puede utilizarse una vez.",
                "Si solicitaste varios códigos, únicamente será válido el más reciente.",
                "Si no solicitaste este cambio, puedes ignorar este correo.",
                "Por seguridad, nunca compartas tu código de recuperación.", "Equipo Kora",
                "href=\"mailto:support@koralabs.fit\""})
            assertTrue(h.contains(parte), parte);
        assertTrue(h.contains("background-color:" + MensajeDeRecuperacion.MARFIL), "fondo general claro");
        assertTrue(h.contains("background-color:#FFFFFF"), "contenedor blanco");
        assertTrue(h.contains("background-color:" + MensajeDeRecuperacion.BOSQUE), "encabezado verde de Kora");
        assertTrue(h.contains("max-width:560px") && h.contains("<!--[if mso]>"), "ancho maximo y Outlook");
        assertTrue(h.contains("name=\"viewport\""));
        assertFalse(h.contains("<img") || h.contains("<script") || h.contains("<link") || h.contains("<style"),
                "sin imagenes, JavaScript ni CSS externo o en bloque");
        assertFalse(h.replace("mailto:", "").contains("http"), "ningun recurso ni enlace externo con el codigo");
        assertFalse(h.contains("&aacute;") || h.contains("&ntilde;"), "tildes en UTF-8, no como entidades");
        assertTrue(h.contains("contraseña") && h.contains("código") && h.contains("únicamente"));
        assertFalse(correo(LARGO, 10, Optional.empty()).html().contains("mailto:"), "sin contacto, sin enlace");
    }

    @Test
    @DisplayName("codigo largo: solo, en su recuadro monoespaciado, partible para no desbordar en 320 px")
    void codigoLargo() {
        String h = correo(LARGO, 10, AYUDA).html();
        int i = h.indexOf(">" + LARGO + "</div>");
        assertTrue(i > 0, "el codigo completo, solo, dentro de su bloque");
        String bloque = h.substring(h.lastIndexOf("<div", i), i);
        assertTrue(bloque.contains("monospace") && bloque.contains("word-break:break-all")
                && bloque.contains("overflow-wrap:anywhere"), bloque);
        assertEquals(1, h.split(java.util.regex.Pattern.quote(LARGO), -1).length - 1, "una sola vez en el HTML");
    }

    @Test
    @DisplayName("contraste WCAG AA (>= 4.5:1) de cada texto sobre su fondo")
    void contraste() {
        String blanco = "#FFFFFF";
        assertTrue(contraste(MensajeDeRecuperacion.TEXTO, blanco) >= 4.5, "texto");
        assertTrue(contraste(MensajeDeRecuperacion.SECUNDARIO, blanco) >= 4.5, "avisos de seguridad y pie");
        assertTrue(contraste(MensajeDeRecuperacion.BOSQUE, blanco) >= 4.5, "titulo");
        assertTrue(contraste(blanco, MensajeDeRecuperacion.BOSQUE) >= 4.5, "marca en el encabezado");
        assertTrue(contraste(MensajeDeRecuperacion.BOSQUE, MensajeDeRecuperacion.SUAVE) >= 4.5, "codigo");
        assertTrue(contraste(MensajeDeRecuperacion.SECUNDARIO, MensajeDeRecuperacion.SUAVE) >= 4.5, "etiqueta");
    }

    static double contraste(String a, String b) {
        double la = luminancia(a), lb = luminancia(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static double luminancia(String hex) {
        double[] c = new double[3];
        for (int i = 0; i < 3; i++) {
            double v = Integer.parseInt(hex.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            c[i] = v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    @Test
    @DisplayName("todo lo variable va escapado; el enlace (si se configura) sigue funcionando")
    void escapadoYEnlace() {
        var raro = MensajeDeRecuperacion.crear("p@pruebas.invalid", "<b>", Optional.empty(), "K&<x>", 10,
                Optional.of("a\"><script>@pruebas.invalid"));
        assertFalse(raro.html().contains("<b>") || raro.html().contains("<x>") || raro.html().contains("<script>"));
        var enlace = MensajeDeRecuperacion.crear("p@pruebas.invalid", "TOKEN_abc-1",
                Optional.of("https://web.pruebas.invalid/restablecer?token={token}"), "Kora", 10, AYUDA);
        assertTrue(enlace.texto().contains("https://web.pruebas.invalid/restablecer?token=TOKEN_abc-1"));
        assertTrue(enlace.html().contains("href=\"https://web.pruebas.invalid/restablecer?token=TOKEN_abc-1\""));
    }

    @Test
    @DisplayName("nunca lleva la contrasena, el destinatario ni datos de salud o entrenamiento")
    void sinDatosDeLaCuenta() {
        var m = MensajeDeRecuperacion.crear("persona@pruebas.invalid", "TOKEN_abc-1", Optional.empty(), "Kora", 10,
                AYUDA);
        for (String cuerpo : new String[]{m.texto(), m.html()}) {
            assertFalse(cuerpo.contains("persona@pruebas.invalid"));
            assertFalse(cuerpo.toLowerCase().contains("contraseña actual"));
            for (String palabra : new String[]{"entren", "dolor", "salud", "peso", "plan "})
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
