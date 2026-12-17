package main.web.services.fitsense.planning.application.internal.commandservices;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import main.web.services.fitsense.configuration.domain.model.valueobjects.PrescriptionParams;
import main.web.services.fitsense.planning.domain.exceptions.InvalidPlanDraftException;
import main.web.services.fitsense.planning.domain.model.valueobjects.*;
import main.web.services.fitsense.planning.domain.services.AceptacionCalidadSesionIA;
import main.web.services.fitsense.planning.domain.services.AceptacionCalidadSesionIA.Modo;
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
 * V28 en el pipeline: el criterio de calidad de sesion (CalidadDosis) como criterio de ACEPTACION de la propuesta de la
 * IA, con el mecanismo de reintentos de siempre. Por omision OFF: nada cambia hasta validarlo.
 */
class PlanGenerationPipelineCalidadSesionIATest {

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
        when(reglas.generate(any(), anyList())).thenReturn(completo(GenerationSource.RULE_ENGINE));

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

    private PlanGenerationPipeline pipeline(Modo modo) {
        return new PlanGenerationPipeline(ia, reglas, validador, normalizador, breaker, Clock.systemUTC(),
                PlanGenerationPipeline.PRESUPUESTO_POR_OMISION_S,
                PlanGenerationPipeline.MINIMO_POR_INTENTO_POR_OMISION_S, false, modo);
    }

    private List<String> mensajes(Level nivel) {
        return logs.list.stream().filter(e -> e.getLevel() == nivel).map(ILoggingEvent::getFormattedMessage).toList();
    }

    @SuppressWarnings("unchecked")
    private void respondeIA(PlanDraft primera, PlanDraft... siguientes) {
        when(ia.requestOutput(any(), any(), anyInt())).thenReturn("{}");
        when(ia.toDraft(anyString())).thenReturn(primera, siguientes);
    }

    private List<AiRetryFeedback> feedbacks(int veces) {
        var c = ArgumentCaptor.forClass(AiRetryFeedback.class);
        verify(ia, times(veces)).requestOutput(any(), c.capture(), anyInt());
        return c.getAllValues();
    }

    // ------------------------------------------------------------------ ENFORCE

