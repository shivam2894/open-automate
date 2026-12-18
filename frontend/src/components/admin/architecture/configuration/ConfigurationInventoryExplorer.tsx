import React, { useMemo, useState } from 'react';
import { Lock, Search, Sliders } from 'lucide-react';
import type {
  ConfigCategoryId,
  ConfigEvidenceStatus,
  ConfigProductArea,
  ConfigurationEntry,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ConfigurationInventoryExplorerProps {
  entries: readonly ConfigurationEntry[];
  initialEntryId?: string | null;
  onOpenFeature: (featureId: string) => void;
}

const EVIDENCE_BADGE: Record<ConfigEvidenceStatus, { label: string; cls: string }> = {
  'verified-source': {
    label: 'Verified from source',
    cls: 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300',
  },
  'partially-verified': {
    label: 'Partially verified',
    cls: 'border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-300',
  },
  'runtime-pending': {
    label: 'Runtime verification pending',
    cls: 'border-sky-500/40 bg-sky-500/10 text-sky-700 dark:text-sky-300',
  },
};

export const ConfigurationInventoryExplorer: React.FC<ConfigurationInventoryExplorerProps> = ({
  entries,
  initialEntryId,
  onOpenFeature,
}) => {
  const [search, setSearch] = useState('');
  const [areaFilter, setAreaFilter] = useState<'ALL' | ConfigProductArea>('ALL');
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | ConfigCategoryId>('ALL');
  const [secretFilter, setSecretFilter] = useState<'ALL' | 'SECRET' | 'NON_SECRET'>('ALL');
  const [requiredOnly, setRequiredOnly] = useState(false);

  const [selectedId, setSelectedId] = useState<string>(
    initialEntryId && entries.some((e) => e.id === initialEntryId)
      ? initialEntryId
      : entries[0]?.id ?? ''
  );

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return entries.filter((e) => {
      if (areaFilter !== 'ALL' && e.productArea !== areaFilter) return false;
      if (categoryFilter !== 'ALL' && e.category !== categoryFilter) return false;
      if (secretFilter === 'SECRET' && !e.secret) return false;
      if (secretFilter === 'NON_SECRET' && e.secret) return false;
      if (requiredOnly && !e.required) return false;
      if (!q) return true;
      return (
        e.key.toLowerCase().includes(q) ||
        e.displayName.toLowerCase().includes(q) ||
        e.description.toLowerCase().includes(q) ||
        e.component.toLowerCase().includes(q)
      );
    });
  }, [entries, search, areaFilter, categoryFilter, secretFilter, requiredOnly]);

  const selected = entries.find((e) => e.id === selectedId) ?? filtered[0] ?? entries[0];

  return (
    <div className="space-y-4" data-testid="stage8-inventory-explorer">
      {/* Search & Filter Bar */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex flex-wrap items-center gap-3">
          <div className="relative flex-1 min-w-[220px]">
            <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-muted-foreground" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search property key, display name, component, or description..."
              aria-label="Search configuration properties"
              className="w-full rounded-lg border border-border bg-surface/80 pl-9 pr-3 py-1.5 text-sm text-foreground placeholder:text-muted-foreground focus:border-sky-500 focus:outline-none"
            />
          </div>
          <select
            value={areaFilter}
            onChange={(e) => setAreaFilter(e.target.value as 'ALL' | ConfigProductArea)}
            aria-label="Filter by product area"
            className="rounded-lg border border-border bg-surface/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="ALL">All Areas</option>
            <option value="backend">Backend</option>
            <option value="worker">Worker</option>
            <option value="frontend">Frontend</option>
            <option value="extension">Extension</option>
            <option value="observability">Observability</option>
            <option value="infrastructure">Infrastructure</option>
          </select>
          <select
            value={categoryFilter}
            onChange={(e) => setCategoryFilter(e.target.value as 'ALL' | ConfigCategoryId)}
            aria-label="Filter by configuration category"
            className="rounded-lg border border-border bg-surface/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="ALL">All Categories</option>
            <option value="application">Application</option>
            <option value="database-flyway">Database &amp; Flyway</option>
            <option value="redis">Redis</option>
            <option value="rabbitmq">RabbitMQ</option>
            <option value="execution-engine">Execution Engine</option>
            <option value="worker">Worker</option>
            <option value="auth-security">Auth &amp; Security</option>
            <option value="websocket-realtime">WebSocket &amp; Realtime</option>
            <option value="artifact-storage">Artifact Storage</option>
            <option value="frontend-extension">Frontend &amp; Extension</option>
            <option value="observability">Observability</option>
            <option value="infra-deployment">Infra &amp; Deployment</option>
          </select>
          <select
            value={secretFilter}
            onChange={(e) => setSecretFilter(e.target.value as 'ALL' | 'SECRET' | 'NON_SECRET')}
            aria-label="Filter by secret classification"
            className="rounded-lg border border-border bg-surface/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="ALL">All Sensitivity</option>
            <option value="SECRET">Secrets Only</option>
            <option value="NON_SECRET">Non-Secrets Only</option>
          </select>
        </div>
        <div className="flex items-center justify-between text-xs text-muted-foreground">
          <label className="inline-flex items-center gap-1.5 cursor-pointer text-foreground/85">
            <input
              type="checkbox"
              checked={requiredOnly}
              onChange={(e) => setRequiredOnly(e.target.checked)}
              className="rounded border-border bg-card"
            />
            Required properties only
          </label>
          <span>
            Showing {filtered.length} of {entries.length} configuration entries
          </span>
        </div>
      </div>

      {/* Master-Detail Layout */}
      <div className="grid gap-4 lg:grid-cols-12">
        <div className="lg:col-span-5 rounded-xl border border-border bg-card/85 p-2 max-h-[680px] overflow-y-auto space-y-1">
          {filtered.map((item) => {
            const active = selected?.id === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setSelectedId(item.id)}
                className={`w-full text-left rounded-lg px-3 py-2 transition-colors ${
                  active
                    ? 'bg-sky-500/15 border border-sky-500/40 text-sky-800 dark:text-sky-200'
                    : 'hover:bg-surface-raised/80 border border-transparent text-foreground/85'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-xs font-semibold truncate">{item.key}</span>
                  {item.secret && (
                    <span className="inline-flex items-center gap-1 rounded bg-amber-500/20 px-1.5 py-0.5 text-[10px] text-amber-700 dark:text-amber-300 shrink-0">
                      <Lock className="h-2.5 w-2.5" /> Secret
                    </span>
                  )}
                </div>
                <div className="mt-0.5 flex items-center justify-between text-[11px] text-muted-foreground">
                  <span className="truncate">{item.displayName}</span>
                  <span className="uppercase shrink-0">{item.productArea}</span>
                </div>
              </button>
            );
          })}
          {filtered.length === 0 && (
            <div className="p-6 text-center text-xs text-muted-foreground">
              No configuration properties match your search or filters.
            </div>
          )}
        </div>

        {selected && (
          <div className="lg:col-span-7 rounded-xl border border-border bg-card/85 p-5 space-y-4">
            <div className="flex flex-wrap items-start justify-between gap-2 border-b border-border pb-3">
              <div>
                <div className="flex items-center gap-2">
                  <Sliders className="h-4 w-4 text-sky-400" />
                  <h3 className="text-base font-semibold text-foreground">{selected.displayName}</h3>
                </div>
                <div className="mt-1 font-mono text-xs text-sky-700 dark:text-sky-300">{selected.key}</div>
              </div>
              <span
                className={`rounded-full border px-2.5 py-0.5 text-[11px] ${
                  EVIDENCE_BADGE[selected.evidenceStatus].cls
                }`}
              >
                {EVIDENCE_BADGE[selected.evidenceStatus].label}
              </span>
            </div>

            <p className="text-xs text-foreground/85 leading-relaxed">{selected.description}</p>

            <dl className="grid gap-2 sm:grid-cols-2 text-xs">
              <div className="rounded-lg bg-surface/80 p-2.5">
                <dt className="text-muted-foreground">Product Area / Component</dt>
                <dd className="mt-0.5 text-foreground">
                  {selected.productArea} • {selected.component}
                </dd>
              </div>
              <div className="rounded-lg bg-surface/80 p-2.5">
                <dt className="text-muted-foreground">Type / Required / Restart</dt>
                <dd className="mt-0.5 font-mono text-foreground">
                  {selected.valueType} • {selected.required ? 'Required' : 'Optional'} •{' '}
                  {selected.restartRequired ? 'Restart/Rebuild required' : 'Dynamic'}
                </dd>
              </div>
              <div className="rounded-lg bg-surface/80 p-2.5">
                <dt className="text-muted-foreground">Safe Default</dt>
                <dd className="mt-0.5 font-mono text-amber-700 dark:text-amber-300">{selected.defaultValue}</dd>
              </div>
              <div className="rounded-lg bg-surface/80 p-2.5">
                <dt className="text-muted-foreground">Configurable At / Profiles</dt>
                <dd className="mt-0.5 text-foreground">
                  {selected.configurableAt} ({selected.profiles.join(', ')})
                </dd>
              </div>
            </dl>

            <div className="rounded-lg border border-border bg-surface/80 p-3 space-y-1.5 text-xs">
              <div>
                <span className="text-muted-foreground">Override Sources: </span>
                <span className="font-mono text-foreground">
                  {selected.overrideSources.join(' • ')}
                </span>
              </div>
              <div>
                <span className="text-muted-foreground">Validation: </span>
                <span className="text-foreground">{selected.validationRules}</span>
              </div>
              <div>
                <span className="text-muted-foreground">Failure Behavior: </span>
                <span className="text-rose-700 dark:text-rose-300/90">{selected.failureBehavior}</span>
              </div>
            </div>

            {selected.relatedFeatures.length > 0 && (
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-xs text-muted-foreground">Related Features:</span>
                {selected.relatedFeatures.map((fid) => (
                  <button
                    key={fid}
                    type="button"
                    onClick={() => onOpenFeature(fid)}
                    className="rounded border border-indigo-500/40 bg-indigo-500/10 px-2 py-0.5 font-mono text-[11px] text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/20"
                  >
                    {fid}
                  </button>
                ))}
              </div>
            )}

            <SourceRefList refs={selected.sourceFiles} />
          </div>
        )}
      </div>
    </div>
  );
};
