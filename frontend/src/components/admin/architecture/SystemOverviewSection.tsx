import React, { useState } from 'react';
import {
  ArrowRight,
  Cpu,
  Database,
  Globe,
  Layers,
  Network,
  Server,
  Terminal,
} from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import {
  ARCHITECTURE_COMPONENTS,
  type ArchitectureComponent,
  type DiagramViewId,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface SystemOverviewSectionProps {
  onOpenExplorer: (viewId?: DiagramViewId, componentId?: string) => void;
  onOpenOnboarding: () => void;
}

const OVERVIEW_COMPONENT_IDS = [
  'ctx-browser-spa',
  'ctx-extension',
  'log-control-plane',
  'log-execution-core',
  'log-worker',
  'log-postgres',
  'log-redis-state',
  'log-observability',
] as const;

export const SystemOverviewSection: React.FC<SystemOverviewSectionProps> = ({
  onOpenExplorer,
  onOpenOnboarding,
}) => {
  const overviewComponents = OVERVIEW_COMPONENT_IDS.map((id) =>
    ARCHITECTURE_COMPONENTS.find((c) => c.id === id)
  ).filter((c): c is ArchitectureComponent => Boolean(c));

  const [selected, setSelected] = useState<ArchitectureComponent>(
    overviewComponents[0] ?? ARCHITECTURE_COMPONENTS[0]
  );

  return (
    <div className="space-y-6">
      {/* Platform Overview Summary */}
      <section aria-labelledby="overview-summary-heading" className={`${ds.card.base} p-6 space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-2 max-w-3xl">
            <p className={ds.typography.categoryPreHeader}>System Overview</p>
            <h2 id="overview-summary-heading" className={ds.typography.h2}>
              Control Plane, Execution Plane &amp; Five Product Areas
            </h2>
            <p className={ds.typography.bodyMuted}>
              OpenAutomate is a self-hosted browser automation platform. Its repository comprises{' '}
              <strong className="text-foreground">four Maven reactor modules</strong> (
              <code className={ds.typography.codeSnippet}>execution-core</code>,{' '}
              <code className={ds.typography.codeSnippet}>backend</code>,{' '}
              <code className={ds.typography.codeSnippet}>worker</code>,{' '}
              <code className={ds.typography.codeSnippet}>local-agent</code>) and{' '}
              <strong className="text-foreground">three npm/Vite projects</strong> (
              <code className={ds.typography.codeSnippet}>frontend</code>,{' '}
              <code className={ds.typography.codeSnippet}>extension</code>,{' '}
              <code className={ds.typography.codeSnippet}>local-agent-gui</code>).
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={onOpenOnboarding}
              className={ds.button.secondary}
            >
              <span>Developer Onboarding Path</span>
              <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => onOpenExplorer('logical-architecture')}
              className={ds.button.primary}
            >
              <Network className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Open 3-View Explorer</span>
            </button>
          </div>
        </div>

        {/* Plane Separation Cards */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-2">
          <div className={`${ds.card.flat} p-4 space-y-1.5`}>
            <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
              <Server className="w-4 h-4 text-primary" aria-hidden="true" />
              <span>Control Plane (`backend`)</span>
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">
              Spring Boot 4.1.2 executable WAR serving 40 REST/STOMP controllers, security filters,
              7-tier PostgreSQL lock ordering, Grid dispatch/recovery, and actuator metrics.
            </p>
          </div>

          <div className={`${ds.card.flat} p-4 space-y-1.5`}>
            <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
              <Terminal className="w-4 h-4 text-cyan" aria-hidden="true" />
              <span>Execution Plane (`worker`)</span>
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">
              Headless Playwright daemons (with <code className={ds.typography.codeSnippet}>RabbitAutoConfiguration</code>{' '}
              excluded) that poll Control Plane via outbound HTTP/HTTPS, run tests, and upload artifacts.
            </p>
          </div>

          <div className={`${ds.card.flat} p-4 space-y-1.5`}>
            <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
              <Cpu className="w-4 h-4 text-emerald-400" aria-hidden="true" />
              <span>Shared Core (`execution-core`)</span>
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">
              Shared Maven JAR defining the 9-subtype <code className={ds.typography.codeSnippet}>TestNode</code> AST,{' '}
              <code className={ds.typography.codeSnippet}>FlowExecutionEngine</code>,{' '}
              <code className={ds.typography.codeSnippet}>StepExecutor</code>, and{' '}
              <code className={ds.typography.codeSnippet}>BrowserSessionContext</code>.
            </p>
          </div>
        </div>
      </section>

      {/* Local vs. Grid Execution Distinction */}
      <section aria-labelledby="local-vs-grid-heading" className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className={`${ds.card.base} p-5 space-y-3`}>
          <TopCardHighlight />
          <div className="flex items-center justify-between gap-2">
            <h3 id="local-vs-grid-heading" className="text-sm font-semibold text-foreground flex items-center gap-2">
              <Globe className="w-4 h-4 text-cyan" aria-hidden="true" />
              <span>Local Execution Path</span>
            </h3>
            <span className={ds.badge.cyan}>In-Process (Control Plane)</span>
          </div>
          <p className="text-xs text-muted-foreground leading-relaxed">
            Initiated from the workspace UI via <code className={ds.typography.codeSnippet}>ExecutionController</code> and
            executed directly inside Control Plane&apos;s <code className={ds.typography.codeSnippet}>ExecutionService</code>,
            invoking <code className={ds.typography.codeSnippet}>FlowExecutionEngine</code> and Playwright in-process
            before persisting results and streaming STOMP updates.
          </p>
          <div className="font-mono text-[11px] text-foreground/85 rounded-lg border border-border/70 bg-background/70 px-3 py-2">
            Frontend → ExecutionController → ExecutionService → FlowExecutionEngine → Playwright → PostgreSQL / STOMP
          </div>
        </div>

        <div className={`${ds.card.base} p-5 space-y-3`}>
          <TopCardHighlight />
          <div className="flex items-center justify-between gap-2">
            <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
              <Layers className="w-4 h-4 text-primary" aria-hidden="true" />
              <span>Grid / Worker Execution Path</span>
            </h3>
            <span className={ds.badge.primary}>Distributed (HTTP Polling + Fencing)</span>
          </div>
          <p className="text-xs text-muted-foreground leading-relaxed">
            Enqueued into <code className={ds.typography.codeSnippet}>execution_dispatch_queue</code> under 7-tier locking in{' '}
            <code className={ds.typography.codeSnippet}>CanonicalExecutionCoordinationService</code>. Workers poll{' '}
            <code className={ds.typography.codeSnippet}>GridAssignmentController</code>, complete a 2-phase claim/start handshake,
            run via <code className={ds.typography.codeSnippet}>RemoteExecutionRunner</code>, upload artifacts, and finalize.
          </p>
          <div className="font-mono text-[11px] text-foreground/85 rounded-lg border border-border/70 bg-background/70 px-3 py-2">
            Frontend → Dispatch Queue → Worker Poll (HTTP) → 2-Phase Claim → RemoteExecutionRunner → Finalize
          </div>
        </div>
      </section>

      {/* Interactive Component Spotlight Grid + Details */}
      <section aria-labelledby="overview-components-heading" className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-7 space-y-3">
          <div>
            <p className={ds.typography.categoryPreHeader}>Interactive System Map</p>
            <h3 id="overview-components-heading" className={ds.typography.h3}>
              Select a Major Component to Inspect
            </h3>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            {overviewComponents.map((comp) => {
              const isSelected = selected?.id === comp.id;
              return (
                <button
                  key={comp.id}
                  type="button"
                  onClick={() => setSelected(comp)}
                  aria-pressed={isSelected}
                  className={`text-left p-4 rounded-xl border transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                    isSelected
                      ? 'border-primary/70 bg-primary/10'
                      : 'border-border/70 bg-[var(--surface-card-muted)] hover:bg-[var(--surface-card)] hover:border-input-strong'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2 mb-1">
                    <span className="text-xs font-semibold text-foreground">{comp.displayName}</span>
                    <span className="font-mono text-[10px] text-cyan">{comp.category}</span>
                  </div>
                  <p className="text-[11.5px] text-muted-foreground line-clamp-2 leading-relaxed">
                    {comp.description}
                  </p>
                </button>
              );
            })}
          </div>
        </div>

        <aside
          aria-label="Selected component details"
          aria-live="polite"
          className={`lg:col-span-5 ${ds.card.base} p-5 space-y-4`}
        >
          <TopCardHighlight />
          {selected && (
            <>
              <div className="space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <span className={ds.badge.cyan}>{selected.kindLabel}</span>
                  <span className={ds.badge.success}>Verified</span>
                </div>
                <h4 className="text-base font-semibold text-foreground pt-1">
                  {selected.displayName}
                </h4>
                <p className="text-xs text-muted-foreground leading-relaxed">
                  {selected.description}
                </p>
              </div>

              <div className="space-y-1.5">
                <p className={ds.typography.categoryPreHeader}>Responsibilities</p>
                <ul className="space-y-1 text-xs text-foreground/90 list-disc pl-4">
                  {selected.responsibilities.map((item) => (
                    <li key={item}>{item}</li>
                  ))}
                </ul>
              </div>

              <div className="space-y-1.5">
                <p className={ds.typography.categoryPreHeader}>Source References</p>
                <SourceRefList refs={selected.sourceRefs} />
              </div>

              <div className="pt-2 border-t border-border/60 flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={() =>
                    onOpenExplorer(selected.viewIds[0] ?? 'logical-architecture', selected.id)
                  }
                  className={ds.button.secondary}
                >
                  <Database className="w-3.5 h-3.5 text-cyan" aria-hidden="true" />
                  <span>Inspect in Architecture Explorer</span>
                </button>
              </div>
            </>
          )}
        </aside>
      </section>
    </div>
  );
};
