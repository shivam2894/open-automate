import { motion, useMotionTemplate, useMotionValue, useReducedMotion, type Variants } from 'motion/react'
import {
  Boxes,
  Crosshair,
  Database,
  FolderGit2,
  History,
  Layers,
  ScanSearch,
  Stethoscope,
  type LucideIcon,
} from 'lucide-react'
import { cn } from '@/lib/utils'

type Capability = { icon: LucideIcon; label: string; detail: string }

/** Platform modules beyond the animated tour. Keep this list in sync with shipped features. */
export const capabilities: Capability[] = [
  { icon: Boxes, label: 'Object Repository', detail: 'Reusable elements with prioritized fallback locators' },
  { icon: Crosshair, label: 'Web Spy', detail: 'Inspect pages and capture locator strategies' },
  { icon: Layers, label: 'Test Suites', detail: 'Group, run and monitor test cases together' },
  { icon: Database, label: 'Data Manager', detail: 'CSV, TSV, JSON, XLS(X), XML and YAML datasets' },
  { icon: History, label: 'Execution History', detail: 'Statuses, durations and results of past runs' },
  { icon: ScanSearch, label: 'Trace Viewer', detail: 'Step through Playwright traces action by action' },
  { icon: Stethoscope, label: 'Diagnostics', detail: 'Logs and screenshots to troubleshoot failures' },
  { icon: FolderGit2, label: 'Git Collaboration', detail: 'Version-controlled automation projects' },
]

const gridVariants: Variants = {
  hidden: {},
  show: { transition: { staggerChildren: 0.06, delayChildren: 0.45 } },
}

const cardVariants: Variants = {
  hidden: { opacity: 0, y: 14, scale: 0.97 },
  show: {
    opacity: 1,
    y: 0,
    scale: 1,
    transition: { duration: 0.55, ease: [0.22, 1, 0.36, 1] },
  },
}

export function CapabilityRail({ className }: { className?: string }) {
  const reduceMotion = useReducedMotion()

  return (
    <section aria-labelledby="capability-rail-title" className={cn('flex flex-col gap-4', className)}>
      <div className="flex items-center gap-3">
        <h2 id="capability-rail-title" className="font-mono text-[10.5px] uppercase tracking-[0.18em] text-muted-foreground">
          Also in the workspace
        </h2>
        <span aria-hidden="true" className="h-px flex-1 bg-gradient-to-r from-border to-transparent" />
        <span className="font-mono text-[10px] tabular-nums text-muted-foreground/70">
          {String(capabilities.length).padStart(2, '0')} modules
        </span>
      </div>
      <motion.ul
        {...(reduceMotion ? {} : { variants: gridVariants, initial: 'hidden', animate: 'show' })}
        className="grid grid-cols-2 gap-2 xl:grid-cols-4"
      >
        {capabilities.map(({ icon: Icon, label, detail }, i) => (
          <ModuleCard key={label} icon={Icon} label={label} detail={detail} index={i} />
        ))}
      </motion.ul>
    </section>
  )
}

function ModuleCard({
  icon: Icon,
  label,
  detail,
  index,
}: {
  icon: LucideIcon
  label: string
  detail: string
  index: number
}) {
  const reduceMotion = useReducedMotion()
  const mouseX = useMotionValue(-999)
  const mouseY = useMotionValue(-999)
  const spotlight = useMotionTemplate`radial-gradient(200px circle at ${mouseX}px ${mouseY}px, var(--highlight), transparent 72%)`

  return (
    <motion.li
      {...(reduceMotion ? {} : { variants: cardVariants, whileHover: { y: -3 } })}
      transition={{ type: 'spring', stiffness: 320, damping: 26 }}
      onMouseMove={(e) => {
        const rect = e.currentTarget.getBoundingClientRect()
        mouseX.set(e.clientX - rect.left)
        mouseY.set(e.clientY - rect.top)
      }}
      onMouseLeave={() => {
        mouseX.set(-999)
        mouseY.set(-999)
      }}
      className="group relative flex items-start gap-2.5 overflow-hidden rounded-lg border border-border/60 bg-surface/50 p-2.5 transition-colors duration-300 hover:border-primary/40 hover:bg-surface-raised/70"
    >
      {/* Cursor spotlight */}
      <motion.div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 opacity-0 transition-opacity duration-300 group-hover:opacity-100"
        style={{ background: spotlight }}
      />

      {/* Periodic shimmer sweep */}
      {reduceMotion ? null : (
        <motion.div
          aria-hidden="true"
          className="pointer-events-none absolute inset-y-0 -left-1/2 w-1/2 -skew-x-12 bg-gradient-to-r from-transparent via-primary/[0.08] to-transparent"
          initial={{ x: '-120%' }}
          animate={{ x: '360%' }}
          transition={{
            duration: 1.4,
            delay: 1.2 + index * 0.35,
            repeat: Infinity,
            repeatDelay: 4.8,
            ease: 'easeInOut',
          }}
        />
      )}

      {/* Sequential status pulse */}
      {reduceMotion ? null : (
        <motion.span
          aria-hidden="true"
          className="absolute right-2.5 top-2.5 size-1 rounded-full bg-primary"
          animate={{ opacity: [0.12, 0.55, 0.12] }}
          transition={{ duration: 2.6, delay: index * 0.32, repeat: Infinity, ease: 'easeInOut' }}
        />
      )}

      <span className="relative grid size-7 shrink-0 place-items-center rounded-md border border-border/70 bg-background/60 text-muted-foreground transition-all duration-300 group-hover:border-primary/40 group-hover:bg-primary/10 group-hover:text-primary">
        <Icon
          className="size-3.5 transition-transform duration-300 group-hover:scale-110"
          aria-hidden="true"
        />
      </span>
      <span className="relative min-w-0">
        <span className="block text-[12.5px] font-medium leading-tight text-foreground/90 transition-colors duration-300 group-hover:text-foreground">
          {label}
        </span>
        <span className="mt-0.5 block text-[11px] leading-snug text-muted-foreground transition-colors duration-300 group-hover:text-foreground/75">
          {detail}
        </span>
      </span>
    </motion.li>
  )
}
