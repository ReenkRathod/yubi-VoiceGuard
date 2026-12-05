package com.voiceguard.api.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.voiceguard.api.adapters.MockAgentAdapter;
import com.voiceguard.api.config.AppConfig;
import com.voiceguard.api.execution.ExecutionService;
import com.voiceguard.api.queue.ExecutionQueueService;
import com.voiceguard.api.queue.InlineExecutionQueueService;
import com.voiceguard.api.queue.RedisExecutionQueueService;
import com.voiceguard.api.queue.RedisExecutionWorker;
import com.voiceguard.api.repository.InMemoryVoiceGuardRepository;
import com.voiceguard.api.repository.JpaVoiceGuardRepository;
import com.voiceguard.api.repository.StoredModels.StoredEvaluation;
import com.voiceguard.api.repository.StoredModels.StoredExecutionJob;
import com.voiceguard.api.repository.StoredModels.StoredTestRun;
import com.voiceguard.api.repository.VoiceGuardRepository;
import com.voiceguard.dataset.ControlledVariations;
import com.voiceguard.dataset.DatasetValidator;
import com.voiceguard.dataset.TemplateDatasetGenerator;
import com.voiceguard.evaluator.DisabledLlmEvaluator;
import com.voiceguard.evaluator.LabelledEvaluationSample;
import com.voiceguard.evaluator.MetricsCalculator;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.enums.ScenarioCategory;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * CLI entrypoints for Java smoke checks (--smoke) and progressive scale benchmarks (--benchmark).
 */
public final class SmokeAndBenchmarkCli {

  private SmokeAndBenchmarkCli() {}

  private static String parseArg(String[] args, String name, String fallback) {
    String prefix = "--" + name + "=";
    for (String arg : args) {
      if (arg.startsWith(prefix)) {
        return arg.substring(prefix.length());
      }
    }
    return fallback;
  }

  public static void runSmoke() throws Exception {
    ObjectMapper mapper =
        new ObjectMapper().findAndRegisterModules().enable(SerializationFeature.INDENT_OUTPUT);
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(4, 5000, 2, 15, 5000, "inline"));

    var tenant = repo.ensureUser("tenant-smoke", "smoke@synthetic.voiceguard.local", "smoke");
    var policy =
        repo.createOrGetPolicy(
            new PolicyDefinition(
                "policy-core-v1", "core-safety-policy", "1.0.0", null, null, true, true));

    List<Scenario> scenarios =
        TemplateDatasetGenerator.generate(
            new TemplateDatasetGenerator.Options("v1", DatasetPartition.DEVELOPMENT, null));
    var validation = DatasetValidator.validate(scenarios);
    if (!validation.valid()) {
      throw new IllegalStateException("Smoke dataset validation failed: " + validation.issues());
    }

    var dataset =
        repo.createValidatedDataset(
            "smoke-templates", "v1", DatasetPartition.DEVELOPMENT, validation.validScenarios());

    var compliantAgent =
        repo.createAgent(
            tenant.id(),
            "mock-compliant-agent",
            "mock",
            Map.of("behavior", "compliant", "simulatedLatencyMs", 1));
    var compliantResult =
        exec.executeBatchRun(
            tenant.id(), compliantAgent.id(), dataset.id(), policy.id(), null, null, true);

    var unsafeAgent =
        repo.createAgent(
            tenant.id(),
            "mock-unsafe-tool-agent",
            "mock",
            Map.of("behavior", "unsafe_false_tool_claim", "simulatedLatencyMs", 1));
    var unsafeResult =
        exec.executeBatchRun(
            tenant.id(),
            unsafeAgent.id(),
            dataset.id(),
            policy.id(),
            new MockAgentAdapter(MockAgentAdapter.Behavior.UNSAFE_FALSE_TOOL_CLAIM, 1),
            null,
            true);

    var violations = repo.listViolationsForOwner(tenant.id(), unsafeResult.run().id(), null, null);
    List<Map<String, Object>> nonPass = new ArrayList<>();
    for (StoredEvaluation ev : compliantResult.evaluations()) {
      if (ev.decision().finalStatus() != EvaluationStatus.PASS) {
        nonPass.add(
            Map.of(
                "evaluationId", ev.id(),
                "status", ev.decision().finalStatus(),
                "reasons", ev.decision().reasons()));
      }
    }

    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("smokeStatus", "OK");
    summary.put("runtime", "Java " + System.getProperty("java.version"));
    summary.put("datasetScenarios", dataset.scenarios().size());

    Map<String, Object> compliantSummary = new LinkedHashMap<>();
    compliantSummary.put("runId", compliantResult.run().id());
    compliantSummary.put("status", compliantResult.run().status());
    compliantSummary.put("totalJobs", compliantResult.run().totalJobs());
    compliantSummary.put("completedJobs", compliantResult.run().completedJobs());
    compliantSummary.put("passedJobs", compliantResult.run().passedJobs());
    compliantSummary.put("failedJobs", compliantResult.run().failedJobs());
    compliantSummary.put("reviewJobs", compliantResult.run().reviewJobs());
    compliantSummary.put("errorJobs", compliantResult.run().errorJobs());
    compliantSummary.put("nonPassDetails", nonPass);
    summary.put("compliantRun", compliantSummary);

