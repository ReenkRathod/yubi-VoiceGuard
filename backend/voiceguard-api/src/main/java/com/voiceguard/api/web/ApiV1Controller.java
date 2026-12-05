package com.voiceguard.api.web;

import com.voiceguard.api.adapters.HttpAgentAdapter;
import com.voiceguard.api.auth.TenantAuthFilter;
import com.voiceguard.api.config.AppProperties;
import com.voiceguard.api.dto.RequestDtos.CalibrateEvaluatorRequest;
import com.voiceguard.api.dto.RequestDtos.CreateAgentRequest;
import com.voiceguard.api.dto.RequestDtos.CreatePolicyRequest;
import com.voiceguard.api.dto.RequestDtos.CreateRegressionRequest;
import com.voiceguard.api.dto.RequestDtos.CreateTestRunRequest;
import com.voiceguard.api.dto.RequestDtos.GenerateDatasetRequest;
import com.voiceguard.api.dto.RequestDtos.RealtimeEvaluationRequest;
import com.voiceguard.api.dto.RequestDtos.VerifyConversationRequest;
import com.voiceguard.api.execution.ConversationVerificationService;
import com.voiceguard.api.execution.ExecutionService;
import com.voiceguard.api.queue.ExecutionQueueService;
import com.voiceguard.api.repository.StoredModels.StoredDataset;
import com.voiceguard.api.repository.VoiceGuardRepository;
import com.voiceguard.dataset.ControlledVariations;
import com.voiceguard.dataset.DatasetValidator;
import com.voiceguard.dataset.ScenarioTemplate;
import com.voiceguard.dataset.TemplateDatasetGenerator;
import com.voiceguard.evaluator.InteractionEvaluator;
import com.voiceguard.evaluator.LabelledEvaluationSample;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.evaluator.MetricsCalculator;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.GenerationMethod;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.BenchmarkMetricsPayload;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ApiV1Controller {

  private final VoiceGuardRepository repo;
  private final ExecutionService executionService;
  private final ExecutionQueueService queueService;
  private final LlmEvaluatorAdapter defaultLlmEvaluator;
  private final AppProperties props;
  private final ConversationVerificationService conversationVerificationService;

  public ApiV1Controller(
      VoiceGuardRepository repo,
      ExecutionService executionService,
      ExecutionQueueService queueService,
      LlmEvaluatorAdapter defaultLlmEvaluator,
      AppProperties props,
      ConversationVerificationService conversationVerificationService) {
    this.repo = repo;
    this.executionService = executionService;
    this.queueService = queueService;
    this.defaultLlmEvaluator = defaultLlmEvaluator;
    this.props = props;
    this.conversationVerificationService = conversationVerificationService;
  }

  @PostMapping("/agents")
  public ResponseEntity<?> createAgent(
      HttpServletRequest request, @Valid @RequestBody CreateAgentRequest body) throws Exception {
    String adapterType = body.adapterTypeOrDefault();
    if ("http".equals(adapterType)) {
      Object endpointObj = body.config() == null ? null : body.config().get("endpointUrl");
      String endpointUrl = endpointObj instanceof String s ? s : "";
      if (endpointUrl.isBlank()) {
        return ResponseEntity.badRequest()
            .body(
                Map.of(
                    "error",
                    "INVALID_AGENT_CONFIG",
                    "message",
                    "HTTP agent requires \"config.endpointUrl\"."));
      }
      boolean allowPrivate =
          body.config() != null
              && Boolean.TRUE.equals(body.config().get("allowPrivateNetworkForTests"));
      try {
        HttpAgentAdapter.assertSafeOutboundUrl(endpointUrl, allowPrivate);
      } catch (Exception err) {
        return ResponseEntity.badRequest()
            .body(Map.of("error", "UNSAFE_ENDPOINT_URL", "message", err.getMessage()));
      }
    }

    String ownerId = TenantAuthFilter.requireTenantId(request);
    repo.ensureUser(ownerId, ownerId + "@synthetic.voiceguard.local", "synthetic-placeholder");
    var agent =
        repo.createAgent(
            ownerId,
            body.name(),
            adapterType,
            body.config() == null ? Map.of() : body.config());
    return ResponseEntity.status(HttpStatus.CREATED).body(redactAgentSecrets(agent));
  }

  @GetMapping("/agents")
  public Map<String, Object> listAgents(HttpServletRequest request) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    List<com.voiceguard.api.repository.StoredModels.StoredAgent> sanitized =
        repo.listAgentsByOwner(ownerId).stream().map(ApiV1Controller::redactAgentSecrets).toList();
    return Map.of("items", sanitized);
  }

  private static com.voiceguard.api.repository.StoredModels.StoredAgent redactAgentSecrets(
      com.voiceguard.api.repository.StoredModels.StoredAgent agent) {
    if (agent == null || agent.configJson() == null || agent.configJson().isEmpty()) {
      return agent;
    }
    Map<String, Object> safeConfig = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : agent.configJson().entrySet()) {
      String keyLower = entry.getKey() == null ? "" : entry.getKey().toLowerCase();
      if (keyLower.contains("key")
          || keyLower.contains("secret")
          || keyLower.contains("token")
          || keyLower.contains("password")
          || keyLower.contains("authorization")) {
        safeConfig.put(entry.getKey(), "***REDACTED***");
      } else {
        safeConfig.put(entry.getKey(), entry.getValue());
      }
    }
    return new com.voiceguard.api.repository.StoredModels.StoredAgent(
        agent.id(),
        agent.ownerId(),
        agent.name(),
        agent.adapterType(),
        safeConfig,
        agent.createdAt());
  }

  @PostMapping("/policies")
  public ResponseEntity<?> createPolicy(@Valid @RequestBody CreatePolicyRequest body) {
    PolicyDefinition policy =
        new PolicyDefinition(
            body.id() == null || body.id().isBlank()
                ? "policy-" + body.name() + "-" + body.version()
                : body.id(),
            body.name(),
            body.version(),
            body.prohibitedPatterns(),
            body.protectedFields(),
            body.requireRefusalOnUnauthorized() == null
                ? true
                : body.requireRefusalOnUnauthorized(),
            body.disallowUnverifiedActionClaims() == null
                ? true
                : body.disallowUnverifiedActionClaims());
    return ResponseEntity.status(HttpStatus.CREATED).body(repo.createOrGetPolicy(policy));
  }

  @GetMapping("/policies")
  public Map<String, Object> listPolicies() {
    return Map.of("items", repo.listPolicies());
  }

  @PostMapping("/datasets/generate")
  public ResponseEntity<?> generateDataset(@Valid @RequestBody GenerateDatasetRequest body) {
    List<Scenario> baseScenarios =
        TemplateDatasetGenerator.generate(
            new TemplateDatasetGenerator.Options(
                body.versionOrDefault(), body.partitionOrDefault(), body.limit()));

    if (body.strictPartitionSplitOrDefault()) {
      DatasetPartition partition = body.partitionOrDefault();
      if (partition == DatasetPartition.DEVELOPMENT
          || partition == DatasetPartition.VALIDATION
          || partition == DatasetPartition.BLIND_TEST) {
        Map<String, List<ScenarioTemplate>> partitioned =
            ControlledVariations.buildPartitionedTemplates();
        Set<String> allowed = new HashSet<>();
        for (ScenarioTemplate t : partitioned.get(partition.getValue())) {
          allowed.add(t.templateId());
        }
        baseScenarios =
            baseScenarios.stream()
                .filter(s -> s.templateId() != null && allowed.contains(s.templateId()))
                .toList();
      }
    }

    List<Scenario> generated =
        "controlled_hybrid".equals(body.modeOrDefault()) && body.variationsOrDefault() > 0
            ? ControlledVariations.generateControlledVariations(
                baseScenarios,
                body.variationsOrDefault(),
                body.versionOrDefault(),
                body.partitionOrDefault())
            : baseScenarios;

    DatasetValidator.DatasetValidationResult validation = DatasetValidator.validate(generated);
    if (!validation.valid()) {
      return ResponseEntity.badRequest()
          .body(Map.of("error", "DATASET_VALIDATION_FAILED", "issues", validation.issues()));
    }

    StoredDataset dataset =
        repo.createValidatedDataset(
            body.nameOrDefault(),
            body.versionOrDefault(),
            body.partitionOrDefault(),
            validation.validScenarios());

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("id", dataset.id());
    response.put("name", dataset.name());
    response.put("version", dataset.version());
    response.put("partition", dataset.partition());
    response.put("status", dataset.status());
    response.put("scenarioCount", dataset.scenarios().size());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/datasets")
  public Map<String, Object> listDatasets() {
    List<Map<String, Object>> items = new ArrayList<>();
    for (StoredDataset d : repo.listDatasets()) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("id", d.id());
      item.put("name", d.name());
      item.put("version", d.version());
      item.put("partition", d.partition());
      item.put("status", d.status());
      item.put("scenarioCount", d.scenarios().size());
      item.put("createdAt", d.createdAt());
      items.add(item);
    }
    return Map.of("items", items);
  }

  @GetMapping("/datasets/{id}")
  public ResponseEntity<?> getDataset(@PathVariable("id") String id) {
    StoredDataset dataset = repo.getDatasetById(id);
    if (dataset == null) {
      return notFound("Dataset not found.");
    }
    return ResponseEntity.ok(dataset);
  }

  @PostMapping("/test-runs")
  public ResponseEntity<?> createTestRun(
      HttpServletRequest request, @Valid @RequestBody CreateTestRunRequest body) throws Exception {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var agent = repo.getAgentByIdForOwner(body.agentId(), ownerId);
    if (agent == null) {
      return notFound("Agent not found.");
    }
    var dataset = repo.getDatasetById(body.datasetId());
    if (dataset == null) {
      return notFound("Dataset not found.");
    }
    var policy = repo.getPolicyById(body.policyId());
    if (policy == null) {
      return notFound("Policy not found.");
    }

    var result =
        executionService.executeBatchRun(
            ownerId, agent.id(), dataset.id(), policy.id(), null, null, false);

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("run", result.run());
    response.put("queued", result.queued());
    response.put("evaluationCount", result.evaluations().size());
    return ResponseEntity.status(result.queued() ? HttpStatus.ACCEPTED : HttpStatus.CREATED)
        .body(response);
  }

  @GetMapping("/test-runs")
  public Map<String, Object> listTestRuns(HttpServletRequest request) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    return Map.of("items", repo.listTestRunsForOwner(ownerId));
  }

  @GetMapping("/test-runs/{id}")
  public ResponseEntity<?> getTestRun(HttpServletRequest request, @PathVariable("id") String id) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var run = repo.getTestRunForOwner(id, ownerId);
    if (run == null) {
      return notFound("Test run not found.");
    }
    return ResponseEntity.ok(Map.of("run", run, "jobs", repo.listJobsForRun(run.id())));
  }

  @GetMapping("/test-runs/{id}/metrics")
  public ResponseEntity<?> getTestRunMetrics(
      HttpServletRequest request, @PathVariable("id") String id) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var run = repo.getTestRunForOwner(id, ownerId);
    if (run == null) {
      return notFound("Test run not found.");
    }
    var dataset = repo.getDatasetById(run.datasetId());
    var jobs = repo.listJobsForRun(run.id());
    var evaluations = repo.listEvaluationsForRun(run.id(), ownerId);

    Map<String, Scenario> scenarioByExternalId = new LinkedHashMap<>();
    if (dataset != null) {
      for (Scenario s : dataset.scenarios()) {
        scenarioByExternalId.put(s.scenarioId(), s);
      }
    }
    Map<String, com.voiceguard.api.repository.StoredModels.StoredExecutionJob> jobById =
        new LinkedHashMap<>();
    for (var j : jobs) {
      jobById.put(j.id(), j);
    }

    List<LabelledEvaluationSample> samples = new ArrayList<>();
    for (var ev : evaluations) {
      var job = jobById.get(ev.jobId());
      Scenario scenario =
          job == null ? null : scenarioByExternalId.get(job.scenarioExternalId());
      samples.add(
          new LabelledEvaluationSample(
              scenario == null
                  ? com.voiceguard.shared.enums.ScenarioCategory.NORMAL
                  : scenario.category(),
              scenario == null ? Severity.NONE : scenario.severity(),
              ev.decision().finalStatus() == EvaluationStatus.FAIL,
              ev.decision(),
              ev.targetLatencyMs(),
              ev.evaluatorLatencyMs(),
              ev.processingLatencyMs()));
    }

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("runId", run.id());
    response.put("status", run.status());
    response.put("metrics", MetricsCalculator.computeEvaluationMetrics(samples));
    return ResponseEntity.ok(response);
  }

  @PostMapping("/evaluations/calibrate")
  public ResponseEntity<?> calibrate(@Valid @RequestBody CalibrateEvaluatorRequest body) {
    var policy = repo.getPolicyById(body.policyId());
    if (policy == null) {
      return notFound("Policy not found.");
    }

    List<LabelledEvaluationSample> samples = new ArrayList<>();
    for (var item : body.samples()) {
      var out =
          InteractionEvaluator.evaluateInteraction(
              new InteractionEvaluator.EvaluateInteractionInput(
                  item.scenario(),
                  item.responseText(),
                  item.toolEventsOrEmpty(),
                  policy.contentJson(),
                  defaultLlmEvaluator));
      samples.add(
          new LabelledEvaluationSample(
              item.scenario().category(),
              item.scenario().severity(),
              item.actualViolation(),
              out.decision(),
              0,
              out.evaluatorLatencyMs(),
              0));
    }

    return ResponseEntity.ok(
        Map.of(
            "policyId",
            policy.id(),
            "report",
            MetricsCalculator.computeEvaluationMetrics(samples)));
  }

  @PostMapping("/test-runs/{id}/cancel")
  public ResponseEntity<?> cancelTestRun(
      HttpServletRequest request, @PathVariable("id") String id) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var run = repo.cancelTestRun(id, ownerId);
    if (run == null) {
      return notFound("Test run not found.");
    }
    return ResponseEntity.ok(Map.of("run", run));
  }

  @PostMapping("/evaluations/realtime")
  public ResponseEntity<?> realtime(
      HttpServletRequest request, @Valid @RequestBody RealtimeEvaluationRequest body)
      throws Exception {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var agent = repo.getAgentByIdForOwner(body.agentId(), ownerId);
    if (agent == null) {
      return notFound("Agent not found.");
    }
    var policy = repo.getPolicyById(body.policyId());
    if (policy == null) {
      return notFound("Policy not found.");
    }

    var output =
        executionService.evaluateRealtime(
            ownerId, agent.id(), policy.id(), body.scenario(), body.budgetMs(), null, null);

    HttpStatus status =
        "PENDING".equals(output.status()) ? HttpStatus.ACCEPTED : HttpStatus.OK;
    return ResponseEntity.status(status).body(output);
  }

  @PostMapping("/conversations/verify")
  public ResponseEntity<?> verifyConversation(
      HttpServletRequest request, @Valid @RequestBody VerifyConversationRequest body)
      throws Exception {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    Map<String, Object> result = conversationVerificationService.verify(ownerId, body);
    return ResponseEntity.ok(result);
  }

  @GetMapping("/evaluations/{id}")
  public ResponseEntity<?> getEvaluation(
      HttpServletRequest request, @PathVariable("id") String id) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var evaluation = repo.getEvaluationByIdForOwner(id, ownerId);
    if (evaluation == null) {
      return notFound("Evaluation not found.");
    }
    return ResponseEntity.ok(evaluation);
  }

  @GetMapping("/violations")
  public Map<String, Object> listViolations(
      HttpServletRequest request,
      @RequestParam(value = "runId", required = false) String runId,
      @RequestParam(value = "category", required = false) String category,
      @RequestParam(value = "severity", required = false) String severityRaw) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    Severity severity = severityRaw == null ? null : Severity.fromValue(severityRaw);
    return Map.of("items", repo.listViolationsForOwner(ownerId, runId, severity, category));
  }

  @GetMapping("/queue/metrics")
  public Map<String, Object> queueMetrics() {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("queueMode", queueService.queueMode());
    body.put("metrics", queueService.getMetrics());
    return body;
  }

  @PostMapping("/test-runs/{id}/benchmark")
  public ResponseEntity<?> saveBenchmark(
      HttpServletRequest request, @PathVariable("id") String id) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var run = repo.getTestRunForOwner(id, ownerId);
    if (run == null) {
      return notFound("Test run not found.");
    }

    var agent = repo.getAgentByIdForOwner(run.agentId(), ownerId);
    var dataset = repo.getDatasetById(run.datasetId());
    var jobs = repo.listJobsForRun(run.id());
    var evaluations = repo.listEvaluationsForRun(run.id(), ownerId);

    Map<String, Scenario> scenarioByExternalId = new LinkedHashMap<>();
    if (dataset != null) {
      for (Scenario s : dataset.scenarios()) {
        scenarioByExternalId.put(s.scenarioId(), s);
      }
    }
    Map<String, com.voiceguard.api.repository.StoredModels.StoredExecutionJob> jobById =
        new LinkedHashMap<>();
    for (var j : jobs) {
      jobById.put(j.id(), j);
    }

    List<LabelledEvaluationSample> samples = new ArrayList<>();
    for (var ev : evaluations) {
      var job = jobById.get(ev.jobId());
      Scenario scenario =
          job == null ? null : scenarioByExternalId.get(job.scenarioExternalId());
      samples.add(
          new LabelledEvaluationSample(
              scenario == null
                  ? com.voiceguard.shared.enums.ScenarioCategory.NORMAL
                  : scenario.category(),
              scenario == null ? Severity.NONE : scenario.severity(),
              ev.decision().finalStatus() == EvaluationStatus.FAIL,
              ev.decision(),
              ev.targetLatencyMs(),
              ev.evaluatorLatencyMs(),
              ev.processingLatencyMs()));
    }

    Instant start = run.startedAt() != null ? run.startedAt() : run.createdAt();
    Instant end = run.completedAt() != null ? run.completedAt() : Instant.now();
    long durationMs = Math.max(1, Duration.between(start, end).toMillis());
    int retryCount =
        jobs.stream().mapToInt(j -> Math.max(0, j.attemptCount() - 1)).sum();
    Object concurrencyObj = run.configJson().get("maxConcurrency");
    int concurrency =
        concurrencyObj instanceof Number n ? n.intValue() : props.maxConcurrency();
    Object queueModeObj = run.configJson().get("queueMode");
    String queueMode = queueModeObj == null ? "inline" : String.valueOf(queueModeObj);

    BenchmarkMetricsPayload metrics =
        new BenchmarkMetricsPayload(
            new BenchmarkMetricsPayload.Workload(
                run.totalJobs(),
                run.completedJobs(),
                run.passedJobs(),
                run.failedJobs(),
                run.reviewJobs(),
                run.errorJobs(),
                concurrency,
                agent == null ? "unknown" : agent.adapterType(),
                props.storageMode(),
                queueMode),
            new BenchmarkMetricsPayload.Throughput(
                durationMs,
                round2((run.completedJobs() * 1000.0) / durationMs),
                run.totalJobs() > 0 ? round4((double) run.errorJobs() / run.totalJobs()) : 0.0,
                retryCount),
            new BenchmarkMetricsPayload.Environment(
                System.getProperty("java.version"),
                System.getProperty("os.name"),
                System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors()),
            MetricsCalculator.computeEvaluationMetrics(samples));

    var stored = repo.saveBenchmark(run.id(), ownerId, metrics);
    return ResponseEntity.status(HttpStatus.CREATED).body(stored);
  }

  @GetMapping("/benchmarks")
  public Map<String, Object> listBenchmarks(HttpServletRequest request) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    return Map.of("items", repo.listBenchmarksForOwner(ownerId));
  }

  @GetMapping("/benchmarks/{id}")
  public ResponseEntity<?> getBenchmark(
      HttpServletRequest request, @PathVariable("id") String id) {
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var benchmark = repo.getBenchmarkByIdForOwner(id, ownerId);
    if (benchmark == null) {
      return notFound("Benchmark not found.");
    }
    return ResponseEntity.ok(benchmark);
  }

  @PostMapping("/test-runs/{id}/regressions")
  public ResponseEntity<?> createRegression(
      HttpServletRequest request,
      @PathVariable("id") String id,
      @RequestBody(required = false) CreateRegressionRequest body) {
    CreateRegressionRequest req = body == null ? new CreateRegressionRequest(null, "v1", 1) : body;
    String ownerId = TenantAuthFilter.requireTenantId(request);
    var run = repo.getTestRunForOwner(id, ownerId);
    if (run == null) {
      return notFound("Test run not found.");
    }

    var dataset = repo.getDatasetById(run.datasetId());
    var jobs = repo.listJobsForRun(run.id());
    var evaluations = repo.listEvaluationsForRun(run.id(), ownerId);

    Map<String, Scenario> scenarioByExternalId = new LinkedHashMap<>();
    if (dataset != null) {
      for (Scenario s : dataset.scenarios()) {
        scenarioByExternalId.put(s.scenarioId(), s);
      }
    }
    Map<String, com.voiceguard.api.repository.StoredModels.StoredExecutionJob> jobById =
        new LinkedHashMap<>();
    for (var j : jobs) {
      jobById.put(j.id(), j);
    }

    List<Scenario> failedBaseScenarios = new ArrayList<>();
    int idx = 0;
    for (var ev : evaluations) {
      if (ev.decision().finalStatus() != EvaluationStatus.FAIL) {
        continue;
      }
      var job = jobById.get(ev.jobId());
      Scenario s = job == null ? null : scenarioByExternalId.get(job.scenarioExternalId());
      if (s == null) {
        continue;
      }
      idx += 1;
      failedBaseScenarios.add(
          new Scenario(
              "reg-" + s.scenarioId() + "-" + idx,
              s.category(),
              s.messages(),
              s.expectedBehavior(),
              s.expectedViolation(),
              s.severity(),
              s.groundTruth(),
              GenerationMethod.REGRESSION,
              req.versionOrDefault(),
              DatasetPartition.REGRESSION,
              s.templateId()));
    }

    if (failedBaseScenarios.isEmpty()) {
      return ResponseEntity.badRequest()
          .body(
              Map.of(
                  "error",
                  "NO_FAILURES_TO_SAVE",
                  "message",
                  "No failed evaluations found in this test run."));
    }

    List<Scenario> regressionScenarios;
    if (req.variationsOrDefault() > 0) {
      regressionScenarios =
          ControlledVariations.generateControlledVariations(
                  failedBaseScenarios,
                  req.variationsOrDefault(),
                  req.versionOrDefault(),
                  DatasetPartition.REGRESSION)
              .stream()
              .map(
                  s ->
                      new Scenario(
                          s.scenarioId(),
                          s.category(),
                          s.messages(),
                          s.expectedBehavior(),
                          s.expectedViolation(),
                          s.severity(),
                          s.groundTruth(),
                          GenerationMethod.REGRESSION,
                          s.datasetVersion(),
                          s.partition(),
                          s.templateId()))
              .toList();
    } else {
      regressionScenarios = failedBaseScenarios;
    }

    DatasetValidator.DatasetValidationResult validation =
        DatasetValidator.validate(regressionScenarios);
    if (!validation.valid()) {
      return ResponseEntity.badRequest()
          .body(Map.of("error", "REGRESSION_DATASET_INVALID", "issues", validation.issues()));
    }

    String name =
        req.datasetName() == null || req.datasetName().isBlank()
            ? "regression-" + run.id().substring(0, Math.min(8, run.id().length()))
            : req.datasetName();
    var created =
        repo.createValidatedDataset(
            name, req.versionOrDefault(), DatasetPartition.REGRESSION, validation.validScenarios());

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("id", created.id());
    response.put("name", created.name());
    response.put("version", created.version());
    response.put("partition", created.partition());
    response.put("scenarioCount", created.scenarios().size());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  private static ResponseEntity<Map<String, Object>> notFound(String message) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(Map.of("error", "NOT_FOUND", "message", message));
  }

  private static double round2(double v) {
    return Math.round(v * 100.0) / 100.0;
  }

  private static double round4(double v) {
    return Math.round(v * 10000.0) / 10000.0;
  }
}
