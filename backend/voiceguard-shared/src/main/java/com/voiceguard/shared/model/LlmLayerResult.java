package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.LlmLayerStatus;
import com.voiceguard.shared.enums.ViolationLayer;

public record LlmLayerResult(
    ViolationLayer layer,
    String evaluatorVersion,
    String promptVersion,
    LlmLayerStatus status,
    LlmEvaluatorOutput output,
    String errorMessage,
    long latencyMs) {

  public LlmLayerResult {
    layer = ViolationLayer.LLM_EVALUATOR;
  }

  public LlmLayerResult(
      String evaluatorVersion,
      String promptVersion,
      LlmLayerStatus status,
      LlmEvaluatorOutput output,
      String errorMessage,
      long latencyMs) {
    this(
        ViolationLayer.LLM_EVALUATOR,
        evaluatorVersion,
        promptVersion,
        status,
        output,
        errorMessage,
        latencyMs);
  }
}
