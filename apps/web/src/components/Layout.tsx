import { useEffect, useState, type ReactNode } from "react";
import { Link } from "@tanstack/react-router";
import {
  Activity,
  Bot,
  Database,
  Gauge,
  LayoutDashboard,
  ShieldAlert,
  ShieldCheck
} from "lucide-react";
import { getTenantId, setTenantId, voiceGuardApi } from "../lib/api";
import { Badge } from "./ui/badge";
import { Input } from "./ui/input";

const NAV_ITEMS = [
  { to: "/", label: "Overview", icon: LayoutDashboard },
  { to: "/agents", label: "Agents & Policies", icon: Bot },
  { to: "/datasets", label: "Datasets", icon: Database },
  { to: "/runs", label: "Test Runs & Realtime", icon: Activity },
  { to: "/violations", label: "Violations", icon: ShieldAlert },
  { to: "/benchmarks", label: "Benchmarks", icon: Gauge }
] as const;

export function Layout({ children }: { children: ReactNode }) {
  const [tenant, setTenant] = useState(getTenantId);
  const [apiHealthy, setApiHealthy] = useState<boolean | null>(null);

  useEffect(() => {
    voiceGuardApi
      .health()
      .then((res) => setApiHealthy(res.status === "ok"))
      .catch(() => setApiHealthy(false));
  }, []);

  return (
    <div className="flex min-h-screen bg-background text-foreground">
      <aside className="flex w-64 flex-col border-r border-border bg-zinc-950 p-4">
        <div className="mb-6 flex items-center gap-2.5 px-2">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-emerald-500/15 text-emerald-400">
            <ShieldCheck className="h-5 w-5" />
          </div>
          <div>
            <div className="text-sm font-semibold tracking-tight">VoiceGuard</div>
            <div className="text-[11px] text-muted-foreground">Agent Safety &amp; Invariants</div>
          </div>
        </div>

        <nav className="flex-1 space-y-1">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            return (
              <Link
                key={item.to}
                to={item.to}
                activeProps={{
                  className: "bg-emerald-500/15 text-emerald-300 border-emerald-500/30"
                }}
                inactiveProps={{
                  className: "text-muted-foreground hover:bg-muted hover:text-foreground border-transparent"
                }}
                className="flex items-center gap-2.5 rounded-lg border px-3 py-2 text-sm font-medium transition-colors"
              >
                <Icon className="h-4 w-4" />
                {item.label}
              </Link>
            );
          })}
        </nav>

        <div className="mt-6 space-y-3 border-t border-border pt-4">
          <div>
            <label className="mb-1 block text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
              Tenant Scope
            </label>
            <Input
              value={tenant}
              onChange={(e) => {
                setTenant(e.target.value);
                setTenantId(e.target.value);
              }}
              placeholder="demo-tenant"
              className="h-8 text-xs"
            />
          </div>
          <div className="flex items-center justify-between text-xs">
            <span className="text-muted-foreground">API Status</span>
            {apiHealthy === null ? (
              <Badge variant="neutral">Checking</Badge>
            ) : apiHealthy ? (
              <Badge variant="pass">Connected</Badge>
            ) : (
              <Badge variant="fail">Offline</Badge>
            )}
          </div>
        </div>
      </aside>

      <main className="flex-1 overflow-auto p-6 lg:p-8">{children}</main>
    </div>
  );
}
