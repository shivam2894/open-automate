import React, { useMemo } from 'react';
import { Boxes, Info } from 'lucide-react';
import {
  ABSENT_INTEGRATIONS,
  EXTERNAL_INTEGRATIONS,
} from '../../../../data/architecture-guide/apis';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import { ApiCrossStageLinks, ApiSourceRefList, VerificationBadge } from './ApiSharedPrimitives';

interface IntegrationExplorerProps {
  selectedItemId?: string | null;
  onSelectItem: (id: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

export const IntegrationExplorer: React.FC<IntegrationExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const activeIntegration = useMemo(() => {
    if (selectedItemId) {
      return EXTERNAL_INTEGRATIONS.find((i) => i.id === selectedItemId) ?? EXTERNAL_INTEGRATIONS[0];
    }
    return EXTERNAL_INTEGRATIONS[0];
  }, [selectedItemId]);

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 rounded-xl border border-border bg-card divide-y divide-border/60">
          <div className="px-3.5 py-2.5 flex items-center justify-between">
            <span className="font-mono text-[11px] uppercase tracking-wider text-muted-foreground">
              Present Integrations ({EXTERNAL_INTEGRATIONS.length})
            </span>
          </div>
          {EXTERNAL_INTEGRATIONS.map((ext) => (
            <button
              key={ext.id}
              type="button"
              onClick={() => onSelectItem(ext.id)}
              className={`w-full text-left px-3.5 py-2.5 ${
                activeIntegration.id === ext.id ? 'bg-cyan/10 border-l-2 border-l-cyan' : 'hover:bg-muted/30'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-semibold text-foreground">{ext.name}</span>
                <VerificationBadge status={ext.verificationStatus} />
              </div>
              <div className="mt-1 flex items-center justify-between font-mono text-[10px] text-muted-foreground">
                <span>{ext.category}</span>
                <span>{ext.protocol}</span>
              </div>
            </button>
          ))}
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border bg-card p-4 space-y-3 text-xs">
          <div className="flex items-center justify-between gap-2 border-b border-border/70 pb-2.5">
            <div className="flex items-center gap-2">
              <Boxes className="h-4 w-4 text-cyan" aria-hidden="true" />
              <h3 className="text-sm font-semibold text-foreground">
                {activeIntegration.name}
                {activeIntegration.version ? ` (${activeIntegration.version})` : ''}
              </h3>
            </div>
            <VerificationBadge status={activeIntegration.verificationStatus} />
          </div>
          <p className="text-muted-foreground">{activeIntegration.purpose}</p>
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Consuming Component</dt>
              <dd className="mt-0.5 text-foreground">{activeIntegration.consumingComponent}</dd>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Providing Service</dt>
              <dd className="mt-0.5 text-foreground">{activeIntegration.providingService}</dd>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Protocol &amp; Direction</dt>
              <dd className="mt-0.5 font-mono text-cyan">
                {activeIntegration.protocol} · {activeIntegration.direction}
              </dd>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Configuration Refs</dt>
              <dd className="mt-0.5 font-mono text-foreground">{activeIntegration.configRefs.join(', ')}</dd>
            </div>
          </dl>
          <ApiSourceRefList refs={[...activeIntegration.sourceRefs, ...activeIntegration.testRefs]} />
          <ApiCrossStageLinks
            links={activeIntegration.crossStageLinks}
            onOpenStage={onOpenStage}
            onOpenArchitectureComponent={onOpenArchitectureComponent}
            onOpenDecisions={onOpenDecisions}
            onOpenTroubleshooting={onOpenTroubleshooting}
          />
        </div>
      </div>

      {/* Explicitly Absent Integrations */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <div className="flex items-center gap-2">
          <Info className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-foreground">
            Explicitly Absent Integrations ({ABSENT_INTEGRATIONS.length})
          </h3>
        </div>
        <p className="text-xs text-muted-foreground">
          Repository inspection confirmed these integrations are absent from the current codebase. This is an inspection finding, not a statement of architectural impossibility.
        </p>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
          {ABSENT_INTEGRATIONS.map((abs) => (
            <div key={abs.id} className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-1.5 text-xs">
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-foreground">{abs.name}</span>
                <span className="rounded border border-border bg-muted/50 px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground">
                  Not found in current repository
                </span>
              </div>
              <p className="text-[11px] text-muted-foreground">{abs.explanation}</p>
              <div className="font-mono text-[10px] text-muted-foreground/80">
                Inspected: {abs.inspectedScope}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
