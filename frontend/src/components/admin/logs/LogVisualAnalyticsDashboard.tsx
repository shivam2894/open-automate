import React, { useState, useMemo } from 'react';
import {
  BarChart2,
  PieChart,
  AlertCircle,
  AlertTriangle,
  Info,
  ShieldCheck,
  Cpu,
  Layers,
  HelpCircle,
  CheckCircle2,
  Flame,
  ArrowUpRight,
  Terminal,
  ArrowLeft,
  ArrowRight,
  X,
  RotateCcw,
  ChevronRight,
} from 'lucide-react';
import {
  LogSummary,
  LogHistogramBucket,
  LogEntry,
  LogSource,
  LogQueryFilter,
} from '../../../types/logs';
import { formatLogDate, formatBucketRange } from '../../../utils/logFormatters';

interface LogVisualAnalyticsDashboardProps {
  summary: LogSummary | null;
  histogram: LogHistogramBucket[];
  entries: LogEntry[];
  sources: LogSource[];
  selectedSource: string;
  filter?: LogQueryFilter;
  onSelectSource: (sourceId: string) => void;
  onSelectSeverity: (level: string) => void;
  onSelectBucket: (bucket: LogHistogramBucket) => void;
  onFilterByLogger: (logger: string) => void;
  onFilterBySearch: (term: string) => void;
  onFilterChange?: (updates: Partial<LogQueryFilter>) => void;
  onResetFilters?: () => void;
  onViewChange?: (view: 'stream' | 'analytics') => void;
  activeLevels?: string[];
  isLoading: boolean;
}

