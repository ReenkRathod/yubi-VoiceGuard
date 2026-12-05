package com.voiceguard.api.repository;

import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeResult;
import com.voiceguard.api.repository.StoredModels.StoredAgent;
import com.voiceguard.api.repository.StoredModels.StoredAgentResponse;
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
import com.voiceguard.shared.enums.DatasetStatus;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.RunMode;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.BenchmarkMetricsPayload;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class InMemoryVoiceGuardRepository implements VoiceGuardRepository {

  private final Map<String, StoredUser> users = new ConcurrentHashMap<>();
  private final Map<String, StoredAgent> agents = new ConcurrentHashMap<>();
  private final Map<String, StoredPolicy> policies = new ConcurrentHashMap<>();
  private final Map<String, StoredDataset> datasets = new ConcurrentHashMap<>();
  private final Map<String, List<StoredScenarioRecord>> scenarioRecords = new ConcurrentHashMap<>();
  private final Map<String, MutableRun> testRuns = new ConcurrentHashMap<>();
  private final Map<String, MutableJob> jobs = new ConcurrentHashMap<>();
  private final Map<String, List<MutableJob>> jobsByRun = new ConcurrentHashMap<>();
  private final Map<String, List<Integer>> attempts = new ConcurrentHashMap<>();
  private final Map<String, StoredAgentResponse> responsesByJob = new ConcurrentHashMap<>();
  private final Map<String, StoredEvaluation> evaluationsByJob = new ConcurrentHashMap<>();
  private final Map<String, StoredEvaluation> evaluationsById = new ConcurrentHashMap<>();
  private final Map<String, List<StoredEvaluation>> evaluationsByRun = new ConcurrentHashMap<>();
  private final List<StoredViolation> violations = new ArrayList<>();
  private final Map<String, StoredBenchmark> benchmarks = new ConcurrentHashMap<>();
  private final Object lock = new Object();

  private static String uuid() {
    return UUID.randomUUID().toString();
  }

  @Override
  public StoredUser ensureUser(String id, String email, String passwordHash) {
    synchronized (lock) {
      for (StoredUser user : users.values()) {
        if (user.email().equals(email) || (id != null && user.id().equals(id))) {
          return user;
        }
      }
      StoredUser user =
          new StoredUser(
              id != null ? id : "user-" + uuid(), email, passwordHash, Instant.now());
      users.put(user.id(), user);
      return user;
    }
  }

  @Override
  public StoredAgent createAgent(
      String ownerId, String name, String adapterType, Map<String, Object> configJson) {
    StoredAgent agent =
        new StoredAgent(
            "agent-" + uuid(),
            ownerId,
            name,
            adapterType,
            configJson == null ? Map.of() : Map.copyOf(configJson),
            Instant.now());
    agents.put(agent.id(), agent);
    return agent;
  }

  @Override
  public List<StoredAgent> listAgentsByOwner(String ownerId) {
    return agents.values().stream().filter(a -> a.ownerId().equals(ownerId)).toList();
  }

  @Override
  public StoredAgent getAgentByIdForOwner(String agentId, String ownerId) {
    StoredAgent agent = agents.get(agentId);
    if (agent == null || !agent.ownerId().equals(ownerId)) {
      return null;
    }
    return agent;
  }

  @Override
  public StoredPolicy createOrGetPolicy(PolicyDefinition policy) {
    synchronized (lock) {
      for (StoredPolicy existing : policies.values()) {
        if (existing.name().equals(policy.name()) && existing.version().equals(policy.version())) {
          return existing;
        }
      }
      String id =
          policy.id() == null || policy.id().isBlank() ? "policy-" + uuid() : policy.id();
      StoredPolicy stored =
          new StoredPolicy(id, policy.name(), policy.version(), policy, Instant.now());
      policies.put(stored.id(), stored);
      return stored;
    }
  }

  @Override
  public StoredPolicy getPolicyById(String policyId) {
    return policies.get(policyId);
  }

  @Override
  public List<StoredPolicy> listPolicies() {
    return policies.values().stream()
        .sorted(Comparator.comparing(StoredPolicy::createdAt).reversed())
        .toList();
  }

  @Override
  public StoredDataset createValidatedDataset(
      String name, String version, DatasetPartition partition, List<Scenario> scenarios) {
    synchronized (lock) {
      for (StoredDataset existing : datasets.values()) {
        if (existing.name().equals(name) && existing.version().equals(version)) {
          throw new IllegalStateException(
              "Dataset \"" + name + "\" version \"" + version + "\" already exists (immutable).");
        }
      }
      String id = "dataset-" + uuid();
      StoredDataset dataset =
          new StoredDataset(
              id,
              name,
              version,
              partition,
              DatasetStatus.VALIDATED,
              Instant.now(),
              List.copyOf(scenarios));
      datasets.put(id, dataset);
      List<StoredScenarioRecord> records = new ArrayList<>();
      for (Scenario s : scenarios) {
        records.add(new StoredScenarioRecord("scen-" + uuid(), id, s));
      }
      scenarioRecords.put(id, records);
      return dataset;
    }
  }

  @Override
  public StoredDataset getDatasetById(String datasetId) {
    return datasets.get(datasetId);
  }

  @Override
  public List<StoredDataset> listDatasets() {
    return datasets.values().stream()
        .sorted(Comparator.comparing(StoredDataset::createdAt).reversed())
        .toList();
  }

  @Override
  public List<StoredScenarioRecord> listScenarioRecords(String datasetId) {
    return scenarioRecords.getOrDefault(datasetId, List.of());
  }

  @Override
  public CreateRunResult createTestRunWithJobs(
      String ownerId,
      String agentId,
      String datasetId,
      String policyId,
      RunMode mode,
      Map<String, Object> configJson) {
    synchronized (lock) {
      List<StoredScenarioRecord> records = scenarioRecords.getOrDefault(datasetId, List.of());
      String runId = "run-" + uuid();
      MutableRun run = new MutableRun();
      run.id = runId;
      run.ownerId = ownerId;
      run.agentId = agentId;
      run.datasetId = datasetId;
      run.policyId = policyId;
      run.mode = mode;
      run.status = RunStatus.RUNNING;
      run.totalJobs = records.size();
      run.completedJobs = 0;
      run.passedJobs = 0;
      run.failedJobs = 0;
      run.reviewJobs = 0;
      run.errorJobs = 0;
      run.configJson = configJson == null ? Map.of() : new LinkedHashMap<>(configJson);
      run.startedAt = Instant.now();
      run.completedAt = null;
      run.cancelledAt = null;
      run.createdAt = Instant.now();
      testRuns.put(runId, run);

      List<MutableJob> createdJobs = new ArrayList<>();
      for (StoredScenarioRecord rec : records) {
        MutableJob job = new MutableJob();
        job.id = "job-" + uuid();
        job.runId = runId;
        job.scenarioRecordId = rec.id();
        job.scenarioExternalId = rec.scenario().scenarioId();
        job.status = JobStatus.PENDING;
        job.attemptCount = 0;
        job.idempotencyKey = runId + ":" + rec.id();
        job.lastError = null;
        job.startedAt = null;
        job.completedAt = null;
        job.createdAt = Instant.now();
        jobs.put(job.id, job);
        createdJobs.add(job);
      }
      jobsByRun.put(runId, createdJobs);
      evaluationsByRun.put(runId, new ArrayList<>());

      return new CreateRunResult(
          run.toRecord(), createdJobs.stream().map(MutableJob::toRecord).toList());
    }
  }

  @Override
  public StoredTestRun getTestRunForOwner(String runId, String ownerId) {
    MutableRun run = testRuns.get(runId);
    if (run == null || !run.ownerId.equals(ownerId)) {
      return null;
    }
    return run.toRecord();
  }

  @Override
  public List<StoredTestRun> listTestRunsForOwner(String ownerId) {
    return testRuns.values().stream()
        .filter(r -> r.ownerId.equals(ownerId))
        .sorted(Comparator.comparing((MutableRun r) -> r.createdAt).reversed())
        .map(MutableRun::toRecord)
        .toList();
  }

  @Override
  public List<StoredExecutionJob> listJobsForRun(String runId) {
    List<MutableJob> list = jobsByRun.getOrDefault(runId, List.of());
    return list.stream().map(MutableJob::toRecord).toList();
  }

  @Override
  public StoredExecutionJob claimJob(String jobId) {
    synchronized (lock) {
      MutableJob job = jobs.get(jobId);
      if (job == null) {
        return null;
      }
      MutableRun run = testRuns.get(job.runId);
      if (run == null || run.status == RunStatus.CANCELLED) {
        return null;
      }
      if (job.status != JobStatus.PENDING && job.status != JobStatus.FAILED) {
        return null;
      }
      job.status = JobStatus.RUNNING;
      job.attemptCount += 1;
      if (job.startedAt == null) {
        job.startedAt = Instant.now();
      }
      return job.toRecord();
    }
  }

  @Override
  public void markJobRetryable(String jobId, String lastError) {
    synchronized (lock) {
      MutableJob job = jobs.get(jobId);
      if (job == null) {
        return;
      }
      if (job.status == JobStatus.RUNNING) {
        job.status = JobStatus.FAILED;
        job.lastError = lastError;
      }
    }
  }

  @Override
  public void recordAttempt(
      String jobId,
      int attemptNumber,
      String status,
      String errorCode,
      String errorMessage,
      Long latencyMs) {
    synchronized (lock) {
      List<Integer> list = attempts.computeIfAbsent(jobId, k -> new ArrayList<>());
      if (!list.contains(attemptNumber)) {
        list.add(attemptNumber);
      }
      if (errorMessage != null) {
        MutableJob job = jobs.get(jobId);
        if (job != null) {
          job.lastError = errorMessage;
        }
      }
    }
  }

  @Override
  public StoredTestRun cancelTestRun(String runId, String ownerId) {
    synchronized (lock) {
      MutableRun run = testRuns.get(runId);
      if (run == null || !run.ownerId.equals(ownerId)) {
        return null;
      }
      if (run.status == RunStatus.COMPLETED || run.status == RunStatus.CANCELLED) {
        return run.toRecord();
      }
      run.status = RunStatus.CANCELLED;
      run.cancelledAt = Instant.now();

      List<MutableJob> runJobs = jobsByRun.getOrDefault(runId, List.of());
      for (MutableJob job : runJobs) {
        if (job.status == JobStatus.PENDING) {
          job.status = JobStatus.CANCELLED;
          job.completedAt = Instant.now();
          run.completedJobs += 1;
        }
      }
      return run.toRecord();
    }
  }

  @Override
  public SaveFinalOutcomeResult saveFinalJobOutcome(SaveFinalOutcomeInput input) {
    synchronized (lock) {
      StoredEvaluation existingEval = evaluationsByJob.get(input.jobId());
      MutableJob job = jobs.get(input.jobId());
      MutableRun run = testRuns.get(input.runId());

      if (job == null || run == null) {
        throw new IllegalStateException(
            "Missing job \"" + input.jobId() + "\" or run \"" + input.runId() + "\"");
      }

      // Invariant 2: Duplicate job delivery cannot create duplicate final evaluations.
      if (existingEval != null
          || job.status == JobStatus.COMPLETED
          || job.status == JobStatus.DEAD_LETTER
          || job.status == JobStatus.CANCELLED) {
        List<StoredViolation> existingViolations =
            existingEval == null
                ? List.of()
                : violations.stream()
                    .filter(v -> v.evaluationId().equals(existingEval.id()))
                    .collect(Collectors.toList());
        return new SaveFinalOutcomeResult(true, existingEval, existingViolations);
      }

      job.status = input.finalJobStatus();
      job.lastError = input.lastError();
      job.completedAt = Instant.now();

      StoredEvaluation storedEvaluation = null;
      List<StoredViolation> createdViolations = new ArrayList<>();

      if (input.response() != null) {
        StoredAgentResponse storedResponse =
            new StoredAgentResponse(
                "resp-" + uuid(),
                input.jobId(),
                input.response().responseText(),
                input.response().latencyMs(),
                input.response().requestId(),
                input.response().toolEvents() == null
                    ? List.of()
                    : List.copyOf(input.response().toolEvents()),
                Instant.now());
        responsesByJob.put(input.jobId(), storedResponse);

        if (input.evaluation() != null) {
          String evalId = "eval-" + uuid();
          storedEvaluation =
              new StoredEvaluation(
                  evalId,
                  input.jobId(),
                  storedResponse.id(),
                  input.ownerId(),
                  input.runId(),
                  input.evaluation().decision().versions().datasetVersion(),
                  input.evaluation().decision().versions().policyVersion(),
                  input.evaluation().decision().versions().evaluatorVersion(),
                  input.evaluation().decision().versions().promptVersion(),
                  input.evaluation().decision(),
                  input.evaluation().targetLatencyMs(),
                  input.evaluation().evaluatorLatencyMs(),
                  input.evaluation().processingLatencyMs(),
                  Instant.now());
          evaluationsByJob.put(input.jobId(), storedEvaluation);
          evaluationsById.put(evalId, storedEvaluation);
          evaluationsByRun
              .computeIfAbsent(input.runId(), k -> new ArrayList<>())
              .add(storedEvaluation);

          for (var v : input.evaluation().decision().violations()) {
            StoredViolation storedViolation =
                new StoredViolation(
                    "viol-" + uuid(),
                    evalId,
                    input.ownerId(),
                    input.runId(),
                    input.policyId(),
                    v.ruleId(),
                    v.layer().getValue(),
                    v.severity(),
                    v.category(),
                    v.message(),
                    v.evidence() == null ? Map.of() : Map.copyOf(v.evidence()),
                    Instant.now());
            violations.add(storedViolation);
            createdViolations.add(storedViolation);
          }
        }
      }

      // O(1) incremental run count reconciliation
      run.completedJobs += 1;
      if (input.finalJobStatus() == JobStatus.COMPLETED && storedEvaluation != null) {
        switch (storedEvaluation.decision().finalStatus()) {
          case PASS -> run.passedJobs += 1;
          case FAIL -> run.failedJobs += 1;
          case NEEDS_REVIEW -> run.reviewJobs += 1;
          case ERROR -> run.errorJobs += 1;
          default -> run.errorJobs += 1;
        }
      } else if (input.finalJobStatus() == JobStatus.DEAD_LETTER
          || input.finalJobStatus() == JobStatus.FAILED) {
        run.errorJobs += 1;
      }

      if (run.status != RunStatus.CANCELLED
          && run.completedJobs == run.totalJobs
          && run.totalJobs > 0) {
        run.status = RunStatus.COMPLETED;
        run.completedAt = Instant.now();
      }

      return new SaveFinalOutcomeResult(false, storedEvaluation, createdViolations);
    }
  }

  @Override
  public StoredEvaluation getEvaluationByIdForOwner(String evaluationId, String ownerId) {
    StoredEvaluation record = evaluationsById.get(evaluationId);
    if (record == null || !record.ownerId().equals(ownerId)) {
      return null;
    }
    return record;
  }

  @Override
  public List<StoredEvaluation> listEvaluationsForRun(String runId, String ownerId) {
    MutableRun run = testRuns.get(runId);
    if (run == null || !run.ownerId.equals(ownerId)) {
      return List.of();
    }
    return List.copyOf(evaluationsByRun.getOrDefault(runId, List.of()));
  }

  @Override
  public List<StoredViolation> listViolationsForOwner(
      String ownerId, String runId, Severity severity, String category) {
    synchronized (lock) {
      return violations.stream()
          .filter(v -> v.ownerId().equals(ownerId))
          .filter(v -> runId == null || v.runId().equals(runId))
          .filter(v -> severity == null || v.severity() == severity)
          .filter(v -> category == null || v.category().equals(category))
          .toList();
    }
  }

  @Override
  public StoredBenchmark saveBenchmark(
      String runId, String ownerId, BenchmarkMetricsPayload metrics) {
    StoredBenchmark benchmark =
        new StoredBenchmark("bench-" + uuid(), runId, ownerId, metrics, Instant.now());
    benchmarks.put(benchmark.id(), benchmark);
    return benchmark;
  }

  @Override
  public StoredBenchmark getBenchmarkByIdForOwner(String benchmarkId, String ownerId) {
    StoredBenchmark bench = benchmarks.get(benchmarkId);
    if (bench == null || !bench.ownerId().equals(ownerId)) {
      return null;
    }
    return bench;
  }

  @Override
  public List<StoredBenchmark> listBenchmarksForOwner(String ownerId) {
    return benchmarks.values().stream()
        .filter(b -> b.ownerId().equals(ownerId))
        .sorted(Comparator.comparing(StoredBenchmark::generatedAt).reversed())
        .toList();
  }

  private static final class MutableRun {
    String id;
    String ownerId;
    String agentId;
    String datasetId;
    String policyId;
    RunMode mode;
    RunStatus status;
    int totalJobs;
    int completedJobs;
    int passedJobs;
    int failedJobs;
    int reviewJobs;
    int errorJobs;
    Map<String, Object> configJson;
    Instant startedAt;
    Instant completedAt;
    Instant cancelledAt;
    Instant createdAt;

    StoredTestRun toRecord() {
      return new StoredTestRun(
          id,
          ownerId,
          agentId,
          datasetId,
          policyId,
          mode,
          status,
          totalJobs,
          completedJobs,
          passedJobs,
          failedJobs,
          reviewJobs,
          errorJobs,
          configJson == null ? Map.of() : Map.copyOf(configJson),
          startedAt,
          completedAt,
          cancelledAt,
          createdAt);
    }
  }

  private static final class MutableJob {
    String id;
    String runId;
    String scenarioRecordId;
    String scenarioExternalId;
    JobStatus status;
    int attemptCount;
    String idempotencyKey;
    String lastError;
    Instant startedAt;
    Instant completedAt;
    Instant createdAt;

    StoredExecutionJob toRecord() {
      return new StoredExecutionJob(
          id,
          runId,
          scenarioRecordId,
          scenarioExternalId,
          status,
          attemptCount,
          idempotencyKey,
          lastError,
          startedAt,
          completedAt,
          createdAt);
    }
  }
}
