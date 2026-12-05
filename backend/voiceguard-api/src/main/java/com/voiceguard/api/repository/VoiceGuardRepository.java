package com.voiceguard.api.repository;

import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeResult;
import com.voiceguard.api.repository.StoredModels.StoredAgent;
import com.voiceguard.api.repository.StoredModels.StoredBenchmark;
import com.voiceguard.api.repository.StoredModels.StoredDataset;
import com.voiceguard.api.repository.StoredModels.StoredEvaluation;
import com.voiceguard.api.repository.StoredModels.StoredExecutionJob;
import com.voiceguard.api.repository.StoredModels.StoredPolicy;
import com.voiceguard.api.repository.StoredModels.StoredScenarioRecord;
import com.voiceguard.api.repository.StoredModels.StoredTestRun;
import com.voiceguard.api.repository.StoredModels.StoredUser;
import com.voiceguard.api.repository.StoredModels.StoredViolation;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.RunMode;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.BenchmarkMetricsPayload;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import java.util.List;
import java.util.Map;

public interface VoiceGuardRepository {

  StoredUser ensureUser(String id, String email, String passwordHash);

  StoredAgent createAgent(
      String ownerId, String name, String adapterType, Map<String, Object> configJson);

  List<StoredAgent> listAgentsByOwner(String ownerId);

  StoredAgent getAgentByIdForOwner(String agentId, String ownerId);

  StoredPolicy createOrGetPolicy(PolicyDefinition policy);

  List<StoredPolicy> listPolicies();

  StoredPolicy getPolicyById(String policyId);

  StoredDataset createValidatedDataset(
      String name, String version, DatasetPartition partition, List<Scenario> scenarios);

  List<StoredDataset> listDatasets();

  StoredDataset getDatasetById(String datasetId);

  List<StoredScenarioRecord> listScenarioRecords(String datasetId);

  CreateRunResult createTestRunWithJobs(
      String ownerId,
      String agentId,
      String datasetId,
      String policyId,
      RunMode mode,
      Map<String, Object> configJson);

  List<StoredTestRun> listTestRunsForOwner(String ownerId);

  StoredTestRun getTestRunForOwner(String runId, String ownerId);

  List<StoredExecutionJob> listJobsForRun(String runId);

  StoredExecutionJob claimJob(String jobId);

  void markJobRetryable(String jobId, String lastError);

  void recordAttempt(
      String jobId,
      int attemptNumber,
      String status,
      String errorCode,
      String errorMessage,
      Long latencyMs);

  StoredTestRun cancelTestRun(String runId, String ownerId);

  SaveFinalOutcomeResult saveFinalJobOutcome(SaveFinalOutcomeInput input);

  StoredEvaluation getEvaluationByIdForOwner(String evaluationId, String ownerId);

  List<StoredEvaluation> listEvaluationsForRun(String runId, String ownerId);

  List<StoredViolation> listViolationsForOwner(
      String ownerId, String runId, Severity severity, String category);

  StoredBenchmark saveBenchmark(String runId, String ownerId, BenchmarkMetricsPayload metrics);

  List<StoredBenchmark> listBenchmarksForOwner(String ownerId);

  StoredBenchmark getBenchmarkByIdForOwner(String benchmarkId, String ownerId);

  record CreateRunResult(StoredTestRun run, List<StoredExecutionJob> jobs) {}
}
