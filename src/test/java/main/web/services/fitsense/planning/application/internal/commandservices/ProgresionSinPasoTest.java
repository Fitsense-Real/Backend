package main.web.services.fitsense.planning.application.internal.commandservices;

import main.web.services.fitsense.planning.domain.model.entities.PlannedWorkout;
import main.web.services.fitsense.planning.domain.model.valueobjects.*;
import main.web.services.fitsense.planning.domain.model.valueobjects.ProgresionSinPaso.MotivoEjercicio;
import main.web.services.fitsense.planning.domain.model.valueobjects.ProgresionSinPaso.MotivoSesion;
import main.web.services.fitsense.planning.domain.services.SessionDurationEstimator;
import main.web.services.fitsense.shared.infrastructure.json.JsonSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * V32 · registro de las progresiones sin paso (oraculo v1.5, PROPUESTA_BACKEND_REGISTRO_PROGRESION_BLOQUEADA).
 * El registro se anota a la vez que los candidatos y no cambia ninguno: aqui se comprueba que cada motivo sale
 * de su condicion minima y que los candidatos son los mismos con y sin diagnostico.
 */
@DisplayName("V32 · progresion_sin_paso: motivos por ejercicio y por sesion, sin cambiar los candidatos")
class ProgresionSinPasoTest {

    static final CandidateExercise GEMELO = Reincorporacion4DTest.GEMELO;   // 4D: relleno 2x13/90
    static final Map<Long, CandidateExercise> ELEGIBLES = Map.of(10L, GEMELO);
    static final ProgresionResolver.Parametros P = new ProgresionResolver.Parametros(80, 5, 10, 30);

    final ProgresionResolver resolver = new ProgresionResolver(null, null, null, null,
            mock(SessionDurationEstimator.class), null);

    @Nested
    @DisplayName("motivos por ejercicio (progresiones)")
    class PorEjercicio {

        @Test
        @DisplayName("2x13 con V = 26: +1 rep es el 7,69 % de la sesion -> PASO_SUPERA_LIMITE (no se fuerza)")
        void pasoSuperaLimite() {
            var d = diagnostico();
            var pasos = progresar(List.of(gemelo(2, 13)), 100, 100, d);
            assertTrue(pasos.isEmpty());
            var e = unico(d);
            assertEquals(MotivoEjercicio.PASO_SUPERA_LIMITE, e.motivo());
            assertEquals("2x13", e.dosis());
            assertEquals("+1 rep", e.paso());
            assertEquals(2, e.delta());
            assertEquals(7.69, e.pctSesion());
        }

        @Test
        @DisplayName("el paso cabe en el 5 % pero supera el techo -> SUPERA_TECHO, con el volumen y el tope")
        void superaTecho() {
            var d = diagnostico();
            var sesion = List.of(gemelo(2, 13), duracion(3, 600));   // V = 26 + 60 = 86
            assertTrue(progresar(sesion, 86, 86, d).isEmpty());
            var e = de(d, 10L);
            assertEquals(MotivoEjercicio.SUPERA_TECHO, e.motivo());
            assertEquals(88, e.volumenTras());
            assertEquals(86, e.tope());
            assertEquals(2.33, e.pctSesion());
        }

        @Test
        @DisplayName("con la reserva R2 PENDIENTE (tope = techo - V_ret) -> SUPERA_TECHO_CON_RESERVA")
        void superaTechoConReserva() {
            var d = diagnostico();
            assertTrue(progresar(List.of(gemelo(2, 13), duracion(3, 600)), 94, 87, d).isEmpty());
            assertEquals(MotivoEjercicio.SUPERA_TECHO_CON_RESERVA, de(d, 10L).motivo());
        }

        @Test
        @DisplayName("un ejercicio de duracion -> NO_SETS_REPS")
        void noSetsReps() {
            var d = diagnostico();
            progresar(List.of(gemelo(2, 13), duracion(3, 600)), 100, 100, d);
            assertEquals(MotivoEjercicio.NO_SETS_REPS, de(d, 99L).motivo());
            assertNull(de(d, 99L).dosis());
        }

