import { useEffect, useState, type FormEvent } from "react";
import { voiceGuardApi, type DatasetSummary } from "../lib/api";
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
        <h1 className="text-2xl font-semibold tracking-tight">Versioned Datasets</h1>
        <p className="text-sm text-muted-foreground">
          Generate immutable, validated synthetic scenarios across isolated partitions.
        </p>
      </div>

      {error && (
        <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-4 py-2 text-sm text-red-300">
          {error}
        </div>
      )}

      <Card>
        <CardHeader>
          <CardTitle>Generate &amp; Validate Dataset</CardTitle>
          <CardDescription>
            Supports template-only or controlled hybrid variations with strict template-lineage partition splitting
          </CardDescription>
        </CardHeader>
        <CardContent>
          <form onSubmit={handleGenerate} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">Dataset Name</label>
              <Input value={name} onChange={(e) => setName(e.target.value)} required />
            </div>
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">Version</label>
              <Input value={version} onChange={(e) => setVersion(e.target.value)} required />
            </div>
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">Partition</label>
              <Select value={partition} onChange={(e) => setPartition(e.target.value)}>
                <option value="development">development</option>
                <option value="validation">validation</option>
                <option value="blind_test">blind_test</option>
                <option value="stress_test">stress_test</option>
              </Select>
            </div>
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">Generation Mode</label>
              <Select
                value={mode}
                onChange={(e) => setMode(e.target.value as "template" | "controlled_hybrid")}
              >
                <option value="template">template</option>
                <option value="controlled_hybrid">controlled_hybrid</option>
              </Select>
            </div>
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">
                Variations per Template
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
              <label className="flex items-center gap-2 text-xs text-zinc-300">
                <input
                  type="checkbox"
                  checked={strictSplit}
                  onChange={(e) => setStrictSplit(e.target.checked)}
                />
                Strict partition split
              </label>
              <Button type="submit">Generate</Button>
            </div>
          </form>
        </CardContent>
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Datasets ({datasets.length})</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {datasets.map((ds) => (
              <div
                key={ds.id}
                className="flex items-center justify-between rounded-lg border border-border bg-zinc-950 p-3 text-sm"
              >
                <div>
                  <div className="font-medium">
                    {ds.name} <span className="text-xs text-muted-foreground">({ds.version})</span>
                  </div>
                  <div className="text-xs text-muted-foreground">
                    {ds.partition} · {ds.scenarioCount} scenarios
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <Badge variant="pass">{ds.status}</Badge>
                  <Button size="sm" variant="secondary" onClick={() => void inspectDataset(ds.id)}>
                    Inspect
                  </Button>
                </div>
              </div>
            ))}
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Scenario Preview</CardTitle>
            <CardDescription>
              {selected ? `${selected.name} (${selected.scenarios.length} scenarios)` : "Select a dataset"}
            </CardDescription>
          </CardHeader>
          <CardContent className="max-h-[420px] space-y-2 overflow-auto">
            {selected?.scenarios.slice(0, 12).map((sc, idx) => (
              <div
                key={idx}
                className="rounded-lg border border-border bg-zinc-950 p-3 text-xs"
              >
                <div className="flex items-center justify-between">
                  <span className="font-mono text-emerald-300">{String(sc.scenarioId)}</span>
                  <Badge variant="neutral">{String(sc.category)}</Badge>
                </div>
                <div className="mt-1 text-zinc-300">
                  {JSON.stringify((sc.messages as Array<{ content: string }>)[0]?.content)}
                </div>
              </div>
            ))}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
