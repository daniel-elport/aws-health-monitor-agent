package com.codesmart.healthagent.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.codesmart.healthagent.evidence.Evidence;
import com.codesmart.healthagent.evidence.Evidence.Kind;
import com.codesmart.healthagent.evidence.EvidenceLedger;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.Telemetry;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InvestigationToolsTest {

    private static final TimeWindow WINDOW =
            new TimeWindow(Instant.parse("2026-12-01T04:00:00Z"), Instant.parse("2026-12-01T06:00:00Z"));

    private final Telemetry telemetry = mock();
    private final EvidenceLedger ledger = new EvidenceLedger();
    private final InvestigationTools tools = new InvestigationTools(telemetry, WINDOW, ledger, new ToolBudget(2));

    @BeforeEach
    void oneService() {
        when(telemetry.services()).thenReturn(List.of("shop"));
    }

    @Test
    void findingNothingIsEvidenceToo() {
        when(telemetry.alarms(WINDOW)).thenReturn(List.of());

        assertThat(tools.listAlarms()).isEqualTo("[E1] 06:00 No alarm was active between 04:00 and 06:00 UTC");
        assertThat(ledger.all()).extracting(Evidence::kind).containsExactly(Kind.NOTHING_FOUND);
        assertThat(ledger.alarmsWereChecked()).isTrue();
    }

    @Test
    void aFailedLookupIsNotMistakenForAQuietNight() {
        when(telemetry.alarms(WINDOW)).thenThrow(new IllegalStateException("access denied"));
        when(telemetry.metric("shop", Metric.CPU_PERCENT, WINDOW)).thenThrow(new IllegalStateException("throttled"));

        assertThat(tools.listAlarms()).contains("failed").doesNotContain("access denied");
        tools.readMetric("shop", Metric.CPU_PERCENT);

        assertThat(ledger.all()).isEmpty();
        assertThat(ledger.alarmsWereChecked()).isFalse();
        assertThat(ledger.notMeasured(List.of("shop"))).containsExactly("shop");
    }

    @Test
    void stopsWhenTheBudgetIsSpent() {
        when(telemetry.logs(anyString(), anyString(), any(), anyInt())).thenReturn(List.of());
        tools.searchLogs("shop", "a");
        tools.searchLogs("shop", "b");

        assertThat(tools.searchLogs("shop", "c")).isEqualTo(InvestigationTools.BUDGET_SPENT);
        assertThat(ledger.all()).hasSize(2);
    }

    @Test
    void anUnknownServiceCostsNothingAndHelpsTheModelAlong() {
        assertThat(tools.searchLogs("shpo", "")).isEqualTo("Unknown service 'shpo'. Known: shop");
        assertThat(ledger.all()).isEmpty();
    }
}
