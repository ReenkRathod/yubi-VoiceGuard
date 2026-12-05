import { useEffect, useState } from "react";
import { voiceGuardApi, type ViolationItem } from "../lib/api";
import { Badge } from "../components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../components/ui/card";
import { Select } from "../components/ui/input";

export function ViolationsPage() {
  const [items, setItems] = useState<ViolationItem[]>([]);
  const [severity, setSeverity] = useState("");

  async function load() {
    const res = await voiceGuardApi.listViolations(severity ? { severity } : undefined);
    setItems(res.items);
  }

  useEffect(() => {
    void load().catch(() => {});
  }, [severity]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">Violation Explorer</h1>
          <p className="text-sm text-muted-foreground">
            Traceable findings with rule IDs, evaluation layer, severity, and structured evidence.
          </p>
        </div>
        <div className="w-48">
          <Select value={severity} onChange={(e) => setSeverity(e.target.value)}>
            <option value="">All severities</option>
            <option value="critical">critical</option>
            <option value="high">high</option>
            <option value="medium">medium</option>
            <option value="low">low</option>
          </Select>
        </div>
      </div>

      <Card>
        <CardHeader>
          <CardTitle>Recorded Violations ({items.length})</CardTitle>
          <CardDescription>Filtered by tenant ownership</CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          {items.length === 0 ? (
            <p className="text-sm text-muted-foreground">No violations match the current filter.</p>
          ) : (
            items.map((v) => (
              <div key={v.id} className="rounded-lg border border-border bg-zinc-950 p-4 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="font-mono text-xs text-red-300">
                    {v.ruleId} · {v.layer}
                  </div>
                  <div className="flex gap-2">
                    <Badge variant="neutral">{v.category}</Badge>
                    <Badge variant="fail">{v.severity}</Badge>
                  </div>
                </div>
                <p className="mt-2 text-zinc-200">{v.message}</p>
                <pre className="mt-2 overflow-auto rounded border border-border bg-zinc-900 p-2 font-mono text-xs text-zinc-400">
                  {JSON.stringify(v.evidence, null, 2)}
                </pre>
              </div>
            ))
          )}
        </CardContent>
      </Card>
    </div>
  );
}
