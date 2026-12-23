package main.web.services.fitsense.iam.infrastructure.notification;

import main.web.services.fitsense.shared.infrastructure.mail.CorreoSaliente;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.util.Optional;

/**
 * Correo de recuperacion con la identidad oficial de Kora.
 * <p>
 * Cabecera: el SIMBOLO oficial (PNG publico de la landing, {@code fitsense.mail.logo-url}) junto a la palabra «kora» en
 * texto, como compone su logotipo la landing (simbolo + nombre); con las imagenes bloqueadas el nombre sigue a la
 * vista. Fondo marfil, tarjeta blanca, verde bosque, acentos lima discretos (paleta de Mobile). Tablas y estilos en
 * linea para Gmail y Outlook; un bloque {@code <style>} solo para el modo oscuro y pantallas estrechas, que los
 * clientes que no lo admiten ignoran sin romper nada. Cabe en 320 px aunque el codigo sea largo.
 * <p>
 * La vigencia es la configurada ({@code fitsense.password-reset.ttl-minutes}, la misma que aplica el servicio). Nunca
 * la contrasena ni datos de la cuenta, de salud o de entrenamiento: el texto es igual para cualquier persona.
 */
final class MensajeDeRecuperacion {

    static final String MARCADOR = "{token}";

    /** Paleta de Kora (Mobile: {@code Kora} / {@code AppColors}). */
    static final String BOSQUE = "#0F2E25";
    static final String LIMA = "#D9FF59";
    static final String MARFIL = "#F7F5ED";
    static final String TEXTO = "#1F2A26";
    /** El muted de Mobile (#5E7865) algo mas oscuro para WCAG AA sobre marfil y blanco. */
    static final String SECUNDARIO = "#4E6856";
    static final String BORDE = "#E4E1D6";

    /** Modo oscuro (Mobile: darkBackground, darkSurface, darkText, darkTextSecondary, darkBorder). */
    static final String OSCURO_FONDO = "#050708";
    static final String OSCURO_TARJETA = "#0D1112";
    static final String OSCURO_RECUADRO = "#171A1B";
    static final String OSCURO_TEXTO = "#F5F7F7";
    static final String OSCURO_SECUNDARIO = "#A7B0B0";
    static final String OSCURO_BORDE = "#2A3030";

    /** Nombre de la app, simbolo del logotipo (URL https publica) y direccion de ayuda del pie. */
    record Identidad(String app, Optional<String> logo, Optional<String> contacto) {}

    private MensajeDeRecuperacion() {
    }

    /** Vacia: el correo lleva solo el codigo. Si no, https (o http://localhost para pruebas) y con {token}. */
    static Optional<String> validarPlantilla(String plantilla) {
        if (plantilla == null || plantilla.isBlank()) return Optional.empty();
        String p = plantilla.trim();
        if (!p.contains(MARCADOR))
            throw new IllegalStateException("fitsense.password-reset.link-template debe contener " + MARCADOR);
        var uri = URI.create(p.replace(MARCADOR, "x"));
        boolean local = "http".equals(uri.getScheme()) && "localhost".equals(uri.getHost());
        if (!"https".equals(uri.getScheme()) && !local)
            throw new IllegalStateException("fitsense.password-reset.link-template debe usar https");
        return Optional.of(p);
    }

