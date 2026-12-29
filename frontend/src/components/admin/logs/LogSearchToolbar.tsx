import React, { useState, useRef, useEffect } from 'react';
import {
  Search,
  X,
  Clock,
  Calendar,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  SlidersHorizontal,
  RotateCcw,
} from 'lucide-react';
import { LogQueryFilter } from '../../../types/logs';
import {
  formatLogDate,
  getBrowserTimezone,
  getCalendarDayRange,
  shiftDateYmd,
  getTodayYmd,
} from '../../../utils/logFormatters';

interface LogSearchToolbarProps {
  filter: LogQueryFilter;
  onFilterChange: (updates: Partial<LogQueryFilter>) => void;
  isHistoricalMode?: boolean;
  onReturnToLive?: () => void;
}

const TIME_PRESETS = [
  { label: 'All Time', durationMs: null },
  { label: 'Last 5 minutes', durationMs: 5 * 60 * 1000 },
  { label: 'Last 15 minutes', durationMs: 15 * 60 * 1000 },
  { label: 'Last 1 hour', durationMs: 60 * 60 * 1000 },
  { label: 'Last 6 hours', durationMs: 6 * 60 * 60 * 1000 },
  { label: 'Last 24 hours', durationMs: 24 * 60 * 60 * 1000 },
];

