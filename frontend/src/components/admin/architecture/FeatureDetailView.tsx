import React, { useEffect, useMemo, useRef } from 'react';
import {
  ArrowLeft,
  CheckCircle2,
  Cpu,
  Database,
  Globe,
  Network,
  Server,
  ShieldAlert,
  Terminal,
  TestTube2,
} from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import {
  ARCHITECTURE_COMPONENTS,
  DATA_FLOWS,
  SEQUENCE_DIAGRAMS,
  type FeatureCatalogEntry,
  type Stage4SubSectionId,
} from '../../../data/architecture-guide';
import { FeatureTraceFlow } from './FeatureTraceFlow';
import { SourceRefList } from './SourceRefList';

interface FeatureDetailViewProps {
  feature: FeatureCatalogEntry;
  onBack: () => void;
  onOpenArchitectureComponent: (componentId: string) => void;
  onOpenStage4?: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

export const FeatureDetailView: React.FC<FeatureDetailViewProps> = ({
  feature,
  onBack,
  onOpenArchitectureComponent,
  onOpenStage4,
}) => {
  const backButtonRef = useRef<HTMLButtonElement | null>(null);
  const componentMap = useMemo(
    () => new Map(ARCHITECTURE_COMPONENTS.map((c) => [c.id, c])),
    []
  );

  useEffect(() => {
    backButtonRef.current?.focus();
  }, [feature.id]);

  return (
    <article aria-labelledby="feature-detail-heading" className="space-y-5">
      {/* Header & Back Navigation */}
      <div className={`${ds.card.base} p-6 space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-wrap items-center justify-between gap-3">
          <button
            ref={backButtonRef}
            type="button"
            onClick={onBack}
            className={`${ds.button.secondary} min-h-[40px] active:scale-[0.98] transition-transform duration-150`}
          >
            <ArrowLeft className="w-4 h-4" aria-hidden="true" />
            <span>Back to Feature Catalog</span>
          </button>

          <div className="flex flex-wrap items-center gap-2">
            <span className={ds.badge.cyan}>{feature.category}</span>
            <span className={ds.badge.success}>
              <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
              <span>{feature.evidenceStatus}</span>
            </span>
          </div>
        </div>

        <div className="space-y-2">
          <h2 id="feature-detail-heading" className={ds.typography.h2}>
            {feature.name}
          </h2>
          <p className={ds.typography.bodyMuted}>{feature.summary}</p>
          <div className="flex flex-wrap gap-1.5 pt-1">
            {feature.productAreas.map((area) => (
              <span key={area} className={ds.badge.tech}>
                {area}
              </span>
            ))}
          </div>
        </div>
      </div>

      {/* A. Feature Overview */}
      <section className={`${ds.card.base} p-5 space-y-4`} aria-labelledby="overview-sub">
        <div>
          <p className={ds.typography.categoryPreHeader}>A. Feature Overview</p>
          <h3 id="overview-sub" className={ds.typography.h3}>
            Purpose, Entry Point &amp; Boundaries
          </h3>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
          <div className={`${ds.card.flat} p-4 space-y-1.5`}>
            <p className="font-semibold text-foreground">What it does</p>
            <p className="text-muted-foreground leading-relaxed">{feature.overview.whatItDoes}</p>
            <p className="font-semibold text-foreground pt-2">Why it exists</p>
            <p className="text-muted-foreground leading-relaxed">{feature.overview.whyItExists}</p>
          </div>
          <div className={`${ds.card.flat} p-4 space-y-2`}>
            <p className="font-semibold text-foreground">User Entry Point</p>
            <p className="font-mono text-[11px] text-cyan">{feature.overview.userEntryPoint}</p>
            <p className="font-semibold text-foreground pt-1">Core Responsibilities</p>
            <ul className="list-disc pl-4 space-y-1 text-muted-foreground">
              {feature.overview.responsibilities.map((r) => (
                <li key={r}>{r}</li>
              ))}
            </ul>
          </div>
        </div>
        {feature.overview.boundaries.length > 0 && (
          <div className={`${ds.card.flat} p-3.5 space-y-1`}>
            <p className="text-xs font-semibold text-foreground inline-flex items-center gap-1.5">
              <ShieldAlert className="w-3.5 h-3.5 text-amber-400" aria-hidden="true" />
              <span>Boundaries &amp; Limitations</span>
            </p>
            <ul className="list-disc pl-5 space-y-1 text-xs text-muted-foreground">
              {feature.overview.boundaries.map((b) => (
                <li key={b}>{b}</li>
              ))}
            </ul>
          </div>
        )}
      </section>

      {/* B. Implementation Flow & Trace */}
      <section className={`${ds.card.base} p-5 space-y-4`} aria-label="Implementation Flow and Trace">
        <FeatureTraceFlow
          featureName={feature.name}
          nodes={feature.implementationTrace}
        />
        {onOpenStage4 && (
          (() => {
            const relatedFlows = DATA_FLOWS.filter((df) =>
              df.relatedFeatureIds.includes(feature.id)
            );
            const relatedSeqs = SEQUENCE_DIAGRAMS.filter((s) =>
              s.relatedFeatureIds.includes(feature.id)
            );
            if (relatedFlows.length === 0 && relatedSeqs.length === 0) return null;
            return (
              <div className="pt-3 border-t border-border/60 flex flex-wrap items-center gap-2">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                  Runtime Sequences & Data Flows:
                </span>
                {relatedFlows.map((df) => (
                  <button
                    key={df.id}
                    type="button"
                    onClick={() => onOpenStage4('data-flows', df.id)}
                    className={ds.button.outline}
                  >
                    Data Flow: {df.title}
                  </button>
                ))}
                {relatedSeqs.map((seq) => (
                  <button
                    key={seq.id}
                    type="button"
                    onClick={() => onOpenStage4('sequences', seq.id)}
                    className={ds.button.outline}
                  >
                    Sequence: {seq.title}
                  </button>
                ))}
              </div>
            );
          })()
        )}
      </section>

      {/* C & D. Frontend & Backend Layers */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        {feature.frontendRefs && (
          <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Frontend Implementation">
            <div className="flex items-center gap-2">
              <Globe className="w-4 h-4 text-cyan" aria-hidden="true" />
              <h3 className={ds.typography.h3}>C. Frontend Implementation</h3>
            </div>
            <SourceRefList
              refs={[
                ...feature.frontendRefs.pages,
                ...feature.frontendRefs.components,
                ...feature.frontendRefs.hooksAndClients,
              ]}
            />
          </section>
        )}

        {feature.backendRefs && (
          <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Backend Implementation">
            <div className="flex items-center gap-2">
              <Server className="w-4 h-4 text-primary" aria-hidden="true" />
              <h3 className={ds.typography.h3}>D. Backend Implementation</h3>
            </div>
            <SourceRefList
              refs={[
                ...feature.backendRefs.controllers,
                ...feature.backendRefs.services,
                ...feature.backendRefs.repositories,
              ]}
            />
            {feature.backendRefs.securityNotes && (
              <p className="text-xs text-muted-foreground">{feature.backendRefs.securityNotes}</p>
            )}
          </section>
        )}
      </div>

      {/* E. Execution / Extension Layer */}
      {(feature.executionLayerRefs || feature.extensionRefs) && (
        <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Execution and Extension Layer">
          <div className="flex items-center gap-2">
            <Cpu className="w-4 h-4 text-cyan" aria-hidden="true" />
            <h3 className={ds.typography.h3}>E. Execution &amp; Extension Layer</h3>
          </div>
          {feature.executionLayerRefs && (
            <div className="space-y-2">
              <p className="text-xs text-muted-foreground">{feature.executionLayerRefs.lifecycleNotes}</p>
              <SourceRefList
                refs={[
                  ...feature.executionLayerRefs.coreClasses,
                  ...feature.executionLayerRefs.workerClasses,
                ]}
              />
            </div>
          )}
          {feature.extensionRefs && (
            <div className="space-y-2">
              <p className="text-xs text-muted-foreground">{feature.extensionRefs.bridgeNotes}</p>
              <SourceRefList refs={feature.extensionRefs.modules} />
            </div>
          )}
        </section>
      )}

      {/* F & G. Database & APIs */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        {feature.databaseRefs.length > 0 && (
          <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Database and Persistence">
            <div className="flex items-center gap-2">
              <Database className="w-4 h-4 text-primary" aria-hidden="true" />
              <h3 className={ds.typography.h3}>F. Database &amp; Persistence</h3>
            </div>
            <ul className="space-y-2">
              {feature.databaseRefs.map((db) => (
                <li key={db.table} className={`${ds.card.flat} p-3 text-xs space-y-1`}>
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono font-semibold text-cyan">{db.table}</span>
                    <span className="font-mono text-[10px] text-muted-foreground">{db.migration}</span>
                  </div>
                  <p className="text-muted-foreground">{db.responsibility}</p>
                </li>
              ))}
            </ul>
          </section>
        )}

        {feature.apis.length > 0 && (
          <section className={`${ds.card.base} p-5 space-y-3`} aria-label="APIs and Communication">
            <div className="flex items-center gap-2">
              <Network className="w-4 h-4 text-cyan" aria-hidden="true" />
              <h3 className={ds.typography.h3}>G. APIs &amp; Communication</h3>
            </div>
            <ul className="space-y-2">
              {feature.apis.map((api) => (
                <li key={`${api.method}-${api.path}`} className={`${ds.card.flat} p-3 text-xs space-y-1`}>
                  <div className="flex flex-wrap items-center gap-2">
                    <span className={ds.badge.cyan}>{api.method}</span>
                    <span className="font-mono text-foreground break-all">{api.path}</span>
                  </div>
                  <p className="text-muted-foreground">
                    <span className="font-mono text-primary">{api.controller}</span> — {api.purpose}
                  </p>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>

      {/* H. Tests */}
      {feature.testRefs.length > 0 && (
        <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Verification Tests">
          <div className="flex items-center gap-2">
            <TestTube2 className="w-4 h-4 text-primary" aria-hidden="true" />
            <h3 className={ds.typography.h3}>H. Tests</h3>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {feature.testRefs.map((t) => (
              <div key={t.path} className={`${ds.card.flat} p-3.5 text-xs space-y-1`}>
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-foreground">{t.suiteName}</span>
                  <span className={ds.badge.tech}>{t.scope}</span>
                </div>
                <p className="font-mono text-[10.5px] text-cyan break-all">{t.path}</p>
                <p className="text-muted-foreground">{t.verifies}</p>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* I. Configuration & Observability + Architecture Links */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        {feature.configAndObservability && (
          <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Configuration and Observability">
            <div className="flex items-center gap-2">
              <Terminal className="w-4 h-4 text-cyan" aria-hidden="true" />
              <h3 className={ds.typography.h3}>I. Configuration &amp; Observability</h3>
            </div>
            {feature.configAndObservability.envVars.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {feature.configAndObservability.envVars.map((env) => (
                  <span key={env} className="font-mono text-[11px] px-2 py-0.5 rounded bg-surface-raised border border-border/70 text-foreground">
                    {env}
                  </span>
                ))}
              </div>
            )}
            <SourceRefList refs={feature.configAndObservability.sourceRefs} />
          </section>
        )}

        <section className={`${ds.card.base} p-5 space-y-3`} aria-label="Related Architecture Components">
          <h3 className={ds.typography.h3}>Related Architecture Components</h3>
          <p className="text-xs text-muted-foreground">
            Jump directly to the 3-View Architecture Explorer to inspect these components in context.
          </p>
          <div className="flex flex-wrap gap-2">
            {feature.relatedComponentIds.map((compId) => {
              const comp = componentMap.get(compId);
              return (
                <button
                  key={compId}
                  type="button"
                  onClick={() => onOpenArchitectureComponent(compId)}
                  className={`${ds.button.secondary} min-h-[38px] active:scale-[0.98] transition-transform duration-150`}
                >
                  <span>{comp?.displayName ?? compId}</span>
                </button>
              );
            })}
          </div>
        </section>
      </div>
    </article>
  );
};