    @Test
    @DisplayName("ENFORCE: la sesion INSUFICIENTE se rechaza, el reintento lleva el motivo V28 y la corregida se publica")
    void enforceRechazaYAceptaLaCorregida() {
        respondeIA(insuficiente(), completo(GenerationSource.AI));

        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);

        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(2, r.attempts());
        var fb = feedbacks(2);
        assertTrue(fb.get(0) == null || fb.get(0).rejectionProblems().isEmpty(), "el primer intento no lleva correccion");
        assertTrue(fb.get(1).rejectionProblems().stream().anyMatch(p -> p.startsWith("V28: ")),
                "la correccion se pide con el reintento existente: " + fb.get(1).rejectionProblems());
        assertEquals(0, breaker.fallosSeguidos(), "un rechazo de calidad no es una caida del proveedor");
    }

    @Test
    @DisplayName("ENFORCE: si la IA nunca corrige, tras los 3 intentos publica el motor de reglas (no la propuesta)")
    void enforceSinCorreccionVaAReglas() {
        respondeIA(insuficiente(), insuficiente(), insuficiente());

        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);

        assertEquals(GenerationSource.RULE_ENGINE, r.draft().source());
        verify(ia, times(3)).requestOutput(any(), any(), anyInt());
        verify(reglas).generate(any(), anyList());
        assertEquals(0, breaker.fallosSeguidos());
    }

    @Test
    @DisplayName("ENFORCE: los motivos del validador y los de V28 viajan juntos en un solo rechazo")
    void enforceJuntaMotivos() {
        respondeIA(insuficiente(), completo(GenerationSource.AI));
        doThrow(new InvalidPlanDraftException(List.of("V4: algo del validador")))
                .doNothing()
                .when(validador).validate(any(), any(), anyInt());

        pipeline(Modo.ENFORCE).run(contexto(), 30);

        var motivos = feedbacks(2).get(1).rejectionProblems();
        assertTrue(motivos.contains("V4: algo del validador"), motivos.toString());
        assertTrue(motivos.stream().anyMatch(p -> p.startsWith("V28: ")), motivos.toString());
    }

    @Test
    @DisplayName("ENFORCE: los validadores existentes se siguen llamando en cada intento")
    void enforceMantieneLosValidadores() {
        respondeIA(insuficiente(), completo(GenerationSource.AI));
        pipeline(Modo.ENFORCE).run(contexto(), 30);
        verify(validador, atLeast(2)).validate(any(), any(), anyInt());
    }

    @Test
    @DisplayName("ENFORCE: una propuesta completa se acepta a la primera")
    void enforceAceptaLaCompleta() {
        respondeIA(completo(GenerationSource.AI));
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
    }

    @Test
    @DisplayName("ENFORCE: con una orden de reduccion la sesion corta se acepta (el volumen manda)")
    void enforceRespetaLaReduccion() {
        respondeIA(insuficiente());
        var reduccion = new PlanAdjustment(List.of(AdjustmentType.REDUCE_DURATION), null, null, null,
                0.0, 0.0, null, null, 20, "falta de tiempo", null, null, List.of());
        var r = pipeline(Modo.ENFORCE).run(contexto(reduccion, catalogo()), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
    }

    @Test
    @DisplayName("ENFORCE: si el conjunto elegible no da 3 de trabajo para el enfoque, se acepta y se registra exenta")
    void enforceExencionDeDisponibilidad() {
        respondeIA(insuficiente());
        var r = pipeline(Modo.ENFORCE).run(contexto(PlanAdjustment.none(),
                List.of(ej(1L, "HORIZONTAL_PUSH"), ej(2L, "HORIZONTAL_PUSH"))), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertTrue(mensajes(Level.INFO).stream().anyMatch(m -> m.startsWith("CALIDAD_SESION_IA")
                && m.contains("DISPONIBILIDAD")));
    }

    // ------------------------------------------------------- fallo cerrado (ENFORCE)

    /** Una propuesta sobre la que el criterio falla por dentro (simulado: leer sus sesiones lanza). */
    private static PlanDraft queHaceFallarElCriterio() {
        var d = spy(insuficiente());
        doThrow(new IllegalStateException("fallo interno simulado")).when(d).workouts();
        return d;
    }

    @Test
    @DisplayName("ENFORCE: un error interno de V28 RECHAZA (no acepta en silencio) y el reintento corrige")
    void enforceErrorInternoRechaza() {
        respondeIA(queHaceFallarElCriterio(), completo(GenerationSource.AI));

        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);

        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(2, r.attempts(), "la propuesta no verificada no se publico");
        assertTrue(feedbacks(2).get(1).rejectionProblems().contains(AceptacionCalidadSesionIA.MOTIVO_NO_VERIFICABLE));
        assertTrue(mensajes(Level.ERROR).stream().anyMatch(m -> m.startsWith("CALIDAD_SESION_IA")
                && m.contains("error interno")));
        assertEquals(0, breaker.fallosSeguidos(), "no es una caida del proveedor");
    }

    @Test
    @DisplayName("ENFORCE: si V28 falla en todos los intentos, publica el motor de reglas, nunca la propuesta")
    void enforceErrorInternoPersistenteVaAReglas() {
        respondeIA(queHaceFallarElCriterio(), queHaceFallarElCriterio(), queHaceFallarElCriterio());

        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);

        assertEquals(GenerationSource.RULE_ENGINE, r.draft().source());
        verify(ia, times(3)).requestOutput(any(), any(), anyInt());
        verify(reglas).generate(any(), anyList());
    }

    @Test
    @DisplayName("ENFORCE: una propuesta no evaluable se rechaza aunque el validador la deje pasar")
    void enforceNoEvaluableRechaza() {
        var conHueco = new ArrayList<PlanDraft.DraftExercise>(List.of(fuerza(1L), fuerza(2L)));
        conHueco.add(null);
        var rota = new PlanDraft(GenerationSource.AI, "modelo", "plan de prueba", null, "prueba",
                List.of(new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH - Sesion 1", 45, conHueco)));
        respondeIA(rota, completo(GenerationSource.AI));

        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);

        assertEquals(2, r.attempts());
        assertTrue(feedbacks(2).get(1).rejectionProblems().contains(AceptacionCalidadSesionIA.MOTIVO_NO_VERIFICABLE));
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.contains("no_verificable=BORRADOR_MALFORMADO")
                && m.contains("(rechaza)")));
    }

    @Test
    @DisplayName("ENFORCE: con < 3 elegibles pero uno sin usar, NO hay exencion: se pide anadirlo")
    void enforceDisponibilidadParcialNoExime() {
        respondeIA(plan(GenerationSource.AI, fuerza(1L)), completoDe2());
        var r = pipeline(Modo.ENFORCE).run(contexto(PlanAdjustment.none(),
                List.of(ej(1L, "HORIZONTAL_PUSH"), ej(2L, "HORIZONTAL_PUSH"))), 30);
        assertEquals(2, r.attempts());
        assertTrue(feedbacks(2).get(1).rejectionProblems().stream().anyMatch(p -> p.startsWith("V28: ")));
    }

    private static PlanDraft completoDe2() {
        return plan(GenerationSource.AI, fuerza(1L), fuerza(2L));
    }

    @Test
    @DisplayName("OBSERVE: un error interno solo se registra (no rechaza), como todo en OBSERVE")
    void observeErrorInternoNoRechaza() {
        var conHueco = new ArrayList<PlanDraft.DraftExercise>(List.of(fuerza(1L), fuerza(2L)));
        conHueco.add(null);
        var rota = new PlanDraft(GenerationSource.AI, "modelo", "plan de prueba", null, "prueba",
                List.of(new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH - Sesion 1", 45, conHueco)));
        respondeIA(rota);
        var r = pipeline(Modo.OBSERVE).run(contexto(), 30);
        assertEquals(1, r.attempts());
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.contains("no_verificable=BORRADOR_MALFORMADO")
                && m.contains("(no rechaza)")));
    }

    @Test
    @DisplayName("un valor de modo mal escrito es OFF y se avisa con un WARN al arrancar")
    void modoMalEscritoAvisa() {
        var p = new PlanGenerationPipeline(ia, reglas, validador, normalizador, 0, 40, false, "ENFORCED");
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.contains("valor no reconocido")));
        respondeIA(insuficiente());
        assertEquals(1, p.run(contexto(), 30).attempts());
    }

    // ------------------------------------------------------------- OBSERVE y OFF

    @Test
    @DisplayName("OBSERVE: no rechaza, pero deja un WARN con cuantas sesiones habria rechazado")
    void observeSoloRegistra() {
        respondeIA(insuficiente());
        var r = pipeline(Modo.OBSERVE).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
        assertTrue(mensajes(Level.WARN).stream().anyMatch(m -> m.startsWith("CALIDAD_SESION_IA")
                && m.contains("modo=OBSERVE") && m.contains("insuficientes=1")));
    }

    @Test
    @DisplayName("OFF (por omision): exactamente el comportamiento anterior, sin evaluar ni registrar")
    void offNoCambiaNada() {
        respondeIA(insuficiente());
        var r = pipeline(Modo.OFF).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
        assertEquals(1, r.attempts());
        assertTrue(logs.list.stream().noneMatch(e -> e.getFormattedMessage().startsWith("CALIDAD_SESION_IA")));
    }

    @Test
    @DisplayName("los constructores de prueba anteriores siguen en OFF")
    void constructoresAnterioresEnOff() {
        respondeIA(insuficiente());
        var r = new PlanGenerationPipeline(ia, reglas, validador, normalizador, breaker).run(contexto(), 30);
        assertEquals(GenerationSource.AI, r.draft().source());
    }

    @Test
    @DisplayName("el motor de reglas no pasa por V28: con la IA apagada su plan se publica igual en ENFORCE")
    void reglasNoSeEvaluan() {
        when(ia.isEnabled()).thenReturn(false);
        when(reglas.generate(any(), anyList())).thenReturn(insuficienteDe(GenerationSource.RULE_ENGINE));
        var r = pipeline(Modo.ENFORCE).run(contexto(), 30);
        assertEquals(GenerationSource.RULE_ENGINE, r.draft().source());
        assertTrue(logs.list.stream().noneMatch(e -> e.getFormattedMessage().startsWith("CALIDAD_SESION_IA")));
    }

    // ----------------------------------------------------------------- fixtures

    private static CandidateExercise ej(long id, String patron) {
        return new CandidateExercise(id, "ejercicio " + id, "chest", "body weight", 1,
                PrescriptionType.SETS_REPS, null, patron);
    }

    private static List<CandidateExercise> catalogo() {
        return List.of(ej(1L, "HORIZONTAL_PUSH"), ej(2L, "HORIZONTAL_PUSH"), ej(3L, "HORIZONTAL_PUSH"),
                ej(4L, "HORIZONTAL_PUSH"));
    }

    private static PlanGenerationContext contexto() {
        return contexto(PlanAdjustment.none(), catalogo());
    }

    private static PlanGenerationContext contexto(PlanAdjustment ajuste, List<CandidateExercise> elegibles) {
        return new PlanGenerationContext(USUARIO, (short) 1, LUNES, LUNES.plusDays(6),
                perfil(), ajuste, null, elegibles, SafetyProfile.none(), (PrescriptionParams) null)
                .conPolitica(PlanningPolicy.REV2);
    }

    private static PlanningProfile perfil() {
        return new PlanningProfile(USUARIO, 30, "MALE", new BigDecimal("175.0"),
                new BigDecimal("72.0"), new BigDecimal("75.0"), "BEGINNER",
                "GAIN_MUSCLE", null, null,
                "HOME", 2, List.of((short) 1, (short) 3), 45,
                List.of("body weight"), List.of(), SafetyProfile.Declaradas.sinLimitaciones());
    }

    private static PlanDraft.DraftExercise fuerza(long id) {
        return new PlanDraft.DraftExercise(id, PrescriptionType.SETS_REPS, (short) 2, (short) 10,
                null, null, (short) 60, null);
    }

    /** El caso QINS: 2 ejercicios de trabajo, 4 series. */
    private static PlanDraft insuficiente() {
        return insuficienteDe(GenerationSource.AI);
    }

    private static PlanDraft insuficienteDe(GenerationSource origen) {
        return plan(origen, fuerza(1L), fuerza(2L));
    }

    private static PlanDraft completo(GenerationSource origen) {
        return plan(origen, fuerza(1L), fuerza(2L), fuerza(3L));
    }

    private static PlanDraft plan(GenerationSource origen, PlanDraft.DraftExercise... ejercicios) {
        return new PlanDraft(origen, origen == GenerationSource.AI ? "modelo" : null, "plan de prueba", null, "prueba",
                List.of(new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "PUSH - Sesion 1", 45,
                        new ArrayList<>(List.of(ejercicios)))));
    }
}
