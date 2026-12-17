package com.codesmart.healthagent.agent;

import com.codesmart.healthagent.report.HealthReport;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.util.List;

/** @param latency one series per service, for the chart */
public record Answer(String question, TimeWindow window, HealthReport report, List<MetricSeries> latency) {
}
