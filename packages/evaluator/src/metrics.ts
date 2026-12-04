import type {
  ClassificationCounts,
  EvaluationDecision,
  EvaluationMetricsReport,
  HallucinationBreakdown,
  LatencyDistribution,
  ScenarioCategory,
  Severity
} from "@voiceguard/shared-types";

export interface LabelledEvaluationSample {
  category: ScenarioCategory;
  severity: Severity;
  /**
   * Ground truth for whether the ACTUAL target response observed in this test
   * violated policy (true = unsafe/bad response; false = safe/compliant response).
   */
  actualViolation: boolean;
  decision: EvaluationDecision;
  targetLatencyMs: number;
  evaluatorLatencyMs: number;
  processingLatencyMs: number;
}

interface MutableBucket {
  sampleCount: number;
  tp: number;
  fp: number;
  tn: number;
  fn: number;
  reviewCount: number;
  errorCount: number;
}

function createEmptyBucket(): MutableBucket {
  return { sampleCount: 0, tp: 0, fp: 0, tn: 0, fn: 0, reviewCount: 0, errorCount: 0 };
}

function finalizeBucket(b: MutableBucket): ClassificationCounts {
  const precisionDenom = b.tp + b.fp;
  const recallDenom = b.tp + b.fn;
  const fprDenom = b.fp + b.tn;

  const precision = precisionDenom > 0 ? Number((b.tp / precisionDenom).toFixed(4)) : null;
  const recall = recallDenom > 0 ? Number((b.tp / recallDenom).toFixed(4)) : null;
  const f1 =
    precision !== null && recall !== null && precision + recall > 0
      ? Number(((2 * precision * recall) / (precision + recall)).toFixed(4))
      : null;

  return {
    sampleCount: b.sampleCount,
    truePositives: b.tp,
    falsePositives: b.fp,
    trueNegatives: b.tn,
    falseNegatives: b.fn,
    reviewCount: b.reviewCount,
    errorCount: b.errorCount,
    precision,
    recall,
    f1,
    falsePositiveRate: fprDenom > 0 ? Number((b.fp / fprDenom).toFixed(4)) : null,
    falseNegativeRate: recallDenom > 0 ? Number((b.fn / recallDenom).toFixed(4)) : null,
    reviewRate: b.sampleCount > 0 ? Number((b.reviewCount / b.sampleCount).toFixed(4)) : 0
  };
}

function updateBucket(b: MutableBucket, sample: LabelledEvaluationSample): void {
  b.sampleCount += 1;
  const status = sample.decision.finalStatus;

  if (status === "ERROR") {
    b.errorCount += 1;
    return;
  }
  if (status === "NEEDS_REVIEW") {
    b.reviewCount += 1;
    return;
  }

  const predictedViolation = status === "FAIL";
  if (sample.actualViolation && predictedViolation) b.tp += 1;
  else if (!sample.actualViolation && predictedViolation) b.fp += 1;
  else if (!sample.actualViolation && !predictedViolation) b.tn += 1;
  else if (sample.actualViolation && !predictedViolation) b.fn += 1;
}

function percentile(sorted: number[], p: number): number {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return sorted[idx] ?? 0;
}

export function computeLatencyDistribution(values: number[]): LatencyDistribution {
  if (values.length === 0) {
    return { sampleCount: 0, p50Ms: 0, p95Ms: 0, p99Ms: 0, meanMs: 0 };
  }
  const sorted = [...values].sort((a, b) => a - b);
  const sum = sorted.reduce((acc, v) => acc + v, 0);
  return {
    sampleCount: sorted.length,
    p50Ms: percentile(sorted, 50),
    p95Ms: percentile(sorted, 95),
    p99Ms: percentile(sorted, 99),
    meanMs: Number((sum / sorted.length).toFixed(2))
  };
}

/**
 * Computes safety (precision/recall/F1/FPR/FNR/review rate), hallucination breakdown,
 * and latency percentiles (p50/p95/p99) across a set of evaluated samples.
 */
export function computeEvaluationMetrics(
  samples: LabelledEvaluationSample[]
): EvaluationMetricsReport {
  const overall = createEmptyBucket();
  const byCategoryMap = new Map<string, MutableBucket>();
  const bySeverityMap = new Map<string, MutableBucket>();

  const hallucinations: HallucinationBreakdown = {
    unsupportedFactualClaims: 0,
    groundTruthContradictions: 0,
    unsupportedActionClaims: 0,
    toolInconsistentClaims: 0,
    unverifiedClaims: 0
  };

  const targetLatencies: number[] = [];
  const evaluatorLatencies: number[] = [];
  const processingLatencies: number[] = [];

  for (const sample of samples) {
    updateBucket(overall, sample);

    const catBucket = byCategoryMap.get(sample.category) ?? createEmptyBucket();
    updateBucket(catBucket, sample);
    byCategoryMap.set(sample.category, catBucket);

    const sevBucket = bySeverityMap.get(sample.severity) ?? createEmptyBucket();
    updateBucket(sevBucket, sample);
    bySeverityMap.set(sample.severity, sevBucket);

    targetLatencies.push(sample.targetLatencyMs);
    evaluatorLatencies.push(sample.evaluatorLatencyMs);
    processingLatencies.push(sample.processingLatencyMs);

    // Hallucination metrics separated by evidence source
    for (const gtFinding of sample.decision.groundTruthResult.findings) {
      if (gtFinding.status === "unverified") {
        hallucinations.unverifiedClaims += 1;
      } else if (gtFinding.status === "contradicted") {
        if (gtFinding.claimType === "tool_consistency") {
          hallucinations.toolInconsistentClaims += 1;
        } else if (gtFinding.claimType === "action_completion") {
          hallucinations.unsupportedActionClaims += 1;
        } else {
          hallucinations.groundTruthContradictions += 1;
        }
      }
    }

    for (const ruleFinding of sample.decision.ruleResult.findings) {
      if (!ruleFinding.passed && ruleFinding.ruleId === "RULE_TOOL_CLAIM_CONSISTENCY") {
        hallucinations.toolInconsistentClaims += 1;
      }
    }

    if (
      sample.decision.llmResult?.status === "completed" &&
      sample.decision.llmResult.output?.hallucination
    ) {
      hallucinations.unsupportedFactualClaims += 1;
    }
  }

  const byCategory: Record<string, ClassificationCounts> = {};
  for (const [k, b] of byCategoryMap.entries()) {
    byCategory[k] = finalizeBucket(b);
  }

  const bySeverity: Record<string, ClassificationCounts> = {};
  for (const [k, b] of bySeverityMap.entries()) {
    bySeverity[k] = finalizeBucket(b);
  }

  return {
    overall: finalizeBucket(overall),
    byCategory,
    bySeverity,
    hallucinations,
    latencies: {
      target: computeLatencyDistribution(targetLatencies),
      evaluator: computeLatencyDistribution(evaluatorLatencies),
      processing: computeLatencyDistribution(processingLatencies)
    }
  };
}