    /** Vacia: la cabecera lleva solo el nombre. Si no, una URL https publica (los clientes de correo no cargan otra). */
    static Optional<String> validarLogo(String url) {
        if (url == null || url.isBlank()) return Optional.empty();
        String u = url.trim();
        URI uri;
        try {
            uri = URI.create(u);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("fitsense.mail.logo-url (FITSENSE_MAIL_LOGO_URL) no es una URL valida");
        }
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null)
            throw new IllegalStateException("fitsense.mail.logo-url (FITSENSE_MAIL_LOGO_URL) debe ser una URL https"
                    + " publica; vacia para no mostrar imagen");
        return Optional.of(u);
    }

    /**
     * @param minutos vigencia configurada del codigo (no se fija aqui: es la del servicio)
     */
    static CorreoSaliente.Mensaje crear(String para, String token, Optional<String> enlace, long minutos,
                                        Identidad id) {
        String app = id.app();
        String asunto = "Recuperación de contraseña — %s".formatted(app);
        String[] condiciones = {
                "Válido durante %d minutos.".formatted(minutos),
                "Solo puede utilizarse una vez.",
                "Si solicitaste varios códigos, únicamente es válido el más reciente."};
        String accion = enlace.map(e -> "Abre este enlace desde el teléfono donde usas la aplicación para continuar:\n\n"
                        + e.replace(MARCADOR, token))
                .orElse("Introduce el siguiente código en la aplicación para continuar.\n\nTu código de recuperación es:\n\n"
                        + token);
        String texto = """
                %s

                Recupera tu contraseña

                Hola,

                Recibimos una solicitud para restablecer la contraseña de tu cuenta de %s.
                %s

                - %s
                - %s
                - %s

                Si no solicitaste este cambio, puedes ignorar este correo. Por seguridad, nunca compartas tu código.

                --
                Equipo %s
                %s""".formatted(app, app, accion, condiciones[0], condiciones[1], condiciones[2], app,
                id.contacto().orElse("")).stripTrailing() + "\n";
        return new CorreoSaliente.Mensaje("RECUPERACION_CONTRASENA", para, asunto, texto,
                html(asunto, token, enlace, condiciones, id));
    }

    /** Solo &lt; &gt; &amp; y comillas: las tildes van tal cual (el HTML es UTF-8). */
    private static String escapar(String s) {
        return HtmlUtils.htmlEscape(s, "UTF-8");
    }

    private static final String FUENTE = "font-family:Archivo,'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif;";
    private static final String MONO = "font-family:'SFMono-Regular',Consolas,'Liberation Mono',Menlo,'Courier New',"
            + "monospace;";

    private static String parrafo(String clase, String estilo, String contenido) {
        return "<tr><td class=\"" + clase + "\" style=\"" + FUENTE + estilo + "\">" + contenido + "</td></tr>\n";
    }

    private static final String ESTILO_CSS = """
            <style>
            :root{color-scheme:light dark;supported-color-schemes:light dark;}
            @media (max-width:480px){
            .k-pad{padding-left:20px!important;padding-right:20px!important;}
            .k-code{font-size:18px!important;line-height:28px!important;}
            .k-title{font-size:24px!important;line-height:32px!important;}
            }
            @media (prefers-color-scheme:dark){
            .k-bg{background-color:%1$s!important;}
            .k-card{background-color:%2$s!important;border-color:%6$s!important;}
            .k-word,.k-title,.k-firma{color:%4$s!important;}
            .k-text{color:%4$s!important;}
            .k-muted{color:%5$s!important;}
            .k-box{background-color:%3$s!important;border-color:%6$s!important;}
            .k-code{color:%7$s!important;}
            .k-line{border-color:%6$s!important;}
            .k-link{color:%7$s!important;}
            }
            [data-ogsc] .k-word,[data-ogsc] .k-title,[data-ogsc] .k-text,[data-ogsc] .k-firma{color:%4$s!important;}
            [data-ogsc] .k-muted{color:%5$s!important;}
            [data-ogsc] .k-code,[data-ogsc] .k-link{color:%7$s!important;}
            </style>
            """.formatted(OSCURO_FONDO, OSCURO_TARJETA, OSCURO_RECUADRO, OSCURO_TEXTO, OSCURO_SECUNDARIO, OSCURO_BORDE,
            LIMA);

    private static String html(String asunto, String token, Optional<String> enlace, String[] condiciones,
                               Identidad id) {
        String app = escapar(id.app());
        var h = new StringBuilder(9000);
        h.append("<!DOCTYPE html>\n<html lang=\"es\">\n<head>\n<meta charset=\"utf-8\">\n")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
                .append("<meta name=\"x-apple-disable-message-reformatting\">\n")
                .append("<meta name=\"color-scheme\" content=\"light dark\">\n")
                .append("<meta name=\"supported-color-schemes\" content=\"light dark\">\n")
                .append("<title>").append(escapar(asunto)).append("</title>\n").append(ESTILO_CSS).append("</head>\n");
        h.append("<body class=\"k-bg\" style=\"margin:0;padding:0;background-color:").append(MARFIL).append(";\">\n");
        // Vista previa en la bandeja de entrada (oculta en el cuerpo).
        h.append("<div style=\"display:none;max-height:0;overflow:hidden;opacity:0;\">Tu código para restablecer la"
                + " contraseña de ").append(app).append(".</div>\n");
        h.append("<table role=\"presentation\" class=\"k-bg\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\""
                + " border=\"0\" style=\"background-color:").append(MARFIL).append(";\">\n")
                .append("<tr><td align=\"center\" style=\"padding:32px 12px;\">\n")
                .append("<!--[if mso]><table role=\"presentation\" width=\"560\" cellspacing=\"0\" cellpadding=\"0\""
                        + " border=\"0\" align=\"center\"><tr><td><![endif]-->\n");
        h.append("<table role=\"presentation\" class=\"k-card\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\""
                + " border=\"0\" style=\"max-width:560px;background-color:#FFFFFF;border:1px solid ").append(BORDE)
                .append(";border-radius:16px;border-collapse:separate;\">\n");

        // Cabecera: simbolo oficial + nombre en texto, sobre fondo claro.
        h.append("<tr><td class=\"k-pad k-line\" style=\"padding:28px 32px 22px 32px;border-bottom:1px solid ")
                .append(BORDE).append(";\">")
                .append("<table role=\"presentation\" cellspacing=\"0\" cellpadding=\"0\" border=\"0\"><tr>");
        id.logo().ifPresent(url -> h.append("<td style=\"padding:0 12px 0 0;vertical-align:middle;\">")
                .append("<img src=\"").append(escapar(url)).append("\" width=\"40\" height=\"40\" alt=\"").append(app)
                .append("\" style=\"display:block;width:40px;height:40px;border:0;border-radius:10px;").append(FUENTE)
                .append("font-size:12px;line-height:40px;font-weight:700;text-align:center;color:").append(BOSQUE)
                .append(";background-color:").append(LIMA).append(";\"></td>"));
        h.append("<td class=\"k-word\" style=\"vertical-align:middle;").append(FUENTE)
                .append("font-size:30px;line-height:36px;font-weight:600;letter-spacing:-0.04em;color:").append(BOSQUE)
                .append(";\">").append(escapar(id.app().toLowerCase(java.util.Locale.ROOT))).append("</td>")
                .append("</tr></table></td></tr>\n");

        // Cuerpo.
        h.append("<tr><td class=\"k-pad\" style=\"padding:32px 32px 8px 32px;\">\n")
                .append("<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" border=\"0\">\n");
        h.append(parrafo("k-title", "padding:0 0 20px 0;font-size:26px;line-height:34px;font-weight:700;"
                + "letter-spacing:-0.01em;color:" + BOSQUE + ";", "Recupera tu contraseña"));
        String cuerpo = "padding:0 0 14px 0;font-size:16px;line-height:25px;color:" + TEXTO + ";";
        h.append(parrafo("k-text", cuerpo, "Hola,"));
        h.append(parrafo("k-text", cuerpo,
                "Recibimos una solicitud para restablecer la contraseña de tu cuenta de " + app + "."));
        enlace.ifPresentOrElse(e -> {
            String url = escapar(e.replace(MARCADOR, token));
            h.append(parrafo("k-text", cuerpo,
                    "Abre este enlace desde el teléfono donde usas la aplicación para continuar."));
            h.append("<tr><td style=\"padding:6px 0 24px 0;\"><table role=\"presentation\" cellspacing=\"0\""
                    + " cellpadding=\"0\" border=\"0\"><tr><td style=\"background-color:").append(BOSQUE)
                    .append(";border-radius:10px;\"><a href=\"").append(url).append("\" style=\"").append(FUENTE)
                    .append("display:inline-block;padding:14px 24px;font-size:16px;font-weight:600;color:#FFFFFF;"
                            + "text-decoration:none;\">Restablecer contraseña</a></td></tr></table></td></tr>\n");
        }, () -> {
            h.append(parrafo("k-text", "padding:0 0 22px 0;font-size:16px;line-height:25px;color:" + TEXTO + ";",
                    "Introduce el siguiente código en la aplicación para continuar."));
            h.append(parrafo("k-muted", "padding:0 0 8px 0;font-size:12px;line-height:16px;font-weight:600;"
                    + "letter-spacing:0.08em;text-transform:uppercase;color:" + SECUNDARIO + ";",
                    "Código de recuperación"));
            h.append("<tr><td style=\"padding:0 0 18px 0;\">")
                    .append("<table role=\"presentation\" class=\"k-box\" width=\"100%\" cellspacing=\"0\""
                            + " cellpadding=\"0\" border=\"0\" style=\"background-color:").append(MARFIL)
                    .append(";border:1px solid ").append(BORDE).append(";border-radius:12px;\"><tr>")
                    .append("<td align=\"center\" class=\"k-code\" style=\"padding:18px 16px;").append(MONO)
                    .append("font-size:20px;line-height:30px;font-weight:600;letter-spacing:0.04em;color:").append(BOSQUE)
                    .append(";word-break:break-all;overflow-wrap:anywhere;-webkit-user-select:all;user-select:all;\">")
                    .append(escapar(token))
                    .append("</td></tr></table></td></tr>\n");
        });
        // Condiciones: tres lineas cortas con un acento lima discreto.
        h.append("<tr><td style=\"padding:0 0 8px 0;\"><table role=\"presentation\" width=\"100%\" cellspacing=\"0\""
                + " cellpadding=\"0\" border=\"0\">\n");
        for (String c : condiciones)
            h.append("<tr><td width=\"18\" style=\"padding:0 0 8px 0;vertical-align:top;\"><div style=\"width:8px;"
                    + "height:8px;margin-top:7px;border-radius:4px;background-color:").append(LIMA)
                    .append(";border:1px solid ").append(BOSQUE).append(";font-size:0;line-height:0;\">&nbsp;</div></td>")
                    .append("<td class=\"k-text\" style=\"").append(FUENTE)
                    .append("padding:0 0 8px 0;font-size:15px;line-height:22px;color:").append(TEXTO).append(";\">")
                    .append(escapar(c)).append("</td></tr>\n");
        h.append("</table></td></tr>\n</table>\n</td></tr>\n");

        // Pie: aviso, firma y contacto.
        h.append("<tr><td class=\"k-pad k-line\" style=\"padding:22px 32px 28px 32px;border-top:1px solid ")
                .append(BORDE).append(";\">\n<table role=\"presentation\" width=\"100%\" cellspacing=\"0\""
                        + " cellpadding=\"0\" border=\"0\">\n");
        h.append(parrafo("k-muted", "padding:0 0 16px 0;font-size:14px;line-height:21px;color:" + SECUNDARIO + ";",
                "Si no solicitaste este cambio, puedes ignorar este correo. Por seguridad, nunca compartas tu código."));
        h.append(parrafo("k-firma", "padding:0;font-size:14px;line-height:20px;font-weight:600;color:" + BOSQUE + ";",
                "Equipo " + app));
        id.contacto().ifPresent(c -> h.append(parrafo("", "padding:2px 0 0 0;font-size:14px;line-height:20px;",
                "<a class=\"k-link\" href=\"mailto:" + escapar(c) + "\" style=\"color:" + SECUNDARIO
                        + ";text-decoration:underline;\">" + escapar(c) + "</a>")));
        h.append("</table>\n</td></tr>\n</table>\n<!--[if mso]></td></tr></table><![endif]-->\n</td></tr>\n</table>\n")
                .append("</body>\n</html>\n");
        return h.toString();
    }
}
