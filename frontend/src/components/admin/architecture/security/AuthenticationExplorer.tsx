import React from 'react';
import { Cookie, KeyRound, Lock } from 'lucide-react';
import {
  COOKIE_CONFIGS,
  SESSION_CONFIG,
  type AuthenticationFlowStep,
  type AuthenticationMechanism,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface AuthenticationExplorerProps {
  mechanisms: readonly AuthenticationMechanism[];
  flowSteps: readonly AuthenticationFlowStep[];
}

export const AuthenticationExplorer: React.FC<AuthenticationExplorerProps> = ({
  mechanisms,
  flowSteps,
}) => {
  return (
    <div className="space-y-6" data-testid="stage7-authentication-explorer">
      {/* Auth Mechanisms */}
      <div className="grid gap-4 lg:grid-cols-2">
        {mechanisms.map((m) => (
          <div
            key={m.id}
            className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-2.5"
          >
            <div className="flex items-center justify-between gap-2">
              <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-slate-100">
                <KeyRound className="h-4 w-4 text-sky-400" />
                {m.name}
              </span>
              <span className="rounded-full border border-emerald-500/40 bg-emerald-500/10 px-2 py-0.5 text-[11px] text-emerald-300">
                {m.status}
              </span>
            </div>
            <div className="text-xs font-mono text-amber-300">{m.tokenOrCookieFormat}</div>
            <div className="text-xs text-slate-300">{m.storageOrValidation}</div>
            <div className="text-xs text-slate-400">Expiration: {m.expirationPolicy}</div>
            <SourceRefList refs={m.sourceRefs} />
          </div>
        ))}
      </div>

      {/* Stateful Login Lifecycle */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
          <Lock className="h-4 w-4 text-emerald-400" />
          Stateful Authentication &amp; Session Lifecycle (No JWT Application Auth)
        </div>
        <ol className="space-y-2">
          {flowSteps.map((step) => (
            <li
              key={step.stepNumber}
              className="rounded-lg border border-slate-800 bg-slate-950/60 p-3 space-y-1.5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                <span className="font-semibold text-sky-300">
                  Step {step.stepNumber}: {step.actor} → {step.target}
                </span>
                <span className="font-mono text-slate-400">{step.endpointOrFilter}</span>
              </div>
              <div className="text-xs text-slate-200">{step.action}</div>
              <div className="text-xs text-emerald-300/90">Check: {step.securityCheck}</div>
              <SourceRefList refs={[step.sourceRef]} />
            </li>
          ))}
        </ol>
      </div>

      {/* Session & Cookie Inspector */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-4">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
          <Cookie className="h-4 w-4 text-amber-400" />
          Session Policy &amp; Cookie Security Flags
        </div>
        <dl className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3 text-xs">
          <div className="rounded-lg bg-slate-950/60 p-2.5">
            <dt className="text-slate-400">Session Policy</dt>
            <dd className="mt-0.5 text-slate-200">{SESSION_CONFIG.policy}</dd>
          </div>
          <div className="rounded-lg bg-slate-950/60 p-2.5">
            <dt className="text-slate-400">Idle / Max Lifetime</dt>
            <dd className="mt-0.5 text-slate-200">
              {SESSION_CONFIG.idleTimeout} • {SESSION_CONFIG.absoluteMaxLifetime}
            </dd>
          </div>
          <div className="rounded-lg bg-slate-950/60 p-2.5">
            <dt className="text-slate-400">Fail-Closed Revocation</dt>
            <dd className="mt-0.5 text-amber-300">{SESSION_CONFIG.failClosedBehavior}</dd>
          </div>
        </dl>

        <div className="overflow-x-auto rounded-lg border border-slate-800">
          <table className="w-full text-left text-xs">
            <thead className="bg-slate-950/80 text-slate-400">
              <tr>
                <th className="px-3 py-2">Cookie</th>
                <th className="px-3 py-2">HttpOnly</th>
                <th className="px-3 py-2">Secure</th>
                <th className="px-3 py-2">SameSite</th>
                <th className="px-3 py-2">Path</th>
                <th className="px-3 py-2">Notes</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800">
              {COOKIE_CONFIGS.map((c) => (
                <tr key={c.name}>
                  <td className="px-3 py-2 font-mono text-sky-300">{c.name}</td>
                  <td className="px-3 py-2 font-mono text-slate-200">{c.httpOnly}</td>
                  <td className="px-3 py-2 text-amber-300">{c.secure}</td>
                  <td className="px-3 py-2 font-mono text-slate-200">{c.sameSite}</td>
                  <td className="px-3 py-2 font-mono text-slate-300">{c.path}</td>
                  <td className="px-3 py-2 text-slate-400">{c.notes}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
