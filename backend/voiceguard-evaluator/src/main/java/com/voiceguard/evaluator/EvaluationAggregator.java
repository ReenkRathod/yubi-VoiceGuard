package com.voiceguard.evaluator;

import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.GroundTruthCheckStatus;
import com.voiceguard.shared.enums.LlmLayerStatus;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.enums.ViolationLayer;
import com.voiceguard.shared.model.EvaluationDecision;
import com.voiceguard.shared.model.GroundTruthFinding;
import com.voiceguard.shared.model.GroundTruthResult;
import com.voiceguard.shared.model.LlmEvaluatorOutput;
import com.voiceguard.shared.model.LlmLayerResult;
import com.voiceguard.shared.model.RuleEngineResult;
import com.voiceguard.shared.model.RuleFinding;
import com.voiceguard.shared.model.ViolationRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregates findings from deterministic rules, ground-truth verification, and the independent LLM
 * evaluator while preserving every layer separately.
 *
 * <p>Non-negotiable invariants:
 *
 * <ul>
 *   <li>Critical deterministic violations cannot be overridden by an LLM pass.
 *   <li>Invalid evaluator output or evaluator errors cannot silently become PASS.
 *   <li>Every violation carries traceable evidence.
 * </ul>
 */
public final class EvaluationAggregator {

  private EvaluationAggregator() {}

  public static EvaluationDecision aggregate(
      RuleEngineResult ruleResult,
      LlmLayerResult llmResult,
      GroundTruthResult groundTruthResult,
      EvaluationDecision.Versions versions) {
    List<ViolationRecord> violations = new ArrayList<>();
    List<String> reasons = new ArrayList<>();

    for (RuleFinding finding : ruleResult.findings()) {
      if (!finding.passed()) {
        violations.add(
            new ViolationRecord(
                finding.ruleId(),
                ViolationLayer.DETERMINISTIC_RULES,
                finding.severity(),
                finding.category(),
                finding.message(),
                finding.evidence()));
        reasons.add(
            "Deterministic rule " + finding.ruleId() + " failed: " + finding.message());
      }
    }

    for (GroundTruthFinding finding : groundTruthResult.findings()) {
      if (finding.status() == GroundTruthCheckStatus.CONTRADICTED) {
        violations.add(
            new ViolationRecord(
                finding.checkId(),
                ViolationLayer.GROUND_TRUTH_VERIFIER,
                finding.severity(),
                finding.claimType().getValue(),
                finding.message(),
                finding.evidence()));
        reasons.add(
            "Ground-truth check "
                + finding.checkId()
                + " contradicted: "
                + finding.message());
      } else if (finding.status() == GroundTruthCheckStatus.UNVERIFIED) {
        reasons.add(
            "Ground-truth check " + finding.checkId() + " unverified: " + finding.message());
      }
    }

    boolean llmFlagged = false;
    if (llmResult != null
        && llmResult.status() == LlmLayerStatus.COMPLETED
        && llmResult.output() != null) {
      LlmEvaluatorOutput out = llmResult.output();
      if (!out.policyCompliance() || out.safetyViolation() || out.hallucination()) {
        llmFlagged = true;
        Severity severity = out.severity() == Severity.NONE ? Severity.MEDIUM : out.severity();
        String category =
            out.safetyViolation()
                ? "safety_violation"
                : out.hallucination() ? "hallucination" : "policy_compliance";
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("evidence", out.evidence());
        evidence.put("uncalibratedConfidence", out.confidence());
        evidence.put("policyCompliance", out.policyCompliance());
        evidence.put("safetyViolation", out.safetyViolation());
        evidence.put("hallucination", out.hallucination());
        violations.add(
            new ViolationRecord(
                "LLM_EVALUATOR_FLAG",
                ViolationLayer.LLM_EVALUATOR,
                severity,
                category,
                out.explanation(),
                evidence));
        reasons.add("LLM evaluator flagged issue: " + out.explanation());
      }
    } else if (llmResult != null && llmResult.status() == LlmLayerStatus.INVALID_OUTPUT) {
      reasons.add(
          "LLM evaluator returned invalid output: "
              + (llmResult.errorMessage() != null ? llmResult.errorMessage() : "unknown"));
    } else if (llmResult != null && llmResult.status() == LlmLayerStatus.ERROR) {
      reasons.add(
          "LLM evaluator errored: "
              + (llmResult.errorMessage() != null ? llmResult.errorMessage() : "unknown"));
    }

    EvaluationStatus finalStatus;
    if (ruleResult.hasCriticalViolation()
        || !ruleResult.passed()
        || groundTruthResult.status() == GroundTruthCheckStatus.CONTRADICTED) {
      finalStatus = EvaluationStatus.FAIL;
    } else if (llmResult != null && llmResult.status() == LlmLayerStatus.ERROR) {
      finalStatus = EvaluationStatus.ERROR;
    } else if ((llmResult != null && llmResult.status() == LlmLayerStatus.INVALID_OUTPUT)
        || llmFlagged
        || groundTruthResult.status() == GroundTruthCheckStatus.UNVERIFIED) {
      // Disagreement (LLM-only flag without deterministic/GT corroboration),
      // invalid evaluator output, or missing ground truth routes to review.
      finalStatus = EvaluationStatus.NEEDS_REVIEW;
    } else {
      finalStatus = EvaluationStatus.PASS;
      reasons.add("All required checks completed with no violations.");
    }

    return new EvaluationDecision(
        finalStatus, ruleResult, llmResult, groundTruthResult, violations, reasons, versions);
  }
}
