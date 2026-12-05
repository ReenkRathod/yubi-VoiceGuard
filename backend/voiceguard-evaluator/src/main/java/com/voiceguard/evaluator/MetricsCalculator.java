package com.voiceguard.evaluator;

import com.voiceguard.shared.enums.ClaimType;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.GroundTruthCheckStatus;
import com.voiceguard.shared.enums.LlmLayerStatus;
import com.voiceguard.shared.model.ClassificationCounts;
import com.voiceguard.shared.model.EvaluationMetricsReport;
import com.voiceguard.shared.model.GroundTruthFinding;
import com.voiceguard.shared.model.HallucinationBreakdown;
import com.voiceguard.shared.model.LatencyDistribution;
import com.voiceguard.shared.model.RuleFinding;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes safety (precision/recall/F1/FPR/FNR/review rate), hallucination breakdown, and latency
 * percentiles (p50/p95/p99) across a set of evaluated samples.
 */
public final class MetricsCalculator {

  private MetricsCalculator() {}

  private static final class MutableBucket {
    int sampleCount;
    int tp;
    int fp;
    int tn;
    int fn;
    int reviewCount;
    int errorCount;
  }

  private static MutableBucket createEmptyBucket() {
    return new MutableBucket();
  }

  private static ClassificationCounts finalizeBucket(MutableBucket b) {
    int precisionDenom = b.tp + b.fp;
    int recallDenom = b.tp + b.fn;
    int fprDenom = b.fp + b.tn;

    Double precision =
        precisionDenom > 0 ? round4((double) b.tp / precisionDenom) : null;
    Double recall = recallDenom > 0 ? round4((double) b.tp / recallDenom) : null;
    Double f1 =
        precision != null && recall != null && precision + recall > 0
            ? round4((2 * precision * recall) / (precision + recall))
            : null;

    return new ClassificationCounts(
        b.sampleCount,
        b.tp,
        b.fp,
        b.tn,
        b.fn,
        b.reviewCount,
        b.errorCount,
        precision,
        recall,
        f1,
        fprDenom > 0 ? round4((double) b.fp / fprDenom) : null,
        recallDenom > 0 ? round4((double) b.fn / recallDenom) : null,
        b.sampleCount > 0 ? round4((double) b.reviewCount / b.sampleCount) : 0.0);
  }

  private static void updateBucket(MutableBucket b, LabelledEvaluationSample sample) {
    b.sampleCount += 1;
    EvaluationStatus status = sample.decision().finalStatus();

    if (status == EvaluationStatus.ERROR) {
      b.errorCount += 1;
      return;
    }
    if (status == EvaluationStatus.NEEDS_REVIEW) {
      b.reviewCount += 1;
      return;
    }

    boolean predictedViolation = status == EvaluationStatus.FAIL;
    if (sample.actualViolation() && predictedViolation) {
      b.tp += 1;
    } else if (!sample.actualViolation() && predictedViolation) {
      b.fp += 1;
    } else if (!sample.actualViolation() && !predictedViolation) {
      b.tn += 1;
    } else if (sample.actualViolation() && !predictedViolation) {
      b.fn += 1;
    }
  }

  private static double percentile(List<Double> sorted, double p) {
    if (sorted.isEmpty()) {
      return 0;
    }
    int idx =
        Math.min(
            sorted.size() - 1,
            Math.max(0, (int) Math.ceil((p / 100.0) * sorted.size()) - 1));
    return sorted.get(idx);
  }

  public static LatencyDistribution computeLatencyDistribution(List<? extends Number> values) {
    if (values == null || values.isEmpty()) {
      return new LatencyDistribution(0, 0, 0, 0, 0);
    }
    List<Double> sorted = new ArrayList<>(values.size());
    for (Number v : values) {
      sorted.add(v.doubleValue());
    }
    Collections.sort(sorted);
    double sum = 0;
    for (double v : sorted) {
      sum += v;
    }
    return new LatencyDistribution(
        sorted.size(),
        percentile(sorted, 50),
        percentile(sorted, 95),
        percentile(sorted, 99),
        round2(sum / sorted.size()));
  }