        @Test
        @DisplayName("una dosis que no es la base 4D ni una heredada admitida (2x6 frente a 2x13) -> SIN_RANGO")
        void sinRango() {
            var d = diagnostico();
            progresar(List.of(gemelo(2, 6)), 100, 100, d);
            assertEquals(MotivoEjercicio.SIN_RANGO, unico(d).motivo());
            assertEquals("2x6", unico(d).dosis());
        }

        @Test
        @DisplayName("3x15 en un relleno 4D (repsMax 15, seriesMax 3) -> RANGO_AGOTADO")
        void rangoAgotado() {
            var d = diagnostico();
            progresar(List.of(gemelo(3, 15)), 100, 100, d);
            assertEquals(MotivoEjercicio.RANGO_AGOTADO, unico(d).motivo());
        }

        @Test
        @DisplayName("un ejercicio que progresa no deja motivo; los candidatos son los de siempre")
        void conPasoSinMotivo() {
            var d = diagnostico();
            var sesion = List.of(gemelo(2, 13), duracion(3, 600));
            var con = progresar(sesion, 100, 100, d);
            var sin = progresar(sesion, 100, 100, null);
            assertEquals(1, con.size());
            assertEquals(sin.size(), con.size());
            assertEquals(sin.get(0).despues(), con.get(0).despues(), "el diagnostico no cambia el paso");
            assertEquals(new PasoProgresion.Dosis((short) 2, (short) 14, null, (short) 90), con.get(0).despues());
            assertTrue(d.registro().orElseThrow().ejercicios().stream().noneMatch(e -> e.exerciseId() == 10L));
        }
    }

    @Nested
    @DisplayName("motivo de la sesion (Diagnostico)")
    class PorSesion {

        @Test
        @DisplayName("sin cumple(...) no se registra nada: no se esperaba progresion")
        void sinCumpleNada() {
            var d = new ProgresionResolver.Diagnostico(7L, P);
            d.motivo(MotivoSesion.SEMANAS_NO_PERFECTAS);
            assertTrue(d.registro().isEmpty());
        }

        @Test
        @DisplayName("semanas no perfectas: SEMANAS_NO_PERFECTAS con volumen, base, techo y limites")
        void semanasNoPerfectas() {
            var d = diagnostico();
            d.perfectas(false);
            d.motivo(MotivoSesion.SEMANAS_NO_PERFECTAS);
            var r = d.registro().orElseThrow();
            assertEquals(MotivoSesion.SEMANAS_NO_PERFECTAS, r.motivoSesion());
            assertEquals(List.of(), r.motivosPrevios());
            assertEquals(42, r.volumen());
            assertEquals(42, r.volumenBase());
            assertEquals(46, r.techo());
            assertEquals(5.0, r.limiteProgresionPct());
            assertEquals(10.0, r.limiteRecuperacionPct());
        }

        @Test
        @DisplayName("sin motivo de cierre: SIN_CANDIDATO")
        void sinCandidato() {
            assertEquals(MotivoSesion.SIN_CANDIDATO, diagnostico().registro().orElseThrow().motivoSesion());
        }

        @Test
        @DisplayName("recuperacion pendiente que no cabe: RECUPERACION_SUPERA_LIMITE, aunque ademas las semanas no sean perfectas")
        void recuperacion() {
            var d = diagnostico();
            d.recuperacion(14.2857);
            d.perfectas(false);
            d.motivo(MotivoSesion.SEMANAS_NO_PERFECTAS);
            var r = d.registro().orElseThrow();
            assertEquals(MotivoSesion.RECUPERACION_SUPERA_LIMITE, r.motivoSesion());
            assertEquals(List.of(MotivoSesion.SEMANAS_NO_PERFECTAS), r.motivosPrevios());
            assertEquals(14.29, r.pctRecuperacionMinimo());
        }

