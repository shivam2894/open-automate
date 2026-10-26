'use client'

import { AnimatePresence, motion } from 'motion/react'
import { CircleCheck, CircleX, LoaderCircle } from 'lucide-react'
import { cn } from '@/lib/utils'
import { Panel, PanelLabel } from './scene-ui'
import { useTicker } from './use-scene-timeline'

const MAX_TICK = 40

const lanes = [
  { browser: 'Chromium', short: 'Cr', worker: 'worker-01', total: 9, finishTick: 28, failAt: null },
  { browser: 'Firefox', short: 'Ff', worker: 'worker-02', total: 9, finishTick: 34, failAt: 0.55 },
  { browser: 'WebKit', short: 'Wk', worker: 'worker-03', total: 8, finishTick: 38, failAt: null },
] as const

const resultNames = [
  'checkout.guest_with_saved_card',
  'cart.update_quantity_inline',
  'checkout.apply_promo_code',
  'shipping.address_autocomplete',
  'payment.declined_card_message',
  'order.confirmation_summary',
  'auth.session_timeout_redirect',
  'search.filters_persist_on_back',
]

export function ExecuteScene() {
  const tick = useTicker(MAX_TICK, 120, 350)

  const laneState = lanes.map((lane) => {
    const progress = Math.min(1, tick / lane.finishTick)
    const done = Math.round(lane.total * progress)
    const failed = lane.failAt !== null && progress >= lane.failAt ? 1 : 0
    return { ...lane, progress, done, failed, complete: progress >= 1 }
  })

  const executed = laneState.reduce((sum, l) => sum + l.done, 0)
  const failed = laneState.reduce((sum, l) => sum + l.failed, 0)
  const allComplete = laneState.every((l) => l.complete)
  const seconds = Math.round(tick * 2.4)

  const recent = Array.from({ length: executed }, (_, i) => {
    const lane = lanes[i % lanes.length]!
    const name = resultNames[i % resultNames.length]
    return { id: i, name, browser: lane.browser, failed: name === 'payment.declined_card_message' && lane.browser === 'Firefox' }
  })
    .slice(-2)
    .reverse()

  return (
    <div className="flex h-full flex-col gap-3">
      <div className="flex flex-wrap items-end justify-between gap-2">
        <div>
          <p className="text-[13px] font-semibold text-foreground">Checkout Regression</p>
          <p className="mt-0.5 font-mono text-[10.5px] text-muted-foreground">26 tests · 3 parallel workers · staging</p>
        </div>
        <div className="flex items-center gap-3 font-mono text-[10.5px] tabular-nums">
          <span className="text-muted-foreground">
            {String(Math.floor(seconds / 60)).padStart(2, '0')}:{String(seconds % 60).padStart(2, '0')}
          </span>
          <span
            className={cn(
              'rounded px-1.5 py-0.5 ring-1 ring-inset transition-colors duration-500',
              allComplete ? 'bg-success/10 text-success ring-success/25' : 'bg-primary/10 text-primary-soft ring-primary/25',
            )}
          >
            {allComplete ? 'Completed' : 'Running'}
          </span>
        </div>
      </div>

      <Panel className="divide-y divide-border/60">
        {laneState.map((lane) => (
          <div key={lane.browser} className="flex items-center gap-3 px-3 py-2.5">
            <span className="grid size-6 shrink-0 place-items-center rounded-md bg-foreground/[0.06] font-mono text-[9.5px] font-semibold text-foreground/80">
              {lane.short}
            </span>
            <div className="w-20 shrink-0">
              <p className="text-[11.5px] font-medium text-foreground">{lane.browser}</p>
              <p className="font-mono text-[9.5px] text-muted-foreground">{lane.worker}</p>
            </div>
            <div className="relative h-1.5 min-w-0 flex-1 overflow-hidden rounded-full bg-foreground/[0.06]">
              <div
                className={cn(
                  'absolute inset-y-0 left-0 rounded-full transition-[width] duration-150 ease-linear',
                  lane.failed ? 'bg-gradient-to-r from-primary to-destructive' : 'bg-gradient-to-r from-primary to-cyan',
                )}
                style={{ width: `${lane.progress * 100}%` }}
              />
            </div>
            <span className="w-9 shrink-0 text-right font-mono text-[10.5px] tabular-nums text-foreground/80">
              {lane.done}/{lane.total}
            </span>
            <span className="hidden w-16 shrink-0 items-center justify-end gap-1 font-mono text-[10px] @md/stage:flex">
              {!lane.complete ? (
                <>
                  <LoaderCircle className="size-3 animate-spin text-muted-foreground" aria-hidden="true" />
                  <span className="text-muted-foreground">running</span>
                </>
              ) : lane.failed ? (
                <span className="text-destructive">1 failed</span>
              ) : (
                <span className="text-success">passed</span>
              )}
            </span>
          </div>
        ))}
      </Panel>

      <div className="flex min-h-0 flex-1 flex-col">
        <div className="mb-2 flex items-center justify-between">
          <PanelLabel>Live results</PanelLabel>
          <span className="font-mono text-[10px] tabular-nums text-muted-foreground">
            <span className="text-success">{executed - failed} passed</span>
            {failed > 0 && <span className="text-destructive"> · {failed} failed</span>}
          </span>
        </div>
        <ul className="flex min-h-0 flex-col gap-1 overflow-hidden">
          <AnimatePresence initial={false} mode="popLayout">
            {recent.map((r) => (
              <motion.li
                key={r.id}
                layout
                initial={{ opacity: 0, y: -6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0 }}
                transition={{ duration: 0.25 }}
                className="flex items-center gap-2 rounded-md bg-card/30 px-2.5 py-1.5"
              >
                {r.failed ? (
                  <CircleX className="size-3 shrink-0 text-destructive" aria-hidden="true" />
                ) : (
                  <CircleCheck className="size-3 shrink-0 text-success" aria-hidden="true" />
                )}
                <span className="min-w-0 truncate font-mono text-[10.5px] text-foreground/85">{r.name}</span>
                <span className="ml-auto shrink-0 font-mono text-[10px] text-muted-foreground">{r.browser}</span>
              </motion.li>
            ))}
          </AnimatePresence>
        </ul>
      </div>
    </div>
  )
}
