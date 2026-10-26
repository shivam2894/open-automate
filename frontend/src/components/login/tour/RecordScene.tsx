'use client'

import type { ReactNode } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { CircleCheck, MousePointer2 } from 'lucide-react'
import { cn } from '@/lib/utils'
import { ActionBadge, Panel, PanelLabel, type StepAction } from './scene-ui'
import { usePhase } from './use-scene-timeline'

/*
 * Phases: 1 cursor → email · 2 type email · 3 cursor → card · 4 type card
 *         5 cursor → pay · 6 click pay · 7 confirmation + assertion captured
 */
const schedule = [500, 1100, 2300, 2800, 4000, 4600, 5300] as const

const captured: { at: number; action: StepAction; target: string }[] = [
  { at: 0, action: 'Navigate', target: 'acme.store/checkout' },
  { at: 2, action: 'Type', target: '#email' },
  { at: 4, action: 'Type', target: '#card-number' },
  { at: 6, action: 'Click', target: 'button#pay' },
  { at: 7, action: 'Assert', target: 'text=Order confirmed' },
]

type Target = 'start' | 'email' | 'card' | 'pay'

function cursorTarget(phase: number): Target {
  if (phase >= 5) return 'pay'
  if (phase >= 3) return 'card'
  if (phase >= 1) return 'email'
  return 'start'
}

export function RecordScene() {
  const phase = usePhase(schedule)
  const target = cursorTarget(phase)
  const steps = captured.filter((s) => phase >= s.at)

  return (
    <div className="flex h-full gap-4">
      <Panel className="relative flex min-w-0 flex-1 flex-col overflow-hidden">
        <div className="flex items-center gap-2 border-b border-border/70 px-3 py-2">
          <span className="relative flex size-2" aria-hidden="true">
            <span className="absolute inline-flex size-full animate-ping rounded-full bg-destructive/60" />
            <span className="relative inline-flex size-2 rounded-full bg-destructive" />
          </span>
          <span className="font-mono text-[10px] font-medium tracking-wider text-destructive">REC</span>
          <span className="min-w-0 flex-1 truncate rounded bg-foreground/[0.05] px-2 py-0.5 font-mono text-[10.5px] text-muted-foreground">
            acme.store/checkout
          </span>
          <span className="shrink-0 font-mono text-[10px] tabular-nums text-muted-foreground @lg/stage:hidden">
            {steps.length} steps
          </span>
        </div>

        <div className="relative flex flex-1 flex-col gap-3 px-5 py-4">
          <p className="text-[13px] font-semibold text-foreground">Checkout</p>

          <Field label="Email" filled={phase >= 2} value="jordan@acme.io" cursor={target === 'email'} />
          <Field label="Card number" filled={phase >= 4} value="4242 4242 4242 4242" cursor={target === 'card'} />

          <div className="relative mt-1 self-start">
            <motion.span
              animate={phase === 6 ? { scale: [1, 0.95, 1] } : { scale: 1 }}
              transition={{ duration: 0.25 }}
              className="inline-flex rounded-md bg-primary px-4 py-1.5 text-[11.5px] font-medium text-primary-foreground"
            >
              Pay $48.00
            </motion.span>
            {target === 'pay' && <Cursor clicking={phase >= 6} />}
          </div>

          {target === 'start' && (
            <div className="absolute bottom-6 right-10">
              <Cursor />
            </div>
          )}

          <AnimatePresence>
            {phase >= 7 && (
              <motion.div
                initial={{ opacity: 0, y: 8, scale: 0.97 }}
                animate={{ opacity: 1, y: 0, scale: 1 }}
                transition={{ duration: 0.4, ease: [0.22, 1, 0.36, 1] }}
                className="absolute inset-x-5 bottom-4 flex items-center gap-2 rounded-md border border-success/30 bg-success/10 px-3 py-2"
              >
                <CircleCheck className="size-3.5 text-success" aria-hidden="true" />
                <p className="text-[11.5px] font-medium text-foreground">Order confirmed</p>
                <span className="ml-auto font-mono text-[10px] text-success">#AC-20418</span>
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </Panel>

      <aside className="hidden w-56 shrink-0 flex-col @lg/stage:flex">
        <div className="mb-2.5 flex items-center justify-between">
          <PanelLabel>Captured steps</PanelLabel>
          <span className="font-mono text-[10px] tabular-nums text-muted-foreground">{steps.length}</span>
        </div>
        <ol className="flex flex-col gap-1.5">
          <AnimatePresence initial={false}>
            {steps.map((step) => (
              <motion.li
                key={step.target}
                layout
                initial={{ opacity: 0, x: 12 }}
                animate={{ opacity: 1, x: 0 }}
                transition={{ duration: 0.4, ease: [0.22, 1, 0.36, 1] }}
                className="flex items-center gap-2 rounded-md border border-border/70 bg-card/40 px-2 py-1.5"
              >
                <ActionBadge action={step.action} />
                <span className="min-w-0 truncate font-mono text-[10.5px] text-foreground/85">{step.target}</span>
              </motion.li>
            ))}
          </AnimatePresence>
        </ol>
        <AnimatePresence>
          {phase >= 7 && (
            <motion.p
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ delay: 0.3 }}
              className="mt-auto text-[11px] leading-relaxed text-muted-foreground"
            >
              Saved as a reusable test — <span className="text-foreground">ready for playback.</span>
            </motion.p>
          )}
        </AnimatePresence>
      </aside>
    </div>
  )
}

function Field({ label, value, filled, cursor }: { label: string; value: string; filled: boolean; cursor: boolean }) {
  return (
    <div className="flex flex-col gap-1">
      <span className="text-[10.5px] text-muted-foreground">{label}</span>
      <FieldBox active={cursor}>
        {filled && (
          <motion.span
            initial={{ clipPath: 'inset(0 100% 0 0)' }}
            animate={{ clipPath: 'inset(0 0% 0 0)' }}
            transition={{ duration: 0.9, ease: 'linear' }}
            className="font-mono text-[11px] text-foreground"
          >
            {value}
          </motion.span>
        )}
        {cursor && <Cursor clicking={!filled} />}
      </FieldBox>
    </div>
  )
}

function FieldBox({ active, children }: { active: boolean; children: ReactNode }) {
  return (
    <div
      className={cn(
        'relative flex h-8 w-full max-w-[280px] items-center rounded-md border bg-background/60 px-2.5 transition-colors duration-300',
        active ? 'border-primary/60 ring-2 ring-primary/15' : 'border-border',
      )}
    >
      {children}
    </div>
  )
}

function Cursor({ clicking = false }: { clicking?: boolean }) {
  return (
    <motion.span
      layoutId="record-cursor"
      transition={{ type: 'spring', stiffness: 120, damping: 20 }}
      aria-hidden="true"
      className="pointer-events-none absolute -right-3 top-1/2 z-10"
    >
      {clicking && (
        <motion.span
          className="absolute -left-2 -top-2 size-5 rounded-full border border-primary"
          initial={{ scale: 0.3, opacity: 0.9 }}
          animate={{ scale: 1.6, opacity: 0 }}
          transition={{ duration: 0.7, delay: 0.35 }}
        />
      )}
      <MousePointer2 className="size-4 fill-foreground text-background drop-shadow-[0_2px_4px_var(--shadow-ink)]" />
    </motion.span>
  )
}
