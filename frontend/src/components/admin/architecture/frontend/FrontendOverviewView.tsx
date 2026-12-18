import React from 'react';
import { ExternalLink, FolderTree, Layers } from 'lucide-react';
import {
  FRONTEND_APPLICATIONS,
  FRONTEND_SOURCE_DIRECTORIES,
} from '../../../../data/architecture-guide';
import { CrossStageLinkPills, EvidenceBadge, type FrontendOpenStageFn } from './FrontendSharedPrimitives';

const OFFICIAL_TECH_DOCS = [
  { label: 'React 18 Docs', url: 'https://react.dev/' },
  { label: 'TypeScript Handbook', url: 'https://www.typescriptlang.org/docs/' },
  { label: 'React Router v6', url: 'https://reactrouter.com/en/6.28.0' },
  { label: 'Tailwind CSS v3', url: 'https://v3.tailwindcss.com/docs' },
  { label: 'Vite 5 Guide', url: 'https://vite.dev/guide/' },
  { label: 'Vitest Docs', url: 'https://vitest.dev/guide/' },
] as const;

import { SourceRefList } from '../SourceRefList';

export const FrontendOverviewView: React.FC<{ onOpenStage?: FrontendOpenStageFn }> = ({ onOpenStage }) => {
  return (
    <div className="space-y-6" data-testid="frontend-overview-view">
      {/* Beginner-Friendly Introduction */}
      <div className="rounded-xl border border-border/80 bg-card p-5 space-y-4">
        <div className="space-y-1">
          <p className="text-[11px] font-mono uppercase tracking-wider text-primary">
            Plain-Language Orientation
          </p>
          <h3 className="text-base font-semibold text-foreground">
            What Is the OpenAutomate Frontend &amp; How Does It Fit In?
          </h3>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3.5 space-y-1">
            <p className="font-semibold text-foreground">What does the frontend own?</p>
            <p className="text-muted-foreground leading-relaxed">
              The browser Single-Page Application (<code className="font-mono text-cyan-700 dark:text-cyan-300">frontend/</code>) renders
              test authoring editors, project workspaces, execution timelines, admin governance tables, and this
              Architecture Guide.
            </p>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3.5 space-y-1">
            <p className="font-semibold text-foreground">What belongs to the backend?</p>
            <p className="text-muted-foreground leading-relaxed">
              Authentication enforcement, PostgreSQL persistence, Redis state, RabbitMQ outbox messaging, and
              Playwright browser execution belong to the Spring Boot Control Plane and standalone Grid Workers.
            </p>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3.5 space-y-1">
            <p className="font-semibold text-foreground">How do they communicate?</p>
            <p className="text-muted-foreground leading-relaxed">
              Same-origin REST calls under <code className="font-mono text-cyan-700 dark:text-cyan-300">/api/v1/*</code>, STOMP over
              WebSocket at <code className="font-mono text-cyan-700 dark:text-cyan-300">/ws/executions</code> (with 800 ms polling fallback),
              and Server-Sent Events (SSE) for admin logs.
            </p>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3.5 space-y-1">
            <p className="font-semibold text-foreground">Where should a developer start?</p>
            <p className="text-muted-foreground leading-relaxed">
              Check <code className="font-mono text-cyan-700 dark:text-cyan-300">frontend/src/App.tsx</code> for routes,{' '}
              <code className="font-mono text-cyan-700 dark:text-cyan-300">src/api/client.ts</code> for APIs,{' '}
              <code className="font-mono text-cyan-700 dark:text-cyan-300">src/styles/design-system.tsx</code> for styling, and the 16
              Developer Workflows tab.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2 pt-1">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground mr-1">
            Prerequisites:
          </span>
          {OFFICIAL_TECH_DOCS.map((doc) => (
            <a
              key={doc.label}
              href={doc.url}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-[var(--surface-card-muted)] px-2.5 py-1 text-[11px] font-medium text-cyan-800 dark:text-cyan-200 hover:border-cyan-400/60"
            >
              <span>{doc.label}</span>
              <ExternalLink className="h-3 w-3" aria-hidden="true" />
            </a>
          ))}
        </div>
      </div>

      {/* Applications Distinction */}
      <div className="space-y-3">
        <div className="flex items-center gap-2">
          <Layers className="h-4 w-4 text-primary" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-foreground">
            Frontend Applications &amp; Explicit Boundaries ({FRONTEND_APPLICATIONS.length})
          </h3>
        </div>
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {FRONTEND_APPLICATIONS.map((app) => (
            <div
              key={app.id}
              data-testid={`frontend-app-${app.id}`}
              className="rounded-xl border border-border/80 bg-card p-4 space-y-3"
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <h4 className="text-sm font-semibold text-foreground">{app.name}</h4>
                  <p className="font-mono text-[11px] text-cyan-700 dark:text-cyan-300">
                    {app.rootDirectory}
                    {app.packageName ? ` · ${app.packageName}@${app.packageVersion}` : ''}
                  </p>
                </div>
                <EvidenceBadge status={app.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">{app.plainLanguageSummary}</p>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-[11px] rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
                <div>
                  <span className="text-muted-foreground">Framework: </span>
                  <span className="text-foreground">{app.framework}</span>
                </div>
                <div>
                  <span className="text-muted-foreground">Build: </span>
                  <span className="text-foreground">{app.buildTool}</span>
                </div>
              </div>
              {app.absenceOrHistoricalNote ? (
                <p className="text-[11px] text-rose-800 dark:text-rose-200/90 rounded-lg border border-rose-500/30 bg-rose-500/10 px-2.5 py-1.5">
                  {app.absenceOrHistoricalNote}
                </p>
              ) : null}
              {app.sourceRefs.length > 0 ? <SourceRefList refs={app.sourceRefs} /> : null}
            </div>
          ))}
        </div>
      </div>

      {/* Source Directory Map */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <FolderTree className="h-4 w-4 text-primary" aria-hidden="true" />
            <h3 className="text-sm font-semibold text-foreground">
              Source Directory Map (frontend/src/ — 472 files across 64 directories)
            </h3>
          </div>
          <span className="font-mono text-[11px] text-muted-foreground">
            File counts are NOT component counts
          </span>
        </div>

        <div
          className="overflow-x-auto rounded-md focus:outline-none focus-visible:ring-2 focus-visible:ring-primary/50"
          tabIndex={0}
          role="region"
          aria-label="Source Directory Map table"
        >
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-border/80 text-[11px] uppercase tracking-wider text-muted-foreground">
                <th className="py-2 pr-3">Directory</th>
                <th className="py-2 pr-3">Files</th>
                <th className="py-2 pr-3">Counting Definition</th>
                <th className="py-2">Responsibility</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/50">
              {FRONTEND_SOURCE_DIRECTORIES.map((dir) => (
                <tr key={dir.id} className="align-top">
                  <td className="py-2.5 pr-3 font-mono text-cyan-700 dark:text-cyan-300 whitespace-nowrap">{dir.path}</td>
                  <td className="py-2.5 pr-3 font-mono font-semibold text-foreground">{dir.fileCount}</td>
                  <td className="py-2.5 pr-3 text-muted-foreground">{dir.countDefinition}</td>
                  <td className="py-2.5 text-muted-foreground">{dir.responsibility}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <CrossStageLinkPills
        entityIds={['app-openautomate-web-spa', 'app-chrome-mv3-extension']}
        onOpenStage={onOpenStage}
      />
    </div>
  );
};
