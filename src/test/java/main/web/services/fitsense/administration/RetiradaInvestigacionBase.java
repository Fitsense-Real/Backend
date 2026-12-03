package main.web.services.fitsense.administration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import main.web.services.fitsense.RelojPruebas;
import main.web.services.fitsense.orchestration.application.internal.WeeklyCycleService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Apoyo de las pruebas de retirada e investigacion: cuentas SINTETICAS por la API real, semanas de actividad con
 * cierre semanal, exportacion como administrador y una semana medida artificial posterior a la retirada.
 */
abstract class RetiradaInvestigacionBase {

    static final String CLAVE = "Clave-de-prueba-123";
    static final AtomicInteger SEC = new AtomicInteger();
    static final ObjectMapper JSON = new ObjectMapper();
    static final List<String> GYM = List.of("dumbbell", "barbell", "cable", "leverage machine", "bench", "band");

    /** El vencimiento del minuto 30 no debe interferir con estas semanas (R2). */
    @MockitoBean main.web.services.fitsense.planning.infrastructure.scheduling.OverdueWorkoutScheduler vencidas;

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate jdbc;
    @Autowired WeeklyCycleService ciclo;
    MockMvc http;

    record Cuenta(long userId, String email, String token) {}

    record Semanas(Cuenta cuenta, long planVigente, LocalDate semanaVigente) {}

