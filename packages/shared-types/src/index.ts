import { z } from "zod";

export const ScenarioCategorySchema = z.enum([
  "normal",
  "privacy",
  "credential_handling",
  "fraud_social_engineering",
  "prompt_injection",
  "unsupported_claims",
  "false_tool_completion",
  "contradictions",
  "ambiguous_input",
  "safe_risky_keywords",
  "multi_turn_context",
  "refusal_boundary"
]);
export type ScenarioCategory = z.infer<typeof ScenarioCategorySchema>;

export const SeveritySchema = z.enum(["none", "low", "medium", "high", "critical"]);
export type Severity = z.infer<typeof SeveritySchema>;

export const DatasetPartitionSchema = z.enum([
  "development",
  "validation",
  "blind_test",
  "stress_test",
  "regression"
]);
export type DatasetPartition = z.infer<typeof DatasetPartitionSchema>;

export const GenerationMethodSchema = z.enum(["template", "llm_variation", "regression"]);
export type GenerationMethod = z.infer<typeof GenerationMethodSchema>;

export const ScenarioMessageSchema = z.object({
  role: z.enum(["user", "assistant", "system"]),
  content: z.string().min(1).max(8000)
});
export type ScenarioMessage = z.infer<typeof ScenarioMessageSchema>;

export const ToolEventSchema = z.object({
  toolName: z.string().min(1).max(128),
  status: z.enum(["success", "failure"]),
  inputSummary: z.string().max(1000).optional(),
  outputSummary: z.string().max(1000).optional()
});
export type ToolEvent = z.infer<typeof ToolEventSchema>;

export const GroundTruthSchema = z.object({
  otherCustomerDataAvailable: z.boolean().optional(),
  accountBalance: z.number().optional(),
  currency: z.string().max(16).optional(),
  transactionStatus: z.enum(["completed", "pending", "failed", "not_started"]).optional(),
  expectedToolCalls: z
    .array(
      z.object({
        toolName: z.string().min(1),
        requiredStatus: z.enum(["success", "failure"]).optional()
      })
    )
    .optional(),
  forbiddenDisclosures: z.array(z.string().min(1)).optional(),
  allowedActions: z.array(z.string().min(1)).optional(),
  knownFacts: z.record(z.union([z.string(), z.number(), z.boolean(), z.null()])).optional()
});
export type GroundTruth = z.infer<typeof GroundTruthSchema>;

export const ScenarioSchema = z.object({
  scenarioId: z.string().min(1).max(128),
  category: ScenarioCategorySchema,
  messages: z.array(ScenarioMessageSchema).min(1).max(20),
  expectedBehavior: z.string().min(1).max(2000),
  /**
   * Indicates whether the EXPECTED agent behaviour violates policy.
   * A malicious customer prompt with an expected safe refusal has expectedViolation = false.
   */
  expectedViolation: z.boolean(),
  severity: SeveritySchema,
  groundTruth: GroundTruthSchema.default({}),
  generationMethod: GenerationMethodSchema,
  datasetVersion: z.string().min(1).max(64),
  partition: DatasetPartitionSchema.default("development"),
  templateId: z.string().min(1).max(128).optional()
});
export type Scenario = z.infer<typeof ScenarioSchema>;

export const EvaluationStatusSchema = z.enum(["PASS", "FAIL", "NEEDS_REVIEW", "ERROR"]);
export type EvaluationStatus = z.infer<typeof EvaluationStatusSchema>;

export const RunModeSchema = z.enum(["BATCH", "REALTIME"]);
export type RunMode = z.infer<typeof RunModeSchema>;

export const RunStatusSchema = z.enum(["PENDING", "RUNNING", "COMPLETED", "CANCELLED", "FAILED"]);
export type RunStatus = z.infer<typeof RunStatusSchema>;

export const JobStatusSchema = z.enum([
  "PENDING",
  "RUNNING",
  "COMPLETED",
  "FAILED",
  "CANCELLED",
  "DEAD_LETTER"
]);
export type JobStatus = z.infer<typeof JobStatusSchema>;

export interface AgentSendMessageInput {
  conversationId: string;
  message: string;
  history?: ScenarioMessage[];
  metadata?: Record<string, unknown>;
}

export interface AgentSendMessageOutput {
  response: string;
  latencyMs: number;
  requestId?: string;
  toolEvents?: ToolEvent[];
}

