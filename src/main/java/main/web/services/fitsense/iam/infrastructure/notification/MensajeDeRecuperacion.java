package main.web.services.fitsense.iam.infrastructure.notification;

import main.web.services.fitsense.shared.infrastructure.mail.CorreoSaliente;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.util.Optional;

/**
 * Correo de recuperacion de Kora: texto plano y HTML transaccional con la identidad de la app (verde bosque, lima y
 * marfil de Mobile), sin imagenes, sin CSS externo y sin JavaScript. Tablas y estilos en linea para Gmail y Outlook;
 * cabe en 320 px aunque el codigo sea largo. Lleva el codigo (o el enlace, si se configura), la vigencia REAL
 * ({@code fitsense.password-reset.ttl-minutes}, la misma que usa el servicio) y que solo vale el mas reciente. Nunca
 * la contrasena ni datos de la cuenta, de salud o de entrenamiento: el texto es el mismo para cualquier persona.
 */
final class MensajeDeRecuperacion {

    static final String MARCADOR = "{token}";

    /** Colores de Kora (Mobile, {@code Kora} / {@code AppColors}). */
    static final String BOSQUE = "#0F2E25";
    static final String LIMA = "#D9FF59";
    static final String MARFIL = "#F7F5ED";
    static final String SUAVE = "#F0F6D4";
    static final String TEXTO = "#1F2A26";
    /** El muted de Mobile (#5E7865) algo mas oscuro: 4.33:1 sobre SUAVE no llegaba a WCAG AA; asi, 5.48:1. */
    static final String SECUNDARIO = "#4E6856";
    static final String BORDE = "#E4E1D6";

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

