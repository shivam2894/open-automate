'use client'

import { AnimatePresence, motion } from 'motion/react'
import { Check, GripVertical, Play } from 'lucide-react'
import { cn } from '@/lib/utils'
import { ActionBadge, actionDot, Panel, PanelLabel, type StepAction } from './scene-ui'
import { usePhase } from './use-scene-timeline'

const steps: { action: StepAction; target: string; value?: string }[] = [
  { action: 'Navigate', target: '/checkout' },
  { action: 'Click', target: '[data-test=guest-checkout]' },
  { action: 'Type', target: '#email', value: 'jordan@acme.io' },
  { action: 'Type', target: '#card-number', value: '4242 •••• ••••' },
  { action: 'Click', target: 'button#pay' },
  { action: 'Assert', target: '.order-confirmation', value: 'is visible' },
]

const library: StepAction[] = ['Navigate', 'Click', 'Type', 'Assert', 'Wait']

const schedule = [450, 1150, 1850, 2550, 3250, 3950, 4800] as const

export function AuthoringScene() {
  const phase = usePhase(schedule)
  const visibleSteps = steps.slice(0, Math.min(phase, steps.length))
  const saved = phase > steps.length
  const picking = phase < steps.length ? steps[phase]!.action : null

  return (
    <div className="flex h-full gap-4">
      <aside className="hidden w-36 shrink-0 flex-col gap-1.5 @xl/stage:flex">
        <PanelLabel className="mb-1.5">Step library</PanelLabel>
        {library.map((action) => {
          const active = action === picking
          return (
            <div
              key={action}
              className={cn(
                'flex items-center gap-2 rounded-md border px-2.5 py-1.5 text-[11.5px] transition-all duration-300',
                active
                  ? 'translate-x-1 border-primary/45 bg-primary/10 text-foreground'
                  : 'border-border/70 bg-card/30 text-muted-foreground',
              )}
            >
              <span className={cn('size-1.5 rounded-full', actionDot[action])} aria-hidden="true" />
              {action}
            </div>
          )
        })}
        <p className="mt-auto text-[11px] leading-relaxed text-muted-foreground/80">
          Drag reusable steps into a test case.
        </p>
      </aside>

      <Panel className="flex min-w-0 flex-1 flex-col">
        <div className="flex items-center gap-2 border-b border-border/70 px-3 py-2.5">
          <p className="min-w-0 truncate font-mono text-[11.5px] text-foreground">checkout.guest_with_saved_card</p>
          <span className="hidden rounded bg-foreground/[0.06] px-1.5 py-0.5 font-mono text-[9.5px] text-muted-foreground @md/stage:inline">
            @smoke
          </span>
          <span className="ml-auto flex shrink-0 items-center gap-1.5 font-mono text-[10px]">
            <AnimatePresence mode="wait" initial={false}>
              {saved ? (
                <motion.span
                  key="saved"
                  initial={{ opacity: 0, y: 4 }}
                  animate={{ opacity: 1, y: 0 }}
                  className="flex items-center gap-1 text-success"
                >
                  <Check className="size-3" aria-hidden="true" />
                  Saved · v3
                </motion.span>
              ) : (
                <motion.span key="draft" exit={{ opacity: 0, y: -4 }} className="text-muted-foreground">
                  Editing…
                </motion.span>
              )}
            </AnimatePresence>
          </span>
        </div>

        <ol className="flex flex-1 flex-col gap-1 overflow-hidden p-2">
          <AnimatePresence initial={false}>
            {visibleSteps.map((step, i) => (
              <motion.li
                key={step.target}
                layout
                initial={{ opacity: 0, y: -8, backgroundColor: 'var(--highlight)' }}
                animate={{ opacity: 1, y: 0, backgroundColor: 'var(--highlight-clear)' }}
                transition={{ duration: 0.45, ease: [0.22, 1, 0.36, 1], backgroundColor: { duration: 1.2 } }}
                className="flex items-center gap-2.5 rounded-md px-2 py-1.5"
              >
                <span className="w-4 shrink-0 text-right font-mono text-[10px] text-muted-foreground/70">{i + 1}</span>
                <GripVertical className="size-3 shrink-0 text-muted-foreground/50" aria-hidden="true" />
                <ActionBadge action={step.action} />
                <span className="min-w-0 truncate font-mono text-[11px] text-foreground/90">{step.target}</span>
                {step.value && (
                  <span className="ml-auto hidden shrink-0 truncate font-mono text-[10.5px] text-muted-foreground @md/stage:inline">
                    {step.value}
                  </span>
                )}
              </motion.li>
            ))}
          </AnimatePresence>
        </ol>

        <div className="flex items-center justify-between border-t border-border/70 px-3 py-2">
          <p className="font-mono text-[10.5px] tabular-nums text-muted-foreground">
            {visibleSteps.length} steps · Chromium, Firefox, WebKit
          </p>
          <span
            className={cn(
              'flex items-center gap-1 rounded-md px-2 py-1 text-[10.5px] font-medium transition-colors duration-500',
              saved ? 'bg-primary text-primary-foreground' : 'bg-foreground/[0.06] text-muted-foreground',
            )}
          >
            <Play className="size-2.5 fill-current" aria-hidden="true" />
            Run test
          </span>
        </div>
      </Panel>
    </div>
  )
}
