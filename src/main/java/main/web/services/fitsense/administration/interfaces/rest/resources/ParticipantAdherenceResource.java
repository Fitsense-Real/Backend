package main.web.services.fitsense.administration.interfaces.rest.resources;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Las semanas medidas de un participante, sin datos personales. */
public record ParticipantAdherenceResource(Long participantId, String participantCode,
                                           LocalDate from, LocalDate to, List<Week> weeks) {

    /**
     * officialAdherencePct = weighted_adherence_pct; NULL en una semana sin plan, nunca 100. withdrawalWeek: semana de
     * la retirada (incompleta); postWithdrawalSessions: sesiones de su medicion iniciadas tras la retirada;
     * primaryAnalysisEligible: false si no es una observacion valida del estudio (SemanasDeInvestigacion). Con la
     * politica FLAG, las semanas no elegibles aparecen marcadas; con EXCLUDE no aparecen.
     */
    public record Week(LocalDate weekStartDate, Integer weekNumber, boolean hasActivePlan,
                       int scheduledWorkouts, int completedWorkouts, int skippedWorkouts,
                       Integer recordedWorkouts, BigDecimal officialAdherencePct,
                       BigDecimal frequencyAdherencePct, BigDecimal workoutAdherencePct,
                       BigDecimal exerciseAdherencePct, BigDecimal registrationCoveragePct,
                       int consecutiveSkips, String dominantSkipReason, String riskLevel,
                       boolean isDropout, boolean withdrawalWeek, int postWithdrawalSessions,
                       boolean primaryAnalysisEligible) {}
}
