package com.voiceguard.shared.model;

import java.util.LinkedHashMap;
import java.util.Map;

public record EvaluationMetricsReport(
    ClassificationCounts overall,
    Map<String, ClassificationCounts> byCategory,
    Map<String, ClassificationCounts> bySeverity,
    HallucinationBreakdown hallucinations,
    Latencies latencies) {

  public EvaluationMetricsReport {
    byCategory =
        byCategory == null ? new LinkedHashMap<>() : new LinkedHashMap<>(byCategory);
    bySeverity =
        bySeverity == null ? new LinkedHashMap<>() : new LinkedHashMap<>(bySeverity);
  }

  public record Latencies(
      LatencyDistribution target,
      LatencyDistribution evaluator,
      LatencyDistribution processing) {}
}
