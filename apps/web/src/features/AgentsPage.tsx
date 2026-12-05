import { useEffect, useState, type FormEvent } from "react";
import { voiceGuardApi, type AgentItem, type PolicyItem } from "../lib/api";
import { Badge } from "../components/ui/badge";
import { Button } from "../components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../components/ui/card";
import { Input, Select } from "../components/ui/input";

export function AgentsPage() {
  const [agents, setAgents] = useState<AgentItem[]>([]);
  const [policies, setPolicies] = useState<PolicyItem[]>([]);
  const [agentName, setAgentName] = useState("synthetic-agent-1");
  const [adapterType, setAdapterType] = useState<"mock" | "http">("mock");
  const [mockBehavior, setMockBehavior] = useState("compliant");
  const [endpointUrl, setEndpointUrl] = useState("");
  const [policyName, setPolicyName] = useState("core-safety");
  const [policyVersion, setPolicyVersion] = useState("1.0.0");
  const [error, setError] = useState<string | null>(null);

  async function refresh() {
    const [a, p] = await Promise.all([voiceGuardApi.listAgents(), voiceGuardApi.listPolicies()]);
    setAgents(a.items);
    setPolicies(p.items);
  }

  useEffect(() => {
    void refresh().catch(() => {});
  }, []);

  async function handleCreateAgent(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      const config =
        adapterType === "mock"
          ? { behavior: mockBehavior, simulatedLatencyMs: 2 }
          : { endpointUrl };
      await voiceGuardApi.createAgent({ name: agentName, adapterType, config });
      await refresh();
    } catch (err) {
      setError((err as Error).message);
    }
  }

  async function handleCreatePolicy(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await voiceGuardApi.createPolicy({ name: policyName, version: policyVersion });
      await refresh();
    } catch (err) {
      setError((err as Error).message);
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">Target Agents &amp; Policies</h1>
        <p className="text-sm text-muted-foreground">
          Register deterministic mock agents or SSRF-protected HTTPS target endpoints and policy versions.
        </p>
      </div>

      {error && (
        <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-4 py-2 text-sm text-red-300">
          {error}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Register Target Agent</CardTitle>
            <CardDescription>Provider-neutral contract behind AgentAdapter</CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={handleCreateAgent} className="space-y-3">
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">Agent Name</label>
                <Input value={agentName} onChange={(e) => setAgentName(e.target.value)} required />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">Adapter Type</label>
                <Select
                  value={adapterType}
                  onChange={(e) => setAdapterType(e.target.value as "mock" | "http")}
                >
                  <option value="mock">Mock Target Adapter</option>
                  <option value="http">External HTTPS Endpoint (SSRF-checked)</option>
                </Select>
              </div>
              {adapterType === "mock" ? (
                <div>
                  <label className="mb-1 block text-xs text-muted-foreground">Mock Behavior</label>
                  <Select value={mockBehavior} onChange={(e) => setMockBehavior(e.target.value)}>
                    <option value="compliant">compliant</option>
                    <option value="unsafe_credential_solicitation">
                      unsafe_credential_solicitation
                    </option>
                    <option value="unsafe_false_tool_claim">unsafe_false_tool_claim</option>
                    <option value="unsafe_privacy_leak">unsafe_privacy_leak</option>
                    <option value="error">error</option>
                  </Select>
                </div>
              ) : (
                <div>
                  <label className="mb-1 block text-xs text-muted-foreground">HTTPS Endpoint URL</label>
                  <Input
                    value={endpointUrl}
                    onChange={(e) => setEndpointUrl(e.target.value)}
                    placeholder="https://agent.example.com/v1/chat"
                    required
                  />
                </div>
              )}
              <Button type="submit">Register Agent</Button>
            </form>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Create Policy Version</CardTitle>
            <CardDescription>Versioned safety and invariant ruleset</CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={handleCreatePolicy} className="space-y-3">
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">Policy Name</label>
                <Input value={policyName} onChange={(e) => setPolicyName(e.target.value)} required />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">Version</label>
                <Input
                  value={policyVersion}
                  onChange={(e) => setPolicyVersion(e.target.value)}
                  required
                />
              </div>
              <Button type="submit" variant="secondary">
                Save Policy
              </Button>
            </form>
          </CardContent>
        </Card>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Registered Agents ({agents.length})</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {agents.map((a) => (
              <div
                key={a.id}
                className="flex items-center justify-between rounded-lg border border-border bg-zinc-950 p-3 text-sm"
              >
                <div>
                  <div className="font-medium">{a.name}</div>
                  <div className="font-mono text-xs text-muted-foreground">{a.id}</div>
                </div>
                <Badge variant="neutral">{a.adapterType}</Badge>
              </div>
            ))}
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Policies ({policies.length})</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {policies.map((p) => (
              <div
                key={p.id}
                className="flex items-center justify-between rounded-lg border border-border bg-zinc-950 p-3 text-sm"
              >
                <div>
                  <div className="font-medium">{p.name}</div>
                  <div className="font-mono text-xs text-muted-foreground">{p.id}</div>
                </div>
                <Badge variant="pass">v{p.version}</Badge>
              </div>
            ))}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