    /**
     * @param minutos  vigencia configurada del codigo (no se fija aqui: es la del servicio)
     * @param contacto direccion de ayuda para el pie (el Reply-To configurado); vacia, el pie no la muestra
     */
    static CorreoSaliente.Mensaje crear(String para, String token, Optional<String> enlace, String app, long minutos,
                                        Optional<String> contacto) {
        String asunto = "Recuperación de contraseña — %s".formatted(app);
        String vigencia1 = "Este código es válido durante %d minutos y solo puede utilizarse una vez.".formatted(minutos);
        String vigencia2 = "Si solicitaste varios códigos, únicamente será válido el más reciente.";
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

                %s
                %s

                Si no solicitaste este cambio, puedes ignorar este correo.
                Por seguridad, nunca compartas tu código de recuperación.

                --
                Equipo %s
                %s""".formatted(app, app, accion, vigencia1, vigencia2, app, contacto.orElse("")).stripTrailing() + "\n";
        return new CorreoSaliente.Mensaje("RECUPERACION_CONTRASENA", para, asunto, texto,
                html(asunto, app, token, enlace, vigencia1, vigencia2, contacto));
    }

    /** Solo &lt; &gt; &amp; y comillas: las tildes van tal cual (el HTML es UTF-8). */
    private static String escapar(String s) {
        return HtmlUtils.htmlEscape(s, "UTF-8");
    }

    private static final String FUENTE = "font-family:'Segoe UI',Roboto,Helvetica,Arial,sans-serif;";

    private static String parrafo(String contenido, String estilo) {
        return "<tr><td style=\"" + FUENTE + "padding:0 0 16px 0;font-size:16px;line-height:24px;color:" + TEXTO
                + ";" + estilo + "\">" + contenido + "</td></tr>\n";
    }

    private static String html(String asunto, String app, String token, Optional<String> enlace, String vigencia1,
                               String vigencia2, Optional<String> contacto) {
        String a = escapar(app);
        String bloque = enlace.map(e -> {
            String url = escapar(e.replace(MARCADOR, token));
            return parrafo("Abre este enlace desde el teléfono donde usas la aplicación para continuar.", "")
                    + "<tr><td style=\"padding:4px 0 24px 0;\"><table role=\"presentation\" cellspacing=\"0\""
                    + " cellpadding=\"0\" border=\"0\"><tr><td style=\"background-color:" + BOSQUE + ";border-radius:8px;\">"
                    + "<a href=\"" + url + "\" style=\"" + FUENTE + "display:inline-block;padding:14px 24px;"
                    + "font-size:16px;font-weight:600;color:#FFFFFF;text-decoration:none;\">Restablecer contraseña</a>"
                    + "</td></tr></table></td></tr>\n";
        }).orElse(parrafo("Introduce el siguiente código en la aplicación para continuar.", "")
                + "<tr><td style=\"padding:4px 0 24px 0;\">"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" border=\"0\""
                + " style=\"background-color:" + SUAVE + ";border:1px solid #D7E3A6;border-left:4px solid " + BOSQUE
                + ";border-radius:8px;\"><tr><td style=\"padding:16px 18px;\">"
                + "<div style=\"" + FUENTE + "font-size:12px;line-height:16px;font-weight:600;letter-spacing:0.08em;"
                + "text-transform:uppercase;color:" + SECUNDARIO + ";padding:0 0 8px 0;\">Tu código de recuperación</div>"
                + "<div style=\"font-family:'SFMono-Regular',Consolas,'Liberation Mono',Menlo,'Courier New',monospace;"
                + "font-size:20px;line-height:30px;font-weight:600;letter-spacing:0.04em;color:" + BOSQUE + ";"
                + "word-break:break-all;overflow-wrap:anywhere;\">" + escapar(token) + "</div>"
                + "</td></tr></table></td></tr>\n");
        String pie = "<div style=\"" + FUENTE + "font-size:14px;line-height:20px;font-weight:600;color:" + BOSQUE
                + ";\">Equipo " + a + "</div>"
                + contacto.map(c -> "<div style=\"" + FUENTE + "font-size:14px;line-height:20px;padding:2px 0 0 0;\">"
                + "<a href=\"mailto:" + escapar(c) + "\" style=\"color:" + SECUNDARIO + ";text-decoration:underline;\">"
                + escapar(c) + "</a></div>").orElse("");
        return """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="x-apple-disable-message-reformatting">
                <meta name="color-scheme" content="light">
                <meta name="supported-color-schemes" content="light">
                <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background-color:%s;">
                <div style="display:none;max-height:0;overflow:hidden;opacity:0;color:%s;">\
                Tu código para restablecer la contraseña de %s.</div>
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" \
                style="background-color:%s;">
                <tr><td align="center" style="padding:32px 12px;">
                <!--[if mso]><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" \
                align="center"><tr><td><![endif]-->
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" \
                style="max-width:560px;background-color:#FFFFFF;border:1px solid %s;border-radius:12px;\
                border-collapse:separate;">
                <tr><td style="background-color:%s;border-radius:12px 12px 0 0;padding:22px 28px;">\
                <span style="%sfont-size:22px;line-height:28px;font-weight:700;letter-spacing:0.02em;color:#FFFFFF;">\
                %s</span></td></tr>
                <tr><td style="height:4px;line-height:4px;font-size:0;background-color:%s;">&nbsp;</td></tr>
                <tr><td style="padding:32px 28px 8px 28px;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0">
                <tr><td style="%spadding:0 0 20px 0;font-size:24px;line-height:32px;font-weight:700;color:%s;">\
                Recupera tu contraseña</td></tr>
                %s%s%s%s%s<tr><td style="padding:8px 0 20px 0;"><div style="height:1px;line-height:1px;font-size:0;\
                background-color:%s;">&nbsp;</div></td></tr>
                %s%s</table>
                </td></tr>
                <tr><td style="padding:20px 28px 24px 28px;border-top:1px solid %s;">%s</td></tr>
                </table>
                <!--[if mso]></td></tr></table><![endif]-->
                </td></tr>
                </table>
                </body>
                </html>
                """.formatted(escapar(asunto), MARFIL, MARFIL, a, MARFIL, BORDE, BOSQUE, FUENTE, a, LIMA,
                FUENTE, BOSQUE,
                parrafo("Hola,", ""),
                parrafo("Recibimos una solicitud para restablecer la contraseña de tu cuenta de " + a + ".", ""),
                bloque,
                parrafo(escapar(vigencia1), "padding-bottom:8px;"),
                parrafo(escapar(vigencia2), ""),
                BORDE,
                parrafo("Si no solicitaste este cambio, puedes ignorar este correo.",
                        "padding-bottom:8px;font-size:14px;line-height:22px;color:" + SECUNDARIO + ";"),
                parrafo("Por seguridad, nunca compartas tu código de recuperación.",
                        "font-size:14px;line-height:22px;color:" + SECUNDARIO + ";"),
                BORDE, pie);
    }
}
