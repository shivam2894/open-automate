import React, { useMemo } from 'react';
import { AlertTriangle, CheckCircle2, HelpCircle, Scale } from 'lucide-react';
import { SCALABILITY_DIMENSIONS } from '../../../../data/architecture-guide/performance';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  PerformanceCrossStageLinks,
  PerformanceSourceReferences,
  Stage15UnknownCapacityBanner,
} from './PerformanceSharedPrimitives';

interface ScalabilityExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (dimensionId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenTroubleshooting?: (scenarioId: string) => void;
  onOpenApis?: (sub: string, itemId?: string) => void;
  onOpenTesting?: (sub: string, itemId?: string) => void;
}

export const ScalabilityExplorer: React.FC<ScalabilityExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenTroubleshooting,
  onOpenApis,
  onOpenTesting,
}) => {
  const activeDim = useMemo(() => {
    if (selectedItemId) {
      const found = SCALABILITY_DIMENSIONS.find((d) => d.id === selectedItemId);
      if (found) return found;
    }
    return SCALABILITY_DIMENSIONS[0];
  }, [selectedItemId]);

  return (
    <div className="space-y-4">
      <Stage15UnknownCapacityBanner />

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="space-y-2 lg:col-span-5"
          role="list"
          aria-label="Scalability Dimensions"
        >
          {SCALABILITY_DIMENSIONS.map((dim) => {
            const selected = activeDim.id === dim.id;
            return (
              <button
                key={dim.id}
                type="button"
                role="listitem"
                aria-current={selected ? 'true' : undefined}
                onClick={() => onSelectItem?.(dim.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                  selected
                    ? 'border-emerald/55 bg-emerald/10'
                    : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                }`}
              >
                <div className="flex items-center gap-1.5 text-xs font-semibold text-foreground">
                  <Scale className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
                  <span>{dim.componentName}</span>
                </div>
                <p className="mt-1 line-clamp-2 text-[11px] text-muted-foreground">
                  {dim.currentArchitecture}
                </p>
                <div className="mt-1.5 font-mono text-[10px] text-amber-700 dark:text-amber-300">
                  {dim.unknownCapacities.length} unmeasured unknown(s)
                </div>
              </button>
            );
          })}
        </div>

        <aside
          aria-label="Scalability Dimension Detail"
          className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
        >
          <div>
            <span className="rounded border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-[10px] uppercase text-cyan">
              Configured vs. Unknown Capacity
            </span>
            <h3 className="mt-1.5 text-base font-bold text-foreground">
              {activeDim.componentName}
            </h3>
            <p className="mt-1 text-xs leading-relaxed text-muted-foreground">
              {activeDim.currentArchitecture}
            </p>
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="rounded-lg border border-emerald/25 bg-emerald/5 p-3 text-xs">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-emerald">
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Configured &amp; Source-Verified</span>
              </div>
              <ul className="mt-1.5 space-y-1 text-foreground">
                {[...activeDim.configSupportedScaling, ...activeDim.verifiedCapabilities].map(
                  (item) => (
                    <li key={item}>• {item}</li>
                  )
                )}
              </ul>
            </div>

            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase text-cyan">
                Theoretical (Runtime-Unverified)
              </div>
              <ul className="mt-1.5 space-y-1 text-muted-foreground">
                {activeDim.theoreticalCapabilities.map((item) => (
                  <li key={item}>• {item}</li>
                ))}
              </ul>
            </div>
          </div>

          <div className="rounded-lg border border-amber-500/35 bg-amber-500/10 p-3 text-xs">
            <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-amber-700 dark:text-amber-300">
              <HelpCircle className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Explicit Unknown Capacities</span>
            </div>
            <ul className="mt-1.5 space-y-1 text-amber-800 dark:text-amber-200">
              {activeDim.unknownCapacities.map((u) => (
                <li key={u}>• {u}</li>
              ))}
            </ul>
          </div>

          <div className="rounded-lg border border-rose-500/30 bg-rose-500/5 p-3 text-xs">
            <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-rose-700 dark:text-rose-300">
              <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Known Bottlenecks &amp; Required Operational Validation</span>
            </div>
            <ul className="mt-1.5 space-y-1 text-muted-foreground">
              {[...activeDim.knownBottlenecks, ...activeDim.requiredOperationalValidation].map(
                (item) => (
                  <li key={item}>• {item}</li>
                )
              )}
            </ul>
          </div>

          <PerformanceCrossStageLinks
            links={activeDim.crossStageLinks}
            onOpenStage={onOpenStage}
            onOpenTroubleshooting={onOpenTroubleshooting}
            onOpenApis={onOpenApis}
            onOpenTesting={onOpenTesting}
          />
          <PerformanceSourceReferences refs={activeDim.sourceRefs} />
        </aside>
      </div>
    </div>
  );
};
