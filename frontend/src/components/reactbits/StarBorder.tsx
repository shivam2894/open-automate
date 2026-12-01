import React from 'react';
import { cn } from '@/lib/utils';

export interface StarBorderProps {
  children: React.ReactNode;
  className?: string;
  color?: string;
  rounded?: string;
}

/**
 * React Bits-inspired StarBorder for featured banners and empty-state callouts.
 */
export const StarBorder: React.FC<StarBorderProps> = ({
  children,
  className,
  color = '#22d3ee',
  rounded = 'rounded-2xl',
}) => {
  return (
    <div className={cn('relative overflow-hidden p-[1px]', rounded, className)}>
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -inset-[100%] motion-reduce:hidden"
        style={{
          background: `conic-gradient(from 90deg at 50% 50%, transparent 0deg, transparent 310deg, ${color} 345deg, transparent 360deg)`,
          animation: 'rb-electric-spin 5.5s linear infinite',
        }}
      />
      <div className={cn('relative z-10 h-full w-full', rounded)}>{children}</div>
    </div>
  );
};
