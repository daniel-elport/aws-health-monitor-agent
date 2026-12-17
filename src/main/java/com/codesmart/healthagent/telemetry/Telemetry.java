package com.codesmart.healthagent.telemetry;

import java.util.List;

/**
 * Read-only view of a running system. There is no method here that changes anything, and that is the point:
 * whatever the model decides to do, this interface is all it can reach.
 */
public interface Telemetry {

    List<String> services();

    List<Alarm> alarms(TimeWindow window);

    List<Change> changes(TimeWindow window);

    MetricSeries metric(String service, Metric metric, TimeWindow window);

    /** An empty filter asks for errors and warnings. */
    List<LogLine> logs(String service, String contains, TimeWindow window, int limit);
}
