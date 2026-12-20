package main.web.services.fitsense.iam.application.internal.consent;

import main.web.services.fitsense.shared.infrastructure.config.EntornoDeDespliegue;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * B2.2 (cierre de preproduccion, P0-03): documentos legales VERSIONADOS que la app puede consultar antes de registrarse
 * (condiciones de uso, politica de privacidad y consentimiento informado de investigacion).
 * <p>
 * Se declaran en la configuracion ({@code fitsense.legal-documents.items[i].*}), no en una tabla: no hace falta una
 * migracion (la numeracion la reserva V66) y cambiar un documento vigente queda en el historial de despliegues. Un
 * documento solo puede estar {@code PUBLISHED} con <b>referencia de aprobacion</b> (p. ej. el acta del comite) y una
 * URL {@code https}: el backend no puede presentar como aprobado algo que nadie aprobo. Los {@code DRAFT} sirven para
 * preparar la integracion en pruebas y nunca se publican.
 * <p>
 * Version vigente de un tipo: el {@code PUBLISHED} de {@code effective-from} mas reciente que ya haya empezado. Dos
 * {@code PUBLISHED} del mismo tipo con la misma fecha harian ambigua la vigente: no arranca en ningun entorno.
 * <p>
 * <b>Formato por entorno</b> ({@link EntornoDeDespliegue}, no el perfil de Spring: staging tambien usa {@code prod}):
 * <ul>
 *   <li>STAGING y PRODUCTION: version {@code T-n} (condiciones), {@code P-n} (privacidad) o {@code C-n}
 *       (consentimiento informado), n entero positivo sin ceros a la izquierda; la convencion de la herramienta de
 *       versionado de Landing ({@code tools/versiones-legales.js});</li>
 *   <li>SOLO STAGING acepta ademas las versiones de prueba {@code T-STG-x}, {@code P-STG-x} y {@code CI-STG-x}
 *       (x: letras, cifras, punto o guion; p. ej. {@code T-STG-2026-11-29}), las que ya tiene publicadas el staging y
 *       a las que remiten sus aceptaciones historicas. PRODUCTION las rechaza: no arranca;</li>
 *   <li>PRODUCTION, ademas, para cada {@code PUBLISHED}: URL exacta de la copia fija versionada en
 *       {@code https://koralabs.fit} ({@code /terminos-T-n.html}, {@code /privacidad-P-n.html},
 *       {@code /consentimiento-C-n.html}, con la misma version del documento), sin puerto, consulta ni fragmento; y una
 *       referencia de aprobacion que no sea una plantilla ni una marca de pruebas. Asi un documento de pruebas o de
 *       staging copiado por error no llega a produccion: la aplicacion no arranca;</li>
 *   <li>DEVELOPMENT (pruebas y local): sin formato fijo.</li>
 * </ul>
 * Sin ningun documento publicado la aplicacion arranca igual: {@code /legal-documents} queda vacio y Mobile mantiene
 * el registro cerrado. Que un documento pase estas comprobaciones NO es una aprobacion legal: la aprobacion es la del
 * responsable del estudio, y el backend solo exige que este declarada.
 */
@ConfigurationProperties(prefix = "fitsense.legal-documents")
public class DocumentosLegales {

    public enum Estado { DRAFT, PUBLISHED, RETIRED }

    public static class Documento {
        private ConsentimientoService.Tipo type;
        private String version;
        private String title;
        private String url;
        private Estado status = Estado.DRAFT;
        private LocalDate effectiveFrom;
        private String approvalReference;
        /**
         * D6 (B1): esta version del consentimiento informado EXIGE volver a aceptar a quien acepto una anterior. Por
         * omision false (un cambio editorial no pide nada). Que cambio es sustancial lo decide el comite, no el backend:
         * marcarlo exige un documento PUBLICADO con su referencia de aprobacion (B8).
         */
        private boolean reconsentRequired;
        /**
         * D6 (B1, opcional): dias de plazo desde {@code effective-from} para volver a aceptar. Vacio = sin plazo: el
         * reconsentimiento queda PENDIENTE pero no deja a nadie sin planes. El plazo es una decision del comite.
         */
        private Integer reconsentGraceDays;

