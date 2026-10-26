import type { ReactNode } from 'react'
import { cn } from '@/lib/utils'

export type StepAction = 'Navigate' | 'Click' | 'Type' | 'Assert' | 'Wait'

const actionStyles: Record<StepAction, string> = {
  Navigate: 'text-foreground/80 bg-foreground/[0.06] ring-foreground/10',
  Click: 'text-primary-soft bg-primary/10 ring-primary/25',
  Type: 'text-cyan bg-cyan/10 ring-cyan/20',
  Assert: 'text-success bg-success/10 ring-success/20',
  Wait: 'text-muted-foreground bg-muted ring-border',
}

export const actionDot: Record<StepAction, string> = {
  Navigate: 'bg-foreground/60',
  Click: 'bg-primary',
  Type: 'bg-cyan',
  Assert: 'bg-success',
  Wait: 'bg-muted-foreground',
}

export function ActionBadge({ action, className }: { action: StepAction; className?: string }) {
  return (
    <span
      className={cn(
        'inline-flex w-[58px] shrink-0 justify-center rounded px-1.5 py-0.5 font-mono text-[10px] font-medium ring-1 ring-inset',
        actionStyles[action],
        className,
      )}
    >
      {action}
    </span>
  )
}

export function PanelLabel({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <p className={cn('font-mono text-[10px] font-medium uppercase tracking-[0.14em] text-muted-foreground', className)}>
      {children}
    </p>
  )
}

export function Panel({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cn('rounded-lg border border-border/70 bg-background/40', className)}>{children}</div>
}
