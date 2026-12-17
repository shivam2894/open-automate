import React, { useState, useRef, useEffect } from 'react';
import {
  Terminal,
  RefreshCw,
  Download,
  Play,
  Pause,
  Radio,
  FileSpreadsheet,
  FileCode,
  ChevronDown,
  ArrowDownCircle,
  BarChart2,
} from 'lucide-react';
import { LogSource } from '../../../types/logs';

export type LiveStreamStatus = 'disconnected' | 'connecting' | 'live' | 'paused';

interface LogExplorerHeaderProps {
  selectedSource: string;
  sources: LogSource[];
  liveStatus: LiveStreamStatus;
  autoScroll: boolean;
  onToggleAutoScroll: () => void;
  onStartLive: () => void;
  onPauseLive: () => void;
  onResumeLive: () => void;
  onStopLive: () => void;
  onRefresh: () => void;
  onExport: (format: 'csv' | 'json') => void;
  isLoading: boolean;
  activeView?: 'stream' | 'analytics';
  onViewChange?: (view: 'stream' | 'analytics') => void;
}

export const LogExplorerHeader: React.FC<LogExplorerHeaderProps> = ({
  selectedSource,
  sources,
  liveStatus,
  autoScroll,
  onToggleAutoScroll,
  onStartLive,
  onPauseLive,
  onResumeLive,
  onStopLive,
  onRefresh,
  onExport,
  isLoading,
  activeView = 'stream',
  onViewChange,
}) => {
  const [isExportOpen, setIsExportOpen] = useState(false);
  const exportRef = useRef<HTMLDivElement>(null);

  const currentSourceMeta = sources.find((s) => s.id === selectedSource);
  const currentSourceName = selectedSource === 'all' ? 'All Sources' : currentSourceMeta?.name || selectedSource;

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (exportRef.current && !exportRef.current.contains(e.target as Node)) {
        setIsExportOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  return (
    <header className="flex flex-col md:flex-row md:items-center justify-between gap-4 p-4 lg:px-6 bg-card border-b border-border">
      <div className="flex items-center gap-3">
        <div className="p-2.5 rounded-xl bg-purple-500/10 text-purple-400 border border-purple-500/20 shadow-sm shrink-0">
          <Terminal className="w-5 h-5" />
        </div>
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-lg font-bold text-foreground tracking-tight">Application Log Explorer</h1>
            <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full text-[11px] font-medium bg-surface-raised border border-border text-foreground/85">
              <span className="w-1.5 h-1.5 rounded-full bg-brand-400" />
              {currentSourceName}
            </span>
          </div>
          <p className="text-xs text-muted-foreground mt-0.5">
            Explore application events, diagnose failures, and monitor live activity.
          </p>
        </div>
      </div>

      {/* Action Toolbar */}
      <div className="flex items-center flex-wrap gap-2.5">
        {/* View Switcher: Log Stream vs Visual Analytics */}
        {onViewChange && (
          <div className="flex items-center bg-surface border border-border rounded-xl p-1 shadow-sm">
            <button
              type="button"
              onClick={() => onViewChange('stream')}
              className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-all duration-200 ${
                activeView === 'stream'
                  ? 'bg-brand-500 text-white shadow-md'
                  : 'text-muted-foreground hover:text-foreground hover:bg-slate-850'
              }`}
              title="Switch to detailed tabular Log Stream view with search and pagination"
            >
              <Terminal className="w-3.5 h-3.5" />
              <span>Log Stream</span>
            </button>
            <button
              type="button"
              onClick={() => onViewChange('analytics')}
              className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-all duration-200 ${
                activeView === 'analytics'
                  ? 'bg-brand-500 text-white shadow-md'
                  : 'text-muted-foreground hover:text-foreground hover:bg-slate-850'
              }`}
              title="Switch to Grafana-style visual metrics, error distributions, and subsystem breakdown"
            >
              <BarChart2 className="w-3.5 h-3.5" />
              <span>Visual Analytics</span>
            </button>
          </div>
        )}

        {/* Live Tail Status & Controls */}
        <div className="flex items-center rounded-xl bg-surface border border-border p-1 shadow-sm">
          {/* Status Indicator */}
          <div className="flex items-center gap-2 px-2.5 py-1 text-xs">
            {liveStatus === 'live' && (
              <>
                <span className="relative flex h-2 w-2">
                  <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75" />
                  <span className="relative inline-flex rounded-full h-2 w-2 bg-emerald-500" />
                </span>
                <span className="text-emerald-400 font-semibold text-[11px]">LIVE</span>
              </>
            )}
            {liveStatus === 'connecting' && (
              <>
                <span className="w-2 h-2 rounded-full bg-amber-400 animate-pulse" />
                <span className="text-amber-400 font-medium text-[11px]">CONNECTING</span>
              </>
            )}
            {liveStatus === 'paused' && (
              <>
                <span className="w-2 h-2 rounded-full bg-amber-500" />
                <span className="text-amber-300 font-medium text-[11px]">PAUSED</span>
              </>
            )}
            {liveStatus === 'disconnected' && (
              <>
                <span className="w-2 h-2 rounded-full bg-slate-500" />
                <span className="text-muted-foreground text-[11px]">STOPPED</span>
              </>
            )}
          </div>

          <div className="h-4 w-px bg-surface-raised mx-0.5" />

          {/* Live Action Buttons */}
          {liveStatus === 'disconnected' ? (
            <button
              type="button"
              onClick={onStartLive}
              className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-medium text-emerald-300 hover:text-white hover:bg-emerald-500/20 transition-colors"
              title="Start Live Tail stream"
            >
              <Radio className="w-3.5 h-3.5" />
              <span>Live Tail</span>
            </button>
          ) : liveStatus === 'live' ? (
            <>
              <button
                type="button"
                onClick={onPauseLive}
                className="flex items-center gap-1.5 px-2 py-1 rounded-lg text-xs font-medium text-amber-300 hover:text-white hover:bg-amber-500/20 transition-colors"
                title="Pause live display"
              >
                <Pause className="w-3.5 h-3.5" />
                <span>Pause</span>
              </button>
              <button
                type="button"
                onClick={onStopLive}
                className="px-2 py-1 rounded-lg text-xs font-medium text-red-400 hover:bg-red-500/20 transition-colors"
                title="Stop live tail stream"
              >
                Stop
              </button>
            </>
          ) : (
            <>
              <button
                type="button"
                onClick={onResumeLive}
                className="flex items-center gap-1.5 px-2 py-1 rounded-lg text-xs font-medium text-emerald-300 hover:text-white hover:bg-emerald-500/20 transition-colors"
                title="Resume live display"
              >
                <Play className="w-3.5 h-3.5" />
                <span>Resume</span>
              </button>
              <button
                type="button"
                onClick={onStopLive}
                className="px-2 py-1 rounded-lg text-xs font-medium text-red-400 hover:bg-red-500/20 transition-colors"
                title="Stop live tail stream"
              >
                Stop
              </button>
            </>
          )}

          {/* Auto-scroll toggle (only relevant when live) */}
          {liveStatus !== 'disconnected' && (
            <>
              <div className="h-4 w-px bg-surface-raised mx-0.5" />
              <button
                type="button"
                onClick={onToggleAutoScroll}
                className={`flex items-center gap-1 px-2 py-1 rounded-lg text-[11px] font-medium transition-colors ${
                  autoScroll
                    ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                    : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised'
                }`}
                title={autoScroll ? 'Following tail (auto-scroll enabled)' : 'Click to follow tail'}
              >
                <ArrowDownCircle className="w-3 h-3" />
                <span>Follow</span>
              </button>
            </>
          )}
        </div>

        {/* Refresh Button */}
        <button
          type="button"
          onClick={onRefresh}
          disabled={isLoading}
          className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-surface-raised/80 hover:bg-surface-raised text-foreground border border-border text-xs font-medium transition-colors disabled:opacity-50"
          title="Refresh historical logs"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin text-brand-400' : 'text-muted-foreground'}`} />
          <span>Refresh</span>
        </button>

        {/* Export Dropdown */}
        <div className="relative" ref={exportRef}>
          <button
            type="button"
            onClick={() => setIsExportOpen((prev) => !prev)}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-surface-raised/80 hover:bg-surface-raised text-foreground border border-border text-xs font-medium transition-colors"
            title="Export filtered logs"
          >
            <Download className="w-3.5 h-3.5 text-muted-foreground" />
            <span>Export</span>
            <ChevronDown className="w-3 h-3 text-muted-foreground" />
          </button>

          {isExportOpen && (
            <div className="absolute right-0 mt-1.5 w-44 rounded-xl bg-card border border-border shadow-xl z-50 p-1 text-left divide-y divide-border/60 animate-fadeIn">
              <div className="p-1 space-y-0.5">
                <button
                  type="button"
                  onClick={() => {
                    setIsExportOpen(false);
                    onExport('csv');
                  }}
                  className="w-full flex items-center gap-2.5 px-2.5 py-2 rounded-lg text-xs text-foreground hover:bg-surface-raised hover:text-foreground transition-colors"
                >
                  <FileSpreadsheet className="w-4 h-4 text-emerald-400 shrink-0" />
                  <div className="flex flex-col">
                    <span className="font-medium">Export as CSV</span>
                    <span className="text-[10px] text-muted-foreground">Sanitized for Excel</span>
                  </div>
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setIsExportOpen(false);
                    onExport('json');
                  }}
                  className="w-full flex items-center gap-2.5 px-2.5 py-2 rounded-lg text-xs text-foreground hover:bg-surface-raised hover:text-foreground transition-colors"
                >
                  <FileCode className="w-4 h-4 text-brand-400 shrink-0" />
                  <div className="flex flex-col">
                    <span className="font-medium">Export as JSON</span>
                    <span className="text-[10px] text-muted-foreground">Structured array</span>
                  </div>
                </button>
              </div>
              <div className="px-2.5 py-1.5 text-[10px] text-muted-foreground">
                Capped at 5,000 records
              </div>
            </div>
          )}
        </div>
      </div>
    </header>
  );
};
