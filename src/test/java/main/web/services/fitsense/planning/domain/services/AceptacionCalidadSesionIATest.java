package main.web.services.fitsense.planning.domain.services;

import main.web.services.fitsense.configuration.domain.model.valueobjects.PrescriptionParams;
import main.web.services.fitsense.planning.domain.model.valueobjects.*;
import main.web.services.fitsense.shared.domain.model.valueobjects.TipoIntervencion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V28 · criterio tecnico de aceptacion de las propuestas de la IA. Reutiliza {@link CalidadDosis}: estas pruebas fijan
 * que rechaza exactamente lo que CalidadDosis clasifica como INSUFICIENTE, salvo las excepciones autorizadas, y que no
 * se puede pasar inflando series. Las cifras (3 y 6) son un criterio tecnico, no una prescripcion profesional.
 */
class AceptacionCalidadSesionIATest {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 12);
    private static final SessionDurationEstimator ESTIMADOR = new SessionDurationEstimator();

    // Trabajo del enfoque PUSH (chest), movilidad y cardio.
    private static CandidateExercise empuje(long id) {
        return new CandidateExercise(id, "empuje " + id, "chest", "body weight", 1,
                PrescriptionType.SETS_REPS, null, "HORIZONTAL_PUSH");
    }

    private static CandidateExercise movilidad(long id) {
        return new CandidateExercise(id, "movilidad " + id, "chest", "body weight", 1,
                PrescriptionType.DURATION, null, "MOBILITY");
    }

    private static CandidateExercise cardio(long id) {
        return new CandidateExercise(id, "marcha " + id, "upper legs", "body weight", 1,
                PrescriptionType.DURATION, null, "LOCOMOTION_CARDIO");
    }

    private static PlanningProfile perfil() {
        return new PlanningProfile(1L, 30, "MALE", new BigDecimal("175.0"),
                new BigDecimal("72.0"), new BigDecimal("75.0"), "BEGINNER",
                "GAIN_MUSCLE", null, null,
                "HOME", 2, List.of((short) 1, (short) 3), 45,
                List.of("body weight"), List.of(), SafetyProfile.Declaradas.sinLimitaciones());
    }

    private static PlanGenerationContext ctx(PlanningPolicy politica, PlanAdjustment ajuste,
                                             List<CandidateExercise> elegibles) {
        return new PlanGenerationContext(1L, (short) 1, LUNES, LUNES.plusDays(6), perfil(), ajuste, null,
                elegibles, SafetyProfile.none(), (PrescriptionParams) null).conPolitica(politica);
    }

    private static PlanGenerationContext rev2(List<CandidateExercise> elegibles) {
        return ctx(PlanningPolicy.REV2, PlanAdjustment.none(), elegibles);
    }

    private static final List<CandidateExercise> CATALOGO = List.of(
            empuje(1), empuje(2), empuje(3), empuje(4), movilidad(10), cardio(20));

    private static PlanDraft.DraftExercise fuerza(long id, int series) {
        return new PlanDraft.DraftExercise(id, PrescriptionType.SETS_REPS, (short) series, (short) 10,
                null, null, (short) 60, null);
    }

    private static PlanDraft.DraftExercise tiempo(long id, int series) {
        return new PlanDraft.DraftExercise(id, PrescriptionType.DURATION, (short) series, null,
                60, null, (short) 30, null);
    }

    private static PlanDraft.DraftWorkout sesion(int dia, WorkoutFocus foco, PlanDraft.DraftExercise... ejercicios) {
        return new PlanDraft.DraftWorkout(LUNES.plusDays(dia), foco, foco + " " + dia, 45,
                new ArrayList<>(List.of(ejercicios)));
    }

    private static PlanDraft plan(PlanDraft.DraftWorkout... sesiones) {
        return new PlanDraft(GenerationSource.AI, "modelo", "plan", null, "prueba", List.of(sesiones));
    }

    private static AceptacionCalidadSesionIA.Evaluacion evaluar(PlanDraft d, PlanGenerationContext c) {
        return AceptacionCalidadSesionIA.evaluar(d, c, ESTIMADOR);
    }

    // ------------------------------------------------------------------ rechazo

    @Test
    @DisplayName("2 ejercicios de trabajo y 4 series (el caso QINS): V28, con la correccion que pide")
    void dosEjerciciosCuatroSeriesSeRechaza() {
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2))), rev2(CATALOGO));

        assertNull(e.noAplica());
        assertTrue(e.rechaza());
        assertEquals(1, e.problemas().size());
        var m = e.problemas().get(0);
        assertTrue(m.startsWith("V28: "), m);
        assertTrue(m.contains("tiene 2 ejercicios de trabajo y 4 series efectivas"), m);
        assertTrue(m.contains("minimo tecnico de calidad"), m);
        assertTrue(m.contains("Anade un ejercicio de trabajo del enfoque PUSH"), m);
        assertTrue(m.contains("No subas series ni repeticiones"), "no puede invitar a inflar el volumen: " + m);
    }

    @Test
    @DisplayName("NO se pasa inflando series: 2 ejercicios con 5 series cada uno siguen siendo INSUFICIENTE")
    void inflarSeriesNoBasta() {
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 5), fuerza(2, 5))), rev2(CATALOGO));
        assertTrue(e.rechaza(), "el minimo de ejercicios no se alcanza subiendo series");
    }

    @Test
    @DisplayName("movilidad no cuenta como trabajo: 2 de fuerza + 1 de movilidad se rechaza")
    void movilidadNoCuenta() {
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2), tiempo(10, 2))),
                rev2(CATALOGO));
        assertTrue(e.rechaza());
        assertTrue(e.problemas().get(0).contains("tiene 2 ejercicios de trabajo y 4 series efectivas"));
    }

    @Test
    @DisplayName("3 ejercicios de trabajo y 6 series: se acepta (COMPLETA o CORTA_RAZONABLE no se rechazan)")
    void tresYSeisSeAcepta() {
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2), fuerza(3, 2))),
                rev2(CATALOGO));
        assertNull(e.noAplica());
        assertFalse(e.rechaza());
        assertTrue(e.exentas().isEmpty());
    }

    @Test
    @DisplayName("3 ejercicios con 5 series no llegan a 6 efectivas: se rechaza")
    void tresEjerciciosCincoSeries() {
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2), fuerza(3, 1))),
                rev2(CATALOGO));
        assertTrue(e.rechaza());
    }

    @Test
    @DisplayName("un motivo por sesion insuficiente, y exactamente las que CalidadDosis clasifica INSUFICIENTE")
    void coincideConCalidadDosis() {
        var d = plan(
                sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2)),
                sesion(2, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2), fuerza(3, 2)),
                sesion(4, WorkoutFocus.PUSH, fuerza(1, 3), tiempo(20, 2)));
        var c = rev2(CATALOGO);

        @SuppressWarnings("unchecked")
        var clases = (List<Map<String, Object>>) CalidadDosis.evaluar(c, d.workouts(), ESTIMADOR).get("sesiones");
        long insuficientes = clases.stream().filter(x -> "INSUFICIENTE".equals(x.get("clase"))).count();

        var e = evaluar(d, c);
        assertEquals(insuficientes, e.problemas().size());
        assertEquals(2, e.problemas().size());
        assertTrue(e.problemas().get(0).contains(LUNES.toString()));
        assertTrue(e.problemas().get(1).contains(LUNES.plusDays(4).toString()));
    }

    // ---------------------------------------------------------------- no aplica

    @Test
    @DisplayName("con una politica con piso de V20 (la historica) no aplica: ahi decide V20")
    void politicaHistoricaNoAplica() {
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2))),
                ctx(PlanningPolicy.HISTORICA, PlanAdjustment.none(), CATALOGO));
        assertEquals("POLITICA_CON_PISO_V20", e.noAplica());
        assertFalse(e.rechaza());
    }

    @Test
    @DisplayName("PLAN-REV-2.0 mantiene V20 desactivado: el criterio no lo toca")
    void rev2SinPisoV20() {
        assertFalse(PlanningPolicy.REV2.pisoV20());
        assertTrue(PlanningPolicy.HISTORICA.pisoV20());
    }

    @Test
    @DisplayName("con una orden de reduccion (tipo, volumen, minutos o dias forzados, adaptacion) no aplica")
    void ordenesDeReduccionNoAplican() {
        var d = plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2)));
        var ajustes = List.of(
                new PlanAdjustment(List.of(AdjustmentType.REDUCE_VOLUME), null, null, null,
                        -20.0, 0.0, null, null, null, "dolor", null, null, List.of()),
                new PlanAdjustment(List.of(AdjustmentType.NONE), 40, 35, 45,
                        -20.0, 0.0, null, null, null, null, null, null, List.of()),
                new PlanAdjustment(List.of(AdjustmentType.NONE), null, null, null,
                        0.0, 0.0, null, null, 20, null, null, null, List.of()),
                new PlanAdjustment(List.of(AdjustmentType.NONE), null, null, null,
                        0.0, 0.0, null, 2, null, null, null, null, List.of()),
                new PlanAdjustment(List.of(AdjustmentType.NONE), null, null, null,
                        0.0, 0.0, null, null, null, null, null, null,
                        List.of(new PlanAdjustment.TargetedSession(99L, TipoIntervencion.values()[0]))));
        for (var a : ajustes) {
            var e = evaluar(d, ctx(PlanningPolicy.REV2, a, CATALOGO));
            assertEquals("ORDEN_DE_REDUCCION", e.noAplica(), a.toString());
            assertFalse(e.rechaza(), a.toString());
        }
    }

    @Test
    @DisplayName("lo que no se puede evaluar NO es una excepcion: noEvaluable (ENFORCE rechaza), nunca noAplica")
    void malFormadoNoEsExcepcion() {
        var rota = new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "rota", 45, null);
        var e = evaluar(plan(rota), rev2(CATALOGO));
        assertEquals("BORRADOR_MALFORMADO", e.noEvaluable());
        assertNull(e.noAplica());

        var conHueco = sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2));
        conHueco.exercises().add(null);
        assertEquals("BORRADOR_MALFORMADO", evaluar(plan(conHueco), rev2(CATALOGO)).noEvaluable());

        var sesiones = new ArrayList<PlanDraft.DraftWorkout>();
        sesiones.add(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2)));
        sesiones.add(null);
        var conSesionNula = new PlanDraft(GenerationSource.AI, "modelo", "plan", null, "prueba", sesiones);
        assertEquals("BORRADOR_MALFORMADO", evaluar(conSesionNula, rev2(CATALOGO)).noEvaluable(),
                "una sesion nula no puede ocultar la insuficiente que la acompana");

        var sinDatos = AceptacionCalidadSesionIA.evaluar(null, rev2(CATALOGO), ESTIMADOR);
        assertEquals("SIN_DATOS", sinDatos.noEvaluable());
        assertNull(sinDatos.noAplica());
    }

    @Test
    @DisplayName("una semana de progresion (NONE, sin minutos ni dias forzados) SE evalua: no es una reduccion")
    void progresionSeEvalua() {
        var d = plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2)));
        var progresion = new PlanAdjustment(List.of(AdjustmentType.NONE), null, null, null,
                10.0, 5.0, null, null, null, "progresion", null, null, List.of());
        var e = evaluar(d, ctx(PlanningPolicy.REV2, progresion, CATALOGO));
        assertNull(e.noAplica());
        assertTrue(e.rechaza());

        var volumenAlAlza = new PlanAdjustment(List.of(AdjustmentType.NONE), 50, 45, 55,
                10.0, 0.0, null, null, null, null, null, null, List.of());
        var e2 = evaluar(d, ctx(PlanningPolicy.REV2, volumenAlAlza, CATALOGO));
        assertNull(e2.noAplica(), "un volumen objetivo al alza no es una reduccion");
        assertTrue(e2.rechaza());

        var soloDificultad = new PlanAdjustment(List.of(AdjustmentType.NONE), null, null, null,
                0.0, 0.0, 3, null, null, null, null, null, List.of());
        assertTrue(evaluar(d, ctx(PlanningPolicy.REV2, soloDificultad, CATALOGO)).rechaza(),
                "un techo de dificultad sin orden de reduccion no exime");
    }

    // ------------------------------------------------- excepcion de disponibilidad

    @Test
    @DisplayName("seguridad, dolor, restricciones o material dejan < 3 de trabajo para el enfoque: exenta, no rechaza")
    void disponibilidadInsuficienteExime() {
        // El conjunto elegible ya viene filtrado por seguridad, dolor y material: solo quedan 2 de empuje.
        var elegibles = List.of(empuje(1), empuje(2), movilidad(10));
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2))), rev2(elegibles));

        assertFalse(e.rechaza(), "no puede pedir lo que el conjunto elegible no permite");
        assertEquals(1, e.exentas().size());
        assertTrue(e.exentas().get(0).contains("DISPONIBILIDAD"));
        assertEquals(2, CalidadDosis.trabajoElegible(rev2(elegibles), WorkoutFocus.PUSH));
    }

    @Test
    @DisplayName("con < 3 elegibles pero alguno SIN USAR no esta exenta: puede anadirlo sin inflar series")
    void disponibilidadSinUsarTodoNoExime() {
        var elegibles = List.of(empuje(1), empuje(2), movilidad(10));
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 3), movilidad10())), rev2(elegibles));
        assertTrue(e.rechaza(), "queda el ejercicio 2 elegible y sin usar");
        assertTrue(e.exentas().isEmpty());
    }

    private static PlanDraft.DraftExercise movilidad10() {
        return tiempo(10, 1);
    }

    @Test
    @DisplayName("el cardio elegible cuenta en cualquier enfoque: con 2 de empuje + 1 de cardio NO esta exenta")
    void cardioCuentaParaLaDisponibilidad() {
        var elegibles = List.of(empuje(1), empuje(2), cardio(20));
        assertEquals(3, CalidadDosis.trabajoElegible(rev2(elegibles), WorkoutFocus.PUSH));
        var e = evaluar(plan(sesion(0, WorkoutFocus.PUSH, fuerza(1, 2), fuerza(2, 2))), rev2(elegibles));
        assertTrue(e.rechaza());
    }

    @Test
    @DisplayName("la disponibilidad se mide por enfoque: el trabajo de otras zonas no cuenta")
    void disponibilidadPorEnfoque() {
        var piernas = new CandidateExercise(30L, "sentadilla", "upper legs", "body weight", 1,
                PrescriptionType.SETS_REPS, null, "SQUAT");
        var elegibles = List.of(empuje(1), empuje(2), piernas);
        assertEquals(2, CalidadDosis.trabajoElegible(rev2(elegibles), WorkoutFocus.PUSH));
        assertEquals(3, CalidadDosis.trabajoElegible(rev2(elegibles), WorkoutFocus.FULL_BODY));
    }

    // --------------------------------------------------------------------- modo

    @Test
    @DisplayName("modo: ausente o mal escrito es OFF (ante la duda no rechaza)")
    void modoPorOmision() {
        assertEquals(AceptacionCalidadSesionIA.Modo.OFF, AceptacionCalidadSesionIA.Modo.parse(null));
        assertEquals(AceptacionCalidadSesionIA.Modo.OFF, AceptacionCalidadSesionIA.Modo.parse(""));
        assertEquals(AceptacionCalidadSesionIA.Modo.OFF, AceptacionCalidadSesionIA.Modo.parse("enforced"));
        assertEquals(AceptacionCalidadSesionIA.Modo.OBSERVE, AceptacionCalidadSesionIA.Modo.parse(" observe "));
        assertEquals(AceptacionCalidadSesionIA.Modo.ENFORCE, AceptacionCalidadSesionIA.Modo.parse("ENFORCE"));
    }
}
