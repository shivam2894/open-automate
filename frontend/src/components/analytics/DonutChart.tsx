import React, { useState } from 'react';

export interface DonutSegment {
  label: string;
  value: number;
  color: string;
  subtext?: string;
  id?: string;
}

interface DonutChartProps {
  segments: DonutSegment[];
  size?: number;
  thickness?: number;
  centerLabel?: string;
  centerValue?: string | number;
  centerSubtext?: string;
  onSegmentClick?: (segment: DonutSegment) => void;
  selectedSegmentId?: string | null;
  showLegend?: boolean;
  className?: string;
}

export const DonutChart: React.FC<DonutChartProps> = ({
  segments,
  size = 180,
  thickness = 22,
  centerLabel,
  centerValue,
  centerSubtext,
  onSegmentClick,
  selectedSegmentId,
  showLegend = true,
  className = '',
}) => {
  const [hoveredIndex, setHoveredIndex] = useState<number | null>(null);

  const total = segments.reduce((sum, s) => sum + Math.max(0, s.value), 0);
  const radius = (size - thickness) / 2;
  const circumference = 2 * Math.PI * radius;
  const center = size / 2;

  // Compute stroke offsets
  let accumulatedPercent = 0;
  const renderedSegments = segments.map((seg, idx) => {
    const validVal = Math.max(0, seg.value);
    const percent = total > 0 ? validVal / total : 0;
    const strokeDasharray = `${percent * circumference} ${circumference}`;
    // Negative dashoffset to rotate clockwise from top (-90deg)
    const strokeDashoffset = -accumulatedPercent * circumference;
    accumulatedPercent += percent;

    return {
      ...seg,
      percent,
      strokeDasharray,
      strokeDashoffset,
      idx,
    };
  });

  const activeSegment = hoveredIndex !== null ? renderedSegments[hoveredIndex] : null;

  return (
    <div className={`flex flex-col sm:flex-row items-center gap-6 ${className}`}>
      {/* SVG Container */}
      <div className="relative shrink-0" style={{ width: size, height: size }}>
        <svg
          width={size}
          height={size}
          viewBox={`0 0 ${size} ${size}`}
          className="transform -rotate-90 origin-center"
        >
          {/* Background Track */}
          <circle
            cx={center}
            cy={center}
            r={radius}
            fill="transparent"
            stroke="#1e293b"
            strokeWidth={thickness}
          />

          {total > 0 &&
            renderedSegments.map((seg) => {
              if (seg.value <= 0) return null;
              const isSelected = selectedSegmentId && (seg.id === selectedSegmentId || seg.label === selectedSegmentId);
              const isHovered = hoveredIndex === seg.idx;
              const effectiveThickness = isHovered || isSelected ? thickness + 4 : thickness;

              return (
                <circle
                  key={seg.label + seg.idx}
                  cx={center}
                  cy={center}
                  r={radius}
                  fill="transparent"
                  stroke={seg.color}
                  strokeWidth={effectiveThickness}
                  strokeDasharray={seg.strokeDasharray}
                  strokeDashoffset={seg.strokeDashoffset}
                  strokeLinecap="butt"
                  className={`transition-all duration-200 ${onSegmentClick ? 'cursor-pointer' : ''}`}
                  onMouseEnter={() => setHoveredIndex(seg.idx)}
                  onMouseLeave={() => setHoveredIndex(null)}
                  onClick={() => onSegmentClick?.(seg)}
                  style={{
                    filter: isHovered || isSelected ? `drop-shadow(0 0 6px ${seg.color}80)` : undefined,
                  }}
                />
              );
            })}
        </svg>

        {/* Center Content */}
        <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none text-center px-2">
          {activeSegment ? (
            <>
              <span
                className="font-extrabold text-foreground leading-none"
                style={{ fontSize: size >= 200 ? '28px' : size >= 150 ? '20px' : '16px' }}
              >
                {activeSegment.value}
              </span>
              <span
                className="font-semibold text-foreground/85 mt-1 leading-none"
                style={{ fontSize: size >= 200 ? '13px' : '11px' }}
              >
                {activeSegment.label}
              </span>
              <span
                className="text-muted-foreground mt-0.5"
                style={{ fontSize: size >= 200 ? '12px' : '10px' }}
              >
                {(activeSegment.percent * 100).toFixed(1)}%
              </span>
            </>
          ) : (
            <>
              <span
                className="font-black text-foreground leading-none tracking-tight"
                style={{ fontSize: size >= 200 ? '36px' : size >= 150 ? '24px' : '18px' }}
              >
                {centerValue !== undefined ? centerValue : total}
              </span>
              {centerLabel && (
                <span
                  className="font-semibold text-muted-foreground mt-1 uppercase tracking-wider leading-none"
                  style={{ fontSize: size >= 200 ? '12px' : '11px' }}
                >
                  {centerLabel}
                </span>
              )}
              {centerSubtext && (
                <span
                  className="text-muted-foreground mt-1"
                  style={{ fontSize: size >= 200 ? '12px' : '10px' }}
                >
                  {centerSubtext}
                </span>
              )}
            </>
          )}
        </div>
      </div>

      {/* Legend */}
      {showLegend && (
        <div className="flex flex-col gap-2 min-w-[140px] text-xs">
          {renderedSegments.map((seg) => {
            const isSelected = selectedSegmentId && (seg.id === selectedSegmentId || seg.label === selectedSegmentId);
            const isHovered = hoveredIndex === seg.idx;
            const pct = (seg.percent * 100).toFixed(1);

            return (
              <div
                key={seg.label}
                onMouseEnter={() => setHoveredIndex(seg.idx)}
                onMouseLeave={() => setHoveredIndex(null)}
                onClick={() => onSegmentClick?.(seg)}
                className={`flex items-center justify-between gap-3 px-2.5 py-1.5 rounded-lg transition-colors ${
                  onSegmentClick ? 'cursor-pointer hover:bg-surface-raised/80' : ''
                } ${isSelected ? 'bg-surface-raised/80 ring-1 ring-slate-600' : ''} ${
                  isHovered ? 'bg-surface-raised/80' : ''
                }`}
              >
                <div className="flex items-center gap-2">
                  <span
                    className="w-3 h-3 rounded-full shrink-0"
                    style={{ backgroundColor: seg.color }}
                  />
                  <span className="font-medium text-foreground/85">{seg.label}</span>
                </div>
                <div className="flex items-center gap-1.5 font-mono">
                  <span className="font-bold text-foreground">{seg.value}</span>
                  <span className="text-[11px] text-muted-foreground">({pct}%)</span>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
