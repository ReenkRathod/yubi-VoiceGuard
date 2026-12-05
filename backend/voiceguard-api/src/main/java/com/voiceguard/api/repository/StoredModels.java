package com.voiceguard.api.repository;

import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.DatasetStatus;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.RunMode;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.BenchmarkMetricsPayload;
import com.voiceguard.shared.model.EvaluationDecision;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ToolEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class StoredModels {

  private StoredModels() {}

  public record StoredUser(String id, String email, String passwordHash, Instant createdAt) {}

  public record StoredAgent(
      String id,
      String ownerId,
      String name,
      String adapterType,
      Map<String, Object> configJson,
      Instant createdAt) {}

  public record StoredPolicy(
      String id, String name, String version, PolicyDefinition contentJson, Instant createdAt) {}

  public record StoredDataset(
      String id,
      String name,
      String version,
      DatasetPartition partition,
      DatasetStatus status,
      Instant createdAt,
      List<Scenario> scenarios) {}

  public record StoredScenarioRecord(String id, String datasetId, Scenario scenario) {}

  public record StoredTestRun(
      String id,
      String ownerId,
      String agentId,
      String datasetId,
      String policyId,
      RunMode mode,
      RunStatus status,
      int totalJobs,
      int completedJobs,
      int passedJobs,
      int failedJobs,
      int reviewJobs,
      int errorJobs,
      Map<String, Object> configJson,
      Instant startedAt,
      Instant completedAt,
      Instant cancelledAt,
      Instant createdAt) {}

  public record StoredExecutionJob(
      String id,
      String runId,
      String scenarioRecordId,
      String scenarioExternalId,
      JobStatus status,
      int attemptCount,
      String idempotencyKey,
      String lastError,
      Instant startedAt,
      Instant completedAt,
      Instant createdAt) {}

  public record StoredAgentResponse(
      String id,
      String jobId,
      String responseText,
      long latencyMs,
      String requestId,
      List<ToolEvent> toolEvents,
      Instant createdAt) {}

  public record StoredEvaluation(
      String id,
      String jobId,
      String responseId,
      String ownerId,
      String runId,
      String datasetVersion,
      String policyVersion,
      String evaluatorVersion,
      String promptVersion,
      EvaluationDecision decision,
      long targetLatencyMs,
      long evaluatorLatencyMs,
      long processingLatencyMs,
      Instant createdAt) {}

  public record StoredViolation(
      String id,
      String evaluationId,
      String ownerId,
      String runId,
      String policyId,
      String ruleId,
      String layer,
      Severity severity,
      String category,
      String message,
      Map<String, Object> evidence,
      Instant createdAt) {}

  public record StoredBenchmark(
      String id,
      String runId,
      String ownerId,
      BenchmarkMetricsPayload metrics,
      Instant generatedAt) {}

  public record SaveFinalOutcomeInput(
      String jobId,
      String runId,
      String ownerId,
      String policyId,
      JobStatus finalJobStatus,
      String lastError,
      ResponsePayload response,
      EvaluationPayload evaluation) {

    public record ResponsePayload(
        String responseText, long latencyMs, String requestId, List<ToolEvent> toolEvents) {}

    public record EvaluationPayload(
        EvaluationDecision decision,
        long targetLatencyMs,
        long evaluatorLatencyMs,
        long processingLatencyMs) {}
  }

  public record SaveFinalOutcomeResult(
      boolean deduplicated, StoredEvaluation evaluation, List<StoredViolation> violations) {}
}
