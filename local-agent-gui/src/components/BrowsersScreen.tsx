import React from 'react';
import { Globe, Download, CheckCircle2, AlertTriangle, Loader2 } from 'lucide-react';
import type { AgentStatusSnapshot, BrowserEngineName } from '../types';

interface BrowsersScreenProps {
  status: AgentStatusSnapshot;
  busyAction: string | null;
  actionError: string | null;
  onInstallBrowsers: (browsers: string[]) => void;
}

const BROWSERS: Array<{ id: BrowserEngineName; label: string; description: string }> = [
  { id: 'CHROMIUM', label: 'Chromium', description: 'Default Playwright engine for most OpenAutomate web tests.' },
  { id: 'FIREFOX', label: 'Firefox', description: 'Mozilla Gecko browser engine for cross-browser runs.' },
  { id: 'WEBKIT', label: 'WebKit', description: 'Safari-compatible browser engine.' },
];

export const BrowsersScreen: React.FC<BrowsersScreenProps> = ({
  status,
  busyAction,
  actionError,
  onInstallBrowsers,
}) => {
  const isProvisioning = status.browserProvisioningState === 'PROVISIONING' || busyAction === 'browsers';

  return (
    <div className="space-y-5 max-w-3xl">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-foreground">Browser Management</h2>
          <p className="text-xs text-muted-foreground mt-1">
            Provision Playwright browser engines using the Local Agent daemon. Cache: <span className="font-mono">{status.browsersDir}</span>
          </p>
        </div>

        <button
          type="button"
          disabled={isProvisioning || !status.runtimeAvailable}
          onClick={() => onInstallBrowsers(['ALL'])}
          className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-50 transition-all duration-150 active:scale-[0.98]"
        >
          {isProvisioning ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Download className="w-3.5 h-3.5" />}
          Install All Browsers
        </button>
      </div>

      {(actionError || status.browserProvisioningError) && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0" />
          <span>{actionError || status.browserProvisioningError}</span>
        </div>
      )}

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        {BROWSERS.map((b) => {
          const state = status.browserStatuses[b.id] || 'MISSING';
          const badge = (() => {
            switch (state) {
              case 'INSTALLED':
                return { label: 'Installed', cls: 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30', icon: CheckCircle2 };
              case 'PROVISIONING':
                return { label: 'Provisioning', cls: 'bg-sky-500/15 text-sky-400 border-sky-500/30', icon: Loader2 };
              case 'FAILED':
                return { label: 'Failed', cls: 'bg-rose-500/15 text-rose-400 border-rose-500/30', icon: AlertTriangle };
              default:
                return { label: 'Missing', cls: 'bg-muted text-muted-foreground border-border', icon: Globe };
            }
          })();
          const Icon = badge.icon;

          return (
            <div key={b.id} className="p-4 rounded-2xl bg-surface border border-border flex flex-col justify-between gap-4">
              <div className="space-y-2">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-foreground">{b.label}</span>
                  <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-medium border ${badge.cls}`}>
                    <Icon className={`w-3 h-3 ${state === 'PROVISIONING' ? 'animate-spin' : ''}`} />
                    {badge.label}
                  </span>
                </div>
                <p className="text-[11px] text-muted-foreground">{b.description}</p>
              </div>

              <button
                type="button"
                disabled={isProvisioning || !status.runtimeAvailable}
                onClick={() => onInstallBrowsers([b.id])}
                className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium border border-border bg-surface-raised hover:bg-muted text-foreground disabled:opacity-40 transition-colors"
              >
                <Download className="w-3.5 h-3.5" />
                {state === 'INSTALLED' ? `Reinstall ${b.label}` : `Install ${b.label}`}
              </button>
            </div>
          );
        })}
      </div>
    </div>
  );
};
