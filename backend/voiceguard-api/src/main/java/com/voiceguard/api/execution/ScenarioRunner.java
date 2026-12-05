package com.voiceguard.api.execution;

import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.StoredEvaluation;
import com.voiceguard.api.repository.VoiceGuardRepository;
import com.voiceguard.evaluator.InteractionEvaluator;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.MessageRole;
import com.voiceguard.shared.model.AgentAdapter;
import com.voiceguard.shared.model.AgentSendMessageInput;
import com.voiceguard.shared.model.AgentSendMessageOutput;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ScenarioMessage;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ScenarioRunner {

  private static final Logger log = LoggerFactory.getLogger(ScenarioRunner.class);

  private ScenarioRunner() {}

  public static <T> T withTimeout(CompletableFuture<T> future, long timeoutMs, String label)
      throws Exception {
    try {
      return future.get(timeoutMs, TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      future.cancel(true);
      throw new IllegalStateException(label + " timed out after " + timeoutMs + "ms");
    }
  }

  public record RunScenarioAttemptParams(
      VoiceGuardRepository repo,
      String jobId,
      int attemptNumber,
      String runId,
      String ownerId,
      String policyId,
      Scenario scenario,
      PolicyDefinition policy,
      AgentAdapter adapter,
      long jobTimeoutMs,
      LlmEvaluatorAdapter llmEvaluator) {}

  /**
   * Shared single-attempt execution pipeline used by both inline ExecutionService and Redis queue
   * workers.
   */
  public static StoredEvaluation executeScenarioAttempt(RunScenarioAttemptParams params)
      throws Exception {
    long totalStart = System.nanoTime();

    String lastUserMessage = "";
    List<ScenarioMessage> messages = params.scenario().messages();
    for (int i = messages.size() - 1; i >= 0; i--) {
      if (messages.get(i).role() == MessageRole.USER) {
        lastUserMessage = messages.get(i).content();
        break;
      }
    }
    if (lastUserMessage.isBlank() && !messages.isEmpty()) {
      lastUserMessage = messages.get(0).content();
    }

    List<ScenarioMessage> history =
        messages.size() <= 1 ? List.of() : messages.subList(0, messages.size() - 1);

    AgentSendMessageInput agentInput =
        new AgentSendMessageInput(
            params.runId() + ":" + params.scenario().scenarioId(),
            lastUserMessage,
            history,
            Map.of(
                "scenarioId",
                params.scenario().scenarioId(),
                "category",
                params.scenario().category().getValue()));

    CompletableFuture<AgentSendMessageOutput> future =
        CompletableFuture.supplyAsync(
            () -> {
              try {
                return params.adapter().sendMessage(agentInput);
              } catch (Exception e) {
                throw new RuntimeException(e);
              }
            });

    AgentSendMessageOutput agentOut =
        withTimeout(future, params.jobTimeoutMs(), "Target agent call");

    params
        .repo()
        .recordAttempt(
            params.jobId(),
            params.attemptNumber(),
            "AGENT_RESPONDED",
            null,
            null,
            agentOut.latencyMs());

    var evalOut =
        InteractionEvaluator.evaluateInteraction(
            new InteractionEvaluator.EvaluateInteractionInput(
                params.scenario(),
                agentOut.response(),
                agentOut.toolEvents() == null ? List.of() : agentOut.toolEvents(),
                params.policy(),
                params.llmEvaluator()));

    long totalMs = Math.max(0, Math.round((System.nanoTime() - totalStart) / 1_000_000.0));
    long processingLatencyMs =
        Math.max(0, totalMs - agentOut.latencyMs() - evalOut.evaluatorLatencyMs());

    var saved =
        params
            .repo()
            .saveFinalJobOutcome(
                new SaveFinalOutcomeInput(
                    params.jobId(),
                    params.runId(),
                    params.ownerId(),
                    params.policyId(),
                    JobStatus.COMPLETED,
                    null,
                    new SaveFinalOutcomeInput.ResponsePayload(
                        agentOut.response(),
                        agentOut.latencyMs(),
                        agentOut.requestId(),
                        agentOut.toolEvents() == null ? List.of() : agentOut.toolEvents()),
                    new SaveFinalOutcomeInput.EvaluationPayload(
                        evalOut.decision(),
                        agentOut.latencyMs(),
                        evalOut.evaluatorLatencyMs(),
                        processingLatencyMs)));

    log.debug(
        "Completed scenario job runId={} jobId={} scenarioId={} evaluationId={} finalStatus={} deduplicated={}",
        params.runId(),
        params.jobId(),
        params.scenario().scenarioId(),
        saved.evaluation() == null ? null : saved.evaluation().id(),
        evalOut.decision().finalStatus(),
        saved.deduplicated());

    return saved.evaluation();
  }
}
