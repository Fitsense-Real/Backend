package main.web.services.fitsense.iam.application.internal.consent;

import main.web.services.fitsense.shared.infrastructure.config.EntornoDeDespliegue;
import main.web.services.fitsense.iam.domain.exceptions.ConsentimientoRechazadoException;
import main.web.services.fitsense.iam.domain.model.commands.WithdrawFromStudyCommand;
import main.web.services.fitsense.iam.domain.services.UserCommandService;
import main.web.services.fitsense.shared.domain.exceptions.DomainRuleViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Consentimientos versionados (V63, CONSENTIMIENTO_Y_EDAD.md). Distingue el consentimiento de investigacion de la
 * aceptacion de condiciones y privacidad, guarda version, momento, accion afirmativa y origen, y registra la retirada.
 * <p>
 * <b>Nada de esto afirma que exista un documento aprobado.</b> La version vigente de cada tipo sale del registro de
 * documentos ({@link DocumentosLegales}, B2.2): solo un documento {@code PUBLISHED}, con referencia de aprobacion,
 * cuenta como aprobado. Si un tipo no tiene ningun documento declarado, se usan las propiedades anteriores
 * ({@code fitsense.consent.terms-version}, {@code fitsense.consent.privacy-version}, vacias por omision; y
 * {@code fitsense.study.consent-version}, que vale {@code MVP-1.0} y <b>no</b> es un documento aprobado).
 * <p>
 * Evidencia del consentimiento informado (B2.1, {@code affirmative_action}):
 * <ul>
 *   <li>{@code CASILLA_REGISTRO}: la app envio la version mostrada y coincide con el documento aprobado vigente;</li>
 *   <li>{@code CASILLA_SIN_VERSION_CONFIRMADA}: hay documento aprobado, pero la app no envio que version mostro
 *       (solo posible con la exigencia apagada: app anterior);</li>
 *   <li>{@code CASILLA_SIN_DOCUMENTO_APROBADO}: no hay documento aprobado; la fila se conserva por compatibilidad,
 *       pero <b>no es prueba valida</b> de un consentimiento informado.</li>
 * </ul>
 * {@code fitsense.consent.enforce-on-signup} (apagado) exige en el registro condiciones y privacidad vigentes y, si la
 * persona acepta participar, la version vigente del consentimiento informado. Encenderlo exige los tres documentos.
 * {@code fitsense.consent.privacy-record} decide como se registra la privacidad: {@code ACEPTACION} (por omision) o
 * {@code CONSTANCIA} (constancia de que se informo, segun el fundamento juridico que se apruebe; ver
 * 03_CONSENTIMIENTOS_Y_CONTRATOS.md). Ninguna de las dos sustituye a otro consentimiento que la ley pudiera exigir.
 * <p>
 * <b>Opcion A (decision de producto, C1):</b> Kora solo es para participantes del estudio. Con el registro
 * definitivo ({@code enforce-on-signup=true} y {@code plans-require-participation=true}):
 * <ul>
 *   <li>sin aceptar participar no se crea la cuenta ({@code PARTICIPACION_REQUERIDA});</li>
 *   <li>solo un consentimiento {@code CASILLA_REGISTRO} (version aprobada que la app confirmo haber mostrado) cuenta
 *       como consentimiento informado valido para recibir planes ({@link #consentimientoValido}). Una casilla sin
 *       documento aprobado ({@code MVP-1.0}) no lo es.</li>
 * </ul>
 * Los rechazos llevan un codigo estable ({@link ConsentimientoRechazadoException}). Encender el registro definitivo
 * exige documentos aprobados y una compilacion de Mobile que envie las tres versiones: no se hace en esta orden.
 */
@Service
public class ConsentimientoService {

    public enum Tipo { STUDY_PARTICIPATION, TERMS_OF_SERVICE, PRIVACY_POLICY }

    public enum RegistroPrivacidad { ACEPTACION, CONSTANCIA }

    public static final String CASILLA_REGISTRO = "CASILLA_REGISTRO";
    public static final String CASILLA_SIN_VERSION_CONFIRMADA = "CASILLA_SIN_VERSION_CONFIRMADA";
    public static final String CASILLA_SIN_DOCUMENTO_APROBADO = "CASILLA_SIN_DOCUMENTO_APROBADO";
    public static final String CONSTANCIA_DE_LECTURA = "CONSTANCIA_DE_LECTURA";
    /** D6 (B3): la persona volvio a aceptar, con un boton expreso, la version vigente del consentimiento informado. */
    public static final String BOTON_RECONSENTIR = "BOTON_RECONSENTIR";
    /** Las evidencias que son un consentimiento informado VALIDO (documento aprobado y version confirmada). */
    public static final Set<String> EVIDENCIAS_VALIDAS = Set.of(CASILLA_REGISTRO, BOTON_RECONSENTIR);

    /**
     * D6 (B2): {@code NOT_APPLICABLE} (cuenta retirada, no participante, inactiva o sin un consentimiento VALIDO
     * anterior: B9), {@code NOT_REQUIRED} (tiene aceptada la version vigente o lo cambiado no exige volver a aceptar)
     * o {@code PENDING} (hay una version marcada con {@code reconsent-required} que no ha aceptado).
     */
    public enum EstadoReconsentimiento { NOT_APPLICABLE, NOT_REQUIRED, PENDING }

    /**
     * D6 (B2, B11). {@code requiredSince}: el {@code effective-from} de la version MARCADA mas antigua que no ha
     * aceptado (una version saltada no se pierde: de v1 a v3 con v2 marcada, sigue pendiente aunque v3 no lo este).
     * {@code deadline}: {@code requiredSince} + {@code reconsent-grace-days} de esa version; null sin plazo aprobado.
     */
    public record Reconsentimiento(EstadoReconsentimiento status, String acceptedVersion, String currentVersion,
                                   LocalDate requiredSince, LocalDate deadline) {
        /** El plazo aprobado ya paso (el dia del plazo todavia cuenta). Sin plazo, nunca vence. */
        public boolean vencido(LocalDate hoy) {
            return status == EstadoReconsentimiento.PENDING && deadline != null && hoy.isAfter(deadline);
        }
    }

    public record Consentimiento(Tipo tipo, String version, Instant aceptadoEn, String accion, String origen,
                                 Instant retiradoEn) {}

    private final JdbcTemplate jdbc;
    private final UserCommandService usuarios;
    private final DocumentosLegales documentos;
    private final String versionEstudio;
    private final Optional<String> versionCondiciones;
    private final Optional<String> versionPrivacidad;
    /** La propiedad {@code fitsense.consent.enforce-on-signup}: ademas, decide si los planes exigen consentimiento. */
    private final boolean exigirEnRegistro;
    /**
     * Aceptar las versiones vigentes al registrarse es obligatorio: con la propiedad encendida o, SIEMPRE, en STAGING
     * y PRODUCTION (orden del 2026-12-20). Solo afecta a las cuentas NUEVAS: el acceso a planes de las existentes
     * sigue dependiendo de la propiedad ({@link #exigeConsentimientoValidoParaPlanes()}).
     */
    private final boolean aceptacionObligatoria;
    private final RegistroPrivacidad registroPrivacidad;
    private final boolean planesExigenParticipacion;
    private final Clock clock;

    private static final Logger log = LoggerFactory.getLogger(ConsentimientoService.class);

    public ConsentimientoService(JdbcTemplate jdbc, UserCommandService usuarios, DocumentosLegales documentos,
                                 @Value("${fitsense.study.consent-version:MVP-1.0}") String versionEstudio,
                                 @Value("${fitsense.consent.terms-version:}") String condiciones,
                                 @Value("${fitsense.consent.privacy-version:}") String privacidad,
                                 @Value("${fitsense.consent.enforce-on-signup:false}") boolean exigir,
                                 @Value("${fitsense.consent.privacy-record:ACEPTACION}") RegistroPrivacidad registro,
                                 @Value("${fitsense.study.plans-require-participation:true}") boolean planesExigenParticipacion,
                                 Optional<Clock> clock, EntornoDeDespliegue entorno) {
        this.jdbc = jdbc;
        this.usuarios = usuarios;
        this.documentos = documentos;
        this.versionEstudio = versionEstudio;
        this.versionCondiciones = vacia(condiciones);
        this.versionPrivacidad = vacia(privacidad);
        this.exigirEnRegistro = exigir;
        this.aceptacionObligatoria = exigir || entorno.tipo() != EntornoDeDespliegue.Tipo.DEVELOPMENT;
        this.registroPrivacidad = registro;
        this.planesExigenParticipacion = planesExigenParticipacion;
        this.clock = clock.orElse(Clock.systemUTC());
        documentos.validar(entorno.tipo());
        for (var t : Tipo.values()) {
            if (!documentos.declarado(t)) continue;
            var anterior = t == Tipo.TERMS_OF_SERVICE ? versionCondiciones
                    : t == Tipo.PRIVACY_POLICY ? versionPrivacidad : Optional.<String>empty();
            var vigente = documentos.vigente(t, this.clock).map(d -> d.getVersion().trim());
            if (anterior.isPresent() && !anterior.equals(vigente))
                throw new IllegalStateException("Dos fuentes para la version vigente de " + t + ": la propiedad"
                        + " anterior (" + anterior.get() + ") y fitsense.legal-documents (" + vigente.orElse("ninguna")
                        + "). Deja solo fitsense.legal-documents.");
        }
        documentos.vigente(Tipo.STUDY_PARTICIPATION, this.clock).ifPresent(d -> {
            if (d.getVersion().trim().length() > 20)
                throw new IllegalStateException("La version del consentimiento informado no puede superar 20"
                        + " caracteres (users.consent_version).");
        });
        if (exigir && (versionVigente(Tipo.TERMS_OF_SERVICE).isEmpty() || versionVigente(Tipo.PRIVACY_POLICY).isEmpty()
                || !documentoAprobado(Tipo.STUDY_PARTICIPATION)))
            throw new IllegalStateException("fitsense.consent.enforce-on-signup=true exige condiciones, privacidad y un"
                    + " consentimiento informado PUBLICADO (documentos aprobados).");
        if (!aceptacionObligatoria)
            log.warn("REGISTRO_NO_DEFINITIVO: fitsense.consent.enforce-on-signup=false. Las cuentas nuevas no quedan con"
                    + " un consentimiento informado valido: este modo es para pruebas con usuarios sinteticos, no para"
                    + " inscribir participantes del estudio.");
    }

    /**
     * Antes de crear la cuenta. Con la exigencia encendida, condiciones y privacidad vigentes son obligatorias y, si
     * la persona acepta participar, tambien la version vigente del consentimiento informado. Una version enviada que
     * no sea la vigente se rechaza siempre (este o no encendida la exigencia).
     */
    public void validarRegistro(String condiciones, String privacidad, boolean participa, String estudio) {
        if (aceptacionObligatoria) {
            if (condiciones == null || privacidad == null)
                throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.CONSENTIMIENTO_REQUERIDO,
                        "Para registrarte tienes que aceptar las condiciones de uso y la politica de privacidad.");
            // Opcion A: Kora solo es para participantes. Sin aceptar participar, una cuenta no tendria servicio.
            if (planesExigenParticipacion && !participa)
                throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.PARTICIPACION_REQUERIDA,
                        "Kora solo esta disponible para las personas que participan en el estudio. Para registrarte"
                                + " tienes que aceptar participar.");
            if (participa && estudio == null)
                throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.CONSENTIMIENTO_REQUERIDO,
                        "Para participar en el estudio tienes que aceptar la version vigente del consentimiento"
                                + " informado.");
        }
        if (condiciones != null) vigente(Tipo.TERMS_OF_SERVICE, condiciones);
        if (privacidad != null) vigente(Tipo.PRIVACY_POLICY, privacidad);
        if (estudio != null) {
            if (!participa)
                throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.VERSION_SIN_PARTICIPACION,
                        "Se envio una version del consentimiento informado sin aceptar participar en el estudio.");
            if (!documentoAprobado(Tipo.STUDY_PARTICIPATION))
                throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.DOCUMENTO_NO_PUBLICADO,
                        "Todavia no hay una version aprobada del consentimiento informado: no se puede aceptar.");
            vigente(Tipo.STUDY_PARTICIPATION, estudio);
        }
    }

    /** Compatibilidad: el registro anterior a B2 (sin version del consentimiento informado). */
    public void validarRegistro(String condiciones, String privacidad) {
        validarRegistro(condiciones, privacidad, false, null);
    }

    /** En la misma transaccion que crea la cuenta. */
    @Transactional
    public void registrarAlta(long userId, boolean participa, String condiciones, String privacidad, String estudio) {
        if (participa) {
            String version = versionVigente(Tipo.STUDY_PARTICIPATION).orElse(versionEstudio);
            String evidencia = !documentoAprobado(Tipo.STUDY_PARTICIPATION) ? CASILLA_SIN_DOCUMENTO_APROBADO
                    : estudio == null ? CASILLA_SIN_VERSION_CONFIRMADA : CASILLA_REGISTRO;
            insertar(userId, Tipo.STUDY_PARTICIPATION, version, evidencia, "APP");
            // La columna anterior de users, que leen el panel y los analisis, con la misma version.
            jdbc.update("UPDATE users SET consent_version = ? WHERE user_id = ?", version, userId);
        }
        if (condiciones != null) insertar(userId, Tipo.TERMS_OF_SERVICE, condiciones, CASILLA_REGISTRO, "APP");
        if (privacidad != null) insertar(userId, Tipo.PRIVACY_POLICY, privacidad,
                registroPrivacidad == RegistroPrivacidad.CONSTANCIA ? CONSTANCIA_DE_LECTURA : CASILLA_REGISTRO, "APP");
    }

    /** Compatibilidad: el registro anterior a B2. */
    @Transactional
    public void registrarAlta(long userId, boolean participa, String condiciones, String privacidad) {
        registrarAlta(userId, participa, condiciones, privacidad, null);
    }

    /**
     * Acepta una version nueva de condiciones o privacidad. La de investigacion solo se da al registrarse, salvo el
     * RECONSENTIMIENTO de D6 ({@link #reconsentir}): un participante activo con un reconsentimiento PENDIENTE.
     */
    @Transactional
    public Consentimiento aceptar(long userId, Tipo tipo, String version) {
        if (tipo == Tipo.STUDY_PARTICIPATION) return reconsentir(userId, version);
        vigente(tipo, version);
        var ya = activo(userId, tipo, version);
        if (ya.isPresent()) return ya.get();
        insertar(userId, tipo, version, tipo == Tipo.PRIVACY_POLICY && registroPrivacidad == RegistroPrivacidad.CONSTANCIA
                ? CONSTANCIA_DE_LECTURA : "BOTON_ACEPTAR", "APP");
        return activo(userId, tipo, version).orElseThrow();
    }

    /**
     * Retira el consentimiento de investigacion: lo marca retirado y aplica la retirada del estudio que ya existia
     * (no mas planes; los datos se conservan hasta la decision de PENDIENTES_APROBACION.md). Condiciones y
     * privacidad no se "retiran": quien no las acepta deja de usar el servicio eliminando su cuenta.
     */
    @Transactional
    public void retirar(long userId, Tipo tipo) {
        if (tipo != Tipo.STUDY_PARTICIPATION)
            throw new DomainRuleViolationException("Las condiciones y la politica de privacidad no se retiran: para"
                    + " dejar de usar el servicio, elimina tu cuenta.");
        // D6 (B10): el mismo cerrojo que el reconsentimiento. Una retirada y una aceptacion simultaneas no se mezclan:
        // la segunda ve el resultado de la primera.
        bloquearCuenta(userId);
        jdbc.update("UPDATE user_consents SET withdrawn_at = ? WHERE user_id = ? AND consent_type = ?"
                + " AND withdrawn_at IS NULL", Timestamp.from(clock.instant()), userId, tipo.name());
        usuarios.handle(new WithdrawFromStudyCommand(userId));
    }

    public List<Consentimiento> historial(long userId) {
        return jdbc.query("SELECT consent_type, document_version, granted_at, affirmative_action, source,"
                + " withdrawn_at FROM user_consents WHERE user_id = ? ORDER BY granted_at, consent_id", (rs, i) ->
                new Consentimiento(Tipo.valueOf(rs.getString(1)), rs.getString(2), rs.getTimestamp(3).toInstant(),
                        rs.getString(4), rs.getString(5),
                        rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), userId);
    }

    /**
     * Version vigente de cada tipo: la del documento publicado si el tipo esta en el registro; si no, la propiedad
     * anterior (vacia = sin documento aprobado; la de investigacion vale {@code MVP-1.0}, que NO es un documento
     * aprobado: ver {@link #documentoAprobado}).
     */
    public Optional<String> versionVigente(Tipo tipo) {
        if (documentos.declarado(tipo)) return documentos.vigente(tipo, clock).map(d -> d.getVersion().trim());
        return switch (tipo) {
            case STUDY_PARTICIPATION -> Optional.of(versionEstudio);
            case TERMS_OF_SERVICE -> versionCondiciones;
            case PRIVACY_POLICY -> versionPrivacidad;
        };
    }

    /**
     * ¿La version vigente corresponde a un documento aprobado? Condiciones y privacidad: si tienen version (por el
     * registro o por la propiedad anterior, que solo se rellena con documentos aprobados). Investigacion: solo con un
     * documento PUBLICADO en el registro; {@code MVP-1.0} no lo es.
     */
    public boolean documentoAprobado(Tipo tipo) {
        if (tipo == Tipo.STUDY_PARTICIPATION) return documentos.vigente(tipo, clock).isPresent();
        return versionVigente(tipo).isPresent();
    }

    /** Los documentos publicados y vigentes (lo que la app consulta antes de registrarse). */
    public List<DocumentosLegales.Documento> documentosVigentes() {
        return documentos.vigentes(clock);
    }

    public RegistroPrivacidad registroPrivacidad() {
        return registroPrivacidad;
    }

    /**
     * ¿El registro exige aceptar las versiones vigentes? Es lo que la API informa como {@code enforcedOnSignup}: true
     * con la propiedad encendida y siempre en STAGING y PRODUCTION.
     */
    public boolean exigirEnRegistro() {
        return aceptacionObligatoria;
    }

    /**
     * ¿El registro exige la version vigente de este documento? Con la exigencia encendida, condiciones y privacidad
     * siempre; el consentimiento informado, con la opcion A (participar es obligatorio). Con la B, solo si se participa
     * (no se puede decir por adelantado: false).
     */
    public boolean exigidoEnRegistro(Tipo tipo) {
        if (!aceptacionObligatoria) return false;
        return tipo != Tipo.STUDY_PARTICIPATION || planesExigenParticipacion;
    }

    /**
     * Opcion A con el registro definitivo: para recibir planes no basta la casilla, hace falta un consentimiento
     * informado valido. Con la exigencia apagada (pruebas) no se exige, y el comportamiento es el anterior.
     */
    public boolean exigeConsentimientoValidoParaPlanes() {
        return exigirEnRegistro && planesExigenParticipacion;
    }

    /**
     * Consentimiento informado VALIDO y no retirado: una fila {@code CASILLA_REGISTRO}, que solo se escribe si habia un
     * documento aprobado vigente y la app confirmo que version mostro. {@code CASILLA_SIN_DOCUMENTO_APROBADO}
     * ({@code MVP-1.0}) y {@code CASILLA_SIN_VERSION_CONFIRMADA} no cuentan.
     */
    public boolean consentimientoValido(long userId) {
        boolean hay = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM user_consents"
                + " WHERE user_id = ? AND consent_type = 'STUDY_PARTICIPATION' AND withdrawn_at IS NULL"
                + " AND affirmative_action IN (?, ?))", Boolean.class, userId, CASILLA_REGISTRO, BOTON_RECONSENTIR));
        // D6 (B5): solo con un PLAZO aprobado y vencido deja de valer el consentimiento anterior. Sin plazo, nunca.
        return hay && !reconsentimientoVencido(userId);
    }

    // =======================================================================
    // D6 · reconsentimiento ante una version nueva del consentimiento informado
    // =======================================================================

    /** D6 (B2): el estado de reconsentimiento de la cuenta, para {@code GET /users/me/consents}. */
    public Reconsentimiento reconsentimiento(long userId) {
        var activa = jdbc.query("SELECT status = 'ACTIVE' AND is_study_participant AND withdrawn_at IS NULL"
                + " FROM users WHERE user_id = ?", (rs, i) -> rs.getBoolean(1), userId);
        return evaluar(!activa.isEmpty() && activa.get(0), historial(userId),
                documentos.publicadosHasta(Tipo.STUDY_PARTICIPATION, LocalDate.now(clock)));
    }

    /** D6 (B5, B6): hay un reconsentimiento pendiente con el plazo aprobado vencido. */
    public boolean reconsentimientoVencido(long userId) {
        // Sin ninguna version marcada con plazo no puede vencer nada: no se consulta la base.
        if (documentos.publicados(Tipo.STUDY_PARTICIPATION).stream()
                .noneMatch(d -> d.isReconsentRequired() && d.getReconsentGraceDays() != null)) return false;
        return reconsentimiento(userId).vencido(LocalDate.now(clock));
    }

    /**
     * D6 · LA REGLA, sin base de datos (B2, B9, B11).
     *
     * @param participanteActivo cuenta ACTIVA, participante y sin {@code withdrawn_at}
     * @param historial          todas las filas de consentimiento de la cuenta
     * @param publicados         los consentimientos informados PUBLICADOS ya vigentes, del mas antiguo al mas reciente
     */
    public static Reconsentimiento evaluar(boolean participanteActivo, List<Consentimiento> historial,
                                           List<DocumentosLegales.Documento> publicados) {
        var vigente = publicados.isEmpty() ? null : publicados.get(publicados.size() - 1).getVersion().trim();
        var validos = historial.stream()
                .filter(c -> c.tipo() == Tipo.STUDY_PARTICIPATION && c.retiradoEn() == null
                        && EVIDENCIAS_VALIDAS.contains(c.accion()))
                .sorted(Comparator.comparing(Consentimiento::aceptadoEn))
                .toList();
        var aceptada = validos.isEmpty() ? null : validos.get(validos.size() - 1).version();
        // B9: sin un consentimiento VALIDO anterior no hay nada que renovar (el reconsentimiento no es una inscripcion).
        if (!participanteActivo || validos.isEmpty())
            return new Reconsentimiento(EstadoReconsentimiento.NOT_APPLICABLE, aceptada, vigente, null, null);
        // Una version marcada queda cubierta si se acepto ESA o una posterior (por su effective-from).
        var pendientes = publicados.stream()
                .filter(DocumentosLegales.Documento::isReconsentRequired)
                .filter(m -> validos.stream().noneMatch(c -> cubre(c.version(), m, publicados)))
                .toList();
        if (pendientes.isEmpty())
            return new Reconsentimiento(EstadoReconsentimiento.NOT_REQUIRED, aceptada, vigente, null, null);
        var primera = pendientes.get(0);
        var desde = primera.getEffectiveFrom();
        var plazo = primera.getReconsentGraceDays() == null ? null : desde.plusDays(primera.getReconsentGraceDays());
        return new Reconsentimiento(EstadoReconsentimiento.PENDING, aceptada, vigente, desde, plazo);
    }

    private static boolean cubre(String aceptada, DocumentosLegales.Documento marcada,
                                 List<DocumentosLegales.Documento> publicados) {
        // Una version que ya no esta declarada no tiene fecha: no cubre ninguna version marcada.
        return publicados.stream().filter(d -> Objects.equals(d.getVersion().trim(), aceptada)).findFirst()
                .map(d -> !d.getEffectiveFrom().isBefore(marcada.getEffectiveFrom())).orElse(false);
    }

    /**
     * D6 (B3, B4, B5, B10, B12): el participante ACTIVO con un reconsentimiento PENDIENTE acepta, con un boton expreso,
     * la version VIGENTE. Fila nueva ({@code BOTON_RECONSENTIR}, {@code APP}); la anterior se conserva. Idempotente:
     * repetir la misma aceptacion devuelve la fila existente. Nunca reincorpora a nadie: una cuenta retirada, no
     * participante o sin un consentimiento valido anterior recibe {@code REINCORPORACION_NO_PERMITIDA} y
     * {@code withdrawn_at} no cambia.
     */
    private Consentimiento reconsentir(long userId, String version) {
        // B10: la fila de la cuenta, FOR UPDATE: una retirada (que la bloquea igual) y esta aceptacion se ordenan, y dos
        // aceptaciones simultaneas tambien (la segunda ve la fila de la primera).
        boolean activa = bloquearCuenta(userId);
        if (!activa)
            throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.REINCORPORACION_NO_PERMITIDA,
                    "La participacion en el estudio no se puede reanudar desde la app; la gestiona el equipo del"
                            + " estudio.");
        if (!documentoAprobado(Tipo.STUDY_PARTICIPATION))
            throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.DOCUMENTO_NO_PUBLICADO,
                    "Todavia no hay una version aprobada del consentimiento informado: no se puede aceptar.");
        vigente(Tipo.STUDY_PARTICIPATION, version);
        var ya = historial(userId).stream().filter(c -> c.tipo() == Tipo.STUDY_PARTICIPATION
                && c.version().equals(version) && c.retiradoEn() == null && EVIDENCIAS_VALIDAS.contains(c.accion()))
                .findFirst();
        if (ya.isPresent()) return ya.get();   // B12: la misma aceptacion otra vez
        var estado = evaluar(true, historial(userId),
                documentos.publicadosHasta(Tipo.STUDY_PARTICIPATION, LocalDate.now(clock)));
        if (estado.status() == EstadoReconsentimiento.NOT_APPLICABLE)
            throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.REINCORPORACION_NO_PERMITIDA,
                    "La participacion en el estudio solo se acepta al registrarse; la gestiona el equipo del"
                            + " estudio.");
        if (estado.status() != EstadoReconsentimiento.PENDING)
            throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.RECONSENTIMIENTO_NO_REQUERIDO,
                    "No hay ninguna version nueva del consentimiento informado que debas aceptar.");
        // ux_uc_vigente: aun con una fila de otra evidencia para esta version (no deberia haberla con PENDING), no se
        // duplica ni se responde 409.
        jdbc.update("INSERT INTO user_consents (user_id, consent_type, document_version, granted_at,"
                        + " affirmative_action, source) VALUES (?, 'STUDY_PARTICIPATION', ?, ?, ?, 'APP')"
                        + " ON CONFLICT (user_id, consent_type, document_version) WHERE withdrawn_at IS NULL DO NOTHING",
                userId, version, Timestamp.from(clock.instant()), BOTON_RECONSENTIR);
        // B5: la columna anterior de users, en la misma transaccion.
        jdbc.update("UPDATE users SET consent_version = ? WHERE user_id = ?", version, userId);
        log.info("RECONSENTIMIENTO usuario {} version {}", userId, version);
        return activo(userId, Tipo.STUDY_PARTICIPATION, version).orElseThrow();
    }

    /** La cuenta, bloqueada hasta el final de la transaccion; true si es un participante ACTIVO y no retirado. */
    private boolean bloquearCuenta(long userId) {
        var fila = jdbc.query("SELECT status = 'ACTIVE' AND is_study_participant AND withdrawn_at IS NULL"
                + " FROM users WHERE user_id = ? FOR UPDATE", (rs, i) -> rs.getBoolean(1), userId);
        return !fila.isEmpty() && fila.get(0);
    }

    private void vigente(Tipo tipo, String version) {
        var v = versionVigente(tipo).orElseThrow(() -> new ConsentimientoRechazadoException(
                ConsentimientoRechazadoException.DOCUMENTO_NO_PUBLICADO,
                "Todavia no hay una version aprobada de " + tipo + ": no se puede aceptar."));
        // Inexistente, vencida o cambiada mientras la persona se registraba: la app vuelve a leer /legal-documents.
        if (!v.equals(version))
            throw new ConsentimientoRechazadoException(ConsentimientoRechazadoException.VERSION_NO_VIGENTE,
                    "La version aceptada de " + tipo + " no es la vigente (" + v + ").");
    }

    private Optional<Consentimiento> activo(long userId, Tipo tipo, String version) {
        return historial(userId).stream().filter(c -> c.tipo() == tipo && c.version().equals(version)
                && c.retiradoEn() == null).findFirst();
    }

    private void insertar(long userId, Tipo tipo, String version, String accion, String origen) {
        jdbc.update("INSERT INTO user_consents (user_id, consent_type, document_version, granted_at,"
                        + " affirmative_action, source) VALUES (?, ?, ?, ?, ?, ?)", userId, tipo.name(), version,
                Timestamp.from(clock.instant()), accion, origen);
    }

    private static Optional<String> vacia(String s) {
        return s == null || s.isBlank() ? Optional.empty() : Optional.of(s.trim());
    }
}
