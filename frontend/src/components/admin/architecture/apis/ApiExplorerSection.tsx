import React, { useEffect, useMemo, useRef, useState } from 'react';
import { GuideSubNav } from '../shared/GuideSubNav';
import {
  AlertTriangle,
  Boxes,
  Cable,
  Cpu,
  Globe,
  Network,
  Radio,
  Search,
  Workflow,
  X,
} from 'lucide-react';
import {
  EXTERNAL_INTEGRATIONS,
  REALTIME_CHANNELS,
  REST_ENDPOINTS,
  STAGE13_RABBITMQ_EXCHANGES,
  STAGE13_RABBITMQ_MESSAGES,
  STAGE13_RABBITMQ_PLATFORM_QUEUES,
  WORKER_API_ENDPOINTS,
  WORKER_TOKEN_FAMILIES,
} from '../../../../data/architecture-guide/apis';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import { ApiExplorerOverview } from './ApiExplorerOverview';
import { IntegrationExplorer } from './IntegrationExplorer';
import { RabbitMqExplorer } from './RabbitMqExplorer';
import { RealtimeExplorer } from './RealtimeExplorer';
import { RestApiExplorer } from './RestApiExplorer';
import { WorkerApiExplorer } from './WorkerApiExplorer';

export type Stage13ApiSubSectionId =
  | 'overview'
  | 'rest'
  | 'worker'
  | 'websocket'
  | 'rabbitmq'
  | 'integrations';

