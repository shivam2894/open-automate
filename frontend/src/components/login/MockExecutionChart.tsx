'use client'

import { useId } from 'react'
import { motion } from 'motion/react'
import { cn } from '@/lib/utils'

type MockExecutionChartProps = {
  data: number[]
  min?: number
  max?: number
  className?: string
}

const WIDTH = 240
const HEIGHT = 88
const PAD_Y = 8

export function MockExecutionChart({ data, min = 80, max = 100, className }: MockExecutionChartProps) {
  const gradientId = useId()
  const step = WIDTH / (data.length - 1)
  const points = data.map((value, i) => {
    const ratio = (value - min) / (max - min)
    return [i * step, HEIGHT - PAD_Y - ratio * (HEIGHT - PAD_Y * 2)] as const
  })
  const line = points.map(([x, y], i) => `${i === 0 ? 'M' : 'L'}${x.toFixed(1)} ${y.toFixed(1)}`).join(' ')
  const area = `${line} L${WIDTH} ${HEIGHT} L0 ${HEIGHT} Z`
  const [lastX, lastY] = points[points.length - 1] ?? [0, 0]

  return (
    <div className={cn('flex flex-col rounded-lg border border-border/80 bg-background/50 p-3', className)}>
      <div className="flex items-baseline justify-between">
        <p className="text-[11px] font-medium text-foreground">Pass rate trend</p>
        <p className="font-mono text-[9px] text-muted-foreground">last 10 runs</p>
      </div>
      <div className="mt-1 flex items-baseline gap-1.5">
        <span className="text-lg font-semibold tabular-nums text-foreground">92.3%</span>
        <span className="font-mono text-[10px] text-success">+2.1</span>
      </div>
      <div className="relative mt-2 h-20 w-full">
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        preserveAspectRatio="none"
        className="size-full overflow-visible"
        role="img"
        aria-label="Illustrative pass rate trend rising from 84.6% to 92.3% over ten runs"
      >
        <defs>
          <linearGradient id={gradientId} x1="0" x2="0" y1="0" y2="1">
            <stop offset="0%" stopColor="var(--cyan)" stopOpacity="0.28" />
            <stop offset="100%" stopColor="var(--cyan)" stopOpacity="0" />
          </linearGradient>
        </defs>
        {[0.25, 0.5, 0.75].map((r) => (
          <line
            key={r}
            x1="0"
            x2={WIDTH}
            y1={HEIGHT * r}
            y2={HEIGHT * r}
            stroke="var(--border)"
            strokeDasharray="2 4"
            vectorEffect="non-scaling-stroke"
          />
        ))}
        <motion.path
          d={area}
          fill={`url(#${gradientId})`}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          transition={{ duration: 0.8, delay: 1.6 }}
        />
        <motion.path
          d={line}
          fill="none"
          stroke="var(--cyan)"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
          vectorEffect="non-scaling-stroke"
          initial={{ pathLength: 0, opacity: 0 }}
          animate={{ pathLength: 1, opacity: 1 }}
          transition={{ duration: 1.6, delay: 0.7, ease: [0.65, 0, 0.35, 1] }}
        />
      </svg>
      <motion.span
        aria-hidden="true"
        className="absolute size-2 -translate-x-1/2 -translate-y-1/2 rounded-full bg-cyan ring-2 ring-background shadow-[0_0_10px_var(--cyan)]"
        style={{ left: `${(lastX / WIDTH) * 100}%`, top: `${(lastY / HEIGHT) * 100}%` }}
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        transition={{ duration: 0.3, delay: 2.2 }}
      />
      </div>
    </div>
  )
}
