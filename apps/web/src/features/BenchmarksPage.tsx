import { useEffect, useState } from "react";
import { voiceGuardApi, type BenchmarkItem } from "../lib/api";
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
        <h1 className="text-2xl font-semibold tracking-tight">Performance &amp; Scale Benchmarks</h1>
        <p className="text-sm text-muted-foreground">
          Separates target-agent latency, evaluator latency, and VoiceGuard orchestration overhead.
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle>Persisted Run Benchmarks ({items.length})</CardTitle>
          <CardDescription>
            Generate snapshots from any completed run in the Test Runs view
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {items.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              No saved benchmarks yet. Run a demo on Overview or click &ldquo;Save Benchmark&rdquo; on any test run.
            </p>
          ) : (
            items.map((b) => (
              <div key={b.id} className="rounded-lg border border-border bg-zinc-950 p-4 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <div className="font-mono text-xs text-emerald-300">{b.id}</div>
                    <div className="text-xs text-muted-foreground">
                      Run {b.runId} · {b.metrics.workload.provider} · {b.metrics.workload.storageMode}/
                      {b.metrics.workload.queueMode}
                    </div>
                  </div>
                  <Badge variant="pass">
                    {b.metrics.throughput.scenariosPerSecond} scenarios/sec
                  </Badge>
                </div>

                <div className="mt-3 grid gap-3 sm:grid-cols-3">
                  <div className="rounded border border-border p-2.5 text-xs">
                    <div className="text-muted-foreground">Workload</div>
                    <div className="mt-1 font-medium">
                      {b.metrics.workload.completedJobs}/{b.metrics.workload.totalScenarios} jobs (c=
                      {b.metrics.workload.concurrency})
                    </div>
                  </div>
                  <div className="rounded border border-border p-2.5 text-xs">
                    <div className="text-muted-foreground">Target p50 / p95 / p99</div>
                    <div className="mt-1 font-medium">
                      {b.metrics.evaluationMetrics.latencies.target.p50Ms} /{" "}
                      {b.metrics.evaluationMetrics.latencies.target.p95Ms} /{" "}
                      {b.metrics.evaluationMetrics.latencies.target.p99Ms} ms
                    </div>
                  </div>
                  <div className="rounded border border-border p-2.5 text-xs">
                    <div className="text-muted-foreground">Processing p50 / p95 / p99</div>
                    <div className="mt-1 font-medium">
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
