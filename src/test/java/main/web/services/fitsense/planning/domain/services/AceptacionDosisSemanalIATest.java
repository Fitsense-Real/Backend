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

import static org.junit.jupiter.api.Assertions.*;

/**
 * V29 · dosis semanal objetivo de la propuesta de la IA, solo si es factible. Reutiliza {@link CalidadDosis} y
 * {@link DosisSemanalPolicy} sin cambiar ninguna cifra: estas pruebas fijan que exige exactamente los grupos bajo
 * objetivo que el TESTIGO (motor de reglas validado) alcanza, nunca mas que el objetivo, y que respeta las mismas
 * excepciones que V28.
 */
class AceptacionDosisSemanalIATest {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 12);
    private static final SessionDurationEstimator ESTIMADOR = new SessionDurationEstimator();

    private static CandidateExercise empuje(long id) {
        return new CandidateExercise(id, "empuje " + id, "chest", "body weight", 1,
                PrescriptionType.SETS_REPS, null, "HORIZONTAL_PUSH");
    }

    private static CandidateExercise cardio(long id) {
        return new CandidateExercise(id, "marcha " + id, "upper legs", "body weight", 1,
                PrescriptionType.DURATION, null, "LOCOMOTION_CARDIO");
    }

    private static final List<CandidateExercise> CATALOGO = List.of(
            empuje(1), empuje(2), empuje(3), empuje(4), cardio(20), cardio(21));

    private static PlanningProfile perfil(String objetivo) {
        return new PlanningProfile(1L, 30, "MALE", new BigDecimal("175.0"),
                new BigDecimal("72.0"), new BigDecimal("75.0"), "BEGINNER",
                objetivo, null, null,
                "HOME", 2, List.of((short) 1, (short) 3), 45,
                List.of("body weight"), List.of(), SafetyProfile.Declaradas.sinLimitaciones());
    }

    private static PlanGenerationContext ctx(String objetivo, PlanningPolicy politica, PlanAdjustment ajuste) {
        return new PlanGenerationContext(1L, (short) 1, LUNES, LUNES.plusDays(6), perfil(objetivo), ajuste, null,
                CATALOGO, SafetyProfile.none(), (PrescriptionParams) null).conPolitica(politica);
    }

    /** GAIN_MUSCLE BEGINNER: objetivo de chest 6 series/semana; techos 6 por sesion y 12 por semana. */
    private static PlanGenerationContext musculo() {
        return ctx("GAIN_MUSCLE", PlanningPolicy.REV2, PlanAdjustment.none());
    }

    private static PlanDraft.DraftExercise fuerza(long id, int series) {
        return new PlanDraft.DraftExercise(id, PrescriptionType.SETS_REPS, (short) series, (short) 10,
                null, null, (short) 60, null);
    }

    private static PlanDraft.DraftExercise tiempo(long id, int series, int segundos) {
        return new PlanDraft.DraftExercise(id, PrescriptionType.DURATION, (short) series, null,
                segundos, null, (short) 30, null);
    }

    private static PlanDraft.DraftWorkout sesion(int dia, WorkoutFocus foco, PlanDraft.DraftExercise... ejercicios) {
        return new PlanDraft.DraftWorkout(LUNES.plusDays(dia), foco, foco + " " + dia, 45,
                new ArrayList<>(List.of(ejercicios)));
    }

    private static PlanDraft plan(GenerationSource origen, PlanDraft.DraftWorkout... sesiones) {
        return new PlanDraft(origen, origen == GenerationSource.AI ? "modelo" : null, "plan", null, "prueba",
                List.of(sesiones));
    }

    /** Propuesta de la IA con 4 series de chest en la semana (objetivo 6). */
    private static PlanDraft iaCorta() {
        return plan(GenerationSource.AI, sesion(0, WorkoutFocus.PUSH, fuerza(1, 2)),
                sesion(2, WorkoutFocus.PUSH, fuerza(2, 2)));
    }

    /** Testigo del motor de reglas con 6 series de chest (alcanza el objetivo). */
    private static PlanDraft testigoCompleto() {
        return plan(GenerationSource.RULE_ENGINE, sesion(0, WorkoutFocus.PUSH, fuerza(1, 3)),
                sesion(2, WorkoutFocus.PUSH, fuerza(2, 3)));
    }

    private static AceptacionDosisSemanalIA.Evaluacion evaluar(PlanDraft d, PlanGenerationContext c, PlanDraft t) {
        return AceptacionDosisSemanalIA.evaluar(d, c, ESTIMADOR, t);
    }

    @Test
    @DisplayName("grupo bajo objetivo y el testigo lo alcanza: V29 exige llegar al objetivo, ni una serie mas")
    void exigeLoFactible() {
        var e = evaluar(iaCorta(), musculo(), testigoCompleto());
        assertTrue(e.rechaza());
        assertEquals(List.of("chest"), e.exigibles());
        assertEquals(List.of(), e.noFactibles());
        var m = e.problemas().get(0);
        assertTrue(m.startsWith("V29: el grupo chest suma 4 series directas en la semana y su objetivo semanal es 6"), m);
        assertTrue(m.contains("hasta llegar a 6 series en la semana"), "pide el objetivo, no mas: " + m);
        assertTrue(m.contains("No pases de 6 series del grupo por sesion ni de 12 por semana"), m);
        assertTrue(m.contains("constraints.max_colocaciones_dia") && m.contains("minutos de la sesion"), m);
        assertTrue(m.contains("no quites trabajo de otros grupos"), m);
    }

    @Test
    @DisplayName("lo que el testigo tampoco alcanza no es exigible: se informa y no rechaza")
    void noFactibleNoSeExige() {
        var testigoCorto = plan(GenerationSource.RULE_ENGINE, sesion(0, WorkoutFocus.PUSH, fuerza(1, 2)),
                sesion(2, WorkoutFocus.PUSH, fuerza(2, 3)));
        var e = evaluar(iaCorta(), musculo(), testigoCorto);
        assertFalse(e.rechaza());
        assertEquals(List.of("chest"), e.noFactibles());
        assertNull(e.noAplica());
    }

    @Test
    @DisplayName("sin testigo no hay prueba de factibilidad: no se exige nada (y se pide buscarlo)")
    void sinTestigo() {
        var e = evaluar(iaCorta(), musculo(), null);
        assertFalse(e.rechaza());
        assertEquals(AceptacionDosisSemanalIA.SIN_TESTIGO, e.noAplica());
    }

    @Test
    @DisplayName("una propuesta que ya alcanza el objetivo pasa sin testigo")
    void enObjetivo() {
        var e = evaluar(testigoCompleto(), musculo(), null);
        assertFalse(e.rechaza());
        assertNull(e.noAplica());
        assertNull(e.noEvaluable());
    }

    @Test
    @DisplayName("el grupo que ninguna sesion admite (division) no se exige: lo aparta CalidadDosis")
    void divisionNoSeExige() {
        // upper legs tiene material (cardio) pero PUSH no lo admite: no evaluable por la division, ni bajo objetivo.
        var e = evaluar(testigoCompleto(), musculo(), null);
        assertFalse(e.exigibles().contains("upper legs"));
        assertFalse(e.rechaza());
    }

    @Test
    @DisplayName("aerobico bajo objetivo (LOSE_WEIGHT principiante, 45 min) y el testigo lo alcanza: V29 lo exige")
    void aerobicoFactible() {
        var c = ctx("LOSE_WEIGHT", PlanningPolicy.REV2, PlanAdjustment.none());
        var ia = plan(GenerationSource.AI,
                sesion(0, WorkoutFocus.FULL_BODY, fuerza(1, 2), tiempo(20, 3, 60)),
                sesion(2, WorkoutFocus.FULL_BODY, fuerza(2, 2), tiempo(21, 3, 60)));
        var testigo = plan(GenerationSource.RULE_ENGINE,
                sesion(0, WorkoutFocus.FULL_BODY, fuerza(1, 2), tiempo(20, 3, 480)),
                sesion(2, WorkoutFocus.FULL_BODY, fuerza(2, 2), tiempo(21, 3, 480)));
        var e = evaluar(ia, c, testigo);
        assertTrue(e.exigibles().contains("aerobico"), e.toString());
        var m = e.problemas().stream().filter(p -> p.contains("aerobico")).findFirst().orElseThrow();
        assertTrue(m.contains("suma 6 minutos de trabajo aerobico") && m.contains("su objetivo es 45"), m);
        assertTrue(m.contains("hasta 45 minutos de trabajo en la semana"), m);
        assertTrue(m.contains("sin quitar el trabajo de fuerza"), m);

        var testigoCorto = plan(GenerationSource.RULE_ENGINE,
                sesion(0, WorkoutFocus.FULL_BODY, fuerza(1, 2), tiempo(20, 3, 60)),
                sesion(2, WorkoutFocus.FULL_BODY, fuerza(2, 2), tiempo(21, 3, 60)));
        var e2 = evaluar(ia, c, testigoCorto);
        assertTrue(e2.noFactibles().contains("aerobico"));
        assertFalse(e2.exigibles().contains("aerobico"));
    }

    @Test
    @DisplayName("una politica sin dosis objetivo (la historica) no aplica")
    void politicaHistorica() {
        var e = evaluar(iaCorta(), ctx("GAIN_MUSCLE", PlanningPolicy.HISTORICA, PlanAdjustment.none()),
                testigoCompleto());
        assertEquals("POLITICA_SIN_DOSIS_OBJETIVO", e.noAplica());
        assertFalse(e.rechaza());
    }

    @Test
    @DisplayName("con una orden de reduccion o una adaptacion justificada no aplica (las mismas excepciones que V28)")
    void ordenesDeReduccionNoAplican() {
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
            var e = evaluar(iaCorta(), ctx("GAIN_MUSCLE", PlanningPolicy.REV2, a), testigoCompleto());
            assertEquals("ORDEN_DE_REDUCCION", e.noAplica(), a.toString());
            assertFalse(e.rechaza(), a.toString());
            assertEquals(AceptacionCalidadSesionIA.ordenDeReduccion(a), true, a.toString());
        }
    }

    @Test
    @DisplayName("una semana de progresion (NONE, sin reduccion) SE evalua")
    void progresionSeEvalua() {
        var progresion = new PlanAdjustment(List.of(AdjustmentType.NONE), null, null, null,
                10.0, 5.0, null, null, null, "progresion", null, null, List.of());
        var e = evaluar(iaCorta(), ctx("GAIN_MUSCLE", PlanningPolicy.REV2, progresion), testigoCompleto());
        assertNull(e.noAplica());
        assertTrue(e.rechaza());
    }

    @Test
    @DisplayName("lo que no se puede evaluar NO es una excepcion: noEvaluable (ENFORCE rechaza)")
    void malFormado() {
        var rota = new PlanDraft.DraftWorkout(LUNES, WorkoutFocus.PUSH, "rota", 45, null);
        assertEquals("BORRADOR_MALFORMADO",
                evaluar(plan(GenerationSource.AI, rota), musculo(), testigoCompleto()).noEvaluable());
        var conHueco = sesion(0, WorkoutFocus.PUSH, fuerza(1, 2));
        conHueco.exercises().add(null);
        assertEquals("BORRADOR_MALFORMADO",
                evaluar(plan(GenerationSource.AI, conHueco), musculo(), testigoCompleto()).noEvaluable());
        assertEquals("SIN_DATOS", evaluar(null, musculo(), testigoCompleto()).noEvaluable());
    }

    @Test
    @DisplayName("un modo ausente o mal escrito es OFF")
    void modo() {
        assertEquals(AceptacionCalidadSesionIA.Modo.OFF, AceptacionDosisSemanalIA.parse(null));
        assertEquals(AceptacionCalidadSesionIA.Modo.OFF, AceptacionDosisSemanalIA.parse("ENFORCED"));
        assertEquals(AceptacionCalidadSesionIA.Modo.ENFORCE, AceptacionDosisSemanalIA.parse(" enforce "));
    }
}
