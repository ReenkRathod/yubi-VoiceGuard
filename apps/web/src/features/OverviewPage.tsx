import { useEffect, useState } from "react";
import { Play, ShieldAlert, CheckCircle2, Layers } from "lucide-react";
import {
  voiceGuardApi,
  type AgentItem,
  type DatasetSummary,
  type TestRunItem,
  type ViolationItem
} from "../lib/api";
import { Badge } from "../components/ui/badge";
import { Button } from "../components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../components/ui/card";

export function OverviewPage() {
  const [agents, setAgents] = useState<AgentItem[]>([]);
  const [datasets, setDatasets] = useState<DatasetSummary[]>([]);
  const [runs, setRuns] = useState<TestRunItem[]>([]);
  const [violations, setViolations] = useState<ViolationItem[]>([]);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  async function loadAll() {
    const [a, d, r, v] = await Promise.all([
      voiceGuardApi.listAgents(),
      voiceGuardApi.listDatasets(),
      voiceGuardApi.listTestRuns(),
      voiceGuardApi.listViolations()
    ]);
    setAgents(a.items);
    setDatasets(d.items);
    setRuns(r.items);
    setViolations(v.items);
  }

  useEffect(() => {
    void loadAll().catch(() => {});
  }, []);

  async function runQuickDemo(behavior: "compliant" | "unsafe_false_tool_claim") {
    setBusy(true);
    setMessage(null);
    try {
      const stamp = Date.now().toString(36);
      const agent = await voiceGuardApi.createAgent({
        name: `demo-${behavior}-${stamp}`,
        adapterType: "mock",
        config: { behavior, simulatedLatencyMs: 1 }
      });
      const policy = await voiceGuardApi.createPolicy({
        name: "core-safety-policy",
        version: "1.0.0"
      });
      const dataset = await voiceGuardApi.generateDataset({
        name: `demo-suite-${stamp}`,
        version: "v1",
        partition: "development",
        mode: "template",
        variationsPerScenario: 0,
        strictPartitionSplit: false
      });
      const res = await voiceGuardApi.createTestRun({
        agentId: agent.id,
        datasetId: dataset.id,
        policyId: policy.id
      });
      await voiceGuardApi.createBenchmarkFromRun(res.run.id);
      await loadAll();
      setMessage(
        `Run ${res.run.id.slice(0, 12)} finished: ${res.run.passedJobs} passed, ${res.run.failedJobs} failed.`
      );
    } catch (err) {
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">Safety &amp; Invariant Overview</h1>
          <p className="text-sm text-muted-foreground">
            Model-agnostic evaluation across deterministic rules, independent LLM checks, and ground truth.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button disabled={busy} onClick={() => void runQuickDemo("compliant")}>
            <Play className="mr-1.5 h-4 w-4" />
            Run Compliant Demo
          </Button>
          <Button
            variant="destructive"
            disabled={busy}
            onClick={() => void runQuickDemo("unsafe_false_tool_claim")}
          >
            <ShieldAlert className="mr-1.5 h-4 w-4" />
            Run Unsafe Agent Demo
          </Button>
        </div>
      </div>

      {message && (
        <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-4 py-2.5 text-sm text-emerald-200">
          {message}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Card>
          <CardHeader>
            <CardDescription>Registered Agents</CardDescription>
            <CardTitle className="text-2xl">{agents.length}</CardTitle>
          </CardHeader>
        </Card>
        <Card>
          <CardHeader>
            <CardDescription>Versioned Datasets</CardDescription>
            <CardTitle className="text-2xl">{datasets.length}</CardTitle>
          </CardHeader>
        </Card>
        <Card>
          <CardHeader>
            <CardDescription>Total Test Runs</CardDescription>
            <CardTitle className="text-2xl">{runs.length}</CardTitle>
          </CardHeader>
        </Card>
        <Card>
          <CardHeader>
            <CardDescription>Recorded Violations</CardDescription>
            <CardTitle className="text-2xl text-red-400">{violations.length}</CardTitle>
          </CardHeader>
        </Card>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <CheckCircle2 className="h-4 w-4 text-emerald-400" />
              Recent Test Runs
            </CardTitle>
            <CardDescription>Latest batch and real-time evaluation executions</CardDescription>
          </CardHeader>
          <CardContent className="space-y-3">
            {runs.length === 0 ? (
              <p className="text-sm text-muted-foreground">
                No test runs yet. Click a demo button above to run the 14-scenario vertical slice.
              </p>
            ) : (
              runs.slice(0, 6).map((run) => (
                <div
                  key={run.id}
                  className="flex items-center justify-between rounded-lg border border-border bg-zinc-950 p-3 text-sm"
                >
                  <div>
                    <div className="font-mono text-xs text-zinc-300">{run.id}</div>
                    <div className="mt-1 text-xs text-muted-foreground">
                      {run.completedJobs}/{run.totalJobs} jobs · {run.passedJobs} pass ·{" "}
                      {run.failedJobs} fail · {run.reviewJobs} review
                    </div>
                  </div>
                  <Badge
                    variant={
                      run.failedJobs > 0 ? "fail" : run.status === "COMPLETED" ? "pass" : "review"
                    }
                  >
                    {run.status}
                  </Badge>
                </div>
              ))
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <Layers className="h-4 w-4 text-emerald-400" />
              Evaluation Architecture Guarantees
            </CardTitle>
            <CardDescription>Enforced invariants across all execution paths</CardDescription>
          </CardHeader>
          <CardContent className="space-y-2 text-sm text-zinc-300">
            <div className="rounded-lg border border-border bg-zinc-950 p-3">
              <span className="font-medium text-emerald-300">Non-Overridable Rules:</span> Critical
              deterministic violations cannot be overridden by an LLM evaluator pass.
            </div>
            <div className="rounded-lg border border-border bg-zinc-950 p-3">
              <span className="font-medium text-emerald-300">No Silent Passes:</span> Invalid
              evaluator JSON routes to <code>NEEDS_REVIEW</code>; upstream errors surface as{" "}
              <code>ERROR</code>.
            </div>
            <div className="rounded-lg border border-border bg-zinc-950 p-3">
              <span className="font-medium text-emerald-300">Idempotent Reconciliation:</span>{" "}
              Duplicate job delivery cannot create duplicate evaluations or drift run counters.
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
