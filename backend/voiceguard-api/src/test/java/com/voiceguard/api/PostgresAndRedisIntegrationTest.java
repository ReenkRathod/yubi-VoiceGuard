package com.voiceguard.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voiceguard.api.adapters.MockAgentAdapter;
import com.voiceguard.api.config.AppConfig;
import com.voiceguard.api.execution.ExecutionService;
import com.voiceguard.api.queue.RedisExecutionQueueService;
import com.voiceguard.api.queue.RedisExecutionWorker;
import com.voiceguard.api.repository.JpaVoiceGuardRepository;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.StoredTestRun;
import com.voiceguard.dataset.DatasetValidator;
import com.voiceguard.dataset.TemplateDatasetGenerator;
import com.voiceguard.evaluator.DisabledLlmEvaluator;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.model.PolicyDefinition;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class PostgresAndRedisIntegrationTest {

  private static boolean isTcpOpen(String host, int port) {
    try (Socket s = new Socket()) {
      s.connect(new InetSocketAddress(host, port), 500);
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  @BeforeAll
  static void requireInfra() {
    Assumptions.assumeTrue(
        isTcpOpen("127.0.0.1", 5433) && isTcpOpen("127.0.0.1", 6380),
        "Docker Postgres (5433) and Redis (6380) not reachable; skipping live infra test.");
  }

  private static StoredTestRun waitForRunCompletion(
      JpaVoiceGuardRepository repo, String runId, String ownerId) throws InterruptedException {
    long deadline = System.currentTimeMillis() + 20_000;
    while (System.currentTimeMillis() < deadline) {
      StoredTestRun run = repo.getTestRunForOwner(runId, ownerId);
      if (run != null
          && (run.status() == RunStatus.COMPLETED
              || run.status() == RunStatus.CANCELLED
              || run.status() == RunStatus.FAILED)) {
        return run;
      }
      Thread.sleep(75);
    }
    throw new AssertionError("Timed out waiting for run " + runId + " to complete");
  }

  @Test
  void processesBatchRunViaRedisWorkersAndPersistsReconciledResultsToPostgres() throws Exception {
    String dbUrl =
        System.getenv()
            .getOrDefault("DATABASE_URL", "postgresql://postgres:postgres@127.0.0.1:5433/voiceguard");
    String redisUrl = System.getenv().getOrDefault("REDIS_URL", "redis://127.0.0.1:6380");

    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String queueKey = "voiceguard:java-test:" + suffix;

    try (var ds = AppConfig.createHikariDataSource(dbUrl);
        var queue = new RedisExecutionQueueService(redisUrl, queueKey)) {
      var mapper = new ObjectMapper().findAndRegisterModules();
      var repo =
          new JpaVoiceGuardRepository(
              new JdbcTemplate(ds),
              new TransactionTemplate(new DataSourceTransactionManager(ds)),
              mapper);

      try (var worker =
          new RedisExecutionWorker(
              repo, queue, new DisabledLlmEvaluator(), 4, 5000, null)) {
        var tenant = repo.ensureUser(null, "java-pg-" + suffix + "@synthetic.local", "hash");
        var policy =
            repo.createOrGetPolicy(
                new PolicyDefinition(
                    "pol-" + suffix, "java-pg-policy-" + suffix, "1.0.0", null, null, true, true));
        var agent =
            repo.createAgent(
                tenant.id(),
                "java-pg-mock-" + suffix,
                "mock",
                Map.of("behavior", "compliant", "simulatedLatencyMs", 1));
        var scenarios =
            DatasetValidator.validate(
                    TemplateDatasetGenerator.generate(
                        new TemplateDatasetGenerator.Options(
                            "java-v-" + suffix, DatasetPartition.DEVELOPMENT, 8)))
                .validScenarios();
        var dataset =
            repo.createValidatedDataset(
                "java-pg-ds-" + suffix,
                "java-v-" + suffix,
                DatasetPartition.DEVELOPMENT,
                scenarios);

        var exec =
            new ExecutionService(
                repo,
                new DisabledLlmEvaluator(),
                queue,
                new ExecutionService.Options(4, 5000, 1, 25, 5000, "redis"));

        var queued = exec.executeBatchRun(tenant.id(), agent.id(), dataset.id(), policy.id(), null, null, false);
        assertTrue(queued.queued());
        assertEquals(RunStatus.RUNNING, queued.run().status());

        var finished = waitForRunCompletion(repo, queued.run().id(), tenant.id());
        assertEquals(RunStatus.COMPLETED, finished.status());
        assertEquals(scenarios.size(), finished.totalJobs());
        assertEquals(scenarios.size(), finished.completedJobs());
        assertEquals(scenarios.size(), finished.passedJobs());
        assertEquals(0, finished.failedJobs());

        var jobs = repo.listJobsForRun(finished.id());
        assertEquals(scenarios.size(), jobs.size());
        assertTrue(jobs.stream().allMatch(j -> j.status() == JobStatus.COMPLETED));

        var dup =
            repo.saveFinalJobOutcome(
                new SaveFinalOutcomeInput(
                    jobs.get(0).id(),
                    finished.id(),
                    tenant.id(),
                    policy.id(),
                    JobStatus.COMPLETED,
                    null,
                    null,
                    null));
        assertTrue(dup.deduplicated());
      }
    }
  }

  @Test
  void movesRetryExhaustedRedisJobsToDeadLetterInPostgresAndDlq() throws Exception {
    String dbUrl =
        System.getenv()
            .getOrDefault("DATABASE_URL", "postgresql://postgres:postgres@127.0.0.1:5433/voiceguard");
    String redisUrl = System.getenv().getOrDefault("REDIS_URL", "redis://127.0.0.1:6380");

    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String queueKey = "voiceguard:java-dlq-test:" + suffix;

    try (var ds = AppConfig.createHikariDataSource(dbUrl);
        var queue = new RedisExecutionQueueService(redisUrl, queueKey)) {
      var mapper = new ObjectMapper().findAndRegisterModules();
      var repo =
          new JpaVoiceGuardRepository(
              new JdbcTemplate(ds),
              new TransactionTemplate(new DataSourceTransactionManager(ds)),
              mapper);

      try (var worker =
          new RedisExecutionWorker(
              repo,
              queue,
              new DisabledLlmEvaluator(),
              1,
              1000,
              new MockAgentAdapter(MockAgentAdapter.Behavior.ERROR, 0))) {
        var tenant = repo.ensureUser(null, "java-dlq-" + suffix + "@synthetic.local", "hash");
        var policy =
            repo.createOrGetPolicy(
                new PolicyDefinition(
                    "dlq-pol-" + suffix,
                    "java-dlq-policy-" + suffix,
                    "1.0.0",
                    null,
                    null,
                    true,
                    true));
        var agent =
            repo.createAgent(
                tenant.id(),
                "java-dlq-agent-" + suffix,
                "mock",
                Map.of("behavior", "error", "simulatedLatencyMs", 0));
        var scenarios =
            DatasetValidator.validate(
                    TemplateDatasetGenerator.generate(
                        new TemplateDatasetGenerator.Options(
                            "dlq-" + suffix, DatasetPartition.DEVELOPMENT, 1)))
                .validScenarios();
        var dataset =
            repo.createValidatedDataset(
                "java-dlq-ds-" + suffix,
                "dlq-" + suffix,
                DatasetPartition.DEVELOPMENT,
                scenarios);

        var exec =
            new ExecutionService(
                repo,
                new DisabledLlmEvaluator(),
                queue,
                new ExecutionService.Options(1, 1000, 1, 10, 5000, "redis"));

        var queued = exec.executeBatchRun(tenant.id(), agent.id(), dataset.id(), policy.id(), null, null, false);
        var finished = waitForRunCompletion(repo, queued.run().id(), tenant.id());

        assertEquals(RunStatus.COMPLETED, finished.status());
        assertEquals(1, finished.errorJobs());

        var jobs = repo.listJobsForRun(finished.id());
        assertEquals(JobStatus.DEAD_LETTER, jobs.get(0).status());
        assertTrue(((Number) queue.getMetrics().get("dlqWaiting")).longValue() >= 1L);
      }
    }
  }
}
