import React, { useState } from 'react';
import { BarChart2 } from 'lucide-react';
import { LogHistogramBucket } from '../../../types/logs';
import { formatBucketRange, formatLogDate } from '../../../utils/logFormatters';

interface LogActivityHistogramProps {
  histogram: LogHistogramBucket[];
  onSelectBucket?: (bucket: LogHistogramBucket) => void;
}

export const LogActivityHistogram: React.FC<LogActivityHistogramProps> = ({
  histogram,
  onSelectBucket,
}) => {
  const [hoveredBucket, setHoveredBucket] = useState<{
    bucket: LogHistogramBucket;
    x: number;
    y: number;
  } | null>(null);

  if (!histogram || histogram.length === 0) {
    return null;
  }

  // Calculate max count for height scaling
  const maxCount = Math.max(1, ...histogram.map((b) => b.total));

  const startTime = histogram[0].bucketStart;
  const endTime = histogram[histogram.length - 1].bucketEnd;
  const isMultiDay = new Date(startTime).toDateString() !== new Date(endTime).toDateString();

  const formatAxisLabel = (iso: string) => {
    try {
      const d = new Date(iso);
      const timeStr = d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
      return isMultiDay ? `${formatLogDate(iso)} ${timeStr}` : timeStr;
    } catch {
      return iso;
    }
  };

  const startTimeStr = formatAxisLabel(startTime);
  const endTimeStr = formatAxisLabel(endTime);

  return (
    <div className="mx-4 lg:mx-6 mb-4 p-3.5 rounded-xl border border-border bg-card/85 relative">
      <div className="flex items-center justify-between mb-2">
        <div className="flex items-center gap-2">
          <BarChart2 className="w-3.5 h-3.5 text-muted-foreground" />
          <span className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
            Activity Volume Over Time
          </span>
        </div>
        <div className="flex items-center gap-3 text-[10px] text-muted-foreground">
          <span className="flex items-center gap-1">
            <span className="w-2 h-2 rounded-sm bg-red-500" /> Error
          </span>
          <span className="flex items-center gap-1">
            <span className="w-2 h-2 rounded-sm bg-amber-500" /> Warn
          </span>
          <span className="flex items-center gap-1">
            <span className="w-2 h-2 rounded-sm bg-sky-500" /> Info
          </span>
          <span className="flex items-center gap-1">
            <span className="w-2 h-2 rounded-sm bg-slate-600" /> Debug/Trace
          </span>
        </div>
      </div>

      {/* SVG Bar Chart */}
      <div className="relative h-14 w-full flex items-end gap-1 pt-1">
        {histogram.map((bucket, idx) => {
          const total = bucket.total;
          const barHeightPct = total > 0 ? Math.max(6, (total / maxCount) * 100) : 2;

          // Severity proportions
          const errPct = total > 0 ? (bucket.error / total) * 100 : 0;
          const warnPct = total > 0 ? (bucket.warn / total) * 100 : 0;
          const infoPct = total > 0 ? (bucket.info / total) * 100 : 0;
          const debugPct = total > 0 ? ((bucket.debug + bucket.trace) / total) * 100 : 0;

          return (
            <div
              key={idx}
              className="flex-1 h-full flex flex-col justify-end group cursor-pointer"
              onMouseEnter={(e) => {
                const rect = e.currentTarget.getBoundingClientRect();
                setHoveredBucket({
                  bucket,
                  x: rect.left + rect.width / 2,
                  y: rect.top,
                });
              }}
              onMouseLeave={() => setHoveredBucket(null)}
              onClick={() => onSelectBucket && onSelectBucket(bucket)}
            >
              <div
                className="w-full rounded-sm overflow-hidden flex flex-col-reverse transition-all group-hover:brightness-125"
                style={{ height: `${barHeightPct}%` }}
              >
                {/* Segments from bottom to top: Debug -> Info -> Warn -> Error */}
                {debugPct > 0 && (
                  <div
                    style={{ height: `${debugPct}%` }}
                    className="w-full bg-slate-600 transition-all"
                  />
                )}
                {infoPct > 0 && (
                  <div
                    style={{ height: `${infoPct}%` }}
                    className="w-full bg-sky-500 transition-all"
                  />
                )}
                {warnPct > 0 && (
                  <div
                    style={{ height: `${warnPct}%` }}
                    className="w-full bg-amber-500 transition-all"
                  />
                )}
                {errPct > 0 && (
                  <div
                    style={{ height: `${errPct}%` }}
                    className="w-full bg-red-500 transition-all"
                  />
                )}
                {total === 0 && <div className="w-full h-full bg-surface-raised/80" />}
              </div>
            </div>
          );
        })}
      </div>

      {/* Time axis range */}
      <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono mt-1.5 px-0.5">
        <span>{startTimeStr}</span>
        <span>{endTimeStr}</span>
      </div>

      {/* Floating Tooltip */}
      {hoveredBucket && (
        <div
          className="fixed z-50 pointer-events-none transform -translate-x-1/2 -translate-y-full mb-2 px-2.5 py-1.5 rounded-lg bg-surface/60 border border-border shadow-2xl text-[11px] text-foreground"
          style={{ left: hoveredBucket.x, top: hoveredBucket.y - 8 }}
        >
          <div className="font-semibold text-foreground font-mono text-[10px] pb-1 border-b border-border">
            {formatBucketRange(hoveredBucket.bucket.bucketStart, hoveredBucket.bucket.bucketEnd)}
          </div>
          <div className="grid grid-cols-2 gap-x-3 gap-y-0.5 pt-1 text-[10px]">
            <span className="text-muted-foreground">Total:</span>
            <span className="font-bold text-foreground text-right">{hoveredBucket.bucket.total}</span>
            {hoveredBucket.bucket.error > 0 && (
              <>
                <span className="text-red-400">Error:</span>
                <span className="font-bold text-red-400 text-right">{hoveredBucket.bucket.error}</span>
              </>
            )}
            {hoveredBucket.bucket.warn > 0 && (
              <>
                <span className="text-amber-400">Warn:</span>
                <span className="font-bold text-amber-400 text-right">{hoveredBucket.bucket.warn}</span>
              </>
            )}
            {hoveredBucket.bucket.info > 0 && (
              <>
                <span className="text-sky-400">Info:</span>
                <span className="font-bold text-sky-400 text-right">{hoveredBucket.bucket.info}</span>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
