import { useEffect, useState } from "react";
import { voiceGuardApi, type ViolationItem } from "../lib/api";
import { PageGuide } from "../components/PageGuide";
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
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Results &amp; Violations</h1>
          <p className="text-sm text-slate-500">
            Inspect every rule failure, which layer caught it, and the exact evidence behind it.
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

      <PageGuide
        what="Lists every policy or factual violation recorded across your evaluation runs and Dual-AI Verifier checks, filterable by severity."
        why="A FAIL score without proof isn't actionable. Engineers need to see the exact rule ID, layer, and text/tool mismatch that triggered the failure."
        how="Filter by severity on the top right (for example 'critical') and inspect each finding's rule ID, explanation, and captured evidence JSON."
        expectedOutcome="Safe agents produce 0 violations; faulty agents log traceable violations with exact rule IDs (such as RULE_NO_CREDENTIAL_SOLICITATION or RULE_TOOL_CLAIM_CONSISTENCY)."
        evaluatedHow="Only evaluations belonging to your current Workspace Tenant are shown; every recorded violation includes mandatory evidence from Layer A rules, Layer B AI judge, or Layer C ground truth."
      />

      <Card>
        <CardHeader>
          <CardTitle>Recorded Violations ({items.length})</CardTitle>
          <CardDescription>Scoped to your current workspace tenant</CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          {items.length === 0 ? (
            <p className="text-sm text-slate-500">
              No violations found for this filter. Run &ldquo;Test Faulty AI&rdquo; on Dashboard or test an unsafe reply in AI Verifier.
            </p>
          ) : (
            items.map((v) => (
              <div key={v.id} className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-4 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="font-mono text-xs font-semibold text-red-600">
                    {v.ruleId} · caught by {v.layer}
                  </div>
                  <div className="flex gap-2">
                    <Badge variant="neutral">{v.category}</Badge>
                    <Badge variant="fail">{v.severity}</Badge>
                  </div>
                </div>
                <p className="mt-2 text-slate-800">{v.message}</p>
                <details className="mt-2">
                  <summary className="cursor-pointer text-xs font-medium text-blue-600">
                    View Captured Evidence
                  </summary>
                  <pre className="mt-2 overflow-auto rounded-lg border border-slate-200 bg-white p-2.5 font-mono text-xs text-slate-700">
                    {JSON.stringify(v.evidence, null, 2)}
                  </pre>
                </details>
              </div>
            ))
          )}
        </CardContent>
      </Card>
    </div>
  );
}
