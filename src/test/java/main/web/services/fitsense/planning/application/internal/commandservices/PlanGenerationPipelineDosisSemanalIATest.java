package main.web.services.fitsense.planning.application.internal.commandservices;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import main.web.services.fitsense.configuration.domain.model.valueobjects.PrescriptionParams;
import main.web.services.fitsense.planning.domain.exceptions.InvalidPlanDraftException;
import main.web.services.fitsense.planning.domain.model.valueobjects.*;
import main.web.services.fitsense.planning.domain.services.AceptacionCalidadSesionIA.Modo;
import main.web.services.fitsense.planning.domain.services.AceptacionDosisSemanalIA;
import main.web.services.fitsense.planning.domain.services.PlanDraftNormalizer;
import main.web.services.fitsense.planning.domain.services.PlanDraftValidator;
import main.web.services.fitsense.planning.domain.services.TrainingPlanGenerator;
import main.web.services.fitsense.planning.infrastructure.generation.ai.AiRetryFeedback;
import main.web.services.fitsense.planning.infrastructure.generation.ai.AirCircuitBreaker;
import main.web.services.fitsense.planning.infrastructure.generation.ai.ReplicateTrainingPlanGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * V29 en el pipeline: la dosis semanal objetivo de la propuesta de la IA, exigida solo si el testigo (el borrador del
 * motor de reglas validado) la alcanza, con el mecanismo de reintentos de siempre. Por omision OFF.
 */
class PlanGenerationPipelineDosisSemanalIATest {

    private static final long USUARIO = 7L;
    private static final LocalDate LUNES = LocalDate.of(2026, 10, 12);

    private ReplicateTrainingPlanGenerator ia;
    private TrainingPlanGenerator reglas;
    private PlanDraftValidator validador;
    private PlanDraftNormalizer normalizador;
    private AirCircuitBreaker breaker;
    private ListAppender<ILoggingEvent> logs;
    private ch.qos.logback.classic.Logger logger;

