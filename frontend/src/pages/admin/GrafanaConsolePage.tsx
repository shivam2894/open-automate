import React, { useState } from 'react';
import { LineChart, ExternalLink, Maximize2, Minimize2, ShieldCheck, RefreshCw } from 'lucide-react';

export const GrafanaConsolePage: React.FC = () => {
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [iframeKey, setIframeKey] = useState(Date.now());

  const handleReload = () => {
    setIframeKey(Date.now());
  };

  return (
    <div className={`p-6 space-y-4 max-w-7xl mx-auto ${isFullscreen ? 'fixed inset-0 z-50 bg-background p-4 max-w-none' : ''}`}>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-foreground flex items-center gap-2">
            <LineChart className="w-6 h-6 text-indigo-400" />
            Grafana Operational Console
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Least-privilege operational telemetry (Editor role) verified via Control Plane subrequest.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            onClick={handleReload}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-border bg-surface hover:bg-surface-raised text-xs font-medium text-foreground transition-all cursor-pointer"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Reload
          </button>
          <button
            onClick={() => setIsFullscreen(!isFullscreen)}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-border bg-surface hover:bg-surface-raised text-xs font-medium text-foreground transition-all cursor-pointer"
          >
            {isFullscreen ? <Minimize2 className="w-3.5 h-3.5" /> : <Maximize2 className="w-3.5 h-3.5" />}
            {isFullscreen ? 'Exit Fullscreen' : 'Fullscreen'}
          </button>
          <a
            href="/grafana/"
            target="_blank"
            rel="noopener noreferrer"
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold transition-all cursor-pointer"
          >
            <ExternalLink className="w-3.5 h-3.5" />
            Open Tab
          </a>
        </div>
      </div>

      <div className="flex items-center gap-2 px-3 py-2 rounded-lg border border-indigo-500/30 bg-indigo-500/10 text-indigo-300 text-xs">
        <ShieldCheck className="w-4 h-4 shrink-0 text-indigo-400" />
        <span>
          Authenticated via internal subrequest <code className="font-mono text-[11px]">/api/v1/auth/verify-dev-admin</code>.
          Access enforced with least-privilege <strong className="font-semibold text-white">Editor</strong> role.
        </span>
      </div>

      <div className="rounded-xl border border-border bg-surface overflow-hidden shadow-sm h-[720px] relative">
        <iframe
          key={iframeKey}
          src="/grafana/"
          title="Grafana Operational Console"
          className="w-full h-full border-0"
          sandbox="allow-same-origin allow-scripts allow-popups allow-forms allow-modals allow-downloads"
        />
      </div>
    </div>
  );
};

export default GrafanaConsolePage;

