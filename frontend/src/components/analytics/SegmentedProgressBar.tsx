import React from 'react';

export interface ProgressSegment {
  label: string;
  count: number;
  color: string;
  pulse?: boolean;
}

interface SegmentedProgressBarProps {
  total: number;
  segments: ProgressSegment[];
  height?: string;
  className?: string;
  showLabels?: boolean;
}

export const SegmentedProgressBar: React.FC<SegmentedProgressBarProps> = ({
  total,
  segments,
  height = 'h-2.5',
  className = '',
  showLabels = false,
}) => {
  const safeTotal = total > 0 ? total : segments.reduce((sum, s) => sum + Math.max(0, s.count), 0);

  return (
    <div className={`space-y-1.5 ${className}`}>
      {showLabels && (
        <div className="flex flex-wrap items-center justify-between text-xs text-muted-foreground gap-2">
          <div className="flex flex-wrap items-center gap-3">
            {segments.map((seg) => (
              <span key={seg.label} className="flex items-center gap-1.5">
                <span className="w-2 h-2 rounded-full" style={{ backgroundColor: seg.color }} />
                <span className="text-foreground/85 font-medium">{seg.count}</span>
                <span className="text-muted-foreground">{seg.label}</span>
              </span>
            ))}
          </div>
          <span className="font-mono text-muted-foreground">Total: {safeTotal}</span>
        </div>
      )}

      <div className={`w-full ${height} bg-surface-raised rounded-full overflow-hidden flex`}>
        {segments.map((seg) => {
          if (seg.count <= 0) return null;
          const pct = safeTotal > 0 ? (seg.count / safeTotal) * 100 : 0;
          return (
            <div
              key={seg.label}
              className={`transition-all duration-300 ${seg.pulse ? 'animate-pulse' : ''}`}
              style={{
                width: `${pct}%`,
                backgroundColor: seg.color,
              }}
              title={`${seg.label}: ${seg.count} (${pct.toFixed(1)}%)`}
            />
          );
        })}
      </div>
    </div>
  );
};
