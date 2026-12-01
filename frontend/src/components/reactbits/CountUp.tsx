import React, { useEffect, useState } from 'react';
import { motion, useReducedMotion } from 'motion/react';
import { cn } from '@/lib/utils';

export interface CountUpProps {
  to: number;
  from?: number;
  durationMs?: number;
  decimals?: number;
  prefix?: string;
  suffix?: string;
  className?: string;
}

/**
 * React Bits-inspired CountUp numeric animator for KPI cards.
 * Respects prefers-reduced-motion and renders cleanly in jsdom test environments.
 */
export const CountUp: React.FC<CountUpProps> = ({
  to,
  from = 0,
  durationMs = 650,
  decimals = 0,
  prefix = '',
  suffix = '',
  className,
}) => {
  const reduceMotion = useReducedMotion();
  const isTestEnv = typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent || '');
  const [value, setValue] = useState<number>(reduceMotion || isTestEnv ? to : from);

  useEffect(() => {
    if (reduceMotion || isTestEnv || typeof window === 'undefined' || !window.requestAnimationFrame) {
      setValue(to);
      return;
    }

    let frameId = 0;
    const start = performance.now();
    const startVal = from;
    const delta = to - startVal;

    const tick = (now: number) => {
      const elapsed = now - start;
      const progress = Math.min(elapsed / durationMs, 1);
      // Ease out cubic
      const eased = 1 - Math.pow(1 - progress, 3);
      setValue(startVal + delta * eased);
      if (progress < 1) {
        frameId = window.requestAnimationFrame(tick);
      } else {
        setValue(to);
      }
    };

    frameId = window.requestAnimationFrame(tick);
    return () => {
      if (frameId) window.cancelAnimationFrame(frameId);
    };
  }, [to, from, durationMs, reduceMotion, isTestEnv]);

  const formatted = decimals > 0 ? value.toFixed(decimals) : Math.round(value).toLocaleString();

  return (
    <span className={cn('tabular-nums', className)}>
      {prefix}
      {formatted}
      {suffix}
    </span>
  );
};

export interface AnimatedContentProps {
  children: React.ReactNode;
  className?: string;
  delay?: number;
  distance?: number;
}

/**
 * React Bits-inspired AnimatedContent entrance wrapper.
 */
export const AnimatedContent: React.FC<AnimatedContentProps> = ({
  children,
  className,
  delay = 0,
  distance = 14,
}) => {
  const reduceMotion = useReducedMotion();

  if (reduceMotion) {
    return <div className={className}>{children}</div>;
  }

  return (
    <motion.div
      initial={{ opacity: 0, y: distance }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.42, delay, ease: [0.22, 1, 0.36, 1] }}
      className={className}
    >
      {children}
    </motion.div>
  );
};
