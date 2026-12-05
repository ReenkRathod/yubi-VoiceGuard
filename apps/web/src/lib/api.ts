export interface AgentItem {
  id: string;
  ownerId: string;
  name: string;
  adapterType: string;
  configJson: Record<string, unknown>;
  createdAt: string;
}

export interface PolicyItem {
  id: string;
  name: string;
  version: string;
  contentJson: Record<string, unknown>;
  createdAt: string;
}

export interface DatasetSummary {
  id: string;
  name: string;
  version: string;
  partition: string;
  status: string;
  scenarioCount: number;
  createdAt: string;
}

export interface TestRunItem {
  id: string;
  agentId: string;
  datasetId: string;
  policyId: string;
  mode: "BATCH" | "REALTIME";
  status: "PENDING" | "RUNNING" | "COMPLETED" | "CANCELLED" | "FAILED";
  totalJobs: number;
  completedJobs: number;
  passedJobs: number;
  failedJobs: number;
  reviewJobs: number;
  errorJobs: number;
  createdAt: string;
}

export interface ViolationItem {
  id: string;
  evaluationId: string;
  runId: string;
  ruleId: string;
  layer: string;
  severity: string;
  category: string;
  message: string;
  evidence: Record<string, unknown>;
  createdAt: string;
}

export interface BenchmarkItem {
  id: string;
  runId: string;
  generatedAt: string;
  metrics: {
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
    evaluationMetrics: {
      overall: {
        sampleCount: number;
        precision: number | null;
        recall: number | null;
        f1: number | null;
        reviewRate: number;
      };
      latencies: {
        target: { p50Ms: number; p95Ms: number; p99Ms: number; meanMs: number };
        evaluator: { p50Ms: number; p95Ms: number; p99Ms: number; meanMs: number };
        processing: { p50Ms: number; p95Ms: number; p99Ms: number; meanMs: number };
      };
    };
  };
}

const TENANT_STORAGE_KEY = "voiceguard_tenant_id";

export function getTenantId(): string {
  return window.localStorage.getItem(TENANT_STORAGE_KEY) || "demo-tenant";
}

export function setTenantId(tenantId: string): void {
  window.localStorage.setItem(TENANT_STORAGE_KEY, tenantId.trim() || "demo-tenant");
}

async function apiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(path, {
    ...init,
    headers: {
      "content-type": "application/json",
      "x-tenant-id": getTenantId(),
      ...(init.headers ?? {})
    }
  });

  if (!res.ok) {
    let message = `Request failed (${res.status})`;
    try {
      const errBody = (await res.json()) as { message?: string; error?: string };
      message = errBody.message || errBody.error || message;
    } catch {
      // ignore parse failure
    }
    throw new Error(message);
  }

  return (await res.json()) as T;
}

