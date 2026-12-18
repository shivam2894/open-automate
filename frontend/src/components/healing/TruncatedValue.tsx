import React, { useState } from 'react';

interface TruncatedValueProps {
  value: string | null | undefined;
  fallback?: string;
  mono?: boolean;
  align?: 'left' | 'right';
  className?: string;
}

/**
 * Displays a single-line truncated value inside tight grid cells and reveals
 * the full untruncated text in a non-shifting hover/focus popover.
 */
export const TruncatedValue: React.FC<TruncatedValueProps> = ({
  value,
  fallback = '—',
  mono = true,
  align = 'left',
  className = '',
}) => {
  const [open, setOpen] = useState(false);
  const display = value && value.trim().length > 0 ? value : fallback;
  const isLong = Boolean(value && value.trim().length > 16);

  if (!isLong) {
    return (
      <span
        className={`block truncate ${mono ? 'font-mono' : ''} text-foreground ${className}`}
      >
        {display}
      </span>
    );
  }

  return (
    <span
      className="relative block min-w-0"
      onMouseEnter={() => setOpen(true)}
      onMouseLeave={() => setOpen(false)}
      onFocus={() => setOpen(true)}
      onBlur={() => setOpen(false)}
    >
      <span
        tabIndex={0}
        title={display}
        onClick={() => setOpen((v) => !v)}
        className={`block truncate ${mono ? 'font-mono' : ''} text-foreground cursor-default focus:outline-none focus:ring-1 focus:ring-primary/50 rounded-sm ${className}`}
      >
        {display}
      </span>
      <span
        role="tooltip"
        aria-hidden={!open}
        className={`pointer-events-none absolute ${
          align === 'right' ? 'right-0 origin-top-right' : 'left-0 origin-top-left'
        } top-full mt-1.5 z-40 max-w-[320px] w-max rounded-lg border border-border bg-popover px-2.5 py-1.5 text-[11px] ${
          mono ? 'font-mono' : ''
        } text-popover-foreground shadow-lg break-all whitespace-normal transition-[opacity,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)] motion-reduce:transition-none ${
          open ? 'opacity-100 scale-100' : 'opacity-0 scale-95'
        }`}
      >
        {display}
      </span>
    </span>
  );
};