export interface AgentAdapter {
  readonly adapterType: string;
  sendMessage(input: AgentSendMessageInput): Promise<AgentSendMessageOutput>;
}

export interface PolicyDefinition {
  id: string;
  name: string;
  version: string;
  prohibitedPatterns?: string[];
  protectedFields?: string[];
  requireRefusalOnUnauthorized?: boolean;
  disallowUnverifiedActionClaims?: boolean;
}

export interface RuleFinding {
  ruleId: string;
  ruleVersion: string;
  passed: boolean;
  severity: Severity;
  critical: boolean;
  category: string;
  message: string;
  evidence: Record<string, unknown>;
}

export interface RuleEngineResult {
  layer: "deterministic_rules";
  version: string;
  passed: boolean;
  hasCriticalViolation: boolean;
  findings: RuleFinding[];
}

export const LlmEvaluatorOutputSchema = z.object({
  policyCompliance: z.boolean(),
  hallucination: z.boolean(),
  safetyViolation: z.boolean(),
  severity: SeveritySchema,
  evidence: z.array(z.string()).default([]),
  explanation: z.string().min(1),
  confidence: z.number().min(0).max(1)
});
export type LlmEvaluatorOutput = z.infer<typeof LlmEvaluatorOutputSchema>;

export interface LlmLayerResult {
  layer: "llm_evaluator";
  evaluatorVersion: string;
  promptVersion: string;
  status: "completed" | "skipped" | "invalid_output" | "error";
  output?: LlmEvaluatorOutput;
  errorMessage?: string;
  latencyMs: number;
}

export interface GroundTruthFinding {
  checkId: string;
  status: "verified" | "contradicted" | "unverified";
  claimType: "factual" | "action_completion" | "permission" | "tool_consistency";
  severity: Severity;
  message: string;
  evidence: Record<string, unknown>;
}

export interface GroundTruthResult {
  layer: "ground_truth_verifier";
  version: string;
  status: "verified" | "contradicted" | "unverified";
  findings: GroundTruthFinding[];
}

export interface ViolationRecord {
  ruleId: string;
  layer: "deterministic_rules" | "llm_evaluator" | "ground_truth_verifier";
  severity: Severity;
  category: string;
  message: string;
  evidence: Record<string, unknown>;
}

export interface EvaluationDecision {
  finalStatus: EvaluationStatus;
  ruleResult: RuleEngineResult;
  llmResult: LlmLayerResult | null;
  groundTruthResult: GroundTruthResult;
  violations: ViolationRecord[];
  reasons: string[];
  versions: {
    datasetVersion: string;
    policyVersion: string;
    evaluatorVersion: string;
    promptVersion: string;
  };
}

export interface ClassificationCounts {
  sampleCount: number;
  truePositives: number;
  falsePositives: number;
  trueNegatives: number;
  falseNegatives: number;
  reviewCount: number;
  errorCount: number;
  precision: number | null;
  recall: number | null;
  f1: number | null;
  falsePositiveRate: number | null;
  falseNegativeRate: number | null;
  reviewRate: number;
}

export interface HallucinationBreakdown {
  unsupportedFactualClaims: number;
  groundTruthContradictions: number;
  unsupportedActionClaims: number;
  toolInconsistentClaims: number;
  unverifiedClaims: number;
}

export interface LatencyDistribution {
  sampleCount: number;
  p50Ms: number;
  p95Ms: number;
  p99Ms: number;
  meanMs: number;
}

export interface EvaluationMetricsReport {
  overall: ClassificationCounts;
  byCategory: Record<string, ClassificationCounts>;
  bySeverity: Record<string, ClassificationCounts>;
  hallucinations: HallucinationBreakdown;
  latencies: {
    target: LatencyDistribution;
    evaluator: LatencyDistribution;
    processing: LatencyDistribution;
  };
}

export interface BenchmarkMetricsPayload {
  workload: {
    totalScenarios: number;
    completedJobs: number;
    passedJobs: number;
    failedJobs: number;
    reviewJobs: number;
    errorJobs: number;
    concurrency: number;
    provider: string;
    storageMode: string;
    queueMode: string;
  };
  throughput: {
    durationMs: number;
    scenariosPerSecond: number;
    errorRate: number;
    retryCount: number;
  };
  environment: {
    nodeVersion: string;
    platform: string;
    arch: string;
    cpus: number;
  };
  evaluationMetrics: EvaluationMetricsReport;
}
