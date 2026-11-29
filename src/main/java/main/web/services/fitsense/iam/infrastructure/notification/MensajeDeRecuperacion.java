package main.web.services.fitsense.iam.infrastructure.notification;

import main.web.services.fitsense.shared.infrastructure.mail.CorreoSaliente;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.util.Optional;

/**
 * Correo de recuperacion: texto plano y HTML sencillo (fondo blanco, texto oscuro, sin imagenes, sin enlaces externos
 * salvo el de recuperacion si se configura). Lleva el codigo (o el enlace), cuanto dura y que solo sirve una vez y solo
 * el mas reciente. Nunca lleva la contrasena ni datos de la cuenta, de salud o de entrenamiento: el mismo texto vale
 * para cualquier persona, asi que no revela nada de la cuenta.
 */
final class MensajeDeRecuperacion {

    static final String MARCADOR = "{token}";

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

    static CorreoSaliente.Mensaje crear(String para, String token, Optional<String> enlace, String app, long minutos) {
        String asunto = "Recuperación de contraseña — %s".formatted(app);
        String vigencia = ("Este código estará disponible durante %d minutos y solo podrá utilizarse una vez. Si"
                + " solicitaste más de un código, solo es válido el más reciente.").formatted(minutos);
        String texto = """
                Hola,

                Recibimos una solicitud para restablecer la contraseña de tu cuenta de %s.

                %s

                %s

                Si no solicitaste este cambio, puedes ignorar este correo.

                Por seguridad, no compartas el código con nadie.

                Equipo %s
                """.formatted(app, enlace.map(e -> "Para elegir una contraseña nueva, abre este enlace desde el"
                        + " teléfono donde usas la app:\n\n" + e.replace(MARCADOR, token))
                .orElse("Tu código de recuperación es:\n\n" + token), vigencia, app);
        return new CorreoSaliente.Mensaje("RECUPERACION_CONTRASENA", para, asunto, texto,
                html(asunto, app, token, enlace, vigencia));
    }

    /** Solo &lt; &gt; &amp; y comillas: las tildes van tal cual (el HTML es UTF-8). */
    private static String escapar(String s) {
        return HtmlUtils.htmlEscape(s, "UTF-8");
    }

    private static final String PARRAFO = "<tr><td style=\"padding:0 0 16px 0;\">%s</td></tr>";

    /** Tablas y estilos en linea: lo que Gmail y Outlook muestran igual. El codigo, solo en su recuadro. */
    private static String html(String asunto, String app, String token, Optional<String> enlace, String vigencia) {
        String a = escapar(app);
        String accion = enlace.map(e -> {
            String url = escapar(e.replace(MARCADOR, token));
            return PARRAFO.formatted("Para elegir una contraseña nueva, abre este enlace desde el teléfono donde"
                    + " usas la app:") + PARRAFO.formatted("<a href=\"" + url + "\" style=\"color:#1d4ed8;"
                    + "word-break:break-all;\">" + url + "</a>");
        }).orElse("<tr><td style=\"padding:0 0 8px 0;font-weight:bold;\">Tu código de recuperación es:</td></tr>"
                + "<tr><td style=\"padding:0 0 16px 0;\"><table role=\"presentation\" width=\"100%\" cellspacing=\"0\""
                + " cellpadding=\"0\" border=\"0\"><tr><td style=\"padding:14px 16px;border:1px solid #cbd5e1;"
                + "border-radius:6px;background-color:#ffffff;font-family:'Courier New',Courier,monospace;"
                + "font-size:18px;line-height:26px;color:#0f172a;word-break:break-all;\">"
                + escapar(token) + "</td></tr></table></td></tr>");
        return """
                <!DOCTYPE html>
                <html lang="es">
                <head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">\
                <title>%s</title></head>
                <body style="margin:0;padding:0;background-color:#ffffff;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" \
                style="background-color:#ffffff;">
                <tr><td align="center" style="padding:24px 16px;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" \
                style="max-width:560px;font-family:Arial,Helvetica,sans-serif;font-size:16px;line-height:24px;\
                color:#1f2937;">
                <tr><td style="padding:0 0 20px 0;font-size:20px;font-weight:bold;color:#0f172a;">%s</td></tr>
                %s
                %s
                %s
                %s
                %s
                %s
                <tr><td style="padding:8px 0 0 0;">Equipo %s</td></tr>
                </table>
                </td></tr>
                </table>
                </body>
                </html>
                """.formatted(escapar(asunto), a, PARRAFO.formatted("Hola,"),
                PARRAFO.formatted("Recibimos una solicitud para restablecer la contraseña de tu cuenta de " + a + "."),
                accion, PARRAFO.formatted(escapar(vigencia)),
                PARRAFO.formatted("Si no solicitaste este cambio, puedes ignorar este correo."),
                PARRAFO.formatted("Por seguridad, no compartas el código con nadie."), a);
    }
}
