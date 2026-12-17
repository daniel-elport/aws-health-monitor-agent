package com.codesmart.healthagent.telemetry;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public record MetricSeries(String service, Metric metric, List<Point> points) {

    public record Point(Instant at, double value) {
    }

    public MetricSeries {
        points = List.copyOf(points);
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }

    public Point highest() {
        return points.stream().max(Comparator.comparingDouble(Point::value)).orElseThrow();
    }

    public Point lowest() {
        return points.stream().min(Comparator.comparingDouble(Point::value)).orElseThrow();
    }

    /** What is normal in this window. Unlike the mean, a short spike does not move it. */
    public double median() {
        double[] sorted = points.stream().mapToDouble(Point::value).sorted().toArray();
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
    }
}
