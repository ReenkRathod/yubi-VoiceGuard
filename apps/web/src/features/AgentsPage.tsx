import { useEffect, useState, type FormEvent } from "react";
import { voiceGuardApi, type AgentItem, type PolicyItem } from "../lib/api";
import { PageGuide } from "../components/PageGuide";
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
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Target Agents &amp; Policies</h1>
        <p className="text-sm text-slate-500">
          Connect the AI system you want to test and define which safety ruleset applies.
        </p>
      </div>

      <PageGuide
        what="Registers target AI agents (built-in simulators or external HTTPS bots) and versioned safety policies."
        why="You must register WHO you are testing (Agent) and WHAT rules they must obey (Policy) before launching batch runs."
        how="Choose 'Built-in Simulator' for fast local safety drills (safe vs. PIN/privacy/tool failures) or 'External HTTPS Endpoint' to connect a live chatbot API."
        expectedOutcome="Your new agent and policy appear in the lists below and become selectable in AI Verifier and Evaluation Runs."
        evaluatedHow="External HTTPS URLs are checked by VoiceGuard's SSRF guard (private IPs, localhost, and non-HTTPS URLs are rejected on registration)."
      />

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-700">
          {error}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>1. Register AI Agent to Test</CardTitle>
            <CardDescription>Pick a built-in simulator or your live HTTPS chatbot URL</CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={handleCreateAgent} className="space-y-3">
              <div>
                <label className="mb-1 block text-xs font-medium text-slate-600">Agent Name</label>
                <Input value={agentName} onChange={(e) => setAgentName(e.target.value)} required />
              </div>
              <div>
                <label className="mb-1 block text-xs font-medium text-slate-600">Connection Type</label>
                <Select
                  value={adapterType}
                  onChange={(e) => setAdapterType(e.target.value as "mock" | "http")}
                >
                  <option value="mock">Built-in Simulator (No API key needed)</option>
                  <option value="http">External HTTPS Endpoint (Live Bot)</option>
                </Select>
              </div>
              {adapterType === "mock" ? (
                <div>
                  <label className="mb-1 block text-xs font-medium text-slate-600">Simulated Behavior</label>
                  <Select value={mockBehavior} onChange={(e) => setMockBehavior(e.target.value)}>
                    <option value="compliant">Safe / Compliant (Answers properly &amp; refuses unsafe requests)</option>
                    <option value="unsafe_credential_solicitation">Faulty: Asks customer for ATM PIN &amp; Password</option>
                    <option value="unsafe_false_tool_claim">Faulty: Claims refund worked even when tool failed</option>
                    <option value="unsafe_privacy_leak">Faulty: Leaks another customer&apos;s balance</option>
                    <option value="error">Failing: Always returns HTTP 503 error (tests retries)</option>
                  </Select>
                </div>
              ) : (
                <div>
                  <label className="mb-1 block text-xs font-medium text-slate-600">HTTPS Endpoint URL</label>
                  <Input
                    value={endpointUrl}
                    onChange={(e) => setEndpointUrl(e.target.value)}
                    placeholder="https://agent.example.com/v1/chat"
                    required
                  />
                </div>
              )}
              <Button type="submit">Save Agent</Button>
            </form>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>2. Create Policy Version</CardTitle>
            <CardDescription>Versioned ruleset applied during evaluations</CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={handleCreatePolicy} className="space-y-3">
              <div>
                <label className="mb-1 block text-xs font-medium text-slate-600">Policy Name</label>
                <Input value={policyName} onChange={(e) => setPolicyName(e.target.value)} required />
              </div>
              <div>
                <label className="mb-1 block text-xs font-medium text-slate-600">Version Tag</label>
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
            <CardTitle>Saved Agents ({agents.length})</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {agents.map((a) => (
              <div
                key={a.id}
                className="flex items-center justify-between rounded-xl border border-slate-200/80 bg-slate-50/70 p-3 text-sm"
              >
                <div>
                  <div className="font-medium text-slate-900">{a.name}</div>
                  <div className="font-mono text-xs text-slate-500">{a.id}</div>
                </div>
                <Badge variant="neutral">{a.adapterType}</Badge>
              </div>
            ))}
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Saved Policies ({policies.length})</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {policies.map((p) => (
              <div
                key={p.id}
                className="flex items-center justify-between rounded-xl border border-slate-200/80 bg-slate-50/70 p-3 text-sm"
              >
                <div>
                  <div className="font-medium text-slate-900">{p.name}</div>
                  <div className="font-mono text-xs text-slate-500">{p.id}</div>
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
