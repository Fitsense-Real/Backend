package main.web.services.fitsense.iam.domain.exceptions;

import main.web.services.fitsense.shared.domain.exceptions.DomainRuleViolationException;

/**
 * El registro de cuentas nuevas esta cerrado (interruptor del backend o, en STAGING/PRODUCTION, sin los documentos
 * legales vigentes que hay que aceptar). 422 con {@code details=[REGISTRO_NO_DISPONIBLE, motivo]}: el codigo va
 * primero, como en el resto del contrato. El inicio de sesion de las cuentas existentes no cambia.
 */
public class RegistroNoDisponibleException extends DomainRuleViolationException {

    public static final String CODIGO = "REGISTRO_NO_DISPONIBLE";
    /** El interruptor {@code fitsense.registration.enabled} esta apagado (por omision en PRODUCTION). */
    public static final String REGISTRO_DESHABILITADO = "REGISTRO_DESHABILITADO";
    /** STAGING/PRODUCTION sin condiciones, privacidad y consentimiento informado vigentes: no hay nada que aceptar. */
    public static final String SIN_DOCUMENTOS_VIGENTES = "SIN_DOCUMENTOS_VIGENTES";

    private final String motivo;

    public RegistroNoDisponibleException(String motivo) {
        super("El registro de cuentas nuevas no esta disponible en este momento. Si ya tienes una cuenta, inicia"
                + " sesion.");
        this.motivo = motivo;
    }

    public String motivo() {
        return motivo;
    }
}
