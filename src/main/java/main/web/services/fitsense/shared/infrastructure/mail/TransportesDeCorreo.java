package main.web.services.fitsense.shared.infrastructure.mail;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.internet.InternetAddress;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Implementaciones de {@link CorreoSaliente}. Se eligen y validan en {@link CorreoConfiguracion}. */
public final class TransportesDeCorreo {

    private TransportesDeCorreo() {
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Identificador del proveedor que se puede registrar: corto y sin caracteres que alteren el log. */
    private static final Pattern ID_SEGURO = Pattern.compile("[A-Za-z0-9._@<>:-]{1,128}");

    /**
     * Remitente: direccion, nombre visible y, opcionalmente, la direccion a la que van las respuestas (Reply-To).
     */
    public record Remitente(String direccion, String nombre, String responderA) {
        public Remitente(String direccion, String nombre) {
            this(direccion, nombre, null);
        }

        String formateado() {
            return nombre == null || nombre.isBlank() ? direccion : "%s <%s>".formatted(nombre, direccion);
        }

        boolean conRespuesta() {
            return responderA != null && !responderA.isBlank();
        }
    }

    /** Sin proveedor: no se envia nada. */
    public static CorreoSaliente ninguno() {
        return new CorreoSaliente() {
            @Override
            public String enviar(Mensaje mensaje) {
                throw new CorreoNoEnviadoException("sin proveedor de correo (fitsense.mail.transport=none)", false);
            }

            @Override
            public String transporte() {
                return "none";
            }

            @Override
            public boolean entregaReal() {
                return false;
            }
        };
    }

    /** SMTP con el JavaMailSender de Spring (spring.mail.*). En Railway Hobby el SMTP saliente esta bloqueado. */
    public static CorreoSaliente smtp(JavaMailSender sender, Remitente remitente) {
        return new CorreoSaliente() {
            @Override
            public String enviar(Mensaje m) {
                try {
                    if (m.html() == null) {
                        var correo = new SimpleMailMessage();
                        correo.setFrom(remitente.formateado());
                        correo.setTo(m.para());
                        if (remitente.conRespuesta()) correo.setReplyTo(remitente.responderA());
                        correo.setSubject(m.asunto());
                        correo.setText(m.texto());
                        sender.send(correo);
                    } else {
                        var correo = sender.createMimeMessage();
                        var h = new MimeMessageHelper(correo, true, StandardCharsets.UTF_8.name());
                        h.setFrom(remitente.direccion(), remitente.nombre());
                        h.setTo(m.para());
                        if (remitente.conRespuesta()) h.setReplyTo(remitente.responderA());
                        h.setSubject(m.asunto());
                        h.setText(m.texto(), m.html());
                        sender.send(correo);
                    }
                } catch (RuntimeException | jakarta.mail.MessagingException | java.io.UnsupportedEncodingException e) {
                    throw new CorreoNoEnviadoException("SMTP: " + e.getClass().getSimpleName());
                }
                return null;
            }

            @Override
            public String transporte() {
                return "smtp";
            }

            @Override
            public boolean entregaReal() {
                return true;
            }
        };
    }

    /**
     * API HTTPS de Resend: POST {base}/emails con Authorization: Bearer. Lleva texto plano y, si hay, HTML y Reply-To.
     * La cabecera Idempotency-Key es la del mensaje: si un intento llega a Resend pero la respuesta se pierde (timeout),
     * el reintento no produce un segundo correo.
     */
    public static CorreoSaliente resend(HttpClient http, URI base, String apiKey, Remitente remitente,
                                        Duration timeout) {
        return new ApiHttps("resend", http) {
            @Override
            HttpRequest peticion(Mensaje m) {
                var cuerpo = new LinkedHashMap<String, Object>();
                cuerpo.put("from", remitente.formateado());
                cuerpo.put("to", List.of(m.para()));
                if (remitente.conRespuesta()) cuerpo.put("reply_to", remitente.responderA());
                cuerpo.put("subject", m.asunto());
                cuerpo.put("text", m.texto());
                if (m.html() != null) cuerpo.put("html", m.html());
                var b = HttpRequest.newBuilder(base.resolve("/emails")).timeout(timeout)
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json");
                if (m.idempotencia() != null) b.header("Idempotency-Key", m.idempotencia());
                return b.POST(HttpRequest.BodyPublishers.ofString(json(cuerpo))).build();
            }
        };
    }

    /** API HTTPS de Brevo: POST {base}/v3/smtp/email con la cabecera api-key. */
    public static CorreoSaliente brevo(HttpClient http, URI base, String apiKey, Remitente remitente,
                                       Duration timeout) {
        return new ApiHttps("brevo", http) {
            @Override
            HttpRequest peticion(Mensaje m) {
                var sender = remitente.nombre() == null || remitente.nombre().isBlank()
                        ? Map.of("email", remitente.direccion())
                        : Map.of("email", remitente.direccion(), "name", remitente.nombre());
                var cuerpo = new LinkedHashMap<String, Object>();
                cuerpo.put("sender", sender);
                cuerpo.put("to", List.of(Map.of("email", m.para())));
                if (remitente.conRespuesta()) cuerpo.put("replyTo", Map.of("email", remitente.responderA()));
                cuerpo.put("subject", m.asunto());
                cuerpo.put("textContent", m.texto());
                if (m.html() != null) cuerpo.put("htmlContent", m.html());
                return HttpRequest.newBuilder(base.resolve("/v3/smtp/email")).timeout(timeout)
                        .header("api-key", apiKey)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json(cuerpo)))
                        .build();
            }
        };
    }

    private abstract static class ApiHttps implements CorreoSaliente {
        private final String nombre;
        private final HttpClient http;

        ApiHttps(String nombre, HttpClient http) {
            this.nombre = nombre;
            this.http = http;
        }

        abstract HttpRequest peticion(Mensaje m);

        @Override
        public String enviar(Mensaje m) {
            HttpResponse<String> r;
            try {
                r = http.send(peticion(m), HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                // Timeout, conexion rechazada o cortada: puede que el proveedor no lo recibiera. Se puede reintentar
                // (con la misma clave de idempotencia).
                throw new CorreoNoEnviadoException(nombre + ": " + e.getClass().getSimpleName(), true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CorreoNoEnviadoException(nombre + ": interrumpido", false);
            }
            int estado = r.statusCode();
            // El cuerpo de error del proveedor puede repetir el destinatario: no se propaga, solo el codigo.
            if (estado / 100 != 2)
                throw new CorreoNoEnviadoException(nombre + ": HTTP " + estado, estado == 429 || estado >= 500);
            return identificador(r.body());
        }

        @Override
        public String transporte() {
            return nombre;
        }

        @Override
        public boolean entregaReal() {
            return true;
        }
    }

    /** {@code id} (Resend) o {@code messageId} (Brevo) de la respuesta, solo si es seguro registrarlo. */
    static String identificador(String cuerpo) {
        try {
            var j = JSON.readTree(cuerpo == null ? "" : cuerpo);
            var id = j == null ? null : j.hasNonNull("id") ? j.get("id") : j.get("messageId");
            if (id == null || !id.isTextual()) return null;
            return ID_SEGURO.matcher(id.asText()).matches() ? id.asText() : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Valida una direccion de correo (remitente o Reply-To de la configuracion). */
    static boolean direccionValida(String d) {
        if (d == null || d.isBlank()) return false;
        try {
            new InternetAddress(d, true).validate();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
