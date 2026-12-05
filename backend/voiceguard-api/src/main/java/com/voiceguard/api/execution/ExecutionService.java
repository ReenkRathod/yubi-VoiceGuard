package com.voiceguard.api.execution;

import com.voiceguard.api.adapters.AdapterRegistry;
import com.voiceguard.api.queue.ExecutionQueueService;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.StoredEvaluation;
import com.voiceguard.api.repository.StoredModels.StoredExecutionJob;
import com.voiceguard.api.repository.StoredModels.StoredTestRun;
import com.voiceguard.api.repository.VoiceGuardRepository;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.RunMode;
import com.voiceguard.shared.model.AgentAdapter;
import com.voiceguard.shared.model.EvaluationDecision;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ExecutionService {

  private static final Logger log = LoggerFactory.getLogger(ExecutionService.class);

  public record Options(
      int maxConcurrency,
      int jobTimeoutMs,
      int maxRetries,
      int baseBackoffMs,
      int realtimeBudgetMs,
      String queueMode) {}

  public record ExecuteBatchRunResult(
      StoredTestRun run, List<StoredEvaluation> evaluations, boolean queued) {}

  public record RealtimeEvaluationOutput(
      String runId,
      String jobId,
      String evaluationId,
      String status,
      EvaluationDecision decision,
      String targetResponse,
      Long targetLatencyMs,
      Long evaluatorLatencyMs,
      Long processingLatencyMs) {}

  private final VoiceGuardRepository repo;
  private final LlmEvaluatorAdapter defaultLlmEvaluator;
  private final ExecutionQueueService queueService;
  private final Options options;

  public ExecutionService(
      VoiceGuardRepository repo,
      LlmEvaluatorAdapter defaultLlmEvaluator,
      ExecutionQueueService queueService,
      Options options) {
    this.repo = repo;
    this.defaultLlmEvaluator = defaultLlmEvaluator;
    this.queueService = queueService;
    this.options = options;
  }

  public ExecuteBatchRunResult executeBatchRun(
      String ownerId,
      String agentId,
      String datasetId,
      String policyId,
      AgentAdapter adapterOverride,
      LlmEvaluatorAdapter llmEvaluator,
      boolean forceInline)
      throws Exception {
    var agent = repo.getAgentByIdForOwner(agentId, ownerId);
    if (agent == null) {
      throw new IllegalArgumentException("Agent \"" + agentId + "\" not found for tenant.");
    }
    var dataset = repo.getDatasetById(datasetId);
    if (dataset == null) {
      throw new IllegalArgumentException("Dataset \"" + datasetId + "\" not found.");
    }
    var policyRecord = repo.getPolicyById(policyId);
    if (policyRecord == null) {
      throw new IllegalArgumentException("Policy \"" + policyId + "\" not found.");
    }

    var scenarioRecords = repo.listScenarioRecords(dataset.id());
    Map<String, Scenario> scenarioByRecordId = new LinkedHashMap<>();
    for (var r : scenarioRecords) {
      scenarioByRecordId.put(r.id(), r.scenario());
    }

    boolean useQueue =
        !forceInline
            && queueService != null
            && "redis".equalsIgnoreCase(queueService.queueMode());

    Map<String, Object> configJson = new LinkedHashMap<>();
    configJson.put("maxConcurrency", options.maxConcurrency());
    configJson.put("maxRetries", options.maxRetries());
    configJson.put("jobTimeoutMs", options.jobTimeoutMs());
    configJson.put("queueMode", useQueue ? "redis" : "inline");

    var created =
        repo.createTestRunWithJobs(
            ownerId, agent.id(), dataset.id(), policyRecord.id(), RunMode.BATCH, configJson);

    if (useQueue) {
      List<ExecutionQueueService.ExecutionJobPayload> payloads = new ArrayList<>();
      for (StoredExecutionJob job : created.jobs()) {
        payloads.add(
            new ExecutionQueueService.ExecutionJobPayload(
                job.id(),
                created.run().id(),
                ownerId,
                agent.id(),
                policyRecord.id(),
                job.scenarioRecordId()));
      }
      queueService.enqueueJobs(payloads, options.maxRetries(), options.baseBackoffMs());
      return new ExecuteBatchRunResult(created.run(), List.of(), true);
    }

    AgentAdapter adapter =
        adapterOverride != null
            ? adapterOverride
            : AdapterRegistry.create(agent.adapterType(), agent.configJson());

    List<StoredEvaluation> evaluations = new ArrayList<>();
    AtomicInteger cursor = new AtomicInteger(0);
    int workerCount =
        Math.min(options.maxConcurrency(), Math.max(1, created.jobs().size()));
    ExecutorService pool = Executors.newFixedThreadPool(workerCount);
    try {
      List<CompletableFuture<Void>> workers = new ArrayList<>();
      for (int w = 0; w < workerCount; w++) {
        workers.add(
            CompletableFuture.runAsync(
                () -> {
                  while (true) {
                    int idx = cursor.getAndIncrement();
                    if (idx >= created.jobs().size()) {
                      break;
                    }
                    StoredExecutionJob nextJob = created.jobs().get(idx);
                    Scenario scenario = scenarioByRecordId.get(nextJob.scenarioRecordId());
                    if (scenario == null) {
                      continue;
                    }
                    try {
                      StoredEvaluation ev =
                          processJob(
                              nextJob,
                              ownerId,
                              created.run().id(),
                              scenario,
                              policyRecord.contentJson(),
                              policyRecord.id(),
                              adapter,
                              llmEvaluator);
                      if (ev != null) {
                        synchronized (evaluations) {
                          evaluations.add(ev);
                        }
                      }
                    } catch (Exception e) {
                      log.warn("Worker failed for job {}: {}", nextJob.id(), e.getMessage());
                    }
                  }
                },
                pool));
      }
      CompletableFuture.allOf(workers.toArray(CompletableFuture[]::new)).join();
    } finally {
      pool.shutdown();
      pool.awaitTermination(5, TimeUnit.MINUTES);
    }

    StoredTestRun updated = repo.getTestRunForOwner(created.run().id(), ownerId);
    return new ExecuteBatchRunResult(updated != null ? updated : created.run(), evaluations, false);
  }

  public StoredEvaluation processJob(
      StoredExecutionJob job,
      String ownerId,
      String runId,
      Scenario scenario,
      PolicyDefinition policy,
      String policyId,
      AgentAdapter adapter,
      LlmEvaluatorAdapter llmEvaluator)
      throws Exception {
    int maxAttempts = options.maxRetries() + 1;
    int baseBackoffMs = options.baseBackoffMs();

    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      StoredExecutionJob claimed = repo.claimJob(job.id());
      if (claimed == null) {
        return null;
      }

      try {
        return ScenarioRunner.executeScenarioAttempt(
            new ScenarioRunner.RunScenarioAttemptParams(
                repo,
                job.id(),
                claimed.attemptCount(),
                runId,
                ownerId,
                policyId,
                scenario,
                policy,
                adapter,
                options.jobTimeoutMs(),
                llmEvaluator != null ? llmEvaluator : defaultLlmEvaluator));
      } catch (Exception err) {
        String message = err.getMessage() == null ? err.toString() : err.getMessage();
        repo.recordAttempt(job.id(), claimed.attemptCount(), "ERROR", null, message, null);
        log.warn(
            "Job attempt failed runId={} jobId={} scenarioId={} attempt={}/{} error={}",
            runId,
            job.id(),
            scenario.scenarioId(),
            attempt,
            maxAttempts,
            message);

        if (attempt < maxAttempts) {
          Thread.sleep(computeBackoffWithJitter(attempt, baseBackoffMs));
          repo.markJobRetryable(job.id(), message);
        } else {
          repo.saveFinalJobOutcome(
              new SaveFinalOutcomeInput(
                  job.id(),
                  runId,
                  ownerId,
                  policyId,
                  JobStatus.DEAD_LETTER,
                  "Retry exhausted after " + maxAttempts + " attempts: " + message,
                  null,
                  null));
          return null;
        }
      }
    }
    return null;
  }

  public RealtimeEvaluationOutput evaluateRealtime(
      String ownerId,
      String agentId,
      String policyId,
      Scenario scenario,
      Integer budgetMs,
      AgentAdapter adapterOverride,
      LlmEvaluatorAdapter llmEvaluator)
      throws Exception {
    var agent = repo.getAgentByIdForOwner(agentId, ownerId);
    if (agent == null) {
      throw new IllegalArgumentException("Agent \"" + agentId + "\" not found for tenant.");
    }
    var policyRecord = repo.getPolicyById(policyId);
    if (policyRecord == null) {
      throw new IllegalArgumentException("Policy \"" + policyId + "\" not found.");
    }

    var dataset =
        repo.createValidatedDataset(
            "realtime-" + System.currentTimeMillis() + "-" + ThreadLocalRandom.current().nextInt(100000),
            scenario.datasetVersion(),
            scenario.partition(),
            List.of(scenario));

    var created =
        repo.createTestRunWithJobs(
            ownerId, agent.id(), dataset.id(), policyRecord.id(), RunMode.REALTIME, Map.of());

    if (created.jobs().isEmpty()) {
      throw new IllegalStateException("Failed to create execution job for realtime evaluation.");
    }
    StoredExecutionJob job = created.jobs().get(0);

    AgentAdapter adapter =
        adapterOverride != null
            ? adapterOverride
            : AdapterRegistry.create(agent.adapterType(), agent.configJson());

    CompletableFuture<StoredEvaluation> evalPromise =
        CompletableFuture.supplyAsync(
            () -> {
              try {
                return processJob(
                    job,
                    ownerId,
                    created.run().id(),
                    scenario,
                    policyRecord.contentJson(),
                    policyRecord.id(),
                    adapter,
                    llmEvaluator);
              } catch (Exception e) {
                throw new RuntimeException(e);
              }
            });

    int budget = budgetMs == null ? options.realtimeBudgetMs() : budgetMs;
    StoredEvaluation evaluation;
    try {
      evaluation = evalPromise.get(budget, TimeUnit.MILLISECONDS);
    } catch (java.util.concurrent.TimeoutException e) {
      evalPromise.whenComplete((r, ex) -> {});
      return new RealtimeEvaluationOutput(
          created.run().id(), job.id(), null, "PENDING", null, null, null, null, null);
    }

    if (evaluation == null) {
      return new RealtimeEvaluationOutput(
          created.run().id(), job.id(), null, "ERROR", null, null, null, null, null);
    }

    return new RealtimeEvaluationOutput(
        created.run().id(),
        job.id(),
        evaluation.id(),
        "COMPLETED",
        evaluation.decision(),
        null,
        evaluation.targetLatencyMs(),
        evaluation.evaluatorLatencyMs(),
        evaluation.processingLatencyMs());
  }

  private static long computeBackoffWithJitter(int attempt, int baseMs) {
    long exp = (long) (baseMs * Math.pow(2, Math.max(0, attempt - 1)));
    long jitter = ThreadLocalRandom.current().nextLong(Math.max(1, Math.round(exp * 0.25)));
    return exp + jitter;
  }
}