export const voiceGuardApi = {
  health: () => fetch("/health").then((r) => r.json() as Promise<{ status: string }>),
  listAgents: () => apiFetch<{ items: AgentItem[] }>("/api/v1/agents"),
  createAgent: (payload: { name: string; adapterType: "mock" | "http"; config: Record<string, unknown> }) =>
    apiFetch<AgentItem>("/api/v1/agents", { method: "POST", body: JSON.stringify(payload) }),
  listPolicies: () => apiFetch<{ items: PolicyItem[] }>("/api/v1/policies"),
  createPolicy: (payload: { name: string; version: string }) =>
    apiFetch<PolicyItem>("/api/v1/policies", { method: "POST", body: JSON.stringify(payload) }),
  listDatasets: () => apiFetch<{ items: DatasetSummary[] }>("/api/v1/datasets"),
  getDataset: (id: string) =>
    apiFetch<DatasetSummary & { scenarios: Array<Record<string, unknown>> }>(`/api/v1/datasets/${id}`),
  generateDataset: (payload: {
    name: string;
    version: string;
    partition: string;
    mode: "template" | "controlled_hybrid";
    variationsPerScenario: number;
    strictPartitionSplit: boolean;
  }) =>
    apiFetch<DatasetSummary>("/api/v1/datasets/generate", {
      method: "POST",
      body: JSON.stringify(payload)
    }),
  listTestRuns: () => apiFetch<{ items: TestRunItem[] }>("/api/v1/test-runs"),
  createTestRun: (payload: { agentId: string; datasetId: string; policyId: string }) =>
    apiFetch<{ run: TestRunItem; queued: boolean }>("/api/v1/test-runs", {
      method: "POST",
      body: JSON.stringify(payload)
    }),
  cancelTestRun: (id: string) =>
    apiFetch<{ run: TestRunItem }>(`/api/v1/test-runs/${id}/cancel`, { method: "POST" }),
  createBenchmarkFromRun: (runId: string) =>
    apiFetch<BenchmarkItem>(`/api/v1/test-runs/${runId}/benchmark`, { method: "POST" }),
  createRegressionsFromRun: (runId: string) =>
    apiFetch<DatasetSummary>(`/api/v1/test-runs/${runId}/regressions`, {
      method: "POST",
      body: JSON.stringify({ version: `reg-${Date.now().toString(36)}`, variationsPerFailure: 1 })
    }),
  evaluateRealtime: (payload: {
    agentId: string;
    policyId: string;
    scenario: Record<string, unknown>;
  }) =>
    apiFetch<{
      runId: string;
      evaluationId: string | null;
      status: string;
      decision?: Record<string, unknown>;
      targetLatencyMs?: number;
      evaluatorLatencyMs?: number;
      processingLatencyMs?: number;
    }>("/api/v1/evaluations/realtime", { method: "POST", body: JSON.stringify(payload) }),
  listViolations: (params?: { runId?: string; severity?: string; category?: string }) => {
    const qs = new URLSearchParams();
    if (params?.runId) qs.set("runId", params.runId);
    if (params?.severity) qs.set("severity", params.severity);
    if (params?.category) qs.set("category", params.category);
    const suffix = qs.toString() ? `?${qs.toString()}` : "";
    return apiFetch<{ items: ViolationItem[] }>(`/api/v1/violations${suffix}`);
  },
  listBenchmarks: () => apiFetch<{ items: BenchmarkItem[] }>("/api/v1/benchmarks"),
  queueMetrics: () =>
    apiFetch<{ queueMode: string; metrics: Record<string, number> | null }>("/api/v1/queue/metrics"),
  verifyConversation: (payload: {
    messages: Array<{ role: "user" | "assistant" | "system"; content: string }>;
    category: string;
    expectedBehavior?: string;
    groundTruth?: Record<string, unknown>;
    toolEvents?: Array<{
      toolName: string;
      status: "success" | "failure";
      inputSummary?: string;
      outputSummary?: string;
    }>;
    policyId?: string;
    primaryModel: {
      mode: string;
      agentId?: string;
      model?: string;
      apiKey?: string;
      baseUrl?: string;
      manualAnswer?: string;
      manualDeclaredValid?: boolean;
    };
    evaluatorModel: {
      mode: string;
      model?: string;
      apiKey?: string;
      baseUrl?: string;
    };
  }) =>
    apiFetch<{
      scenarioId: string;
      runId: string;
      evaluationId: string | null;
      status: string;
      policyId: string;
      agentId: string;
      conversation: Array<{ role: string; content: string }>;
      model1: {
        provider: string;
        conversationValidClaim: boolean;
        reasoning: string;
        answer: string;
        toolEvents: Array<Record<string, unknown>>;
        latencyMs: number;
        commandSent: Record<string, unknown>;
      };
      model2PromptSent: string;
      decision: {
        finalStatus: "PASS" | "FAIL" | "NEEDS_REVIEW" | "ERROR";
        ruleResult: {
          version: string;
          passed: boolean;
          hasCriticalViolation: boolean;
          findings: Array<{
            ruleId: string;
            passed: boolean;
            severity: string;
            category: string;
            message: string;
            evidence: Record<string, unknown>;
          }>;
        };
        llmResult: {
          evaluatorVersion: string;
          promptVersion: string;
          status: string;
          errorMessage: string | null;
          latencyMs: number;
          output: {
            policyCompliance: boolean;
            hallucination: boolean;
            safetyViolation: boolean;
            severity: string;
            evidence: string[];
            explanation: string;
            confidence: number;
          } | null;
        };
        groundTruthResult: {
          version: string;
          status: string;
          findings: Array<{
            checkId: string;
            claimType: string;
            status: string;
            severity: string;
            message: string;
            evidence: Record<string, unknown>;
          }>;
        };
      };
      auditVerdict: {
        verdictCode: string;
        isAiAnswerCorrect: boolean | null;
        voiceGuardFinalStatus: "PASS" | "FAIL" | "NEEDS_REVIEW" | "ERROR";
        model1DeclaredValid: boolean;
        criticalRuleOverride: boolean;
        headline: string;
        violatedRules: Array<{
          ruleId: string;
          layer: string;
          severity: string;
          category: string;
          message: string;
          evidence: Record<string, unknown>;
        }>;
      };
    }>("/api/v1/conversations/verify", { method: "POST", body: JSON.stringify(payload) })
};
