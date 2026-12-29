import React, { useState, useEffect } from 'react';
import { Layers, ExternalLink, Maximize2, Minimize2, RefreshCw } from 'lucide-react';

const LEGACY_RABBITMQ_STORAGE_KEYS = [
  'rabbitmq.credentials',
  'rabbitmq.auth-scheme',
] as const;

export const clearLegacyRabbitMqCredentials = (): void => {
  try {
    for (const key of LEGACY_RABBITMQ_STORAGE_KEYS) {
      localStorage.removeItem(key);
    }
  } catch {
    // Ignore storage access errors in restricted browser contexts
  }
};

export const RabbitMqConsolePage: React.FC = () => {
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [iframeKey, setIframeKey] = useState(Date.now());

  useEffect(() => {
    clearLegacyRabbitMqCredentials();
  }, []);

  const handleReload = () => {
    clearLegacyRabbitMqCredentials();
    setIframeKey(Date.now());
  };

  const handleOpenTab = () => {
    clearLegacyRabbitMqCredentials();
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
            Cluster message broker operations: monitors real-time test execution queues, job dispatching throughput, active worker channel connections, and message consumption across all distributed nodes.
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


      <div className="rounded-xl border border-border bg-surface overflow-hidden shadow-sm h-[720px] relative">
        <iframe
          key={iframeKey}
          src="/rabbitmq/"
          title="RabbitMQ Management Console"
          sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-downloads"
          className="w-full h-full border-0"
        />
      </div>
    </div>
  );
};

export default RabbitMqConsolePage;
