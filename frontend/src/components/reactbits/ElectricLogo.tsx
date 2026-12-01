import React from 'react';
import { cn } from '@/lib/utils';
import { ElectricBorder } from './ElectricBorder';

export interface ElectricLogoProps {
  children: React.ReactNode;
  className?: string;
  color?: string;
  secondaryColor?: string;
  intensity?: 'subtle' | 'normal' | 'high';
  rounded?: string;
}

/**
 * Wraps a brand mark with the React Bits WebGL2 ElectricBorder.
 */
export const ElectricLogo: React.FC<ElectricLogoProps> = ({
  children,
  className,
  color = '#7df9ff',
  secondaryColor = '#10b981',
  intensity = 'normal',
  rounded = 'rounded-2xl',
}) => {
  const borderRadius = rounded === 'rounded-xl' ? 12 : rounded === 'rounded-full' ? 999 : 18;
  const strands = intensity === 'subtle' ? 2 : intensity === 'high' ? 4 : 3;
  const glow = intensity === 'subtle' ? 0.45 : intensity === 'high' ? 0.8 : 0.6;

  return (
    <ElectricBorder
      color={color}
      glowColor={secondaryColor}
      speed={1}
      chaos={0.5}
      spread={0.6}
      strands={strands}
      thickness={1.5}
      glow={glow}
      intensity={0.8}
      borderRadius={borderRadius}
      className={cn('inline-flex items-center justify-center', className)}
    >
      {children}
    </ElectricBorder>
  );
};