export const LogSearchToolbar: React.FC<LogSearchToolbarProps> = ({
  filter,
  onFilterChange,
  isHistoricalMode = false,
  onReturnToLive,
}) => {
  const [searchInput, setSearchInput] = useState(filter.search || '');
  const [isTimeDropdownOpen, setIsTimeDropdownOpen] = useState(false);
  const [isAdvancedOpen, setIsAdvancedOpen] = useState(false);
  const [activeTab, setActiveTab] = useState<'presets' | 'singleDay' | 'custom'>('presets');

  // Single-day picker state (YYYY-MM-DD)
  const todayYmd = getTodayYmd();
  const [selectedDayYmd, setSelectedDayYmd] = useState(todayYmd);

  // Custom datetime-local state
  const [customStart, setCustomStart] = useState('');
  const [customEnd, setCustomEnd] = useState('');

  // Active display label
  const [activeTimeLabel, setActiveTimeLabel] = useState('All Time');

  const timeRef = useRef<HTMLDivElement>(null);
  const advancedRef = useRef<HTMLDivElement>(null);

  // Sync search input if cleared externally
  useEffect(() => {
    setSearchInput(filter.search || '');
  }, [filter.search]);

  // Sync activeTimeLabel based on filter.from / filter.to
  useEffect(() => {
    if (!filter.from && !filter.to) {
      setActiveTimeLabel('All Time');
    } else if (filter.from && filter.to) {
      const fromD = formatLogDate(filter.from);
      const toD = formatLogDate(filter.to);
      if (fromD === toD) {
        setActiveTimeLabel(`${fromD}`);
      } else {
        setActiveTimeLabel(`${fromD} – ${toD}`);
      }
    } else if (filter.from) {
      setActiveTimeLabel(`From ${formatLogDate(filter.from)}`);
    } else if (filter.to) {
      setActiveTimeLabel(`Until ${formatLogDate(filter.to)}`);
    }
  }, [filter.from, filter.to]);

  // Handle outside clicks
  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (timeRef.current && !timeRef.current.contains(e.target as Node)) {
        setIsTimeDropdownOpen(false);
      }
      if (advancedRef.current && !advancedRef.current.contains(e.target as Node)) {
        setIsAdvancedOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  // Search submit
  const handleSearchKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter') {
      onFilterChange({ search: searchInput.trim() || undefined, page: 0 });
    }
  };

  const handleApplySearch = () => {
    onFilterChange({ search: searchInput.trim() || undefined, page: 0 });
  };

  const handleClearSearch = () => {
    setSearchInput('');
    onFilterChange({ search: undefined, page: 0 });
  };

  const handleToggleLevel = (level: string) => {
    const current = filter.levels || [];
    let updated: string[];
    if (current.includes(level)) {
      updated = current.filter((l) => l !== level);
    } else {
      updated = [...current, level];
    }
    onFilterChange({ levels: updated.length > 0 ? updated : undefined, page: 0 });
  };

  // Preset selection
  const handleSelectPreset = (preset: typeof TIME_PRESETS[0]) => {
    setActiveTimeLabel(preset.label);
    setIsTimeDropdownOpen(false);

    if (preset.durationMs === null) {
      onFilterChange({ from: undefined, to: undefined, page: 0 });
    } else {
      const to = new Date().toISOString();
      const from = new Date(Date.now() - preset.durationMs).toISOString();
      onFilterChange({ from, to, page: 0 });
    }
  };

  // Single Day selection
  const handleApplySingleDay = (dateYmd: string) => {
    setSelectedDayYmd(dateYmd);
    const { from, to } = getCalendarDayRange(dateYmd);
    setActiveTimeLabel(formatLogDate(from));
    setIsTimeDropdownOpen(false);
    onFilterChange({ from, to, page: 0 });
  };

  const handleShiftDay = (delta: number) => {
    const nextDate = shiftDateYmd(selectedDayYmd, delta);
    if (nextDate > todayYmd) return; // Disallow future dates
    handleApplySingleDay(nextDate);
  };

  // Custom range submit
  const handleApplyCustomRange = (e: React.FormEvent) => {
    e.preventDefault();
    if (!customStart) return;

    const fromIso = new Date(customStart).toISOString();
    const toIso = customEnd ? new Date(customEnd).toISOString() : new Date().toISOString();

    setActiveTimeLabel(`${formatLogDate(fromIso)} – ${formatLogDate(toIso)}`);
    setIsTimeDropdownOpen(false);
    onFilterChange({ from: fromIso, to: toIso, page: 0 });
  };

  const isLevelActive = (lvl: string) => (filter.levels || []).includes(lvl);

  const hasAdvancedFilters = !!(
    filter.correlationId ||
    filter.executionId ||
    filter.projectId ||
    filter.testCaseId ||
    filter.suiteId ||
    filter.logger ||
    filter.nodeId
  );

  return (
    <div className="px-4 lg:px-6 py-3 border-b border-border bg-card/85 flex flex-col gap-3">
      <div className="flex flex-col xl:flex-row items-stretch xl:items-center justify-between gap-2.5">
        {/* Left Side: Search Bar & Severity Level Buttons */}
        <div className="flex flex-1 flex-col sm:flex-row items-stretch sm:items-center gap-2.5">
          {/* Search Bar */}
          <div className="relative flex-1 min-w-[200px]">
            <Search className="w-4 h-4 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              onKeyDown={handleSearchKeyDown}
              placeholder="Search messages, loggers, stack traces... (Press Enter)"
              className="w-full pl-9 pr-16 py-2 text-xs bg-surface border border-border rounded-xl text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 shadow-inner"
            />
            {searchInput && (
              <button
                type="button"
                onClick={handleClearSearch}
                className="absolute right-9 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                title="Clear search"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
            <button
              type="button"
              onClick={handleApplySearch}
              className="absolute right-2 top-1/2 -translate-y-1/2 px-2 py-0.5 rounded text-[10px] font-semibold bg-brand-500/20 text-brand-300 hover:bg-brand-500/30"
            >
              Find
            </button>
          </div>

          {/* Severity Level Buttons */}
          <div className="flex items-center gap-1 bg-surface border border-border p-1 rounded-xl shrink-0 overflow-x-auto">
            {[
              { id: 'ERROR', label: 'ERROR', color: 'text-red-400', activeBg: 'bg-red-500/20 text-red-300 border-red-500/30' },
              { id: 'WARN', label: 'WARN', color: 'text-amber-400', activeBg: 'bg-amber-500/20 text-amber-300 border-amber-500/30' },
              { id: 'INFO', label: 'INFO', color: 'text-sky-400', activeBg: 'bg-sky-500/20 text-sky-300 border-sky-500/30' },
              { id: 'DEBUG', label: 'DEBUG', color: 'text-muted-foreground', activeBg: 'bg-surface-raised text-foreground border-border' },
              { id: 'TRACE', label: 'TRACE', color: 'text-muted-foreground', activeBg: 'bg-surface-raised text-foreground/85 border-border' },
            ].map((lvl) => {
              const active = isLevelActive(lvl.id);
              return (
                <button
                  key={lvl.id}
                  type="button"
                  onClick={() => handleToggleLevel(lvl.id)}
                  className={`px-2 py-1 rounded-lg text-[11px] font-mono font-medium border transition-colors ${
                    active
                      ? lvl.activeBg
                      : 'border-transparent text-muted-foreground hover:text-foreground hover:bg-card'
                  }`}
                >
                  {lvl.label}
                </button>
              );
            })}
          </div>
        </div>

        {/* Right Side: Historical Date Controls & Advanced Filters */}
        <div className="flex items-center gap-2 flex-wrap shrink-0">
          {/* Day Stepper Controls (Active when a date range or historical mode is active) */}
          {(filter.from || isHistoricalMode) && (
            <div className="flex items-center bg-surface border border-border rounded-xl p-0.5 shadow-inner">
              <button
                type="button"
                onClick={() => handleShiftDay(-1)}
                title="Previous Day"
                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <ChevronLeft className="w-3.5 h-3.5" />
              </button>
              <span className="px-2 font-mono text-[11px] text-foreground/85 font-medium select-none">
                {activeTimeLabel}
              </span>
              <button
                type="button"
                onClick={() => handleShiftDay(1)}
                disabled={selectedDayYmd >= todayYmd}
                title="Next Day"
                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors disabled:opacity-30 disabled:hover:bg-transparent"
              >
                <ChevronRight className="w-3.5 h-3.5" />
              </button>
            </div>
          )}

          {/* Time & Historical Date Dropdown */}
          <div className="relative shrink-0" ref={timeRef}>
            <button
              type="button"
              onClick={() => setIsTimeDropdownOpen((prev) => !prev)}
              aria-label="Time and Date Range Selector"
              className={`flex items-center gap-2 px-3 py-2 rounded-xl border text-xs font-medium transition-colors ${
                isHistoricalMode
                  ? 'bg-amber-500/10 border-amber-500/30 text-amber-300 hover:border-amber-500/50'
                  : 'bg-surface border-border text-foreground hover:border-border'
              }`}
            >
              {isHistoricalMode ? (
                <Calendar className="w-3.5 h-3.5 text-amber-400" />
              ) : (
                <Clock className="w-3.5 h-3.5 text-muted-foreground" />
              )}
              <span className="max-w-[140px] truncate">{activeTimeLabel}</span>
              <ChevronDown className="w-3.5 h-3.5 text-muted-foreground" />
            </button>

            {isTimeDropdownOpen && (
              <div className="absolute right-0 mt-1.5 w-80 rounded-2xl bg-card border border-border shadow-2xl z-50 overflow-hidden animate-fadeIn text-left">
                {/* Popover Header Tabs */}
                <div className="flex border-b border-border bg-surface/60 p-1">
                  <button
                    type="button"
                    onClick={() => setActiveTab('presets')}
                    className={`flex-1 py-1.5 text-xs font-semibold rounded-lg transition-colors ${
                      activeTab === 'presets'
                        ? 'bg-surface-raised text-foreground shadow-sm'
                        : 'text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    Presets
                  </button>
                  <button
                    type="button"
                    onClick={() => setActiveTab('singleDay')}
                    className={`flex-1 py-1.5 text-xs font-semibold rounded-lg transition-colors ${
                      activeTab === 'singleDay'
                        ? 'bg-surface-raised text-foreground shadow-sm'
                        : 'text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    Single Day
                  </button>
                  <button
                    type="button"
                    onClick={() => setActiveTab('custom')}
                    className={`flex-1 py-1.5 text-xs font-semibold rounded-lg transition-colors ${
                      activeTab === 'custom'
                        ? 'bg-surface-raised text-foreground shadow-sm'
                        : 'text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    Custom Range
                  </button>
                </div>

                {/* Tab 1: Relative Presets */}
                {activeTab === 'presets' && (
                  <div className="p-2 space-y-1">
                    {TIME_PRESETS.map((preset) => (
                      <button
                        key={preset.label}
                        type="button"
                        onClick={() => handleSelectPreset(preset)}
                        className={`w-full flex items-center justify-between px-3 py-2 rounded-xl text-xs transition-colors ${
                          activeTimeLabel === preset.label
                            ? 'bg-brand-500/15 text-brand-300 font-bold'
                            : 'text-foreground/85 hover:bg-surface-raised'
                        }`}
                      >
                        <span>{preset.label}</span>
                        {preset.durationMs === null && (
                          <span className="text-[10px] text-muted-foreground">Live Active</span>
                        )}
                      </button>
                    ))}
                  </div>
                )}

                {/* Tab 2: Single Day Selection */}
                {activeTab === 'singleDay' && (
                  <div className="p-3 space-y-3">
                    <div>
                      <label className="block text-[11px] font-semibold uppercase tracking-wider text-muted-foreground mb-1.5">
                        Select Calendar Day
                      </label>
                      <input
                        type="date"
                        value={selectedDayYmd}
                        max={todayYmd}
                        onChange={(e) => setSelectedDayYmd(e.target.value)}
                        className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground font-mono focus:outline-none focus:border-brand-500 shadow-inner"
                      />
                    </div>

                    {/* Quick Relative Day Buttons */}
                    <div>
                      <span className="block text-[10px] text-muted-foreground mb-1">Quick Select:</span>
                      <div className="grid grid-cols-2 gap-1.5">
                        <button
                          type="button"
                          onClick={() => handleApplySingleDay(todayYmd)}
                          className="px-2.5 py-1.5 rounded-lg bg-surface border border-border text-[11px] text-foreground/85 hover:bg-surface-raised hover:text-foreground"
                        >
                          Today ({todayYmd})
                        </button>
                        <button
                          type="button"
                          onClick={() => handleApplySingleDay(shiftDateYmd(todayYmd, -1))}
                          className="px-2.5 py-1.5 rounded-lg bg-surface border border-border text-[11px] text-foreground/85 hover:bg-surface-raised hover:text-foreground"
                        >
                          Yesterday
                        </button>
                        <button
                          type="button"
                          onClick={() => handleApplySingleDay(shiftDateYmd(todayYmd, -2))}
                          className="px-2.5 py-1.5 rounded-lg bg-surface border border-border text-[11px] text-foreground/85 hover:bg-surface-raised hover:text-foreground"
                        >
                          2 days ago
                        </button>
                        <button
                          type="button"
                          onClick={() => handleApplySingleDay(shiftDateYmd(todayYmd, -7))}
                          className="px-2.5 py-1.5 rounded-lg bg-surface border border-border text-[11px] text-foreground/85 hover:bg-surface-raised hover:text-foreground"
                        >
                          7 days ago
                        </button>
                      </div>
                    </div>

                    <button
                      type="button"
                      onClick={() => handleApplySingleDay(selectedDayYmd)}
                      className="w-full py-2 bg-brand-500 text-slate-950 font-bold rounded-xl text-xs hover:bg-brand-400 transition-colors shadow"
                    >
                      Browse Logs for {selectedDayYmd}
                    </button>
                  </div>
                )}

                {/* Tab 3: Custom Date & Time Range */}
                {activeTab === 'custom' && (
                  <form onSubmit={handleApplyCustomRange} className="p-3 space-y-3">
                    <div>
                      <label className="block text-[11px] font-semibold text-muted-foreground mb-1">
                        Start Date & Time
                      </label>
                      <input
                        type="datetime-local"
                        required
                        value={customStart}
                        onChange={(e) => setCustomStart(e.target.value)}
                        className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-xl text-xs text-foreground font-mono focus:outline-none focus:border-brand-500 shadow-inner"
                      />
                    </div>
                    <div>
                      <label className="block text-[11px] font-semibold text-muted-foreground mb-1">
                        End Date & Time
                      </label>
                      <input
                        type="datetime-local"
                        value={customEnd}
                        onChange={(e) => setCustomEnd(e.target.value)}
                        className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-xl text-xs text-foreground font-mono focus:outline-none focus:border-brand-500 shadow-inner"
                      />
                    </div>
                    <button
                      type="submit"
                      className="w-full py-2 bg-brand-500 text-slate-950 font-bold rounded-xl text-xs hover:bg-brand-400 transition-colors shadow"
                    >
                      Apply Custom Range
                    </button>
                  </form>
                )}

                {/* Popover Footer with Timezone Note */}
                <div className="px-3 py-2 bg-surface/80 border-t border-border/70 text-[10px] text-muted-foreground flex items-center justify-between">
                  <span>Timezone: {getBrowserTimezone()}</span>
                  <button
                    type="button"
                    onClick={() => {
                      handleSelectPreset(TIME_PRESETS[0]);
                    }}
                    className="text-brand-400 hover:text-brand-300 font-medium"
                  >
                    Reset to Latest
                  </button>
                </div>
              </div>
            )}
          </div>

          {/* Return to Live Tail Button if in Historical Mode */}
          {isHistoricalMode && (
            <button
              type="button"
              onClick={onReturnToLive}
              title="Return to latest live activity"
              className="flex items-center gap-1.5 px-2.5 py-2 rounded-xl bg-purple-500/15 border border-purple-500/30 text-purple-300 hover:bg-purple-500/25 transition-colors text-xs font-medium"
            >
              <RotateCcw className="w-3.5 h-3.5 text-purple-400" />
              <span className="hidden md:inline">Return to Live</span>
            </button>
          )}

          {/* Advanced Structured Filters Popover Button */}
          <div className="relative shrink-0" ref={advancedRef}>
            <button
              type="button"
              onClick={() => setIsAdvancedOpen((prev) => !prev)}
              aria-label="Structured Query Filters"
              className={`flex items-center gap-2 px-3 py-2 rounded-xl border text-xs font-medium transition-colors ${
                hasAdvancedFilters || isAdvancedOpen
                  ? 'bg-brand-500/15 text-brand-300 border-brand-500/40 shadow-sm'
                  : 'bg-surface border-border text-foreground hover:border-border'
              }`}
            >
              <SlidersHorizontal className="w-3.5 h-3.5" />
              <span>Filters</span>
              {hasAdvancedFilters && (
                <span className="w-2 h-2 rounded-full bg-brand-400" />
              )}
            </button>

            {/* Advanced Filter Popover */}
            {isAdvancedOpen && (
              <div className="absolute right-0 mt-1.5 w-80 rounded-2xl bg-card border border-border shadow-2xl z-50 p-4 space-y-3 animate-fadeIn text-left">
                <div className="flex items-center justify-between border-b border-border pb-2">
                  <span className="text-xs font-bold text-foreground uppercase tracking-wider">
                    Structured Filters
                  </span>
                  <button
                    type="button"
                    onClick={() => setIsAdvancedOpen(false)}
                    aria-label="Close filters popover"
                    className="text-muted-foreground hover:text-foreground"
                  >
                    <X className="w-4 h-4" />
                  </button>
                </div>

                <div className="space-y-2.5 text-xs">
                  <div>
                    <label className="block text-[11px] font-medium text-muted-foreground mb-1">
                      Correlation ID
                    </label>
                    <input
                      type="text"
                      value={filter.correlationId || ''}
                      onChange={(e) =>
                        onFilterChange({ correlationId: e.target.value.trim() || undefined, page: 0 })
                      }
                      placeholder="e.g. corr-123..."
                      className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 font-mono text-[11px]"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-muted-foreground mb-1">
                      Execution ID
                    </label>
                    <input
                      type="text"
                      value={filter.executionId || ''}
                      onChange={(e) =>
                        onFilterChange({ executionId: e.target.value.trim() || undefined, page: 0 })
                      }
                      placeholder="e.g. exec-456..."
                      className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 font-mono text-[11px]"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-muted-foreground mb-1">
                      Project ID
                    </label>
                    <input
                      type="text"
                      value={filter.projectId || ''}
                      onChange={(e) =>
                        onFilterChange({ projectId: e.target.value.trim() || undefined, page: 0 })
                      }
                      placeholder="e.g. project-abc..."
                      className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 font-mono text-[11px]"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-muted-foreground mb-1">
                      Logger / Subsystem
                    </label>
                    <input
                      type="text"
                      value={filter.logger || ''}
                      onChange={(e) =>
                        onFilterChange({ logger: e.target.value.trim() || undefined, page: 0 })
                      }
                      placeholder="e.g. ProjectService..."
                      className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 text-[11px]"
                    />
                  </div>

                  <div>
                    <label className="block text-[11px] font-medium text-muted-foreground mb-1">
                      Node ID
                    </label>
                    <input
                      type="text"
                      value={filter.nodeId || ''}
                      onChange={(e) =>
                        onFilterChange({ nodeId: e.target.value.trim() || undefined, page: 0 })
                      }
                      placeholder="e.g. node-1..."
                      className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 font-mono text-[11px]"
                    />
                  </div>
                </div>

                <div className="pt-2 border-t border-border flex items-center justify-between">
                  <button
                    type="button"
                    onClick={() => {
                      onFilterChange({
                        correlationId: undefined,
                        executionId: undefined,
                        projectId: undefined,
                        testCaseId: undefined,
                        suiteId: undefined,
                        logger: undefined,
                        nodeId: undefined,
                        page: 0,
                      });
                    }}
                    className="text-[11px] text-muted-foreground hover:text-foreground"
                  >
                    Reset fields
                  </button>
                  <button
                    type="button"
                    onClick={() => setIsAdvancedOpen(false)}
                    className="px-3 py-1 bg-brand-500 text-slate-950 font-semibold rounded-lg text-xs hover:bg-brand-400"
                  >
                    Apply
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
