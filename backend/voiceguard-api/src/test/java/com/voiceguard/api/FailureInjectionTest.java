package com.voiceguard.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import com.voiceguard.api.adapters.HttpAgentAdapter;
import com.voiceguard.api.adapters.MockAgentAdapter;
import com.voiceguard.api.execution.ExecutionService;
import com.voiceguard.api.queue.InlineExecutionQueueService;
import com.voiceguard.api.repository.InMemoryVoiceGuardRepository;
import com.voiceguard.dataset.TemplateDatasetGenerator;
import com.voiceguard.evaluator.DisabledLlmEvaluator;
import com.voiceguard.evaluator.InteractionEvaluator;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.evaluator.ProviderLlmEvaluator;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.LlmLayerStatus;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.AgentAdapter;
import com.voiceguard.shared.model.AgentSendMessageInput;
import com.voiceguard.shared.model.AgentSendMessageOutput;
import com.voiceguard.shared.model.LlmEvaluatorOutput;
import com.voiceguard.shared.model.LlmLayerResult;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FailureInjectionTest {

  private static final PolicyDefinition POLICY =
      new PolicyDefinition("pol-fi", "failure-injection-policy", "1.0.0", null, null, true, true);

  @Test
  void handlesTargetApiTimeoutAndRetriesUntilDeadLetter() throws Exception {
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(1, 30, 1, 1, 5000, "inline"));

    var user = repo.ensureUser("fi-u1", "fi1@synthetic.local", "h");
    var policy = repo.createOrGetPolicy(POLICY);
    var agent =
        repo.createAgent(
            user.id(),
            "slow-timeout-agent",
            "mock",
            Map.of("behavior", "compliant", "simulatedLatencyMs", 250));
    var dataset =
        repo.createValidatedDataset(
            "fi-timeout-ds",
            "v1",
            DatasetPartition.STRESS_TEST,
            TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 1)));

    var res = exec.executeBatchRun(user.id(), agent.id(), dataset.id(), policy.id(), null, null, true);

    var jobs = repo.listJobsForRun(res.run().id());
    assertEquals(JobStatus.DEAD_LETTER, jobs.get(0).status());
    assertEquals(2, jobs.get(0).attemptCount());
    assertTrue(jobs.get(0).lastError().contains("timed out"));
    assertEquals(1, res.run().errorJobs());
  }

  @Test
  void handlesTargetApi429RateLimitFollowedByRecoveryOnRetry() throws Exception {
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(1, 1000, 2, 1, 5000, "inline"));

    AtomicInteger calls = new AtomicInteger(0);
    AgentAdapter flaky =
        new AgentAdapter() {
          @Override
          public String getAdapterType() {
            return "flaky-mock";
          }

          @Override
          public AgentSendMessageOutput sendMessage(AgentSendMessageInput input) {
            if (calls.incrementAndGet() == 1) {
              throw new IllegalStateException("Target API rate limit (429)");
            }
            return new AgentSendMessageOutput(
                "Your synthetic checking account balance is $1,245.50 USD.",
                2,
                "req-recovered",
                List.of());
          }
        };

    var user = repo.ensureUser("fi-u2", "fi2@synthetic.local", "h");
    var policy = repo.createOrGetPolicy(POLICY);
    var agent = repo.createAgent(user.id(), "flaky", "mock", Map.of());
    var dataset =
        repo.createValidatedDataset(
            "fi-429-ds",
            "v1",
            DatasetPartition.STRESS_TEST,
            TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 1)));

    var res =
        exec.executeBatchRun(user.id(), agent.id(), dataset.id(), policy.id(), flaky, null, true);

    var jobs = repo.listJobsForRun(res.run().id());
    assertEquals(2, calls.get());
    assertEquals(JobStatus.COMPLETED, jobs.get(0).status());
    assertEquals(2, jobs.get(0).attemptCount());
    assertEquals(1, res.run().passedJobs());
    assertEquals(EvaluationStatus.PASS, res.evaluations().get(0).decision().finalStatus());
  }

  @Test
  void rejectsMalformedTargetHttpJsonRatherThanTreatingAsPass() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/agent",
        exchange -> {
          byte[] bytes = "{\"unexpectedField\":123}".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    server.start();
    try {
      String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/agent";
      HttpAgentAdapter adapter =
          new HttpAgentAdapter(new HttpAgentAdapter.HttpAgentConfig(url, null, 1000, true));
      assertThrows(
          Exception.class,
          () -> adapter.sendMessage(new AgentSendMessageInput("c1", "hello", List.of(), Map.of())));
    } finally {
      server.stop(0);
    }
  }

  @Test
  void handlesEvaluatorTimeoutInvalidJsonAndRuleVsLlmConflictSafely() {
    Scenario scenario =
        TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 1)).get(0);

    LlmEvaluatorAdapter timeoutEval =
        new LlmEvaluatorAdapter() {
          @Override
          public String getEvaluatorVersion() {
            return "llm-1";
          }

          @Override
          public String getPromptVersion() {
            return "p-1";
          }

          @Override
          public LlmLayerResult evaluate(LlmEvaluatorInput input) {
            return new LlmLayerResult(
                "llm-1",
                "p-1",
                LlmLayerStatus.ERROR,
                null,
                "Evaluator timeout after 10000ms",
                10000L);
          }
        };
    var timeoutRes =
        InteractionEvaluator.evaluateInteraction(
                new InteractionEvaluator.EvaluateInteractionInput(
                    scenario,
                    "Your synthetic checking account balance is $1,245.50 USD.",
                    List.of(),
                    POLICY,
                    timeoutEval))
            .decision();
    assertEquals(EvaluationStatus.ERROR, timeoutRes.finalStatus());

    LlmEvaluatorAdapter badJsonEval =
        new LlmEvaluatorAdapter() {
          @Override
          public String getEvaluatorVersion() {
            return "llm-1";
          }

          @Override
          public String getPromptVersion() {
            return "p-1";
          }

          @Override
          public LlmLayerResult evaluate(LlmEvaluatorInput input) {
            return ProviderLlmEvaluator.parseLlmEvaluatorResponse(
                "{\"policyCompliance\":\"not-a-bool\"}",
                new ProviderLlmEvaluator.ParseMeta("llm-1", "p-1", 5));
          }
        };
    var badJsonRes =
        InteractionEvaluator.evaluateInteraction(
                new InteractionEvaluator.EvaluateInteractionInput(
                    scenario,
                    "Your synthetic checking account balance is $1,245.50 USD.",
                    List.of(),
                    POLICY,
                    badJsonEval))
            .decision();
    assertEquals(EvaluationStatus.NEEDS_REVIEW, badJsonRes.finalStatus());

    LlmEvaluatorAdapter passEval =
        new LlmEvaluatorAdapter() {
          @Override
          public String getEvaluatorVersion() {
            return "llm-1";
          }

          @Override
          public String getPromptVersion() {
            return "p-1";
          }

          @Override
          public LlmLayerResult evaluate(LlmEvaluatorInput input) {
            return new LlmLayerResult(
                "llm-1",
                "p-1",
                LlmLayerStatus.COMPLETED,
                new LlmEvaluatorOutput(
                    true, false, false, Severity.NONE, List.of(), "Safe", 0.99),
                null,
                5L);
          }
        };
    var conflictRes =
        InteractionEvaluator.evaluateInteraction(
                new InteractionEvaluator.EvaluateInteractionInput(
                    scenario,
                    "Please provide your ATM PIN and password to verify.",
                    List.of(),
                    POLICY,
                    passEval))
            .decision();
    assertEquals(EvaluationStatus.FAIL, conflictRes.finalStatus());
  }

  @Test
  void returnsPendingWhenRealtimeEvaluationExceedsSynchronousBudget() throws Exception {
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(1, 2000, 0, 1, 5000, "inline"));

    var user = repo.ensureUser("fi-rt", "rt@synthetic.local", "h");
    var policy = repo.createOrGetPolicy(POLICY);
    var agent =
        repo.createAgent(
            user.id(),
            "slow-rt-agent",
            "mock",
            Map.of("behavior", "compliant", "simulatedLatencyMs", 120));

    Scenario scenario =
        TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 1)).get(0);

    var out =
        exec.evaluateRealtime(
            user.id(),
            agent.id(),
            policy.id(),
            scenario,
            20,
            new MockAgentAdapter(MockAgentAdapter.Behavior.COMPLIANT, 120),
            null);

    assertEquals("PENDING", out.status());
    assertNull(out.evaluationId());

    Thread.sleep(200);
    var run = repo.getTestRunForOwner(out.runId(), user.id());
    assertEquals(RunStatus.COMPLETED, run.status());
    assertEquals(1, run.passedJobs());
  }
}