        public ConsentimientoService.Tipo getType() { return type; }
        public void setType(ConsentimientoService.Tipo type) { this.type = type; }
        public String getVersion() { return version; }
        public void setVersion(String version) { this.version = version; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public Estado getStatus() { return status; }
        public void setStatus(Estado status) { this.status = status; }
        public LocalDate getEffectiveFrom() { return effectiveFrom; }
        public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }
        public String getApprovalReference() { return approvalReference; }
        public void setApprovalReference(String approvalReference) { this.approvalReference = approvalReference; }
        public boolean isReconsentRequired() { return reconsentRequired; }
        public void setReconsentRequired(boolean reconsentRequired) { this.reconsentRequired = reconsentRequired; }
        public Integer getReconsentGraceDays() { return reconsentGraceDays; }
        public void setReconsentGraceDays(Integer reconsentGraceDays) { this.reconsentGraceDays = reconsentGraceDays; }
    }

    private List<Documento> items = new ArrayList<>();

    public List<Documento> getItems() { return items; }

    public void setItems(List<Documento> items) { this.items = items == null ? new ArrayList<>() : items; }

    /** Dominio exacto de los documentos publicados en produccion (sin www: el de la herramienta de Landing). */
    public static final String DOMINIO_PRODUCCION = "koralabs.fit";

    /** Prefijo de version y nombre de la copia fija en Landing, por tipo. */
    private static final Map<ConsentimientoService.Tipo, String[]> FORMATO = Map.of(
            ConsentimientoService.Tipo.TERMS_OF_SERVICE, new String[]{"T", "terminos"},
            ConsentimientoService.Tipo.PRIVACY_POLICY, new String[]{"P", "privacidad"},
            ConsentimientoService.Tipo.STUDY_PARTICIPATION, new String[]{"C", "consentimiento"});

    private static final Pattern NUMERO = Pattern.compile("[1-9][0-9]{0,5}");

    /** Prefijo de las versiones de prueba admitidas SOLO en STAGING ({@code CI}: el prefijo historico del staging). */
    private static final Map<ConsentimientoService.Tipo, String> PREFIJO_STAGING = Map.of(
            ConsentimientoService.Tipo.TERMS_OF_SERVICE, "T-STG-",
            ConsentimientoService.Tipo.PRIVACY_POLICY, "P-STG-",
            ConsentimientoService.Tipo.STUDY_PARTICIPATION, "CI-STG-");

    private static final Pattern SUFIJO_STAGING = Pattern.compile("[A-Za-z0-9][A-Za-z0-9.-]*");

