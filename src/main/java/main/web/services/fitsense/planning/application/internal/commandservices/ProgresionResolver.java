package main.web.services.fitsense.planning.application.internal.commandservices;

import main.web.services.fitsense.planning.application.internal.outboundservices.acl.ExternalConfigurationService;
import main.web.services.fitsense.planning.application.internal.outboundservices.acl.ExternalExecutionService;
import main.web.services.fitsense.planning.domain.model.aggregates.PlanAdaptationAttempt;
import main.web.services.fitsense.planning.domain.model.entities.PlannedWorkout;
import main.web.services.fitsense.planning.domain.model.entities.PlannedWorkoutExercise;
import main.web.services.fitsense.planning.domain.model.valueobjects.*;
import main.web.services.fitsense.planning.domain.services.CapabilityPrescriptionPolicy;
import main.web.services.fitsense.planning.domain.services.ProgresionDosisPolicy;
import main.web.services.fitsense.planning.domain.services.SessionDurationEstimator;
import main.web.services.fitsense.planning.infrastructure.persistence.jpa.repositories.PlanAdaptationAttemptRepository;
import main.web.services.fitsense.planning.infrastructure.persistence.jpa.repositories.PlannedWorkoutRepository;
import main.web.services.fitsense.shared.domain.model.valueobjects.TipoIntervencion;
import main.web.services.fitsense.shared.infrastructure.json.JsonSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/**
 * V34 · LOS PASOS DE PROGRESION CANDIDATOS DE ESTE CICLO
 * (DISENO_PROGRESION_Y_REINCORPORACION v0.2.1, §3, §5, §12.3 y §13.1).
 * <p>
 * Solo se llama sin orden de adaptar y con decision {@code NO_CHANGE}. Propone,
 * no publica: devuelve los pasos en orden de prioridad y quien llama los
 * revalida (V8C, V1-V25) de uno en uno y publica a lo sumo UNO. Si ninguno pasa,
 * se publica la copia de siempre.
 * <p>
 * Para cada sesion S de la semana medida, con origen O (V31):
 * <ol>
 *   <li><b>Vuelta atras</b> (D-P6): si O→S fue un paso y en S consta fatiga, el
 *       ejercicio del paso vuelve a su dosis anterior. Va primero.</li>
 *   <li><b>Criterio de dos semanas</b> (D-P1, D-P2): S y O completadas, la
 *       adherencia semanal observada de las dos semanas por encima del umbral
 *       bueno, sin fatiga ni dolor en S ni en O, sin dolor en otro uso de sus
 *       ejercicios en la semana medida, la decision que publico S fue
 *       NO_CHANGE y O→S es una copia (no un paso: las dos semanas cuentan desde
 *       el ultimo). Todos sus ejercicios siguen elegibles y sin exclusion.</li>
 *   <li><b>Recuperacion</b>: si una reduccion de dosis de la IA (fatiga o
 *       motivacion) no se recupero, un ejercicio -el primero por debajo de su
 *       referencia- hacia ella, con el paso de la sesion &lt;= recovery_step_pct.</li>
 *   <li><b>Progresion ordinaria</b>: un ejercicio de repeticiones, primero +1
 *       repeticion y +1 serie solo con las repeticiones en su maximo (D-P3), el
 *       de menor cambio relativo en el ejercicio; paso de la sesion &lt;=
 *       progression_increase_pct; volumen &lt;= 1,10 x V_base (D-P5), o
 *       1,10 x V_base - V_ret con la reserva R2 PENDIENTE (D-P12).</li>
 *   <li><b>Reincorporacion</b> (§5): el relleno retirado por ACORTAR, con su
 *       dosis inicial exacta, al final de la sesion, cuando los conservados ya
 *       no pueden progresar dentro de la reserva Y despues de la retirada se dio
 *       al menos un paso de progresion (decision 1(a), 27/10/2026); si no, se
 *       mantiene. Si no se puede publicar, la
 *       reserva queda EN ESPERA DE TIEMPO y se propone despues la progresion
 *       con el techo entero.</li>
 * </ol>
 * Ante un linaje incompleto o ambiguo, ningun paso para esa sesion.
 * <p>
 * TIEMPO: V4 y el presupuesto de 4D en la revalidacion y, para la reincorporacion,
 * la disponibilidad M declarada (§5, fila 5): si la sesion se acorto con M
 * declarada, el retirado solo vuelve si la sesion con el cabe en la M vigente
 * -la ultima declarada en el linaje desde ese acortamiento-. Si no cabe, la
 * reserva queda EN ESPERA DE TIEMPO (orden de cierre del MVP, 31/10/2026: antes
 * esta comprobacion no existia y se reincorporaba por encima de M).
 */
@Component
public class ProgresionResolver {

    private static final Logger log = LoggerFactory.getLogger(ProgresionResolver.class);

    /** D-P5 (aprobado provisionalmente): techo = 1,10 x V_base. */
    static final double TECHO = 1.10;

    private static final String COMPLETADA = "COMPLETED";
    private static final String DOLOR = "PAIN_OR_DISCOMFORT";
    private static final String FATIGA = "FATIGUE";
    private static final Set<TipoIntervencion> REDUCEN_DOSIS = Set.of(
            TipoIntervencion.REVISAR_CARGA_Y_RECUPERACION, TipoIntervencion.INVESTIGAR_CAMBIO_MINIMO);

    public static final String PENDIENTE = "PENDIENTE";
    public static final String EN_ESPERA_DE_TIEMPO = "EN_ESPERA_DE_TIEMPO";
    public static final String DESCARTADA = "DESCARTADA";

    private final PlannedWorkoutRepository plannedWorkoutRepository;
    private final PlanAdaptationAttemptRepository attemptRepository;
    private final ExternalExecutionService externalExecutionService;
    private final ExternalConfigurationService configuracion;
    private final SessionDurationEstimator estimador;
    private final JsonSupport jsonSupport;
    /** H6: para seguir el intento de la version reparada (null: comportamiento de antes). */
    private main.web.services.fitsense.planning.infrastructure.persistence.jpa.repositories.WeeklyTrainingPlanRepository planes;

    /** H6: inyeccion opcional del repositorio de planes (las pruebas que construyen el resolver no lo necesitan). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPlanes(main.web.services.fitsense.planning.infrastructure.persistence.jpa.repositories.WeeklyTrainingPlanRepository planes) {
        this.planes = planes;
    }

    public ProgresionResolver(PlannedWorkoutRepository plannedWorkoutRepository,
                              PlanAdaptationAttemptRepository attemptRepository,
                              ExternalExecutionService externalExecutionService,
                              ExternalConfigurationService configuracion,
                              SessionDurationEstimator estimador,
                              JsonSupport jsonSupport) {
        this.plannedWorkoutRepository = plannedWorkoutRepository;
        this.attemptRepository = attemptRepository;
        this.externalExecutionService = externalExecutionService;
        this.configuracion = configuracion;
        this.estimador = estimador;
        this.jsonSupport = jsonSupport;
    }

    /**
     * PROGRESION ORDINARIA: 100 % de cumplimiento REAL en dos semanas consecutivas
     * (decision del 27/10/2026). Es un umbral PROPIO y no sale de la configuracion:
     * {@code good_threshold_pct} (80) sigue siendo el de la adaptacion -por debajo
     * se adapta-, y subirlo haria que cualquier semana por debajo del 100 % pidiera
     * una adaptacion. La recuperacion y la reincorporacion siguen con el 80 %.
     */
    static final double UMBRAL_PROGRESION = 100.0;

