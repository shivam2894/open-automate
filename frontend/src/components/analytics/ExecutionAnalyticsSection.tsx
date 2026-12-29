import React, { useState, useEffect } from 'react';
import {
  BarChart3,
  CheckCircle2,
  AlertCircle,
  Layers,
  RefreshCw,
  TrendingUp,
  TrendingDown,
  Minus,
  ArrowRight,
  Database,
  Filter,
  Calendar,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { ProjectExecutionAnalyticsResponse } from '../../types';
import { DonutChart } from './DonutChart';
import { TimeSeriesChart } from './TimeSeriesChart';
import { DurationBarChart } from './DurationBarChart';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { ds, TopCardHighlight } from '../../styles/design-system';
import { CountUp, SpotlightCard } from '../reactbits';
import { AnimatedCircularProgressBar, BlurFade } from '../magicui';

interface ExecutionAnalyticsSectionProps {
  projectId: string;
  onNavigateToTab?: (tab: string, itemParam?: string) => void;
}

type TimeRangeOption = '24h' | '7d' | '30d' | '90d' | 'custom';

function formatDuration(ms: number): string {
  if (ms <= 0) return '0 ms';
  if (ms < 1000) return `${ms} ms`;
  return `${(ms / 1000).toFixed(2)} s`;
}

function formatTimestamp(iso?: string): string {
  if (!iso) return '—';
  try {
    const d = new Date(iso);
    return (
      d.toLocaleDateString([], { month: 'short', day: 'numeric' }) +
      ' ' +
      d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
    );
  } catch {
    return iso;
  }
}

export const ExecutionAnalyticsSection: React.FC<ExecutionAnalyticsSectionProps> = ({
  projectId,
  onNavigateToTab,
}) => {
  const [timeRange, setTimeRange] = useState<TimeRangeOption>('7d');
  const [customStartDate, setCustomStartDate] = useState<string>(() => {
    const d = new Date();
    d.setDate(d.getDate() - 7);
    return d.toISOString().split('T')[0];
  });
  const [customEndDate, setCustomEndDate] = useState<string>(() => {
    return new Date().toISOString().split('T')[0];
  });
  const [customDateError, setCustomDateError] = useState<string | null>(null);

  const [analytics, setAnalytics] = useState<ProjectExecutionAnalyticsResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Status filter for recent executions table
  const [selectedStatusFilter, setSelectedStatusFilter] = useState<string | null>(null);

  // Execution result modal state
  const [selectedExecutionId, setSelectedExecutionId] = useState<string | null>(null);

  const fetchAnalytics = async (overrideRange?: TimeRangeOption, overrideFrom?: string, overrideTo?: string) => {
    const range = overrideRange || timeRange;
    setIsLoading(true);
    setErrorMessage(null);
    setCustomDateError(null);
    try {
      let fromIso: string | undefined = undefined;
      let toIso: string | undefined = undefined;
      if (range === 'custom') {
        const fromStr = overrideFrom !== undefined ? overrideFrom : customStartDate;
        const toStr = overrideTo !== undefined ? overrideTo : customEndDate;
        if (!fromStr || !toStr) {
          setCustomDateError('Please choose both start and end dates.');
          setIsLoading(false);
          return;
        }
        const fromDate = new Date(`${fromStr}T00:00:00Z`);
        const toDate = new Date(`${toStr}T23:59:59Z`);
        if (fromDate >= toDate) {
          setCustomDateError('Start date must be strictly before end date.');
          setIsLoading(false);
          return;
        }
        if (fromDate > new Date()) {
          setCustomDateError('Start date cannot be in the future.');
          setIsLoading(false);
          return;
        }
        fromIso = fromDate.toISOString();
        toIso = toDate.toISOString();
      }
      const data = await api.getProjectExecutionAnalytics(projectId, range, fromIso, toIso);
      setAnalytics(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load execution analytics. Please try again.', 'ExecutionAnalyticsSection.loadAnalytics'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchAnalytics();
  }, [projectId, timeRange]);

  const handleOutcomeClick = (status: string) => {
    if (selectedStatusFilter === status) {
      setSelectedStatusFilter(null); // toggle off
    } else {
      setSelectedStatusFilter(status);
    }
  };

  // Filter recent executions if filter applied
  const filteredRecentExecutions = analytics?.recentExecutions
    ? analytics.recentExecutions.filter((item) => {
        if (!selectedStatusFilter) return true;
        return item.status === selectedStatusFilter;
      })
    : [];

  // Helper for trend badge
  const renderTrendBadge = (
    delta: number | undefined,
    inverse: boolean = false, // true if increase is bad (e.g. failure rate or duration)
    unit: string = '%'
  ) => {
    if (delta === undefined || delta === null) {
      return (
        <span className="flex items-center gap-1 text-[11px] text-muted-foreground">
          <Minus className="h-3 w-3" /> No prior data
        </span>
      );
    }

    if (Math.abs(delta) < 0.05) {
      return (
        <span className="flex items-center gap-1 text-[11px] text-muted-foreground">
          <Minus className="h-3 w-3" /> Unchanged
        </span>
      );
    }

    const isPositive = delta > 0;
    const isGood = inverse ? !isPositive : isPositive;
    const colorClass = isGood ? 'text-emerald-400 bg-emerald-500/10' : 'text-rose-400 bg-rose-500/10';

    return (
      <span className={`inline-flex items-center gap-0.5 rounded px-1.5 py-0.5 text-[11px] font-semibold ${colorClass}`}>
        {isPositive ? <TrendingUp className="h-3 w-3" /> : <TrendingDown className="h-3 w-3" />}
        {isPositive ? '+' : ''}
        {delta.toFixed(1)}
        {unit}
      </span>
    );
  };

  return (
    <div className="space-y-6">
      {/* Dashboard Top Header & Controls */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border/80">
        <div>
          <div className="flex items-center gap-2.5">
            <h2 className="text-xl font-bold text-foreground tracking-tight">Execution Analytics</h2>
            <span className="font-mono text-[10.5px] uppercase font-semibold px-2 py-0.5 rounded-md bg-primary/10 text-primary border border-primary/20 shadow-[0_0_10px_-3px_var(--glow-primary)]">
              Live Metrics
            </span>
          </div>
          <p className="text-xs text-muted-foreground mt-1">
            Aggregated reliability metrics, duration benchmarks, and failure trends across test executions.
          </p>
        </div>

        {/* Time range selector & Refresh button */}
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center rounded-lg bg-card/80 p-1 border border-border text-xs font-mono font-medium text-muted-foreground shadow-sm">
            {(['24h', '7d', '30d', '90d', 'custom'] as TimeRangeOption[]).map((range) => (
              <button
                key={range}
                type="button"
                onClick={() => setTimeRange(range)}
                className={`rounded-md px-2.5 py-1 transition-all ${
                  timeRange === range
                    ? 'bg-primary text-primary-foreground font-semibold shadow-sm'
                    : 'hover:text-foreground hover:bg-card'
                }`}
              >
                {range === '24h'
                  ? 'Last 24h'
                  : range === '7d'
                  ? 'Last 7d'
                  : range === '30d'
                  ? 'Last 30d'
                  : range === '90d'
                  ? 'Last 90d'
                  : 'Custom'}
              </button>
            ))}
          </div>

          <button
            type="button"
            onClick={() => fetchAnalytics()}
            disabled={isLoading}
            className="flex items-center gap-1.5 rounded-lg border border-border bg-card/80 px-3 py-1.5 text-xs font-mono font-medium text-foreground hover:bg-card hover:border-input-strong transition-all shadow-sm disabled:opacity-50"
            title="Refresh analytics"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${isLoading ? 'animate-spin' : ''}`} />
            Refresh
          </button>
        </div>
      </div>

      {/* Custom Date Range Picker Bar (when timeRange === 'custom') */}
      {timeRange === 'custom' && (
        <div className="flex flex-wrap items-center gap-3 p-3 bg-card/70 border border-border rounded-xl text-xs text-foreground backdrop-blur-sm shadow-sm">
          <div className="flex items-center gap-1.5 text-cyan font-mono font-medium">
            <Calendar className="w-4 h-4" />
            <span>Custom Range:</span>
          </div>
          <div className="flex items-center gap-2 font-mono">
            <label htmlFor="custom-from" className="text-muted-foreground">From:</label>
            <input
              id="custom-from"
              type="date"
              value={customStartDate}
              max={new Date().toISOString().split('T')[0]}
              onChange={(e) => setCustomStartDate(e.target.value)}
              className="bg-background/80 border border-border rounded-lg px-2.5 py-1 text-foreground text-xs focus:outline-none focus:border-primary shadow-inner"
            />
          </div>
          <div className="flex items-center gap-2 font-mono">
            <label htmlFor="custom-to" className="text-muted-foreground">To:</label>
            <input
              id="custom-to"
              type="date"
              value={customEndDate}
              max={new Date().toISOString().split('T')[0]}
              onChange={(e) => setCustomEndDate(e.target.value)}
              className="bg-background/80 border border-border rounded-lg px-2.5 py-1 text-foreground text-xs focus:outline-none focus:border-primary shadow-inner"
            />
          </div>
          <button
            type="button"
            onClick={() => fetchAnalytics('custom')}
            disabled={isLoading}
            className={ds.button.primary}
          >
            Apply Range
          </button>
          {customDateError && (
            <span className="text-destructive font-mono font-medium ml-2">{customDateError}</span>
          )}
        </div>
      )}

      {/* Error state */}
      {errorMessage && (
        <div className="rounded-xl border border-destructive/40 bg-destructive/10 p-4 text-sm text-destructive flex items-center justify-between">
          <div className="flex items-center gap-2">
            <AlertCircle className="h-4 w-4 text-destructive flex-shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => fetchAnalytics()}
            className={ds.button.outline}
          >
            Retry
          </button>
        </div>
      )}

      {/* Loading Skeleton */}
      {isLoading && !analytics && (
        <div className="space-y-6 animate-pulse">
          <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
            {[1, 2, 3, 4, 5, 6, 7, 8].map((i) => (
              <div key={i} className="h-24 rounded-xl bg-card/60 border border-border/60" />
            ))}
          </div>
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            <div className="h-64 rounded-xl bg-card/60 border border-border/60" />
            <div className="lg:col-span-2 h-64 rounded-xl bg-card/60 border border-border/60" />
          </div>
        </div>
      )}

      {/* Empty State */}
      {!isLoading && analytics && analytics.totalExecutions === 0 && analytics.totalSuiteExecutions === 0 && (
        <div className={`flex flex-col items-center justify-center rounded-2xl border border-dashed border-border/80 p-12 text-center bg-[var(--surface-card-muted)]`}>
          <BarChart3 className="h-12 w-12 text-muted-foreground/50 mb-3" />
          <h3 className="text-base font-semibold text-foreground">No Execution History Found</h3>
          <p className="text-xs text-muted-foreground max-w-sm mt-1">
            Run test cases or test suites to populate analytics, reliability trends, and performance metrics.
          </p>
        </div>
      )}

      {/* Main Content Dashboard */}
      {analytics && (analytics.totalExecutions > 0 || analytics.totalSuiteExecutions > 0) && (
        <BlurFade duration={0.35} offset={8}>
          {/* A. Summary KPI Cards */}
          <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-8 gap-3">
            {/* 1. Total Executions */}
            <SpotlightCard className={`relative p-3.5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Total Runs</div>
              <div className="mt-1 text-2xl font-bold font-mono text-foreground">
                <CountUp to={analytics.totalExecutions} />
              </div>
              <div className="mt-1">
                {renderTrendBadge(analytics.periodComparison?.totalExecutionsDeltaPercent, false)}
              </div>
            </SpotlightCard>

            {/* 2. Passed */}
            <SpotlightCard className={`relative p-3.5 ${ds.card.base}`} spotlightColor="rgba(16, 185, 129, 0.14)">
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Passed</div>
              <div className="mt-1 text-2xl font-bold font-mono text-emerald-400">
                <CountUp to={analytics.passedExecutions} />
              </div>
              <div className="mt-1 font-mono text-[10.5px] text-muted-foreground">Successful runs</div>
            </SpotlightCard>

            {/* 3. Failed */}
            <SpotlightCard className={`relative p-3.5 ${ds.card.base}`} spotlightColor="rgba(244, 63, 94, 0.14)">
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Failed</div>
              <div className="mt-1 text-2xl font-bold font-mono text-rose-400">
                <CountUp to={analytics.failedExecutions} />
              </div>
              <div className="mt-1">
                {renderTrendBadge(analytics.periodComparison?.failedExecutionsDeltaPercent, true)}
              </div>
            </SpotlightCard>

            {/* 4. Errors */}
            <div className={`relative p-3.5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Errors</div>
              <div className="mt-1 text-2xl font-bold font-mono text-amber-700 dark:text-amber-400">
                {analytics.errorExecutions}
              </div>
              <div className="mt-1 font-mono text-[10.5px] text-muted-foreground">System/Timeout</div>
            </div>

            {/* 5. Pass Rate */}
            <div className={`relative p-3.5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="flex items-center justify-between gap-2">
                <div>
                  <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Pass Rate</div>
                  <div className="mt-1 text-2xl font-bold font-mono text-primary">
                    {analytics.passRate !== null ? `${analytics.passRate}%` : '—'}
                  </div>
                </div>
                {analytics.passRate !== null && (
                  <AnimatedCircularProgressBar
                    value={analytics.passRate}
                    max={100}
                    min={0}
                    gaugePrimaryColor="var(--primary)"
                    gaugeSecondaryColor="var(--border)"
                    className="size-11 text-[10px] text-foreground shrink-0"
                  />
                )}
              </div>
              <div className="mt-1">
                {renderTrendBadge(analytics.periodComparison?.passRateDelta, false, 'pp')}
              </div>
            </div>

            {/* 6. Test Cases */}
            <div className={`relative p-3.5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Unique Tests</div>
              <div className="mt-1 text-2xl font-bold font-mono text-foreground">
                {analytics.totalDistinctTestCases}
              </div>
              <div className="mt-1 font-mono text-[10.5px] text-muted-foreground">Covered in runs</div>
            </div>

            {/* 7. Iterations */}
            <div className={`relative p-3.5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Iterations</div>
              <div className="mt-1 text-2xl font-bold font-mono text-cyan">
                {analytics.totalIterationsExecuted}
              </div>
              <div className="mt-1 font-mono text-[10.5px] text-muted-foreground">Data-driven runs</div>
            </div>

            {/* 8. Avg Duration */}
            <div className={`relative p-3.5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">Avg Duration</div>
              <div className="mt-1 text-xl font-bold font-mono text-foreground">
                {formatDuration(analytics.averageDurationMs)}
              </div>
              <div className="mt-1">
                {renderTrendBadge(analytics.periodComparison?.averageDurationDeltaPercent, true)}
              </div>
            </div>
          </div>

          {/* Suite Execution Health Banner */}
          {analytics.totalSuiteExecutions > 0 && (
            <div className="rounded-xl border border-primary/20 bg-primary/5 p-4 flex flex-wrap items-center justify-between gap-4 text-xs backdrop-blur-sm">
              <div className="flex items-center gap-2.5">
                <Layers className="h-4 w-4 text-primary" />
                <span className="font-mono font-semibold text-primary">Suite Runs Summary</span>
                <span className="text-muted-foreground">
                  (Evaluated independently from test-case iterations to avoid double-counting)
                </span>
              </div>
              <div className="flex items-center gap-6 text-foreground font-mono">
                <div>
                  Total Suite Runs:{' '}
                  <span className="font-bold text-foreground">{analytics.totalSuiteExecutions}</span>
                </div>
                <div>
                  Suite Pass Rate:{' '}
                  <span className="font-bold text-emerald-700 dark:text-emerald-400">
                    {analytics.suitePassRate !== null ? `${analytics.suitePassRate}%` : '—'}
                  </span>
                </div>
                <div>
                  Avg Suite Duration:{' '}
                  <span className="font-bold text-foreground">
                    {formatDuration(analytics.averageSuiteDurationMs)}
                  </span>
                </div>
              </div>
            </div>
          )}

          {/* Charts Row: Outcome Distribution (Donut) + Volume/Trend (Time-Series) */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* B. Outcome Distribution Donut */}
            <div className={`p-5 ${ds.card.base} flex flex-col justify-between`}>
              <TopCardHighlight />
              <div>
                <div className="flex items-center justify-between pb-3 border-b border-border">
                  <h3 className="text-xs font-mono uppercase tracking-wider font-semibold text-foreground">Outcome Distribution</h3>
                  {selectedStatusFilter && (
                    <button
                      type="button"
                      onClick={() => setSelectedStatusFilter(null)}
                      className="text-[11px] font-mono text-primary hover:underline"
                    >
                      Clear Filter
                    </button>
                  )}
                </div>
                <div className="my-4 flex items-center justify-center">
                  <DonutChart
                    segments={analytics.outcomeDistribution.map((item) => ({
                      id: item.status,
                      label: item.status,
                      value: item.count,
                      color:
                        item.status === 'PASSED'
                          ? '#10b981'
                          : item.status === 'FAILED'
                          ? '#ef4444'
                          : item.status === 'ERROR'
                          ? '#f59e0b'
                          : '#64748b',
                    }))}
                    size={230}
                    thickness={26}
                    showLegend={false}
                    centerValue={String(
                      analytics.outcomeDistribution.reduce((acc, cur) => acc + cur.count, 0)
                    )}
                    centerSubtext="completed"
                    onSegmentClick={(seg) => handleOutcomeClick(seg.id || seg.label)}
                    selectedSegmentId={selectedStatusFilter}
                  />
                </div>
              </div>

              {/* Clickable Legend */}
              <div className="mt-4 pt-3 border-t border-border/80 space-y-1.5 text-xs font-mono">
                {analytics.outcomeDistribution.map((item) => {
                  const isSelected = selectedStatusFilter === item.status;
                  return (
                    <button
                      key={item.status}
                      type="button"
                      onClick={() => handleOutcomeClick(item.status)}
                      className={`w-full flex items-center justify-between px-2.5 py-1.5 rounded-lg transition-colors ${
                        isSelected
                          ? 'bg-primary/10 border border-primary/30 text-primary'
                          : 'hover:bg-card/80 text-muted-foreground hover:text-foreground'
                      }`}
                    >
                      <div className="flex items-center gap-2">
                        <span
                          className={`h-2.5 w-2.5 rounded-full ${
                            item.status === 'PASSED'
                              ? 'bg-emerald-500'
                              : item.status === 'FAILED'
                              ? 'bg-rose-500'
                              : item.status === 'ERROR'
                              ? 'bg-amber-500'
                              : 'bg-muted-foreground'
                          }`}
                        />
                        <span className="font-medium text-foreground">{item.status}</span>
                      </div>
                      <div className="flex items-center gap-2 font-mono">
                        <span className="text-foreground">{item.count}</span>
                        <span className="text-muted-foreground">({item.percentage}%)</span>
                      </div>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* C. Execution Volume & Reliability Time-Series */}
            <div className={`lg:col-span-2 p-5 ${ds.card.base} flex flex-col justify-between`}>
              <TopCardHighlight />
              <div>
                <div className="flex items-center justify-between pb-3 border-b border-border mb-3">
                  <h3 className="text-xs font-mono uppercase tracking-wider font-semibold text-foreground">Execution Activity & Reliability</h3>
                  <span className="text-xs font-mono text-muted-foreground">Hourly / Daily Trends</span>
                </div>
                <TimeSeriesChart buckets={analytics.timeSeries} height={230} />
              </div>
            </div>
          </div>

          {/* D & E Row: Duration Metrics + Performance Benchmarks (Slowest / Most Failure-Prone) */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* D. Duration Benchmarks */}
            <div className={`p-5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="flex items-center justify-between pb-3 border-b border-border mb-3">
                <h3 className="text-xs font-mono uppercase tracking-wider font-semibold text-foreground">Execution Durations</h3>
                <span className="text-xs font-mono text-muted-foreground">P50 / P90 Benchmarks</span>
              </div>
              <DurationBarChart
                metrics={analytics.durationMetrics}
                suiteAverageDurationMs={analytics.averageSuiteDurationMs}
              />
            </div>

            {/* E1. Slowest Test Cases */}
            <div className={`p-5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="flex items-center justify-between pb-3 border-b border-border mb-3">
                <h3 className="text-xs font-mono uppercase tracking-wider font-semibold text-foreground">Slowest Test Cases</h3>
                <span className="text-xs font-mono text-muted-foreground">Avg Duration</span>
              </div>
              {analytics.slowestTestCases.length === 0 ? (
                <div className="flex h-40 items-center justify-center text-xs text-muted-foreground">
                  No execution timing data
                </div>
              ) : (
                <div className="space-y-2">
                  {analytics.slowestTestCases.map((tc) => (
                    <div
                      key={tc.testCaseId}
                      onClick={() => onNavigateToTab?.('tests', tc.testCaseId)}
                      className="flex items-center justify-between p-2.5 rounded-lg bg-background/50 border border-border/70 hover:border-border cursor-pointer transition-all"
                      title="Click to view test case"
                    >
                      <div className="min-w-0 pr-2">
                        <div className="text-xs font-semibold text-foreground truncate hover:text-primary">
                          {tc.testCaseName}
                        </div>
                        <div className="text-[11px] text-muted-foreground">
                          {tc.executionCount} {tc.executionCount === 1 ? 'run' : 'runs'} · Max:{' '}
                          {formatDuration(tc.maxDurationMs)}
                        </div>
                      </div>
                      <div className="text-right">
                        <span className="text-xs font-mono font-semibold text-amber-700 dark:text-amber-400">
                          {formatDuration(tc.averageDurationMs)}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* E2. Most Failure-Prone Test Cases */}
            <div className={`p-5 ${ds.card.base}`}>
              <TopCardHighlight />
              <div className="flex items-center justify-between pb-3 border-b border-border mb-3">
                <h3 className="text-xs font-mono uppercase tracking-wider font-semibold text-foreground">Most Failure-Prone</h3>
                <span className="text-xs font-mono text-muted-foreground">Failure Rate</span>
              </div>
              {analytics.failureProneTestCases.length === 0 ? (
                <div className="flex h-40 items-center justify-center text-xs text-emerald-400">
                  <CheckCircle2 className="h-4 w-4 mr-1.5" /> No failures recorded in this period
                </div>
              ) : (
                <div className="space-y-2">
                  {analytics.failureProneTestCases.map((tc) => (
                    <div
                      key={tc.testCaseId}
                      onClick={() => onNavigateToTab?.('tests', tc.testCaseId)}
                      className="flex items-center justify-between p-2.5 rounded-lg bg-background/50 border border-border/70 hover:border-border cursor-pointer transition-all"
                      title="Click to view test case"
                    >
                      <div className="min-w-0 pr-2">
                        <div className="flex items-center gap-1.5">
                          <span className="text-xs font-semibold text-foreground truncate hover:text-primary">
                            {tc.testCaseName}
                          </span>
                          {tc.lowSample && (
                            <span className="rounded-md bg-muted px-1.5 py-0.5 text-[9px] font-mono text-muted-foreground">
                              Low sample
                            </span>
                          )}
                        </div>
                        <div className="text-[11px] text-muted-foreground">
                          {tc.failureCount} / {tc.executionCount} failed
                        </div>
                      </div>
                      <div className="text-right">
                        <span className="text-xs font-mono font-semibold text-rose-400">
                          {tc.failureRate}%
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* F. Recent Execution Activity */}
          <div className={`p-5 ${ds.card.base}`}>
            <TopCardHighlight />
            <div className="flex items-center justify-between pb-3 border-b border-border mb-3">
              <div className="flex items-center gap-2">
                <h3 className="text-xs font-mono uppercase tracking-wider font-semibold text-foreground">Recent Execution Activity</h3>
                {selectedStatusFilter && (
                  <span className="rounded-md bg-primary/10 text-primary border border-primary/20 px-2 py-0.5 text-xs font-mono font-medium flex items-center gap-1">
                    <Filter className="h-3 w-3" /> Filtered by: {selectedStatusFilter}
                  </span>
                )}
              </div>
              <span className="text-xs text-muted-foreground font-mono">
                Click any row to view step diagnostics & traces
              </span>
            </div>

            {filteredRecentExecutions.length === 0 ? (
              <div className="p-6 text-center text-xs text-muted-foreground font-mono">
                No recent executions matching filter.
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-border text-muted-foreground font-mono text-[11px] uppercase">
                      <th className="pb-2 font-medium">Test Case</th>
                      <th className="pb-2 font-medium">Status</th>
                      <th className="pb-2 font-medium">Started At</th>
                      <th className="pb-2 font-medium">Duration</th>
                      <th className="pb-2 font-medium">Engine</th>
                      <th className="pb-2 font-medium">Execution Mode</th>
                      <th className="pb-2 font-medium text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border/60">
                    {filteredRecentExecutions.map((item) => (
                      <tr
                        key={item.executionId}
                        onClick={() => setSelectedExecutionId(item.executionId)}
                        className="hover:bg-card/60 cursor-pointer transition-colors"
                      >
                        <td className="py-2.5 pr-2 font-medium text-foreground">
                          {item.testCaseName}
                        </td>
                        <td className="py-2.5 pr-2">
                          <span
                            className={`inline-flex items-center rounded-full px-2 py-0.5 text-[11px] font-mono font-semibold ${
                              item.status === 'PASSED'
                                ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                                : item.status === 'FAILED'
                                ? 'bg-rose-500/10 text-rose-400 border border-rose-500/20'
                                : item.status === 'ERROR'
                                ? 'bg-amber-500/10 text-amber-700 dark:text-amber-400 border border-amber-500/20'
                                : 'bg-muted/50 text-muted-foreground border border-border'
                            }`}
                          >
                            {item.status}
                          </span>
                        </td>
                        <td className="py-2.5 pr-2 text-muted-foreground font-mono">
                          {formatTimestamp(item.startTime)}
                        </td>
                        <td className="py-2.5 pr-2 font-mono text-foreground">
                          {formatDuration(item.durationMs)}
                        </td>
                        <td className="py-2.5 pr-2 text-muted-foreground font-mono">
                          {item.browser || 'Chromium'}
                        </td>
                        <td className="py-2.5 pr-2">
                          {item.dataDriven ? (
                            <span className="inline-flex items-center gap-1 rounded-md bg-cyan/10 border border-cyan/20 px-1.5 py-0.5 text-[10px] font-mono text-cyan font-medium">
                              <Database className="h-2.5 w-2.5" />
                              Iteration {item.iterationIndex || 1}/{item.totalIterations || 1}
                            </span>
                          ) : (
                            <span className="text-muted-foreground font-mono text-[11px]">Standard</span>
                          )}
                        </td>
                        <td className="py-2.5 text-right">
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              setSelectedExecutionId(item.executionId);
                            }}
                            className="text-primary hover:text-primary-foreground hover:bg-primary/20 px-2 py-1 rounded transition-colors font-medium text-xs inline-flex items-center gap-0.5"
                          >
                            Inspect <ArrowRight className="h-3 w-3" />
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </BlurFade>
      )}

      {/* Execution Results Modal Integration */}
      <ExecutionResultsModal
        isOpen={selectedExecutionId !== null}
        onClose={() => setSelectedExecutionId(null)}
        projectId={projectId}
        executionId={selectedExecutionId}
      />
    </div>
  );
};