export const LogVisualAnalyticsDashboard: React.FC<LogVisualAnalyticsDashboardProps> = ({
  summary,
  histogram,
  entries,
  sources,
  selectedSource,
  filter,
  onSelectSource,
  onSelectSeverity,
  onSelectBucket,
  onFilterByLogger,
  onFilterBySearch,
  onFilterChange,
  onResetFilters,
  onViewChange,
  activeLevels = [],
  isLoading,
}) => {
  const [hoveredBucket, setHoveredBucket] = useState<{
    bucket: LogHistogramBucket;
    x: number;
    y: number;
  } | null>(null);

  const [hoveredDonutSlice, setHoveredDonutSlice] = useState<string | null>(null);

  // Compute active filtering status
  const isFiltered =
    selectedSource !== 'all' ||
    Boolean(filter?.logger) ||
    Boolean(filter?.search) ||
    (activeLevels && activeLevels.length > 0) ||
    Boolean(filter?.from || filter?.to);

  const selectedSourceName =
    selectedSource === 'all'
      ? 'All Categories'
      : sources.find((s) => s.id === selectedSource)?.name || selectedSource;

  const handleBackToAll = () => {
    onSelectSource('all');
    onFilterChange?.({
      source: 'all',
      logger: undefined,
      search: undefined,
      levels: undefined,
      from: undefined,
      to: undefined,
      page: 0,
    });
    onResetFilters?.();
  };

  // 1. Compute Reliability Health Score
  const total = summary?.totalMatches || 0;
  const errors = summary?.errorCount || 0;
  const warns = summary?.warnCount || 0;
  const infos = summary?.infoCount || 0;
  const debugs = (summary?.debugCount || 0) + (summary?.traceCount || 0);

  const errorRatePct = total > 0 ? (errors / total) * 100 : 0;
  const healthScore = total > 0 ? Math.max(0, 100 - errorRatePct) : 100;

  const healthColor =
    healthScore >= 98
      ? 'text-emerald-400 border-emerald-500/30 bg-emerald-500/10'
      : healthScore >= 90
      ? 'text-amber-400 border-amber-500/30 bg-amber-500/10'
      : 'text-red-400 border-red-500/30 bg-red-500/10';

  const healthStatusText =
    healthScore >= 98
      ? 'Optimal'
      : healthScore >= 90
      ? 'Degraded'
      : 'Action Required';

  // 2. Aggregate Source/Subsystem Distribution from loaded entries
  const subsystemDistribution = useMemo(() => {
    const map = new Map<string, { total: number; errors: number }>();
    for (const entry of entries) {
      const src = entry.source || 'other';
      const curr = map.get(src) || { total: 0, errors: 0 };
      curr.total += 1;
      if (entry.level === 'ERROR' || entry.level === 'FATAL') {
        curr.errors += 1;
      }
      map.set(src, curr);
    }
    return Array.from(map.entries())
      .map(([sourceId, data]) => ({
        sourceId,
        name: sources.find((s) => s.id === sourceId)?.name || sourceId,
        total: data.total,
        errors: data.errors,
        percentage: entries.length > 0 ? (data.total / entries.length) * 100 : 0,
      }))
      .sort((a, b) => b.total - a.total);
  }, [entries, sources]);

  // 3. Aggregate Top Exceptions
  const topExceptions = useMemo(() => {
    const map = new Map<string, number>();
    for (const entry of entries) {
      if (entry.exception) {
        const name = entry.exception.split('.').pop() || entry.exception;
        map.set(name, (map.get(name) || 0) + 1);
      }
    }
    return Array.from(map.entries())
      .map(([name, count]) => ({ name, count }))
      .sort((a, b) => b.count - a.count)
      .slice(0, 5);
  }, [entries]);

  // 4. Aggregate Top Loggers
  const topLoggers = useMemo(() => {
    const map = new Map<string, { total: number; errors: number }>();
    for (const entry of entries) {
      if (entry.logger) {
        const curr = map.get(entry.logger) || { total: 0, errors: 0 };
        curr.total += 1;
        if (entry.level === 'ERROR' || entry.level === 'FATAL') {
          curr.errors += 1;
        }
        map.set(entry.logger, curr);
      }
    }
    return Array.from(map.entries())
      .map(([logger, data]) => ({
        logger,
        shortName: logger.split('.').pop() || logger,
        total: data.total,
        errors: data.errors,
      }))
      .sort((a, b) => b.total - a.total)
      .slice(0, 6);
  }, [entries]);

  // 5. Max count in histogram for height scaling
  const maxHistogramCount = Math.max(1, ...histogram.map((b) => b.total));

  // 6. SVG Donut Calculations
  const donutSlices = useMemo(() => {
    if (total === 0) return [];
    const segments = [
      { id: 'ERROR', label: 'Errors', count: errors, color: '#ef4444' },
      { id: 'WARN', label: 'Warnings', count: warns, color: '#f59e0b' },
      { id: 'INFO', label: 'Info Events', count: infos, color: '#0ea5e9' },
      { id: 'DEBUG', label: 'Debug/Trace', count: debugs, color: '#64748b' },
    ].filter((s) => s.count > 0);

    const radius = 64;
    const circumference = 2 * Math.PI * radius;
    let accumulatedAngle = 0;

    return segments.map((seg) => {
      const pct = seg.count / total;
      const strokeLength = pct * circumference;
      const strokeDashoffset = -accumulatedAngle * circumference;
      accumulatedAngle += pct;

      return {
        ...seg,
        pct: (pct * 100).toFixed(1),
        strokeLength,
        strokeDashoffset,
        circumference,
      };
    });
  }, [total, errors, warns, infos, debugs]);

  return (
    <div className={`flex-1 overflow-y-auto p-4 lg:p-6 space-y-6 bg-surface font-sans text-left animate-in fade-in duration-300 ${isLoading ? 'opacity-75 transition-opacity' : ''}`}>
      {/* 0. Prominent Drill-Down & Active Filter Navigation Banner */}
      {isFiltered && (
        <div className="flex flex-wrap items-center justify-between gap-3 p-3.5 rounded-2xl bg-card/85 border border-brand-500/40 backdrop-blur-md shadow-xl animate-in fade-in duration-200">
          <div className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={handleBackToAll}
              className="flex items-center gap-2 px-3.5 py-1.5 rounded-xl bg-surface-raised hover:bg-surface-raised text-foreground font-semibold text-xs border border-border hover:border-brand-400 transition-all shadow-sm active:scale-95 cursor-pointer"
              title="Return to the full, unfiltered application logs view"
            >
              <ArrowLeft className="w-4 h-4 text-brand-400" />
              <span>Back to All Categories</span>
            </button>

            {/* Breadcrumb Trail */}
            <div className="flex items-center gap-1.5 text-xs text-muted-foreground font-medium">
              <button
                type="button"
                onClick={handleBackToAll}
                className="hover:text-brand-300 transition-colors cursor-pointer"
              >
                All Categories
              </button>
              {selectedSource !== 'all' && (
                <>
                  <ChevronRight className="w-3.5 h-3.5 text-slate-600" />
                  <span className="text-foreground font-semibold">{selectedSourceName}</span>
                </>
              )}
              {filter?.logger && (
                <>
                  <ChevronRight className="w-3.5 h-3.5 text-slate-600" />
                  <span className="text-sky-300 font-mono font-semibold">
                    {filter.logger.split('.').pop() || filter.logger}
                  </span>
                </>
              )}
              {filter?.search && (
                <>
                  <ChevronRight className="w-3.5 h-3.5 text-slate-600" />
                  <span className="text-red-300 font-mono font-semibold">
                    &quot;{filter.search}&quot;
                  </span>
                </>
              )}
            </div>

            {/* Individual Filter Badges with Quick Removal */}
            <div className="flex flex-wrap items-center gap-1.5">
              {selectedSource !== 'all' && (
                <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-mono bg-brand-500/10 text-brand-300 border border-brand-500/30">
                  <span>Subsystem: {selectedSourceName}</span>
                  <button
                    type="button"
                    onClick={() => onSelectSource('all')}
                    className="hover:text-foreground transition-colors ml-0.5 cursor-pointer"
                    title="Remove subsystem filter"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </span>
              )}

              {filter?.logger && (
                <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-mono bg-sky-500/10 text-sky-300 border border-sky-500/30">
                  <span>Logger: {filter.logger.split('.').pop() || filter.logger}</span>
                  <button
                    type="button"
                    onClick={() => onFilterByLogger('')}
                    className="hover:text-foreground transition-colors ml-0.5 cursor-pointer"
                    title="Remove logger filter"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </span>
              )}

              {filter?.search && (
                <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-mono bg-red-500/10 text-red-300 border border-red-500/30">
                  <span>Search: &quot;{filter.search}&quot;</span>
                  <button
                    type="button"
                    onClick={() => onFilterBySearch('')}
                    className="hover:text-foreground transition-colors ml-0.5 cursor-pointer"
                    title="Remove search filter"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </span>
              )}

              {activeLevels && activeLevels.length > 0 && (
                <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-mono bg-amber-500/10 text-amber-300 border border-amber-500/30">
                  <span>Level: {activeLevels.join(', ')}</span>
                  <button
                    type="button"
                    onClick={() => onSelectSeverity('total')}
                    className="hover:text-foreground transition-colors ml-0.5 cursor-pointer"
                    title="Remove level filter"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </span>
              )}

              {(filter?.from || filter?.to) && (
                <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-mono bg-purple-500/10 text-purple-300 border border-purple-500/30">
                  <span>Time Window Active</span>
                  <button
                    type="button"
                    onClick={() => onFilterChange?.({ from: undefined, to: undefined, page: 0 })}
                    className="hover:text-foreground transition-colors ml-0.5 cursor-pointer"
                    title="Clear time window"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </span>
              )}
            </div>
          </div>

          <div className="flex items-center gap-2">
            {onViewChange && (
              <button
                type="button"
                onClick={() => onViewChange('stream')}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-brand-600/20 hover:bg-brand-600/30 text-brand-300 font-semibold text-xs border border-brand-500/40 transition-colors shadow-sm cursor-pointer"
                title="Switch to Log Stream table view with this filter applied"
              >
                <span>View Filtered Logs in Stream</span>
                <ArrowRight className="w-3.5 h-3.5" />
              </button>
            )}

            <button
              type="button"
              onClick={handleBackToAll}
              className="flex items-center gap-1 px-2.5 py-1.5 text-xs text-muted-foreground hover:text-red-400 transition-colors cursor-pointer"
              title="Reset all filters and categories"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Reset All</span>
            </button>
          </div>
        </div>
      )}

      {/* 1. Grafana Top Row: Stat Panels & Health Gauge */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4">
        {/* Panel A: Health Reliability Gauge */}
        <div className="p-4 rounded-2xl bg-card border border-border shadow-xl flex flex-col justify-between relative group hover:border-border transition-all">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span className="font-semibold uppercase tracking-wider flex items-center gap-1.5">
              <ShieldCheck className="w-4 h-4 text-emerald-400" />
              Reliability Score
            </span>
            <div className="relative group/tooltip">
              <HelpCircle className="w-3.5 h-3.5 text-muted-foreground hover:text-foreground/85 cursor-help" />
              <div className="absolute right-0 bottom-full mb-2 hidden group-hover/tooltip:block w-48 p-2 rounded-lg bg-surface-raised text-[11px] text-foreground border border-border shadow-lg z-30">
                Calculated as % of operations without ERROR or FATAL status in the active query window.
              </div>
            </div>
          </div>

          <div className="my-3 flex items-baseline gap-2">
            <span className="text-3xl font-extrabold text-foreground tracking-tight">
              {healthScore.toFixed(1)}%
            </span>
            <span
              className={`px-2 py-0.5 rounded-full text-[10px] font-semibold border ${healthColor}`}
            >
              {healthStatusText}
            </span>
          </div>

          {/* Mini Progress Bar */}
          <div className="w-full h-1.5 bg-surface-raised rounded-full overflow-hidden">
            <div
              className={`h-full rounded-full transition-all duration-500 ${
                healthScore >= 98
                  ? 'bg-emerald-500'
                  : healthScore >= 90
                  ? 'bg-amber-500'
                  : 'bg-red-500'
              }`}
              style={{ width: `${Math.min(100, Math.max(5, healthScore))}%` }}
            />
          </div>
        </div>

        {/* Panel B: Total Matches */}
        <div
          role="button"
          onClick={() => onSelectSeverity('total')}
          className="p-4 rounded-2xl bg-card border border-border shadow-xl flex flex-col justify-between hover:border-brand-500/50 hover:bg-slate-850 transition-all cursor-pointer group"
          title="Click to view all log events"
        >
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span className="font-semibold uppercase tracking-wider flex items-center gap-1.5">
              <Layers className="w-4 h-4 text-brand-400" />
              Total Log Events
            </span>
            <span className="text-[10px] font-mono text-brand-400 opacity-0 group-hover:opacity-100 transition-opacity">
              Reset Filters
            </span>
          </div>

          <div className="my-3">
            <span className="text-3xl font-extrabold text-foreground tracking-tight">
              {total.toLocaleString()}
            </span>
            <p className="text-[11px] text-muted-foreground mt-1">
              Across {sources.filter((s) => s.available).length} system sources
            </p>
          </div>

          <div className="text-[10px] text-muted-foreground flex items-center gap-1">
            <span className="w-1.5 h-1.5 rounded-full bg-brand-400" />
            <span>Active category: {selectedSource === 'all' ? 'All Sources' : selectedSourceName}</span>
          </div>
        </div>

        {/* Panel C: Error Volume */}
        <div
          role="button"
          onClick={() => onSelectSeverity('ERROR')}
          className={`p-4 rounded-2xl border shadow-xl flex flex-col justify-between transition-all cursor-pointer group ${
            activeLevels.includes('ERROR')
              ? 'bg-red-950/40 border-red-500 ring-1 ring-red-500/50'
              : 'bg-card border-border hover:border-red-500/50 hover:bg-slate-850'
          }`}
          title="Click to filter log view to ERROR events only"
        >
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span className="font-semibold uppercase tracking-wider flex items-center gap-1.5 text-red-400">
              <AlertCircle className="w-4 h-4" />
              Errors & Fatal
            </span>
            <span className="text-[10px] font-mono text-red-400 font-semibold">
              {errorRatePct.toFixed(1)}% rate
            </span>
          </div>

          <div className="my-3">
            <span className="text-3xl font-extrabold text-red-300 tracking-tight">
              {errors.toLocaleString()}
            </span>
            <p className="text-[11px] text-muted-foreground mt-1">
              {errors === 0 ? 'No errors recorded' : 'Requires developer investigation'}
            </p>
          </div>

          <div className="text-[10px] text-red-400/80 flex items-center gap-1">
            <span className={`w-1.5 h-1.5 rounded-full bg-red-400 ${errors > 0 ? 'animate-ping' : ''}`} />
            <span>{activeLevels.includes('ERROR') ? 'Filter active' : 'Click to filter'}</span>
          </div>
        </div>

        {/* Panel D: Warnings */}
        <div
          role="button"
          onClick={() => onSelectSeverity('WARN')}
          className={`p-4 rounded-2xl border shadow-xl flex flex-col justify-between transition-all cursor-pointer group ${
            activeLevels.includes('WARN')
              ? 'bg-amber-950/40 border-amber-500 ring-1 ring-amber-500/50'
              : 'bg-card border-border hover:border-amber-500/50 hover:bg-slate-850'
          }`}
          title="Click to filter log view to WARN events only"
        >
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span className="font-semibold uppercase tracking-wider flex items-center gap-1.5 text-amber-400">
              <AlertTriangle className="w-4 h-4" />
              Warnings
            </span>
            <span className="text-[10px] font-mono text-amber-400 font-semibold">
              {total > 0 ? ((warns / total) * 100).toFixed(1) : '0.0'}% rate
            </span>
          </div>

          <div className="my-3">
            <span className="text-3xl font-extrabold text-amber-300 tracking-tight">
              {warns.toLocaleString()}
            </span>
            <p className="text-[11px] text-muted-foreground mt-1">
              Configuration & retry notices
            </p>
          </div>

          <div className="text-[10px] text-amber-400/80 flex items-center gap-1">
            <span className="w-1.5 h-1.5 rounded-full bg-amber-400" />
            <span>{activeLevels.includes('WARN') ? 'Filter active' : 'Click to filter'}</span>
          </div>
        </div>

        {/* Panel E: Info & Normal Ops */}
        <div
          role="button"
          onClick={() => onSelectSeverity('INFO')}
          className={`p-4 rounded-2xl border shadow-xl flex flex-col justify-between transition-all cursor-pointer group ${
            activeLevels.includes('INFO')
              ? 'bg-sky-950/40 border-sky-500 ring-1 ring-sky-500/50'
              : 'bg-card border-border hover:border-sky-500/50 hover:bg-slate-850'
          }`}
          title="Click to filter log view to INFO events only"
        >
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span className="font-semibold uppercase tracking-wider flex items-center gap-1.5 text-sky-400">
              <Info className="w-4 h-4" />
              Info & Normal Ops
            </span>
            <span className="text-[10px] font-mono text-sky-400 font-semibold">
              {total > 0 ? ((infos / total) * 100).toFixed(1) : '0.0'}% rate
            </span>
          </div>

          <div className="my-3">
            <span className="text-3xl font-extrabold text-sky-300 tracking-tight">
              {infos.toLocaleString()}
            </span>
            <p className="text-[11px] text-muted-foreground mt-1">
              Standard operational telemetry
            </p>
          </div>

          <div className="text-[10px] text-sky-400/80 flex items-center gap-1">
            <span className="w-1.5 h-1.5 rounded-full bg-sky-400" />
            <span>{activeLevels.includes('INFO') ? 'Filter active' : 'Click to filter'}</span>
          </div>
        </div>
      </div>

      {/* 2. Grafana Time-Series Volume & Severity Stacked Histogram */}
      {histogram && histogram.length > 0 && (
        <div className="p-5 rounded-2xl bg-card border border-border shadow-xl relative">
          <div className="flex items-center justify-between mb-4 flex-wrap gap-2">
            <div>
              <div className="flex items-center gap-2">
                <BarChart2 className="w-4 h-4 text-brand-400" />
                <h3 className="text-sm font-bold text-foreground tracking-tight">
                  Activity Timeline & Severity Distribution
                </h3>
              </div>
              <p className="text-xs text-muted-foreground mt-0.5">
                Stacked event counts over time. Click any bucket bar to drill down and inspect events within that time range.
              </p>
            </div>

            <div className="flex items-center gap-4 text-xs font-mono text-muted-foreground">
              {(filter?.from || filter?.to) && (
                <button
                  type="button"
                  onClick={() => onFilterChange?.({ from: undefined, to: undefined, page: 0 })}
                  className="flex items-center gap-1 px-2.5 py-1 rounded-lg bg-purple-500/10 hover:bg-purple-500/20 border border-purple-500/30 text-purple-300 text-xs font-semibold transition-colors cursor-pointer mr-2 shadow-sm"
                  title="Clear time window filter"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  <span>Clear Time Range</span>
                </button>
              )}
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-red-500 shadow-sm" /> Error
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-amber-500 shadow-sm" /> Warn
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-sky-500 shadow-sm" /> Info
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-slate-600 shadow-sm" /> Debug/Trace
              </span>
            </div>
          </div>

          {/* Histogram Bar Display */}
          <div className="relative h-28 w-full flex items-end gap-1 pt-3 pb-1 border-b border-border">
            {histogram.map((bucket, idx) => {
              const bTotal = bucket.total;
              const barHeightPct = bTotal > 0 ? Math.max(8, (bTotal / maxHistogramCount) * 100) : 3;

              return (
                <div
                  key={idx}
                  className="flex-1 h-full flex flex-col justify-end group cursor-pointer relative"
                  onMouseEnter={(e) => {
                    const rect = e.currentTarget.getBoundingClientRect();
                    setHoveredBucket({
                      bucket,
                      x: rect.left + rect.width / 2,
                      y: rect.top,
                    });
                  }}
                  onMouseLeave={() => setHoveredBucket(null)}
                  onClick={() => onSelectBucket(bucket)}
                >
                  <div
                    className="w-full rounded-t-sm overflow-hidden flex flex-col-reverse transition-all duration-150 group-hover:brightness-125 group-hover:ring-1 group-hover:ring-brand-400/50"
                    style={{ height: `${barHeightPct}%` }}
                  >
                    {/* Debug / Trace segment */}
                    {bucket.debug + bucket.trace > 0 && (
                      <div
                        className="bg-slate-600"
                        style={{ height: `${((bucket.debug + bucket.trace) / bTotal) * 100}%` }}
                      />
                    )}
                    {/* Info segment */}
                    {bucket.info > 0 && (
                      <div
                        className="bg-sky-500"
                        style={{ height: `${(bucket.info / bTotal) * 100}%` }}
                      />
                    )}
                    {/* Warn segment */}
                    {bucket.warn > 0 && (
                      <div
                        className="bg-amber-500"
                        style={{ height: `${(bucket.warn / bTotal) * 100}%` }}
                      />
                    )}
                    {/* Error segment */}
                    {bucket.error > 0 && (
                      <div
                        className="bg-red-500 shadow-red-500/50 shadow-sm"
                        style={{ height: `${(bucket.error / bTotal) * 100}%` }}
                      />
                    )}
                  </div>
                </div>
              );
            })}
          </div>

          {/* Timeline Axis Labels */}
          <div className="flex items-center justify-between text-[11px] font-mono text-muted-foreground mt-2">
            <span>{formatLogDate(histogram[0].bucketStart)} {new Date(histogram[0].bucketStart).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
            <span className="text-slate-600">{histogram.length} sampling buckets</span>
            <span>{formatLogDate(histogram[histogram.length - 1].bucketEnd)} {new Date(histogram[histogram.length - 1].bucketEnd).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
          </div>

          {/* Hover Tooltip Popover */}
          {hoveredBucket && (
            <div
              className="fixed z-40 -translate-x-1/2 -translate-y-full mb-2 p-3 rounded-xl bg-card border border-border shadow-2xl text-xs font-mono pointer-events-none w-56 animate-in fade-in zoom-in-95 duration-100"
              style={{
                left: `${hoveredBucket.x}px`,
                top: `${hoveredBucket.y - 8}px`,
              }}
            >
              <div className="font-sans font-bold text-foreground mb-1.5 border-b border-border pb-1 flex items-center justify-between">
                <span>Time Interval</span>
                <span className="text-brand-400 font-mono font-semibold">
                  {hoveredBucket.bucket.total} events
                </span>
              </div>
              <div className="text-[11px] text-muted-foreground mb-2">
                {formatBucketRange(hoveredBucket.bucket.bucketStart, hoveredBucket.bucket.bucketEnd)}
              </div>
              <div className="space-y-1 text-[11px]">
                <div className="flex justify-between items-center text-red-400 font-medium">
                  <span className="flex items-center gap-1.5">
                    <span className="w-2 h-2 rounded-full bg-red-500" /> Errors:
                  </span>
                  <span>{hoveredBucket.bucket.error}</span>
                </div>
                <div className="flex justify-between items-center text-amber-400 font-medium">
                  <span className="flex items-center gap-1.5">
                    <span className="w-2 h-2 rounded-full bg-amber-500" /> Warnings:
                  </span>
                  <span>{hoveredBucket.bucket.warn}</span>
                </div>
                <div className="flex justify-between items-center text-sky-400 font-medium">
                  <span className="flex items-center gap-1.5">
                    <span className="w-2 h-2 rounded-full bg-sky-500" /> Info:
                  </span>
                  <span>{hoveredBucket.bucket.info}</span>
                </div>
                <div className="flex justify-between items-center text-muted-foreground">
                  <span className="flex items-center gap-1.5">
                    <span className="w-2 h-2 rounded-full bg-slate-600" /> Debug/Trace:
                  </span>
                  <span>{hoveredBucket.bucket.debug + hoveredBucket.bucket.trace}</span>
                </div>
              </div>
              <div className="mt-2 pt-1 border-t border-border text-[10px] text-muted-foreground text-center font-sans">
                Click bar to filter to this window
              </div>
            </div>
          )}
        </div>
      )}

      {/* 3. Dual Charts Grid: Donut Chart & Subsystem Activity */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Panel 3A: Grafana Donut Chart of Severity */}
        <div className="p-5 rounded-2xl bg-card border border-border shadow-xl flex flex-col justify-between">
          <div>
            <div className="flex items-center justify-between mb-1">
              <div className="flex items-center gap-2">
                <PieChart className="w-4 h-4 text-brand-400" />
                <h3 className="text-sm font-bold text-foreground tracking-tight">
                  Log Severity Composition
                </h3>
              </div>
              <span className="text-[11px] text-muted-foreground font-mono">
                {total.toLocaleString()} total
              </span>
            </div>
            <p className="text-xs text-muted-foreground mb-4">
              Proportional distribution of event severities. Hover over slices or legend to inspect.
            </p>
          </div>

          <div className="flex flex-col sm:flex-row items-center justify-around gap-6 my-auto">
            {/* SVG Donut */}
            <div className="relative w-44 h-44 flex items-center justify-center shrink-0">
              <svg className="w-full h-full transform -rotate-90" viewBox="0 0 160 160">
                {/* Background Ring */}
                <circle
                  cx="80"
                  cy="80"
                  r="64"
                  className="text-slate-800"
                  strokeWidth="18"
                  stroke="currentColor"
                  fill="transparent"
                />

                {/* Slices */}
                {donutSlices.map((slice) => (
                  <circle
                    key={slice.id}
                    cx="80"
                    cy="80"
                    r="64"
                    fill="transparent"
                    stroke={slice.color}
                    strokeWidth={hoveredDonutSlice === slice.id ? '22' : '18'}
                    strokeDasharray={`${slice.strokeLength} ${slice.circumference - slice.strokeLength}`}
                    strokeDashoffset={slice.strokeDashoffset}
                    className="transition-all duration-300 cursor-pointer"
                    onMouseEnter={() => setHoveredDonutSlice(slice.id)}
                    onMouseLeave={() => setHoveredDonutSlice(null)}
                    onClick={() => onSelectSeverity(slice.id)}
                  />
                ))}
              </svg>

              {/* Center Readout */}
              <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none text-center">
                {hoveredDonutSlice ? (
                  <>
                    <span className="text-xs uppercase tracking-wider font-semibold text-muted-foreground">
                      {donutSlices.find((s) => s.id === hoveredDonutSlice)?.label}
                    </span>
                    <span className="text-xl font-bold font-mono text-foreground">
                      {donutSlices.find((s) => s.id === hoveredDonutSlice)?.count.toLocaleString()}
                    </span>
                    <span className="text-[11px] font-mono text-brand-400">
                      {donutSlices.find((s) => s.id === hoveredDonutSlice)?.pct}%
                    </span>
                  </>
                ) : (
                  <>
                    <span className="text-[10px] uppercase tracking-wider font-semibold text-muted-foreground">
                      TOTAL
                    </span>
                    <span className="text-2xl font-bold font-mono text-foreground">
                      {total.toLocaleString()}
                    </span>
                  </>
                )}
              </div>
            </div>

            {/* Donut Legend */}
            <div className="space-y-2.5 w-full max-w-xs">
              {donutSlices.map((slice) => (
                <div
                  key={slice.id}
                  onClick={() => onSelectSeverity(slice.id)}
                  onMouseEnter={() => setHoveredDonutSlice(slice.id)}
                  onMouseLeave={() => setHoveredDonutSlice(null)}
                  className={`p-2 rounded-xl border flex items-center justify-between cursor-pointer transition-all ${
                    hoveredDonutSlice === slice.id || activeLevels.includes(slice.id)
                      ? 'bg-surface-raised/80 border-border'
                      : 'bg-surface/60 border-slate-850 hover:bg-slate-850'
                  }`}
                >
                  <div className="flex items-center gap-2">
                    <span
                      className="w-3 h-3 rounded-full"
                      style={{ backgroundColor: slice.color }}
                    />
                    <span className="text-xs font-medium text-foreground">
                      {slice.label}
                    </span>
                  </div>
                  <div className="flex items-center gap-2 font-mono text-xs">
                    <span className="text-muted-foreground">{slice.count.toLocaleString()}</span>
                    <span className="text-foreground font-bold min-w-[40px] text-right">
                      {slice.pct}%
                    </span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>

        {/* Panel 3B: Subsystem Activity Breakdown */}
        <div className="p-5 rounded-2xl bg-card border border-border shadow-xl flex flex-col justify-between">
          <div>
            <div className="flex items-center justify-between mb-1">
              <div className="flex items-center gap-2">
                <Cpu className="w-4 h-4 text-emerald-400" />
                <h3 className="text-sm font-bold text-foreground tracking-tight">
                  Subsystem Log Chatter Breakdown
                </h3>
              </div>
              <div className="flex items-center gap-2">
                {selectedSource !== 'all' && (
                  <button
                    type="button"
                    onClick={() => onSelectSource('all')}
                    className="flex items-center gap-1 px-2.5 py-1 rounded-lg bg-brand-500/10 hover:bg-brand-500/20 border border-brand-500/30 text-brand-300 text-xs font-semibold transition-colors cursor-pointer shadow-sm"
                    title="Return to all subsystems"
                  >
                    <ArrowLeft className="w-3.5 h-3.5" />
                    <span>Back to All Subsystems</span>
                  </button>
                )}
                <span className="text-[11px] text-muted-foreground font-mono">
                  {subsystemDistribution.length} Subsystems
                </span>
              </div>
            </div>
            <p className="text-xs text-muted-foreground mb-4">
              {selectedSource !== 'all' ? (
                <span>
                  Currently filtered to <strong className="text-brand-300">{selectedSourceName}</strong>. Click the active subsystem or use Back to return to all.
                </span>
              ) : (
                'Identifies which functional areas are generating the most system events. Click a subsystem to filter.'
              )}
            </p>
          </div>

          <div className="space-y-3 my-auto">
            {subsystemDistribution.length === 0 ? (
              <div className="p-6 text-center text-muted-foreground text-xs">
                No subsystem data loaded.
              </div>
            ) : (
              subsystemDistribution.slice(0, 6).map((sub) => {
                const isSelected = selectedSource === sub.sourceId;
                return (
                  <div
                    key={sub.sourceId}
                    onClick={() => onSelectSource(isSelected ? 'all' : sub.sourceId)}
                    className={`group cursor-pointer p-2.5 rounded-xl border transition-all ${
                      isSelected
                        ? 'bg-brand-950/40 border-brand-500/60 ring-1 ring-brand-500/30'
                        : 'bg-transparent border-transparent hover:bg-slate-850'
                    }`}
                    title={isSelected ? 'Click to deselect and show all subsystems' : `Click to filter by ${sub.name}`}
                  >
                    <div className="flex items-center justify-between text-xs mb-1.5 font-sans">
                      <div className="flex items-center gap-2 min-w-0">
                        <span className={`font-semibold transition-colors truncate ${
                          isSelected ? 'text-brand-300 font-bold' : 'text-foreground group-hover:text-brand-300'
                        }`}>
                          {sub.name}
                        </span>
                        {isSelected && (
                          <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-brand-500/20 text-brand-300 border border-brand-500/40 shrink-0">
                            Active Filter (Click to reset)
                          </span>
                        )}
                        {sub.errors > 0 && (
                          <span className="px-1.5 py-0.2 rounded text-[10px] font-mono bg-red-950/80 text-red-400 border border-red-800/80 shrink-0">
                            {sub.errors} {sub.errors === 1 ? 'error' : 'errors'}
                          </span>
                        )}
                      </div>
                      <span className="font-mono text-muted-foreground text-[11px] shrink-0">
                        {sub.total} events ({sub.percentage.toFixed(1)}%)
                      </span>
                    </div>

                    <div className="w-full h-2 bg-surface rounded-full overflow-hidden border border-border">
                      <div
                        className={`h-full rounded-full transition-all duration-500 ${
                          sub.errors > 0 ? 'bg-gradient-to-r from-brand-500 to-red-500' : 'bg-brand-500'
                        }`}
                        style={{ width: `${Math.max(4, sub.percentage)}%` }}
                      />
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>
      </div>

      {/* 4. Exceptions Analysis & Top Active Loggers */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Panel 4A: Top Exceptions Breakdown */}
        <div className="p-5 rounded-2xl bg-card border border-border shadow-xl">
          <div className="flex items-center justify-between mb-1">
            <div className="flex items-center gap-2">
              <Flame className="w-4 h-4 text-red-400" />
              <h3 className="text-sm font-bold text-foreground tracking-tight">
                Exception & Failure Signatures
              </h3>
            </div>
            <div className="flex items-center gap-2">
              {filter?.search && (
                <button
                  type="button"
                  onClick={() => onFilterBySearch('')}
                  className="flex items-center gap-1 px-2.5 py-1 rounded-lg bg-red-500/10 hover:bg-red-500/20 border border-red-500/30 text-red-300 text-xs font-semibold transition-colors cursor-pointer shadow-sm"
                  title="Clear search filter"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  <span>Clear Search Filter</span>
                </button>
              )}
              <span className="text-[11px] text-red-400 font-mono font-semibold">
                {topExceptions.length} types detected
              </span>
            </div>
          </div>
          <p className="text-xs text-muted-foreground mb-4">
            {filter?.search ? (
              <span>
                Filtered by signature: <strong className="text-red-300 font-mono">&quot;{filter.search}&quot;</strong>. Click again or use Clear to return.
              </span>
            ) : (
              'Aggregated Java runtime exceptions occurring in the loaded log stream.'
            )}
          </p>

          {topExceptions.length === 0 ? (
            <div className="p-8 text-center rounded-xl bg-surface/60 border border-border/70">
              <CheckCircle2 className="w-8 h-8 mx-auto text-emerald-400 mb-2" />
              <p className="text-sm font-semibold text-foreground">Zero Exceptions Recorded</p>
              <p className="text-xs text-muted-foreground mt-1">
                No unhandled runtime errors found in current log query results.
              </p>
            </div>
          ) : (
            <div className="space-y-2.5">
              {topExceptions.map((ex) => {
                const isSelected = filter?.search === ex.name;
                return (
                  <div
                    key={ex.name}
                    onClick={() => onFilterBySearch(isSelected ? '' : ex.name)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer group flex items-center justify-between gap-3 ${
                      isSelected
                        ? 'bg-red-950/50 border-red-500 ring-1 ring-red-500/50'
                        : 'bg-surface/80 border-red-900/40 hover:border-red-600/80 hover:bg-card'
                    }`}
                    title={isSelected ? 'Click to clear search filter' : `Click to filter logs for ${ex.name}`}
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-bold text-red-300 group-hover:text-red-200 truncate block">
                          {ex.name}
                        </span>
                        {isSelected && (
                          <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-red-500/20 text-red-300 border border-red-500/40 shrink-0">
                            Active Filter (Click to reset)
                          </span>
                        )}
                      </div>
                      <span className="text-[11px] text-muted-foreground">
                        {isSelected ? 'Click to clear filter' : 'Click to search for all occurrences'}
                      </span>
                    </div>

                    <div className="flex items-center gap-2 shrink-0">
                      <span className="px-2.5 py-1 rounded-lg bg-red-950/80 text-red-300 border border-red-800 text-xs font-mono font-bold">
                        {ex.count} {ex.count === 1 ? 'occurrence' : 'occurrences'}
                      </span>
                      <ArrowUpRight className="w-4 h-4 text-muted-foreground group-hover:text-red-300 transition-colors" />
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>

        {/* Panel 4B: Top Active Services & Loggers */}
        <div className="p-5 rounded-2xl bg-card border border-border shadow-xl">
          <div className="flex items-center justify-between mb-1">
            <div className="flex items-center gap-2">
              <Terminal className="w-4 h-4 text-sky-400" />
              <h3 className="text-sm font-bold text-foreground tracking-tight">
                Top Active Loggers & Services
              </h3>
            </div>
            <div className="flex items-center gap-2">
              {filter?.logger && (
                <button
                  type="button"
                  onClick={() => onFilterByLogger('')}
                  className="flex items-center gap-1 px-2.5 py-1 rounded-lg bg-sky-500/10 hover:bg-sky-500/20 border border-sky-500/30 text-sky-300 text-xs font-semibold transition-colors cursor-pointer shadow-sm"
                  title="Clear logger filter and show all loggers"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  <span>Back to All Loggers</span>
                </button>
              )}
              <span className="text-[11px] text-muted-foreground font-mono">
                Top 6 Services
              </span>
            </div>
          </div>
          <p className="text-xs text-muted-foreground mb-4">
            {filter?.logger ? (
              <span>
                Filtered to logger: <strong className="text-sky-300 font-mono">{filter.logger.split('.').pop() || filter.logger}</strong>. Click again or use Back to return.
              </span>
            ) : (
              'Classes and services generating the highest density of diagnostic telemetry. Click to filter.'
            )}
          </p>

          {topLoggers.length === 0 ? (
            <div className="p-8 text-center text-muted-foreground text-xs">
              No logger statistics available.
            </div>
          ) : (
            <div className="space-y-2.5">
              {topLoggers.map((lg) => {
                const isSelected = filter?.logger === lg.logger;
                return (
                  <div
                    key={lg.logger}
                    onClick={() => onFilterByLogger(isSelected ? '' : lg.logger)}
                    className={`p-3 rounded-xl border transition-all cursor-pointer group flex items-center justify-between gap-3 ${
                      isSelected
                        ? 'bg-sky-950/40 border-sky-500 ring-1 ring-sky-500/40'
                        : 'bg-surface/80 border-border hover:border-sky-500/50 hover:bg-card'
                    }`}
                    title={isSelected ? 'Click to remove logger filter' : `Click to filter logs by ${lg.logger}`}
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className={`font-mono text-xs font-semibold truncate block ${
                          isSelected ? 'text-sky-300 font-bold' : 'text-foreground group-hover:text-sky-300'
                        }`} title={lg.logger}>
                          {lg.shortName}
                        </span>
                        {isSelected && (
                          <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-sky-500/20 text-sky-300 border border-sky-500/40 shrink-0">
                            Active Filter (Click to reset)
                          </span>
                        )}
                      </div>
                      <span className="text-[10px] text-muted-foreground truncate block font-mono">
                        {lg.logger}
                      </span>
                    </div>

                    <div className="flex items-center gap-2 shrink-0">
                      {lg.errors > 0 && (
                        <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-red-950/60 text-red-400 border border-red-800/60">
                          {lg.errors} err
                        </span>
                      )}
                      <span className="px-2 py-0.5 rounded bg-surface-raised text-foreground/85 font-mono text-xs font-medium">
                        {lg.total} logs
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
