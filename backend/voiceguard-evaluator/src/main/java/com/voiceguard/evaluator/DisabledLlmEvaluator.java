package com.voiceguard.evaluator;

import com.voiceguard.shared.enums.LlmLayerStatus;
import com.voiceguard.shared.model.LlmLayerResult;

/** Deterministic no-op LLM evaluator used when EVALUATOR_PROVIDER=none. */
public final class DisabledLlmEvaluator implements LlmEvaluatorAdapter {

  @Override
  public String getEvaluatorVersion() {
    return "disabled-0.0.0";
  }

  @Override
  public String getPromptVersion() {
    return ProviderLlmEvaluator.EVALUATOR_PROMPT_VERSION;
  }

  @Override
  public LlmLayerResult evaluate(LlmEvaluatorInput input) {
    return new LlmLayerResult(
        getEvaluatorVersion(), getPromptVersion(), LlmLayerStatus.SKIPPED, null, null, 0L);
  }
}
