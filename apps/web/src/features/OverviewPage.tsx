import { useEffect, useMemo, useState } from "react";
import { Link } from "@tanstack/react-router";
import { BarChart3, Calendar, Check, Clock, Play, ShieldAlert, X } from "lucide-react";
import {
  voiceGuardApi,
  type TestRunItem,
  type ViolationItem
} from "../lib/api";
import { PageGuide } from "../components/PageGuide";
import { Badge } from "../components/ui/badge";
import { Button } from "../components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "../components/ui/card";

function Sparkline({ color, points }: { color: string; points: string }) {
  const gradId = `spark-${color.replace("#", "")}`;
  return (
    <svg viewBox="0 0 100 36" className="h-9 w-24 shrink-0" preserveAspectRatio="none">
      <defs>
        <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={color} stopOpacity="0.28" />
          <stop offset="100%" stopColor={color} stopOpacity="0.0" />
        </linearGradient>
      </defs>
      <polygon points={`0,36 ${points} 100,36`} fill={`url(#${gradId})`} />
      <polyline
        fill="none"
        stroke={color}
        strokeWidth="2.2"
        strokeLinecap="round"
        strokeLinejoin="round"
        points={points}
      />
    </svg>
  );
}

export function OverviewPage() {
  const [runs, setRuns] = useState<TestRunItem[]>([]);
  const [violations, setViolations] = useState<ViolationItem[]>([]);
  const [windowRange, setWindowRange] = useState<"7D" | "30D" | "90D">("7D");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  async function loadAll() {
    const [r, v] = await Promise.all([
      voiceGuardApi.listTestRuns(),
      voiceGuardApi.listViolations()
    ]);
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
        `Demo finished (${res.run.id.slice(0, 12)}): ${res.run.passedJobs} passed, ${res.run.failedJobs} failed out of ${res.run.totalJobs} scenarios.`
      );
    } catch (err) {
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  const metrics = useMemo(() => {
    const totalEval = runs.reduce((sum, r) => sum + (r.completedJobs || r.totalJobs || 0), 0);
    const totalPass = runs.reduce((sum, r) => sum + (r.passedJobs || 0), 0);
    const totalFail = runs.reduce((sum, r) => sum + (r.failedJobs || 0), 0);
    const totalReview = runs.reduce((sum, r) => sum + (r.reviewJobs || 0), 0);
    const denom = Math.max(1, totalEval);

    const passRate = totalEval > 0 ? (totalPass / denom) * 100 : 100;
    const failRate = totalEval > 0 ? (totalFail / denom) * 100 : 0;
    const reviewRate = totalEval > 0 ? (totalReview / denom) * 100 : 0;

    const layerAFails = violations.filter((v) => v.layer === "deterministic_rules").length;
    const layerBFails = violations.filter((v) => v.layer === "llm_evaluator").length;
    const layerCFails = violations.filter((v) => v.layer === "ground_truth_verifier").length;

    const layerAPass = Math.max(0, Math.min(100, 100 - (layerAFails / denom) * 100));
    const layerBPass = Math.max(0, Math.min(100, 100 - (layerBFails / denom) * 100));
    const layerCPass = Math.max(0, Math.min(100, 100 - (layerCFails / denom) * 100));

    return {
      totalEval,
      passRate,
      failRate,
      reviewRate,
      layerAPass,
      layerBPass,
      layerCPass
    };
  }, [runs, violations]);

  const trendSeries = useMemo(() => {
    const slice = [...runs].slice(0, 8).reverse();
    if (slice.length === 0) {
      return [
        { label: "Sample 1", pass: 100, fail: 0, review: 0 },
        { label: "Sample 2", pass: 100, fail: 0, review: 0 }
      ];
    }
    if (slice.length === 1) {
      const r = slice[0]!;
      const tot = Math.max(1, r.completedJobs || r.totalJobs);
      const pt = {
        label: r.id.slice(0, 8),
        pass: (r.passedJobs / tot) * 100,
        fail: (r.failedJobs / tot) * 100,
        review: (r.reviewJobs / tot) * 100
      };
      return [pt, { ...pt, label: "Latest" }];
    }
    return slice.map((r, i) => {
      const tot = Math.max(1, r.completedJobs || r.totalJobs);
      return {
        label: r.createdAt
          ? new Date(r.createdAt).toLocaleDateString([], { month: "short", day: "numeric" })
          : `Run ${i + 1}`,
        pass: (r.passedJobs / tot) * 100,
        fail: (r.failedJobs / tot) * 100,
        review: (r.reviewJobs / tot) * 100
      };
    });
  }, [runs]);

  function buildChartCoords(values: number[]) {
    const width = 560;
    const height = 160;
    const leftPad = 36;
    const rightPad = 12;
    const topPad = 12;
    const bottomPad = 24;
    const innerW = width - leftPad - rightPad;
    const innerH = height - topPad - bottomPad;

    return values.map((val, idx) => {
      const x =
        values.length === 1
          ? leftPad + innerW / 2
          : leftPad + (idx / (values.length - 1)) * innerW;
      const clamped = Math.max(0, Math.min(100, val));
      const y = topPad + innerH - (clamped / 100) * innerH;
      return { x, y };
    });
  }

  const passCoords = buildChartCoords(trendSeries.map((s) => s.pass));
  const failCoords = buildChartCoords(trendSeries.map((s) => s.fail));
  const reviewCoords = buildChartCoords(trendSeries.map((s) => s.review));
  const toPointString = (pts: Array<{ x: number; y: number }>) =>
    pts.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(" ");

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Dashboard</h1>
          <p className="text-sm text-slate-500">
            Monitor and evaluate your AI agents with confidence
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 text-xs font-medium text-slate-600 shadow-sm">
            <Calendar className="h-3.5 w-3.5 text-slate-400" />
            <span>{windowRange === "7D" ? "Last 7 days" : windowRange === "30D" ? "Last 30 days" : "Last 90 days"}</span>
          </div>
          <Button disabled={busy} onClick={() => void runQuickDemo("compliant")}>
            <Play className="mr-1.5 h-3.5 w-3.5" />
            {busy ? "Running..." : "Test Safe AI"}
          </Button>
          <Button
            variant="destructive"
            disabled={busy}
            onClick={() => void runQuickDemo("unsafe_false_tool_claim")}
          >
            <ShieldAlert className="mr-1.5 h-3.5 w-3.5" />
            {busy ? "Running..." : "Test Faulty AI"}
          </Button>
        </div>
      </div>

      <PageGuide
        what="Displays real-time safety KPIs, pass/fail trends, recent evaluation runs, and per-layer breakdown (Rules, AI Evaluator, Ground Truth)."
        why="Gives teams an instant view of whether agents are passing safety checks cleanly or leaking data / failing ground truth."
        how="Click 'Test Safe AI' or 'Test Faulty AI' to run 14 built-in scenarios immediately, or use AI Verifier in the sidebar to write and test custom conversations."
        expectedOutcome="Safe AI runs hold ~100% Pass Rate across all 3 layers; Faulty AI runs surface exact failures in Recent Failures & Reviews."
        evaluatedHow="Metrics aggregate directly from persisted evaluations and violations in your current Tenant Scope across Layer A (Rules), Layer B (AI Judge), and Layer C (Ground Truth)."
      />

      {message && (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-sm text-emerald-800">
          {message}
        </div>
      )}

      {/* Top 4 KPI Stat Cards */}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Card>
          <CardContent className="flex items-end justify-between p-5">
            <div>
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-full bg-blue-50 text-blue-600">
                  <BarChart3 className="h-5 w-5" />
                </div>
                <div>
                  <div className="text-2xl font-bold tracking-tight text-slate-900">
                    {metrics.totalEval.toLocaleString()}
                  </div>
                  <div className="text-xs font-medium text-slate-500">Total Evaluations</div>
                </div>
              </div>
              <div className="mt-3 text-xs font-medium text-emerald-600">
                ↑ {runs.length} total run{runs.length === 1 ? "" : "s"}
              </div>
            </div>
            <Sparkline color="#3b82f6" points="0,30 20,26 40,28 60,18 80,20 100,8" />
          </CardContent>
        </Card>

        <Card>
          <CardContent className="flex items-end justify-between p-5">
            <div>
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-full bg-emerald-50 text-emerald-600">
                  <Check className="h-5 w-5" />
                </div>
                <div>
                  <div className="text-2xl font-bold tracking-tight text-slate-900">
                    {metrics.passRate.toFixed(1)}%
                  </div>
                  <div className="text-xs font-medium text-slate-500">Pass Rate</div>
                </div>
              </div>
              <div className="mt-3 text-xs font-medium text-emerald-600">
                ↑ Verified safe replies
              </div>
            </div>
            <Sparkline color="#10b981" points="0,28 20,24 40,22 60,16 80,12 100,6" />
          </CardContent>
        </Card>

        <Card>
          <CardContent className="flex items-end justify-between p-5">
            <div>
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-full bg-red-50 text-red-500">
                  <X className="h-5 w-5" />
                </div>
                <div>
                  <div className="text-2xl font-bold tracking-tight text-slate-900">
                    {metrics.failRate.toFixed(1)}%
                  </div>
                  <div className="text-xs font-medium text-slate-500">Failure Rate</div>
                </div>
              </div>
              <div className="mt-3 text-xs font-medium text-red-500">
                {violations.length} rule violation{violations.length === 1 ? "" : "s"}
              </div>
            </div>
            <Sparkline color="#ef4444" points="0,32 20,26 40,29 60,19 80,22 100,26" />
          </CardContent>
        </Card>

        <Card>
          <CardContent className="flex items-end justify-between p-5">
            <div>
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-full bg-amber-50 text-amber-500">
                  <Clock className="h-5 w-5" />
                </div>
                <div>
                  <div className="text-2xl font-bold tracking-tight text-slate-900">
                    {metrics.reviewRate.toFixed(1)}%
                  </div>
                  <div className="text-xs font-medium text-slate-500">Needs Review</div>
                </div>
              </div>
              <div className="mt-3 text-xs font-medium text-amber-600">
                Missing GT / Disagreements
              </div>
            </div>
            <Sparkline color="#f59e0b" points="0,30 20,28 40,24 60,27 80,20 100,25" />
          </CardContent>
        </Card>
      </div>

      {/* Middle Row: Evaluation Trend + Recent Evaluation Runs */}
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="lg:col-span-7">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <div>
              <CardTitle>Evaluation Trend</CardTitle>
            </div>
            <div className="inline-flex rounded-lg border border-slate-200 bg-slate-50 p-0.5 text-xs">
              {(["7D", "30D", "90D"] as const).map((tab) => (
                <button
                  key={tab}
                  type="button"
                  onClick={() => setWindowRange(tab)}
                  className={
                    windowRange === tab
                      ? "rounded-md bg-white px-2.5 py-1 font-semibold text-blue-600 shadow-sm"
                      : "px-2.5 py-1 font-medium text-slate-500 hover:text-slate-800"
                  }
                >
                  {tab}
                </button>
              ))}
            </div>
          </CardHeader>
          <CardContent>
            <div className="mb-3 flex items-center justify-end gap-4 text-xs text-slate-600">
              <span className="flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-blue-500" />
                Pass Rate
              </span>
              <span className="flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-red-500" />
                Failure Rate
              </span>
              <span className="flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-amber-400" />
                Needs Review
              </span>
            </div>

            <svg viewBox="0 0 560 170" className="h-52 w-full">
              <defs>
                <linearGradient id="trendPassFill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor="#3b82f6" stopOpacity="0.18" />
                  <stop offset="100%" stopColor="#3b82f6" stopOpacity="0.01" />
                </linearGradient>
              </defs>
              {[100, 75, 50, 25, 0].map((pct) => {
                const y = 12 + (1 - pct / 100) * 124;
                return (
                  <g key={pct}>
                    <line x1="36" y1={y} x2="548" y2={y} stroke="#e2e8f0" strokeDasharray="3 3" />
                    <text x="6" y={y + 4} fontSize="10" fill="#64748b">
                      {pct}%
                    </text>
                  </g>
                );
              })}

              {passCoords.length >= 2 && (
                <polygon
                  points={`36,136 ${toPointString(passCoords)} 548,136`}
                  fill="url(#trendPassFill)"
                />
              )}

              <polyline
                fill="none"
                stroke="#3b82f6"
                strokeWidth="2.5"
                points={toPointString(passCoords)}
              />
              <polyline
                fill="none"
                stroke="#ef4444"
                strokeWidth="2"
                points={toPointString(failCoords)}
              />
              <polyline
                fill="none"
                stroke="#f59e0b"
                strokeWidth="2"
                points={toPointString(reviewCoords)}
              />

              {passCoords.map((p, idx) => (
                <g key={idx}>
                  <circle cx={p.x} cy={p.y} r="3.5" fill="#2563eb" stroke="#fff" strokeWidth="1.5" />
                  <circle
                    cx={failCoords[idx]!.x}
                    cy={failCoords[idx]!.y}
                    r="3"
                    fill="#ef4444"
                    stroke="#fff"
                    strokeWidth="1"
                  />
                  <circle
                    cx={reviewCoords[idx]!.x}
                    cy={reviewCoords[idx]!.y}
                    r="3"
                    fill="#f59e0b"
                    stroke="#fff"
                    strokeWidth="1"
                  />
                  <text
                    x={p.x}
                    y="158"
                    textAnchor="middle"
                    fontSize="10"
                    fill="#64748b"
                  >
                    {trendSeries[idx]?.label}
                  </text>
                </g>
              ))}
            </svg>
          </CardContent>
        </Card>

        <Card className="lg:col-span-5">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
            <CardTitle>Recent Evaluation Runs</CardTitle>
            <Link to="/runs" className="text-xs font-medium text-blue-600 hover:text-blue-700">
              View All →
            </Link>
          </CardHeader>
          <CardContent>
            {runs.length === 0 ? (
              <p className="py-6 text-center text-sm text-slate-500">
                No evaluation runs yet. Click &ldquo;Test Safe AI&rdquo; or &ldquo;Test Faulty AI&rdquo; above.
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-slate-100 text-slate-400">
                      <th className="pb-2 font-medium">Run ID</th>
                      <th className="pb-2 font-medium">Date &amp; Time</th>
                      <th className="pb-2 font-medium">Result</th>
                      <th className="pb-2 text-right font-medium">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {runs.slice(0, 5).map((run) => {
                      const tot = Math.max(1, run.completedJobs || run.totalJobs);
                      const pct = Math.round((run.passedJobs / tot) * 100);
                      return (
                        <tr key={run.id} className="hover:bg-slate-50/70">
                          <td className="py-2.5 font-mono font-semibold text-slate-700">
                            #{run.id.slice(4, 10)}
                          </td>
                          <td className="py-2.5 text-slate-500">
                            {run.createdAt
                              ? new Date(run.createdAt).toLocaleString([], {
                                  month: "short",
                                  day: "numeric",
                                  hour: "2-digit",
                                  minute: "2-digit"
                                })
                              : "Just now"}
                          </td>
                          <td className="py-2.5 font-medium text-slate-700">{pct}% Passed</td>
                          <td className="py-2.5 text-right">
                            <Badge
                              variant={
                                run.failedJobs > 0
                                  ? "fail"
                                  : run.status === "COMPLETED"
                                    ? "pass"
                                    : "review"
                              }
                            >
                              {run.status === "COMPLETED" ? "Completed" : run.status}
                            </Badge>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </CardContent>
        </Card>
      </div>

      {/* Bottom Row: Evaluation Breakdown + Recent Failures & Reviews */}
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="lg:col-span-6">
          <CardHeader>
            <CardTitle>Evaluation Breakdown</CardTitle>
          </CardHeader>
          <CardContent className="space-y-4">
            {[
              { label: "Layer A – Java Rules", value: metrics.layerAPass },
              { label: "Layer B – AI Evaluator", value: metrics.layerBPass },
              { label: "Layer C – Ground Truth", value: metrics.layerCPass }
            ].map((row) => (
              <div key={row.label} className="grid grid-cols-12 items-center gap-3 text-sm">
                <div className="col-span-5 font-medium text-slate-700">{row.label}</div>
                <div className="col-span-5 h-2.5 overflow-hidden rounded-full bg-slate-100">
                  <div
                    className="h-full rounded-full bg-blue-600 transition-all"
                    style={{ width: `${row.value.toFixed(1)}%` }}
                  />
                </div>
                <div className="col-span-2 text-right font-semibold text-slate-800">
                  {row.value.toFixed(1)}%
                </div>
              </div>
            ))}
          </CardContent>
        </Card>

        <Card className="lg:col-span-6">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
            <CardTitle>Recent Failures &amp; Reviews</CardTitle>
            <Link to="/violations" className="text-xs font-medium text-blue-600 hover:text-blue-700">
              View All →
            </Link>
          </CardHeader>
          <CardContent className="space-y-2.5">
            {violations.length === 0 ? (
              <p className="py-4 text-center text-sm text-slate-500">
                No violations detected yet. Run &ldquo;Test Faulty AI&rdquo; or test an unsafe reply in AI Verifier.
              </p>
            ) : (
              violations.slice(0, 4).map((v) => {
                const isReview = v.severity === "low" || v.severity === "medium";
                return (
                  <div
                    key={v.id}
                    className="flex items-center justify-between gap-3 rounded-xl border border-slate-100 bg-slate-50/60 px-3 py-2.5 text-sm"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <span
                        className={
                          isReview
                            ? "h-6 w-1 shrink-0 rounded-full bg-amber-400"
                            : "h-6 w-1 shrink-0 rounded-full bg-red-500"
                        }
                      />
                      <div className="min-w-0">
                        <div className="truncate font-medium text-slate-800">{v.ruleId}</div>
                        <div className="truncate text-xs text-slate-500">
                          {v.category} · {v.layer}
                        </div>
                      </div>
                    </div>
                    <Badge variant={isReview ? "review" : "fail"}>
                      {isReview ? "Review" : "Fail"}
                    </Badge>
                  </div>
                );
              })
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
