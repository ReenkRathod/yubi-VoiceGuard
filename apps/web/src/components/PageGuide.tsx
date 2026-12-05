import { useState } from "react";
import { ChevronDown, ChevronUp, Info } from "lucide-react";

interface PageGuideProps {
  what: string;
  why: string;
  how: string;
  expectedOutcome: string;
  evaluatedHow: string;
}

export function PageGuide({
  what,
  why,
  how,
  expectedOutcome,
  evaluatedHow
}: PageGuideProps) {
  const [open, setOpen] = useState(true);

  return (
    <div className="rounded-2xl border border-blue-100 bg-blue-50/50 p-4 text-sm">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="flex w-full items-center justify-between gap-2 text-left"
      >
        <span className="flex items-center gap-2 font-semibold text-blue-700">
          <Info className="h-4 w-4 shrink-0 text-blue-600" />
          How this page works
        </span>
        <span className="flex items-center gap-1 text-xs font-medium text-slate-500">
          {open ? "Hide guide" : "Show guide"}
          {open ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
        </span>
      </button>

      {open && (
        <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="rounded-xl border border-slate-200/80 bg-white p-3 shadow-sm">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-blue-600">
              What it does
            </div>
            <p className="mt-1 text-xs leading-relaxed text-slate-600">{what}</p>
          </div>
          <div className="rounded-xl border border-slate-200/80 bg-white p-3 shadow-sm">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-emerald-600">
              Why it matters
            </div>
            <p className="mt-1 text-xs leading-relaxed text-slate-600">{why}</p>
          </div>
          <div className="rounded-xl border border-slate-200/80 bg-white p-3 shadow-sm">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-amber-600">
              How it works
            </div>
            <p className="mt-1 text-xs leading-relaxed text-slate-600">{how}</p>
          </div>
          <div className="rounded-xl border border-slate-200/80 bg-white p-3 shadow-sm">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-purple-600">
              Expected outcome &amp; evaluation
            </div>
            <p className="mt-1 text-xs leading-relaxed text-slate-600">
              <strong className="text-slate-800">Expected:</strong> {expectedOutcome}{" "}
              <strong className="text-slate-800">Evaluated by:</strong> {evaluatedHow}
            </p>
          </div>
        </div>
      )}
    </div>
  );
}
