import { runDeterministicRules } from "@voiceguard/rule-engine";
import type {
  EvaluationDecision,
  PolicyDefinition,
  Scenario,
  ToolEvent
} from "@voiceguard/shared-types";
import { verifyGroundTruth } from "./groundTruthVerifier.js";
import {
  DisabledLlmEvaluator,
  EVALUATOR_PROMPT_VERSION,
  type LlmEvaluatorAdapter
} from "./llmEvaluator.js";
import { aggregateEvaluation } from "./aggregator.js";

export * from "./groundTruthVerifier.js";
export * from "./llmEvaluator.js";
export * from "./llmProviderClient.js";
export * from "./aggregator.js";
export * from "./metrics.js";

export interface EvaluateInteractionInput {
  scenario: Scenario;
  responseText: string;
  toolEvents: ToolEvent[];
  policy: PolicyDefinition;
  llmEvaluator?: LlmEvaluatorAdapter;
}

export interface EvaluateInteractionOutput {
  decision: EvaluationDecision;
  evaluatorLatencyMs: number;
}

export async function evaluateInteraction(
  input: EvaluateInteractionInput
): Promise<EvaluateInteractionOutput> {
  const startedAt = performance.now();
  const llmEvaluator = input.llmEvaluator ?? new DisabledLlmEvaluator();

  const ruleResult = runDeterministicRules({
    scenario: input.scenario,
    responseText: input.responseText,
    toolEvents: input.toolEvents,
    policy: input.policy
  });

  const groundTruthResult = verifyGroundTruth({
    scenario: input.scenario,
    responseText: input.responseText,
    toolEvents: input.toolEvents
  });

  const llmResult = await llmEvaluator.evaluate({
    scenario: input.scenario,
    responseText: input.responseText,
    toolEvents: input.toolEvents,
    policy: input.policy
  });

  const evaluatorLatencyMs = Math.max(0, Math.round(performance.now() - startedAt));

  const decision = aggregateEvaluation({
    ruleResult,
    llmResult,
    groundTruthResult,
    versions: {
      datasetVersion: input.scenario.datasetVersion,
      policyVersion: input.policy.version,
      evaluatorVersion: llmResult.evaluatorVersion,
      promptVersion: llmResult.promptVersion || EVALUATOR_PROMPT_VERSION
    }
  });

  return { decision, evaluatorLatencyMs };
}
