'use client'

import { motion, useReducedMotion } from 'motion/react'
import { cn } from '@/lib/utils'
import { DotGrid } from '@/components/reactbits'
import { HeroSection } from './HeroSection'
import { OpenAutomateBrand } from './OpenAutomateBrand'
import { FeatureTour } from './tour/FeatureTour'
import { CapabilityRail } from './CapabilityRail'

export function LoginShowcase({ className }: { className?: string }) {
  return (
    <section
      aria-label="OpenAutomate product overview"
      className={cn('login-showcase relative isolate flex-col overflow-hidden px-8 py-6 xl:px-10', className)}
    >
      <ShowcaseBackdrop />

      <div className="mx-auto flex w-full max-w-[880px] xl:max-w-[960px] 2xl:max-w-[1040px] flex-1 flex-col justify-start">
        <div className="flex items-center justify-between gap-6 pb-6 pt-2 xl:pt-4">
          <OpenAutomateBrand size="lg" />
          <div className="hidden items-center gap-2.5 rounded-full border border-border/80 bg-surface/75 px-4 py-2 font-mono text-xs text-muted-foreground shadow-sm xl:flex">
            <span className="relative flex size-2">
              <span className="absolute inline-flex size-full animate-ping rounded-full bg-primary/70 motion-reduce:animate-none" />
              <span className="relative inline-flex size-2 rounded-full bg-primary" />
            </span>
            Playwright engine · Chromium · Firefox · WebKit
          </div>
        </div>
        <div className="login-showcase-content flex flex-1 flex-col justify-start gap-6 xl:gap-8 pt-2 pb-6">
          <HeroSection className="login-showcase-heading" />
          <FeatureTour className="login-showcase-tour" />
          <CapabilityRail />
        </div>
      </div>
    </section>
  )
}

function ShowcaseBackdrop() {
  const reduceMotion = useReducedMotion()

  return (
    <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10">
      <DotGrid />
      <div className="absolute inset-0 bg-[linear-gradient(to_right,var(--grid-line)_1px,transparent_1px),linear-gradient(to_bottom,var(--grid-line)_1px,transparent_1px)] bg-[size:56px_56px] [mask-image:radial-gradient(ellipse_70%_55%_at_45%_45%,black,transparent)]" />
      <motion.div
        className="absolute -left-40 top-[-15%] size-[560px] rounded-full bg-primary/[0.09] blur-[140px]"
        animate={reduceMotion ? {} : { x: [0, 40, 0], y: [0, 30, 0] }}
        transition={{ duration: 26, repeat: Infinity, ease: 'easeInOut' }}
      />
      <motion.div
        className="absolute bottom-[0%] right-[-15%] size-[460px] rounded-full bg-cyan/[0.06] blur-[140px]"
        animate={reduceMotion ? {} : { x: [0, -30, 0], y: [0, -24, 0] }}
        transition={{ duration: 30, repeat: Infinity, ease: 'easeInOut' }}
      />
    </div>
  )
}