    @BeforeEach
    void http() {
        http = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    MvcResult como(Cuenta c, MockHttpServletRequestBuilder p) throws Exception {
        return http.perform(p.header("Authorization", "Bearer " + c.token())).andReturn();
    }

    JsonNode ok(Cuenta c, MockHttpServletRequestBuilder p) throws Exception {
        var r = como(c, p);
        assertEquals(2, r.getResponse().getStatus() / 100, p + " -> " + r.getResponse().getContentAsString());
        String cuerpo = r.getResponse().getContentAsString();
        return cuerpo.isBlank() ? null : JSON.readTree(cuerpo);
    }

    int login(String email) throws Exception {
        return http.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, CLAVE))).andReturn()
                .getResponse().getStatus();
    }

    Cuenta cuenta(boolean participa) throws Exception {
        return cuenta(participa, "America/Lima");
    }

    Cuenta cuenta(boolean participa, String zona) throws Exception {
        String email = "retirada" + SEC.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6)
                + "@pruebas.invalid";
        var r = http.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s","firstName":"Sintetico","lastName":"Retirada",
                 "timezone":"%s","acceptsStudyParticipation":%s}""".formatted(email, CLAVE, zona, participa)))
                .andReturn();
        assertEquals(201, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        String res = http.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, CLAVE))).andReturn()
                .getResponse().getContentAsString();
        Matcher m = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"").matcher(res);
        assertTrue(m.find(), res);
        return new Cuenta(jdbc.queryForObject("SELECT user_id FROM users WHERE email = ?", Long.class, email), email,
                m.group(1));
    }

    Cuenta admin() throws Exception {
        var a = cuenta(false);
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE user_id = ?", a.userId());
        return a;
    }

    String codigo(Cuenta c) {
        return jdbc.queryForObject("SELECT participant_code FROM users WHERE user_id = ?", String.class, c.userId());
    }

    void perfil(Cuenta c) throws Exception {
        ok(c, post("/api/v1/users/me/profile").contentType(MediaType.APPLICATION_JSON).content("""
                {"birthDate":"1990-01-01","biologicalSex":"FEMALE","heightCm":165,"currentWeightKg":68,
                 "fitnessLevel":"INTERMEDIATE","goalType":"GAIN_MUSCLE","goalText":"texto sintetico",
                 "trainingLocation":"GYM","daysPerWeek":3,"availableDays":[1,3,5],"sessionMinutes":45,
                 "equipmentCodes":%s,"blockedExerciseIds":[],"healthNotes":"nota sintetica",
                 "allowHighImpact":true,"allowFloorExercises":true,"allowKneelingExercises":true,
                 "allowHangingExercises":true,"allowOverheadExercises":true}""".formatted(JSON.writeValueAsString(GYM))));
    }

    void entrenar(Cuenta c, JsonNode workout) throws Exception {
        var sesion = ok(c, post("/api/v1/workouts/{id}/start", workout.get("plannedWorkoutId").asLong()));
        long sid = sesion.get("sessionId") != null ? sesion.get("sessionId").asLong() : sesion.get("id").asLong();
        for (var e : workout.get("exercises")) {
            if (e.hasNonNull("safetyBlockReason")) {
                ok(c, put("/api/v1/sessions/{s}/exercises/{pe}", sid, e.get("plannedExerciseId").asLong())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actualSets\":0,\"skipReason\":\"PAIN_OR_DISCOMFORT\"}"));
                continue;
            }
            boolean duracion = "DURATION".equals(e.get("prescriptionType").asText());
            int series = e.get("plannedSets").isNull() ? 1 : e.get("plannedSets").asInt();
            String cuerpo = duracion
                    ? "{\"actualSets\":%d,\"actualDurationSeconds\":%d}".formatted(series,
                    series * e.get("plannedDurationSeconds").asInt())
                    : "{\"actualSets\":%d,\"actualRepsTotal\":%d}".formatted(series, series * e.get("plannedReps").asInt());
            ok(c, put("/api/v1/sessions/{s}/exercises/{pe}", sid, e.get("plannedExerciseId").asLong())
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
        }
        ok(c, post("/api/v1/sessions/{s}/finish", sid).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sessionRpe\":6,\"satisfaction\":4,\"activeMinutes\":40}"));
    }

    /** N semanas: en cada una se entrenan todas las sesiones salvo la primera, y el cierre mide y publica la siguiente. */
    Semanas conSemanas(int semanas) throws Exception {
        return conSemanas(semanas, "America/Lima");
    }

    Semanas conSemanas(int semanas, String zona) throws Exception {
        var c = cuenta(true, zona);
        perfil(c);
        var r = como(c, post("/api/v1/users/me/plan/generate"));
        assertEquals(201, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        var plan = JSON.readTree(r.getResponse().getContentAsString());
        long planId = plan.get("planId").asLong();
        LocalDate semana = LocalDate.parse(plan.get("weekStartDate").asText());
        for (int s = 0; s < semanas; s++) {
            RelojPruebas.abrirVentanaDeEjecucion(jdbc, c.userId());
            var sesiones = new ArrayList<JsonNode>();
            ok(c, get("/api/v1/users/me/plan/{id}", planId)).get("workouts").forEach(sesiones::add);
            for (int i = 1; i < sesiones.size(); i++) entrenar(c, sesiones.get(i));
            var siguiente = ciclo.runFor(c.userId(), semana, semana.plusWeeks(1));
            assertTrue(siguiente.isPresent(), "el cierre publica la semana " + (s + 2));
            planId = siguiente.get();
            semana = semana.plusWeeks(1);
        }
        return new Semanas(c, planId, semana);
    }

    /** Entrena una sesion del plan vigente (la segunda, para no chocar con la primera). */
    void entrenarUnaDelPlan(Cuenta c, long planId) throws Exception {
        RelojPruebas.abrirVentanaDeEjecucion(jdbc, c.userId());
        var w = ok(c, get("/api/v1/users/me/plan/{id}", planId)).get("workouts").get(1);
        entrenar(c, w);
    }

    /** Se retira por la API real y fija la hora de la retirada (las semanas del arnes son futuras). */
    void retirarA(Cuenta c, OffsetDateTime hora) throws Exception {
        ok(c, post("/api/v1/users/me/withdraw"));
        jdbc.update("UPDATE users SET withdrawn_at = ? WHERE user_id = ?", hora, c.userId());
    }

    /** Entrena por la API real el entrenamiento {@code indice} del plan y fija la hora real de inicio de la sesion. */
    long entrenarA(Cuenta c, long planId, int indice, OffsetDateTime inicio) throws Exception {
        RelojPruebas.abrirVentanaDeEjecucion(jdbc, c.userId());
        entrenar(c, ok(c, get("/api/v1/users/me/plan/{id}", planId)).get("workouts").get(indice));
        long sid = jdbc.queryForObject("SELECT max(session_id) FROM workout_sessions WHERE user_id = ?", Long.class,
                c.userId());
        jdbc.update("UPDATE workout_sessions SET started_at = ?, ended_at = ? WHERE session_id = ?", inicio,
                inicio.plusMinutes(40), sid);
        return sid;
    }

    /** Plan anterior de la cuenta (por semana), para entrenar tarde un entrenamiento de otra semana. */
    long planDeLaSemana(Cuenta c, LocalDate semana) {
        return jdbc.queryForObject("SELECT max(plan_id) FROM weekly_training_plans WHERE user_id = ? AND"
                + " week_start_date = ? AND status <> 'REPLACED'", Long.class, c.userId(), semana);
    }

    /** Fila del CSV como mapa columna -> valor. */
    static Map<String, String> fila(List<String> csv, String[] f) {
        var cab = csv.get(0).split(",");
        var m = new HashMap<String, String>();
        for (int i = 0; i < cab.length; i++) m.put(cab[i], f[i]);
        return m;
    }

    /** Las filas de una cuenta, por semana, para la evidencia y las comprobaciones. */
    static Map<String, Map<String, String>> porSemana(List<String> csv, String codigo) {
        var r = new TreeMap<String, Map<String, String>>();
        filasDe(csv, codigo).forEach(f -> r.put(fila(csv, f).get("week_start_date"), fila(csv, f)));
        return r;
    }

    static void evidencia(String escenario, List<String> csv, String codigo) {
        porSemana(csv, codigo).forEach((semana, f) -> System.out.println("EVIDENCIA_RETIRADA " + escenario + " "
                + codigo + " semana=" + semana + " withdrawal_date=" + f.get("withdrawal_date") + " withdrawal_week="
                + f.get("withdrawal_week") + " post_withdrawal_sessions=" + f.get("post_withdrawal_sessions")
                + " primary_analysis_eligible=" + f.get("primary_analysis_eligible") + " weighted_adherence_pct="
                + f.get("weighted_adherence_pct")));
    }

    /** El valor exportado es el MEDIDO por el cierre, sin recalculo, ni ceros, ni prorrateo (formula intacta). */
    void valorMedidoIntacto(Cuenta c, Map<String, String> fila) {
        var bd = jdbc.queryForObject("SELECT weighted_adherence_pct FROM weekly_user_metrics WHERE user_id = ? AND"
                + " week_start_date = ?", BigDecimal.class, c.userId(), LocalDate.parse(fila.get("week_start_date")));
        assertEquals(bd == null ? "" : bd.toPlainString(), fila.get("weighted_adherence_pct"));
    }

    static BigDecimal num(String v) {
        return v == null || v.isEmpty() ? null : new BigDecimal(v);
    }

    static BigDecimal num(JsonNode n) {
        return n == null || n.isNull() ? null : new BigDecimal(n.asText());
    }

    static BigDecimal media(List<BigDecimal> v) {
        if (v.isEmpty()) return null;
        return v.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(v.size()), 20, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
    }

    static void mismoNumero(BigDecimal esperado, BigDecimal real, String que) {
        if (esperado == null || real == null) assertEquals(esperado, real, que);
        else assertEquals(0, esperado.compareTo(real), que + ": " + esperado + " vs " + real);
    }

    /**
     * EXPORTACION FRENTE A ANALITICA, sobre toda la base en este momento: los indicadores agregados (resumen,
     * distribucion, tendencias, segmentos, ultima semana del listado) salen EXACTAMENTE de las filas exportadas con
     * {@code primary_analysis_eligible=true}, y el detalle por participante muestra las mismas filas y marcas que la
     * exportacion. Devuelve el numero de semanas elegibles.
     */
    int exportacionYAnaliticaCoinciden(Cuenta admin) throws Exception {
        var csv = exportar(admin);
        var filas = csv.subList(1, csv.size()).stream().map(l -> fila(csv, l.split(",", -1))).toList();
        var elegibles = filas.stream().filter(f -> "true".equals(f.get("primary_analysis_eligible"))).toList();
        var adh = elegibles.stream().map(f -> num(f.get("weighted_adherence_pct"))).filter(x -> x != null).toList();
        var codigos = new HashSet<String>();
        elegibles.forEach(f -> codigos.add(f.get("participant_code")));

        var resumen = ok(admin, get("/api/v1/admin/analytics/overview"));
        assertEquals(elegibles.size(), resumen.get("measurement").get("weeksMeasured").asInt(), "resumen: semanas");
        assertEquals(codigos.size(), resumen.get("measurement").get("participantsMeasured").asInt(),
                "resumen: participantes");
        assertEquals(adh.size(), resumen.get("measurement").get("weeksWithAdherence").asInt());
        mismoNumero(media(adh), num(resumen.get("officialAdherence").get("meanPct")), "resumen: media");

        var dist = ok(admin, get("/api/v1/admin/analytics/adherence")).get("indicators").get(0);
        assertEquals("weighted_adherence_pct", dist.get("column").asText());
        assertEquals(adh.size(), dist.get("weeks").asInt(), "distribucion (graficas): semanas");
        mismoNumero(media(adh), num(dist.get("meanPct")), "distribucion: media");

        var porSemana = new TreeMap<String, List<Map<String, String>>>();
        elegibles.forEach(f -> porSemana.computeIfAbsent(f.get("week_start_date"), k -> new ArrayList<>()).add(f));
        var tendencias = ok(admin, get("/api/v1/admin/analytics/adherence/trends")).get("weeks");
        assertEquals(porSemana.size(), tendencias.size(), "tendencias: las mismas semanas");
        for (var t : tendencias) {
            var g = porSemana.get(t.get("weekStartDate").asText());
            assertNotNull(g, "tendencias: semana sin filas elegibles " + t.get("weekStartDate"));
            assertEquals(g.size(), t.get("participantsMeasured").asInt(), "tendencias: participantes");
            mismoNumero(media(g.stream().map(f -> num(f.get("weighted_adherence_pct"))).filter(x -> x != null)
                    .toList()), num(t.get("meanOfficialAdherencePct")), "tendencias: media " + t.get("weekStartDate"));
        }

        var segmentos = ok(admin, get("/api/v1/admin/analytics/segments").param("by", "GOAL_TYPE")).get("segments");
        int enSegmentos = 0;
        for (var sg : segmentos) enSegmentos += sg.get("participants").asInt();
        assertEquals(codigos.size(), enSegmentos, "segmentos: participantes (un objetivo por persona)");
        if (segmentos.size() == 1)
            mismoNumero(media(adh), num(segmentos.get(0).get("meanOfficialAdherencePct")), "segmentos: media");

        var lista = ok(admin, get("/api/v1/admin/participants").param("size", "200")).get("items");
        var ultima = new HashMap<String, Map<String, String>>();
        elegibles.forEach(f -> ultima.merge(f.get("participant_code"), f,
                (a, b) -> a.get("week_start_date").compareTo(b.get("week_start_date")) >= 0 ? a : b));
        var detalleRevisado = new HashSet<String>();
        for (var x : lista) {
            if (x.get("participantCode").isNull() || !"USER".equals(rol(x.get("participantId").asLong()))) continue;
            String cod = x.get("participantCode").asText();
            var u = ultima.get(cod);
            assertEquals(u == null ? null : u.get("week_start_date"),
                    x.get("lastWeekStartDate").isNull() ? null : x.get("lastWeekStartDate").asText(),
                    "listado: ultima semana valida de " + cod);
            if (u != null) mismoNumero(num(u.get("weighted_adherence_pct")), num(x.get("lastOfficialAdherencePct")),
                    "listado: adherencia de " + cod);

            if (!"NOT_PARTICIPANT".equals(x.get("studyStatus").asText()) && detalleRevisado.add(cod)) {
                var semanas = ok(admin, get("/api/v1/admin/participants/{id}/adherence", x.get("participantId")
                        .asLong())).get("weeks");
                var mias = filas.stream().filter(f -> cod.equals(f.get("participant_code"))).toList();
                assertEquals(mias.size(), semanas.size(), "detalle: mismas semanas que la exportacion de " + cod);
                for (int i = 0; i < mias.size(); i++) {
                    var f = mias.get(i);
                    var w = semanas.get(i);
                    assertEquals(f.get("week_start_date"), w.get("weekStartDate").asText());
                    assertEquals(f.get("withdrawal_week"), w.get("withdrawalWeek").asText(), "detalle: marca");
                    assertEquals(f.get("post_withdrawal_sessions"), w.get("postWithdrawalSessions").asText());
                    assertEquals(f.get("primary_analysis_eligible"), w.get("primaryAnalysisEligible").asText());
                    mismoNumero(num(f.get("weighted_adherence_pct")), num(w.get("officialAdherencePct")),
                            "detalle: adherencia");
                }
            }
        }
        System.out.println("EVIDENCIA_COMPARACION filasExportadas=" + filas.size() + " elegibles=" + elegibles.size()
                + " participantes=" + codigos.size() + " media=" + media(adh) + " semanasTendencia=" + porSemana.size());
        return elegibles.size();
    }

    String rol(long userId) {
        return jdbc.queryForObject("SELECT role FROM users WHERE user_id = ?", String.class, userId);
    }

    List<String> exportar(Cuenta admin) throws Exception {
        var r = como(admin, get("/api/v1/admin/exports/weekly-metrics"));
        assertEquals(200, r.getResponse().getStatus());
        return r.getResponse().getContentAsString().lines().toList();
    }

    MvcResult exportacion(Cuenta admin) throws Exception {
        return como(admin, get("/api/v1/admin/exports/weekly-metrics"));
    }

    static List<String[]> filasDe(List<String> csv, String codigo) {
        return csv.stream().filter(l -> l.startsWith(codigo + ",")).map(l -> l.split(",", -1)).toList();
    }

    static int columna(List<String> csv, String nombre) {
        return List.of(csv.get(0).split(",")).indexOf(nombre);
    }

    /**
     * Simula una semana medida POSTERIOR a la retirada (hoy el ciclo no la produce, pero la regla debe garantizar que
     * nunca llegue a los resultados): copia la ultima semana medida una semana mas tarde.
     */
    void semanaMedidaPosterior(Cuenta c) {
        jdbc.update("""
                INSERT INTO weekly_user_metrics OVERRIDING SYSTEM VALUE
                SELECT (jsonb_populate_record(NULL::weekly_user_metrics, to_jsonb(m) || jsonb_build_object(
                        'weekly_metric_id', (SELECT max(weekly_metric_id) + 1000 FROM weekly_user_metrics),
                        'week_number', m.week_number + 1,
                        'week_start_date', m.week_start_date + 7,
                        'week_end_date', m.week_end_date + 7,
                        'plan_id', NULL))).*
                  FROM weekly_user_metrics m
                 WHERE m.user_id = ? ORDER BY m.week_start_date DESC LIMIT 1
                """, c.userId());
    }

    int semanasMedidas(Cuenta c) {
        return jdbc.queryForObject("SELECT count(*) FROM weekly_user_metrics WHERE user_id = ?", Integer.class,
                c.userId());
    }
}
