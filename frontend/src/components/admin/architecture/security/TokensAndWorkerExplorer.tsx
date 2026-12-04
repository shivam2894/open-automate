import React from 'react';
import { Cpu, Key } from 'lucide-react';
import type {
  ApiTokenDefinition,
  Stage4SubSectionId,
  Stage6SubSectionId,
  WorkerCredentialDefinition,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface TokensAndWorkerExplorerProps {
  apiTokens: readonly ApiTokenDefinition[];
  workerDefs: readonly WorkerCredentialDefinition[];
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
  onOpenStage6: (sub: Stage6SubSectionId, itemId?: string | null) => void;
}

export const TokensAndWorkerExplorer: React.FC<TokensAndWorkerExplorerProps> = ({
  apiTokens,
  workerDefs,
  onOpenStage4,
  onOpenStage6,
}) => {
  return (
    <div className="space-y-6" data-testid="stage7-tokens-worker-explorer">
      {/* API Tokens (oat_*) */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
            <Key className="h-4 w-4 text-amber-400" />
            API &amp; Service Account Tokens (`oat_*` Family)
          </div>
          <button
            type="button"
            onClick={() => onOpenStage6('schema', 'api_tokens')}
            className="rounded-lg border border-sky-500/40 bg-sky-500/10 px-2.5 py-1 text-xs text-sky-300 hover:bg-sky-500/20"
          >
            Inspect `api_tokens` Table
          </button>
        </div>
        <div className="grid gap-4 lg:grid-cols-2">
          {apiTokens.map((t) => (
            <div
              key={t.id}
              className="rounded-lg border border-slate-800 bg-slate-950/60 p-3.5 space-y-2 text-xs"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-slate-100">{t.family}</span>
                <span className="rounded bg-emerald-500/15 px-2 py-0.5 text-[10px] text-emerald-300">
                  {t.status}
                </span>
              </div>
              <div className="font-mono text-amber-300">{t.prefixPattern}</div>
              <div className="text-slate-300">Entropy: {t.entropyAndFormat}</div>
              <div className="text-slate-300">Storage: {t.storageHashing}</div>
              <div className="text-slate-300">Verification: {t.verificationMethod}</div>
              <div className="text-slate-400">Scope Rules: {t.privilegeAndScopeRules}</div>
              <div className="text-slate-400">Rotation: {t.rotationAndRevocation}</div>
              <SourceRefList refs={t.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Worker Auth & Fencing (owk_*) */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
            <Cpu className="h-4 w-4 text-sky-400" />
            Worker Authentication (`owk_*`) &amp; `claimGeneration` Fencing
          </div>
          <button
            type="button"
            onClick={() => onOpenStage4('sequences', null)}
            className="rounded-lg border border-indigo-500/40 bg-indigo-500/10 px-2.5 py-1 text-xs text-indigo-300 hover:bg-indigo-500/20"
          >
            Open Stage 4 Worker Dispatch Sequence
          </button>
        </div>
        <p className="text-xs text-slate-300">
          Workers run with `WebApplicationType.NONE` (zero inbound listening ports) and no direct
          PostgreSQL, Redis, or RabbitMQ runtime access. All worker calls are outbound HTTP/HTTPS
          carrying `owk_*` / `aut_*` tokens and `X-Worker-Id`.
        </p>
        <div className="space-y-3">
          {workerDefs.map((w) => (
            <div
              key={w.id}
              className="rounded-lg border border-slate-800 bg-slate-950/60 p-3.5 space-y-2 text-xs"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-sky-300">{w.phase}</span>
                <span className="font-mono text-amber-300">{w.credentialType}</span>
              </div>
              <div className="text-slate-300">Transport: {w.headerOrTransport}</div>
              <div className="text-slate-300">Validation: {w.validationService}</div>
              <div className="text-emerald-300/90">Fencing: {w.fencingOrReplayGuard}</div>
              <SourceRefList refs={w.sourceRefs} />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
