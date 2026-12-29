import React, { useMemo, useState } from 'react';
import { useReducedMotion } from 'framer-motion';
import {
  AlertTriangle,
  KeyRound,
  Pause,
  Play,
  RotateCcw,
  ShieldAlert,
  SkipBack,
  SkipForward,
} from 'lucide-react';
import {
  WORKER_API_ENDPOINTS,
  WORKER_TOKEN_FAMILIES,
  type WorkerEndpointEntry,
} from '../../../../data/architecture-guide/apis';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  ApiCrossStageLinks,
  ApiSourceRefList,
  MethodBadge,
  VerificationBadge,
} from './ApiSharedPrimitives';

interface WorkerApiExplorerProps {
  selectedItemId?: string | null;
  onSelectItem: (id: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

type WorkerCategoryFilter = 'all' | 'bootstrap-registration' | 'heartbeat' | 'assignment' | 'artifact';

const LIFECYCLE_STEPS = [
  { title: '1. Bootstrap Config', detail: 'Worker loads GRID_BOOTSTRAP_TOKEN (owk_boot_*) and Control Plane URL.', epId: 'wrk-handshake' },
  { title: '2. Initial Handshake', detail: 'WorkerControlPlaneClient.validateBootstrap calls GET /api/v1/grid/handshake.', epId: 'wrk-handshake' },
  { title: '3. Register Incarnation', detail: 'Worker generates UUID workerIncarnationId and calls POST /workers/register.', epId: 'wrk-register' },
  { title: '4. Session Token Issuance', detail: 'Control Plane issues ephemeral owk_sess_* token (SHA-256 stored on ExecutionWorkerEntity).', epId: 'wrk-register' },
  { title: '5. Node Heartbeat (5s)', detail: 'Worker sends POST /workers/{id}/heartbeat; receives drainRequested flag.', epId: 'wrk-heartbeat' },
  { title: '6. Assignment Poll (2s)', detail: 'Worker polls POST /assignments/poll backed by PostgreSQL execution_dispatch_queue SKIP LOCKED.', epId: 'wrk-poll' },
  { title: '7. Ack & Start Handshake', detail: 'Worker calls POST /ack then POST /start to confirm canonical RUNNING state.', epId: 'wrk-ack' },
  { title: '8. Execution & Lease Renewal', detail: 'RemoteExecutionRunner runs Playwright while 5s assignment heartbeats renew Policy A lease.', epId: 'wrk-assignment-heartbeat' },
  { title: '9. Progress & Artifacts', detail: 'Worker posts step progress (/progress) and uploads traces/screenshots (/artifacts with aut_*).', epId: 'wrk-upload-artifact' },
  { title: '10. Complete & Deregister', detail: 'Worker submits final status (/complete) and calls /deregister on graceful shutdown.', epId: 'wrk-complete' },
] as const;

function matchesCategory(ep: WorkerEndpointEntry, cat: WorkerCategoryFilter): boolean {
  if (cat === 'all') return true;
  if (cat === 'bootstrap-registration') {
    return ['wrk-handshake', 'wrk-validate-bootstrap', 'wrk-register', 'wrk-deregister'].includes(ep.id);
  }
  if (cat === 'heartbeat') return ep.id === 'wrk-heartbeat' || ep.id === 'wrk-assignment-heartbeat';
  if (cat === 'artifact') return ep.id === 'wrk-upload-artifact' || ep.id === 'wrk-download-resource';
  return ['wrk-poll', 'wrk-ack', 'wrk-start', 'wrk-reject', 'wrk-progress', 'wrk-complete'].includes(ep.id);
}

export const WorkerApiExplorer: React.FC<WorkerApiExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const prefersReducedMotion = useReducedMotion();
  const [category, setCategory] = useState<WorkerCategoryFilter>('all');
  const [stepIdx, setStepIdx] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);

  const filteredEndpoints = useMemo(
    () => WORKER_API_ENDPOINTS.filter((ep) => matchesCategory(ep, category)),
    [category]
  );

  const activeEndpoint = useMemo(() => {
    if (selectedItemId) {
      return WORKER_API_ENDPOINTS.find((e) => e.id === selectedItemId) ?? filteredEndpoints[0];
    }
    return filteredEndpoints[0];
  }, [selectedItemId, filteredEndpoints]);

  React.useEffect(() => {
    if (!isPlaying || prefersReducedMotion) return;
    const timer = window.setInterval(() => {
      setStepIdx((prev) => {
        if (prev >= LIFECYCLE_STEPS.length - 1) {
          setIsPlaying(false);
          return prev;
        }
        return prev + 1;
      });
    }, 1800);
    return () => window.clearInterval(timer);
  }, [isPlaying, prefersReducedMotion]);

  const currentStep = LIFECYCLE_STEPS[stepIdx];

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-cyan/30 bg-cyan/5 px-4 py-3 text-xs text-foreground">
        <strong className="font-mono text-cyan">Direction: Worker → Control Plane (Outbound HTTPS Only).</strong>{' '}
        Workers never accept inbound connections from the Control Plane and never connect directly to PostgreSQL or RabbitMQ. Cancellation and drain signals piggyback on heartbeat and progress HTTP responses.
      </div>

