'use client'

import { useId, useState } from 'react'
import { ChevronDown } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { cn } from '@/lib/utils'
import { FeatureTour } from './tour/FeatureTour'

/** Product tour for screens below `lg`: collapsible on mobile, always visible on tablet. */
export function CompactShowcase({ className }: { className?: string }) {
  const [open, setOpen] = useState(false)
  const panelId = useId()

  return (
    <div className={className}>
      <div className="hidden md:block">
        <FeatureTour delay={0.4} />
      </div>

      <div className="md:hidden">
        <button
          type="button"
          onClick={() => setOpen((v) => !v)}
          aria-expanded={open}
          aria-controls={panelId}
          className="flex min-h-11 w-full items-center justify-between rounded-lg border border-border bg-card/50 px-4 text-sm font-medium text-foreground transition-colors hover:bg-card focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
        >
          {open ? 'Hide product tour' : 'See OpenAutomate in action'}
          <ChevronDown
            className={cn('size-4 text-muted-foreground transition-transform duration-200', open && 'rotate-180')}
            aria-hidden="true"
          />
        </button>
        <AnimatePresence initial={false}>
          {open && (
            <motion.div
              id={panelId}
              initial={{ opacity: 0, height: 0 }}
              animate={{ opacity: 1, height: 'auto' }}
              exit={{ opacity: 0, height: 0 }}
              transition={{ duration: 0.3, ease: 'easeOut' }}
              className="overflow-hidden"
            >
              <FeatureTour delay={0} className="pt-4" />
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  )
}
