import React from 'react';
import { ExternalLink, Laptop } from 'lucide-react';
import type { AgentStatusSnapshot } from '../types';

interface AboutScreenProps {
  status: AgentStatusSnapshot;
  onOpenExternalUrl: (url: string) => void;
}

export const AboutScreen: React.FC<AboutScreenProps> = ({ status, onOpenExternalUrl }) => {
  return (
    <div className="space-y-5 max-w-2xl">
      <div className="p-6 rounded-2xl bg-surface border border-border space-y-4">
        <div className="flex items-center gap-3">
          <div className="p-2 rounded-xl bg-primary/10 border border-primary/25 shrink-0">
            <img
              src="./openautomate-logo.png"
              alt="OpenAutomate"
              className="w-8 h-8 rounded-lg object-contain"
            />
          </div>
          <div>
            <h2 className="text-lg font-semibold text-foreground">OpenAutomate Local Agent</h2>
            <p className="text-xs text-muted-foreground">
              Desktop management application for executing OpenAutomate tests on your own computer.
            </p>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 pt-2 border-t border-border text-xs">
          <div>
            <div className="text-muted-foreground">Agent Version</div>
            <div className="font-mono text-foreground">v{status.agentVersion}</div>
          </div>
          <div>
            <div className="text-muted-foreground">Protocol Version</div>
            <div className="font-mono text-foreground">{status.protocolVersion}</div>
          </div>
          <div>
            <div className="text-muted-foreground">Operating System</div>
            <div className="text-foreground">{status.os}</div>
          </div>
          <div>
            <div className="text-muted-foreground">CPU Architecture</div>
            <div className="font-mono text-foreground">{status.arch}</div>
          </div>
          <div className="sm:col-span-2">
            <div className="text-muted-foreground">Runtime Information</div>
            <div className="font-mono text-foreground break-all">
              {status.javaVersion} · {status.runtimeDescription}
            </div>
          </div>
        </div>

        <div className="pt-3 border-t border-border flex flex-wrap items-center gap-2.5">
          {status.serverUrl && /^https?:\/\//i.test(status.serverUrl) && (
            <button
              type="button"
              onClick={() => onOpenExternalUrl(status.serverUrl)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 transition-colors"
            >
              <ExternalLink className="w-3.5 h-3.5" />
              Open OpenAutomate Web App
            </button>
          )}
          <button
            type="button"
            onClick={() => onOpenExternalUrl(`${status.serverUrl.replace(/\/$/, '')}/settings/local-agents`)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-medium border border-border bg-surface-raised hover:bg-muted text-foreground transition-colors"
          >
            <ExternalLink className="w-3.5 h-3.5" />
            Local Agents &amp; Documentation
          </button>
        </div>
      </div>
    </div>
  );
};