    /** Los parametros vigentes (V7/V15), leidos en cada ciclo. */
    record Parametros(double umbralBueno, double pasoOrdinarioPct, double pasoRecuperacionPct, int divisor) {}

    /**
     * @param derivation la copia de la semana medida con las fechas nuevas
     * @param observada  la adherencia semanal observada de la semana medida
     * @return los pasos candidatos, en orden: vueltas atras, recuperaciones,
     *         progresiones y reincorporaciones (con su respaldo EN ESPERA); y
     *         dentro de cada clase, primero la sesion con menos pasos ya dados
     *         y despues por fecha.
     */
    @Transactional(readOnly = true)
    public List<PasoProgresion> candidatos(PlanGenerationContext context, WeekDerivation derivation,
                                           BigDecimal observada, Map<Long, CandidateExercise> elegibles,
                                           ExclusionesDeSeguridad exclusiones) {
        return candidatosConDiagnostico(context, derivation, observada, elegibles, exclusiones).candidatos();
    }

    /**
     * Los candidatos de {@link #candidatos} (la MISMA lista, en el MISMO orden) y, aparte, por que
     * las sesiones que cumplian las dos semanas no dieron ninguno (V32, {@code progresion_sin_paso}).
     * El diagnostico se anota a la vez que se buscan los candidatos y no decide nada.
     */
    public record Resultado(List<PasoProgresion> candidatos, List<ProgresionSinPaso> sinPaso) {
        public Resultado {
            candidatos = candidatos == null ? List.of() : List.copyOf(candidatos);
            sinPaso = sinPaso == null ? List.of() : List.copyOf(sinPaso);
        }
    }

