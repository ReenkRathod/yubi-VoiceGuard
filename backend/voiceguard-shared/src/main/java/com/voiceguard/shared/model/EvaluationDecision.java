package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.EvaluationStatus;
import java.util.List;

public record EvaluationDecision(
    EvaluationStatus finalStatus,
    RuleEngineResult ruleResult,
    LlmLayerResult llmResult,
    GroundTruthResult groundTruthResult,
    List<ViolationRecord> violations,
    List<String> reasons,
    Versions versions) {

  public EvaluationDecision {
    violations = violations == null ? List.of() : List.copyOf(violations);
    reasons = reasons == null ? List.of() : List.copyOf(reasons);
  }

  public record Versions(
      String datasetVersion, String policyVersion, String evaluatorVersion, String promptVersion) {}
}
