import { cn } from '@/lib/utils'
import { ElectricLogo, ShinyText } from '@/components/reactbits'
import logo from './assets/openautomate-logo.png'

type OpenAutomateBrandProps = {
  className?: string
  size?: 'sm' | 'md' | 'lg'
  showTagline?: boolean
}

export function OpenAutomateMark({ className }: { className?: string }) {
  return (
    <img
      aria-hidden="true"
      src={logo}
      alt="OpenAutomate"
      width={1276}
      height={1276}
      className={cn(
        'size-14 shrink-0 object-contain drop-shadow-[0_4px_20px_rgba(34,211,238,0.28)] transition-transform duration-300 hover:scale-105',
        className,
      )}
    />
  )
}

export function OpenAutomateBrand({ className, size = 'md', showTagline = true }: OpenAutomateBrandProps) {
  return (
    <div
      className={cn(
        'flex items-center',
        size === 'sm' && 'gap-3',
        size === 'md' && 'gap-4',
        size === 'lg' && 'gap-4 xl:gap-5',
        className,
      )}
    >
      <ElectricLogo
        intensity={size === 'lg' ? 'normal' : 'subtle'}
        rounded="rounded-2xl"
      >
        <OpenAutomateMark
          className={cn(
            size === 'sm' && 'size-10',
            size === 'md' && 'size-14',
            size === 'lg' && 'size-16 xl:size-[72px]',
          )}
        />
      </ElectricLogo>
      <div className="flex flex-col justify-center">
        <span
          className={cn(
            'font-black tracking-tight text-foreground leading-none',
            size === 'sm' && 'text-xl',
            size === 'md' && 'text-2xl xl:text-3xl',
            size === 'lg' && 'text-3xl xl:text-4xl',
          )}
        >
          OpenAutomate
        </span>
        {showTagline && (
          <ShinyText
            className={cn(
              'font-mono font-bold uppercase tracking-[0.22em] text-cyan-700 dark:text-cyan-400/95',
              size === 'sm' && 'mt-1 text-[9.5px]',
              size === 'md' && 'mt-1.5 text-[11px]',
              size === 'lg' && 'mt-2 text-xs xl:text-[13px]',
            )}
          >
            TEST AUTOMATION PLATFORM
          </ShinyText>
        )}
      </div>
    </div>
  )
}