    @Transactional(readOnly = true)
    public Resultado candidatosConDiagnostico(PlanGenerationContext context, WeekDerivation derivation,
                                              BigDecimal observada, Map<Long, CandidateExercise> elegibles,
                                              ExclusionesDeSeguridad exclusiones) {
        var previa = context.previousWeek();
        if (previa == null || previa.workouts() == null || derivation == null) return new Resultado(List.of(), List.of());
        var ajuste = configuracion.adjustment();
        var p = new Parametros(
                ajuste == null || ajuste.goodThresholdPct() == null ? 80 : ajuste.goodThresholdPct(),
                ajuste == null || ajuste.progressionIncreasePct() == null ? 5 : ajuste.progressionIncreasePct(),
                ajuste == null || ajuste.recoveryStepPct() == null ? 10 : ajuste.recoveryStepPct(),
                configuracion.durationToRepsDivisor());

        record Candidato(PasoProgresion paso, int pasosPrevios, java.time.LocalDate fecha) {}
        var lista = new ArrayList<Candidato>();
        var sinPaso = new ArrayList<ProgresionSinPaso>();
        for (var derivada : derivation.workouts()) {
            var medida = previa.workouts().stream()
                    .filter(w -> derivada.sourcePlannedWorkoutId().equals(w.plannedWorkoutId())).findFirst();
            if (medida.isEmpty()) continue;
            var diagnostico = new Diagnostico(derivada.sourcePlannedWorkoutId(), p);
            try {
                var pasos = new int[1];
                var deEsta = deLaSesion(context, derivada, medida.get(), observada, elegibles,
                        exclusiones == null ? ExclusionesDeSeguridad.ninguna() : exclusiones, p, pasos, diagnostico);
                for (var paso : deEsta)
                    lista.add(new Candidato(paso, pasos[0], derivada.workout().scheduledDate()));
                if (deEsta.isEmpty()) diagnostico.registro().ifPresent(sinPaso::add);
            } catch (RuntimeException e) {
                // Un fallo leyendo el linaje no es motivo para no publicar: esa sesion no progresa.
                log.warn("PROGRESION usuario {} · sesion {} sin candidato: {}", context.userId(),
                        derivada.sourcePlannedWorkoutId(), e.toString());
                sinPaso.add(diagnostico.linajeNoLegible());
            }
        }
        // Prioridad; despues la sesion con MENOS pasos en su linaje (para que una
        // sesion temprana no acapare todos los ciclos) y, a igualdad, la fecha.
        var todos = lista.stream()
                .sorted(Comparator.comparingInt((Candidato c) -> prioridad(c.paso()))
                        .thenComparingInt(Candidato::pasosPrevios)
                        .thenComparing(Candidato::fecha, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(Candidato::paso).toList();
        if (!todos.isEmpty())
            log.info("PROGRESION_CANDIDATOS usuario {} · {}", context.userId(), todos.stream()
                    .map(x -> "%s %d/%d".formatted(x.tipo(), x.origen(), x.exerciseId())).toList());
        if (!sinPaso.isEmpty())
            log.info("PROGRESION_SIN_PASO usuario {} · {}", context.userId(), sinPaso.stream()
                    .map(x -> "%d %s".formatted(x.sesionOrigen(), x.motivoSesion())).toList());
        return new Resultado(todos, sinPaso);
    }

    /**
     * V32 · el diagnostico de UNA sesion. Solo se rellena despues de {@code cumple(...)}: si la
     * sesion no cumplia las dos semanas (o hubo vuelta atras) no se esperaba progresion y no se
     * registra nada. Nunca lo lee ninguna decision.
     */
    static final class Diagnostico {
        private final Long sesion;
        private final Parametros p;
        private boolean activo;
        private boolean perfectas = true;
        private ProgresionSinPaso.MotivoSesion motivo;
        private final List<ProgresionSinPaso.MotivoSesion> previos = new ArrayList<>();
        private Integer volumen, base, techo;
        private Double pctRecuperacion;
        private List<ProgresionSinPaso.Ejercicio> ejercicios = List.of();

        Diagnostico(Long sesion, Parametros p) {
            this.sesion = sesion;
            this.p = p;
        }

        void cumple(int volumen, int base, int techo) {
            this.activo = true;
            this.volumen = volumen;
            this.base = base;
            this.techo = techo;
        }

        void perfectas(boolean perfectas) {
            this.perfectas = perfectas;
        }

        void previo(ProgresionSinPaso.MotivoSesion m) {
            if (!previos.contains(m)) previos.add(m);
        }

        void recuperacion(Double pctMinimo) {
            previo(ProgresionSinPaso.MotivoSesion.RECUPERACION_SUPERA_LIMITE);
            this.pctRecuperacion = pctMinimo == null ? null : ProgresionSinPaso.redondeo(pctMinimo);
        }

        void motivo(ProgresionSinPaso.MotivoSesion m) {
            this.motivo = m;
        }

        /** El detalle de la ULTIMA busqueda de progresion de la sesion (la que la dejo sin paso). */
        void ejercicios(List<ProgresionSinPaso.Ejercicio> lista) {
            this.ejercicios = List.copyOf(lista);
        }

        Optional<ProgresionSinPaso> registro() {
            if (!activo) return Optional.empty();
            var m = motivo;
            var antes = new ArrayList<>(previos);
            // La recuperacion va primero: si estaba pendiente y no cupo, ese es el motivo, salvo que
            // despues cerrara la sesion un motivo de la reserva (reincorporacion o tiempo).
            if (antes.contains(ProgresionSinPaso.MotivoSesion.RECUPERACION_SUPERA_LIMITE)
                    && (m == null || m == ProgresionSinPaso.MotivoSesion.SEMANAS_NO_PERFECTAS))
                m = ProgresionSinPaso.MotivoSesion.RECUPERACION_SUPERA_LIMITE;
            if (m == null) m = ProgresionSinPaso.MotivoSesion.SIN_CANDIDATO;
            if (!perfectas && m != ProgresionSinPaso.MotivoSesion.SEMANAS_NO_PERFECTAS
                    && !antes.contains(ProgresionSinPaso.MotivoSesion.SEMANAS_NO_PERFECTAS))
                antes.add(ProgresionSinPaso.MotivoSesion.SEMANAS_NO_PERFECTAS);
            antes.remove(m);
            return Optional.of(new ProgresionSinPaso(sesion, m, antes, volumen, base, techo,
                    p.pasoOrdinarioPct(), p.pasoRecuperacionPct(), pctRecuperacion, ejercicios));
        }

        ProgresionSinPaso linajeNoLegible() {
            return new ProgresionSinPaso(sesion, ProgresionSinPaso.MotivoSesion.LINAJE_NO_LEGIBLE, List.of(),
                    null, null, null, p.pasoOrdinarioPct(), p.pasoRecuperacionPct(), null, List.of());
        }
    }

    private static int prioridad(PasoProgresion paso) {
        return switch (paso.tipo()) {
            case VUELTA_ATRAS -> 0;
            case RECUPERACION -> 1;
            case PROGRESION -> EN_ESPERA_DE_TIEMPO.equals(paso.estadoReserva()) ? 4 : 2;
            case REINCORPORACION -> 3;
        };
    }

    // =======================================================================
    // Una sesion
    // =======================================================================

    /** Un paso del linaje: {@code derivada} se publico desde {@code origen} con {@code intento}. */
    private record Tramo(PlannedWorkout derivada, PlannedWorkout origen, PlanAdaptationAttempt intento,
                         EvidenciaV32.Clase clase, EvidenciaV32.Informe informe) {}

    private List<PasoProgresion> deLaSesion(PlanGenerationContext context, DerivedWorkout derivada,
                                            PreviousWeekSummary.WorkoutOutcome medida, BigDecimal observada,
                                            Map<Long, CandidateExercise> elegibles, ExclusionesDeSeguridad exclusiones,
                                            Parametros p, int[] pasosPrevios, Diagnostico diag) {
        var s = plannedWorkoutRepository.findById(medida.plannedWorkoutId()).orElse(null);
        if (s == null) return List.of();
        var linaje = linaje(s);
        if (linaje == null || linaje.isEmpty()) return List.of();   // generacion inicial o linaje roto
        pasosPrevios[0] = (int) linaje.stream().filter(t -> t.clase() == EvidenciaV32.Clase.PROGRESADA).count();
        var ultimo = linaje.get(0);   // O -> S
        var nueva = derivada.workout();
        var previa = context.previousWeek();

        // 1 · Vuelta atras: el paso anterior y fatiga despues.
        if (ultimo.clase() == EvidenciaV32.Clase.PROGRESADA && declara(previa, s.getId(), FATIGA)
                && !declara(previa, s.getId(), DOLOR)) {
            var paso = EvidenciaV32.paso(ultimo.informe(), ultimo.origen().getId()).orElse(null);
            if (paso == null || "VUELTA_ATRAS".equals(paso.tipo())) return List.of();
            return vueltaAtras(s, ultimo.origen(), paso, nueva, context, p).map(List::of).orElse(List.of());
        }

        // 2 · Dos semanas consecutivas de cumplimiento, contadas desde el ultimo paso.
        if (!cumple(s, medida, ultimo, observada, previa, elegibles, exclusiones, p)) return List.of();

        var base = volumen(ejercicios(linaje.get(linaje.size() - 1).origen()), p.divisor());
        int techo = (int) Math.floor(base * TECHO);
        var actuales = nueva.exercises();
        int v = volumen(actuales, p.divisor());
        diag.cumple(v, base, techo);

        // 3 · Recuperacion pendiente.
        var referencia = referenciaDeReduccion(linaje);
        if (referencia != null) {
            var rec = recuperacion(s, nueva, referencia, context, elegibles, p, base, techo);
            if (rec.isPresent()) return List.of(rec.get());
            var minimo = pasoMinimoDeRecuperacionPct(nueva, referencia, p);
            if (minimo != null) diag.recuperacion(minimo);
        }

        // 4/5 · Progresion ordinaria, con la reserva R2 si se retiro un relleno. SOLO con
        // las dos semanas al 100 % real (UMBRAL_PROGRESION); la recuperacion de arriba y
        // la reincorporacion de abajo siguen con el umbral de siempre.
        boolean perfectas = dosSemanasPerfectas(previa, observada, ultimo);
        diag.perfectas(perfectas);
        if (!perfectas) diag.motivo(ProgresionSinPaso.MotivoSesion.SEMANAS_NO_PERFECTAS);
        var retirado = retirado(linaje, s);
        if (retirado == null)
            return perfectas ? progresiones(s, nueva, context, elegibles, p, base, techo, techo, null, diag) : List.of();

        var cand = elegibles.get(retirado.getExerciseId());
        boolean descartada = cand == null || exclusiones.incluye(retirado.getExerciseId())
                || dolio(previa, retirado.getExerciseId());
        var exacta = descartada ? null : exacta(retirado, cand, context);
        if (descartada || exacta == null)
            return perfectas ? progresiones(s, nueva, context, elegibles, p, base, techo, techo, DESCARTADA, diag)
                    : List.of();

        // §5 fila 5: con M declarada al acortar, solo vuelve si cabe en la M vigente. Sin una M
        // nueva mayor no cabe nunca: la reserva se libera (EN ESPERA DE TIEMPO), como cuando no cabe en V4.
        var m = mVigente(linaje);
        if (m != null && minutosCon(nueva, exacta, context) > m) {
            if (perfectas) diag.motivo(ProgresionSinPaso.MotivoSesion.RESERVA_EN_ESPERA_DE_TIEMPO);
            else diag.previo(ProgresionSinPaso.MotivoSesion.RESERVA_EN_ESPERA_DE_TIEMPO);
            return perfectas ? progresiones(s, nueva, context, elegibles, p, base, techo, techo, EN_ESPERA_DE_TIEMPO,
                    diag) : List.of();
        }

        int vRet = exacta.volume(p.divisor());
        var conReserva = progresiones(s, nueva, context, elegibles, p, base, techo, techo - vRet, PENDIENTE, diag);
        // Si aun cabe una progresion pero las semanas no son perfectas, la sesion se
        // MANTIENE: no se salta a reincorporar porque la progresion este bloqueada.
        if (!conReserva.isEmpty()) return perfectas ? conReserva : List.of();

        // 1(a), 27/10/2026: adaptacion -> cumplimiento sostenido -> AL MENOS UNA
        // progresion valida despues del acortamiento -> reincorporacion. Sin ningun
        // paso dado, la sesion se mantiene: la reincorporacion no sirve para saltarse
        // el limite del 5 % que bloqueo la progresion.
        if (pasosTrasRetirada(linaje) == 0) {
            diag.motivo(ProgresionSinPaso.MotivoSesion.REINCORPORACION_SIN_PROGRESION_PREVIA);
            return List.of();
        }

        var lista = new ArrayList<PasoProgresion>();
        if (v + vRet > techo) diag.motivo(ProgresionSinPaso.MotivoSesion.REINCORPORACION_SUPERA_TECHO);
        if (v + vRet <= techo) {
            var con = new ArrayList<>(actuales);
            con.add(exacta);
            lista.add(paso(s, PasoProgresion.Tipo.REINCORPORACION, exacta.exerciseId(), con.size() - 1, null,
                    exacta, v, v + vRet, base, techo, PENDIENTE, nueva, con, context));
        }
        // Si la reincorporacion no cabe (V4, colocaciones, presupuesto) la reserva se libera.
        if (perfectas)
            lista.addAll(progresiones(s, nueva, context, elegibles, p, base, techo, techo, EN_ESPERA_DE_TIEMPO, diag));
        return lista;
    }

    /** El linaje de S hacia atras, de lo mas reciente a la raiz; null si se rompe. */
    private List<Tramo> linaje(PlannedWorkout s) {
        var tramos = new ArrayList<Tramo>();
        var vistas = new HashSet<Long>();
        var actual = s;
        while (vistas.add(actual.getId())) {
            Long origenId = actual.getSourcePlannedWorkoutId();
            if (origenId == null) return tramos;
            var intentos = IntentoDeLinaje.de(actual, attemptRepository, planes);
            if (intentos.size() != 1) return null;
            var intento = intentos.get(0);
            var clase = EvidenciaV32.clase(intento, origenId);
            var informe = EvidenciaV32.informe(intento, jsonSupport);
            var origen = plannedWorkoutRepository.findById(origenId).orElse(null);
            if (clase.isEmpty() || informe.isEmpty() || origen == null) return null;
            tramos.add(new Tramo(actual, origen, intento, clase.get(), informe.get()));
            actual = origen;
        }
        return null;
    }

    private boolean cumple(PlannedWorkout s, PreviousWeekSummary.WorkoutOutcome medida, Tramo ultimo,
                           BigDecimal observada, PreviousWeekSummary previa, Map<Long, CandidateExercise> elegibles,
                           ExclusionesDeSeguridad exclusiones, Parametros p) {
        // O -> S es una copia, y la semana que publico S no ordeno nada.
        if (ultimo.clase() != EvidenciaV32.Clase.CONSERVADA
                || EvidenciaV32.sustituida(ultimo.informe(), ultimo.origen().getId())) return false;
        if (ultimo.intento().getDecision() != AdaptationDecision.NO_CHANGE) return false;
        // Adherencia semanal observada de las dos semanas.
        if (!supera(observada, p.umbralBueno()) || !supera(ultimo.intento().getObservedAdherencePct(), p.umbralBueno()))
            return false;
        // S completada sin fatiga ni dolor, ni dolor en otro uso de sus ejercicios.
        if (!medida.recorded() || !COMPLETADA.equals(medida.sessionStatus())) return false;
        if (declara(previa, s.getId(), FATIGA) || declara(previa, s.getId(), DOLOR)) return false;
        for (var e : s.exercisesView()) {
            if (dolio(previa, e.getExerciseId())) return false;
            if (!elegibles.containsKey(e.getExerciseId()) || exclusiones.incluye(e.getExerciseId())) return false;
        }
        // O completada sin fatiga ni dolor.
        var o = externalExecutionService.fetchResultsByWorkout(List.of(ultimo.origen().getId()))
                .get(ultimo.origen().getId());
        if (o == null || !COMPLETADA.equals(o.sessionStatus())) return false;
        if (o.exercises() != null && o.exercises().stream()
                .anyMatch(x -> FATIGA.equals(x.skipReason()) || DOLOR.equals(x.skipReason()))) return false;
        return true;
    }

    /**
     * Las dos semanas del criterio (la medida y la anterior, la de O) con el 100 % de
     * cumplimiento REAL: adherencia y cobertura al 100 % y, ademas, TODAS sus sesiones
     * registradas, completadas al 100 % y con todos sus ejercicios completados, sin
     * ninguno omitido ni parcial. El porcentaje solo no basta: se guarda con dos
     * decimales (un 99,996 % queda en 100,00) y una semana sin sesiones no prueba nada.
     */
    private boolean dosSemanasPerfectas(PreviousWeekSummary previa, BigDecimal observada, Tramo ultimo) {
        if (!supera(observada, UMBRAL_PROGRESION)) return false;
        if (!supera(ultimo.intento().getObservedAdherencePct(), UMBRAL_PROGRESION)
                || !supera(ultimo.intento().getRegistrationCoveragePct(), UMBRAL_PROGRESION)) return false;

        // La semana medida.
        if (previa.workouts().isEmpty()) return false;
        for (var w : previa.workouts())
            if (!w.recorded() || !COMPLETADA.equals(w.sessionStatus()) || !supera(w.completionPct(), UMBRAL_PROGRESION))
                return false;
        for (var x : previa.prescriptions())
            if (!COMPLETADA.equals(x.exerciseStatus()) || x.skipReason() != null
                    || !supera(x.completionPct(), UMBRAL_PROGRESION)) return false;

        // La semana anterior: todas las sesiones del plan de O.
        var anteriores = ultimo.origen().getPlan().workoutsView().stream().map(PlannedWorkout::getId).toList();
        if (anteriores.isEmpty()) return false;
        var resultados = externalExecutionService.fetchResultsByWorkout(anteriores);
        for (var id : anteriores) {
            var r = resultados.get(id);
            if (r == null || !COMPLETADA.equals(r.sessionStatus()) || !supera(r.completionPercentage(), UMBRAL_PROGRESION))
                return false;
            if (r.exercises() == null || r.exercises().stream().anyMatch(e -> !COMPLETADA.equals(e.status())
                    || e.skipReason() != null || !supera(e.completionPercentage(), UMBRAL_PROGRESION))) return false;
        }
        return true;
    }

    private static boolean supera(BigDecimal pct, double umbral) {
        return pct != null && pct.doubleValue() >= umbral;
    }

    /** Si en la semana medida consta ese motivo en la sesion o en alguno de sus ejercicios. */
    private static boolean declara(PreviousWeekSummary previa, Long sesion, String motivo) {
        if (previa.workouts().stream().anyMatch(w -> sesion.equals(w.plannedWorkoutId())
                && motivo.equals(w.skipReason()))) return true;
        return previa.prescriptions().stream().anyMatch(x -> sesion.equals(x.plannedWorkoutId())
                && motivo.equals(x.skipReason()));
    }

    private static boolean dolio(PreviousWeekSummary previa, Long exerciseId) {
        return previa.prescriptions().stream()
                .anyMatch(x -> exerciseId.equals(x.exerciseId()) && DOLOR.equals(x.skipReason()));
    }

    // =======================================================================
    // Referencias
    // =======================================================================

    /** La sesion de antes de la reduccion de dosis mas reciente de la IA, si la hubo. */
    private static PlannedWorkout referenciaDeReduccion(List<Tramo> linaje) {
        for (var t : linaje) {
            if (t.clase() != EvidenciaV32.Clase.APLICADA
                    || t.intento().getStatus() != AdaptationAttempt.Status.APLICADA) continue;
            if (!REDUCEN_DOSIS.contains(EvidenciaV32.intervencion(t.intento(), t.origen().getId()))) continue;
            boolean bajo = t.derivada().exercisesView().stream().anyMatch(d -> t.origen().exercisesView().stream()
                    .anyMatch(o -> Objects.equals(o.getExerciseId(), d.getExerciseId()) && menor(d, o)));
            if (bajo) return t.origen();
        }
        return null;
    }

    /**
     * El relleno retirado por ACORTAR_O_REORGANIZAR en el linaje y que no ha
     * vuelto: uno solo, sin nada anadido ni sustitucion en ese paso. Nunca uno
     * retirado por dolor, sustituido o cambiado por una variante.
     */
    private static PlannedWorkoutExercise retirado(List<Tramo> linaje, PlannedWorkout s) {
        for (var t : linaje) {
            if (t.clase() != EvidenciaV32.Clase.APLICADA
                    || t.intento().getStatus() != AdaptationAttempt.Status.APLICADA
                    || EvidenciaV32.intervencion(t.intento(), t.origen().getId())
                    != TipoIntervencion.ACORTAR_O_REORGANIZAR
                    || EvidenciaV32.sustituida(t.informe(), t.origen().getId())) continue;
            var antes = ids(t.origen());
            var despues = ids(t.derivada());
            var quitados = antes.stream().filter(id -> !despues.contains(id)).toList();
            var anadidos = despues.stream().filter(id -> !antes.contains(id)).toList();
            if (quitados.size() != 1 || !anadidos.isEmpty()) continue;
            if (ids(s).contains(quitados.get(0))) return null;   // ya volvio
            return t.origen().exercisesView().stream()
                    .filter(e -> quitados.get(0).equals(e.getExerciseId())).findFirst().orElse(null);
        }
        return null;
    }

    /**
     * La disponibilidad M vigente para la reincorporacion: la ultima declarada (MENOS_TIEMPO_HABITUAL)
     * en las sesiones del linaje, de la mas reciente hacia atras, hasta la sesion que se acorto
     * incluida. null si el acortamiento no tuvo M (una sesion parcial por falta de tiempo).
     */
    static Integer mVigente(List<Tramo> linaje) {
        for (var t : linaje) {
            var m = m(t.derivada());
            if (m != null) return m;
            if (t.clase() == EvidenciaV32.Clase.APLICADA
                    && EvidenciaV32.intervencion(t.intento(), t.origen().getId()) == TipoIntervencion.ACORTAR_O_REORGANIZAR)
                return m(t.origen());
        }
        return null;
    }

    private static Integer m(PlannedWorkout w) {
        return w.getLackOfTimeContext() == main.web.services.fitsense.shared.domain.model.valueobjects
                .ContextoFaltaDeTiempo.MENOS_TIEMPO_HABITUAL && w.getDeclaredAvailableMinutes() != null
                ? (int) w.getDeclaredAvailableMinutes() : null;
    }

    /** Los minutos de la sesion con el retirado al final, con el estimador de V17. */
    private int minutosCon(PlanDraft.DraftWorkout nueva, PlanDraft.DraftExercise exacta, PlanGenerationContext context) {
        var con = new ArrayList<>(nueva.exercises());
        con.add(exacta);
        return estimador.estimateMinutes(new PlanDraft.DraftWorkout(nueva.scheduledDate(), nueva.focus(), nueva.name(),
                0, con), context.prescription());
    }

    /**
     * Las PROGRESIONES de esta sesion dadas en el linaje DESPUES del ultimo
     * acortamiento (los tramos se recorren del mas reciente al mas antiguo, hasta
     * el del ACORTAR).
     */
    private static int pasosTrasRetirada(List<Tramo> linaje) {
        return progresionesTrasAcortar(linaje.stream()
                .map(t -> new HechoDeLinaje(t.origen().getId(), t.clase(),
                        EvidenciaV32.intervencion(t.intento(), t.origen().getId()), t.informe()))
                .toList());
    }

    /** Un tramo del linaje reducido a lo que decide 1(a). {@code origen} es la sesion de ese tramo. */
    record HechoDeLinaje(Long origen, EvidenciaV32.Clase clase, TipoIntervencion intervencion,
                         EvidenciaV32.Informe informe) {}

    /**
     * 1(a), 27/10/2026: SOLO UNA PROGRESION ordinaria habilita la reincorporacion.
     * Una RECUPERACION devuelve la dosis que la fatiga quito, no demuestra que se
     * pueda ir mas alla; tampoco cuentan una reincorporacion ni una vuelta atras.
     * El paso tiene que ser de la MISMA sesion ({@code EvidenciaV32.paso} filtra por
     * su origen) y POSTERIOR al ultimo acortamiento aplicado: la cuenta se corta ahi.
     *
     * @param hechos del mas reciente al mas antiguo
     */
    static int progresionesTrasAcortar(List<HechoDeLinaje> hechos) {
        int pasos = 0;
        for (var h : hechos) {
            if (h.clase() == EvidenciaV32.Clase.APLICADA
                    && h.intervencion() == TipoIntervencion.ACORTAR_O_REORGANIZAR)
                return pasos;
            if (h.clase() == EvidenciaV32.Clase.PROGRESADA && h.informe() != null
                    && EvidenciaV32.paso(h.informe(), h.origen())
                    .filter(p -> "PROGRESION".equals(p.tipo())).isPresent())
                pasos++;
        }
        return pasos;
    }

    private static Set<Long> ids(PlannedWorkout w) {
        var ids = new LinkedHashSet<Long>();
        w.exercisesView().forEach(e -> ids.add(e.getExerciseId()));
        return ids;
    }

    // =======================================================================
    // Pasos
    // =======================================================================

    private Optional<PasoProgresion> vueltaAtras(PlannedWorkout s, PlannedWorkout o, EvidenciaV32.Informe.Paso paso,
                                                 PlanDraft.DraftWorkout nueva, PlanGenerationContext context,
                                                 Parametros p) {
        var lista = new ArrayList<>(nueva.exercises());
        int i = posicion(lista, paso.exerciseId());
        if (i < 0) return Optional.empty();
        var e = lista.get(i);
        int v = volumen(lista, p.divisor());
        if ("REINCORPORACION".equals(paso.tipo())) {
            lista.remove(i);
        } else {
            var antes = paso.antes();
            if (antes == null) return Optional.empty();
            lista.set(i, new PlanDraft.DraftExercise(e.exerciseId(), e.prescriptionType(), antes.series(), antes.reps(),
                    antes.segundos(), e.targetLoadKg(), antes.descanso(), e.notes()));
        }
        var contenido = new PlanDraft.DraftWorkout(nueva.scheduledDate(), nueva.focus(), nueva.name(),
                Math.min(nueva.expectedDurationMinutes(), o.getExpectedDurationMinutes()), lista);
        int despues = volumen(lista, p.divisor());
        return Optional.of(new PasoProgresion(s.getId(), PasoProgresion.Tipo.VUELTA_ATRAS,
                e.exerciseId(), i, PasoProgresion.Dosis.de(e),
                "REINCORPORACION".equals(paso.tipo()) ? null : PasoProgresion.Dosis.de(lista.get(i)),
                v, despues, paso.volumenBase() == null ? 0 : paso.volumenBase(),
                paso.techo() == null ? 0 : paso.techo(), null, contenido));
    }

    private Optional<PasoProgresion> recuperacion(PlannedWorkout s, PlanDraft.DraftWorkout nueva,
                                                  PlannedWorkout referencia, PlanGenerationContext context,
                                                  Map<Long, CandidateExercise> elegibles, Parametros p,
                                                  int base, int techo) {
        var actuales = nueva.exercises();
        int v = volumen(actuales, p.divisor());
        for (int i = 0; i < actuales.size(); i++) {
            var e = actuales.get(i);
            var ref = referencia.exercisesView().stream()
                    .filter(r -> Objects.equals(r.getExerciseId(), e.exerciseId())).findFirst().orElse(null);
            if (ref == null || !Objects.equals(ref.getRestSeconds(), e.restSeconds())
                    || ref.getPrescriptionType() != e.prescriptionType()) continue;
            var hacia = haciaReferencia(e, ref, v, p);
            if (hacia == null) continue;
            var lista = new ArrayList<>(actuales);
            lista.set(i, hacia);
            int nv = volumen(lista, p.divisor());
            return Optional.of(paso(s, PasoProgresion.Tipo.RECUPERACION, e.exerciseId(), i, e, hacia, v, nv,
                    base, techo, null, nueva, lista, context));
        }
        return Optional.empty();
    }

    /** Una dimension, hacia la referencia sin superarla, con el paso de la sesion <= recovery_step_pct. */
    private static PlanDraft.DraftExercise haciaReferencia(PlanDraft.DraftExercise e, PlannedWorkoutExercise ref,
                                                          int v, Parametros p) {
        short s = e.plannedSets() == null ? 1 : e.plannedSets();
        short rs = ref.getPlannedSets() == null ? 1 : ref.getPlannedSets();
        PlanDraft.DraftExercise mejor = null;
        if (e.plannedReps() != null && ref.getPlannedReps() != null && e.plannedReps() < ref.getPlannedReps()) {
            for (int r = ref.getPlannedReps(); r > e.plannedReps() && mejor == null; r--) {
                var n = con(e, s, (short) r, e.plannedDurationSeconds());
                if (dentroDelPaso(n, e, v, p.pasoRecuperacionPct(), p.divisor())) mejor = n;
            }
            return mejor;
        }
        if (e.plannedDurationSeconds() != null && ref.getPlannedDurationSeconds() != null
                && e.plannedDurationSeconds() < ref.getPlannedDurationSeconds()) {
            for (int seg = ref.getPlannedDurationSeconds(); seg > e.plannedDurationSeconds() && mejor == null; seg--) {
                var n = con(e, s, e.plannedReps(), seg);
                if (dentroDelPaso(n, e, v, p.pasoRecuperacionPct(), p.divisor())) mejor = n;
            }
            return mejor;
        }
        if (s < rs) {
            var n = con(e, (short) (s + 1), e.plannedReps(), e.plannedDurationSeconds());
            return dentroDelPaso(n, e, v, p.pasoRecuperacionPct(), p.divisor()) ? n : null;
        }
        return null;
    }

    private static boolean dentroDelPaso(PlanDraft.DraftExercise nuevo, PlanDraft.DraftExercise antes, int v,
                                         double pct, int divisor) {
        return v > 0 && 100.0 * (nuevo.volume(divisor) - antes.volume(divisor)) / v <= pct;
    }

    /**
     * Solo diagnostico (V32): el menor paso hacia la referencia, en % del volumen de la sesion, entre
     * los ejercicios que {@link #recuperacion} examina. Con la recuperacion vacia, todos superan
     * recovery_step_pct. null si ningun ejercicio estaba por debajo de su referencia.
     */
    static Double pasoMinimoDeRecuperacionPct(PlanDraft.DraftWorkout nueva, PlannedWorkout referencia, Parametros p) {
        var actuales = nueva.exercises();
        int v = volumen(actuales, p.divisor());
        if (v <= 0) return null;
        Double minimo = null;
        for (var e : actuales) {
            var ref = referencia.exercisesView().stream()
                    .filter(r -> Objects.equals(r.getExerciseId(), e.exerciseId())).findFirst().orElse(null);
            if (ref == null || !Objects.equals(ref.getRestSeconds(), e.restSeconds())
                    || ref.getPrescriptionType() != e.prescriptionType()) continue;
            short s = e.plannedSets() == null ? 1 : e.plannedSets();
            short rs = ref.getPlannedSets() == null ? 1 : ref.getPlannedSets();
            PlanDraft.DraftExercise n = null;
            if (e.plannedReps() != null && ref.getPlannedReps() != null && e.plannedReps() < ref.getPlannedReps())
                n = con(e, s, (short) (e.plannedReps() + 1), e.plannedDurationSeconds());
            else if (e.plannedDurationSeconds() != null && ref.getPlannedDurationSeconds() != null
                    && e.plannedDurationSeconds() < ref.getPlannedDurationSeconds())
                n = con(e, s, e.plannedReps(), e.plannedDurationSeconds() + 1);
            else if (s < rs)
                n = con(e, (short) (s + 1), e.plannedReps(), e.plannedDurationSeconds());
            if (n == null) continue;
            double pct = 100.0 * (n.volume(p.divisor()) - e.volume(p.divisor())) / v;
            if (minimo == null || pct < minimo) minimo = pct;
        }
        return minimo;
    }

    /** Progresion ordinaria: las opciones de un ejercicio, de menor a mayor cambio relativo. */
    List<PasoProgresion> progresiones(PlannedWorkout s, PlanDraft.DraftWorkout nueva,
                                              PlanGenerationContext context, Map<Long, CandidateExercise> elegibles,
                                              Parametros p, int base, int techo, int tope, String estadoReserva,
                                              Diagnostico diag) {
        var actuales = nueva.exercises();
        int v = volumen(actuales, p.divisor());
        record Opcion(int i, PlanDraft.DraftExercise nuevo, double pctEjercicio, double pctSesion, String paso) {}
        var opciones = new ArrayList<Opcion>();
        var motivos = new ArrayList<ProgresionSinPaso.Ejercicio>();   // solo diagnostico (V32)
        for (int i = 0; i < actuales.size(); i++) {
            var e = actuales.get(i);
            if (e.prescriptionType() != PrescriptionType.SETS_REPS || e.plannedReps() == null) {
                motivos.add(ProgresionSinPaso.Ejercicio.sinPaso(e.exerciseId(),
                        ProgresionSinPaso.MotivoEjercicio.NO_SETS_REPS, dosis(e)));
                continue;
            }
            var c = elegibles.get(e.exerciseId());
            var rango = rango(e, c, context);
            if (rango == null) {
                motivos.add(ProgresionSinPaso.Ejercicio.sinPaso(e.exerciseId(),
                        ProgresionSinPaso.MotivoEjercicio.SIN_RANGO, dosis(e)));
                continue;
            }
            short s0 = e.plannedSets() == null ? 1 : e.plannedSets();
            PlanDraft.DraftExercise n;
            double pctEj;
            String descripcion;
            if (e.plannedReps() < rango.repsMax()) {
                n = con(e, s0, (short) (e.plannedReps() + 1), null);
                pctEj = 100.0 / e.plannedReps();
                descripcion = "+1 rep";
            } else if (s0 < rango.seriesMax()) {
                n = con(e, (short) (s0 + 1), e.plannedReps(), null);
                pctEj = 100.0 / s0;
                descripcion = "+1 serie";
            } else {
                motivos.add(ProgresionSinPaso.Ejercicio.sinPaso(e.exerciseId(),
                        ProgresionSinPaso.MotivoEjercicio.RANGO_AGOTADO, dosis(e)));
                continue;
            }
            if (!rango.admite(n)) {
                motivos.add(new ProgresionSinPaso.Ejercicio(e.exerciseId(),
                        ProgresionSinPaso.MotivoEjercicio.DOSIS_NO_ADMITIDA, dosis(e), descripcion,
                        n.volume(p.divisor()) - e.volume(p.divisor()), null, null, null));
                continue;
            }
            opciones.add(new Opcion(i, n, pctEj, v == 0 ? 100 : 100.0 * (n.volume(p.divisor()) - e.volume(p.divisor())) / v,
                    descripcion));
        }
        opciones.sort(Comparator.comparingDouble(Opcion::pctEjercicio).thenComparingDouble(Opcion::pctSesion)
                .thenComparingInt(Opcion::i));
        var pasos = new ArrayList<PasoProgresion>();
        for (var o : opciones) {
            var e = actuales.get(o.i());
            int delta = o.nuevo().volume(p.divisor()) - e.volume(p.divisor());
            if (o.pctSesion() > p.pasoOrdinarioPct()) {   // no se fuerza
                motivos.add(new ProgresionSinPaso.Ejercicio(e.exerciseId(),
                        ProgresionSinPaso.MotivoEjercicio.PASO_SUPERA_LIMITE, dosis(e), o.paso(), delta,
                        ProgresionSinPaso.redondeo(o.pctSesion()), null, null));
                continue;
            }
            var lista = new ArrayList<>(actuales);
            lista.set(o.i(), o.nuevo());
            int nv = volumen(lista, p.divisor());
            if (nv > tope) {
                motivos.add(new ProgresionSinPaso.Ejercicio(e.exerciseId(), tope < techo
                        ? ProgresionSinPaso.MotivoEjercicio.SUPERA_TECHO_CON_RESERVA
                        : ProgresionSinPaso.MotivoEjercicio.SUPERA_TECHO, dosis(e), o.paso(), delta,
                        ProgresionSinPaso.redondeo(o.pctSesion()), nv, tope));
                continue;
            }
            pasos.add(paso(s, PasoProgresion.Tipo.PROGRESION, o.nuevo().exerciseId(), o.i(), actuales.get(o.i()),
                    o.nuevo(), v, nv, base, techo, estadoReserva, nueva, lista, context));
        }
        if (diag != null) diag.ejercicios(motivos);
        return pasos;
    }

    /** "SxR" para el diagnostico; null si no es de series y repeticiones. */
    private static String dosis(PlanDraft.DraftExercise e) {
        if (e.plannedReps() == null) return null;
        return (e.plannedSets() == null ? 1 : e.plannedSets()) + "x" + e.plannedReps();
    }

    /** El rango de D-P3 para la dosis actual, o null si no se reconoce su dosis base. */
    record Rango(MvpDosePolicy.Dosis exigida4D, CapabilityPrescriptionPolicy.Dosis capacidad,
                         short seriesMax, short repsMax, int minReps, int maxReps) {
        boolean admite(PlanDraft.DraftExercise n) {
            return exigida4D != null
                    ? ProgresionDosisPolicy.admite4D(exigida4D, n, DosisAutorizada.Origen.PASO)
                    : ProgresionDosisPolicy.admiteCapacidad(capacidad, n, DosisAutorizada.Origen.PASO, minReps, maxReps);
        }
    }

    static Rango rango(PlanDraft.DraftExercise e, CandidateExercise c, PlanGenerationContext ctx) {
        if (c == null || ctx.profile() == null) return null;
        String objetivo = ctx.profile().goalType();
        String nivel = ctx.profile().fitnessLevel();
        var limites = ctx.prescription() == null ? null : ctx.prescription().repLimits();
        int minReps = limites == null ? 0 : limites.minRepsFor(c.bodyPartCode(), nivel);
        int maxReps = limites == null || limites.maxReps() == null ? Integer.MAX_VALUE : limites.maxReps();
        if (MvpDosePolicy.aplicaA(objetivo)) {
            var exigida = MvpDosePolicy.dosisPara(MandatorySlot.of(c), c.bodyPartCode()).orElse(null);
            if (exigida == null) return null;
            boolean exacta = Objects.equals(e.plannedSets(), exigida.series())
                    && Objects.equals(e.plannedReps(), exigida.reps())
                    && Objects.equals(e.restSeconds(), exigida.descansoSegundos());
            if (!exacta && !ProgresionDosisPolicy.admite4D(exigida, e, DosisAutorizada.Origen.HEREDADA)) return null;
            short sMax = exigida.relleno()
                    ? (short) Math.max(exigida.series(), CapabilityPrescriptionPolicy.SERIES_MAX_AMPLIACION)
                    : exigida.series();
            return new Rango(exigida, null, sMax, (short) (exigida.reps() + ProgresionDosisPolicy.REPS_EXTRA),
                    minReps, maxReps);
        }
        if (!CapabilityPrescriptionPolicy.gobiernaGeneracion(objetivo)) return null;
        for (var cap : CapabilityPrescriptionPolicy.admisibles(c, objetivo, nivel)) {
            var d = CapabilityPrescriptionPolicy.dosis(cap, c, objetivo, nivel, limites).orElse(null);
            if (d == null || d.reps() == null) continue;
            if (!d.coincideCon(e) && !ProgresionDosisPolicy.admiteCapacidad(d, e, DosisAutorizada.Origen.HEREDADA,
                    minReps, maxReps)) continue;
            if (e.plannedReps() < d.reps()) continue;   // por debajo de la base: eso es recuperacion
            return new Rango(null, d,
                    (short) Math.max(d.seriesMax(), CapabilityPrescriptionPolicy.SERIES_MAX_AMPLIACION),
                    (short) Math.min(maxReps, d.reps() + ProgresionDosisPolicy.REPS_EXTRA), minReps, maxReps);
        }
        return null;
    }

    /** La dosis inicial EXACTA de su clase para el retirado (D-P8), con su carga sugerida de entonces. */
    static PlanDraft.DraftExercise exacta(PlannedWorkoutExercise x, CandidateExercise c,
                                                 PlanGenerationContext ctx) {
        if (ctx.profile() == null) return null;
        String objetivo = ctx.profile().goalType();
        String nivel = ctx.profile().fitnessLevel();
        var limites = ctx.prescription() == null ? null : ctx.prescription().repLimits();
        if (MvpDosePolicy.aplicaA(objetivo)) {
            var d = MvpDosePolicy.dosisPara(MandatorySlot.of(c), c.bodyPartCode()).orElse(null);
            return d == null ? null : new PlanDraft.DraftExercise(x.getExerciseId(), PrescriptionType.SETS_REPS,
                    d.series(), d.reps(), null, x.getTargetLoadKg(), d.descansoSegundos(), x.getNotes());
        }
        var como = new PlanDraft.DraftExercise(x.getExerciseId(), x.getPrescriptionType(), x.getPlannedSets(),
                x.getPlannedReps(), x.getPlannedDurationSeconds(), x.getTargetLoadKg(), x.getRestSeconds(), x.getNotes());
        int minReps = limites == null ? 0 : limites.minRepsFor(c.bodyPartCode(), nivel);
        int maxReps = limites == null || limites.maxReps() == null ? Integer.MAX_VALUE : limites.maxReps();
        for (var cap : CapabilityPrescriptionPolicy.admisibles(c, objetivo, nivel)) {
            var d = CapabilityPrescriptionPolicy.dosis(cap, c, objetivo, nivel, limites).orElse(null);
            if (d == null) continue;
            if (d.coincideCon(como) || ProgresionDosisPolicy.admiteCapacidad(d, como,
                    DosisAutorizada.Origen.HEREDADA, minReps, maxReps))
                return new PlanDraft.DraftExercise(x.getExerciseId(), d.tipo(), d.series(), d.reps(), d.segundos(),
                        x.getTargetLoadKg(), d.descanso(), x.getNotes());
        }
        return null;
    }

    private PasoProgresion paso(PlannedWorkout s, PasoProgresion.Tipo tipo, Long exerciseId, int posicion,
                                PlanDraft.DraftExercise antes, PlanDraft.DraftExercise despues, int v, int nv,
                                int base, int techo, String estadoReserva, PlanDraft.DraftWorkout nueva,
                                List<PlanDraft.DraftExercise> lista, PlanGenerationContext context) {
        var borrador = new PlanDraft.DraftWorkout(nueva.scheduledDate(), nueva.focus(), nueva.name(), 0, lista);
        int estimados = estimador.estimateMinutes(borrador, context.prescription());
        // Los minutos no bajan en un paso que sube (D-P7): los que estima el estimador, o los de antes.
        var contenido = new PlanDraft.DraftWorkout(nueva.scheduledDate(), nueva.focus(), nueva.name(),
                Math.max(nueva.expectedDurationMinutes(), estimados), List.copyOf(lista));
        return new PasoProgresion(s.getId(), tipo, exerciseId, posicion, PasoProgresion.Dosis.de(antes),
                PasoProgresion.Dosis.de(despues), v, nv, base, techo, estadoReserva, contenido);
    }

    // =======================================================================
    // Utilidades
    // =======================================================================

    private static List<PlanDraft.DraftExercise> ejercicios(PlannedWorkout w) {
        return w.exercisesView().stream()
                .sorted(Comparator.comparing(PlannedWorkoutExercise::getExerciseOrder))
                .map(e -> new PlanDraft.DraftExercise(e.getExerciseId(), e.getPrescriptionType(), e.getPlannedSets(),
                        e.getPlannedReps(), e.getPlannedDurationSeconds(), e.getTargetLoadKg(), e.getRestSeconds(),
                        e.getNotes()))
                .toList();
    }

    private static int volumen(List<PlanDraft.DraftExercise> lista, int divisor) {
        return lista.stream().mapToInt(e -> e.volume(divisor)).sum();
    }

    private static int posicion(List<PlanDraft.DraftExercise> lista, Long exerciseId) {
        for (int i = 0; i < lista.size(); i++)
            if (Objects.equals(lista.get(i).exerciseId(), exerciseId)) return i;
        return -1;
    }

    private static PlanDraft.DraftExercise con(PlanDraft.DraftExercise e, short series, Short reps, Integer segundos) {
        return new PlanDraft.DraftExercise(e.exerciseId(), e.prescriptionType(), series, reps,
                segundos == null ? e.plannedDurationSeconds() : segundos, e.targetLoadKg(), e.restSeconds(), e.notes());
    }

    /** {@code d} es menor que {@code o} en alguna dimension y no mayor en ninguna. */
    private static boolean menor(PlannedWorkoutExercise d, PlannedWorkoutExercise o) {
        int[] a = {n(d.getPlannedSets()), n(d.getPlannedReps()), n(d.getPlannedDurationSeconds())};
        int[] b = {n(o.getPlannedSets()), n(o.getPlannedReps()), n(o.getPlannedDurationSeconds())};
        boolean alguna = false;
        for (int i = 0; i < 3; i++) {
            if (a[i] > b[i]) return false;
            if (a[i] < b[i]) alguna = true;
        }
        return alguna;
    }

    private static int n(Number x) {
        return x == null ? 0 : x.intValue();
    }
}
