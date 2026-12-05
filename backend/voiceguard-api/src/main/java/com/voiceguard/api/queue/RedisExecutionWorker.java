package com.voiceguard.api.queue;

import com.voiceguard.api.adapters.AdapterRegistry;
import com.voiceguard.api.execution.ScenarioRunner;
import com.voiceguard.api.queue.RedisExecutionQueueService.QueuedJobEnvelope;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.StoredScenarioRecord;
import com.voiceguard.api.repository.VoiceGuardRepository;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.model.AgentAdapter;
import com.voiceguard.shared.model.Scenario;
import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bounded-concurrency Redis worker pool consuming jobs from RedisExecutionQueueService, enforcing
 * timeouts, exponential backoff with jitter, cancellation checks, and DLQ dead-lettering.
 */
public final class RedisExecutionWorker implements AutoCloseable {

  private static final Logger log = LoggerFactory.getLogger(RedisExecutionWorker.class);

  private final VoiceGuardRepository repo;
  private final RedisExecutionQueueService queueService;
  private final LlmEvaluatorAdapter llmEvaluator;
  private final int jobTimeoutMs;
  private final AgentAdapter adapterOverride;
  private final ExecutorService pool;
  private final AtomicBoolean running = new AtomicBoolean(true);
  private final Map<String, Map<String, Scenario>> datasetScenarioCache = new ConcurrentHashMap<>();

  public RedisExecutionWorker(
      VoiceGuardRepository repo,
      RedisExecutionQueueService queueService,
      LlmEvaluatorAdapter llmEvaluator,
      int maxConcurrency,
      int jobTimeoutMs,
      AgentAdapter adapterOverride) {
    this.repo = repo;
    this.queueService = queueService;
    this.llmEvaluator = llmEvaluator;
    this.jobTimeoutMs = jobTimeoutMs;
    this.adapterOverride = adapterOverride;
    int workerCount = Math.max(1, maxConcurrency);
    this.pool = Executors.newFixedThreadPool(workerCount);
    for (int i = 0; i < workerCount; i++) {
      this.pool.submit(this::workerLoop);
    }
    log.info("Started {} RedisExecutionWorker threads on queue={}", workerCount, queueService.queueKey());
  }

  private void workerLoop() {
    while (running.get() && !Thread.currentThread().isInterrupted()) {
      try {
        QueuedJobEnvelope envelope = queueService.popJob();
        if (envelope == null) {
          Thread.sleep(25);
          continue;
        }
        queueService.incrementActive();
        try {
          processEnvelope(envelope);
        } finally {
          queueService.decrementActive();
        }
      } catch (InterruptedException ie) {
        Thread.currentThread().interrupt();
        break;
      } catch (Exception e) {
        log.warn("Redis worker loop error: {}", e.getMessage());
      }
    }
  }

  private void processEnvelope(QueuedJobEnvelope envelope) throws InterruptedException {
    int maxAttempts = Math.max(1, envelope.maxRetries() + 1);
    int baseBackoffMs = Math.max(1, envelope.baseBackoffMs());

    var agent = repo.getAgentByIdForOwner(envelope.agentId(), envelope.ownerId());
    var policy = repo.getPolicyById(envelope.policyId());
    var run = repo.getTestRunForOwner(envelope.runId(), envelope.ownerId());
    if (agent == null || policy == null || run == null || run.status() == RunStatus.CANCELLED) {
      return;
    }

    Map<String, Scenario> scenarioByRecordId =
        datasetScenarioCache.computeIfAbsent(
            run.datasetId(),
            dsId -> {
              Map<String, Scenario> map = new ConcurrentHashMap<>();
              for (StoredScenarioRecord rec : repo.listScenarioRecords(dsId)) {
                map.put(rec.id(), rec.scenario());
              }
              return map;
            });

    Scenario scenario = scenarioByRecordId.get(envelope.scenarioRecordId());
    if (scenario == null) {
      repo.saveFinalJobOutcome(
          new SaveFinalOutcomeInput(
              envelope.jobId(),
              envelope.runId(),
              envelope.ownerId(),
              envelope.policyId(),
              JobStatus.FAILED,
              "Scenario record \"" + envelope.scenarioRecordId() + "\" not found",
              null,
              null));
      queueService.incrementFailed();
      return;
    }

    AgentAdapter adapter =
        adapterOverride != null
            ? adapterOverride
            : AdapterRegistry.create(agent.adapterType(), agent.configJson());

    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      var claimed = repo.claimJob(envelope.jobId());
      if (claimed == null) {
        return;
      }

      try {
        ScenarioRunner.executeScenarioAttempt(
            new ScenarioRunner.RunScenarioAttemptParams(
                repo,
                envelope.jobId(),
                claimed.attemptCount(),
                envelope.runId(),
                envelope.ownerId(),
                envelope.policyId(),
                scenario,
                policy.contentJson(),
                adapter,
                jobTimeoutMs,
                llmEvaluator));
        queueService.incrementCompleted();
        return;
      } catch (Exception err) {
        String message = err.getMessage() == null ? err.toString() : err.getMessage();
        repo.recordAttempt(envelope.jobId(), claimed.attemptCount(), "ERROR", null, message, null);
        if (attempt < maxAttempts) {
          long exp = (long) (baseBackoffMs * Math.pow(2, Math.max(0, attempt - 1)));
          long jitter = ThreadLocalRandom.current().nextLong(Math.max(1, Math.round(exp * 0.25)));
          Thread.sleep(exp + jitter);
          repo.markJobRetryable(envelope.jobId(), message);
        } else {
          String reason = "Retry exhausted after " + claimed.attemptCount() + " attempts: " + message;
          repo.saveFinalJobOutcome(
              new SaveFinalOutcomeInput(
                  envelope.jobId(),
                  envelope.runId(),
                  envelope.ownerId(),
                  envelope.policyId(),
                  JobStatus.DEAD_LETTER,
                  reason,
                  null,
                  null));
          queueService.moveToDeadLetter(envelope, reason, claimed.attemptCount());
          queueService.incrementFailed();
          return;
        }
      }
    }
  }

  @Override
  @PreDestroy
  public void close() {
    running.set(false);
    pool.shutdownNow();
    try {
      pool.awaitTermination(5, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
