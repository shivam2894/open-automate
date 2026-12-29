import React, { useState } from 'react';
import { TelemetryTimeseriesPoint } from '../../../types/metrics';

interface SeriesConfig {
  key: keyof TelemetryTimeseriesPoint;
  label: string;
  color: string;
  fillColor?: string;
  unit: string;
  maxValue?: number;
}

interface TimeseriesChartProps {
  data: TelemetryTimeseriesPoint[];
  series: SeriesConfig[];
  height?: number;
  title?: string;
  subtitle?: string;
}

export const TimeseriesChart: React.FC<TimeseriesChartProps> = ({
  data,
  series,
  height = 240,
  title,
  subtitle,
}) => {
  const [hoverIndex, setHoverIndex] = useState<number | null>(null);
  const [activeSeries, setActiveSeries] = useState<Set<string>>(
    new Set(series.map((s) => s.key as string))
  );

  const toggleSeries = (key: string) => {
    setActiveSeries((prev) => {
      const next = new Set(prev);
      if (next.has(key)) {
        if (next.size > 1) next.delete(key);
      } else {
        next.add(key);
      }
      return next;
    });
  };

  const visibleSeries = series.filter((s) => activeSeries.has(s.key as string));

  if (!data || data.length === 0) {
    return (
      <div
        className="w-full flex items-center justify-center bg-surface/80 rounded-xl border border-border text-muted-foreground text-xs"
        style={{ height }}
      >
        Waiting for telemetry samples...
      </div>
    );
  }

  const paddingLeft = 45;
  const paddingRight = 20;
  const paddingTop = 20;
  const paddingBottom = 30;
  const chartWidth = 720;
  const chartHeight = height;

  const innerWidth = chartWidth - paddingLeft - paddingRight;
  const innerHeight = chartHeight - paddingTop - paddingBottom;

  // Determine max value for Y axis across visible series
  let maxY = 10;
  visibleSeries.forEach((s) => {
    if (s.maxValue) {
      maxY = Math.max(maxY, s.maxValue);
    } else {
      const seriesMax = Math.max(...data.map((d) => Number(d[s.key]) || 0));
      maxY = Math.max(maxY, seriesMax * 1.25);
    }
  });

  const getX = (index: number) => {
    if (data.length <= 1) return paddingLeft + innerWidth / 2;
    return paddingLeft + (index / (data.length - 1)) * innerWidth;
  };

  const getY = (val: number) => {
    const clamped = Math.max(0, Math.min(val, maxY));
    return paddingTop + innerHeight - (clamped / maxY) * innerHeight;
  };

  // Build SVG path strings for each series
  const paths = visibleSeries.map((s) => {
    const points = data.map((d, i) => ({
      x: getX(i),
      y: getY(Number(d[s.key]) || 0),
    }));

    if (points.length === 0) return { ...s, linePath: '', areaPath: '', points: [] };

    const linePath = points.reduce((acc, pt, i) => `${acc} ${i === 0 ? 'M' : 'L'} ${pt.x} ${pt.y}`, '');

    const firstX = points[0].x;
    const lastX = points[points.length - 1].x;
    const bottomY = paddingTop + innerHeight;
    const areaPath = `${linePath} L ${lastX} ${bottomY} L ${firstX} ${bottomY} Z`;

    return { ...s, linePath, areaPath, points };
  });

  const hoveredPoint = hoverIndex !== null && hoverIndex >= 0 && hoverIndex < data.length ? data[hoverIndex] : null;

  return (
    <div className="w-full bg-surface/80 border border-border rounded-xl p-4 space-y-3">
      {/* Chart Header & Interactive Legends */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border/70 pb-3">
        <div>
          {title && <h4 className="text-xs font-semibold text-foreground tracking-wide">{title}</h4>}
          {subtitle && <p className="text-[11px] text-muted-foreground mt-0.5">{subtitle}</p>}
        </div>

        {/* Legend toggles */}
        <div className="flex flex-wrap items-center gap-2">
          {series.map((s) => {
            const isVisible = activeSeries.has(s.key as string);
            return (
              <button
                key={s.key as string}
                type="button"
                onClick={() => toggleSeries(s.key as string)}
                className={`flex items-center gap-1.5 px-2.5 py-1 rounded-md text-[11px] font-medium transition-all ${
                  isVisible
                    ? 'bg-surface-raised/80 text-foreground border border-border shadow-sm'
                    : 'bg-card/85 text-muted-foreground border border-transparent line-through opacity-60'
                }`}
                title={`Toggle ${s.label}`}
              >
                <span className="w-2.5 h-2.5 rounded-full" style={{ backgroundColor: s.color }} />
                <span>{s.label}</span>
              </button>
            );
          })}
        </div>
      </div>

      {/* SVG Viewport */}
      <div className="relative w-full overflow-hidden">
        <svg
          viewBox={`0 0 ${chartWidth} ${chartHeight}`}
          className="w-full h-auto overflow-visible select-none"
          onMouseLeave={() => setHoverIndex(null)}
        >
          <defs>
            {visibleSeries.map((s) => (
              <linearGradient
                key={s.key as string}
                id={`grad-${String(s.key)}`}
                x1="0"
                y1="0"
                x2="0"
                y2="1"
              >
                <stop offset="0%" stopColor={s.color} stopOpacity="0.28" />
                <stop offset="100%" stopColor={s.color} stopOpacity="0.0" />
              </linearGradient>
            ))}
          </defs>

          {/* Grid lines */}
          {[0, 0.25, 0.5, 0.75, 1].map((pct, idx) => {
            const y = paddingTop + innerHeight * pct;
            const val = Math.round(maxY * (1 - pct));
            return (
              <g key={idx}>
                <line
                  x1={paddingLeft}
                  y1={y}
                  x2={paddingLeft + innerWidth}
                  y2={y}
                  stroke="#334155"
                  strokeWidth="0.8"
                  strokeDasharray="3 3"
                />
                <text
                  x={paddingLeft - 8}
                  y={y + 3.5}
                  textAnchor="end"
                  className="text-[9px] fill-slate-500 font-mono"
                >
                  {val}
                </text>
              </g>
            );
          })}

          {/* Time axis ticks */}
          {data.length > 0 &&
            Array.from(new Set([0, Math.floor(data.length / 2), data.length - 1])).map((idx) => {
              if (idx < 0 || idx >= data.length) return null;
              const x = getX(idx);
              const label = data[idx].timeLabel;
              return (
                <text
                  key={`tick-${idx}`}
                  x={x}
                  y={chartHeight - 8}
                  textAnchor="middle"
                  className="text-[9px] fill-slate-500 font-mono"
                >
                  {label}
                </text>
              );
            })}

          {/* Area fills */}
          {paths.map((p) => (
            <path
              key={`area-${String(p.key)}`}
              d={p.areaPath}
              fill={`url(#grad-${String(p.key)})`}
            />
          ))}

          {/* Lines */}
          {paths.map((p) => (
            <path
              key={`line-${String(p.key)}`}
              d={p.linePath}
              fill="none"
              stroke={p.color}
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          ))}

          {/* Hover scrubber vertical line */}
          {hoverIndex !== null && (
            <line
              x1={getX(hoverIndex)}
              y1={paddingTop}
              x2={getX(hoverIndex)}
              y2={paddingTop + innerHeight}
              stroke="#94a3b8"
              strokeWidth="1.2"
              strokeDasharray="2 2"
            />
          )}

          {/* Hover points */}
          {hoverIndex !== null &&
            paths.map((p) => {
              const pt = p.points[hoverIndex];
              if (!pt) return null;
              return (
                <circle
                  key={`dot-${String(p.key)}`}
                  cx={pt.x}
                  cy={pt.y}
                  r="4"
                  fill="#0f172a"
                  stroke={p.color}
                  strokeWidth="2.5"
                />
              );
            })}

          {/* Invisible interactive hover rects */}
          {data.map((_, i) => {
            const x = getX(i) - innerWidth / (2 * Math.max(1, data.length));
            const w = innerWidth / Math.max(1, data.length);
            return (
              <rect
                key={i}
                x={x}
                y={paddingTop}
                width={w}
                height={innerHeight}
                fill="transparent"
                className="cursor-crosshair"
                onMouseEnter={() => setHoverIndex(i)}
              />
            );
          })}
        </svg>

        {/* Hover Tooltip Popup */}
        {hoveredPoint && hoverIndex !== null && (
          <div
            className="absolute top-2 pointer-events-none z-20 bg-card/85 border border-border rounded-lg p-2.5 text-[11px] shadow-xl backdrop-blur-md space-y-1.5"
            style={{
              left: `${Math.min(
                75,
                Math.max(15, (getX(hoverIndex) / chartWidth) * 100)
              )}%`,
              transform: 'translateX(-50%)',
            }}
          >
            <div className="font-mono text-muted-foreground border-b border-border pb-1">
              Time: <span className="text-foreground">{hoveredPoint.timeLabel}</span>
            </div>
            <div className="space-y-1">
              {visibleSeries.map((s) => (
                <div key={String(s.key)} className="flex items-center justify-between gap-4">
                  <div className="flex items-center gap-1.5">
                    <span className="w-2 h-2 rounded-full" style={{ backgroundColor: s.color }} />
                    <span className="text-muted-foreground">{s.label}:</span>
                  </div>
                  <span className="font-mono font-semibold text-foreground">
                    {hoveredPoint[s.key]} {s.unit}
                  </span>
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