      {/* Token Taxonomy */}
      <div className="space-y-2.5">
        <div className="flex items-center gap-2">
          <KeyRound className="h-4 w-4 text-amber-700 dark:text-amber-300" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-foreground">
            Worker Authentication Token Taxonomy ({WORKER_TOKEN_FAMILIES.length} Distinct Token Families)
          </h3>
        </div>
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-3">
          {WORKER_TOKEN_FAMILIES.map((tok) => (
            <div key={tok.id} className="rounded-xl border border-border bg-card p-3.5 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <code className="rounded bg-amber-500/15 border border-amber-500/35 px-2 py-0.5 font-mono text-xs font-bold text-amber-700 dark:text-amber-300">
                  {tok.prefix}
                </code>
                <VerificationBadge status={tok.verificationStatus} />
              </div>
              <h4 className="text-xs font-semibold text-foreground">{tok.name}</h4>
              <div className="space-y-1 text-[11px] text-muted-foreground">
                <p><strong className="text-foreground/90">Issuer:</strong> {tok.issuedBy}</p>
                <p><strong className="text-foreground/90">Consumer:</strong> {tok.consumedBy}</p>
                <p><strong className="text-foreground/90">Storage:</strong> {tok.storageAndHashing}</p>
                <p><strong className="text-foreground/90">Lifecycle:</strong> {tok.lifecycleAndExpiry}</p>
                <p><strong className="text-foreground/90">On Failure:</strong> {tok.failureBehavior}</p>
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* Deterministic Worker Lifecycle Flow Player */}
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-semibold text-foreground">Worker Lifecycle Flow (Deterministic Walkthrough)</h3>
            <p className="text-[11px] text-muted-foreground">Step {stepIdx + 1} of {LIFECYCLE_STEPS.length}</p>
          </div>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => { setIsPlaying(false); setStepIdx((s) => Math.max(0, s - 1)); }}
              disabled={stepIdx === 0}
              aria-label="Previous lifecycle step"
              className="rounded-lg border border-border bg-background/80 p-1.5 text-foreground disabled:opacity-40"
            >
              <SkipBack className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => setIsPlaying((p) => !p)}
              aria-label={isPlaying ? 'Pause lifecycle flow' : 'Play lifecycle flow'}
              className="inline-flex items-center gap-1 rounded-lg border border-cyan/40 bg-cyan/15 px-2.5 py-1 font-mono text-[11px] text-cyan"
            >
              {isPlaying ? <Pause className="h-3.5 w-3.5" aria-hidden="true" /> : <Play className="h-3.5 w-3.5" aria-hidden="true" />}
              <span>{isPlaying ? 'Pause' : 'Play'}</span>
            </button>
            <button
              type="button"
              onClick={() => { setIsPlaying(false); setStepIdx((s) => Math.min(LIFECYCLE_STEPS.length - 1, s + 1)); }}
              disabled={stepIdx === LIFECYCLE_STEPS.length - 1}
              aria-label="Next lifecycle step"
              className="rounded-lg border border-border bg-background/80 p-1.5 text-foreground disabled:opacity-40"
            >
              <SkipForward className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => { setIsPlaying(false); setStepIdx(0); }}
              aria-label="Restart lifecycle flow"
              className="rounded-lg border border-border bg-background/80 p-1.5 text-foreground"
            >
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>

        <div className="rounded-lg border border-emerald/30 bg-emerald/5 p-3 flex flex-wrap items-center justify-between gap-2">
          <div>
            <div className="font-mono text-xs font-semibold text-emerald">{currentStep.title}</div>
            <p className="text-xs text-foreground mt-0.5">{currentStep.detail}</p>
          </div>
          <button
            type="button"
            onClick={() => onSelectItem(currentStep.epId)}
            className="rounded border border-emerald/40 bg-emerald/15 px-2.5 py-1 font-mono text-[10px] text-emerald"
          >
            Inspect Endpoint
          </button>
        </div>
      </div>

      {/* Fencing & Stale-Worker Scenario */}
      <div className="rounded-xl border border-amber-500/35 bg-amber-500/5 p-4 space-y-2">
        <div className="flex items-center gap-2">
          <ShieldAlert className="h-4 w-4 text-amber-700 dark:text-amber-300" aria-hidden="true" />
          <h3 className="text-xs font-semibold text-foreground">
            Claim Generation &amp; Policy A Lease Fencing (HTTP 409 Conflict)
          </h3>
        </div>
        <p className="text-xs text-muted-foreground">
          <strong>Scenario:</strong> Worker A receives assignment (<code className="font-mono">claimGeneration=1</code>) → lease expires or recovery reassigns (<code className="font-mono">claimGeneration=2</code>) → Worker A sends stale <code className="font-mono">/ack</code>, <code className="font-mono">/heartbeat</code>, <code className="font-mono">/progress</code>, or <code className="font-mono">/complete</code> → Control Plane rejects with <code className="font-mono">StaleWorkerFencedException</code> (HTTP 409), stopping Worker A from mutating current execution state.
        </p>
      </div>

      {/* 14 Worker Endpoints */}
      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold text-foreground">
            Worker-to-Control-Plane Endpoints ({filteredEndpoints.length} / {WORKER_API_ENDPOINTS.length})
          </h3>
          <div className="flex flex-wrap gap-1.5">
            {(
              [
                ['all', 'All (14)'],
                ['bootstrap-registration', 'Bootstrap & Reg'],
                ['heartbeat', 'Heartbeats'],
                ['assignment', 'Assignments'],
                ['artifact', 'Artifacts & Resources'],
              ] as const
            ).map(([k, label]) => (
              <button
                key={k}
                type="button"
                onClick={() => setCategory(k)}
                className={`rounded-md border px-2 py-1 font-mono text-[10px] ${
                  category === k
                    ? 'border-cyan/40 bg-cyan/15 text-cyan'
                    : 'border-border bg-background/70 text-muted-foreground'
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-5 rounded-xl border border-border bg-card divide-y divide-border/60 max-h-[500px] overflow-y-auto">
            {filteredEndpoints.map((ep) => (
              <button
                key={ep.id}
                type="button"
                onClick={() => onSelectItem(ep.id)}
                className={`w-full text-left px-3.5 py-2.5 ${
                  activeEndpoint?.id === ep.id ? 'bg-cyan/10 border-l-2 border-l-cyan' : 'hover:bg-muted/30'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2 min-w-0">
                    <MethodBadge method={ep.method} />
                    <span className="truncate font-mono text-[11px] text-foreground">{ep.path}</span>
                  </div>
                  <VerificationBadge status={ep.verificationStatus} />
                </div>
                <div className="mt-1 flex items-center justify-between text-[11px] text-muted-foreground">
                  <span>{ep.name}</span>
                  <span className="font-mono text-[10px]">{ep.acceptedTokenFamilyIds.join(', ')}</span>
                </div>
              </button>
            ))}
          </div>

          {activeEndpoint && (
            <div className="lg:col-span-7 rounded-xl border border-border bg-card p-4 space-y-3 text-xs">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border/70 pb-2.5">
                <div className="flex items-center gap-2">
                  <MethodBadge method={activeEndpoint.method} />
                  <code className="font-mono text-foreground">{activeEndpoint.path}</code>
                </div>
                <VerificationBadge status={activeEndpoint.verificationStatus} />
              </div>
              {activeEndpoint.verificationStatus === 'partially-verified' && (
                <div className="flex items-start gap-2 rounded-lg border border-amber-500/35 bg-amber-500/10 p-2.5 text-[11px] text-amber-800 dark:text-amber-200">
                  <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>
                    <strong>Partially Verified:</strong> No direct caller found in WorkerControlPlaneClient; Workers validate bootstrap via GET /api/v1/grid/handshake.
                  </span>
                </div>
              )}
              <p className="text-muted-foreground">{activeEndpoint.purpose}</p>
              <dl className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
                  <dt className="font-mono text-[10px] uppercase text-muted-foreground">Direction</dt>
                  <dd className="mt-0.5 font-mono text-cyan">{activeEndpoint.direction}</dd>
                </div>
                <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
                  <dt className="font-mono text-[10px] uppercase text-muted-foreground">Worker Client Method</dt>
                  <dd className="mt-0.5 font-mono text-foreground">{activeEndpoint.workerClientMethod}</dd>
                </div>
                <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
                  <dt className="font-mono text-[10px] uppercase text-muted-foreground">Request Contract</dt>
                  <dd className="mt-0.5 font-mono text-foreground">{activeEndpoint.requestContract}</dd>
                </div>
                <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
                  <dt className="font-mono text-[10px] uppercase text-muted-foreground">Response Contract</dt>
                  <dd className="mt-0.5 font-mono text-foreground">{activeEndpoint.responseContract}</dd>
                </div>
              </dl>
              <div className="rounded-lg border border-border/70 bg-background/50 p-2.5 space-y-1">
                <div className="font-mono text-[10px] uppercase text-muted-foreground">Fencing &amp; Retry/Timeout</div>
                <p>{activeEndpoint.fencingBehavior}</p>
                <p className="text-muted-foreground">{activeEndpoint.retryAndTimeout}</p>
              </div>
              <ApiSourceRefList
                refs={[activeEndpoint.controllerSourceRef, activeEndpoint.workerClientSourceRef, ...activeEndpoint.testRefs]}
              />
              <ApiCrossStageLinks
                links={activeEndpoint.crossStageLinks}
                onOpenStage={onOpenStage}
                onOpenArchitectureComponent={onOpenArchitectureComponent}
                onOpenDecisions={onOpenDecisions}
                onOpenTroubleshooting={onOpenTroubleshooting}
              />
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