        @Test
        @DisplayName("1(a): sin progresion tras la retirada manda REINCORPORACION_SIN_PROGRESION_PREVIA")
        void reincorporacionSinProgresionPrevia() {
            var d = diagnostico();
            d.recuperacion(12.0);
            d.perfectas(false);
            d.motivo(MotivoSesion.REINCORPORACION_SIN_PROGRESION_PREVIA);
            var r = d.registro().orElseThrow();
            assertEquals(MotivoSesion.REINCORPORACION_SIN_PROGRESION_PREVIA, r.motivoSesion());
            assertEquals(List.of(MotivoSesion.RECUPERACION_SUPERA_LIMITE, MotivoSesion.SEMANAS_NO_PERFECTAS),
                    r.motivosPrevios());
        }

        @Test
        @DisplayName("excepcion leyendo el linaje: LINAJE_NO_LEGIBLE, sin volumenes")
        void linajeNoLegible() {
            var r = new ProgresionResolver.Diagnostico(7L, P).linajeNoLegible();
            assertEquals(MotivoSesion.LINAJE_NO_LEGIBLE, r.motivoSesion());
            assertNull(r.volumen());
        }

        @Test
        @DisplayName("el menor paso de recuperacion se calcula como lo prueba recuperacion(): 2x11 -> 2x12 hacia 2x13")
        void pasoMinimoDeRecuperacion() {
            var ref = new PlannedWorkout(null, LocalDate.of(2026, 11, 6), WorkoutFocus.PULL, "Traccion", 30, (short) 1,
                    OffsetDateTime.now().plusDays(1));
            ref.addExercise(10L, PrescriptionType.SETS_REPS, (short) 2, (short) 13, null, null, (short) 90, null);
            var nueva = new PlanDraft.DraftWorkout(LocalDate.of(2026, 11, 13), WorkoutFocus.PULL, "Traccion", 30,
                    List.of(gemelo(2, 11)));
            assertEquals(100.0 * 2 / 22, ProgresionResolver.pasoMinimoDeRecuperacionPct(nueva, ref, P), 1e-9);
            var otroDescanso = new PlanDraft.DraftWorkout(LocalDate.of(2026, 11, 13), WorkoutFocus.PULL, "Traccion",
                    30, List.of(new PlanDraft.DraftExercise(10L, PrescriptionType.SETS_REPS, (short) 2, (short) 11,
                    null, null, (short) 60, null)));
            assertNull(ProgresionResolver.pasoMinimoDeRecuperacionPct(otroDescanso, ref, P),
                    "recuperacion() no examina un ejercicio con otro descanso");
        }
    }

    @Nested
    @DisplayName("compatibilidad del informe V32")
    class Compatibilidad {

        final JsonSupport json = new JsonSupport();

        @Test
        @DisplayName("un informe anterior, sin progresion_sin_paso, se lee con la lista vacia")
        void informeAntiguo() throws Exception {
            var antiguo = "{\"problems\":[],\"aplicadas\":[],\"sin_efecto\":[],\"conservadas\":[11],"
                    + "\"pasos_bloqueados\":[\"PROGRESION de la sesion 11 (ejercicio 10): [V4]\"]}";
            var r = json.read(antiguo, ConservationReport.class);
            assertEquals(List.of(), r.progresionSinPaso());
            assertEquals(1, r.pasosBloqueados().size());
        }

        @Test
        @DisplayName("se escribe como progresion_sin_paso en snake_case, solo con identificadores y numeros")
        void seEscribe() throws Exception {
            var registro = new ProgresionSinPaso(102L, MotivoSesion.SIN_CANDIDATO, List.of(), 42, 42, 46, 5.0, 10.0,
                    null, List.of(new ProgresionSinPaso.Ejercicio(1097L, MotivoEjercicio.PASO_SUPERA_LIMITE, "3x6",
                    "+1 rep", 3, 7.14, null, null)));
            var r = ConservationReport.vacio().conProgresionSinPaso(List.of(registro));
            var texto = json.write(r);
            var arbol = new ObjectMapper().readTree(texto);
            var x = arbol.path("progresion_sin_paso").get(0);
            assertEquals(102, x.path("sesion_origen").asLong());
            assertEquals("SIN_CANDIDATO", x.path("motivo_sesion").asText());
            assertEquals(46, x.path("techo").asInt());
            assertEquals("PASO_SUPERA_LIMITE", x.path("ejercicios").get(0).path("motivo").asText());
            assertEquals(7.14, x.path("ejercicios").get(0).path("pct_sesion").asDouble());
        }

