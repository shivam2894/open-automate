import React, { useMemo } from 'react';
import { AlertTriangle, CheckCircle2, Database, ShieldCheck } from 'lucide-react';
import { TEST_INFRASTRUCTURE_CATALOG } from '../../../../data/architecture-guide/testing';
import { TestingSourceReferences } from './TestingSharedPrimitives';

interface TestEnvironmentExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (infraId: string) => void;
}

export const TestEnvironmentExplorer: React.FC<TestEnvironmentExplorerProps> = ({
  selectedItemId,
  onSelectItem,
}) => {
  const activeInfra = useMemo(() => {
    if (selectedItemId) {
      const found = TEST_INFRASTRUCTURE_CATALOG.find((i) => i.id === selectedItemId);
      if (found) return found;
    }
    return TEST_INFRASTRUCTURE_CATALOG[0];
  }, [selectedItemId]);

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-cyan/30 bg-cyan/5 p-3.5 text-xs text-muted-foreground">
        <strong className="text-foreground">Scope Distinction:</strong> Not every backend test
        needs every external service. Unit suites (92 backend, 21 browser-independent execution-core,
        16 worker) and <code className="font-mono text-foreground">@WebMvcTest</code> slices (16)
        run without external databases or brokers, whereas{' '}
        <code className="font-mono text-foreground">@SpringBootTest</code> suites (112) and{' '}
        <code className="font-mono text-foreground">MultiNode*</code> cluster tests (7) require live
        PostgreSQL (<code className="font-mono text-foreground">_test</code>), dual Redis, and
        RabbitMQ.
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="space-y-2 lg:col-span-5"
          role="list"
          aria-label="Test Infrastructure Components"
        >
          {TEST_INFRASTRUCTURE_CATALOG.map((item) => {
            const selected = activeInfra?.id === item.id;
            return (
              <button
                key={item.id}
                type="button"
                role="listitem"
                aria-current={selected ? 'true' : undefined}
                onClick={() => onSelectItem?.(item.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                  selected
                    ? 'border-emerald/55 bg-emerald/10'
                    : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="flex items-center gap-1.5 text-xs font-semibold text-foreground">
                    <Database className="h-3.5 w-3.5 shrink-0 text-cyan" aria-hidden="true" />
                    <span>{item.name}</span>
                  </span>
                </div>
                <div className="mt-1.5 flex flex-wrap gap-1.5 font-mono text-[10px] text-muted-foreground">
                  <span className="rounded bg-muted/50 px-1.5 py-0.5 uppercase">
                    {item.category}
                  </span>
                  {item.surfaces.map((s) => (
                    <span key={s} className="rounded bg-cyan/10 px-1.5 py-0.5 text-cyan">
                      {s}
                    </span>
                  ))}
                </div>
              </button>
            );
          })}
        </div>

        {activeInfra && (
          <aside
            aria-label="Infrastructure Component Detail"
            className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
          >
            <div>
              <span className="rounded border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-[10px] uppercase text-cyan">
                {activeInfra.category}
              </span>
              <h3 className="mt-1.5 text-base font-bold text-foreground">{activeInfra.name}</h3>
              <p className="mt-1 text-xs leading-relaxed text-muted-foreground">
                {activeInfra.summary}
              </p>
            </div>

            <div className="space-y-2 rounded-lg border border-border/70 bg-background/60 p-3">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                <CheckCircle2 className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
                <span>Configuration &amp; Initialization</span>
              </div>
              <ul className="space-y-1 text-xs text-foreground">
                {activeInfra.configurationDetails.map((d, idx) => (
                  <li key={idx}>• {d}</li>
                ))}
              </ul>
            </div>

            <div className="space-y-2 rounded-lg border border-emerald/25 bg-emerald/5 p-3">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-emerald">
                <ShieldCheck className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Safety Guards &amp; Cleanup</span>
              </div>
              <ul className="space-y-1 text-xs text-foreground">
                {activeInfra.safetyGuards.map((g, idx) => (
                  <li key={idx}>• {g}</li>
                ))}
              </ul>
            </div>

            <div className="space-y-2 rounded-lg border border-amber-500/25 bg-amber-500/5 p-3">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-amber-700 dark:text-amber-300">
                <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Known Limitations &amp; Failure Symptoms</span>
              </div>
              <ul className="space-y-1 text-xs text-muted-foreground">
                {activeInfra.knownLimitations.map((lim, idx) => (
                  <li key={idx}>• {lim}</li>
                ))}
              </ul>
            </div>

            <TestingSourceReferences refs={activeInfra.sourceRefs} />
          </aside>
        )}
      </div>
    </div>
  );
};
