package com.codesmart.healthagent.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.codesmart.healthagent.evidence.Evidence.Kind;
import com.codesmart.healthagent.evidence.EvidenceLedger;
import com.codesmart.healthagent.report.DraftReport.Finding;
import com.codesmart.healthagent.report.HealthReport.Confidence;
import com.codesmart.healthagent.telemetry.Alarm;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ReportVerifierTest {

    private static final Instant NOW = Instant.parse("2026-12-01T03:00:00Z");
    private static final List<String> SERVICES = List.of("checkout", "inventory");

    private final ReportVerifier verifier = new ReportVerifier();
    private final EvidenceLedger ledger = new EvidenceLedger();

    private String change;
    private String metric;
    private String log;

    @BeforeEach
    void collectEvidence() {
        change = ledger.record(Kind.CHANGE, NOW, "pool changed").id();
        metric = ledger.record(Kind.METRIC, NOW, "latency up").id();
        log = ledger.record(Kind.LOG, NOW, "timeout").id();
    }

    @Nested
    class Incidents {

        @Test
        void threeIndependentKindsOfEvidenceGiveHighConfidence() {
            HealthReport report = verify(incident(List.of(change, metric, log)));

            assertThat(report.status()).isEqualTo(Status.INCIDENT);
            assertThat(report.confidence()).isEqualTo(Confidence.HIGH);
            assertThat(report.rejected()).isEmpty();
        }

        @Test
        void aClaimWithInventedEvidenceIsRemovedAndLowersTheConfidence() {
            HealthReport report = verify(incident(List.of(change, metric, log),
                    new Finding("real", List.of(log)), new Finding("invented", List.of(log, "E42"))));

            assertThat(report.findings()).extracting(Finding::claim).containsExactly("real");
            assertThat(report.rejected()).singleElement().satisfies(rejected -> {
                assertThat(rejected.claim()).isEqualTo("invented");
                assertThat(rejected.reason()).contains("E42");
            });
            assertThat(report.confidence()).isEqualTo(Confidence.MEDIUM);
        }

        @Test
        void aCauseWithoutEvidenceIsNotPresentedAsAnAnswer() {
            HealthReport report = verify(incident(List.of()));

            assertThat(report.status()).isEqualTo(Status.UNCLEAR);
            assertThat(report.explanation()).doesNotContain("the cause");
            assertThat(report.nextSteps()).isEmpty();
            assertThat(report.evidence()).hasSize(3);
        }
    }

    @Nested
    class AllIsWell {

        @Test
        void isAcceptedAfterAlarmsAndEveryServiceWereChecked() {
            ledger.alarmsChecked(List.of());
            SERVICES.forEach(ledger::measured);

            assertThat(verify(healthy()).status()).isEqualTo(Status.HEALTHY);
        }

        @Test
        void isRejectedWhileAnAlarmIsInTheEvidence() {
            ledger.alarmsChecked(List.of(new Alarm("checkout-latency", "checkout", NOW, Alarm.State.ALARM, "slow")));
            SERVICES.forEach(ledger::measured);

            assertRejected("checkout-latency");
        }

        @Test
        void isRejectedWhenAServiceWasNeverMeasured() {
            ledger.alarmsChecked(List.of());
            ledger.measured("checkout");

            assertRejected("inventory");
        }

        @Test
        void isRejectedWhenNobodyLookedAtTheAlarms() {
            SERVICES.forEach(ledger::measured);

            assertRejected("without having checked the alarms");
        }

        private void assertRejected(String reason) {
            HealthReport report = verify(healthy());
            assertThat(report.status()).isEqualTo(Status.UNCLEAR);
            assertThat(report.rejected()).singleElement()
                    .satisfies(rejected -> assertThat(rejected.reason()).contains(reason));
        }

        private DraftReport healthy() {
            return new DraftReport(Status.HEALTHY, "All fine", "Nothing stands out", List.of(metric), null, null);
        }
    }

    private HealthReport verify(DraftReport draft) {
        return verifier.verify(draft, ledger, SERVICES);
    }

    private static DraftReport incident(List<String> evidence, Finding... findings) {
        return new DraftReport(Status.INCIDENT, "Slow", "This is the cause", evidence, List.of(findings),
                List.of("Roll back"));
    }
}
