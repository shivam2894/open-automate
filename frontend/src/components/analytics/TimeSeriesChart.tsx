import React, { useState } from 'react';
import { TimeSeriesBucket } from '../../types';

export type TimeSeriesMode = 'volume' | 'outcomes' | 'passRate';

interface TimeSeriesChartProps {
  buckets: TimeSeriesBucket[];
  height?: number;
}

export const TimeSeriesChart: React.FC<TimeSeriesChartProps> = ({
  buckets,
  height = 240,
}) => {
  const [mode, setMode] = useState<TimeSeriesMode>('volume');
  const [hoveredIndex, setHoveredIndex] = useState<number | null>(null);

  if (!buckets || buckets.length === 0) {
    return (
      <div className="flex h-56 items-center justify-center text-sm text-muted-foreground">
        No execution trend data available
      </div>
    );
  }

  const padding = { top: 20, right: 24, bottom: 32, left: 40 };
  const width = 640; // SVG viewBox coordinate width
  const innerWidth = width - padding.left - padding.right;
  const innerHeight = height - padding.top - padding.bottom;

  // Max value calculation based on mode
  let maxValue = 1;
  if (mode === 'passRate') {
    maxValue = 100;
  } else if (mode === 'outcomes') {
    maxValue = Math.max(
      1,
      ...buckets.map((b) => Math.max(b.passed, b.failed + b.error))
    );
  } else {
    maxValue = Math.max(1, ...buckets.map((b) => b.total));
  }

  // Generate coordinates for points
  const getX = (index: number) => {
    if (buckets.length === 1) return padding.left + innerWidth / 2;
    return padding.left + (index / (buckets.length - 1)) * innerWidth;
  };

  const getY = (val: number) => {
    const clamped = Math.max(0, Math.min(val, maxValue));
    return padding.top + innerHeight - (clamped / maxValue) * innerHeight;
  };

  // Build SVG path strings
  const buildLinePath = (getValue: (b: TimeSeriesBucket) => number) => {
    return buckets
      .map((b, i) => `${i === 0 ? 'M' : 'L'} ${getX(i).toFixed(1)} ${getY(getValue(b)).toFixed(1)}`)
      .join(' ');
  };

  const buildAreaPath = (getValue: (b: TimeSeriesBucket) => number) => {
    if (buckets.length === 0) return '';
    const linePath = buildLinePath(getValue);
    const firstX = getX(0).toFixed(1);
    const lastX = getX(buckets.length - 1).toFixed(1);
    const bottomY = (padding.top + innerHeight).toFixed(1);
    return `${linePath} L ${lastX} ${bottomY} L ${firstX} ${bottomY} Z`;
  };

  const activeBucket = hoveredIndex !== null ? buckets[hoveredIndex] : null;

  return (
    <div className="flex flex-col gap-3">
      {/* Controls & Mode Switcher */}
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-1.5 rounded-lg bg-surface-raised/80 p-0.5 text-xs font-medium text-muted-foreground border border-border">
          <button
            type="button"
            onClick={() => setMode('volume')}
            className={`rounded-md px-2.5 py-1 transition-colors ${
              mode === 'volume'
                ? 'bg-indigo-600 text-white shadow-sm'
                : 'hover:text-foreground'
            }`}
          >
            Volume
          </button>
          <button
            type="button"
            onClick={() => setMode('outcomes')}
            className={`rounded-md px-2.5 py-1 transition-colors ${
              mode === 'outcomes'
                ? 'bg-indigo-600 text-white shadow-sm'
                : 'hover:text-foreground'
            }`}
          >
            Outcomes
          </button>
          <button
            type="button"
            onClick={() => setMode('passRate')}
            className={`rounded-md px-2.5 py-1 transition-colors ${
              mode === 'passRate'
                ? 'bg-indigo-600 text-white shadow-sm'
                : 'hover:text-foreground'
            }`}
          >
            Pass Rate %
          </button>
        </div>

        {/* Legend */}
        <div className="flex items-center gap-3 text-xs text-muted-foreground">
          {mode === 'volume' && (
            <div className="flex items-center gap-1.5">
              <span className="h-2.5 w-2.5 rounded-sm bg-indigo-500" />
              <span>Total Executions</span>
            </div>
          )}
          {mode === 'outcomes' && (
            <>
              <div className="flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-sm bg-emerald-500" />
                <span>Passed</span>
              </div>
              <div className="flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-sm bg-rose-500" />
                <span>Failed</span>
              </div>
            </>
          )}
          {mode === 'passRate' && (
            <div className="flex items-center gap-1.5">
              <span className="h-2.5 w-2.5 rounded-sm bg-emerald-400" />
              <span>Pass Rate (%)</span>
            </div>
          )}
        </div>
      </div>

      {/* Responsive SVG Chart */}
      <div className="relative w-full overflow-hidden rounded-lg bg-card/85 border border-border p-2">
        <svg
          viewBox={`0 0 ${width} ${height}`}
          className="w-full h-auto select-none"
          onMouseLeave={() => setHoveredIndex(null)}
        >
          <defs>
            <linearGradient id="volGradient" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#6366f1" stopOpacity="0.35" />
              <stop offset="100%" stopColor="#6366f1" stopOpacity="0.02" />
            </linearGradient>
            <linearGradient id="passGradient" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#10b981" stopOpacity="0.30" />
              <stop offset="100%" stopColor="#10b981" stopOpacity="0.02" />
            </linearGradient>
          </defs>

          {/* Grid lines (horizontal) */}
          {[0, 0.25, 0.5, 0.75, 1].map((ratio) => {
            const y = padding.top + innerHeight * (1 - ratio);
            const val = Math.round(ratio * maxValue);
            return (
              <g key={ratio}>
                <line
                  x1={padding.left}
                  y1={y}
                  x2={padding.left + innerWidth}
                  y2={y}
                  stroke="currentColor"
                  className="text-border"
                  strokeDasharray="3 3"
                  strokeWidth="1"
                  strokeOpacity="0.6"
                />
                <text
                  x={padding.left - 8}
                  y={y + 3}
                  textAnchor="end"
                  fill="currentColor"
                  className="text-muted-foreground"
                  fontSize="10"
                >
                  {mode === 'passRate' ? `${val}%` : val}
                </text>
              </g>
            );
          })}

          {/* Area & Lines based on mode */}
          {mode === 'volume' && (
            <>
              <path
                d={buildAreaPath((b) => b.total)}
                fill="url(#volGradient)"
              />
              <path
                d={buildLinePath((b) => b.total)}
                fill="none"
                stroke="#6366f1"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
              {buckets.map((b, i) => (
                <circle
                  key={i}
                  cx={getX(i)}
                  cy={getY(b.total)}
                  r={hoveredIndex === i ? 5 : 3}
                  fill="#6366f1"
                  stroke="var(--card)"
                  strokeWidth="2"
                />
              ))}
            </>
          )}

          {mode === 'outcomes' && (
            <>
              {/* Passed Area & Line */}
              <path
                d={buildAreaPath((b) => b.passed)}
                fill="url(#passGradient)"
              />
              <path
                d={buildLinePath((b) => b.passed)}
                fill="none"
                stroke="#10b981"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
              {/* Failed Line */}
              <path
                d={buildLinePath((b) => b.failed + b.error)}
                fill="none"
                stroke="#ef4444"
                strokeWidth="2"
                strokeDasharray="4 2"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
              {buckets.map((b, i) => (
                <g key={i}>
                  <circle
                    cx={getX(i)}
                    cy={getY(b.passed)}
                    r={hoveredIndex === i ? 4.5 : 2.5}
                    fill="#10b981"
                    stroke="var(--card)"
                    strokeWidth="1.5"
                  />
                  <circle
                    cx={getX(i)}
                    cy={getY(b.failed + b.error)}
                    r={hoveredIndex === i ? 4.5 : 2.5}
                    fill="#ef4444"
                    stroke="var(--card)"
                    strokeWidth="1.5"
                  />
                </g>
              ))}
            </>
          )}

          {mode === 'passRate' && (
            <>
              <path
                d={buildAreaPath((b) => b.passRate || 0)}
                fill="url(#passGradient)"
              />
              <path
                d={buildLinePath((b) => b.passRate || 0)}
                fill="none"
                stroke="#10b981"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
              {buckets.map((b, i) => (
                <circle
                  key={i}
                  cx={getX(i)}
                  cy={getY(b.passRate || 0)}
                  r={hoveredIndex === i ? 5 : 3}
                  fill={b.passRate !== null ? '#10b981' : '#64748b'}
                  stroke="var(--card)"
                  strokeWidth="2"
                />
              ))}
            </>
          )}

          {/* Hover hit regions (invisible vertical slices) */}
          {buckets.map((_b, i) => {
            const x = getX(i);
            const sliceWidth = innerWidth / buckets.length;
            return (
              <rect
                key={i}
                x={x - sliceWidth / 2}
                y={padding.top}
                width={sliceWidth}
                height={innerHeight}
                fill="transparent"
                onMouseEnter={() => setHoveredIndex(i)}
                className="cursor-pointer"
              />
            );
          })}

          {/* Active hover vertical indicator line */}
          {hoveredIndex !== null && (
            <line
              x1={getX(hoveredIndex)}
              y1={padding.top}
              x2={getX(hoveredIndex)}
              y2={padding.top + innerHeight}
              stroke="currentColor"
              className="text-border"
              strokeWidth="1.5"
              strokeDasharray="2 2"
              pointerEvents="none"
            />
          )}

          {/* X Axis Labels */}
          {buckets.map((b, i) => {
            // Show every label if buckets <= 10, otherwise skip alternating
            const showLabel =
              buckets.length <= 10 ||
              i === 0 ||
              i === buckets.length - 1 ||
              i % Math.ceil(buckets.length / 7) === 0;

            if (!showLabel) return null;

            return (
              <text
                key={i}
                x={getX(i)}
                y={padding.top + innerHeight + 18}
                textAnchor="middle"
                fill="currentColor"
                className="text-muted-foreground"
                fontSize="10"
              >
                {b.label}
              </text>
            );
          })}
        </svg>

        {/* Hover Tooltip Overlay */}
        {activeBucket && hoveredIndex !== null && (
          <div
            className="pointer-events-none absolute top-4 z-20 rounded-md border border-border bg-card/85 px-3 py-2 text-xs shadow-xl backdrop-blur-sm"
            style={{
              left: `${Math.min(
                Math.max(15, (getX(hoveredIndex) / width) * 100),
                80
              )}%`,
            }}
          >
            <div className="font-semibold text-foreground border-b border-border pb-1 mb-1">
              {activeBucket.label}
            </div>
            <div className="flex flex-col gap-0.5">
              <div className="flex items-center justify-between gap-4 text-muted-foreground">
                <span>Total:</span>
                <span className="font-medium text-foreground">{activeBucket.total}</span>
              </div>
              <div className="flex items-center justify-between gap-4 text-emerald-400">
                <span>Passed:</span>
                <span className="font-medium">{activeBucket.passed}</span>
              </div>
              <div className="flex items-center justify-between gap-4 text-rose-400">
                <span>Failed/Error:</span>
                <span className="font-medium">{activeBucket.failed + activeBucket.error}</span>
              </div>
              <div className="flex items-center justify-between gap-4 text-indigo-400 border-t border-border/70 pt-0.5 mt-0.5">
                <span>Pass Rate:</span>
                <span className="font-semibold">
                  {activeBucket.passRate !== null ? `${activeBucket.passRate}%` : '—'}
                </span>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
