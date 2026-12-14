import React from 'react';
import { Play, Square, RotateCw, RefreshCw, AlertTriangle } from 'lucide-react';
import type { AgentStatusSnapshot } from '../types';

interface ControlsScreenProps {
  status: AgentStatusSnapshot;
  busyAction: string | null;
  actionError: string | null;
  onStart: () => void;
  onStop: () => void;
  onRestart: () => void;
  onRefresh: () => void;
}

export const ControlsScreen: React.FC<ControlsScreenProps> = ({
  status,
  busyAction,
  actionError,
  onStart,
  onStop,
  onRestart,
  onRefresh,
}) => {
  const isBusy = busyAction !== null;

  return (
    <div className="space-y-5 max-w-2xl">
      <div>
        <h2 className="text-lg font-semibold text-foreground">Agent Controls</h2>
        <p className="text-xs text-muted-foreground mt-1">
          Start, stop, or restart the background Local Agent daemon. Closing this window keeps an active agent running.
        </p>
      </div>

      {actionError && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0" />
          <span>{actionError}</span>
        </div>
      )}

      {!status.runtimeAvailable && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-500/10 border border-amber-500/30 text-xs text-amber-300 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0" />
          <span>Local Agent daemon runtime was not found. Reinstall OpenAutomate Local Agent to restore the bundled runtime.</span>
        </div>
      )}

      <div className="p-5 rounded-2xl bg-surface border border-border space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-border text-xs">
          <div>
            <span className="text-muted-foreground">Daemon State: </span>
            <strong className="text-foreground">{status.running ? 'Running' : 'Stopped'}</strong>
          </div>
          <div>
            <span className="text-muted-foreground">IPC Socket: </span>
            <strong className="text-foreground">{status.ipcAvailable ? 'Connected' : 'Unavailable'}</strong>
          </div>
          <div>
            <span className="text-muted-foreground">Connection: </span>
            <strong className="text-foreground">{status.connectionState}</strong>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            disabled={isBusy || status.running || !status.runtimeAvailable}
            onClick={onStart}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-40 transition-all duration-150 active:scale-[0.98]"
          >
            <Play className="w-3.5 h-3.5" />
            {busyAction === 'start' ? 'Starting...' : status.running ? 'Already Running' : 'Start Agent'}
          </button>

          <button
            type="button"
            disabled={isBusy || !status.running}
            onClick={onStop}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-rose-500/15 text-rose-300 border border-rose-500/30 hover:bg-rose-500/25 disabled:opacity-40 transition-all duration-150 active:scale-[0.98]"
          >
            <Square className="w-3.5 h-3.5" />
            {busyAction === 'stop' ? 'Stopping...' : 'Stop Agent'}
          </button>

          <button
            type="button"
            disabled={isBusy || !status.runtimeAvailable}
            onClick={onRestart}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-surface-raised border border-border text-foreground hover:bg-muted disabled:opacity-40 transition-all duration-150 active:scale-[0.98]"
          >
            <RotateCw className="w-3.5 h-3.5" />
            {busyAction === 'restart' ? 'Restarting...' : 'Restart Agent'}
          </button>

          <button
            type="button"
            disabled={isBusy}
            onClick={onRefresh}
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-medium border border-border text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-40 transition-colors"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${busyAction === 'refresh' ? 'animate-spin' : ''}`} />
            Refresh Status
          </button>
        </div>

        {!status.paired && (
          <p className="text-[11px] text-muted-foreground">
            Note: This computer is not paired yet. Starting the agent places it in standby until you pair it in Connect / Pair Computer.
          </p>
        )}
      </div>
    </div>
  );
};
