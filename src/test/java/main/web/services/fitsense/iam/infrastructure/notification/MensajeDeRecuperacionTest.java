package main.web.services.fitsense.iam.infrastructure.notification;

import main.web.services.fitsense.shared.infrastructure.mail.CorreoSaliente;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Correo de recuperacion: logotipo oficial de Kora, codigo, vigencia configurada, texto y HTML, sin datos")
class MensajeDeRecuperacionTest {

    static final String LARGO = "Xq3vT9-kLm2_Pz8aB4cD6eF1gH5iJ7kL0mN2oP4qR6s"; // 43 caracteres, como los reales
    static final String LOGO = "https://koralabs.fit/assets/apple-touch-icon.png";
    static final MensajeDeRecuperacion.Identidad KORA = new MensajeDeRecuperacion.Identidad("Kora", Optional.of(LOGO),
            Optional.of("support@koralabs.fit"));
    static final MensajeDeRecuperacion.Identidad SIN_EXTRAS = new MensajeDeRecuperacion.Identidad("Kora",
            Optional.empty(), Optional.empty());

    static CorreoSaliente.Mensaje correo(String token, long min, MensajeDeRecuperacion.Identidad id) {
        return MensajeDeRecuperacion.crear("p@pruebas.invalid", token, Optional.empty(), min, id);
    }

    @Test
    @DisplayName("texto plano: estructura, el codigo, la vigencia configurada, un solo uso, solo el mas reciente, pie")
    void textoPlano() {
        var m = correo("TOKEN_abc-1", 10, KORA);
        assertEquals("Recuperación de contraseña — Kora", m.asunto());
        assertEquals("RECUPERACION_CONTRASENA", m.tipo());
        String t = m.texto();
        assertTrue(t.startsWith("Kora\n\nRecupera tu contraseña\n\nHola,\n\nRecibimos una solicitud para restablecer la"
                + " contraseña de tu cuenta de Kora.\nIntroduce el siguiente código en la aplicación para continuar."), t);
        assertTrue(t.contains("Tu código de recuperación es:\n\nTOKEN_abc-1\n"));
        assertTrue(t.contains("- Válido durante 10 minutos.\n- Solo puede utilizarse una vez.\n- Si solicitaste varios"
                + " códigos, únicamente es válido el más reciente."), t);
        assertTrue(t.contains("Si no solicitaste este cambio, puedes ignorar este correo. Por seguridad, nunca compartas"
                + " tu código."));
        assertTrue(t.endsWith("Equipo Kora\nsupport@koralabs.fit\n"), t);
        assertTrue(correo("T", 30, KORA).texto().contains("Válido durante 30 minutos."),
                "la vigencia sale de la configuracion (la misma que usa el servicio): ni 10 ni 30 fijos");
        assertTrue(correo("T", 10, SIN_EXTRAS).texto().endsWith("Equipo Kora\n"), "sin contacto configurado");
    }

    @Test
    @DisplayName("cabecera: simbolo oficial (URL https publica) con texto alternativo y el nombre «kora» en texto")
    void logotipo() {
        String h = correo(LARGO, 10, KORA).html();
        assertTrue(h.contains("<img src=\"" + LOGO + "\" width=\"40\" height=\"40\" alt=\"Kora\""), "simbolo y alt");
        assertTrue(h.contains("class=\"k-word\"") && h.contains(">kora</td>"),
                "el nombre va en texto: se lee aunque las imagenes esten bloqueadas");
        assertEquals(1, h.split("<img", -1).length - 1, "una sola imagen: el simbolo");
        String sin = correo(LARGO, 10, SIN_EXTRAS).html();
        assertFalse(sin.contains("<img"), "sin URL configurada, sin imagen");
        assertTrue(sin.contains(">kora</td>"), "y el nombre sigue");
    }

    @Test
    @DisplayName("la URL del logotipo solo puede ser https publica; vacia la desactiva")
    void validarLogo() {
        assertEquals(Optional.empty(), MensajeDeRecuperacion.validarLogo(" "));
        assertEquals(Optional.of(LOGO), MensajeDeRecuperacion.validarLogo(" " + LOGO + " "));
        for (String mala : new String[]{"http://koralabs.fit/assets/apple-touch-icon.png", "file:///tmp/logo.png",
                "assets/images/kora/logo.png", "data:image/png;base64,AAAA", "https://"})
            assertThrows(IllegalStateException.class, () -> MensajeDeRecuperacion.validarLogo(mala), mala);
    }

    @Test
    @DisplayName("HTML: contenido pedido, fondo claro, sin cabecera verde, sin JavaScript ni CSS externo")
    void html() {
        String h = correo(LARGO, 10, KORA).html();
        for (String parte : new String[]{"Recupera tu contraseña", "Hola,",
                "Recibimos una solicitud para restablecer la contraseña de tu cuenta de Kora.",
                "Introduce el siguiente código en la aplicación para continuar.", "Código de recuperación",
                "Válido durante 10 minutos.", "Solo puede utilizarse una vez.",
                "Si solicitaste varios códigos, únicamente es válido el más reciente.",
                "Si no solicitaste este cambio, puedes ignorar este correo.", "Equipo Kora",
                "href=\"mailto:support@koralabs.fit\""})
            assertTrue(h.contains(parte), parte);
        assertTrue(h.contains("background-color:" + MensajeDeRecuperacion.MARFIL), "fondo marfil");
        assertTrue(h.contains("background-color:#FFFFFF"), "tarjeta blanca");
        assertFalse(h.contains("background-color:" + MensajeDeRecuperacion.BOSQUE + ";border-radius:12px 12px 0 0"),
                "ya no hay cabecera verde (PR #110)");
        assertTrue(h.contains("max-width:560px") && h.contains("<!--[if mso]>") && h.contains("name=\"viewport\""));
        assertFalse(h.contains("<script") || h.contains("<link") || h.contains("@import") || h.contains("url("),
                "sin JavaScript, hojas externas ni recursos en CSS");
        assertFalse(h.replace("mailto:", "").replace(LOGO, "").contains("http"),
                "el unico recurso externo es el simbolo oficial");
        assertFalse(h.contains("&aacute;") || h.contains("&ntilde;"), "tildes en UTF-8, no como entidades");
        assertTrue(h.contains("contraseña") && h.contains("código") && h.contains("únicamente"));
    }