export interface ApiExplorerSectionProps {
  activeSubSection: Stage13ApiSubSectionId;
  selectedItemId?: string | null;
  invalidSubFallback?: boolean;
  onNavigateSubSection: (sub: Stage13ApiSubSectionId, itemId?: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

interface GlobalSearchResult {
  readonly id: string;
  readonly kind: string;
  readonly title: string;
  readonly subtitle: string;
  readonly sub: Stage13ApiSubSectionId;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage13ApiSubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'API Overview', Icon: Network },
  { id: 'rest', label: `REST APIs (${REST_ENDPOINTS.length})`, Icon: Globe },
  { id: 'worker', label: `Worker APIs (${WORKER_API_ENDPOINTS.length})`, Icon: Cpu },
  { id: 'websocket', label: `Realtime (${REALTIME_CHANNELS.length})`, Icon: Radio },
  { id: 'rabbitmq', label: `RabbitMQ (${STAGE13_RABBITMQ_EXCHANGES.length}ex/${STAGE13_RABBITMQ_PLATFORM_QUEUES.length}q)`, Icon: Workflow },
  { id: 'integrations', label: `Integrations (${EXTERNAL_INTEGRATIONS.length})`, Icon: Boxes },
];

export const ApiExplorerSection: React.FC<ApiExplorerSectionProps> = ({
  activeSubSection,
  selectedItemId,
  invalidSubFallback = false,
  onNavigateSubSection,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const [globalQuery, setGlobalQuery] = useState('');
  const searchInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchInputRef.current?.focus();
      } else if (e.key === 'Escape') {
        setGlobalQuery((prev) => (prev ? '' : prev));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const invalidItemFallback = useMemo(() => {
    if (!selectedItemId) return false;
    if (activeSubSection === 'rest') return !REST_ENDPOINTS.some((e) => e.id === selectedItemId);
    if (activeSubSection === 'worker') {
      return (
        !WORKER_API_ENDPOINTS.some((e) => e.id === selectedItemId) &&
        !WORKER_TOKEN_FAMILIES.some((t) => t.id === selectedItemId)
      );
    }
    if (activeSubSection === 'websocket') return !REALTIME_CHANNELS.some((c) => c.id === selectedItemId);
    if (activeSubSection === 'rabbitmq') {
      return (
        !STAGE13_RABBITMQ_EXCHANGES.some((e) => e.id === selectedItemId) &&
        !STAGE13_RABBITMQ_PLATFORM_QUEUES.some((q) => q.id === selectedItemId) &&
        !STAGE13_RABBITMQ_MESSAGES.some((m) => m.id === selectedItemId)
      );
    }
    if (activeSubSection === 'integrations') {
      return !EXTERNAL_INTEGRATIONS.some((i) => i.id === selectedItemId);
    }
    return false;
  }, [activeSubSection, selectedItemId]);

  const searchResults = useMemo<GlobalSearchResult[]>(() => {
    const q = globalQuery.trim().toLowerCase();
    if (!q) return [];
    const results: GlobalSearchResult[] = [];

    for (const ep of REST_ENDPOINTS) {
      if (
        `${ep.name} ${ep.method} ${ep.path} ${ep.controllerClass} ${ep.handlerMethod} ${ep.requestDto?.name ?? ''} ${ep.responseDto?.name ?? ''}`
          .toLowerCase()
          .includes(q)
      ) {
        results.push({
          id: ep.id,
          kind: `REST ${ep.method}`,
          title: ep.path,
          subtitle: `${ep.controllerClass}.${ep.handlerMethod}`,
          sub: 'rest',
        });
      }
      if (results.length >= 25) break;
    }

    for (const wep of WORKER_API_ENDPOINTS) {
      if (`${wep.name} ${wep.method} ${wep.path} ${wep.workerClientMethod}`.toLowerCase().includes(q)) {
        results.push({
          id: wep.id,
          kind: `Worker ${wep.method}`,
          title: wep.path,
          subtitle: wep.workerClientMethod,
          sub: 'worker',
        });
      }
    }

    for (const tok of WORKER_TOKEN_FAMILIES) {
      if (`${tok.prefix} ${tok.name}`.toLowerCase().includes(q)) {
        results.push({
          id: tok.id,
          kind: 'Token Family',
          title: tok.prefix,
          subtitle: tok.name,
          sub: 'worker',
        });
      }
    }

    for (const ch of REALTIME_CHANNELS) {
      if (`${ch.name} ${ch.protocol} ${ch.endpointOrDestination}`.toLowerCase().includes(q)) {
        results.push({
          id: ch.id,
          kind: ch.protocol.toUpperCase(),
          title: ch.name,
          subtitle: ch.endpointOrDestination,
          sub: 'websocket',
        });
      }
    }

    for (const ex of STAGE13_RABBITMQ_EXCHANGES) {
      if (`${ex.name} ${ex.routingKeys.join(' ')}`.toLowerCase().includes(q)) {
        results.push({
          id: ex.id,
          kind: 'RMQ Exchange',
          title: ex.name,
          subtitle: ex.routingKeys.join(', '),
          sub: 'rabbitmq',
        });
      }
    }

    for (const m of STAGE13_RABBITMQ_MESSAGES) {
      if (`${m.eventType} ${m.routingKey}`.toLowerCase().includes(q)) {
        results.push({
          id: m.id,
          kind: 'RMQ Message',
          title: m.eventType,
          subtitle: m.routingKey,
          sub: 'rabbitmq',
        });
      }
    }

    for (const ext of EXTERNAL_INTEGRATIONS) {
      if (`${ext.name} ${ext.category} ${ext.protocol} ${ext.configRefs.join(' ')}`.toLowerCase().includes(q)) {
        results.push({
          id: ext.id,
          kind: 'Integration',
          title: ext.name,
          subtitle: ext.protocol,
          sub: 'integrations',
        });
      }
    }

    return results.slice(0, 12);
  }, [globalQuery]);

  return (
    <div className="space-y-5">
      {/* Header */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-2 font-mono text-[11px] uppercase tracking-wider text-cyan">
              <Cable className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Section 15 · API &amp; Integration Explorer</span>
            </div>
            <h2 className="text-xl font-bold text-foreground">API &amp; Integration Explorer</h2>
            <p className="text-xs text-muted-foreground max-w-3xl">
              Source-grounded reference across OpenAutomate&apos;s REST APIs, Worker-to-Control-Plane HTTP contracts, WebSocket/STOMP/SSE realtime channels, RabbitMQ Outbox/Inbox messaging, and external integrations.
            </p>
          </div>

          <div className="relative w-full sm:w-80">
            <label htmlFor="global-api-search" className="sr-only">
              Global API and integration search
            </label>
            <Search className="pointer-events-none absolute left-2.5 top-2.5 h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
            <input
              id="global-api-search"
              ref={searchInputRef}
              type="search"
              value={globalQuery}
              onChange={(e) => setGlobalQuery(e.target.value)}
              placeholder="Global API search (Cmd/Ctrl+K)..."
              className="w-full rounded-lg border border-border bg-background/80 pl-8 pr-8 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            />
            {globalQuery && (
              <button
                type="button"
                onClick={() => setGlobalQuery('')}
                aria-label="Clear global API search"
                className="absolute right-2 top-2 text-muted-foreground hover:text-foreground"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            )}
          </div>
        </div>

        {globalQuery.trim() && (
          <div
            role="region"
            aria-label="Global API search results"
            className="rounded-lg border border-cyan/35 bg-background/80 p-2.5 space-y-1.5"
          >
            <div className="font-mono text-[10px] uppercase text-muted-foreground">
              Search Results ({searchResults.length})
            </div>
            {searchResults.length === 0 ? (
              <p className="text-xs text-muted-foreground py-1">No matching APIs, channels, or integrations.</p>
            ) : (
              <ul className="grid grid-cols-1 md:grid-cols-2 gap-1.5">
                {searchResults.map((r) => (
                  <li key={`${r.sub}-${r.id}`}>
                    <button
                      type="button"
                      onClick={() => {
                        onNavigateSubSection(r.sub, r.id);
                        setGlobalQuery('');
                      }}
                      className="w-full text-left rounded border border-border/70 bg-card px-2.5 py-1.5 text-xs hover:border-cyan/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-mono text-[10px] text-cyan">{r.kind}</span>
                        <span className="font-mono text-[10px] text-muted-foreground">{r.id}</span>
                      </div>
                      <div className="truncate font-mono text-[11px] font-medium text-foreground">{r.title}</div>
                      <div className="truncate text-[10px] text-muted-foreground">{r.subtitle}</div>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        {/* Sub-Navigation */}
        <GuideSubNav
          ariaLabel="API Explorer views"
          items={SUB_TABS}
          activeId={activeSubSection}
          onSelect={(id) => onNavigateSubSection(id as Stage13ApiSubSectionId, null)}
        />
      </div>

      {(invalidSubFallback || invalidItemFallback) && (
        <div
          role="status"
          aria-live="polite"
          className="rounded-lg border border-amber-500/35 bg-amber-500/10 px-3 py-2 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2"
        >
          <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>
            Requested URL parameter was not found in the Stage 13 API catalog; showing safe fallback view.
          </span>
        </div>
      )}

      {activeSubSection === 'overview' && (
        <ApiExplorerOverview
          onNavigateSub={(sub, itemId) => onNavigateSubSection(sub, itemId ?? null)}
        />
      )}
      {activeSubSection === 'rest' && (
        <RestApiExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(id) => onNavigateSubSection('rest', id)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}
      {activeSubSection === 'worker' && (
        <WorkerApiExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(id) => onNavigateSubSection('worker', id)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}
      {activeSubSection === 'websocket' && (
        <RealtimeExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(id) => onNavigateSubSection('websocket', id)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}
      {activeSubSection === 'rabbitmq' && (
        <RabbitMqExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(id) => onNavigateSubSection('rabbitmq', id)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}
      {activeSubSection === 'integrations' && (
        <IntegrationExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(id) => onNavigateSubSection('integrations', id)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}
    </div>
  );
};

export default ApiExplorerSection;
