'use client'

import { motion } from 'motion/react'
import { CircleX, FileText, Image as ImageIcon, Terminal, Video } from 'lucide-react'
import { MockExecutionChart } from '../MockExecutionChart'
import { mockPassRateTrend } from '../mock-data'
import { Panel, PanelLabel } from './scene-ui'
import { useCountUp } from './use-scene-timeline'

const ease = [0.22, 1, 0.36, 1] as const

export function InsightsScene() {
  const passRate = useCountUp(92.3, { decimals: 1, delay: 0.2 })
  const executed = useCountUp(1284, { delay: 0.3 })
  const flaky = useCountUp(3, { delay: 0.4, duration: 0.8 })

  return (
    <div className="flex h-full flex-col gap-3">
      <div className="grid grid-cols-3 gap-2">
        <Kpi label="Pass rate" value={`${passRate}%`} delta="+2.1 pts" positive />
        <Kpi label="Tests this week" value={Number(executed).toLocaleString('en-US')} delta="+12%" positive />
        <Kpi label="Flaky tests" value={flaky} delta="−2" positive />
      </div>

      <div className="grid min-h-0 flex-1 gap-3 @xl/stage:grid-cols-[1.1fr_1fr]">
        <MockExecutionChart data={mockPassRateTrend} className="bg-background/40" />

        <motion.div
          initial={{ opacity: 0, x: 12 }}
          animate={{ opacity: 1, x: 0 }}
          transition={{ duration: 0.5, delay: 1.4, ease }}
          className="hidden @xl/stage:block"
        >
          <Panel className="flex h-full flex-col p-3">
            <div className="flex items-center justify-between">
              <PanelLabel>Failure analysis</PanelLabel>
              <span className="font-mono text-[9.5px] text-muted-foreground">run #482</span>
            </div>
            <div className="mt-2.5 flex items-center gap-1.5">
              <CircleX className="size-3.5 shrink-0 text-destructive" aria-hidden="true" />
              <p className="min-w-0 truncate font-mono text-[11px] text-foreground">payment.declined_card_message</p>
            </div>
            <p className="mt-1 font-mono text-[10px] text-muted-foreground">Firefox · failing for 3 runs</p>
            <p className="mt-2.5 rounded-md border border-destructive/20 bg-destructive/[0.06] px-2 py-1.5 font-mono text-[10px] leading-relaxed text-destructive/90">
              Timeout 5000ms waiting for [data-test=decline-msg]
            </p>
            <ul className="mt-auto flex flex-wrap gap-1.5 pt-3" aria-label="Captured artifacts">
              {[
                { icon: ImageIcon, label: 'Screenshot' },
                { icon: Video, label: 'Video' },
                { icon: Terminal, label: 'Console' },
                { icon: FileText, label: 'Trace' },
              ].map(({ icon: Icon, label }, i) => (
                <motion.li
                  key={label}
                  initial={{ opacity: 0, y: 4 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ duration: 0.3, delay: 1.9 + i * 0.08 }}
                  className="flex items-center gap-1 rounded bg-foreground/[0.06] px-1.5 py-0.5 text-[10px] text-foreground/80"
                >
                  <Icon className="size-2.5" aria-hidden="true" />
                  {label}
                </motion.li>
              ))}
            </ul>
          </Panel>
        </motion.div>
      </div>
    </div>
  )
}

function Kpi({ label, value, delta, positive }: { label: string; value: string; delta: string; positive?: boolean }) {
  return (
    <Panel className="px-3 py-2.5">
      <p className="truncate text-[10.5px] text-muted-foreground">{label}</p>
      <div className="mt-1 flex items-baseline gap-1.5">
        <span className="text-lg font-semibold tabular-nums tracking-tight text-foreground">{value}</span>
        <span className={positive ? 'font-mono text-[10px] text-success' : 'font-mono text-[10px] text-destructive'}>
          {delta}
        </span>
      </div>
    </Panel>
  )
}
