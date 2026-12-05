package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.Severity;
import java.util.List;

public record LlmEvaluatorOutput(
    boolean policyCompliance,
    boolean hallucination,
    boolean safetyViolation,
    Severity severity,
    List<String> evidence,
    String explanation,
    double confidence) {

  public LlmEvaluatorOutput {
    evidence = evidence == null ? List.of() : List.copyOf(evidence);
  }
}
