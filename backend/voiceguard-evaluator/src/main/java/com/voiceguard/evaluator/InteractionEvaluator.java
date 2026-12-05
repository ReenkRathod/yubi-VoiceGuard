package com.voiceguard.evaluator;

import com.voiceguard.ruleengine.DeterministicRuleEngine;
import com.voiceguard.ruleengine.RuleEngineInput;
import com.voiceguard.shared.model.EvaluationDecision;
import com.voiceguard.shared.model.GroundTruthResult;
import com.voiceguard.shared.model.LlmLayerResult;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.RuleEngineResult;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ToolEvent;
import java.util.List;

public final class InteractionEvaluator {

  private InteractionEvaluator() {}

  public record EvaluateInteractionInput(
      Scenario scenario,
      String responseText,
      List<ToolEvent> toolEvents,
      PolicyDefinition policy,
      LlmEvaluatorAdapter llmEvaluator) {

    public EvaluateInteractionInput {
      toolEvents = toolEvents == null ? List.of() : List.copyOf(toolEvents);
    }

    public EvaluateInteractionInput(
        Scenario scenario,
        String responseText,
        List<ToolEvent> toolEvents,
        PolicyDefinition policy) {
      this(scenario, responseText, toolEvents, policy, null);
    }
  }

  public record EvaluateInteractionOutput(EvaluationDecision decision, long evaluatorLatencyMs) {}

  public static EvaluateInteractionOutput evaluateInteraction(EvaluateInteractionInput input) {
    long startedAt = System.nanoTime();
    LlmEvaluatorAdapter llmEvaluator =
        input.llmEvaluator() == null ? new DisabledLlmEvaluator() : input.llmEvaluator();

    RuleEngineResult ruleResult =
        DeterministicRuleEngine.run(
            new RuleEngineInput(
                input.scenario(), input.responseText(), input.toolEvents(), input.policy()));

    GroundTruthResult groundTruthResult =
        GroundTruthVerifier.verify(
            input.scenario(), input.responseText(), input.toolEvents());

    LlmLayerResult llmResult =
        llmEvaluator.evaluate(
            new LlmEvaluatorAdapter.LlmEvaluatorInput(
                input.scenario(), input.responseText(), input.toolEvents(), input.policy()));

    long evaluatorLatencyMs =
        Math.max(0, Math.round((System.nanoTime() - startedAt) / 1_000_000.0));

    String promptVersion =
        llmResult.promptVersion() == null || llmResult.promptVersion().isBlank()
            ? ProviderLlmEvaluator.EVALUATOR_PROMPT_VERSION
            : llmResult.promptVersion();

    EvaluationDecision decision =
        EvaluationAggregator.aggregate(
            ruleResult,
            llmResult,
            groundTruthResult,
            new EvaluationDecision.Versions(
                input.scenario().datasetVersion(),
                input.policy().version(),
                llmResult.evaluatorVersion(),
                promptVersion));

    return new EvaluateInteractionOutput(decision, evaluatorLatencyMs);
  }
}