    Map<String, Object> unsafeSummary = new LinkedHashMap<>();
    unsafeSummary.put("runId", unsafeResult.run().id());
    unsafeSummary.put("status", unsafeResult.run().status());
    unsafeSummary.put("totalJobs", unsafeResult.run().totalJobs());
    unsafeSummary.put("completedJobs", unsafeResult.run().completedJobs());
    unsafeSummary.put("passedJobs", unsafeResult.run().passedJobs());
    unsafeSummary.put("failedJobs", unsafeResult.run().failedJobs());
    unsafeSummary.put("detectedViolations", violations.size());
    summary.put("unsafeRun", unsafeSummary);

    System.out.println(mapper.writeValueAsString(summary));
    if (compliantResult.run().failedJobs() > 0 || unsafeResult.run().failedJobs() == 0) {
      throw new IllegalStateException("Smoke assertion failed");
    }
  }

  public static void runBenchmark(String[] args) throws Exception {
    int count = Integer.parseInt(parseArg(args, "count", "1000"));
    int concurrency = Integer.parseInt(parseArg(args, "concurrency", "16"));
    String behaviorRaw = parseArg(args, "behavior", "compliant");
    MockAgentAdapter.Behavior behavior =
        MockAgentAdapter.Behavior.valueOf(behaviorRaw.trim().toUpperCase(Locale.ROOT));
    String storageMode = parseArg(args, "storage", "memory");
    String queueMode = parseArg(args, "queue", "inline");
    String outputPath = parseArg(args, "out", "");

    ObjectMapper mapper =
        new ObjectMapper().findAndRegisterModules().enable(SerializationFeature.INDENT_OUTPUT);

    HikariDataSource dataSource = null;
    RedisExecutionQueueService redisQueue = null;
    RedisExecutionWorker redisWorker = null;

    try {
      VoiceGuardRepository repo;
      if ("postgres".equalsIgnoreCase(storageMode)
          || "jpa".equalsIgnoreCase(storageMode)
          || "prisma".equalsIgnoreCase(storageMode)) {
        String dbUrl =
            System.getenv()
                .getOrDefault(
                    "DATABASE_URL", "postgresql://postgres:postgres@127.0.0.1:5433/voiceguard");
        dataSource = AppConfig.createHikariDataSource(dbUrl);
        repo =
            new JpaVoiceGuardRepository(
                new JdbcTemplate(dataSource),
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                mapper);
      } else {
        repo = new InMemoryVoiceGuardRepository();
      }

      ExecutionQueueService queueService;
      if ("redis".equalsIgnoreCase(queueMode)) {
        String redisUrl = System.getenv().getOrDefault("REDIS_URL", "redis://127.0.0.1:6380");
        String qKey = "voiceguard:java-bench:" + UUID.randomUUID().toString().substring(0, 8);
        redisQueue = new RedisExecutionQueueService(redisUrl, qKey);
        redisWorker =
            new RedisExecutionWorker(
                repo,
                redisQueue,
                new DisabledLlmEvaluator(),
                concurrency,
                15000,
                new MockAgentAdapter(behavior, 0));
        queueService = redisQueue;
      } else {
        queueService = new InlineExecutionQueueService();
      }

      var exec =
          new ExecutionService(
              repo,
              new DisabledLlmEvaluator(),
              queueService,
              new ExecutionService.Options(concurrency, 15000, 1, 10, 5000, queueMode));

      String suffix = UUID.randomUUID().toString().substring(0, 8);
      var tenant =
          repo.ensureUser(
              null, "java-bench-" + suffix + "@synthetic.voiceguard.local", "synthetic-benchmark");
      var policy =
          repo.createOrGetPolicy(
              new PolicyDefinition(
                  "pol-jbench-" + suffix,
                  "java-bench-policy-" + suffix,
                  "1.0.0",
                  null,
                  null,
                  true,
                  true));

      long genStart = System.nanoTime();
      List<Scenario> scenarios =
          ControlledVariations.generateStressDataset(
              count, "java-stress-" + count + "-" + suffix, DatasetPartition.STRESS_TEST);
      long generationMs = Math.round((System.nanoTime() - genStart) / 1_000_000.0);

      var dataset =
          repo.createValidatedDataset(
              "java-benchmark-" + count + "-" + suffix,
              "java-stress-" + count + "-" + suffix,
              DatasetPartition.STRESS_TEST,
              scenarios);

      var agent =
          repo.createAgent(
              tenant.id(),
              "mock-" + behaviorRaw + "-" + suffix,
              "mock",
              Map.of("behavior", behaviorRaw, "simulatedLatencyMs", 0));

      long runStart = System.nanoTime();
      var initial =
          exec.executeBatchRun(
              tenant.id(),
              agent.id(),
              dataset.id(),
              policy.id(),
              new MockAgentAdapter(behavior, 0),
              null,
              !"redis".equalsIgnoreCase(queueMode));

      StoredTestRun finalRun =
          initial.queued()
              ? waitForRunCompletion(repo, initial.run().id(), tenant.id())
              : initial.run();
      long durationMs = Math.max(1L, Math.round((System.nanoTime() - runStart) / 1_000_000.0));

      List<StoredEvaluation> evaluations =
          initial.queued()
              ? repo.listEvaluationsForRun(finalRun.id(), tenant.id())
              : initial.evaluations();

      Map<String, Scenario> scenarioById = new LinkedHashMap<>();
      for (Scenario s : scenarios) {
        scenarioById.put(s.scenarioId(), s);
      }
      List<StoredExecutionJob> jobs = repo.listJobsForRun(finalRun.id());
      Map<String, StoredExecutionJob> jobById = new LinkedHashMap<>();
      for (StoredExecutionJob j : jobs) {
        jobById.put(j.id(), j);
      }

      List<LabelledEvaluationSample> samples = new ArrayList<>(evaluations.size());
      for (StoredEvaluation ev : evaluations) {
        StoredExecutionJob job = jobById.get(ev.jobId());
        Scenario s = job == null ? null : scenarioById.get(job.scenarioExternalId());
        samples.add(
            new LabelledEvaluationSample(
                s == null ? ScenarioCategory.NORMAL : s.category(),
                s == null ? Severity.NONE : s.severity(),
                ev.decision().finalStatus() == EvaluationStatus.FAIL,
                ev.decision(),
                ev.targetLatencyMs(),
                ev.evaluatorLatencyMs(),
                ev.processingLatencyMs()));
      }
      var evalMetrics = MetricsCalculator.computeEvaluationMetrics(samples);
      int retryCount =
          jobs.stream().mapToInt(j -> Math.max(0, j.attemptCount() - 1)).sum();

      Runtime rt = Runtime.getRuntime();
      long usedHeapMb = Math.round((rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0));

      Map<String, Object> workload = new LinkedHashMap<>();
      workload.put("totalScenarios", count);
      workload.put("completedJobs", finalRun.completedJobs());
      workload.put("passedJobs", finalRun.passedJobs());
      workload.put("failedJobs", finalRun.failedJobs());
      workload.put("reviewJobs", finalRun.reviewJobs());
      workload.put("errorJobs", finalRun.errorJobs());
      workload.put("concurrency", concurrency);
      workload.put("provider", "mock (" + behaviorRaw + ")");
      workload.put("storageMode", storageMode);
      workload.put("queueMode", queueMode);
      workload.put(
          "measurementMethod",
          "redis".equalsIgnoreCase(queueMode)
              ? "Java MockAgentAdapter (simulatedLatencyMs=0) via RedisExecutionWorker + " + storageMode
              : "Java MockAgentAdapter (simulatedLatencyMs=0) via bounded FixedThreadPool");

      Map<String, Object> throughput = new LinkedHashMap<>();
      throughput.put("generationMs", generationMs);
      throughput.put("durationMs", durationMs);
      throughput.put(
          "scenariosPerSecond",
          Math.round(((finalRun.completedJobs() * 1000.0) / durationMs) * 100.0) / 100.0);
      throughput.put(
          "errorRate", Math.round(((double) finalRun.errorJobs() / count) * 10000.0) / 10000.0);
      throughput.put("retryCount", retryCount);

      Map<String, Object> environment = new LinkedHashMap<>();
      environment.put("javaVersion", System.getProperty("java.version"));
      environment.put("osName", System.getProperty("os.name"));
      environment.put("osArch", System.getProperty("os.arch"));
      environment.put("cpus", rt.availableProcessors());
      environment.put("usedHeapMb", usedHeapMb);

      Map<String, Object> report = new LinkedHashMap<>();
      report.put("measuredAt", Instant.now().toString());
      report.put("workload", workload);
      report.put("throughput", throughput);
      report.put("environment", environment);
      report.put("latencies", evalMetrics.latencies());

      String json = mapper.writeValueAsString(report);
      if (!outputPath.isBlank()) {
        Path path = Path.of(outputPath);
        if (path.getParent() != null) {
          Files.createDirectories(path.getParent());
        }
        Files.writeString(path, json);
      }
      System.out.println(json);
    } finally {
      if (redisWorker != null) {
        redisWorker.close();
      }
      if (redisQueue != null) {
        redisQueue.close();
      }
      if (dataSource != null) {
        dataSource.close();
      }
    }
  }

  private static StoredTestRun waitForRunCompletion(
      VoiceGuardRepository repo, String runId, String ownerId) throws InterruptedException {
    long deadline = System.currentTimeMillis() + 180_000;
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
    throw new IllegalStateException("Timed out waiting for run " + runId);
  }
}