    @BeforeEach
    void montar() {
        ia = mock(ReplicateTrainingPlanGenerator.class);
        reglas = mock(TrainingPlanGenerator.class);
        validador = mock(PlanDraftValidator.class);
        normalizador = mock(PlanDraftNormalizer.class);
        breaker = new AirCircuitBreaker();
        when(ia.isEnabled()).thenReturn(true);
        when(normalizador.normalize(any(), any())).thenAnswer(
                inv -> new PlanDraftNormalizer.Result(inv.getArgument(0), List.of()));
        when(reglas.generate(any(), anyList())).thenReturn(completa(GenerationSource.RULE_ENGINE));

        logger = ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger(PlanGenerationPipeline.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        logger.setLevel(Level.INFO);
    }

    @AfterEach
    void soltar() {
        logger.detachAppender(logs);
    }

    private PlanGenerationPipeline pipeline(Modo v28, Modo v29) {
        return new PlanGenerationPipeline(ia, reglas, validador, normalizador, breaker, Clock.systemUTC(),
                PlanGenerationPipeline.PRESUPUESTO_POR_OMISION_S,
                PlanGenerationPipeline.MINIMO_POR_INTENTO_POR_OMISION_S, false, v28, v29);
    }

    private PlanGenerationPipeline pipeline(Modo v29) {
        return pipeline(Modo.OFF, v29);
    }

    private List<String> mensajes(Level nivel) {
        return logs.list.stream().filter(e -> e.getLevel() == nivel).map(ILoggingEvent::getFormattedMessage).toList();
    }

    private void respondeIA(PlanDraft primera, PlanDraft... siguientes) {
        when(ia.requestOutput(any(), any(), anyInt())).thenReturn("{}");
        when(ia.toDraft(anyString())).thenReturn(primera, siguientes);
    }

    private List<AiRetryFeedback> feedbacks(int veces) {
        var c = ArgumentCaptor.forClass(AiRetryFeedback.class);
        verify(ia, times(veces)).requestOutput(any(), c.capture(), anyInt());
        return c.getAllValues();
    }

    @Test
    @DisplayName("OFF (por omision): nada cambia; ni se evalua ni se calcula el testigo")
    void offNoCambiaNada() {
        respondeIA(corta());
        var r = pipeline(Modo.OFF).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
        verify(reglas, never()).generate(any(), anyList());
        assertTrue(mensajes(Level.WARN).stream().noneMatch(m -> m.startsWith("DOSIS_SEMANAL_IA")));
    }

    @Test
    @DisplayName("el constructor de Spring: valor mal escrito = OFF con WARN; sin valor = OFF")
    void constructorDeSpring() {
        var p = new PlanGenerationPipeline(ia, reglas, validador, normalizador, 0, 40, false, "OFF", "ENFORCED");
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.contains("weekly-dose tiene un valor no reconocido")));
        respondeIA(corta());
        assertEquals(1, p.run(contexto(), 30).attempts());
        var q = new PlanGenerationPipeline(ia, reglas, validador, normalizador, 0, 40, false, "OFF");
        assertEquals(1, q.run(contexto(), 30).attempts());
        verify(reglas, never()).generate(any(), anyList());
    }

    @Test
    @DisplayName("OBSERVE: no rechaza; registra los grupos exigibles y calcula el testigo una sola vez")
    void observeSoloRegistra() {
        respondeIA(corta());
        var r = pipeline(Modo.OBSERVE).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.startsWith("DOSIS_SEMANAL_IA")
                && m.contains("modo=OBSERVE") && m.contains("exigibles=[chest]") && m.contains("(no rechaza)")),
                mensajes(Level.WARN).toString());
        verify(reglas, times(1)).generate(any(), eq(List.of()));
    }

    @Test
    @DisplayName("ENFORCE: rechaza lo factible, el reintento lleva el motivo V29 y la corregida se publica")
    void enforceRechazaYAceptaLaCorregida() {
        respondeIA(corta(), completa(GenerationSource.AI));
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(2, r.attempts());
        var fb = feedbacks(2).get(1).rejectionProblems();
        assertTrue(fb.stream().anyMatch(p -> p.startsWith("V29: el grupo chest suma 4")), fb.toString());
        assertEquals(0, breaker.fallosSeguidos(), "un rechazo de dosis no es una caida del proveedor");
        verify(reglas, times(1)).generate(any(), anyList());
    }

    @Test
    @DisplayName("ENFORCE: si la IA nunca corrige, tras 3 intentos publica el motor de reglas (testigo calculado 1 vez)")
    void enforceSinCorreccionVaAReglas() {
        respondeIA(corta(), corta(), corta());
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(GenerationSource.RULE_ENGINE, r.draft().source());
        verify(ia, times(3)).requestOutput(any(), any(), anyInt());
        // 1 testigo (sin motivos) + 1 respaldo (con los motivos acumulados)
        verify(reglas, times(1)).generate(any(), eq(List.of()));
        verify(reglas, times(2)).generate(any(), anyList());
    }

    @Test
    @DisplayName("ENFORCE: si el testigo no pasa el validador no hay prueba de factibilidad y no se rechaza")
    void enforceSinTestigoNoRechaza() {
        respondeIA(corta());
        doThrow(new InvalidPlanDraftException(List.of("V4: el testigo no cabe")))
                .when(validador).validate(argThat(d -> d != null && d.source() == GenerationSource.RULE_ENGINE),
                        any(), anyInt());
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
        assertTrue(mensajes(Level.INFO).stream().anyMatch(m -> m.contains("sin testigo")));
    }

    @Test
    @DisplayName("ENFORCE: lo que el testigo tampoco alcanza no se exige")
    void enforceNoFactibleNoRechaza() {
        when(reglas.generate(any(), anyList())).thenReturn(corta(GenerationSource.RULE_ENGINE));
        respondeIA(corta());
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.contains("no_factibles=[chest]")
                && m.contains("(no rechaza)")));
    }

    @Test
    @DisplayName("ENFORCE: una propuesta que no se puede evaluar se rechaza (fallo cerrado)")
    void enforceFalloCerrado() {
        var conHueco = new ArrayList<PlanDraft.DraftExercise>(List.of(fuerza(1L, 2)));
        conHueco.add(null);
        var rota = new PlanDraft(GenerationSource.AI, "modelo", "plan", null, "prueba",
                List.of(new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH 1", 45, conHueco)));
        respondeIA(rota, completa(GenerationSource.AI));
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(2, r.attempts());
        assertTrue(feedbacks(2).get(1).rejectionProblems().contains(AceptacionDosisSemanalIA.MOTIVO_NO_VERIFICABLE));
    }

    @Test
    @DisplayName("ENFORCE con V28 y V29: los motivos de ambos y del validador viajan juntos en un solo rechazo")
    void enforceJuntaMotivos() {
        // 1 sesion con 2 ejercicios y 4 series: INSUFICIENTE (V28) y chest 4 < 6 (V29).
        var insuficiente = plan(GenerationSource.AI,
                new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH 1", 45,
                        new ArrayList<>(List.of(fuerza(1L, 2), fuerza(2L, 2)))));
        respondeIA(insuficiente, completa(GenerationSource.AI));
        doThrow(new InvalidPlanDraftException(List.of("V4: algo del validador")))
                .doNothing()
                .when(validador).validate(argThat(d -> d != null && d.source() == GenerationSource.AI), any(), anyInt());
        pipeline(Modo.ENFORCE, Modo.ENFORCE).run(contexto(), 30);
        var motivos = feedbacks(2).get(1).rejectionProblems();
        assertTrue(motivos.contains("V4: algo del validador"), motivos.toString());
        assertTrue(motivos.stream().anyMatch(p -> p.startsWith("V28: ")), motivos.toString());
        assertTrue(motivos.stream().anyMatch(p -> p.startsWith("V29: ")), motivos.toString());
    }

    @Test
    @DisplayName("ENFORCE con una orden de reduccion: no aplica, ni se calcula el testigo")
    void enforceReduccionNoAplica() {
        respondeIA(corta());
        var reduccion = new PlanAdjustment(List.of(AdjustmentType.REDUCE_VOLUME), null, null, null,
                -20.0, 0.0, null, null, null, "dolor", null, null, List.of());
        var r = pipeline(Modo.ENFORCE).run(contexto(reduccion), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
        verify(reglas, never()).generate(any(), anyList());
    }

    // ------------------------------------------------------------------ datos

    private static CandidateExercise ej(long id) {
        return new CandidateExercise(id, "ejercicio " + id, "chest", "body weight", 1,
                PrescriptionType.SETS_REPS, null, "HORIZONTAL_PUSH");
    }

    private static PlanGenerationContext contexto() {
        return contexto(PlanAdjustment.none());
    }

    /** GAIN_MUSCLE BEGINNER en casa: chest con objetivo de 6 series/semana. */
    private static PlanGenerationContext contexto(PlanAdjustment ajuste) {
        return new PlanGenerationContext(USUARIO, (short) 1, LUNES, LUNES.plusDays(6), perfil(), ajuste, null,
                List.of(ej(1L), ej(2L), ej(3L), ej(4L)), SafetyProfile.none(), (PrescriptionParams) null)
                .conPolitica(PlanningPolicy.REV2);
    }

    private static PlanningProfile perfil() {
        return new PlanningProfile(USUARIO, 30, "MALE", new BigDecimal("175.0"),
                new BigDecimal("72.0"), new BigDecimal("75.0"), "BEGINNER",
                "GAIN_MUSCLE", null, null,
                "HOME", 2, List.of((short) 1, (short) 3), 45,
                List.of("body weight"), List.of(), SafetyProfile.Declaradas.sinLimitaciones());
    }

    private static PlanDraft.DraftExercise fuerza(long id, int series) {
        return new PlanDraft.DraftExercise(id, PrescriptionType.SETS_REPS, (short) series, (short) 10,
                null, null, (short) 60, null);
    }

    /** 2 sesiones de 3 ejercicios y 6 series (no INSUFICIENTES para V28): chest 12 en la semana (objetivo 6, techo 12). */
    private static PlanDraft completa(GenerationSource origen) {
        return plan(origen,
                new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH 1", 45,
                        new ArrayList<>(List.of(fuerza(1L, 2), fuerza(2L, 2), fuerza(3L, 2)))),
                new PlanDraft.DraftWorkout(LUNES.plusDays(2), WorkoutFocus.PUSH, "PUSH 2", 45,
                        new ArrayList<>(List.of(fuerza(1L, 2), fuerza(2L, 2), fuerza(4L, 2)))));
    }

    /** chest 4 series en la semana (objetivo 6). */
    private static PlanDraft corta() {
        return corta(GenerationSource.AI);
    }

    private static PlanDraft corta(GenerationSource origen) {
        return plan(origen,
                new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH 1", 45,
                        new ArrayList<>(List.of(fuerza(1L, 2)))),
                new PlanDraft.DraftWorkout(LUNES.plusDays(2), WorkoutFocus.PUSH, "PUSH 2", 45,
                        new ArrayList<>(List.of(fuerza(2L, 2)))));
    }

    private static PlanDraft plan(GenerationSource origen, PlanDraft.DraftWorkout... sesiones) {
        return new PlanDraft(origen, origen == GenerationSource.AI ? "modelo" : null, "plan de prueba", null,
                "prueba", List.of(sesiones));
    }
}
