import React, { useId } from 'react';
import { cn } from '@/lib/utils';

export interface ElectricLogoProps {
  children: React.ReactNode;
  className?: string;
  color?: string;
  secondaryColor?: string;
  intensity?: 'subtle' | 'normal' | 'high';
  rounded?: string;
}

/**
 * React Bits-inspired ElectricLogo wrapper.
 * Adds an animated electric-arc perimeter and ambient glow around a brand mark or icon.
 */
export const ElectricLogo: React.FC<ElectricLogoProps> = ({
  children,
  className,
  color = '#22d3ee',
  secondaryColor = '#10b981',
  intensity = 'normal',
  rounded = 'rounded-2xl',
}) => {
  const filterId = useId().replace(/:/g, '');
  const glowOpacity = intensity === 'subtle' ? 'opacity-40' : intensity === 'high' ? 'opacity-85' : 'opacity-65';

  return (
    <div className={cn('relative inline-flex items-center justify-center group', className)}>
      {/* Hidden SVG turbulence filter for subtle electric distortion */}
      <svg aria-hidden="true" className="pointer-events-none absolute h-0 w-0 overflow-hidden">
        <defs>
          <filter id={`electric-logo-${filterId}`} x="-20%" y="-20%" width="140%" height="140%">
            <feTurbulence type="fractalNoise" baseFrequency="0.045" numOctaves="2" result="noise" seed="3">
              <animate attributeName="baseFrequency" values="0.04;0.065;0.04" dur="3.5s" repeatCount="indefinite" />
            </feTurbulence>
            <feDisplacementMap in="SourceGraphic" in2="noise" scale="2.2" xChannelSelector="R" yChannelSelector="G" />
          </filter>
        </defs>
      </svg>

      {/* Ambient radial electric aura */}
      <div
        aria-hidden="true"
        className={cn(
          'pointer-events-none absolute -inset-1.5 blur-md transition-opacity duration-300 group-hover:opacity-95 motion-reduce:hidden',
          rounded,
          glowOpacity
        )}
        style={{
          background: `radial-gradient(circle at 30% 30%, ${color}40, ${secondaryColor}28 55%, transparent 75%)`,
        }}
      />

      {/* Animated electric perimeter ring */}
      <div
        aria-hidden="true"
        className={cn(
          'pointer-events-none absolute -inset-[2px] p-[1.5px] motion-reduce:hidden',
          rounded
        )}
        style={{
          background: `conic-gradient(from 0deg, transparent 0deg, ${color} 55deg, ${secondaryColor} 110deg, transparent 170deg, transparent 220deg, ${color} 275deg, transparent 340deg)`,
          WebkitMask: 'linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0)',
          WebkitMaskComposite: 'xor',
          maskComposite: 'exclude',
          animation: 'rb-electric-spin 4.2s linear infinite',
          filter: `url(#electric-logo-${filterId})`,
        }}
      />

      {/* Crisp static fallback border for reduced-motion */}
      <div
        aria-hidden="true"
        className={cn('pointer-events-none absolute -inset-[1px] hidden border border-cyan-400/40 motion-reduce:block', rounded)}
      />

      <div className="relative z-10 flex items-center justify-center">{children}</div>
    </div>
  );
};
