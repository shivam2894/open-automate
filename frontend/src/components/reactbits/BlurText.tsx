import React from 'react';
import { motion, useReducedMotion } from 'motion/react';
import { cn } from '@/lib/utils';

export interface BlurTextProps {
  text: string;
  className?: string;
  delay?: number;
  stagger?: number;
  as?: 'span' | 'h1' | 'h2' | 'p';
}

/**
 * React Bits-inspired BlurText reveal animation.
 */
export const BlurText: React.FC<BlurTextProps> = ({
  text,
  className,
  delay = 0,
  stagger = 0.045,
  as = 'span',
}) => {
  const reduceMotion = useReducedMotion();
  const words = text.split(' ');
  const Tag = as;

  if (reduceMotion) {
    return <Tag className={className}>{text}</Tag>;
  }

  return (
    <Tag className={cn('inline-flex flex-wrap gap-x-[0.26em]', className)}>
      {words.map((word, idx) => (
        <motion.span
          key={`${word}-${idx}`}
          initial={{ opacity: 0, filter: 'blur(8px)', y: 8 }}
          animate={{ opacity: 1, filter: 'blur(0px)', y: 0 }}
          transition={{
            duration: 0.45,
            delay: delay + idx * stagger,
            ease: [0.22, 1, 0.36, 1],
          }}
          className="inline-block"
        >
          {word}
        </motion.span>
      ))}
    </Tag>
  );
};

export interface ShinyTextProps {
  children: React.ReactNode;
  className?: string;
}

/**
 * React Bits-inspired ShinyText metallic sweep effect for status pills and taglines.
 */
export const ShinyText: React.FC<ShinyTextProps> = ({ children, className }) => {
  return (
    <span
      className={cn(
        'inline-block bg-[length:220%_100%] bg-clip-text text-transparent motion-reduce:bg-none motion-reduce:text-current',
        className
      )}
      style={{
        backgroundImage:
          'linear-gradient(110deg, currentColor 35%, rgba(255,255,255,0.95) 50%, currentColor 65%)',
        animation: 'rb-shiny-sweep 3.8s linear infinite',
      }}
    >
      {children}
    </span>
  );
};
