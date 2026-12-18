import React, { useMemo } from 'react';
import { Activity, Container, Database, ExternalLink, Shield, Sliders } from 'lucide-react';
import {
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  COMPOSE_MANIFESTS,
  CONFIGURATION_ENTRIES,
  DATABASE_TABLES,
  DEPLOYMENT_SERVICES,
  GRAFANA_DASHBOARDS,
  HEALTH_CHECKS,
  METRIC_DEFINITIONS,
  OBSERVABILITY_COMPONENTS,
  QUERY_DEFINITIONS,
  SECURITY_COMPONENTS,
  TRUST_BOUNDARIES,
  UNIFIED_STORAGE_SYSTEMS,
  type CrossStageLinkGroup,
} from '../../../../data/architecture-guide';

export type OpenStageFn = (
  tab:
    | 'explorer'
    | 'features'
    | 'flows'
    | 'engine'
    | 'storage'
    | 'security'
    | 'config'
    | 'observability'
    | 'deployment',
  sub?: string,
  itemId?: string
) => void;

interface CrossStageLinksBarProps {
  links: CrossStageLinkGroup;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
}

export const CrossStageLinksBar: React.FC<CrossStageLinksBarProps> = ({
  links,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const maps = useMemo(() => {
    const s2 = new Map(ARCHITECTURE_COMPONENTS.map((c) => [c.id, c.displayName]));
    const s6 = new Map<string, { label: string; sub: string }>([
      ...DATABASE_TABLES.map((t) => [t.id, { label: t.name, sub: 'schema' }] as const),
      ...QUERY_DEFINITIONS.map((q) => [q.id, { label: q.name, sub: 'entities-repos' }] as const),
      ...UNIFIED_STORAGE_SYSTEMS.map((s) => [s.id, { label: s.system, sub: 'unified-map' }] as const),
    ]);
    const s7 = new Map<string, { label: string; sub: string }>([
      ...SECURITY_COMPONENTS.map((c) => [c.id, { label: c.name, sub: 'overview' }] as const),
      ...TRUST_BOUNDARIES.map((b) => [b.id, { label: `${b.fromComponentId} → ${b.toComponentId}`, sub: 'overview' }] as const),
      ...AUTH_MECHANISMS.map((a) => [a.id, { label: a.name, sub: 'authentication' }] as const),
      ...AUTHORIZATION_ROLES.map((r) => [r.id, { label: r.name, sub: 'authorization' }] as const),
    ]);
    const s8 = new Map(CONFIGURATION_ENTRIES.map((e) => [e.id, e.key]));
    const s9 = new Map<string, { label: string; sub: string }>([
      ...OBSERVABILITY_COMPONENTS.map((c) => [c.id, { label: c.name, sub: 'overview' }] as const),
      ...HEALTH_CHECKS.map((h) => [h.id, { label: h.name, sub: 'health' }] as const),
      ...METRIC_DEFINITIONS.map((m) => [m.id, { label: m.name, sub: 'metrics' }] as const),
      ...GRAFANA_DASHBOARDS.map((d) => [d.id, { label: d.title, sub: 'dashboards' }] as const),
    ]);
    const s10 = new Map<string, { label: string; sub: string }>([
      ...DEPLOYMENT_SERVICES.map((s) => [s.id, { label: s.serviceName, sub: 'services' }] as const),
      ...COMPOSE_MANIFESTS.map((m) => [m.id, { label: m.path, sub: 'manifests' }] as const),
    ]);
    return { s2, s6, s7, s8, s9, s10 };
  }, []);

  const hasAny =
    (links.stage2Ids?.length ?? 0) > 0 ||
    (links.stage6Ids?.length ?? 0) > 0 ||
    (links.stage7Ids?.length ?? 0) > 0 ||
    (links.configIds?.length ?? 0) > 0 ||
    (links.observabilityIds?.length ?? 0) > 0 ||
    (links.deploymentIds?.length ?? 0) > 0 ||
    (links.unavailableRefs?.length ?? 0) > 0;

  if (!hasAny) {
    return (
      <div className="text-[11px] text-muted-foreground">
        No cross-stage links recorded for this entry.
      </div>
    );
  }

  return (
    <div className="flex flex-wrap gap-1.5 text-xs">
      {(links.stage2Ids ?? []).map((id) => {
        const label = maps.s2.get(id);
        if (!label) {
          return (
            <span key={`s2-${id}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
              Unavailable Stage 2 ref: {id}
            </span>
          );
        }
        return (
          <button
            key={`s2-${id}`}
            type="button"
            onClick={() => onOpenArchitectureComponent?.(id)}
            className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-primary cursor-pointer"
          >
            <ExternalLink className="w-3 h-3 text-primary" aria-hidden="true" />
            <span>{label}</span>
          </button>
        );
      })}

      {(links.stage6Ids ?? []).map((id) => {
        const item = maps.s6.get(id);
        if (!item) {
          return (
            <span key={`s6-${id}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
              Unavailable Stage 6 ref: {id}
            </span>
          );
        }
        return (
          <button
            key={`s6-${id}`}
            type="button"
            onClick={() => onOpenStage?.('storage', item.sub, id)}
            className="inline-flex items-center gap-1 rounded-md border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
          >
            <Database className="w-3 h-3" aria-hidden="true" />
            <span>{item.label}</span>
          </button>
        );
      })}

      {(links.stage7Ids ?? []).map((id) => {
        const item = maps.s7.get(id);
        if (!item) {
          return (
            <span key={`s7-${id}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
              Unavailable Stage 7 ref: {id}
            </span>
          );
        }
        return (
          <button
            key={`s7-${id}`}
            type="button"
            onClick={() => onOpenStage?.('security', item.sub, id)}
            className="inline-flex items-center gap-1 rounded-md border border-rose-500/35 bg-rose-500/10 px-2 py-0.5 font-mono text-rose-700 dark:text-rose-300 hover:border-rose-400 cursor-pointer"
          >
            <Shield className="w-3 h-3" aria-hidden="true" />
            <span>{item.label}</span>
          </button>
        );
      })}

      {(links.configIds ?? []).map((id) => {
        const label = maps.s8.get(id);
        if (!label) {
          return (
            <span key={`s8-${id}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
              Unavailable Stage 8 ref: {id}
            </span>
          );
        }
        return (
          <button
            key={`s8-${id}`}
            type="button"
            onClick={() => onOpenStage?.('config', 'inventory', id)}
            className="inline-flex items-center gap-1 rounded-md border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
          >
            <Sliders className="w-3 h-3" aria-hidden="true" />
            <span>{label}</span>
          </button>
        );
      })}

      {(links.observabilityIds ?? []).map((id) => {
        const item = maps.s9.get(id);
        if (!item) {
          return (
            <span key={`s9-${id}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
              Unavailable Stage 9 ref: {id}
            </span>
          );
        }
        return (
          <button
            key={`s9-${id}`}
            type="button"
            onClick={() => onOpenStage?.('observability', item.sub, id)}
            className="inline-flex items-center gap-1 rounded-md border border-emerald-500/35 bg-emerald-500/10 px-2 py-0.5 font-mono text-emerald-700 dark:text-emerald-300 hover:border-emerald-400 cursor-pointer"
          >
            <Activity className="w-3 h-3" aria-hidden="true" />
            <span>{item.label}</span>
          </button>
        );
      })}

      {(links.deploymentIds ?? []).map((id) => {
        const item = maps.s10.get(id);
        if (!item) {
          return (
            <span key={`s10-${id}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
              Unavailable Stage 10 ref: {id}
            </span>
          );
        }
        return (
          <button
            key={`s10-${id}`}
            type="button"
            onClick={() => onOpenStage?.('deployment', item.sub, id)}
            className="inline-flex items-center gap-1 rounded-md border border-primary/40 bg-primary/10 px-2 py-0.5 font-mono text-primary hover:border-primary cursor-pointer"
          >
            <Container className="w-3 h-3" aria-hidden="true" />
            <span>{item.label}</span>
          </button>
        );
      })}

      {(links.unavailableRefs ?? []).map((ref) => (
        <span key={`unavail-${ref}`} className="rounded border border-amber-500/40 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
          Unavailable ref: {ref}
        </span>
      ))}
    </div>
  );
};
