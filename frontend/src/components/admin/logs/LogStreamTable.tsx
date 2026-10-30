import React, { useEffect, useRef } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  Info,
  Bug,
  ChevronLeft,
  ChevronRight,
  FileText,
  CornerDownRight,
  Archive,
} from 'lucide-react';
import { LogEntry } from '../../../types/logs';
import { formatLogDate, formatLogTime } from '../../../utils/logFormatters';

interface LogStreamTableProps {
  entries: LogEntry[];
  selectedEntry: LogEntry | null;
  onSelectEntry: (entry: LogEntry) => void;
  isLoading: boolean;
  page: number;
  totalMatches: number;
  hasMore: boolean;
  pageSize: number;
  onPageChange: (newPage: number) => void;
  isLive: boolean;
  autoScroll: boolean;
  onAutoScrollChange?: (enabled: boolean) => void;
  scanTruncated?: boolean;
  filesSearched?: number;
  archivesSearched?: number;
  highlightedEntryIds?: Set<string>;
}

export const LogStreamTable: React.FC<LogStreamTableProps> = ({
  entries,
  selectedEntry,
  onSelectEntry,
  isLoading,
  page,
  totalMatches,
  hasMore,
  pageSize,
  onPageChange,
  isLive,
  autoScroll,
  onAutoScrollChange,
  scanTruncated = false,
  filesSearched = 0,
  archivesSearched = 0,
  highlightedEntryIds = new Set(),
}) => {
  const tableContainerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (isLive && autoScroll && tableContainerRef.current) {
      if (typeof tableContainerRef.current.scrollTo === 'function') {
        tableContainerRef.current.scrollTo({ top: 0, behavior: 'smooth' });
      } else {
        tableContainerRef.current.scrollTop = 0;
      }
    }
  }, [entries, isLive, autoScroll]);

  const handleScroll = () => {
    if (!tableContainerRef.current || !isLive || !autoScroll) return;
    const { scrollTop } = tableContainerRef.current;
    if (scrollTop > 40 && onAutoScrollChange) {
      onAutoScrollChange(false);
    }
  };

  const getSeverityBadge = (level: string) => {
    const lvl = level ? level.toUpperCase() : 'INFO';
    switch (lvl) {
      case 'ERROR':
      case 'FATAL':
        return (
          <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-red-500/15 text-red-400 border border-red-500/30">
            <AlertCircle className="w-2.5 h-2.5 shrink-0" />
            <span>{lvl}</span>
          </span>
        );
      case 'WARN':
        return (
          <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-amber-500/15 text-amber-300 border border-amber-500/30">
            <AlertTriangle className="w-2.5 h-2.5 shrink-0" />
            <span>{lvl}</span>
          </span>
        );
      case 'INFO':
        return (
          <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-mono font-medium bg-sky-500/15 text-sky-300 border border-sky-500/30">
            <Info className="w-2.5 h-2.5 shrink-0" />
            <span>{lvl}</span>
          </span>
        );
      case 'DEBUG':
        return (
          <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-mono font-medium bg-slate-800 text-slate-400 border border-slate-700">
            <Bug className="w-2.5 h-2.5 shrink-0" />
            <span>{lvl}</span>
          </span>
        );
      case 'TRACE':
      default:
        return (
          <span className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-mono text-slate-500 bg-slate-900 border border-slate-800">
            {lvl}
          </span>
        );
    }
  };

  const totalPages = Math.ceil(totalMatches / pageSize) || 1;

  return (
    <div className="flex-1 flex flex-col min-h-0 bg-slate-950 overflow-hidden">
      {/* Scan Limit Alert Banner */}
      {scanTruncated && (
        <div className="px-4 py-2 bg-amber-950/40 border-b border-amber-800/50 flex items-center gap-2 text-xs text-amber-300 font-sans select-none">
          <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
          <span>
            <strong>Historical scan limit reached (20,000 events).</strong> Showing the most recent matching events; earlier records may be omitted. Narrow your time range or filters for complete results.
          </span>
        </div>
      )}

      {/* Table Container */}
      <div
        ref={tableContainerRef}
        onScroll={handleScroll}
        className="flex-1 overflow-y-auto font-mono text-xs"
      >
        <table className="w-full border-collapse text-left">
          <thead className="sticky top-0 z-10 bg-slate-900 border-b border-slate-800 text-[11px] font-semibold text-slate-400 uppercase tracking-wider select-none">
            <tr>
              <th className="py-2.5 px-3 w-36">Date & Time</th>
              <th className="py-2.5 px-3 w-24">Level</th>
              <th className="py-2.5 px-3 w-32">Source</th>
              <th className="py-2.5 px-3 w-48 hidden md:table-cell">Logger</th>
              <th className="py-2.5 px-3">Message</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-850">
            {isLoading && entries.length === 0 ? (
              // Loading Skeleton
              Array.from({ length: 12 }).map((_, i) => (
                <tr key={i} className="animate-pulse">
                  <td className="py-2.5 px-3"><div className="h-3.5 bg-slate-800 rounded w-20" /></td>
                  <td className="py-2.5 px-3"><div className="h-3.5 bg-slate-800 rounded w-14" /></td>
                  <td className="py-2.5 px-3"><div className="h-3.5 bg-slate-800 rounded w-24" /></td>
                  <td className="py-2.5 px-3 hidden md:table-cell"><div className="h-3.5 bg-slate-800 rounded w-36" /></td>
                  <td className="py-2.5 px-3"><div className="h-3.5 bg-slate-800 rounded w-3/4" /></td>
                </tr>
              ))
            ) : entries.length === 0 ? (
              <tr>
                <td colSpan={5} className="py-16 text-center text-slate-500 font-sans">
                  <FileText className="w-8 h-8 mx-auto mb-2 text-slate-600 opacity-60" />
                  <p className="text-sm font-medium text-slate-400">No log entries found</p>
                  <p className="text-xs text-slate-500 mt-1">
                    Try adjusting your search criteria, time range, or selected category.
                  </p>
                </td>
              </tr>
            ) : (
              entries.map((entry) => {
                const isSelected = selectedEntry?.id === entry.id;
                const isNew = highlightedEntryIds.has(entry.id);
                const hasException = !!(entry.exception || entry.stackTrace);

                return (
                  <tr
                    key={entry.id}
                    onClick={() => {
                      onSelectEntry(entry);
                    }}
                    data-testid="log-entry-row"
                    title="Click to inspect full event details and stack trace in modal"
                    className={`cursor-pointer transition-all duration-150 group ${
                      isSelected
                        ? 'bg-brand-500/15 border-l-2 border-brand-400'
                        : isNew
                        ? 'bg-emerald-500/10'
                        : 'hover:bg-slate-850/90'
                    }`}
                  >
                    {/* Timestamp: Date & Time */}
                    <td
                      className="py-2 px-3 whitespace-nowrap"
                      title={entry.timestamp}
                    >
                      <div className="flex flex-col">
                        <span className="text-slate-400 font-mono text-[10px] leading-tight">
                          {formatLogDate(entry.timestamp)}
                        </span>
                        <span className="text-slate-200 font-mono font-bold text-xs leading-tight">
                          {formatLogTime(entry.timestamp, true)}
                        </span>
                      </div>
                    </td>

                    {/* Level */}
                    <td className="py-2 px-3 whitespace-nowrap">
                      {getSeverityBadge(entry.level)}
                    </td>

                    {/* Source */}
                    <td className="py-2 px-3 text-slate-400 whitespace-nowrap text-[11px]">
                      <span className="px-2 py-0.5 rounded-md bg-slate-900 border border-slate-800 text-slate-300 font-medium">
                        {entry.source}
                      </span>
                    </td>

                    {/* Logger */}
                    <td
                      className="py-2 px-3 text-slate-400 truncate max-w-xs text-[11px] hidden md:table-cell"
                      title={entry.logger}
                    >
                      {entry.logger ? entry.logger.split('.').pop() || entry.logger : '—'}
                    </td>

                    {/* Message & Context Pills */}
                    <td className="py-2 px-3 text-slate-200">
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-center gap-2 flex-wrap min-w-0">
                          <span className="break-all font-sans text-xs">
                            {entry.message}
                          </span>

                          {hasException && (
                            <span
                              className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-mono bg-red-950/80 text-red-300 border border-red-800/80 shrink-0"
                              title="Application exception details attached"
                            >
                              <CornerDownRight className="w-2.5 h-2.5" />
                              <span>{entry.exception ? entry.exception.split('.').pop() : 'Exception'}</span>
                            </span>
                          )}

                          {entry.correlationId && (
                            <span
                              className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-mono bg-purple-950/60 text-purple-300 border border-purple-800/60 shrink-0"
                              title={`Correlation ID: ${entry.correlationId}`}
                            >
                              corr:{entry.correlationId.slice(0, 8)}...
                            </span>
                          )}

                          {entry.executionId && (
                            <span
                              className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-mono bg-indigo-950/60 text-indigo-300 border border-indigo-800/60 shrink-0"
                              title={`Execution ID: ${entry.executionId}`}
                            >
                              exec:{entry.executionId.slice(0, 8)}...
                            </span>
                          )}
                        </div>

                        {/* Quick hover inspect indicator */}
                        <div className="shrink-0 opacity-0 group-hover:opacity-100 transition-opacity">
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-lg bg-brand-500/15 text-brand-300 border border-brand-500/30 text-[10px] font-sans font-medium">
                            Inspect
                          </span>
                        </div>
                      </div>
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      {/* Pagination Footer */}
      {!isLive && totalMatches > 0 && (
        <div className="flex items-center justify-between px-4 py-2 bg-slate-900 border-t border-slate-800 text-xs text-slate-400 select-none">
          <div className="font-sans flex items-center gap-3">
            <span>
              Showing{' '}
              <span className="font-semibold text-slate-200">
                {page * pageSize + 1}
              </span>{' '}
              to{' '}
              <span className="font-semibold text-slate-200">
                {Math.min((page + 1) * pageSize, totalMatches)}
              </span>{' '}
              of <span className="font-semibold text-slate-200">{totalMatches}</span> entries
            </span>
            {archivesSearched > 0 && (
              <span className="hidden sm:inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] bg-slate-950 border border-slate-800 text-slate-400">
                <Archive className="w-3 h-3 text-brand-400" />
                <span>
                  Searched {filesSearched} files ({archivesSearched} archive{archivesSearched === 1 ? '' : 's'})
                </span>
              </span>
            )}
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={page === 0 || isLoading}
              onClick={() => onPageChange(page - 1)}
              className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 disabled:opacity-40 disabled:hover:bg-slate-800"
              title="Previous Page"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="font-mono text-slate-300 px-1">
              Page {page + 1} of {totalPages}
            </span>
            <button
              type="button"
              disabled={!hasMore || isLoading}
              onClick={() => onPageChange(page + 1)}
              className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 disabled:opacity-40 disabled:hover:bg-slate-800"
              title="Next Page"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
