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
            className="rounded-xl border border-border bg-card/85 p-4 space-y-2.5"
          >
            <div className="flex items-center justify-between gap-2">
              <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-foreground">
                <KeyRound className="h-4 w-4 text-sky-400" />
                {m.name}
              </span>
              <span className="rounded-full border border-emerald-500/40 bg-emerald-500/10 px-2 py-0.5 text-[11px] text-emerald-700 dark:text-emerald-300">
                {m.status}
              </span>
            </div>
            <div className="text-xs font-mono text-amber-700 dark:text-amber-300">{m.tokenOrCookieFormat}</div>
            <div className="text-xs text-foreground/85">{m.storageOrValidation}</div>
            <div className="text-xs text-muted-foreground">Expiration: {m.expirationPolicy}</div>
            <SourceRefList refs={m.sourceRefs} />
          </div>
        ))}
      </div>

      {/* Stateful Login Lifecycle */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <Lock className="h-4 w-4 text-emerald-400" />
          Stateful Authentication &amp; Session Lifecycle (No JWT Application Auth)
        </div>
        <ol className="space-y-2">
          {flowSteps.map((step) => (
            <li
              key={step.stepNumber}
              className="rounded-lg border border-border bg-surface/80 p-3 space-y-1.5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                <span className="font-semibold text-sky-700 dark:text-sky-300">
                  Step {step.stepNumber}: {step.actor} → {step.target}
                </span>
                <span className="font-mono text-muted-foreground">{step.endpointOrFilter}</span>
              </div>
              <div className="text-xs text-foreground">{step.action}</div>
              <div className="text-xs text-emerald-700 dark:text-emerald-300/90">Check: {step.securityCheck}</div>
              <SourceRefList refs={[step.sourceRef]} />
            </li>
          ))}
        </ol>
      </div>

      {/* Session & Cookie Inspector */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-4">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <Cookie className="h-4 w-4 text-amber-400" />
          Session Policy &amp; Cookie Security Flags
        </div>
        <dl className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3 text-xs">
          <div className="rounded-lg bg-surface/80 p-2.5">
            <dt className="text-muted-foreground">Session Policy</dt>
            <dd className="mt-0.5 text-foreground">{SESSION_CONFIG.policy}</dd>
          </div>
          <div className="rounded-lg bg-surface/80 p-2.5">
            <dt className="text-muted-foreground">Idle / Max Lifetime</dt>
            <dd className="mt-0.5 text-foreground">
              {SESSION_CONFIG.idleTimeout} • {SESSION_CONFIG.absoluteMaxLifetime}
            </dd>
          </div>
          <div className="rounded-lg bg-surface/80 p-2.5">
            <dt className="text-muted-foreground">Fail-Closed Revocation</dt>
            <dd className="mt-0.5 text-amber-700 dark:text-amber-300">{SESSION_CONFIG.failClosedBehavior}</dd>
          </div>
        </dl>

        <div className="overflow-x-auto rounded-lg border border-border">
          <table className="w-full text-left text-xs">
            <thead className="bg-surface/80 text-muted-foreground">
              <tr>
                <th className="px-3 py-2">Cookie</th>
                <th className="px-3 py-2">HttpOnly</th>
                <th className="px-3 py-2">Secure</th>
                <th className="px-3 py-2">SameSite</th>
                <th className="px-3 py-2">Path</th>
                <th className="px-3 py-2">Notes</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {COOKIE_CONFIGS.map((c) => (
                <tr key={c.name}>
                  <td className="px-3 py-2 font-mono text-sky-700 dark:text-sky-300">{c.name}</td>
                  <td className="px-3 py-2 font-mono text-foreground">{c.httpOnly}</td>
                  <td className="px-3 py-2 text-amber-700 dark:text-amber-300">{c.secure}</td>
                  <td className="px-3 py-2 font-mono text-foreground">{c.sameSite}</td>
                  <td className="px-3 py-2 font-mono text-foreground/85">{c.path}</td>
                  <td className="px-3 py-2 text-muted-foreground">{c.notes}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
