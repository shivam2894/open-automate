import React from 'react';
import { X, Filter } from 'lucide-react';
import { LogQueryFilter } from '../../../types/logs';
import { formatLogDate } from '../../../utils/logFormatters';

interface ActiveFilterChipsProps {
  filter: LogQueryFilter;
  onFilterChange: (updates: Partial<LogQueryFilter>) => void;
  onResetFilters: () => void;
}

export const ActiveFilterChips: React.FC<ActiveFilterChipsProps> = ({
  filter,
  onFilterChange,
  onResetFilters,
}) => {
  const chips: { label: string; onRemove: () => void }[] = [];

  if (filter.search) {
    chips.push({
      label: `Search: "${filter.search}"`,
      onRemove: () => onFilterChange({ search: undefined, page: 0 }),
    });
  }

  if (filter.levels && filter.levels.length > 0) {
    chips.push({
      label: `Level: ${filter.levels.join(', ')}`,
      onRemove: () => onFilterChange({ levels: undefined, page: 0 }),
    });
  }

  if (filter.from || filter.to) {
    let rangeLabel = 'Time Range Active';
    if (filter.from && filter.to) {
      const fromDate = formatLogDate(filter.from);
      const toDate = formatLogDate(filter.to);
      rangeLabel = fromDate === toDate ? `Date: ${fromDate}` : `Range: ${fromDate} – ${toDate}`;
    } else if (filter.from) {
      rangeLabel = `From: ${formatLogDate(filter.from)}`;
    } else if (filter.to) {
      rangeLabel = `To: ${formatLogDate(filter.to)}`;
    }

    chips.push({
      label: rangeLabel,
      onRemove: () => onFilterChange({ from: undefined, to: undefined, page: 0 }),
    });
  }

  if (filter.correlationId) {
    chips.push({
      label: `Correlation: ${filter.correlationId}`,
      onRemove: () => onFilterChange({ correlationId: undefined, page: 0 }),
    });
  }

  if (filter.executionId) {
    chips.push({
      label: `Execution: ${filter.executionId}`,
      onRemove: () => onFilterChange({ executionId: undefined, page: 0 }),
    });
  }

  if (filter.projectId) {
    chips.push({
      label: `Project: ${filter.projectId}`,
      onRemove: () => onFilterChange({ projectId: undefined, page: 0 }),
    });
  }

  if (filter.logger) {
    chips.push({
      label: `Logger: ${filter.logger}`,
      onRemove: () => onFilterChange({ logger: undefined, page: 0 }),
    });
  }

  if (filter.nodeId) {
    chips.push({
      label: `Node: ${filter.nodeId}`,
      onRemove: () => onFilterChange({ nodeId: undefined, page: 0 }),
    });
  }

  if (chips.length === 0) {
    return null;
  }

  return (
    <div className="flex items-center flex-wrap gap-2 px-4 lg:px-6 py-2 bg-surface/60 border-b border-border/70 text-xs">
      <span className="text-[11px] font-semibold text-muted-foreground uppercase tracking-wider flex items-center gap-1">
        <Filter className="w-3 h-3" />
        <span>Active Filters:</span>
      </span>

      {chips.map((chip, idx) => (
        <span
          key={idx}
          className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-medium bg-surface-raised border border-border text-foreground"
        >
          <span>{chip.label}</span>
          <button
            type="button"
            onClick={chip.onRemove}
            className="text-muted-foreground hover:text-foreground"
            title="Remove filter"
          >
            <X className="w-3 h-3" />
          </button>
        </span>
      ))}

      <button
        type="button"
        onClick={onResetFilters}
        className="text-[11px] text-brand-400 hover:text-brand-300 font-medium ml-1 underline decoration-brand-500/40"
      >
        Clear all
      </button>
    </div>
  );
};
