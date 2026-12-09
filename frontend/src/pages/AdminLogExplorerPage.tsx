import React, { useState, useEffect, useCallback, useRef } from 'react';
import { LogSource, LogEntry, LogPageResponse, LogQueryFilter, LogHistogramBucket } from '../types/logs';
import { fetchLogSources, queryLogs, getExportUrl, createLogEventSource } from '../api/adminLogs';
import { isAbortError, withAbortSignal } from '../utils/abort';
import { getUserFriendlyError } from '../utils/errorHandler';
import { LogExplorerHeader, LiveStreamStatus } from '../components/admin/logs/LogExplorerHeader';
import { LogSummaryCards } from '../components/admin/logs/LogSummaryCards';
import { LogActivityHistogram } from '../components/admin/logs/LogActivityHistogram';
import { LogSourceSidebar } from '../components/admin/logs/LogSourceSidebar';
import { LogSearchToolbar } from '../components/admin/logs/LogSearchToolbar';
import { ActiveFilterChips } from '../components/admin/logs/ActiveFilterChips';
import { LogStreamTable } from '../components/admin/logs/LogStreamTable';
import { LogRecordInspector } from '../components/admin/logs/LogRecordInspector';
import { LogContextModal } from '../components/admin/logs/LogContextModal';
import { LogVisualAnalyticsDashboard } from '../components/admin/logs/LogVisualAnalyticsDashboard';

const MAX_LIVE_CLIENT_BUFFER = 1000;

