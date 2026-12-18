import React, { Suspense, lazy, useMemo, useState } from 'react';
import { AlertTriangle, Database, Lock, Workflow } from 'lucide-react';
import {
  STAGE13_MESSAGING_FEATURE_FLAGS,
  STAGE13_RABBITMQ_DEAD_LETTER_CONFIG,
  STAGE13_RABBITMQ_DYNAMIC_QUEUES,
  STAGE13_RABBITMQ_EXCHANGES,
  STAGE13_RABBITMQ_MESSAGES,
  STAGE13_RABBITMQ_PLATFORM_QUEUES,
} from '../../../../data/architecture-guide/apis';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import type { GraphInspectorItem } from './ApiArchitectureGraph';
import { ApiCrossStageLinks, ApiSourceRefList, VerificationBadge } from './ApiSharedPrimitives';

const LazyApiArchitectureGraph = lazy(() => import('./ApiArchitectureGraph'));

interface RabbitMqExplorerProps {
  selectedItemId?: string | null;
  onSelectItem: (id: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

export const RabbitMqExplorer: React.FC<RabbitMqExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const [inspected, setInspected] = useState<GraphInspectorItem | null>(null);

  const selectedExchange = useMemo(
    () =>
      STAGE13_RABBITMQ_EXCHANGES.find((e) => e.id === selectedItemId) ??
      STAGE13_RABBITMQ_EXCHANGES[0],
    [selectedItemId]
  );

  return (
    <div className="space-y-6">
      {/* Dynamic Counts */}
      <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
        {[
          { label: 'Durable Exchanges', val: STAGE13_RABBITMQ_EXCHANGES.length },
          { label: 'Platform Quorum Queues', val: STAGE13_RABBITMQ_PLATFORM_QUEUES.length },
          { label: 'Dynamic Worker Queues', val: STAGE13_RABBITMQ_DYNAMIC_QUEUES.length },
          { label: 'Message / Event Types', val: STAGE13_RABBITMQ_MESSAGES.length },
          { label: 'Feature Flags', val: STAGE13_MESSAGING_FEATURE_FLAGS.length },
        ].map((c) => (
          <div key={c.label} className="rounded-xl border border-border bg-card p-3">
            <div className="font-mono text-[10px] uppercase text-muted-foreground">{c.label}</div>
            <div className="mt-1 font-mono text-xl font-bold text-foreground">{c.val}</div>
          </div>
        ))}
      </div>

      {/* RabbitMQ vs Worker Grid Dispatch Comparison */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <div className="rounded-xl border border-pink-500/35 bg-pink-500/5 p-4 space-y-1.5">
          <div className="flex items-center gap-2 font-mono text-xs font-semibold text-pink-300">
            <Workflow className="h-4 w-4" aria-hidden="true" />
            <span>RabbitMQ (Control Plane Durable CloudEvents)</span>
          </div>
          <ul className="list-disc pl-4 text-xs text-muted-foreground space-y-1">
            <li>OutboxRelayService polls <code className="font-mono">outbox_events</code> (batch 50, <code className="font-mono">SKIP LOCKED</code>) with 5s publisher confirms.</li>
            <li>ControlPlaneInboxConsumer uses <code className="font-mono">ackMode=&quot;MANUAL&quot;</code>, SHA-256 <code className="font-mono">inbox_consumed_events</code> deduplication, 7-day retention horizon, and <code className="font-mono">dlq.poison</code>.</li>
            <li>Workers exclude <code className="font-mono">RabbitAutoConfiguration</code> and do <strong>not</strong> consume RabbitMQ queues.</li>
          </ul>
        </div>
        <div className="rounded-xl border border-violet-500/35 bg-violet-500/5 p-4 space-y-1.5">
          <div className="flex items-center gap-2 font-mono text-xs font-semibold text-violet-700 dark:text-violet-300">
            <Database className="h-4 w-4" aria-hidden="true" />
            <span>Worker Grid Dispatch (PostgreSQL + Outbound HTTPS)</span>
          </div>
          <ul className="list-disc pl-4 text-xs text-muted-foreground space-y-1">
            <li>Jobs enqueue into PostgreSQL <code className="font-mono">execution_dispatch_queue</code>.</li>
            <li>Workers poll <code className="font-mono">POST /api/v1/grid/workers/&#123;workerId&#125;/assignments/poll</code> every 2s.</li>
            <li>Control Plane claims work atomically via <code className="font-mono">FOR UPDATE SKIP LOCKED</code> + <code className="font-mono">claimGeneration</code> + Policy A lease fencing.</li>
          </ul>
        </div>
      </div>

      {/* Interactive Message Flow Graph */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Message Flow: Producer → Exchange → Routing Key → Queue → Consumer
        </h3>
        <Suspense
          fallback={
            <div className="h-[390px] rounded-xl border border-border bg-background/60 flex items-center justify-center font-mono text-xs text-muted-foreground">
              Loading RabbitMQ Flow Graph...
            </div>
          }
        >
          <LazyApiArchitectureGraph
            mode="rabbitmq"
            selectedId={inspected?.id ?? selectedItemId}
            onSelectInspect={(item) => {
              setInspected(item);
              onSelectItem(item.id);
            }}
          />
        </Suspense>
        {inspected && (
          <div className="rounded-lg border border-cyan/35 bg-cyan/5 p-3 text-xs">
            <strong className="text-foreground">{inspected.title}:</strong>{' '}
            <span className="text-muted-foreground">{inspected.description}</span>
          </div>
        )}
      </div>

      {/* Exchanges */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Durable Exchanges ({STAGE13_RABBITMQ_EXCHANGES.length})
        </h3>
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2.5">
          {STAGE13_RABBITMQ_EXCHANGES.map((ex) => (
            <button
              key={ex.id}
              type="button"
              onClick={() => onSelectItem(ex.id)}
              className={`rounded-lg border p-3 text-left text-xs ${
                selectedExchange.id === ex.id
                  ? 'border-emerald/50 bg-emerald/10'
                  : 'border-border/70 bg-background/50 hover:border-cyan/40'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <code className="font-mono text-[11px] font-semibold text-foreground">{ex.name}</code>
                <span className="rounded bg-muted/60 px-1.5 py-0.5 font-mono text-[10px] uppercase">
                  {ex.exchangeType}
                </span>
              </div>
              <p className="mt-1 text-[11px] text-muted-foreground">{ex.routingBehavior}</p>
              <div className="mt-1.5 font-mono text-[10px] text-cyan">
                Keys: {ex.routingKeys.join(', ')}
              </div>
            </button>
          ))}
        </div>
      </div>

      {/* Platform Quorum Queues & Dynamic Queues */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-xl border border-border bg-card p-4 space-y-2.5">
          <h3 className="text-sm font-semibold text-foreground">
            Platform Quorum Queues ({STAGE13_RABBITMQ_PLATFORM_QUEUES.length})
          </h3>
          <div className="space-y-2">
            {STAGE13_RABBITMQ_PLATFORM_QUEUES.map((q) => (
              <div key={q.id} className="rounded-lg border border-border/70 bg-background/50 p-2.5 text-xs space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <code className="font-mono text-[11px] font-semibold text-foreground">{q.name}</code>
                  <span className="font-mono text-[10px] text-muted-foreground">limit={q.deliveryLimit}</span>
                </div>
                <p className="text-[11px] text-muted-foreground">{q.messagePurpose}</p>
                <div className="font-mono text-[10px] text-cyan">Consumer: {q.consumerComponent}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="space-y-4">
          <div className="rounded-xl border border-border bg-card p-4 space-y-2.5">
            <h3 className="text-sm font-semibold text-foreground">
              Dynamic Per-Worker Queues ({STAGE13_RABBITMQ_DYNAMIC_QUEUES.length})
            </h3>
            <div className="flex items-start gap-2 rounded-lg border border-amber-500/35 bg-amber-500/10 p-2.5 text-[11px] text-amber-800 dark:text-amber-200">
              <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>
                <strong>Partially Verified:</strong> Dynamic queue cleanup behavior on worker deregistration is marked <code className="font-mono">not-verified</code> in metadata.
              </span>
            </div>
            {STAGE13_RABBITMQ_DYNAMIC_QUEUES.map((dq) => (
              <div key={dq.id} className="rounded-lg border border-border/70 bg-background/50 p-2.5 text-xs space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <code className="font-mono text-[11px] text-foreground">{dq.namingPattern}</code>
                  <VerificationBadge status={dq.verificationStatus} />
                </div>
                <p className="text-[11px] text-muted-foreground">{dq.lifecycle}</p>
              </div>
            ))}
          </div>

          <div className="rounded-xl border border-border bg-card p-4 space-y-2 text-xs">
            <div className="flex items-center gap-2 font-semibold text-foreground">
              <Lock className="h-4 w-4 text-emerald" aria-hidden="true" />
              <span>Dead-Letter &amp; Encrypted DLQ Archive</span>
            </div>
            <p className="text-[11px] text-muted-foreground">
              <strong>Exchange / Queue:</strong> <code className="font-mono">{STAGE13_RABBITMQ_DEAD_LETTER_CONFIG.exchangeName}</code> → <code className="font-mono">{STAGE13_RABBITMQ_DEAD_LETTER_CONFIG.queueName}</code> (<code className="font-mono">{STAGE13_RABBITMQ_DEAD_LETTER_CONFIG.routingKey}</code>)
            </p>
            <p className="text-[11px] text-muted-foreground">
              <strong>Encryption &amp; Retention:</strong> {STAGE13_RABBITMQ_DEAD_LETTER_CONFIG.encryptionAlgorithm}; {STAGE13_RABBITMQ_DEAD_LETTER_CONFIG.retentionHorizon}
            </p>
            <ApiSourceRefList refs={STAGE13_RABBITMQ_DEAD_LETTER_CONFIG.sourceRefs} title="Outbox / Inbox / DLQ Sources" />
          </div>
        </div>
      </div>

      {/* Messages & Feature Flags */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-xl border border-border bg-card p-4 space-y-2.5">
          <h3 className="text-sm font-semibold text-foreground">
            Message / Event Types ({STAGE13_RABBITMQ_MESSAGES.length})
          </h3>
          {STAGE13_RABBITMQ_MESSAGES.map((m) => (
            <div key={m.id} className="rounded-lg border border-border/70 bg-background/50 p-2.5 text-xs space-y-1">
              <div className="flex items-center justify-between">
                <code className="font-mono font-semibold text-cyan">{m.eventType}</code>
                <VerificationBadge status={m.verificationStatus} />
              </div>
              <div className="text-[11px] text-muted-foreground">
                {m.producerComponent} → <code className="font-mono">{m.routingKey}</code> → {m.consumerComponent}
              </div>
              <ApiCrossStageLinks
                links={m.crossStageLinks}
                onOpenStage={onOpenStage}
                onOpenArchitectureComponent={onOpenArchitectureComponent}
                onOpenDecisions={onOpenDecisions}
                onOpenTroubleshooting={onOpenTroubleshooting}
              />
            </div>
          ))}
        </div>

        <div className="rounded-xl border border-border bg-card p-4 space-y-2.5">
          <h3 className="text-sm font-semibold text-foreground">
            Messaging Enablement Feature Flags ({STAGE13_MESSAGING_FEATURE_FLAGS.length})
          </h3>
          {STAGE13_MESSAGING_FEATURE_FLAGS.map((flag) => (
            <div key={flag.id} className="rounded-lg border border-border/70 bg-background/50 p-2.5 text-xs space-y-1">
              <div className="flex items-center justify-between gap-2">
                <code className="font-mono text-[11px] font-semibold text-foreground">{flag.propertyKey}</code>
                <span className="font-mono text-[10px] text-emerald">default: {flag.defaultValue}</span>
              </div>
              <p className="text-[11px] text-muted-foreground"><strong>Controls:</strong> {flag.controlledScope}</p>
              <p className="text-[11px] text-amber-800 dark:text-amber-200/90"><strong>Does NOT control:</strong> {flag.doesNotControl}</p>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
