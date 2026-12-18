import React from 'react';
import { MailCheck, ShieldCheck } from 'lucide-react';
import type {
  RabbitMqExchangeDef,
  RabbitMqQueueDef,
  Stage4SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface RabbitMqStorageExplorerProps {
  exchanges: readonly RabbitMqExchangeDef[];
  queues: readonly RabbitMqQueueDef[];
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

export const RabbitMqStorageExplorer: React.FC<RabbitMqStorageExplorerProps> = ({
  exchanges,
  queues,
  onOpenStage4,
}) => {
  return (
    <div className="space-y-6" data-testid="stage6-rabbitmq-explorer">
      {/* Reliability Guarantees Banner */}
      <div className="rounded-xl border border-border bg-card/85 p-4 flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1.5 max-w-3xl">
          <div className="inline-flex items-center gap-2 text-sm font-semibold text-foreground">
            <MailCheck className="h-4 w-4 text-orange-400" />
            RabbitMQ Quorum Queues, Transactional Outbox &amp; DLQ Encryption
          </div>
          <p className="text-xs text-foreground/85 leading-relaxed">
            Control-plane and execution events use 7 statically declared durable exchanges and 7
            statically declared platform Quorum queues (`x-queue-type: quorum`), plus 2 dynamically
            declared Quorum queues per active Grid worker (`openautomate.execution.worker.&lt;id&gt;`
            and `openautomate.control.worker.&lt;id&gt;`). Publishing is backed by
            `OutboxRelayService` with Publisher Confirms (`CORRELATED`) and
            `ControlPlaneInboxConsumer` with `ackMode = MANUAL` + inbox deduplication
            (at-least-once delivery with idempotent consumer deduplication). Poison messages
            dead-letter to `openautomate.dead-letter.direct` → `queue.platform.dead-letter`, where
            `DlqEvidenceService` persists AES-256-GCM encrypted payloads.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onOpenStage4('messaging', null)}
          className="rounded-lg border border-orange-500/40 bg-orange-500/10 px-3 py-1.5 text-xs font-medium text-orange-700 dark:text-orange-300 hover:bg-orange-500/20"
        >
          Open Stage 4 Messaging Topology
        </button>
      </div>

      {/* Exchanges */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Declared Exchanges ({exchanges.length})
        </h3>
        <div className="grid gap-3 md:grid-cols-2">
          {exchanges.map((ex) => (
            <div
              key={ex.id}
              className="rounded-lg border border-border bg-surface/80 p-3 space-y-2"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-orange-700 dark:text-orange-300">{ex.name}</span>
                <span className="rounded bg-surface-raised px-2 py-0.5 font-mono text-[11px] text-foreground/85">
                  {ex.type} • {ex.durable ? 'durable' : 'transient'}
                </span>
              </div>
              <p className="text-xs text-foreground/85">{ex.purpose}</p>
              <SourceRefList refs={[ex.sourceRef]} />
            </div>
          ))}
        </div>
      </div>

      {/* Quorum Queues */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <ShieldCheck className="h-4 w-4 text-emerald-400" />
          Quorum Queues &amp; Dead-Letter Policy ({queues.length})
        </div>
        <div className="space-y-3">
          {queues.map((q) => (
            <div
              key={q.id}
              className="rounded-lg border border-border bg-surface/80 p-3 space-y-2"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-sky-700 dark:text-sky-300">{q.name}</span>
                <div className="flex flex-wrap gap-1.5 text-[11px]">
                  <span className="rounded bg-emerald-500/15 px-2 py-0.5 font-mono text-emerald-700 dark:text-emerald-300">
                    {q.queueType}
                  </span>
                  {q.deliveryLimit !== null && (
                    <span className="rounded bg-amber-500/15 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300">
                      delivery-limit: {q.deliveryLimit}
                    </span>
                  )}
                  <span className="rounded bg-surface-raised px-2 py-0.5 font-mono text-foreground/85">
                    ack: {q.ackMode}
                  </span>
                </div>
              </div>
              <div className="grid gap-2 sm:grid-cols-2 text-xs text-foreground/85">
                <div>
                  Exchange: <span className="font-mono text-foreground">{q.exchangeName}</span> (
                  <span className="font-mono text-muted-foreground">{q.routingKeys}</span>)
                </div>
                <div>
                  Consumer: <span className="font-mono text-foreground">{q.consumer}</span>
                </div>
              </div>
              <div className="text-xs text-muted-foreground">DLQ Policy: {q.deadLetterConfig}</div>
              <SourceRefList refs={[q.sourceRef]} />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