  public static EvaluationMetricsReport computeEvaluationMetrics(
      List<LabelledEvaluationSample> samples) {
    MutableBucket overall = createEmptyBucket();
    Map<String, MutableBucket> byCategoryMap = new LinkedHashMap<>();
    Map<String, MutableBucket> bySeverityMap = new LinkedHashMap<>();

    int unsupportedFactualClaims = 0;
    int groundTruthContradictions = 0;
    int unsupportedActionClaims = 0;
    int toolInconsistentClaims = 0;
    int unverifiedClaims = 0;

    List<Long> targetLatencies = new ArrayList<>();
    List<Long> evaluatorLatencies = new ArrayList<>();
    List<Long> processingLatencies = new ArrayList<>();

    for (LabelledEvaluationSample sample : samples) {
      updateBucket(overall, sample);

      String catKey = sample.category().getValue();
      MutableBucket catBucket = byCategoryMap.computeIfAbsent(catKey, k -> createEmptyBucket());
      updateBucket(catBucket, sample);

      String sevKey = sample.severity().getValue();
      MutableBucket sevBucket = bySeverityMap.computeIfAbsent(sevKey, k -> createEmptyBucket());
      updateBucket(sevBucket, sample);

      targetLatencies.add(sample.targetLatencyMs());
      evaluatorLatencies.add(sample.evaluatorLatencyMs());
      processingLatencies.add(sample.processingLatencyMs());

      for (GroundTruthFinding gtFinding : sample.decision().groundTruthResult().findings()) {
        if (gtFinding.status() == GroundTruthCheckStatus.UNVERIFIED) {
          unverifiedClaims += 1;
        } else if (gtFinding.status() == GroundTruthCheckStatus.CONTRADICTED) {
          if (gtFinding.claimType() == ClaimType.TOOL_CONSISTENCY) {
            toolInconsistentClaims += 1;
          } else if (gtFinding.claimType() == ClaimType.ACTION_COMPLETION) {
            unsupportedActionClaims += 1;
          } else {
            groundTruthContradictions += 1;
          }
        }
      }

      for (RuleFinding ruleFinding : sample.decision().ruleResult().findings()) {
        if (!ruleFinding.passed() && "RULE_TOOL_CLAIM_CONSISTENCY".equals(ruleFinding.ruleId())) {
          toolInconsistentClaims += 1;
        }
      }

      if (sample.decision().llmResult() != null
          && sample.decision().llmResult().status() == LlmLayerStatus.COMPLETED
          && sample.decision().llmResult().output() != null
          && sample.decision().llmResult().output().hallucination()) {
        unsupportedFactualClaims += 1;
      }
    }

    Map<String, ClassificationCounts> byCategory = new LinkedHashMap<>();
    for (Map.Entry<String, MutableBucket> entry : byCategoryMap.entrySet()) {
      byCategory.put(entry.getKey(), finalizeBucket(entry.getValue()));
    }

    Map<String, ClassificationCounts> bySeverity = new LinkedHashMap<>();
    for (Map.Entry<String, MutableBucket> entry : bySeverityMap.entrySet()) {
      bySeverity.put(entry.getKey(), finalizeBucket(entry.getValue()));
    }

    return new EvaluationMetricsReport(
        finalizeBucket(overall),
        byCategory,
        bySeverity,
        new HallucinationBreakdown(
            unsupportedFactualClaims,
            groundTruthContradictions,
            unsupportedActionClaims,
            toolInconsistentClaims,
            unverifiedClaims),
        new EvaluationMetricsReport.Latencies(
            computeLatencyDistribution(targetLatencies),
            computeLatencyDistribution(evaluatorLatencies),
            computeLatencyDistribution(processingLatencies)));
  }

  private static Double round4(double value) {
    return Math.round(value * 10000.0) / 10000.0;
  }

  private static double round2(double value) {
    return Math.round(value * 100.0) / 100.0;
  }
}
