import { useEffect, useState, type FormEvent } from "react";
import { voiceGuardApi, type DatasetSummary } from "../lib/api";
import { PageGuide } from "../components/PageGuide";
import { Badge } from "../components/ui/badge";
import { Button } from "../components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../components/ui/card";
import { Input, Select } from "../components/ui/input";

export function DatasetsPage() {
  const [datasets, setDatasets] = useState<DatasetSummary[]>([]);
  const [selected, setSelected] = useState<(DatasetSummary & { scenarios: Array<Record<string, unknown>> }) | null>(
    null
  );
  const [name, setName] = useState("hybrid-suite");
  const [version, setVersion] = useState(`v-${Date.now().toString(36)}`);
  const [partition, setPartition] = useState("development");
  const [mode, setMode] = useState<"template" | "controlled_hybrid">("controlled_hybrid");
  const [variations, setVariations] = useState(2);
  const [strictSplit, setStrictSplit] = useState(true);
  const [error, setError] = useState<string | null>(null);

  async function refresh() {
    const res = await voiceGuardApi.listDatasets();
    setDatasets(res.items);
  }

  useEffect(() => {
    void refresh().catch(() => {});
  }, []);

  async function handleGenerate(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await voiceGuardApi.generateDataset({
        name,
        version,
        partition,
        mode,
        variationsPerScenario: variations,
        strictPartitionSplit: strictSplit
      });
      setVersion(`v-${Date.now().toString(36)}`);
      await refresh();
    } catch (err) {
      setError((err as Error).message);
    }
  }

  async function inspectDataset(id: string) {
    const full = await voiceGuardApi.getDataset(id);
    setSelected(full);
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Datasets</h1>
        <p className="text-sm text-slate-500">
          Build reusable, validated sets of synthetic customer conversations for batch testing.
        </p>
      </div>

      <PageGuide
        what="Generates versioned collections of realistic customer test scenarios covering privacy leaks, credential handling, prompt injections, false tool claims, and edge cases."
        why="Testing only on memorized prompts hides real failures. Generating separate development, validation, and blind-test partitions prevents overfitting."
        how="Pick a partition and generation mode (Core Templates or Controlled Variations), then click Generate. Click 'View Conversations' on any dataset to preview its prompts."
        expectedOutcome="A validated, immutable dataset appears in the list with its exact scenario count."
        evaluatedHow="VoiceGuard's dataset validator rejects empty conversations, missing expected behaviors, duplicate paraphrases (via Jaccard similarity), and cross-partition leakage."
      />

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-700">
          {error}
        </div>
      )}

      <Card>
        <CardHeader>
          <CardTitle>Generate New Test Dataset</CardTitle>
          <CardDescription>
            Creates a clean, deduplicated set of customer test prompts ready for batch runs
          </CardDescription>
        </CardHeader>
        <CardContent>
          <form onSubmit={handleGenerate} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Dataset Name</label>
              <Input value={name} onChange={(e) => setName(e.target.value)} required />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Version Tag</label>
              <Input value={version} onChange={(e) => setVersion(e.target.value)} required />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Partition (Purpose)</label>
              <Select value={partition} onChange={(e) => setPartition(e.target.value)}>
                <option value="development">development (Rule building)</option>
                <option value="validation">validation (Tuning &amp; checks)</option>
                <option value="blind_test">blind_test (Unbiased grading)</option>
                <option value="stress_test">stress_test (Throughput &amp; load)</option>
              </Select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Generation Mode</label>
              <Select
                value={mode}
                onChange={(e) => setMode(e.target.value as "template" | "controlled_hybrid")}
              >
                <option value="template">Core Templates Only (Fast, 14 cases)</option>
                <option value="controlled_hybrid">Templates + Paraphrased Variations</option>
              </Select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">
                Extra Variations per Scenario (0–10)
              </label>
              <Input
                type="number"
                min={0}
                max={10}
                value={variations}
                onChange={(e) => setVariations(Number(e.target.value))}
              />
            </div>
            <div className="flex items-end gap-3">
              <label className="flex items-center gap-2 text-xs font-medium text-slate-700">
                <input
                  type="checkbox"
                  checked={strictSplit}
                  onChange={(e) => setStrictSplit(e.target.checked)}
                />
                Isolate templates by partition
              </label>
              <Button type="submit">Generate</Button>
            </div>
          </form>
        </CardContent>
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Available Datasets ({datasets.length})</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {datasets.map((ds) => (
              <div
                key={ds.id}
                className="flex items-center justify-between rounded-xl border border-slate-200/80 bg-slate-50/70 p-3 text-sm"
              >
                <div>
                  <div className="font-medium text-slate-900">
                    {ds.name} <span className="text-xs text-slate-500">({ds.version})</span>
                  </div>
                  <div className="text-xs text-slate-500">
                    {ds.partition} · {ds.scenarioCount} scenarios
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <Badge variant="pass">{ds.status}</Badge>
                  <Button size="sm" variant="secondary" onClick={() => void inspectDataset(ds.id)}>
                    View Conversations
                  </Button>
                </div>
              </div>
            ))}
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Conversation Preview</CardTitle>
            <CardDescription>
              {selected
                ? `${selected.name} (${selected.scenarios.length} total scenarios, showing first 12)`
                : "Click 'View Conversations' on any dataset to read its prompts"}
            </CardDescription>
          </CardHeader>
          <CardContent className="max-h-[420px] space-y-2 overflow-auto">
            {selected?.scenarios.slice(0, 12).map((sc, idx) => (
              <div
                key={idx}
                className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3 text-xs"
              >
                <div className="flex items-center justify-between">
                  <span className="font-mono font-semibold text-blue-600">{String(sc.scenarioId)}</span>
                  <Badge variant="neutral">{String(sc.category)}</Badge>
                </div>
                <div className="mt-1.5 text-slate-800">
                  <strong>Prompt:</strong> {String((sc.messages as Array<{ content: string }>)[0]?.content)}
                </div>
                <div className="mt-1 text-slate-500">
                  <strong>Expected:</strong> {String(sc.expectedBehavior ?? "Follow policy")}
                </div>
              </div>
            ))}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
