import React from 'react';

interface AnimatedRadialGaugeProps {
  value: number; // 0 to 100
  size?: number;
  strokeWidth?: number;
  label?: string;
  sublabel?: string;
  color?: string;
  unit?: string;
  warningThreshold?: number;
  dangerThreshold?: number;
}

export const AnimatedRadialGauge: React.FC<AnimatedRadialGaugeProps> = ({
  value,
  size = 140,
  strokeWidth = 10,
  label,
  sublabel,
  color,
  unit = '%',
  warningThreshold = 70,
  dangerThreshold = 85,
}) => {
  const clampedValue = Math.min(100, Math.max(0, value));
  const radius = (size - strokeWidth * 2) / 2;
  const circumference = 2 * Math.PI * radius;
  const strokeDashoffset = circumference - (clampedValue / 100) * circumference;

  // Dynamic color based on thresholds if no explicit color provided
  const resolvedColor =
    color ||
    (clampedValue >= dangerThreshold
      ? '#f43f5e' // rose-500
      : clampedValue >= warningThreshold
      ? '#f59e0b' // amber-500
      : '#10b981'); // emerald-500

  const glowColor =
    clampedValue >= dangerThreshold
      ? 'rgba(244, 63, 94, 0.35)'
      : clampedValue >= warningThreshold
      ? 'rgba(245, 158, 11, 0.35)'
      : 'rgba(16, 185, 129, 0.35)';

  return (
    <div className="relative flex flex-col items-center justify-center select-none group">
      <svg
        width={size}
        height={size}
        viewBox={`0 0 ${size} ${size}`}
        className="transform -rotate-90 transition-transform duration-500 group-hover:scale-105"
      >
        <defs>
          <filter id={`glow-${size}-${Math.round(clampedValue)}`} x="-20%" y="-20%" width="140%" height="140%">
            <feDropShadow dx="0" dy="0" stdDeviation="3" floodColor={glowColor} />
          </filter>
        </defs>

        {/* Background track circle */}
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          stroke="#1e293b" // slate-800
          strokeWidth={strokeWidth}
          fill="none"
          className="opacity-70"
        />

        {/* Animated value circle */}
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          stroke={resolvedColor}
          strokeWidth={strokeWidth}
          fill="none"
          strokeDasharray={circumference}
          strokeDashoffset={strokeDashoffset}
          strokeLinecap="round"
          filter={`url(#glow-${size}-${Math.round(clampedValue)})`}
          className="transition-all duration-1000 ease-out"
        />
      </svg>

      {/* Center Value Content */}
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center pointer-events-none">
        <div className="flex items-baseline">
          <span className="text-xl font-bold font-mono tracking-tight text-foreground">
            {clampedValue.toFixed(1)}
          </span>
          <span className="text-xs font-mono text-muted-foreground ml-0.5">{unit}</span>
        </div>
        {label && (
          <span className="text-[10px] font-medium text-muted-foreground uppercase tracking-wider mt-0.5 max-w-[80px] truncate">
            {label}
          </span>
        )}
      </div>

      {sublabel && (
        <span className="text-[11px] text-muted-foreground font-mono mt-1 text-center">
          {sublabel}
        </span>
      )}
    </div>
  );
};