    /**
     * Marcas de una referencia de aprobacion que no es real: la plantilla de Landing ({@code <referencia real ...>}) o
     * una marca de pruebas. Lista corta a proposito: una palabra comun (p. ej. "prueba piloto") no debe bloquear una
     * referencia legitima. La proteccion principal frente a documentos de staging es la URL y la version.
     */
    private static final Pattern MARCAS_NO_REALES = Pattern.compile(
            "[<>]|staging|\\.invalid|placeholder|sint[e\\u00e9]tic|synthetic|xxx|\\btbd\\b|\\btest\\b|\\bdemo\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Compatibilidad: las reglas de DEVELOPMENT (pruebas). */
    public void validar() {
        validar(EntornoDeDespliegue.Tipo.DEVELOPMENT);
    }

    /** Al arrancar: un documento mal declarado impide arrancar (fallar visible, nunca publicar algo a medias). */
    public void validar(EntornoDeDespliegue.Tipo entorno) {
        boolean formato = entorno != EntornoDeDespliegue.Tipo.DEVELOPMENT;
        boolean produccion = entorno == EntornoDeDespliegue.Tipo.PRODUCTION;
        for (int i = 0; i < items.size(); i++) {
            var d = items.get(i);
            String donde = "fitsense.legal-documents.items[" + i + "]";
            if (d.type == null) throw new IllegalStateException(donde + ".type es obligatorio");
            if (vacio(d.version) || d.version.trim().length() > 40)
                throw new IllegalStateException(donde + ".version es obligatoria (1-40 caracteres)");
            if (d.status == Estado.PUBLISHED) {
                if (vacio(d.title)) throw new IllegalStateException(donde + ": un documento publicado necesita title");
                if (vacio(d.approvalReference))
                    throw new IllegalStateException(donde + ": un documento publicado necesita approval-reference"
                            + " (quien lo aprobo y cuando). Sin aprobacion, dejalo en DRAFT.");
                if (d.effectiveFrom == null)
                    throw new IllegalStateException(donde + ": un documento publicado necesita effective-from");
                if (!esHttps(d.url))
                    throw new IllegalStateException(donde + ".url debe ser una URL https para un documento publicado");
            }
            boolean deStaging = versionDeStaging(d.type, d.version);
            if (formato && !versionConFormato(d.type, d.version)
                    && !(entorno == EntornoDeDespliegue.Tipo.STAGING && deStaging))
                throw new IllegalStateException(donde + ".version=" + d.version.trim() + " no tiene el formato "
                        + FORMATO.get(d.type)[0] + "-n para " + d.type + " (entorno " + entorno + ")"
                        + (entorno == EntornoDeDespliegue.Tipo.STAGING
                                ? " ni el de pruebas " + PREFIJO_STAGING.get(d.type) + "x"
                                : deStaging ? ": es una version de pruebas del staging y no vale en produccion" : ""));
            if (produccion && d.status == Estado.PUBLISHED) {
                if (!urlDeProduccion(d.type, d.version, d.url))
                    throw new IllegalStateException(donde + ".url no es la copia fija de esta version en https://"
                            + DOMINIO_PRODUCCION + ": se esperaba " + urlEsperada(d.type, d.version)
                            + " (entorno PRODUCTION). Un documento de pruebas o de staging no se publica aqui.");
                if (!aprobacionReal(d.approvalReference))
                    throw new IllegalStateException(donde + ".approval-reference parece una plantilla o una marca de"
                            + " pruebas (entorno PRODUCTION): pon la referencia real de quien lo aprobo y cuando.");
            }
            // D6 (B1, B8): pedir un reconsentimiento es una decision aprobada, nunca un ajuste tecnico.
            if (d.reconsentRequired) {
                if (d.type != ConsentimientoService.Tipo.STUDY_PARTICIPATION)
                    throw new IllegalStateException(donde + ".reconsent-required solo vale para STUDY_PARTICIPATION");
                if (d.status != Estado.PUBLISHED || vacio(d.approvalReference))
                    throw new IllegalStateException(donde + ": reconsent-required exige un documento PUBLISHED con"
                            + " approval-reference (quien aprobo que el cambio exige volver a aceptar).");
            }
            if (d.reconsentGraceDays != null) {
                if (!d.reconsentRequired)
                    throw new IllegalStateException(donde + ".reconsent-grace-days solo tiene sentido con"
                            + " reconsent-required=true");
                if (d.reconsentGraceDays < 0)
                    throw new IllegalStateException(donde + ".reconsent-grace-days no puede ser negativo");
            }
        }
        for (var t : ConsentimientoService.Tipo.values()) {
            var publicados = items.stream().filter(d -> d.type == t && d.status == Estado.PUBLISHED).toList();
            if (publicados.stream().map(d -> d.version.trim()).distinct().count() != publicados.size())
                throw new IllegalStateException("fitsense.legal-documents: version publicada repetida para " + t);
            if (publicados.stream().map(d -> d.effectiveFrom).distinct().count() != publicados.size())
                throw new IllegalStateException("fitsense.legal-documents: dos versiones publicadas de " + t
                        + " con la misma effective-from (la vigente seria ambigua)");
        }
    }

    /** T-n, P-n o C-n segun el tipo. */
    static boolean versionConFormato(ConsentimientoService.Tipo tipo, String version) {
        if (vacio(version)) return false;
        String v = version.trim();
        String prefijo = FORMATO.get(tipo)[0] + "-";
        return v.startsWith(prefijo) && NUMERO.matcher(v.substring(prefijo.length())).matches();
    }

    /** T-STG-x, P-STG-x o CI-STG-x segun el tipo: las versiones de prueba que solo admite STAGING. */
    static boolean versionDeStaging(ConsentimientoService.Tipo tipo, String version) {
        if (vacio(version)) return false;
        String v = version.trim(), prefijo = PREFIJO_STAGING.get(tipo);
        return v.startsWith(prefijo) && SUFIJO_STAGING.matcher(v.substring(prefijo.length())).matches();
    }

    /** {@code https://koralabs.fit/<nombre>-<version>.html}. */
    static String urlEsperada(ConsentimientoService.Tipo tipo, String version) {
        return "https://" + DOMINIO_PRODUCCION + "/" + FORMATO.get(tipo)[1] + "-" + version.trim() + ".html";
    }

    static boolean urlDeProduccion(ConsentimientoService.Tipo tipo, String version, String url) {
        if (vacio(url) || !versionConFormato(tipo, version)) return false;
        try {
            var u = URI.create(url.trim());
            return "https".equals(u.getScheme()) && u.getRawUserInfo() == null
                    && DOMINIO_PRODUCCION.equals(u.getHost()) && u.getPort() == -1
                    && u.getRawQuery() == null && u.getRawFragment() == null
                    && url.trim().equals(urlEsperada(tipo, version));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static boolean aprobacionReal(String referencia) {
        if (vacio(referencia)) return false;
        return !MARCAS_NO_REALES.matcher(referencia).find();
    }

    /** Hay al menos un documento declarado de ese tipo (en cualquier estado). */
    public boolean declarado(ConsentimientoService.Tipo tipo) {
        return items.stream().anyMatch(d -> d.type == tipo);
    }

    /** El documento vigente de un tipo, si hay uno publicado que ya empezo. */
    public Optional<Documento> vigente(ConsentimientoService.Tipo tipo, Clock reloj) {
        var hoy = LocalDate.now(reloj);
        return items.stream()
                .filter(d -> d.type == tipo && d.status == Estado.PUBLISHED && !d.effectiveFrom.isAfter(hoy))
                .max(Comparator.comparing(Documento::getEffectiveFrom));
    }

    /** Los PUBLICADOS de un tipo que ya empezaron, del mas antiguo al mas reciente (la linea temporal de versiones). */
    public List<Documento> publicadosHasta(ConsentimientoService.Tipo tipo, LocalDate dia) {
        return items.stream()
                .filter(d -> d.type == tipo && d.status == Estado.PUBLISHED && !d.effectiveFrom.isAfter(dia))
                .sorted(Comparator.comparing(Documento::getEffectiveFrom))
                .toList();
    }

    /** Los PUBLICADOS de un tipo (cualquier fecha), del mas antiguo al mas reciente. */
    public List<Documento> publicados(ConsentimientoService.Tipo tipo) {
        return publicadosHasta(tipo, LocalDate.MAX);
    }

    /** Los vigentes, uno por tipo como mucho: lo que se publica sin autenticacion. */
    public List<Documento> vigentes(Clock reloj) {
        var r = new ArrayList<Documento>();
        for (var t : ConsentimientoService.Tipo.values()) vigente(t, reloj).ifPresent(r::add);
        return r;
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    private static boolean esHttps(String url) {
        if (vacio(url)) return false;
        try {
            var u = URI.create(url.trim());
            return "https".equals(u.getScheme()) && u.getHost() != null && !u.getHost().isBlank();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
