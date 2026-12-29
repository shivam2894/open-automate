import React, { Suspense } from 'react';
import { ShieldAlert } from 'lucide-react';
import {
  FRONTEND_AUTH_SECURITY,
  FRONTEND_DATA_FLOWS,
  FRONTEND_DIAGRAMS,
  STAGE16_FRONTEND_API_MODULES,
} from '../../../../data/architecture-guide';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { CrossStageLinkPills, EvidenceBadge, FindingsCalloutList, type FrontendOpenStageFn } from './FrontendSharedPrimitives';

import { createRetryableLazy } from '../retryableLazy';
import { SourceRefList } from '../SourceRefList';

const graphLazy = createRetryableLazy(() => import('./FrontendArchitectureGraph'));
const FrontendArchitectureGraph = graphLazy.Component;

export const FrontendSecurityApiView: React.FC<{ onOpenStage?: FrontendOpenStageFn }> = ({ onOpenStage }) => {
  const requestDiagram = FRONTEND_DIAGRAMS[1];

  return (
    <div className="space-y-6" data-testid="frontend-security-api-view">
      {/* Guard Boundary Notice */}
      <div className="rounded-xl border border-cyan-500/35 bg-cyan-500/10 p-4 flex items-start gap-3">
        <ShieldAlert className="h-5 w-5 text-cyan-700 dark:text-cyan-300 shrink-0 mt-0.5" aria-hidden="true" />
        <div className="space-y-1 text-xs">
          <p className="font-semibold text-foreground">
            Frontend Route Guards Are UX-Only — Backend &amp; Nginx Enforce Security
          </p>
          <p className="text-muted-foreground leading-relaxed">
            <code className="font-mono text-cyan-800 dark:text-cyan-200">ProtectedRoute</code>,{' '}
            <code className="font-mono text-cyan-800 dark:text-cyan-200">AdminRoute</code>, and{' '}
            <code className="font-mono text-cyan-800 dark:text-cyan-200">DevAdminRoute</code> control UI navigation only. Real
            authentication and authorization are enforced by Spring Security filter chains,{' '}
            <code className="font-mono text-cyan-800 dark:text-cyan-200">@PreAuthorize</code>, and Nginx{' '}
            <code className="font-mono text-cyan-800 dark:text-cyan-200">auth_request /api/v1/auth/verify-dev-admin</code>.
          </p>
        </div>
      </div>

      {/* Request Lifecycle Diagram */}
      <ChunkErrorBoundary sectionLabel="Request Lifecycle & CSRF Diagram" onRetry={graphLazy.reset}>
        <Suspense
          fallback={
            <div className="rounded-xl border border-border/70 bg-card p-6 text-center text-xs font-mono text-muted-foreground">
              Loading Request Lifecycle Diagram...
            </div>
          }
        >
          <FrontendArchitectureGraph diagram={requestDiagram} />
        </Suspense>
      </ChunkErrorBoundary>

      {/* Auth & CSRF Mechanisms */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Authentication, Cookies &amp; CSRF Integration ({FRONTEND_AUTH_SECURITY.length})
        </h3>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {FRONTEND_AUTH_SECURITY.map((item) => (
            <div
              key={item.id}
              className="rounded-xl border border-border/80 bg-card p-4 space-y-2"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h4 className="text-xs font-semibold text-foreground">{item.title}</h4>
                <EvidenceBadge status={item.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                {item.plainLanguageExplanation}
              </p>
              <p className="text-[11px] text-cyan-800 dark:text-cyan-200/90">
                <strong>Frontend:</strong> {item.frontendMechanism}
              </p>
              <p className="text-[11px] text-emerald-800 dark:text-emerald-200/90">
                <strong>Backend Authority:</strong> {item.backendAuthorityBoundary}
              </p>
              <SourceRefList refs={item.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* API Modules */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          API Client &amp; Admin Domain Modules ({STAGE16_FRONTEND_API_MODULES.length})
        </h3>
        <div className="space-y-2.5">
          {STAGE16_FRONTEND_API_MODULES.map((mod) => (
            <div
              key={mod.id}
              className="rounded-xl border border-border/80 bg-card p-4 space-y-2"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <span className="font-mono text-xs font-semibold text-cyan-700 dark:text-cyan-300">{mod.filePath}</span>
                  <span className="ml-2 font-mono text-[11px] text-muted-foreground">
                    ({mod.lineCount} lines)
                  </span>
                </div>
                <div className="flex items-center gap-2">
                  <span
                    className={`rounded-full border px-2 py-0.5 font-mono text-[10px] ${
                      mod.usesHandleResponse
                        ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                        : 'border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200'
                    }`}
                  >
                    {mod.usesHandleResponse ? 'Uses handleResponse' : 'Bypasses handleResponse (F16A-02)'}
                  </span>
                  <EvidenceBadge status={mod.evidenceStatus} />
                </div>
              </div>
              <p className="text-xs text-foreground font-mono">{mod.exportedSurface}</p>
              <p className="text-xs text-muted-foreground">{mod.errorNormalization}</p>
              <SourceRefList refs={mod.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* 3 End-to-End Traced Flows */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          End-to-End Traced Frontend Data Flows ({FRONTEND_DATA_FLOWS.length})
        </h3>
        <div className="space-y-3">
          {FRONTEND_DATA_FLOWS.map((flow) => (
            <div key={flow.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h4 className="text-xs font-semibold text-foreground">{flow.title}</h4>
                <EvidenceBadge status={flow.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground">{flow.plainLanguageSummary}</p>
              <ol className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs">
                {flow.steps.map((s) => (
                  <li
                    key={s.order}
                    className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5 space-y-0.5"
                  >
                    <div className="font-mono text-[10px] uppercase tracking-wider text-cyan-700 dark:text-cyan-300">
                      {s.order}. {s.stage}
                    </div>
                    <div className="font-semibold text-foreground">{s.actorOrSymbol}</div>
                    <div className="text-muted-foreground">{s.detail}</div>
                  </li>
                ))}
              </ol>
              <SourceRefList refs={flow.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      <FindingsCalloutList findingIds={['F16A-01', 'F16A-02']} />
      <CrossStageLinkPills
        entityIds={['auth-sec-session-csrf-init', 'auth-sec-guards-ux-only', 'route-settings-tokens', 'api-mod-client']}
        onOpenStage={onOpenStage}
      />
    </div>
  );
};