    @Test
    @DisplayName("modo oscuro: colores de Mobile para clientes que lo admiten (prefers-color-scheme y Outlook)")
    void modoOscuro() {
        String h = correo(LARGO, 10, KORA).html();
        assertTrue(h.contains("@media (prefers-color-scheme:dark)") && h.contains("[data-ogsc]"));
        assertTrue(h.contains("name=\"color-scheme\" content=\"light dark\""));
        for (String color : new String[]{MensajeDeRecuperacion.OSCURO_FONDO, MensajeDeRecuperacion.OSCURO_TARJETA,
                MensajeDeRecuperacion.OSCURO_TEXTO, MensajeDeRecuperacion.OSCURO_SECUNDARIO})
            assertTrue(h.contains(color), color);
        assertTrue(h.contains("@media (max-width:480px)"), "ajuste para pantallas estrechas");
    }

    @Test
    @DisplayName("codigo largo: completo, solo en su recuadro monoespaciado y partible para no desbordar en 320 px")
    void codigoLargo() {
        String h = correo(LARGO, 10, KORA).html();
        int i = h.indexOf(">" + LARGO + "</td>");
        assertTrue(i > 0, "el codigo completo, solo, en su celda");
        String celda = h.substring(h.lastIndexOf("<td", i), i);
        assertTrue(celda.contains("class=\"k-code\"") && celda.contains("monospace")
                && celda.contains("word-break:break-all") && celda.contains("overflow-wrap:anywhere")
                && celda.contains("user-select:all"), "un toque selecciona el codigo entero: " + celda);
        assertEquals(1, h.split(java.util.regex.Pattern.quote(LARGO), -1).length - 1, "una sola vez en el HTML");
    }

    @Test
    @DisplayName("contraste WCAG AA (>= 4.5:1) de cada texto sobre su fondo, en claro y en oscuro")
    void contraste() {
        String blanco = "#FFFFFF";
        String[][] pares = {
                {MensajeDeRecuperacion.TEXTO, blanco, "texto"},
                {MensajeDeRecuperacion.BOSQUE, blanco, "titulo, nombre y firma"},
                {MensajeDeRecuperacion.SECUNDARIO, blanco, "etiqueta, aviso y enlace"},
                {MensajeDeRecuperacion.BOSQUE, MensajeDeRecuperacion.MARFIL, "codigo sobre su recuadro"},
                {MensajeDeRecuperacion.BOSQUE, MensajeDeRecuperacion.LIMA, "texto alternativo del simbolo"},
                {MensajeDeRecuperacion.OSCURO_TEXTO, MensajeDeRecuperacion.OSCURO_TARJETA, "oscuro: texto"},
                {MensajeDeRecuperacion.OSCURO_SECUNDARIO, MensajeDeRecuperacion.OSCURO_TARJETA, "oscuro: aviso"},
                {MensajeDeRecuperacion.LIMA, MensajeDeRecuperacion.OSCURO_RECUADRO, "oscuro: codigo"},
                {MensajeDeRecuperacion.LIMA, MensajeDeRecuperacion.OSCURO_TARJETA, "oscuro: enlace"}};
        for (String[] p : pares)
            assertTrue(contraste(p[0], p[1]) >= 4.5, p[2] + " " + contraste(p[0], p[1]));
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
        var raro = MensajeDeRecuperacion.crear("p@pruebas.invalid", "<b>", Optional.empty(), 10,
                new MensajeDeRecuperacion.Identidad("K&<x>", Optional.of("https://x.invalid/a\"b.png"),
                        Optional.of("a\"><script>@pruebas.invalid")));
        String h = raro.html();
        assertFalse(h.contains("<b>") || h.contains("<x>") || h.contains("<script>") || h.contains("a\"b.png"));
        var enlace = MensajeDeRecuperacion.crear("p@pruebas.invalid", "TOKEN_abc-1",
                Optional.of("https://web.pruebas.invalid/restablecer?token={token}"), 10, KORA);
        assertTrue(enlace.texto().contains("https://web.pruebas.invalid/restablecer?token=TOKEN_abc-1"));
        assertTrue(enlace.html().contains("href=\"https://web.pruebas.invalid/restablecer?token=TOKEN_abc-1\""));
    }

    @Test
    @DisplayName("nunca lleva la contrasena, el destinatario ni datos de salud o entrenamiento")
    void sinDatosDeLaCuenta() {
        var m = MensajeDeRecuperacion.crear("persona@pruebas.invalid", "TOKEN_abc-1", Optional.empty(), 10, KORA);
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
