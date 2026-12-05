import React, { useMemo, useState } from 'react';
import { useReducedMotion } from 'framer-motion';
import { Pause, Play, Radio, RotateCcw, SkipBack, SkipForward } from 'lucide-react';
import { REALTIME_CHANNELS } from '../../../../data/architecture-guide/apis';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import { ApiCrossStageLinks, ApiSourceRefList, VerificationBadge } from './ApiSharedPrimitives';

interface RealtimeExplorerProps {
  selectedItemId?: string | null;
  onSelectItem: (id: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

const SEQUENCE_STEPS = [
  { title: '1. Frontend Connection', detail: 'useExecutionStream opens native WebSocket to ws(s)://<host>/ws/executions.' },
  { title: '2. Origin Validation', detail: 'WebSocketConfig applies WebSocketOriginPolicy (fails closed in prod if allowlist is empty).' },
  { title: '3. STOMP CONNECT', detail: 'Frontend manually sends STOMP 1.1/1.2 CONNECT frame with 10s/10s heart-beat.' },
  { title: '4. STOMP AuthZ', detail: 'StompSecurityChannelInterceptor checks authenticated non-revoked session and EXECUTION_READ.' },
  { title: '5. Subscription Barrier', detail: 'StompSubscriptionBarrierManager verifies Redis Pub/Sub readiness (5s timeout) before emitting RECEIPT.' },
  { title: '6. Event Publication', detail: 'Control Plane publishes STEP_PROGRESS / EXECUTION_COMPLETED via ExecutionPubSubBridge.publishEvent.' },
  { title: '7. Redis Pub/Sub Fan-Out', detail: 'Redis State (6380) PatternTopic("openautomate:pubsub:execution:*") fans out to Control Plane instances.' },
  { title: '8. STOMP Delivery', detail: 'ExecutionPubSubBridge.onMessage forwards payload to /topic/executions/{executionId}.' },
  { title: '9. Watchdog & Buffer Check', detail: 'useExecutionStream tracks 10s inactivity watchdog and 500-item buffer overflow resync.' },
  { title: '10. Degraded HTTP Polling Fallback', detail: 'On disconnect or overflow, useExecutionStream falls back to 800ms GET /executions/{id}/sync.' },
] as const;

export const RealtimeExplorer: React.FC<RealtimeExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const prefersReducedMotion = useReducedMotion();
  const [seqIdx, setSeqIdx] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);

  const activeChannel = useMemo(() => {
    if (selectedItemId) {
      return REALTIME_CHANNELS.find((c) => c.id === selectedItemId) ?? REALTIME_CHANNELS[0];
    }
    return REALTIME_CHANNELS[0];
  }, [selectedItemId]);

  React.useEffect(() => {
    if (!isPlaying || prefersReducedMotion) return;
    const timer = window.setInterval(() => {
      setSeqIdx((prev) => {
        if (prev >= SEQUENCE_STEPS.length - 1) {
          setIsPlaying(false);
          return prev;
        }
        return prev + 1;
      });
    }, 1700);
    return () => window.clearInterval(timer);
  }, [isPlaying, prefersReducedMotion]);

