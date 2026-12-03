package main.web.services.fitsense.shared.infrastructure.mail;

import java.util.UUID;

/**
 * Envio de correo transaccional, independiente del proveedor ({@code fitsense.mail.transport}). Lo usan la
 * recuperacion de contrasena y la solicitud web de eliminacion de cuenta: un unico servicio de correo.
 * <p>
 * Las implementaciones nunca registran el destinatario ni el cuerpo (puede llevar un codigo de un solo uso).
 */
public interface CorreoSaliente {

    /**
     * Envia el mensaje en el hilo que llama. Lanza {@link CorreoNoEnviadoException} si el proveedor lo rechaza.
     *
     * @return el identificador que devuelve el proveedor (Resend: {@code id}) o {@code null}. Que el proveedor ACEPTE
     * el mensaje no significa que haya llegado al buzon: la entrega solo se ve en el panel del proveedor.
     */
    String enviar(Mensaje mensaje);

    /** Nombre del transporte para logs y diagnostico: none, smtp, resend, brevo. */
    String transporte();

    /** Falso para {@code none}: el flujo que depende del correo no es operativo. */
    boolean entregaReal();

    /**
     * @param tipo         etiqueta sin datos personales para los logs (p. ej. RECUPERACION_CONTRASENA)
     * @param html         version HTML opcional (el texto plano va siempre)
     * @param idempotencia clave unica de ESTE mensaje: los reintentos del mismo mensaje la repiten (el proveedor no lo
     *                     envia dos veces) y dos mensajes distintos, p. ej. dos codigos, nunca la comparten
     */
    record Mensaje(String tipo, String para, String asunto, String texto, String html, String idempotencia) {

        public Mensaje(String tipo, String para, String asunto, String texto) {
            this(tipo, para, asunto, texto, null);
        }

        public Mensaje(String tipo, String para, String asunto, String texto, String html) {
            this(tipo, para, asunto, texto, html, tipo + "/" + UUID.randomUUID());
        }

        @Override
        public String toString() {
            return "Mensaje[tipo=" + tipo + ", para=***, asunto=" + asunto + ", texto=***, html="
                    + (html == null ? "no" : "***") + "]";
        }
    }

    class CorreoNoEnviadoException extends RuntimeException {
        private final boolean reintentable;

        /** Fallo sin clasificar (p. ej. SMTP): admite un reintento, como hasta ahora. */
        public CorreoNoEnviadoException(String causa) {
            this(causa, true);
        }

        /**
         * @param reintentable {@code true} solo si otro intento puede salir bien: limite (429), error del proveedor
         *                     (5xx), timeout o corte de conexion. Una clave incorrecta (401), un dominio o remitente no
         *                     autorizado (403) o un mensaje invalido (4xx) no se reintentan.
         */
        public CorreoNoEnviadoException(String causa, boolean reintentable) {
            super(causa);
            this.reintentable = reintentable;
        }

        public boolean reintentable() {
            return reintentable;
        }
    }
}