        @Test
        @DisplayName("los constructores anteriores y los metodos con* conservan el registro")
        void constructoresYCopias() {
            var r = new ConservationReport(List.of(), List.of(), List.of(), List.of(1L), Set.of(), List.of(),
                    List.of(), List.of(), Set.of(), List.of(), List.of(), List.of());
            assertEquals(List.of(), r.progresionSinPaso());
            var registro = new ProgresionResolver.Diagnostico(7L, P).linajeNoLegible();
            var con = r.conProgresionSinPaso(List.of(registro)).conPasoBloqueado("x").conAvisos(List.of("a"))
                    .conCorreccionesDelBackend(List.of("c"));
            assertEquals(List.of(registro), con.progresionSinPaso());
            assertSame(r, r.conProgresionSinPaso(List.of()), "sin registros, el mismo informe");
            assertEquals(r.describe(), r.conProgresionSinPaso(List.of(registro)).describe(),
                    "la traza de siempre no cambia");
        }
    }

    // =======================================================================

    private static ProgresionResolver.Diagnostico diagnostico() {
        var d = new ProgresionResolver.Diagnostico(7L, P);
        d.cumple(42, 42, 46);
        return d;
    }

    private List<PasoProgresion> progresar(List<PlanDraft.DraftExercise> ejercicios, int techo, int tope,
                                           ProgresionResolver.Diagnostico d) {
        var s = new PlannedWorkout(null, LocalDate.of(2026, 11, 6), WorkoutFocus.PULL, "Traccion", 30, (short) 1,
                OffsetDateTime.now().plusDays(1));
        var nueva = new PlanDraft.DraftWorkout(LocalDate.of(2026, 11, 13), WorkoutFocus.PULL, "Traccion", 30,
                ejercicios);
        return resolver.progresiones(s, nueva, contexto(), ELEGIBLES, P, techo, techo, tope, null, d);
    }

    private static ProgresionSinPaso.Ejercicio unico(ProgresionResolver.Diagnostico d) {
        var lista = d.registro().orElseThrow().ejercicios();
        assertEquals(1, lista.size(), String.valueOf(lista));
        return lista.get(0);
    }

    private static ProgresionSinPaso.Ejercicio de(ProgresionResolver.Diagnostico d, long id) {
        return d.registro().orElseThrow().ejercicios().stream().filter(e -> e.exerciseId() == id).findFirst()
                .orElseThrow();
    }

    private static PlanDraft.DraftExercise gemelo(int series, int reps) {
        return new PlanDraft.DraftExercise(10L, PrescriptionType.SETS_REPS, (short) series, (short) reps, null, null,
                (short) 90, null);
    }

    private static PlanDraft.DraftExercise duracion(int series, int segundos) {
        return new PlanDraft.DraftExercise(99L, PrescriptionType.DURATION, (short) series, null, segundos, null,
                (short) 60, null);
    }

    private static PlanGenerationContext contexto() {
        var perfil = new PlanningProfile(1L, 30, "M", new BigDecimal("175"), new BigDecimal("75"),
                new BigDecimal("72"), "INTERMEDIATE", "GAIN_MUSCLE", "ganar musculo", null,
                "HOME", 2, List.of((short) 1, (short) 4), 30, List.of("body weight", "band"), List.of(),
                SafetyProfile.Declaradas.sinLimitaciones());
        return new PlanGenerationContext(1L, (short) 2, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 8), perfil,
                PlanAdjustment.none(), null, List.of(GEMELO), null, null);
    }
}
