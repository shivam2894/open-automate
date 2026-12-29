import React from 'react';
import { Globe } from 'lucide-react';
import type { BrowserSecurityExemption } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface BrowserSecurityExplorerProps {
  exemptions: readonly BrowserSecurityExemption[];
}

export const BrowserSecurityExplorer: React.FC<BrowserSecurityExplorerProps> = ({ exemptions }) => {
  return (
    <div className="space-y-6" data-testid="stage7-browser-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-2">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <Globe className="h-4 w-4 text-sky-400" />
          CSRF, CORS &amp; WebSocket / STOMP Browser Security
        </div>
        <p className="text-xs text-foreground/85 leading-relaxed">
          CSRF (`XSRF-TOKEN` cookie + `X-XSRF-TOKEN` header) protects stateful `JSESSIONID` browser
          sessions against cross-site state changes. CORS only relaxes browser same-origin reads for
          configured origins and never provides authentication or authorization.
        </p>
      </div>

      <div className="space-y-3">
        {exemptions.map((item) => (
          <div
            key={item.id}
            className="rounded-xl border border-border bg-card/85 p-4 space-y-2 text-xs"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="rounded bg-indigo-500/15 px-2 py-0.5 font-mono text-indigo-700 dark:text-indigo-300">
                {item.mechanism}
              </span>
              <span className="rounded-full border border-border bg-surface-raised px-2.5 py-0.5 text-[11px] text-foreground">
                {item.status}
              </span>
            </div>
            <div className="font-mono text-amber-700 dark:text-amber-300">{item.pattern}</div>
            <div className="text-foreground/85">Reason: {item.reason}</div>
            <div className="text-emerald-700 dark:text-emerald-300/90">
              Compensating Controls: {item.compensatingControls}
            </div>
            <SourceRefList refs={[item.sourceRef]} />
          </div>
        ))}
      </div>
    </div>
  );
};
