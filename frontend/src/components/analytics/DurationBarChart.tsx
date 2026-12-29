import React from 'react';
import { DurationMetrics } from '../../types';

interface DurationBarChartProps {
  metrics?: DurationMetrics;
  suiteAverageDurationMs?: number;
}

function formatDuration(ms: number): string {
  if (ms <= 0) return '0 ms';
  if (ms < 1000) return `${ms} ms`;
  return `${(ms / 1000).toFixed(2)} s`;
}

export const DurationBarChart: React.FC<DurationBarChartProps> = ({
  metrics,
  suiteAverageDurationMs,
}) => {
  if (!metrics || metrics.sampleCount === 0) {
    return (
      <div className="flex h-44 items-center justify-center text-sm text-muted-foreground">
        No duration data recorded in this period
      </div>
    );
  }

  const items = [
    { label: 'Minimum', value: metrics.minDurationMs, color: 'bg-emerald-500' },
    { label: 'Median (P50)', value: metrics.medianDurationMs, color: 'bg-blue-500' },
    { label: 'Average', value: metrics.averageDurationMs, color: 'bg-indigo-500' },
    { label: '90th Percentile (P90)', value: metrics.p90DurationMs, color: 'bg-amber-500' },
    { label: 'Maximum (Slowest)', value: metrics.maxDurationMs, color: 'bg-rose-500' },
  ];

  const maxVal = Math.max(1, metrics.maxDurationMs);

  return (
    <div className="flex flex-col gap-3">
      <div className="space-y-2.5">
        {items.map((item) => {
          const pct = Math.max(2, Math.min(100, (item.value / maxVal) * 100));
          return (
            <div key={item.label} className="flex flex-col gap-1 text-xs">
              <div className="flex justify-between items-center text-foreground/85">
                <span className="font-medium text-muted-foreground">{item.label}</span>
                <span className="font-semibold text-foreground">{formatDuration(item.value)}</span>
              </div>
              <div className="h-2 w-full overflow-hidden rounded-full bg-surface-raised">
                <div
                  className={`h-full rounded-full ${item.color} transition-all duration-300`}
                  style={{ width: `${pct}%` }}
                />
              </div>
            </div>
          );
        })}
      </div>

      {(suiteAverageDurationMs !== undefined && suiteAverageDurationMs > 0) && (
        <div className="mt-2 pt-2 border-t border-border/70 flex items-center justify-between text-xs text-muted-foreground">
          <span>Average Suite Run Duration:</span>
          <span className="font-semibold text-amber-400">{formatDuration(suiteAverageDurationMs)}</span>
        </div>
      )}
    </div>
  );
};
