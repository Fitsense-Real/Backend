package main.web.services.fitsense.iam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import main.web.services.fitsense.administration.application.internal.queryservices.SemanasDeInvestigacion;
import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService;
import main.web.services.fitsense.iam.application.internal.consent.ConsentimientoService.Tipo;
import main.web.services.fitsense.iam.application.internal.consent.DocumentosLegales;
import main.web.services.fitsense.iam.domain.exceptions.ConsentimientoRechazadoException;
import main.web.services.fitsense.iam.interfaces.acl.IamContextFacade;
import main.web.services.fitsense.planning.application.internal.outboundservices.acl.ExternalIamService;
import main.web.services.fitsense.planning.domain.exceptions.ParticipacionNoVigenteException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * D6 · RECONSENTIMIENTO (contrato con Mobile B1-B13, pruebas R-16 a R-23). Documentos y cuentas SINTETICOS
 * ({@code @pruebas.invalid}); el reloj se mueve de diciembre de 2026 a la entrada en vigor de la version 2 (01/03/2027)
 * y al final de su plazo SINTETICO de 30 dias. El plazo y el marcado de la version son decisiones del comite: aqui son
 * datos de prueba, no una politica.
 */
@Testcontainers
@SpringBootTest(properties = {
        "authorization.jwt.secret=clave-solo-para-pruebas-de-integracion-0123456789abcdef",
        "fitsense.ai.enabled=false", "fitsense.ai.api-token=",
        "fitsense.consent.enforce-on-signup=true",
        "fitsense.legal-documents.items[0].type=TERMS_OF_SERVICE",
        "fitsense.legal-documents.items[0].version=PRUEBA-T1",
        "fitsense.legal-documents.items[0].title=Condiciones (sintetico)",
        "fitsense.legal-documents.items[0].url=https://documentos.pruebas.invalid/t1",
        "fitsense.legal-documents.items[0].status=PUBLISHED",
        "fitsense.legal-documents.items[0].effective-from=2026-06-01",
        "fitsense.legal-documents.items[0].approval-reference=SINTETICO-SOLO-PRUEBAS",
        "fitsense.legal-documents.items[1].type=PRIVACY_POLICY",
        "fitsense.legal-documents.items[1].version=PRUEBA-P1",
        "fitsense.legal-documents.items[1].title=Privacidad (sintetico)",
        "fitsense.legal-documents.items[1].url=https://documentos.pruebas.invalid/p1",
        "fitsense.legal-documents.items[1].status=PUBLISHED",
        "fitsense.legal-documents.items[1].effective-from=2026-06-01",
        "fitsense.legal-documents.items[1].approval-reference=SINTETICO-SOLO-PRUEBAS",
        "fitsense.legal-documents.items[2].type=STUDY_PARTICIPATION",
        "fitsense.legal-documents.items[2].version=PRUEBA-CI1",
        "fitsense.legal-documents.items[2].title=Consentimiento informado v1 (sintetico)",
        "fitsense.legal-documents.items[2].url=https://documentos.pruebas.invalid/ci1",
        "fitsense.legal-documents.items[2].status=PUBLISHED",
        "fitsense.legal-documents.items[2].effective-from=2026-06-01",
        "fitsense.legal-documents.items[2].approval-reference=SINTETICO-SOLO-PRUEBAS",
        "fitsense.legal-documents.items[3].type=STUDY_PARTICIPATION",
        "fitsense.legal-documents.items[3].version=PRUEBA-CI2",
        "fitsense.legal-documents.items[3].title=Consentimiento informado v2 (sintetico)",
        "fitsense.legal-documents.items[3].url=https://documentos.pruebas.invalid/ci2",
        "fitsense.legal-documents.items[3].status=PUBLISHED",
        "fitsense.legal-documents.items[3].effective-from=2027-03-01",
        "fitsense.legal-documents.items[3].approval-reference=SINTETICO-SOLO-PRUEBAS",
        "fitsense.legal-documents.items[3].reconsent-required=true",
        "fitsense.legal-documents.items[3].reconsent-grace-days=30"
})
@Import(ReconsentimientoD6IT.Config.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("D6 · reconsentimiento ante una version nueva del consentimiento informado")
class ReconsentimientoD6IT {

    static final Instant ANTES = Instant.parse("2026-12-10T15:00:00Z");
    static final Instant TRAS_CI2 = Instant.parse("2027-03-02T15:00:00Z");      // martes; CI2 desde el lunes 01/03
    static final Instant PLAZO_VENCIDO = Instant.parse("2027-04-01T15:00:00Z"); // 01/03 + 30 dias = 31/03

    static final class RelojMovil extends Clock {
        volatile Instant ahora = ANTES;
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return ahora; }
    }

    @TestConfiguration
    static class Config {
        @Bean RelojMovil reloj() { return new RelojMovil(); }
    }

    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    @Autowired RelojMovil reloj;
    @Autowired IamContextFacade iam;
    @Autowired ExternalIamService iamDePlanning;
    @Autowired ConsentimientoService consentimientos;
    @Autowired DocumentosLegales documentos;
    static final ObjectMapper JSON = new ObjectMapper();
    static final AtomicInteger SECUENCIA = new AtomicInteger();

    record Cuenta(long id, String email, String token) {}

    @BeforeEach
    void relojAntes() {
        reloj.ahora = ANTES;
    }

    MockMvc http() {
        return MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    Cuenta registrar(String prefijo) throws Exception {
        String email = prefijo + "-" + SECUENCIA.incrementAndGet() + "@pruebas.invalid";
        var r = http().perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"Clave-exigida-1","firstName":"Sintetico","timezone":"America/Lima",
                 "acceptsStudyParticipation":true,"acceptedTermsVersion":"PRUEBA-T1","acceptedPrivacyVersion":"PRUEBA-P1",
                 "acceptedStudyConsentVersion":"PRUEBA-CI1"}""".formatted(email))).andReturn().getResponse();
        assertEquals(201, r.getStatus(), r.getContentAsString());
        long id = jdbc.queryForObject("SELECT user_id FROM users WHERE email = ?", Long.class, email);
        return new Cuenta(id, email, token(email));
    }

    String token(String email) throws Exception {
        return JSON.readTree(http().perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"Clave-exigida-1\"}")).andReturn().getResponse()
                .getContentAsString()).get("token").asText();
    }

    JsonNode estado(Cuenta c) throws Exception {
        var r = http().perform(get("/api/v1/users/me/consents").header("Authorization", "Bearer " + c.token()))
                .andReturn().getResponse();
        assertEquals(200, r.getStatus(), r.getContentAsString());
        return JSON.readTree(r.getContentAsString()).path("studyReconsent");
    }

    MockHttpServletResponse aceptar(Cuenta c, String version) throws Exception {
        return http().perform(post("/api/v1/users/me/consents").header("Authorization", "Bearer " + c.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"STUDY_PARTICIPATION\",\"documentVersion\":\"" + version + "\"}"))
                .andReturn().getResponse();
    }

    static String codigo(MockHttpServletResponse r) throws Exception {
        return JSON.readTree(r.getContentAsString()).path("details").path(0).asText();
    }

    List<java.util.Map<String, Object>> filasEstudio(long id) {
        return jdbc.queryForList("SELECT document_version, affirmative_action, source, withdrawn_at IS NOT NULL AS"
                + " retirada FROM user_consents WHERE user_id = ? AND consent_type = 'STUDY_PARTICIPATION'"
                + " ORDER BY consent_id", id);
    }

    // =======================================================================

    @Test
    @Order(1)
    @DisplayName("R-16: una cuenta retirada recibe 422 REINCORPORACION_NO_PERMITIDA y sigue retirada (antes y despues de CI2)")
    void retiradaNoSeReactiva() throws Exception {
        var w = registrar("d6-retirada");
        assertEquals(204, http().perform(post("/api/v1/users/me/consents/STUDY_PARTICIPATION/withdraw")
                .header("Authorization", "Bearer " + w.token())).andReturn().getResponse().getStatus());
        var retiradaEn = jdbc.queryForObject("SELECT withdrawn_at FROM users WHERE user_id = ?", Object.class, w.id());
        assertNotNull(retiradaEn);
        assertEquals("NOT_APPLICABLE", estado(w).path("status").asText());

        for (var cuando : List.of(ANTES, TRAS_CI2)) {
            reloj.ahora = cuando;
            var r = aceptar(w, cuando == ANTES ? "PRUEBA-CI1" : "PRUEBA-CI2");
            assertEquals(422, r.getStatus(), r.getContentAsString());
            assertEquals(ConsentimientoRechazadoException.REINCORPORACION_NO_PERMITIDA, codigo(r));
            assertEquals("NOT_APPLICABLE", estado(w).path("status").asText());
        }
        assertEquals(retiradaEn, jdbc.queryForObject("SELECT withdrawn_at FROM users WHERE user_id = ?", Object.class,
                w.id()), "withdrawn_at no cambia");
        assertFalse(iam.isEligibleForPlanGeneration(w.id()));
        assertTrue(filasEstudio(w.id()).stream().allMatch(f -> Boolean.TRUE.equals(f.get("retirada"))),
                "ninguna fila nueva sin retirar: " + filasEstudio(w.id()));
    }

    @Test
    @Order(2)
    @DisplayName("R-17: antes de CI2 no hay nada que aceptar; con CI2 vigente, PENDING -> 201, conserva CI1 y es idempotente")
    void reconsentimientoDeUnActivo() throws Exception {
        var p = registrar("d6-activo");
        var antes = estado(p);
        assertEquals("NOT_REQUIRED", antes.path("status").asText(), String.valueOf(antes));
        assertEquals("PRUEBA-CI1", antes.path("acceptedVersion").asText());
        var noVigente = aceptar(p, "PRUEBA-CI2");
        assertEquals(422, noVigente.getStatus());
        assertEquals(ConsentimientoRechazadoException.VERSION_NO_VIGENTE, codigo(noVigente));

        reloj.ahora = TRAS_CI2;
        var pendiente = estado(p);
        assertEquals("PENDING", pendiente.path("status").asText(), String.valueOf(pendiente));
        assertEquals("PRUEBA-CI1", pendiente.path("acceptedVersion").asText());
        assertEquals("PRUEBA-CI2", pendiente.path("currentVersion").asText());
        assertEquals("2027-03-01", pendiente.path("requiredSince").asText());
        assertEquals("2027-03-31", pendiente.path("deadline").asText());
        assertTrue(iam.isEligibleForPlanGeneration(p.id()), "dentro del plazo sigue recibiendo planes");

        var anterior = aceptar(p, "PRUEBA-CI1");
        assertEquals(422, anterior.getStatus(), "solo se acepta la vigente");
        assertEquals(ConsentimientoRechazadoException.VERSION_NO_VIGENTE, codigo(anterior));

        var r1 = aceptar(p, "PRUEBA-CI2");
        assertEquals(201, r1.getStatus(), r1.getContentAsString());
        var r2 = aceptar(p, "PRUEBA-CI2");
        assertEquals(201, r2.getStatus(), "la misma aceptacion otra vez: la misma respuesta");
        assertEquals(JSON.readTree(r1.getContentAsString()), JSON.readTree(r2.getContentAsString()));
        assertEquals("BOTON_RECONSENTIR", JSON.readTree(r1.getContentAsString()).path("affirmativeAction").asText());

        var filas = filasEstudio(p.id());
        assertEquals(2, filas.size(), String.valueOf(filas));
        assertEquals("PRUEBA-CI1", filas.get(0).get("document_version"), "la fila v1 se conserva");
        assertEquals(false, filas.get(0).get("retirada"));
        assertEquals("BOTON_RECONSENTIR", filas.get(1).get("affirmative_action"));
        assertEquals("APP", filas.get(1).get("source"));
        assertEquals("PRUEBA-CI2", jdbc.queryForObject("SELECT consent_version FROM users WHERE user_id = ?",
                String.class, p.id()));
        var despues = estado(p);
        assertEquals("NOT_REQUIRED", despues.path("status").asText());
        assertEquals("PRUEBA-CI2", despues.path("acceptedVersion").asText());

        var otraVez = aceptar(p, "PRUEBA-CI2");
        assertEquals(201, otraVez.getStatus());
        assertEquals(2, filasEstudio(p.id()).size());

        reloj.ahora = PLAZO_VENCIDO;
        assertTrue(consentimientos.consentimientoValido(p.id()));
        assertTrue(iam.isEligibleForPlanGeneration(p.id()), "quien reconsintio no pierde nada al vencer el plazo");
    }

    @Test
    @Order(3)
    @DisplayName("R-18: sin reconsentir, la elegibilidad se mantiene en el plazo y cae al vencer; details[1]=RECONSENTIMIENTO_PENDIENTE")
    void plazoVencido() throws Exception {
        var q = registrar("d6-pendiente");
        reloj.ahora = TRAS_CI2;
        assertTrue(iam.isEligibleForPlanGeneration(q.id()));
        assertNull(iamDePlanning.motivoNoElegible(q.id()));

        reloj.ahora = PLAZO_VENCIDO;
        assertEquals("PENDING", estado(q).path("status").asText());
        assertFalse(consentimientos.consentimientoValido(q.id()));
        assertFalse(iam.isEligibleForPlanGeneration(q.id()), "con el plazo vencido no recibe planes nuevos");
        assertEquals(ParticipacionNoVigenteException.RECONSENTIMIENTO_PENDIENTE, iamDePlanning.motivoNoElegible(q.id()));
        assertNull(jdbc.queryForObject("SELECT withdrawn_at FROM users WHERE user_id = ?", Object.class, q.id()),
                "vencer el plazo no es una retirada");

        // Aun vencido, puede aceptar y vuelve a ser elegible.
        assertEquals(201, aceptar(q, "PRUEBA-CI2").getStatus());
        assertTrue(iam.isEligibleForPlanGeneration(q.id()));
        assertNull(iamDePlanning.motivoNoElegible(q.id()));
    }

    @Test
    @Order(4)
    @DisplayName("R-21: dos aceptaciones simultaneas dejan UNA fila y las dos responden con ella")
    void doblePostConcurrente() throws Exception {
        var r = registrar("d6-doble");
        reloj.ahora = TRAS_CI2;
        var resultados = enParalelo(List.of(
                () -> consentimientos.aceptar(r.id(), Tipo.STUDY_PARTICIPATION, "PRUEBA-CI2"),
                () -> consentimientos.aceptar(r.id(), Tipo.STUDY_PARTICIPATION, "PRUEBA-CI2")));
        for (var x : resultados) assertInstanceOf(ConsentimientoService.Consentimiento.class, x, String.valueOf(x));
        assertEquals(resultados.get(0), resultados.get(1));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM user_consents WHERE user_id = ?"
                + " AND document_version = 'PRUEBA-CI2'", Integer.class, r.id()));
    }

    @Test
    @Order(5)
    @DisplayName("R-22: retirada y aceptacion simultaneas: la cuenta acaba retirada y sin consentimiento vigente")
    void retiradaYAceptacionSimultaneas() throws Exception {
        for (int i = 0; i < 5; i++) {
            var s = registrar("d6-carrera");
            reloj.ahora = TRAS_CI2;
            var resultados = enParalelo(List.of(
                    () -> consentimientos.aceptar(s.id(), Tipo.STUDY_PARTICIPATION, "PRUEBA-CI2"),
                    () -> { consentimientos.retirar(s.id(), Tipo.STUDY_PARTICIPATION); return "RETIRADA"; }));
            assertEquals("RETIRADA", resultados.get(1));
            var aceptacion = resultados.get(0);
            if (aceptacion instanceof ConsentimientoRechazadoException e)
                assertEquals(ConsentimientoRechazadoException.REINCORPORACION_NO_PERMITIDA, e.codigo());
            else assertInstanceOf(ConsentimientoService.Consentimiento.class, aceptacion, String.valueOf(aceptacion));
            assertNotNull(jdbc.queryForObject("SELECT withdrawn_at FROM users WHERE user_id = ?", Object.class, s.id()));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM user_consents WHERE user_id = ?"
                    + " AND consent_type = 'STUDY_PARTICIPATION' AND withdrawn_at IS NULL", Integer.class, s.id()),
                    "ningun orden deja un consentimiento vigente tras la retirada: " + filasEstudio(s.id()));
            assertFalse(iam.isEligibleForPlanGeneration(s.id()));
            reloj.ahora = ANTES;
        }
    }

    @Test
    @Order(6)
    @DisplayName("R-20/B13: la exportacion lleva consent_version_at_week y reconsent_pending; con IGNORE la elegibilidad no cambia")
    void exportacionYAnalitica() throws Exception {
        var p = registrar("d6-export-p");   // acepta CI2 el martes 02/03 (semana del 01/03: pendiente)
        var q = registrar("d6-export-q");   // no acepta
        var admin = registrar("d6-admin");
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE user_id = ?", admin.id());
        var tokenAdmin = token(admin.email());
        reloj.ahora = TRAS_CI2;
        assertEquals(201, aceptar(p, "PRUEBA-CI2").getStatus());
        for (var c : List.of(p, q))
            for (var lunes : List.of(LocalDate.of(2027, 2, 22), LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 8)))
                jdbc.update("INSERT INTO weekly_user_metrics (user_id, plan_id, week_number, week_start_date,"
                        + " week_end_date, has_active_plan, calculation_version, weighted_adherence_pct)"
                        + " VALUES (?, NULL, ?, ?, ?, TRUE, 'MVP-1.8', 80.00)", c.id(),
                        (int) java.time.temporal.ChronoUnit.WEEKS.between(LocalDate.of(2027, 2, 22), lunes) + 1,
                        lunes, lunes.plusDays(6));

        var r = http().perform(get("/api/v1/admin/exports/weekly-metrics").header("Authorization", "Bearer "
                + tokenAdmin)).andReturn().getResponse();
        assertEquals(200, r.getStatus(), r.getContentAsString());
        assertEquals("IGNORE", r.getHeader("X-Kora-Reconsent-Pending-Week"));
        var csv = r.getContentAsString().lines().toList();
        var cab = List.of(csv.get(0).split(","));
        assertEquals(List.of("primary_analysis_eligible", "consent_version_at_week", "reconsent_pending"),
                cab.subList(cab.size() - 3, cab.size()), "las columnas nuevas, al final");
        String codigoP = jdbc.queryForObject("SELECT participant_code FROM users WHERE user_id = ?", String.class, p.id());
        String codigoQ = jdbc.queryForObject("SELECT participant_code FROM users WHERE user_id = ?", String.class, q.id());
        assertEquals(List.of("PRUEBA-CI1/false/true", "PRUEBA-CI2/true/true", "PRUEBA-CI2/false/true"),
                semanas(csv, cab, codigoP));
        assertEquals(List.of("PRUEBA-CI1/false/true", "PRUEBA-CI1/true/true", "PRUEBA-CI1/true/true"),
                semanas(csv, cab, codigoQ));

        // FLAG (la opcion que el comite podria elegir): las semanas pendientes dejan de ser elegibles.
        var flag = new SemanasDeInvestigacion("FLAG", "FLAG", documentos);
        var elegibles = jdbc.queryForList("SELECT m.week_start_date::text FROM weekly_user_metrics m JOIN users u"
                + " ON u.user_id = m.user_id WHERE m.user_id = ? AND " + flag.elegible()
                + " ORDER BY m.week_start_date", String.class, q.id());
        assertEquals(List.of("2027-02-22"), elegibles);
        var excluir = new SemanasDeInvestigacion("FLAG", "EXCLUDE", documentos);
        assertEquals(List.of("2027-02-22", "2027-03-08"), jdbc.queryForList("SELECT m.week_start_date::text"
                + " FROM weekly_user_metrics m JOIN users u ON u.user_id = m.user_id WHERE m.user_id = ?"
                + excluir.condicionRegistros() + " ORDER BY m.week_start_date", String.class, p.id()));
    }

    // =======================================================================

    private static List<String> semanas(List<String> csv, List<String> cab, String codigo) {
        int v = cab.indexOf("consent_version_at_week"), pend = cab.indexOf("reconsent_pending"),
                eleg = cab.indexOf("primary_analysis_eligible");
        return csv.stream().filter(l -> l.startsWith(codigo + ",")).map(l -> l.split(",", -1))
                .map(f -> f[v] + "/" + f[pend] + "/" + f[eleg]).toList();
    }

    /** Lanza las tareas a la vez; devuelve el resultado o la excepcion de cada una, en orden. */
    private static List<Object> enParalelo(List<Callable<Object>> tareas) throws Exception {
        var pool = Executors.newFixedThreadPool(tareas.size());
        var salida = new CountDownLatch(1);
        try {
            var futuros = new ArrayList<Future<Object>>();
            for (var t : tareas) futuros.add(pool.submit(() -> {
                salida.await();
                try {
                    return t.call();
                } catch (Exception e) {
                    return e;
                }
            }));
            salida.countDown();
            var r = new ArrayList<Object>();
            for (var f : futuros) r.add(f.get(60, TimeUnit.SECONDS));
            return r;
        } finally {
            pool.shutdownNow();
        }
    }
}
