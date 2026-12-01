import React, { useState } from 'react';
import { cn } from '@/lib/utils';

export interface DotGridProps {
  className?: string;
  dotColor?: string;
  glowColor?: string;
  gap?: number;
}

/**
 * React Bits-inspired interactive DotGrid backdrop.
 * Renders a crisp SVG dot matrix with a cursor-reactive radial highlight.
 */
export const DotGrid: React.FC<DotGridProps> = ({
  className,
  dotColor = 'rgba(148, 163, 184, 0.22)',
  glowColor = 'rgba(16, 185, 129, 0.14)',
  gap = 28,
}) => {
  const [cursor, setCursor] = useState<{ x: number; y: number } | null>(null);

  return (
    <div
      aria-hidden="true"
      onMouseMove={(e) => {
        const rect = e.currentTarget.getBoundingClientRect();
        setCursor({ x: e.clientX - rect.left, y: e.clientY - rect.top });
      }}
      onMouseLeave={() => setCursor(null)}
      className={cn('pointer-events-none absolute inset-0 overflow-hidden', className)}
    >
      <div
        className="absolute inset-0"
        style={{
          backgroundImage: `radial-gradient(${dotColor} 1.25px, transparent 1.25px)`,
          backgroundSize: `${gap}px ${gap}px`,
          maskImage: 'radial-gradient(ellipse 75% 65% at 45% 45%, black 40%, transparent 100%)',
          WebkitMaskImage: 'radial-gradient(ellipse 75% 65% at 45% 45%, black 40%, transparent 100%)',
        }}
      />
      {cursor && (
        <div
          className="absolute inset-0 transition-opacity duration-300 motion-reduce:hidden"
          style={{
            background: `radial-gradient(360px circle at ${cursor.x}px ${cursor.y}px, ${glowColor}, transparent 70%)`,
          }}
        />
      )}
    </div>
  );
};
