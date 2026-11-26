import React, { useState, useEffect } from 'react';
import { Box, ExternalLink, Maximize2, Minimize2, RefreshCw, Loader2 } from 'lucide-react';

export const PortainerConsolePage: React.FC = () => {
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [iframeKey, setIframeKey] = useState(Date.now());
  const [isAuthenticating, setIsAuthenticating] = useState(true);

  const authenticateAndLoad = async () => {
    setIsAuthenticating(true);
    try {
      // Auto-authenticate dev_admin session with Portainer API to establish auth cookie/token
      const resp = await fetch('/portainer/api/auth', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ Username: 'dev_admin', Password: 'OpenAutomate@Portainer2026' }),
      });
      if (!resp.ok) {
        await fetch('/portainer/api/auth', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ Username: 'admin', Password: 'OpenAutomate@Portainer2026' }),
        });
      }
    } catch (e) {
      console.warn('Portainer auto-login warning:', e);
    } finally {
      setIsAuthenticating(false);
      setIframeKey(Date.now());
    }
  };

  useEffect(() => {
    authenticateAndLoad();
  }, []);

  const handleReload = () => {
    authenticateAndLoad();
  };

  return (
    <div className={`p-6 space-y-4 max-w-7xl mx-auto ${isFullscreen ? 'fixed inset-0 z-50 bg-background p-4 max-w-none' : ''}`}>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-foreground flex items-center gap-2">
            <Box className="w-6 h-6 text-sky-400" />
            Docker Fleet Management (Portainer)
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Visual container orchestration & infrastructure operations: monitor container health, inspect live stdout/stderr streams, view CPU/RAM utilization, and manage Docker lifecycle states across all OpenAutomate microservices.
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
            href="/portainer/#!/1/docker/containers"
            target="_blank"
            rel="noopener noreferrer"
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-sky-600 hover:bg-sky-500 text-white text-xs font-semibold transition-all cursor-pointer"
          >
            <ExternalLink className="w-3.5 h-3.5" />
            Open Tab
          </a>
        </div>
      </div>

      <div className="rounded-xl border border-border bg-surface overflow-hidden shadow-sm h-[750px] relative">
        {isAuthenticating && (
          <div className="absolute inset-0 bg-surface/90 backdrop-blur-sm z-10 flex flex-col items-center justify-center gap-3">
            <Loader2 className="w-8 h-8 text-sky-400 animate-spin" />
            <p className="text-sm font-medium text-foreground">
              Authenticating dev_admin session with Portainer fleet manager...
            </p>
          </div>
        )}
        <iframe
          key={iframeKey}
          src="/portainer/#!/1/docker/containers"
          title="Portainer Docker Fleet Management"
          className="w-full h-full border-0"
        />
      </div>
    </div>
  );
};

export default PortainerConsolePage;
