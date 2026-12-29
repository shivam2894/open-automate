'use client'

import { motion } from 'motion/react'
import { cn } from '@/lib/utils'
import { BlurText } from '@/components/reactbits'

type HeroSectionProps = {
  className?: string
  compact?: boolean
}

const ease = [0.22, 1, 0.36, 1] as const

export function HeroSection({ className, compact = false }: HeroSectionProps) {
  return (
    <div className={cn('flex flex-col', className)}>
      {!compact && (
        <motion.p
          initial={{ opacity: 0, y: 8 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.6, ease }}
          className="mb-3 inline-flex w-fit items-center gap-2 rounded-md border border-primary/30 bg-primary/10 px-2.5 py-1 font-mono text-[10.5px] uppercase tracking-[0.16em] text-emerald-800 dark:text-primary-soft"
        >
          <span aria-hidden="true" className="size-1 rounded-full bg-primary" />
          Unified test automation workspace
        </motion.p>
      )}
      <motion.h1
        initial={{ opacity: 0, y: 14 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.7, ease, delay: 0.05 }}
        className={cn(
          'font-semibold tracking-tight text-balance text-foreground',
          compact
            ? 'text-[1.75rem] leading-[1.15] sm:text-3xl'
             : 'text-[2rem] leading-[1.15] xl:text-[2.125rem]',
        )}
      >
        <BlurText text="Automate confidently." />{' '}
        <span className="bg-gradient-to-r from-foreground/70 via-primary to-cyan/90 bg-clip-text text-transparent">
          Ship fearlessly.
        </span>
      </motion.h1>

      <motion.p
        initial={{ opacity: 0, y: 12 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.7, ease, delay: 0.15 }}
        className={cn(
          'font-medium text-foreground/85',
          compact ? 'mt-3 text-base' : 'mt-3 text-base',
        )}
      >
        From first click to full confidence.
      </motion.p>

      {!compact && (
        <motion.p
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.7, ease, delay: 0.25 }}
          className="mt-2 max-w-xl text-pretty text-sm leading-relaxed text-muted-foreground"
        >
          Design automated tests, capture real user interactions, execute across browsers, and turn every test
          run into <span className="text-cyan">actionable insights</span> — all from one unified workspace.
        </motion.p>
      )}
    </div>
  )
}