export const AdminLogExplorerPage: React.FC = () => {
  const [sources, setSources] = useState<LogSource[]>([]);
  const [selectedSource, setSelectedSource] = useState<string>('all');
  const [activeView, setActiveView] = useState<'stream' | 'analytics'>('stream');

  const [filter, setFilter] = useState<LogQueryFilter>({
    source: 'all',
    page: 0,
    size: 50,
    sortOrder: 'DESC',
  });

  const [logResponse, setLogResponse] = useState<LogPageResponse | null>(null);
  const [entries, setEntries] = useState<LogEntry[]>([]);
  const [selectedEntry, setSelectedEntry] = useState<LogEntry | null>(null);
  const [contextTargetEntry, setContextTargetEntry] = useState<LogEntry | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Live Tail streaming state
  const [liveStatus, setLiveStatus] = useState<LiveStreamStatus>('disconnected');
  const [autoScroll, setAutoScroll] = useState(true);
  const [highlightedIds, setHighlightedIds] = useState<Set<string>>(new Set());

  const eventSourceRef = useRef<EventSource | null>(null);
  const isPausedRef = useRef(false);
  const pendingLiveBuffer = useRef<LogEntry[]>([]);

  const queryAbortRef = useRef<AbortController | null>(null);

  // 1. Fetch available sources on mount
  useEffect(() => {
    const controller = new AbortController();
    withAbortSignal(controller.signal, () => fetchLogSources())
      .then((data) => {
        if (!controller.signal.aborted) setSources(data);
      })
      .catch((err) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        setError(getUserFriendlyError(err, 'Unable to load log sources. Please try again.', 'AdminLogExplorerPage.fetchSources'));
      });
    return () => {
      controller.abort();
    };
  }, []);

  // 2. Fetch historical logs when filter changes (when not in live mode)
  const loadLogs = useCallback(() => {
    queryAbortRef.current?.abort();
    const controller = new AbortController();
    queryAbortRef.current = controller;

    setIsLoading(true);
    setError(null);

    withAbortSignal(controller.signal, () => queryLogs(filter))
      .then((res) => {
        if (controller.signal.aborted) return;
        setLogResponse(res);
        setEntries(res.content);
        setIsLoading(false);
      })
      .catch((err) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        setError(getUserFriendlyError(err, 'Unable to query historical logs. Please try again.', 'AdminLogExplorerPage.queryLogs'));
        setIsLoading(false);
      });
  }, [filter]);

  useEffect(() => {
    if (liveStatus === 'disconnected') {
      loadLogs();
    }
    return () => {
      queryAbortRef.current?.abort();
    };
  }, [filter, liveStatus, loadLogs]);

  // 3. Stop stream helper
  const stopLiveTail = useCallback(() => {
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
    isPausedRef.current = false;
    pendingLiveBuffer.current = [];
    setLiveStatus('disconnected');
  }, []);

  // 4. Start Live Tail
  const startLiveTail = useCallback(() => {
    stopLiveTail();
    setLiveStatus('connecting');

    const es = createLogEventSource({
      source: selectedSource,
      levels: filter.levels,
      search: filter.search,
      correlationId: filter.correlationId,
      executionId: filter.executionId,
    });

    eventSourceRef.current = es;

    es.addEventListener('connected', () => {
      setLiveStatus('live');
    });

    es.addEventListener('log', (event: MessageEvent) => {
      try {
        const newEntry: LogEntry = JSON.parse(event.data);
        if (isPausedRef.current) {
          pendingLiveBuffer.current.push(newEntry);
        } else {
          setEntries((prev) => {
            if (prev.some((e) => e.id === newEntry.id)) {
              return prev;
            }
            const updated = [newEntry, ...prev.slice(0, MAX_LIVE_CLIENT_BUFFER - 1)];
            return updated;
          });
          setHighlightedIds((prev) => new Set(prev).add(newEntry.id));
          setTimeout(() => {
            setHighlightedIds((prev) => {
              const next = new Set(prev);
              next.delete(newEntry.id);
              return next;
            });
          }, 2000);
        }
      } catch (e) {
        console.error('Failed to parse incoming live log event', e);
      }
    });

    es.onerror = () => {
      // Reconnecting or failed
      if (es.readyState === EventSource.CLOSED) {
        stopLiveTail();
      }
    };
  }, [selectedSource, filter.levels, filter.search, filter.correlationId, filter.executionId, stopLiveTail]);

  // 5. Pause / Resume display
  const pauseLiveTail = useCallback(() => {
    isPausedRef.current = true;
    setLiveStatus('paused');
  }, []);

  const resumeLiveTail = useCallback(() => {
    isPausedRef.current = false;
    setLiveStatus('live');
    if (pendingLiveBuffer.current.length > 0) {
      const flushed = [...pendingLiveBuffer.current];
      pendingLiveBuffer.current = [];
      setEntries((prev) => {
        const prevIds = new Set(prev.map((e) => e.id));
        const newItems = flushed.filter((e) => !prevIds.has(e.id)).reverse();
        return [...newItems, ...prev].slice(0, MAX_LIVE_CLIENT_BUFFER);
      });
    }
  }, []);

  // Cleanup EventSource on unmount
  useEffect(() => {
    return () => {
      if (eventSourceRef.current) {
        eventSourceRef.current.close();
      }
    };
  }, []);

  // Handle filter changes
  const handleFilterUpdate = (updates: Partial<LogQueryFilter>) => {
    if ((updates.from !== undefined || updates.to !== undefined) && liveStatus !== 'disconnected') {
      stopLiveTail();
    }
    setFilter((prev) => {
      const next = { ...prev, ...updates };
      if (updates.logger === '' || updates.logger === undefined) delete next.logger;
      if (updates.search === '' || updates.search === undefined) delete next.search;
      return next;
    });
  };

  const handleReturnToLive = () => {
    stopLiveTail();
    handleFilterUpdate({ from: undefined, to: undefined, page: 0 });
  };

  const isHistoricalMode = !!(filter.from || filter.to);

  const handleSourceSelect = (sourceId: string) => {
    setSelectedSource(sourceId);
    handleFilterUpdate({ source: sourceId, page: 0 });
    if (liveStatus !== 'disconnected') {
      stopLiveTail();
    }
  };

  const handleResetFilters = () => {
    setSelectedSource('all');
    setFilter({
      source: 'all',
      page: 0,
      size: 50,
      sortOrder: 'DESC',
    });
    if (liveStatus !== 'disconnected') {
      stopLiveTail();
    }
  };

  const handleSeverityCardClick = (level: string) => {
    if (level === 'total') {
      handleFilterUpdate({ levels: undefined, page: 0 });
      return;
    }
    const current = filter.levels || [];
    if (current.includes(level)) {
      handleFilterUpdate({ levels: current.filter((l) => l !== level), page: 0 });
    } else {
      handleFilterUpdate({ levels: [...current, level], page: 0 });
    }
  };

  const handleHistogramBucketSelect = (bucket: LogHistogramBucket) => {
    handleFilterUpdate({
      from: bucket.bucketStart,
      to: bucket.bucketEnd,
      page: 0,
    });
  };

  const handleExport = (format: 'csv' | 'json') => {
    const url = getExportUrl(filter, format);
    window.open(url, '_blank');
  };

  return (
    <div className="flex-1 flex flex-col min-h-0 bg-slate-900 overflow-hidden select-text text-left">
      {/* Header with View Switcher */}
      <LogExplorerHeader
        selectedSource={selectedSource}
        sources={sources}
        liveStatus={liveStatus}
        autoScroll={autoScroll}
        onToggleAutoScroll={() => setAutoScroll((prev) => !prev)}
        onStartLive={startLiveTail}
        onPauseLive={pauseLiveTail}
        onResumeLive={resumeLiveTail}
        onStopLive={stopLiveTail}
        onRefresh={loadLogs}
        onExport={handleExport}
        isLoading={isLoading}
        activeView={activeView}
        onViewChange={setActiveView}
      />

      {/* Main Workspace Body with Categories Sidebar and Content Area */}
      <div className="flex-1 flex min-h-0 overflow-hidden">
        {/* Source Categories Sidebar */}
        <LogSourceSidebar
          sources={sources}
          selectedSource={selectedSource}
          onSelectSource={handleSourceSelect}
        />

        {/* Central Log Exploration Area */}
        <div className="flex-1 flex flex-col min-w-0 overflow-hidden">
          {activeView === 'analytics' ? (
            /* Grafana-Inspired Graphical Analytics Dashboard */
            <LogVisualAnalyticsDashboard
              summary={logResponse?.summary || null}
              histogram={logResponse?.histogram || []}
              entries={entries}
              sources={sources}
              selectedSource={selectedSource}
              filter={filter}
              onSelectSource={handleSourceSelect}
              onSelectSeverity={handleSeverityCardClick}
              onSelectBucket={handleHistogramBucketSelect}
              onFilterByLogger={(logger) => handleFilterUpdate({ logger, page: 0 })}
              onFilterBySearch={(term) => handleFilterUpdate({ search: term, page: 0 })}
              onFilterChange={handleFilterUpdate}
              onResetFilters={handleResetFilters}
              onViewChange={setActiveView}
              activeLevels={filter.levels}
              isLoading={isLoading}
            />
          ) : (
            /* Tabular Log Stream Explorer */
            <>
              {/* Summary Metric Cards */}
              <LogSummaryCards
                summary={logResponse?.summary || null}
                totalAvailableSources={sources.filter((s) => s.available).length}
                isLoading={isLoading}
                onSeverityClick={handleSeverityCardClick}
                activeLevels={filter.levels}
              />

              {/* Activity Volume Histogram */}
              {logResponse?.histogram && logResponse.histogram.length > 0 && (
                <LogActivityHistogram
                  histogram={logResponse.histogram}
                  onSelectBucket={handleHistogramBucketSelect}
                />
              )}

              {/* Search & Filter Toolbar */}
              <LogSearchToolbar
                filter={filter}
                onFilterChange={handleFilterUpdate}
                isHistoricalMode={isHistoricalMode}
                onReturnToLive={handleReturnToLive}
              />

              {/* Active Filter Chips */}
              <ActiveFilterChips
                filter={filter}
                onFilterChange={handleFilterUpdate}
                onResetFilters={handleResetFilters}
              />

              {/* Error Banner */}
              {error && (
                <div className="mx-4 lg:mx-6 my-2 p-3 rounded-xl bg-red-950/60 border border-red-800 text-red-300 text-xs flex items-center justify-between">
                  <span>{error}</span>
                  <button
                    type="button"
                    onClick={() => setError(null)}
                    className="text-red-400 hover:text-white text-xs underline"
                  >
                    Dismiss
                  </button>
                </div>
              )}

              {/* Central Log Stream Table - Full Width! */}
              <LogStreamTable
                entries={entries}
                selectedEntry={selectedEntry}
                onSelectEntry={(entry) => setSelectedEntry(entry)}
                isLoading={isLoading}
                page={filter.page || 0}
                totalMatches={logResponse?.totalMatches || entries.length}
                hasMore={logResponse?.hasMore || false}
                pageSize={filter.size || 50}
                onPageChange={(newPage) => handleFilterUpdate({ page: newPage })}
                isLive={liveStatus !== 'disconnected'}
                autoScroll={autoScroll}
                onAutoScrollChange={setAutoScroll}
                scanTruncated={logResponse?.scanTruncated}
                filesSearched={logResponse?.filesSearched || 0}
                archivesSearched={logResponse?.archivesSearched || 0}
                highlightedEntryIds={highlightedIds}
              />
            </>
          )}
        </div>
      </div>

      {/* Centered Modal: Log Record Inspector */}
      {selectedEntry && (
        <LogRecordInspector
          entry={selectedEntry}
          onClose={() => setSelectedEntry(null)}
          onFilterByCorrelationId={(corrId) => {
            handleFilterUpdate({ correlationId: corrId, page: 0 });
            setSelectedEntry(null);
          }}
          onFilterByExecutionId={(execId) => {
            handleFilterUpdate({ executionId: execId, page: 0 });
            setSelectedEntry(null);
          }}
          onFilterByLogger={(logger) => {
            handleFilterUpdate({ logger, page: 0 });
            setSelectedEntry(null);
          }}
          onViewContext={(entry) => setContextTargetEntry(entry)}
        />
      )}

      {/* Surrounding Context Modal */}
      {contextTargetEntry && (
        <LogContextModal
          targetEntry={contextTargetEntry}
          onClose={() => setContextTargetEntry(null)}
          onSelectEntry={(entry) => setSelectedEntry(entry)}
        />
      )}
    </div>
  );
};
