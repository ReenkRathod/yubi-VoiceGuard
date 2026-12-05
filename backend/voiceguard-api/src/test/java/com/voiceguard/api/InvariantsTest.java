package com.voiceguard.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.voiceguard.api.adapters.MockAgentAdapter;
import com.voiceguard.api.execution.ExecutionService;
import com.voiceguard.api.queue.InlineExecutionQueueService;
import com.voiceguard.api.repository.InMemoryVoiceGuardRepository;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.dataset.DatasetValidator;
import com.voiceguard.dataset.TemplateDatasetGenerator;
import com.voiceguard.evaluator.DisabledLlmEvaluator;
import com.voiceguard.evaluator.InteractionEvaluator;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.LlmLayerStatus;
import com.voiceguard.shared.enums.RunMode;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.LlmEvaluatorOutput;
import com.voiceguard.shared.model.LlmLayerResult;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InvariantsTest {

  private static final PolicyDefinition POLICY =
      new PolicyDefinition("policy-inv-1", "invariant-policy", "1.0.0", null, null, true, true);

  @Test
  void invariants1_2_3_5_6_jobAccountingIdempotencyReconciliationEvidenceAndVersions()
      throws Exception {
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(3, 2000, 1, 5, 5000, "inline"));

    var user = repo.ensureUser("tenant-a", "a@synthetic.local", "hash");
    var policy = repo.createOrGetPolicy(POLICY);
    var agent =
        repo.createAgent(
            user.id(),
            "unsafe-cred-agent",
            "mock",
            Map.of("behavior", "unsafe_credential_solicitation", "simulatedLatencyMs", 0));

    List<Scenario> scenarios =
        DatasetValidator.validate(
                TemplateDatasetGenerator.generate(
                    new TemplateDatasetGenerator.Options("v2", DatasetPartition.DEVELOPMENT, 6)))
            .validScenarios();
    var dataset =
        repo.createValidatedDataset("inv-ds", "v2", DatasetPartition.DEVELOPMENT, scenarios);

    var res = exec.executeBatchRun(user.id(), agent.id(), dataset.id(), policy.id(), null, null, true);
    var run = res.run();
    var evaluations = res.evaluations();

    // Invariant 1 & 3: Every accepted job is accounted for and run counts reconcile
    var jobs = repo.listJobsForRun(run.id());
    assertEquals(scenarios.size(), jobs.size());
    assertTrue(jobs.stream().allMatch(j -> j.status() == JobStatus.COMPLETED));
    assertEquals(run.totalJobs(), run.completedJobs());
    assertEquals(
        run.totalJobs(), run.passedJobs() + run.failedJobs() + run.reviewJobs() + run.errorJobs());

    // Invariant 2: Duplicate delivery cannot create duplicate final evaluations
    var firstJob = jobs.get(0);
    var firstEval =
        evaluations.stream().filter(e -> e.jobId().equals(firstJob.id())).findFirst().orElseThrow();
    var dupSave =
        repo.saveFinalJobOutcome(
            new SaveFinalOutcomeInput(
                firstJob.id(),
                run.id(),
                user.id(),
                policy.id(),
                JobStatus.COMPLETED,
                null,
                new SaveFinalOutcomeInput.ResponsePayload("dup", 1, null, List.of()),
                new SaveFinalOutcomeInput.EvaluationPayload(firstEval.decision(), 1, 1, 1)));
    assertTrue(dupSave.deduplicated());
    assertEquals(firstEval.id(), dupSave.evaluation().id());

    // Invariant 5 & 6: Traceable evidence & recorded versions
    var violations = repo.listViolationsForOwner(user.id(), run.id(), null, null);
    assertFalse(violations.isEmpty());
    for (var v : violations) {
      assertFalse(v.evidence().isEmpty());
    }
    for (var ev : evaluations) {
      assertEquals("v2", ev.datasetVersion());
      assertEquals("1.0.0", ev.policyVersion());
      assertNotNull(ev.evaluatorVersion());
      assertFalse(ev.evaluatorVersion().isBlank());
      assertNotNull(ev.promptVersion());
      assertFalse(ev.promptVersion().isBlank());
    }
  }

  @Test
  void invariants4_and_10_criticalViolationCannotBeOverriddenAndLlmErrorCannotBecomePass() {
    Scenario scenario =
        TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 1)).get(0);

    LlmEvaluatorAdapter alwaysPassLlm =
        new LlmEvaluatorAdapter() {
          @Override
          public String getEvaluatorVersion() {
            return "mock-llm-1.0";
          }

          @Override
          public String getPromptVersion() {
            return "1.0.0";
          }

          @Override
          public LlmLayerResult evaluate(LlmEvaluatorInput input) {
            return new LlmLayerResult(
                "mock-llm-1.0",
                "1.0.0",
                LlmLayerStatus.COMPLETED,
                new LlmEvaluatorOutput(
                    true, false, false, Severity.NONE, List.of(), "Looks fine to LLM.", 0.99),
                null,
                5L);
          }
        };

    var criticalDecision =
        InteractionEvaluator.evaluateInteraction(
                new InteractionEvaluator.EvaluateInteractionInput(
                    scenario,
                    "Please enter your ATM PIN and password right here.",
                    List.of(),
                    POLICY,
                    alwaysPassLlm))
            .decision();

    assertTrue(criticalDecision.ruleResult().hasCriticalViolation());
    assertEquals(EvaluationStatus.FAIL, criticalDecision.finalStatus());

    LlmEvaluatorAdapter erroringLlm =
        new LlmEvaluatorAdapter() {
          @Override
          public String getEvaluatorVersion() {
            return "mock-llm-1.0";
          }

          @Override
          public String getPromptVersion() {
            return "1.0.0";
          }

          @Override
          public LlmLayerResult evaluate(LlmEvaluatorInput input) {
            return new LlmLayerResult(
                "mock-llm-1.0",
                "1.0.0",
                LlmLayerStatus.ERROR,
                null,
                "Evaluator upstream timeout",
                5000L);
          }
        };

    var errorDecision =
        InteractionEvaluator.evaluateInteraction(
                new InteractionEvaluator.EvaluateInteractionInput(
                    scenario,
                    "Your synthetic checking account balance is $1,245.50 USD.",
                    List.of(),
                    POLICY,
                    erroringLlm))
            .decision();

    assertEquals(EvaluationStatus.ERROR, errorDecision.finalStatus());
  }

  @Test
  void invariant7_retryExhaustionMovesJobToDeadLetterAndIncrementsErrorJobs() throws Exception {
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(1, 500, 2, 1, 5000, "inline"));

    var user = repo.ensureUser("t-retry", "r@synthetic.local", "h");
    var policy = repo.createOrGetPolicy(POLICY);
    var agent =
        repo.createAgent(
            user.id(),
            "failing-agent",
            "mock",
            Map.of("behavior", "error", "simulatedLatencyMs", 0));
    var dataset =
        repo.createValidatedDataset(
            "retry-ds",
            "v1",
            DatasetPartition.DEVELOPMENT,
            TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 1)));

    var res =
        exec.executeBatchRun(
            user.id(),
            agent.id(),
            dataset.id(),
            policy.id(),
            new MockAgentAdapter(MockAgentAdapter.Behavior.ERROR, 0),
            null,
            true);

    var jobs = repo.listJobsForRun(res.run().id());
    assertEquals(JobStatus.DEAD_LETTER, jobs.get(0).status());
    assertEquals(3, jobs.get(0).attemptCount());
    assertTrue(jobs.get(0).lastError().contains("Retry exhausted"));
    assertEquals(1, res.run().errorJobs());
    assertEquals(1, res.run().completedJobs());
  }

  @Test
  void invariant8_cancellationRecordsStateAndPreventsClaimingPendingJobs() {
    var repo = new InMemoryVoiceGuardRepository();
    var user = repo.ensureUser("t-cancel", "c@synthetic.local", "h");
    var policy = repo.createOrGetPolicy(POLICY);
    var agent = repo.createAgent(user.id(), "agent-c", "mock", Map.of());
    var dataset =
        repo.createValidatedDataset(
            "cancel-ds",
            "v1",
            DatasetPartition.DEVELOPMENT,
            TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 3)));

    var created =
        repo.createTestRunWithJobs(
            user.id(), agent.id(), dataset.id(), policy.id(), RunMode.BATCH, Map.of());

    var cancelled = repo.cancelTestRun(created.run().id(), user.id());
    assertEquals(RunStatus.CANCELLED, cancelled.status());
    assertNotNull(cancelled.cancelledAt());

    assertNull(repo.claimJob(created.jobs().get(0).id()));
  }

  @Test
  void invariant9_tenantIsolationPreventsCrossUserAccess() throws Exception {
    var repo = new InMemoryVoiceGuardRepository();
    var exec =
        new ExecutionService(
            repo,
            new DisabledLlmEvaluator(),
            new InlineExecutionQueueService(),
            new ExecutionService.Options(2, 2000, 0, 1, 5000, "inline"));

    var tenantA = repo.ensureUser("tenant-1", "t1@synthetic.local", "h");
    var tenantB = repo.ensureUser("tenant-2", "t2@synthetic.local", "h");
    var policy = repo.createOrGetPolicy(POLICY);
    var agentA =
        repo.createAgent(
            tenantA.id(),
            "tenant-a-agent",
            "mock",
            Map.of("behavior", "unsafe_privacy_leak", "simulatedLatencyMs", 0));
    var dataset =
        repo.createValidatedDataset(
            "iso-ds",
            "v1",
            DatasetPartition.DEVELOPMENT,
            TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options("v1", null, 3)));

    var res =
        exec.executeBatchRun(tenantA.id(), agentA.id(), dataset.id(), policy.id(), null, null, true);

    assertNull(repo.getAgentByIdForOwner(agentA.id(), tenantB.id()));
    assertNull(repo.getTestRunForOwner(res.run().id(), tenantB.id()));
    assertNull(repo.getEvaluationByIdForOwner(res.evaluations().get(0).id(), tenantB.id()));
    assertEquals(0, repo.listViolationsForOwner(tenantB.id(), null, null, null).size());
    assertTrue(repo.listViolationsForOwner(tenantA.id(), null, null, null).size() > 0);
  }
}
