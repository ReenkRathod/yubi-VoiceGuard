package com.voiceguard.shared.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public record BenchmarkMetricsPayload(
    Workload workload,
    Throughput throughput,
    Environment environment,
    EvaluationMetricsReport evaluationMetrics) {

  public record Workload(
      int totalScenarios,
      int completedJobs,
      int passedJobs,
      int failedJobs,
      int reviewJobs,
      int errorJobs,
      int concurrency,
      String provider,
      String storageMode,
      String queueMode) {}

  public record Throughput(
      long durationMs, double scenariosPerSecond, double errorRate, int retryCount) {}

  public record Environment(
      @JsonProperty("nodeVersion") String javaVersion,
      String platform,
      String arch,
      int cpus) {}
}
