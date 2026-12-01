import React from 'react';
import { cn } from '@/lib/utils';

export interface ElectricBorderProps {
  children: React.ReactNode;
  className?: string;
  color?: string;
  secondaryColor?: string;
  active?: boolean;
  rounded?: string;
}

/**
 * React Bits-inspired ElectricBorder.
 * Highlights live/active containers (e.g., RUNNING executions or active paired status)
 * with a crisp animated electric perimeter.
 */
export const ElectricBorder: React.FC<ElectricBorderProps> = ({
  children,
  className,
  color = '#10b981',
  secondaryColor = '#22d3ee',
  active = true,
  rounded = 'rounded-2xl',
}) => {
  return (
    <div className={cn('relative', rounded, className)}>
      {active && (
        <>
          <div
            aria-hidden="true"
            className={cn('pointer-events-none absolute -inset-[1px] p-[1.5px] motion-reduce:hidden', rounded)}
            style={{
              background: `conic-gradient(from 0deg, transparent 0deg, ${color} 45deg, ${secondaryColor} 90deg, transparent 145deg, transparent 215deg, ${color} 265deg, transparent 325deg)`,
              WebkitMask: 'linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0)',
              WebkitMaskComposite: 'xor',
              maskComposite: 'exclude',
              animation: 'rb-electric-spin 3.6s linear infinite',
            }}
          />
          <div
            aria-hidden="true"
            className={cn('pointer-events-none absolute -inset-1 opacity-30 blur-md motion-reduce:hidden', rounded)}
            style={{
              background: `linear-gradient(120deg, ${color}33, ${secondaryColor}22, transparent)`,
            }}
          />
        </>
      )}
      <div className="relative z-10 h-full">{children}</div>
    </div>
  );
};
