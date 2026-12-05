import { useEffect, useState, type ReactNode } from "react";
import { Link, useNavigate } from "@tanstack/react-router";
import {
  Activity,
  Bell,
  Bot,
  CheckCircle2,
  Database,
  Gauge,
  LayoutDashboard,
  Search,
  ShieldAlert
} from "lucide-react";
import { getTenantId, setTenantId, voiceGuardApi } from "../lib/api";
import { Input } from "./ui/input";

const NAV_ITEMS = [
  { to: "/", label: "Dashboard", icon: LayoutDashboard },
  { to: "/verify", label: "AI Verifier", icon: CheckCircle2 },
  { to: "/agents", label: "Agents & Policies", icon: Bot },
  { to: "/datasets", label: "Datasets", icon: Database },
  { to: "/runs", label: "Evaluation Runs", icon: Activity },
  { to: "/violations", label: "Results & Violations", icon: ShieldAlert },
  { to: "/benchmarks", label: "Benchmarks", icon: Gauge }
] as const;

export function Layout({ children }: { children: ReactNode }) {
  const [tenant, setTenant] = useState(getTenantId);
  const [apiHealthy, setApiHealthy] = useState<boolean | null>(null);
  const [lastUpdated, setLastUpdated] = useState(() =>
    new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
  );
  const [searchQuery, setSearchQuery] = useState("");
  const navigate = useNavigate();

  useEffect(() => {
    voiceGuardApi
      .health()
      .then((res) => {
        setApiHealthy(res.status === "ok");
        setLastUpdated(new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }));
      })
      .catch(() => setApiHealthy(false));
  }, []);

  const initials =
    tenant
      .split(/[-_\s]+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((s) => s[0]?.toUpperCase() ?? "")
      .join("") || "VG";

  function handleSearchSubmit(e: React.FormEvent) {
    e.preventDefault();
    const q = searchQuery.trim().toLowerCase();
    if (!q) return;
    if (q.includes("viol") || q.includes("fail") || q.includes("rule")) {
      void navigate({ to: "/violations" });
    } else if (q.includes("data") || q.includes("scen")) {
      void navigate({ to: "/datasets" });
    } else if (q.includes("bench") || q.includes("lat")) {
      void navigate({ to: "/benchmarks" });
    } else if (q.includes("verif") || q.includes("ai")) {
      void navigate({ to: "/verify" });
    } else if (q.includes("agent") || q.includes("polic")) {
      void navigate({ to: "/agents" });
    } else {
      void navigate({ to: "/runs" });
    }
  }

  return (
    <div className="flex min-h-screen bg-[#f5f7fb] text-slate-900">
      <aside className="flex w-64 shrink-0 flex-col border-r border-slate-200 bg-white p-4">
        <Link to="/" className="mb-6 flex items-center gap-2.5 px-2 pt-1">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-blue-600 text-white shadow-sm">
            <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2">
              <path d="M12 2L4 5.5v6c0 5 3.5 9.4 8 10.5 4.5-1.1 8-5.5 8-10.5v-6L12 2z" />
              <path d="M9 12v2M12 9v6M15 11v3" strokeLinecap="round" />
            </svg>
          </div>
          <div>
            <div className="text-lg font-bold tracking-tight text-slate-900">VoiceGuard</div>
          </div>
        </Link>

        <nav className="flex-1 space-y-1">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            return (
              <Link
                key={item.to}
                to={item.to}
                activeProps={{
                  className: "bg-blue-50 text-blue-600 font-semibold"
                }}
                inactiveProps={{
                  className: "text-slate-600 hover:bg-slate-100 hover:text-slate-900 font-medium"
                }}
                className="flex items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm transition-colors"
              >
                <Icon className="h-4 w-4 shrink-0" />
                {item.label}
              </Link>
            );
          })}
        </nav>

        <div className="mt-6 space-y-3 pt-4">
          <div className="rounded-xl border border-slate-200/80 bg-slate-50 p-3 text-xs">
            <div className="flex items-center gap-2 font-medium">
              <span
                className={
                  apiHealthy === false
                    ? "h-2 w-2 rounded-full bg-red-500"
                    : "h-2 w-2 rounded-full bg-emerald-500"
                }
              />
              <span className={apiHealthy === false ? "text-red-600" : "text-emerald-700"}>
                {apiHealthy === null
                  ? "Checking System..."
                  : apiHealthy
                    ? "System Healthy"
                    : "API Offline"}
              </span>
            </div>
            <div className="mt-1.5 text-[11px] text-slate-500">
              Last updated {lastUpdated}
            </div>
          </div>

          <div className="border-t border-slate-200/80 pt-3">
            <label className="mb-1.5 block text-[11px] font-medium uppercase tracking-wider text-slate-400">
              Workspace Tenant
            </label>
            <div className="flex items-center gap-2">
              <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-blue-100 text-xs font-semibold text-blue-700">
                {initials}
              </div>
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
          </div>
        </div>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-16 shrink-0 items-center justify-between border-b border-slate-200 bg-white px-6 lg:px-8">
          <form onSubmit={handleSearchSubmit} className="relative w-full max-w-md">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search scenarios, runs or results..."
              className="h-9 w-full rounded-xl border border-slate-200 bg-slate-50 pl-9 pr-4 text-sm text-slate-800 placeholder:text-slate-400 focus:border-blue-400 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100"
            />
          </form>

          <div className="ml-4 flex items-center gap-3">
            <Link
              to="/violations"
              title="View violations & alerts"
              className="flex h-9 w-9 items-center justify-center rounded-full border border-slate-200 bg-white text-slate-600 transition-colors hover:bg-slate-50 hover:text-slate-900"
            >
              <Bell className="h-4 w-4" />
            </Link>
            <div
              title={`Active tenant: ${tenant}`}
              className="flex h-9 w-9 items-center justify-center rounded-full bg-slate-100 text-xs font-semibold text-slate-700 ring-1 ring-slate-200"
            >
              {initials}
            </div>
          </div>
        </header>

        <main className="flex-1 overflow-auto p-6 lg:p-8">{children}</main>
      </div>
    </div>
  );
}
