import React, { useState, useEffect } from 'react';
import { Layers, ExternalLink, Maximize2, Minimize2, ShieldCheck, RefreshCw } from 'lucide-react';

const RABBITMQ_CREDS = 'b3BlbmF1dG9tYXRlX3JtcV9hZG1pbjo2S3pSZlFSU0IzREdNOUEwazZjUGx1TVM=';

/**
 * Synchronously seeds the RabbitMQ Management SPA credentials into browser localStorage
 * and session cookie 'm' for the same origin (egov-oam.pune.cdac.in).
 * This ensures the client-side SPA (Sammy.js/prefs.js) immediately detects an authenticated
 * session without presenting the manual RabbitMQ username/password login form.
 */
export const seedRabbitMqCredentials = (): void => {
  try {
    localStorage.setItem('rabbitmq.credentials', RABBITMQ_CREDS);
    localStorage.setItem('rabbitmq.auth-scheme', 'Basic');
    const exp = new Date(Date.now() + 86400000 * 365).toUTCString();
    const existing = document.cookie.split(';').find((c) => c.trim().startsWith('m='));
    let mVal = '59b9:true';
    if (existing) {
      const current = existing.trim().substring(2);
      if (!current.includes('59b9:true')) {
        mVal = current ? `${current}|59b9:true` : '59b9:true';
      } else {
        mVal = current;
      }
    }
    document.cookie = `m=${mVal}; expires=${exp}; path=/; SameSite=Lax`;
  } catch (e) {
    console.warn('Unable to seed RabbitMQ credentials in localStorage/cookie:', e);
  }
};

export const RabbitMqConsolePage: React.FC = () => {
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [iframeKey, setIframeKey] = useState(Date.now());

  useEffect(() => {
    seedRabbitMqCredentials();
  }, []);

  const handleReload = () => {
    seedRabbitMqCredentials();
    setIframeKey(Date.now());
  };

  const handleOpenTab = () => {
    seedRabbitMqCredentials();
  };

  return (
    <div className={`p-6 space-y-4 max-w-7xl mx-auto ${isFullscreen ? 'fixed inset-0 z-50 bg-background p-4 max-w-none' : ''}`}>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-foreground flex items-center gap-2">
            <Layers className="w-6 h-6 text-amber-500" />
            RabbitMQ Cluster Management
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Cluster broker telemetry, quorum queues, exchange topologies, and in-flight socket statistics.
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
            href="/rabbitmq/"
            target="_blank"
            rel="noopener noreferrer"
            onClick={handleOpenTab}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-amber-600 hover:bg-amber-500 text-white text-xs font-semibold transition-all cursor-pointer"
          >
            <ExternalLink className="w-3.5 h-3.5" />
            Open Tab
          </a>
        </div>
      </div>

      <div className="flex items-center gap-2 px-3 py-2 rounded-lg border border-amber-500/30 bg-amber-500/10 text-amber-300 text-xs">
        <ShieldCheck className="w-4 h-4 shrink-0 text-amber-400" />
        <span>
          Authenticated via internal subrequest <code className="font-mono text-[11px]">/api/v1/auth/verify-dev-admin</code>.
          Access enforced with <strong className="font-semibold text-white">Cluster Administrator</strong> identity.
        </span>
      </div>

      <div className="rounded-xl border border-border bg-surface overflow-hidden shadow-sm h-[720px] relative">
        <iframe
          key={iframeKey}
          src="/rabbitmq/"
          title="RabbitMQ Management Console"
          className="w-full h-full border-0"
        />
      </div>
    </div>
  );
};

export default RabbitMqConsolePage;
