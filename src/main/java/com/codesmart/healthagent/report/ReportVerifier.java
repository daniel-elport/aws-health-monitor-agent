package com.codesmart.healthagent.report;

import com.codesmart.healthagent.evidence.Evidence;
import com.codesmart.healthagent.evidence.EvidenceLedger;
import com.codesmart.healthagent.report.HealthReport.Confidence;
import com.codesmart.healthagent.report.HealthReport.RejectedClaim;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * No evidence, no claim. Every statement has to cite observations that were really made, and "everything is fine"
 * is only accepted after everything was looked at.
 *
 * <p>This proves that the cited observation exists, not that the conclusion drawn from it is right.
 */
@Component
public final class ReportVerifier {

    public HealthReport verify(DraftReport draft, EvidenceLedger ledger, List<String> services) {
        List<DraftReport.Finding> accepted = new ArrayList<>();
        List<RejectedClaim> rejected = new ArrayList<>();

        for (DraftReport.Finding finding : draft.findings()) {
            missingEvidence(finding.evidence(), ledger).ifPresentOrElse(
                    reason -> rejected.add(new RejectedClaim(finding.claim(), reason)),
                    () -> accepted.add(finding));
        }

        Optional<String> objection = missingEvidence(draft.evidence(), ledger)
                .or(() -> draft.status() == Status.HEALTHY ? notProvenHealthy(ledger, services) : Optional.empty());
        if (objection.isPresent()) {
            rejected.addFirst(new RejectedClaim(draft.explanation(), objection.get()));
            return new HealthReport(Status.UNCLEAR, "No proven answer",
                    "The agent gave an answer that its evidence does not support. Look at the evidence yourself.",
                    List.of(), Confidence.LOW, List.copyOf(accepted), List.copyOf(rejected), List.of(), ledger.all());
        }

        return new HealthReport(draft.status(), draft.headline(), draft.explanation(), draft.evidence(),
                confidence(draft, rejected, ledger), List.copyOf(accepted), List.copyOf(rejected),
                draft.nextSteps(), ledger.all());
    }

    /** Used when the model fails altogether. What the tools found is still worth showing. */
    public HealthReport withoutAnswer(EvidenceLedger ledger) {
        return new HealthReport(Status.UNCLEAR, "The model gave no usable answer",
                "The evidence below was collected before that.",
                List.of(), Confidence.LOW, List.of(), List.of(), List.of(), ledger.all());
    }

    private static Optional<String> missingEvidence(List<String> cited, EvidenceLedger ledger) {
        if (cited.isEmpty()) {
            return Optional.of("No evidence cited");
        }
        List<String> unknown = cited.stream().filter(id -> ledger.find(id).isEmpty()).toList();
        return unknown.isEmpty() ? Optional.empty()
                : Optional.of("Cites evidence that was never collected: " + String.join(", ", unknown));
    }

    private static Optional<String> notProvenHealthy(EvidenceLedger ledger, List<String> services) {
        if (!ledger.alarmsRaised().isEmpty()) {
            return Optional.of("Says healthy, but there was an alarm: " + String.join(", ", ledger.alarmsRaised()));
        }
        if (!ledger.alarmsWereChecked()) {
            return Optional.of("Says healthy without having checked the alarms");
        }
        List<String> notMeasured = ledger.notMeasured(services);
        return notMeasured.isEmpty() ? Optional.empty()
                : Optional.of("Says healthy without having measured: " + String.join(", ", notMeasured));
    }

    /** High needs independent kinds of evidence that agree, and a draft in which nothing was made up. */
    private static Confidence confidence(DraftReport draft, List<RejectedClaim> rejected, EvidenceLedger ledger) {
        if (draft.status() == Status.UNCLEAR) {
            return Confidence.LOW;
        }
        long kinds = draft.evidence().stream().flatMap(id -> ledger.find(id).stream())
                .map(Evidence::kind).distinct().count();
        int kindsForHigh = draft.status() == Status.HEALTHY ? 2 : 3;
        if (kinds >= kindsForHigh && rejected.isEmpty()) {
            return Confidence.HIGH;
        }
        return kinds >= 2 ? Confidence.MEDIUM : Confidence.LOW;
    }
}