  return (
    <div className="space-y-6">
      {/* Event Path Summary */}
      <div className="rounded-xl border border-emerald/30 bg-emerald/5 px-4 py-3 text-xs text-foreground">
        <strong className="font-mono text-emerald">Realtime Event Path:</strong>{' '}
        Control Plane Event → Redis State Pub/Sub (<code className="font-mono">6380</code>) → <code className="font-mono">ExecutionPubSubBridge</code> → WebSocket/STOMP (<code className="font-mono">/ws/executions</code>) → <code className="font-mono">useExecutionStream.ts</code> (+ <code className="font-mono">800ms</code> degraded HTTP polling fallback via <code className="font-mono">/sync</code>).
      </div>

      {/* 6 Distinct Realtime Channels */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 rounded-xl border border-border bg-card divide-y divide-border/60">
          <div className="px-3.5 py-2.5 font-mono text-[11px] uppercase tracking-wider text-muted-foreground">
            Realtime Channels ({REALTIME_CHANNELS.length})
          </div>
          {REALTIME_CHANNELS.map((ch) => (
            <button
              key={ch.id}
              type="button"
              onClick={() => onSelectItem(ch.id)}
              className={`w-full text-left px-3.5 py-2.5 ${
                activeChannel.id === ch.id ? 'bg-cyan/10 border-l-2 border-l-cyan' : 'hover:bg-muted/30'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="rounded border border-cyan/35 bg-cyan/10 px-1.5 py-0.5 font-mono text-[10px] uppercase text-cyan">
                  {ch.protocol}
                </span>
                <VerificationBadge status={ch.verificationStatus} />
              </div>
              <div className="mt-1 text-xs font-semibold text-foreground">{ch.name}</div>
              <div className="mt-0.5 truncate font-mono text-[10px] text-muted-foreground">
                {ch.endpointOrDestination}
              </div>
            </button>
          ))}
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border bg-card p-4 space-y-3 text-xs">
          <div className="flex items-center justify-between gap-2 border-b border-border/70 pb-2.5">
            <div className="flex items-center gap-2">
              <Radio className="h-4 w-4 text-emerald" aria-hidden="true" />
              <h3 className="text-sm font-semibold text-foreground">{activeChannel.name}</h3>
            </div>
            <VerificationBadge status={activeChannel.verificationStatus} />
          </div>
          <p className="text-muted-foreground">{activeChannel.transportDetails}</p>
          <dl className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Endpoint / Destination</dt>
              <dd className="mt-0.5 font-mono text-foreground">{activeChannel.endpointOrDestination}</dd>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Authentication &amp; AuthZ</dt>
              <dd className="mt-0.5 text-foreground">{activeChannel.authentication} · {activeChannel.authorization}</dd>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Publisher → Subscriber</dt>
              <dd className="mt-0.5 font-mono text-foreground">{activeChannel.publisherComponent} → {activeChannel.subscriberComponent}</dd>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
              <dt className="font-mono text-[10px] uppercase text-muted-foreground">Fallback Behavior</dt>
              <dd className="mt-0.5 text-foreground">{activeChannel.fallbackBehavior}</dd>
            </div>
          </dl>
          <ApiSourceRefList refs={[...activeChannel.sourceRefs, ...activeChannel.testRefs]} />
          <ApiCrossStageLinks
            links={activeChannel.crossStageLinks}
            onOpenStage={onOpenStage}
            onOpenArchitectureComponent={onOpenArchitectureComponent}
            onOpenDecisions={onOpenDecisions}
            onOpenTroubleshooting={onOpenTroubleshooting}
          />
        </div>
      </div>

      {/* 10-Step Realtime Sequence Player */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-semibold text-foreground">Realtime Connection &amp; Fallback Sequence</h3>
            <p className="text-[11px] text-muted-foreground">Step {seqIdx + 1} of {SEQUENCE_STEPS.length}</p>
          </div>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => { setIsPlaying(false); setSeqIdx((s) => Math.max(0, s - 1)); }}
              disabled={seqIdx === 0}
              aria-label="Previous sequence step"
              className="rounded-lg border border-border bg-background/80 p-1.5 disabled:opacity-40"
            >
              <SkipBack className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => setIsPlaying((p) => !p)}
              aria-label={isPlaying ? 'Pause sequence' : 'Play sequence'}
              className="inline-flex items-center gap-1 rounded-lg border border-cyan/40 bg-cyan/15 px-2.5 py-1 font-mono text-[11px] text-cyan"
            >
              {isPlaying ? <Pause className="h-3.5 w-3.5" aria-hidden="true" /> : <Play className="h-3.5 w-3.5" aria-hidden="true" />}
              <span>{isPlaying ? 'Pause' : 'Play'}</span>
            </button>
            <button
              type="button"
              onClick={() => { setIsPlaying(false); setSeqIdx((s) => Math.min(SEQUENCE_STEPS.length - 1, s + 1)); }}
              disabled={seqIdx === SEQUENCE_STEPS.length - 1}
              aria-label="Next sequence step"
              className="rounded-lg border border-border bg-background/80 p-1.5 disabled:opacity-40"
            >
              <SkipForward className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => { setIsPlaying(false); setSeqIdx(0); }}
              aria-label="Restart sequence"
              className="rounded-lg border border-border bg-background/80 p-1.5"
            >
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>
        <div className="rounded-lg border border-cyan/30 bg-cyan/5 p-3">
          <div className="font-mono text-xs font-semibold text-cyan">{SEQUENCE_STEPS[seqIdx].title}</div>
          <p className="mt-1 text-xs text-foreground">{SEQUENCE_STEPS[seqIdx].detail}</p>
        </div>
      </div>

      {/* WebSocket/STOMP vs SSE Comparison Table */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-2.5 overflow-x-auto">
        <h3 className="text-sm font-semibold text-foreground">WebSocket / STOMP vs. Server-Sent Events (SSE)</h3>
        <table className="w-full text-left border-collapse text-xs">
          <thead>
            <tr className="border-b border-border font-mono text-[10px] uppercase text-muted-foreground">
              <th className="py-2 pr-4">Capability</th>
              <th className="py-2 pr-4">WebSocket / STOMP</th>
              <th className="py-2">SSE (Admin Logs)</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border/60">
            <tr>
              <td className="py-2 pr-4 font-medium text-foreground">Direction</td>
              <td className="py-2 pr-4 text-muted-foreground">Full-duplex frame channel (broker pushes /topic/*)</td>
              <td className="py-2 text-muted-foreground">Server → Client unidirectional stream</td>
            </tr>
            <tr>
              <td className="py-2 pr-4 font-medium text-foreground">Transport &amp; Endpoint</td>
              <td className="py-2 pr-4 font-mono">/ws/executions (raw WS + SockJS)</td>
              <td className="py-2 font-mono">GET /api/v1/admin/logs/stream (text/event-stream)</td>
            </tr>
            <tr>
              <td className="py-2 pr-4 font-medium text-foreground">Primary Use</td>
              <td className="py-2 pr-4 text-muted-foreground">Execution step progress &amp; 3s heartbeats</td>
              <td className="py-2 text-muted-foreground">Admin live log tailing</td>
            </tr>
            <tr>
              <td className="py-2 pr-4 font-medium text-foreground">Frontend API</td>
              <td className="py-2 pr-4 font-mono">useExecutionStream.ts (manual STOMP over WebSocket)</td>
              <td className="py-2 font-mono">createLogEventSource (EventSource withCredentials)</td>
            </tr>
            <tr>
              <td className="py-2 pr-4 font-medium text-foreground">Authentication</td>
              <td className="py-2 pr-4 text-muted-foreground">JSESSIONID + StompSecurityChannelInterceptor</td>
              <td className="py-2 text-muted-foreground">JSESSIONID + ROLE_ADMIN / ROLE_DEV_ADMIN</td>
            </tr>
            <tr>
              <td className="py-2 pr-4 font-medium text-foreground">Reconnection / Fallback</td>
              <td className="py-2 pr-4 text-muted-foreground">800ms degraded HTTP polling (/sync) + 10s watchdog</td>
              <td className="py-2 text-muted-foreground">Native EventSource reconnect or paginated /query</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  );
};
