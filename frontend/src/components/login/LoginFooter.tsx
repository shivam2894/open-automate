import { cn } from '@/lib/utils'

type LoginFooterProps = {
  className?: string | undefined
  termsHref?: string | undefined
  privacyHref?: string | undefined
}

export function LoginFooter({ className, termsHref = '#', privacyHref = '#' }: LoginFooterProps) {
  const linkClass =
    'rounded-sm transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary'

  return (
    <footer
      className={cn(
        'flex flex-col items-center justify-between gap-3 text-xs text-muted-foreground sm:flex-row',
        className,
      )}
    >
      <p>OpenAutomate · Built for reliable test automation</p>
      <nav aria-label="Legal" className="flex items-center gap-4">
        <a href={termsHref} className={linkClass}>
          Terms
        </a>
        <a href={privacyHref} className={linkClass}>
          Privacy
        </a>
      </nav>
    </footer>
  )
}
