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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
        String email = "retirada" + SEC.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6)
                + "@pruebas.invalid";
        var r = http.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s","firstName":"Sintetico","lastName":"Retirada",
                 "timezone":"America/Lima","acceptsStudyParticipation":%s}""".formatted(email, CLAVE, participa)))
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
        var c = cuenta(true);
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
