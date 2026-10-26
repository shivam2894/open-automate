'use client'

import { useId, useRef, useState, type ComponentType, type KeyboardEvent } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { ChartLine, Globe, MousePointerClick, PenTool, type LucideIcon } from 'lucide-react'
import { cn } from '@/lib/utils'
import { AuthoringScene } from './AuthoringScene'
import { ExecuteScene } from './ExecuteScene'
import { InsightsScene } from './InsightsScene'
import { RecordScene } from './RecordScene'

type Feature = {
  id: string
  title: string
  description: string
  section: string
  icon: LucideIcon
  Scene: ComponentType
}

const features: Feature[] = [
  {
    id: 'author',
    title: 'Visual test authoring',
    description: 'Compose readable test cases from structured, reusable steps.',
    section: 'Test cases',
    icon: PenTool,
    Scene: AuthoringScene,
  },
  {
    id: 'record',
    title: 'Record & playback',
    description: 'Capture real browser interactions as reusable automated tests.',
    section: 'Recorder',
    icon: MousePointerClick,
    Scene: RecordScene,
  },
  {
    id: 'execute',
    title: 'Cross-browser execution',
    description: 'Run suites in parallel across Chromium, Firefox, and WebKit.',
    section: 'Executions',
    icon: Globe,
    Scene: ExecuteScene,
  },
  {
    id: 'analyze',
    title: 'Actionable insights',
    description: 'Track pass rates, spot flaky tests, and triage failures fast.',
    section: 'Insights',
    icon: ChartLine,
    Scene: InsightsScene,
  },
]

const SCENE_MS = 8000
const ease = [0.22, 1, 0.36, 1] as const

export function FeatureTour({ className, delay = 0.3 }: { className?: string; delay?: number }) {
  const [active, setActive] = useState(0)
  const [paused, setPaused] = useState(false)
  const baseId = useId()
  const tabRefs = useRef<(HTMLButtonElement | null)[]>([])
  const feature = features[active] ?? features[0]!
  const count = features.length

  const tabId = (id: string) => `${baseId}-tab-${id}`
  const panelId = (id: string) => `${baseId}-panel-${id}`

  function onTabKeyDown(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    const targets: Record<string, number> = { ArrowRight: index + 1, ArrowLeft: index - 1, Home: 0, End: count - 1 }
    if (!(event.key in targets)) return
    event.preventDefault()
    const next = (targets[event.key]! + count) % count
    setActive(next)
    tabRefs.current[next]?.focus()
  }

  return (
    <motion.div
      initial={{ opacity: 0, y: 16 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.8, delay, ease }}
      className={cn('flex flex-col gap-6', className)}
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocus={() => setPaused(true)}
      onBlur={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setPaused(false)
      }}
    >
      <div className="relative">
        <div
          aria-hidden="true"
          className="pointer-events-none absolute -inset-px rounded-xl bg-gradient-to-b from-foreground/[0.14] via-border/30 to-transparent"
        />
        <div className="@container/stage relative overflow-hidden rounded-xl border border-border/80 bg-surface shadow-[0_40px_80px_-40px_var(--shadow-ink)]">
          <div className="flex items-center gap-3 border-b border-border/70 bg-background/60 px-4 py-2.5">
            <div className="flex gap-1.5" aria-hidden="true">
              <span className="size-2.5 rounded-full bg-chrome-dot" />
              <span className="size-2.5 rounded-full bg-chrome-dot" />
              <span className="size-2.5 rounded-full bg-chrome-dot" />
            </div>
            <p className="flex min-w-0 items-center gap-1.5 truncate font-mono text-[10.5px] text-muted-foreground">
              <span className="hidden sm:inline">Commerce Portal</span>
              <span className="hidden text-muted-foreground/50 sm:inline" aria-hidden="true">
                /
              </span>
              <AnimatePresence mode="wait" initial={false}>
                <motion.span
                  key={feature.id}
                  initial={{ opacity: 0, y: 4 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, y: -4 }}
                  transition={{ duration: 0.2 }}
                  className="text-foreground/90"
                >
                  {feature.section}
                </motion.span>
              </AnimatePresence>
            </p>
            <span className="ml-auto shrink-0 font-mono text-[10px] tabular-nums text-muted-foreground/80">
              {paused ? 'Paused' : `${String(active + 1).padStart(2, '0')} / ${String(count).padStart(2, '0')}`}
            </span>
          </div>

          <div className="tour-stage relative h-[340px] p-4 lg:h-[310px]">
            <AnimatePresence mode="wait" initial={false}>
              <motion.div
                key={feature.id}
                role="tabpanel"
                id={panelId(feature.id)}
                aria-labelledby={tabId(feature.id)}
                initial={{ opacity: 0, y: 10, filter: 'blur(6px)' }}
                animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
                exit={{ opacity: 0, y: -8, filter: 'blur(6px)' }}
                transition={{ duration: 0.35, ease }}
                className="h-full"
              >
                <feature.Scene />
              </motion.div>
            </AnimatePresence>
          </div>
        </div>
        <p className="sr-only">Illustrative product walkthrough. Values shown are examples, not real data.</p>
      </div>

      <div role="tablist" aria-label="OpenAutomate capabilities" className="grid grid-cols-2 gap-x-5 gap-y-5 sm:grid-cols-4">
        {features.map((f, i) => {
          const selected = i === active
          const Icon = f.icon
          return (
            <button
              key={f.id}
              ref={(el) => {
                tabRefs.current[i] = el
              }}
              type="button"
              role="tab"
              id={tabId(f.id)}
              aria-selected={selected}
              aria-controls={panelId(f.id)}
              tabIndex={selected ? 0 : -1}
              onClick={() => setActive(i)}
              onKeyDown={(e) => onTabKeyDown(e, i)}
              className="group relative flex flex-col items-start rounded-sm pt-4 text-left outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-4 focus-visible:ring-offset-background"
            >
              <span aria-hidden="true" className="absolute inset-x-0 top-0 h-px overflow-hidden bg-border">
                {selected && (
                  <span
                    key={`${f.id}-${active}`}
                    className="tour-progress absolute inset-0 origin-left bg-gradient-to-r from-primary to-cyan"
                    style={{ animationDuration: `${SCENE_MS}ms`, animationPlayState: paused ? 'paused' : 'running' }}
                    onAnimationEnd={() => setActive((i + 1) % count)}
                  />
                )}
              </span>
              <span
                className={cn(
                  'flex items-center gap-2 font-mono text-[10.5px] transition-colors duration-300',
                  selected ? 'text-foreground' : 'text-muted-foreground/70 group-hover:text-muted-foreground',
                )}
              >
                <Icon className={cn('size-3.5', selected && 'text-primary')} aria-hidden="true" />
                {String(i + 1).padStart(2, '0')}
              </span>
              <span
                className={cn(
                  'mt-2 text-sm font-medium transition-colors duration-300',
                  selected ? 'text-foreground' : 'text-foreground/60 group-hover:text-foreground/85',
                )}
              >
                {f.title}
              </span>
              <span
                className={cn(
                  'mt-1 text-[12.5px] leading-relaxed transition-colors duration-300',
                  selected ? 'text-muted-foreground' : 'text-muted-foreground/60',
                )}
              >
                {f.description}
              </span>
            </button>
          )
        })}
      </div>
    </motion.div>
  )
}
