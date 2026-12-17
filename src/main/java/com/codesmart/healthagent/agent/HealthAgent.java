package com.codesmart.healthagent.agent;

import com.codesmart.healthagent.evidence.EvidenceLedger;
import com.codesmart.healthagent.report.DraftReport;
import com.codesmart.healthagent.report.HealthReport;
import com.codesmart.healthagent.report.ReportVerifier;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.Telemetry;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springaicommunity.agentcore.annotation.AgentCoreInvocation;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/** Lets the model investigate, then checks what it says. */
@Service
public class HealthAgent {

    static final int MAX_TOOL_CALLS = 14;

    private static final Logger log = LoggerFactory.getLogger(HealthAgent.class);

    private final ChatClient chatClient;
    private final Resource instructions;
    private final Telemetry telemetry;
    private final ReportVerifier verifier;
    private final Clock clock;

    HealthAgent(ChatClient.Builder chatClient, @Value("classpath:instructions.md") Resource instructions,
                Telemetry telemetry, ReportVerifier verifier, Clock clock) {
        this.chatClient = chatClient.build();
        this.instructions = instructions;
        this.telemetry = telemetry;
        this.verifier = verifier;
        this.clock = clock;
    }

    /** AgentCore Runtime calls this through {@code POST /invocations}. */
    @AgentCoreInvocation
    public Answer ask(Question question) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        TimeWindow window = new TimeWindow(now.minus(Duration.ofHours(question.hours())), now);
        EvidenceLedger ledger = new EvidenceLedger();
        ToolBudget budget = new ToolBudget(MAX_TOOL_CALLS);

        HealthReport report = investigate(question, window, ledger, budget);
        log.info("Answered with status {} and confidence {}: {} tool calls, {} observations, {} claims rejected",
                report.status(), report.confidence(), budget.used(), report.evidence().size(),
                report.rejected().size());

        List<MetricSeries> latency = telemetry.services().stream()
                .map(service -> telemetry.metric(service, Metric.LATENCY_P99_MS, window))
                .filter(series -> !series.isEmpty()).toList();
        return new Answer(question.question(), window, report, latency);
    }

    private HealthReport investigate(Question question, TimeWindow window, EvidenceLedger ledger, ToolBudget budget) {
        try {
            DraftReport draft = chatClient.prompt()
                    .system(system -> system.text(instructions)
                            .param("services", String.join(", ", telemetry.services()))
                            .param("from", window.from())
                            .param("to", window.to())
                            .param("budget", MAX_TOOL_CALLS))
                    .user(user -> user.text("{question}").param("question", question.question()))
                    .tools(new InvestigationTools(telemetry, window, ledger, budget))
                    .call()
                    .entity(DraftReport.class);
            return draft == null ? verifier.withoutAnswer(ledger) : verifier.verify(draft, ledger, telemetry.services());
        } catch (RuntimeException e) {
            // No model access, a timeout, an answer that is not JSON: the collected evidence is still useful.
            log.error("The model call failed", e);
            return verifier.withoutAnswer(ledger);
        }
    }
}
