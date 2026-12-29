import React, { useState } from 'react';
import { FileText, Globe } from 'lucide-react';
import {
  BROWSER_LIFECYCLE_EVENTS,
  LOCAL_VS_GRID_COMPARISON,
  type BrowserLifecycleEvent,
  type LearningLevel,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface BrowserLifecycleExplorerProps {
  learningLevel: LearningLevel;
}

export const BrowserLifecycleExplorer: React.FC<BrowserLifecycleExplorerProps> = ({
  learningLevel,
}) => {
  const [selectedEventId, setSelectedEventId] = useState<string>(
    BROWSER_LIFECYCLE_EVENTS[0].id
  );
  const activeEvent: BrowserLifecycleEvent =
    BROWSER_LIFECYCLE_EVENTS.find((e) => e.id === selectedEventId) ??
    BROWSER_LIFECYCLE_EVENTS[0];

  return (
    <div className="space-y-5">
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-1">
        <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
          <Globe className="w-4 h-4 text-sky-400" aria-hidden="true" />
          Playwright Browser & BrowserSessionContext Lifecycle
        </h3>
        <p className="text-xs text-muted-foreground">
          {learningLevel === 'understand'
            ? 'Callers (Control Plane for Local, Worker for Grid) launch Playwright and own browser closure; BrowserSessionContext manages tabs, frames, dialogs, downloads, and video tracking.'
            : 'Supports CHROMIUM, FIREFOX, and WEBKIT via BrowserEngine.resolveBrowserType() with no engine-specific branching in execution-core. BrowserContext must close before BrowserVideoManager.finalizeVideos().'}
        </p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 space-y-2" role="list" aria-label="Browser lifecycle stages">
          {BROWSER_LIFECYCLE_EVENTS.map((ev) => {
            const active = ev.id === activeEvent.id;
            return (
              <button
                key={ev.id}
                type="button"
                role="listitem"
                onClick={() => setSelectedEventId(ev.id)}
                aria-current={active ? 'step' : undefined}
                className={`w-full text-left rounded-xl border p-3 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  active
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-[var(--surface-card-muted)] hover:border-primary/40'
                }`}
              >
                <div className="flex items-center justify-between text-[11px] font-mono">
                  <span className="text-primary font-semibold">Phase {ev.order}</span>
                  <span className="text-sky-700 dark:text-sky-300">{ev.owner}</span>
                </div>
                <div className="text-xs font-semibold text-foreground mt-1">{ev.title}</div>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-7 space-y-4">
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3"
            role="region"
            aria-label="Browser lifecycle stage details"
          >
            <div>
              <span className="text-[10px] font-mono uppercase text-primary">
                Phase {activeEvent.order} • Owner: {activeEvent.owner}
              </span>
              <h4 className="text-base font-semibold text-foreground mt-0.5">{activeEvent.title}</h4>
            </div>

            <p className="text-xs text-foreground/90 leading-relaxed">{activeEvent.description}</p>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-emerald-400">
                  Cleanup Responsibility
                </div>
                <div className="text-foreground/90 mt-0.5">{activeEvent.cleanupResponsibility}</div>
              </div>
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-amber-400">
                  Failure Path
                </div>
                <div className="text-foreground/90 mt-0.5">{activeEvent.failurePath}</div>
              </div>
            </div>

            <SourceRefList refs={activeEvent.sourceRefs} />
          </div>

          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2"
            role="region"
            aria-label="Textual browser lifecycle equivalent"
          >
            <div className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual Lifecycle & Ownership
            </div>
            <ol className="list-decimal list-inside text-xs text-foreground/90 space-y-1">
              {BROWSER_LIFECYCLE_EVENTS.map((ev) => (
                <li key={ev.id}>
                  <span className="font-mono text-sky-700 dark:text-sky-300">[{ev.owner}]</span> {ev.title} —{' '}
                  {ev.cleanupResponsibility}
                </li>
              ))}
            </ol>
            <p className="text-[11px] text-muted-foreground pt-1">
              Local vs. Grid ownership: {LOCAL_VS_GRID_COMPARISON[0].localCaller} |{' '}
              {LOCAL_VS_GRID_COMPARISON[0].gridCaller}
            </p>
          </div>
        </div>
      </div>
    </div>
  );
};
