package main.web.services.fitsense.iam.application.internal.registration;

import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService;
import main.web.services.fitsense.iam.domain.exceptions.RegistroNoDisponibleException;
import main.web.services.fitsense.shared.infrastructure.config.EntornoDeDespliegue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

/**
 * Interruptor del registro de cuentas nuevas ({@code fitsense.registration.enabled}, variable
 * {@code FITSENSE_REGISTRATION_ENABLED}). Kora se distribuye en privado (Firebase App Distribution), pero eso NO
 * restringe la API: mientras el registro este abierto, cualquiera que conozca la URL puede crear una cuenta. Por eso:
 * <ul>
 *   <li>sin valor, CERRADO en PRODUCTION y abierto en STAGING y DEVELOPMENT ({@link EntornoDeDespliegue}, no el
 *       perfil); {@code true}/{@code false} explicitos mandan; otro valor impide arrancar;</li>
 *   <li>en STAGING y PRODUCTION, abierto exige ademas condiciones, privacidad y consentimiento informado vigentes,
 *       porque aceptarlos es obligatorio ({@link ConsentimientoService#exigirEnRegistro()}); sin ellos sigue cerrado
 *       ({@code SIN_DOCUMENTOS_VIGENTES}) y se reabre solo cuando entran en vigor;</li>
 *   <li>cerrado no afecta al inicio de sesion, a la recuperacion de contrasena ni a nada de las cuentas existentes.</li>
 * </ul>
 * No hay aprobaciones individuales, invitaciones ni verificacion de correo: es una decision del responsable del
 * estudio (tesis academica con distribucion privada).
 */
@Component
public class ControlDeRegistro {

    public static final String PROPIEDAD = "fitsense.registration.enabled";

    private static final Logger log = LoggerFactory.getLogger(ControlDeRegistro.class);

    private final boolean habilitado;
    private final EntornoDeDespliegue.Tipo entorno;
    private final ConsentimientoService consentimientos;

    public ControlDeRegistro(@Value("${" + PROPIEDAD + ":}") String valor, EntornoDeDespliegue entorno,
                             ConsentimientoService consentimientos) {
        this.entorno = entorno.tipo();
        this.consentimientos = consentimientos;
        this.habilitado = resolver(valor, this.entorno);
        var motivo = motivoDeCierre();
        log.info("REGISTRO abierto={} interruptor={} entorno={} aceptacion_obligatoria={}{}", motivo.isEmpty(),
                habilitado, this.entorno, consentimientos.exigirEnRegistro(),
                motivo.map(m -> " motivo=" + m).orElse(""));
    }

    static boolean resolver(String valor, EntornoDeDespliegue.Tipo entorno) {
        if (valor == null || valor.isBlank()) return entorno != EntornoDeDespliegue.Tipo.PRODUCTION;
        return switch (valor.trim().toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalStateException(PROPIEDAD + "=" + valor.trim() + " no es valido: usa true o"
                    + " false (sin valor: cerrado en PRODUCTION, abierto en STAGING y DEVELOPMENT).");
        };
    }

    /** Vacio si el registro esta abierto ahora; si no, el motivo estable. */
    public Optional<String> motivoDeCierre() {
        if (!habilitado) return Optional.of(RegistroNoDisponibleException.REGISTRO_DESHABILITADO);
        if (entorno != EntornoDeDespliegue.Tipo.DEVELOPMENT && !documentosVigentes())
            return Optional.of(RegistroNoDisponibleException.SIN_DOCUMENTOS_VIGENTES);
        return Optional.empty();
    }

    public boolean abierto() {
        return motivoDeCierre().isEmpty();
    }

    /** Antes de validar nada del registro: con el registro cerrado no se crea ninguna cuenta. */
    public void comprobarAbierto() {
        var motivo = motivoDeCierre();
        if (motivo.isPresent()) throw new RegistroNoDisponibleException(motivo.get());
    }

    private boolean documentosVigentes() {
        return consentimientos.versionVigente(ConsentimientoService.Tipo.TERMS_OF_SERVICE).isPresent()
                && consentimientos.versionVigente(ConsentimientoService.Tipo.PRIVACY_POLICY).isPresent()
                && consentimientos.documentoAprobado(ConsentimientoService.Tipo.STUDY_PARTICIPATION);
    }
}
