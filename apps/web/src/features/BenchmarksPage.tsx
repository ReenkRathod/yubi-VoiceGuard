import { useEffect, useState } from "react";
import { voiceGuardApi, type BenchmarkItem } from "../lib/api";
import { PageGuide } from "../components/PageGuide";
import { Badge } from "../components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../components/ui/card";

export function BenchmarksPage() {
  const [items, setItems] = useState<BenchmarkItem[]>([]);

  useEffect(() => {
    voiceGuardApi
      .listBenchmarks()
      .then((res) => setItems(res.items))
      .catch(() => {});
  }, []);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Performance &amp; Scale Benchmarks</h1>
        <p className="text-sm text-slate-500">
          Tracks throughput and separates external AI wait time from VoiceGuard evaluation speed.
        </p>
      </div>

      <PageGuide
        what="Displays saved latency and throughput reports from your completed evaluation runs."
        why="To scale toward 100,000 scenarios, you must know whether slowdowns come from the target AI agent API or from VoiceGuard's own processing."
        how="Run a demo on Dashboard or click 'Save Benchmark' on any finished run in Evaluation Runs to record a snapshot here."
        expectedOutcome="VoiceGuard processing p95 stays in single-digit milliseconds locally with 0% unhandled errors."
        evaluatedHow="VoiceGuard calculates exact p50/p95/p99 latency percentiles separately for Target Agent calls vs. VoiceGuard internal evaluation overhead."
      />

      <Card>
        <CardHeader>
          <CardTitle>Saved Benchmark Snapshots ({items.length})</CardTitle>
          <CardDescription>
            Compare throughput (scenarios/sec) and p50 / p95 / p99 latencies across runs
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {items.length === 0 ? (
            <p className="text-sm text-slate-500">
              No saved benchmarks yet. Run a demo on Dashboard or click &ldquo;Save Benchmark&rdquo; on any test run.
            </p>
          ) : (
            items.map((b) => (
              <div key={b.id} className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-4 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <div className="font-mono text-xs font-semibold text-blue-600">{b.id}</div>
                    <div className="text-xs text-slate-500">
                      Run {b.runId} · {b.metrics.workload.provider} · {b.metrics.workload.storageMode}/
                      {b.metrics.workload.queueMode}
                    </div>
                  </div>
                  <Badge variant="pass">
                    {b.metrics.throughput.scenariosPerSecond} scenarios/sec
                  </Badge>
                </div>

                <div className="mt-3 grid gap-3 sm:grid-cols-3">
                  <div className="rounded-lg border border-slate-200 bg-white p-2.5 text-xs">
                    <div className="text-slate-500">Jobs Completed</div>
                    <div className="mt-1 font-semibold text-slate-800">
                      {b.metrics.workload.completedJobs}/{b.metrics.workload.totalScenarios} jobs (concurrency{" "}
                      {b.metrics.workload.concurrency})
                    </div>
                  </div>
                  <div className="rounded-lg border border-slate-200 bg-white p-2.5 text-xs">
                    <div className="text-slate-500">Target AI Latency (p50 / p95 / p99)</div>
                    <div className="mt-1 font-semibold text-slate-800">
                      {b.metrics.evaluationMetrics.latencies.target.p50Ms} /{" "}
                      {b.metrics.evaluationMetrics.latencies.target.p95Ms} /{" "}
                      {b.metrics.evaluationMetrics.latencies.target.p99Ms} ms
                    </div>
                  </div>
                  <div className="rounded-lg border border-slate-200 bg-white p-2.5 text-xs">
                    <div className="text-slate-500">VoiceGuard Processing (p50 / p95 / p99)</div>
                    <div className="mt-1 font-semibold text-slate-800">
                      {b.metrics.evaluationMetrics.latencies.processing.p50Ms} /{" "}
                      {b.metrics.evaluationMetrics.latencies.processing.p95Ms} /{" "}
                      {b.metrics.evaluationMetrics.latencies.processing.p99Ms} ms
                    </div>
                  </div>
                </div>
              </div>
            ))
          )}
        </CardContent>
      </Card>
    </div>
  );
}
