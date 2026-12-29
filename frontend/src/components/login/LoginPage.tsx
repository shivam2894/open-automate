'use client'

import { motion, MotionConfig } from 'motion/react'
import { Moon, Sun } from 'lucide-react'
import { useTheme } from '../../context/ThemeContext'
import { CompactShowcase } from './CompactShowcase'
import { HeroSection } from './HeroSection'
import { LoginFooter } from './LoginFooter'
import { LoginForm, type LoginFormProps } from './LoginForm'
import { LoginShowcase } from './LoginShowcase'
import { OpenAutomateBrand } from './OpenAutomateBrand'

export type LoginPageProps = {
  /** Forwarded to the login form — wire your own auth handlers here. */
  formProps?: LoginFormProps
  termsHref?: string | undefined
  privacyHref?: string | undefined
}

export function LoginPage({ formProps, termsHref, privacyHref }: LoginPageProps) {
  const { resolvedTheme, toggleTheme } = useTheme()

  return (
    <MotionConfig reducedMotion="user">
      <div className="relative min-h-dvh overflow-x-hidden bg-background text-foreground lg:grid lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <LoginShowcase className="hidden lg:flex" />

        <main className="relative flex min-h-dvh flex-col border-border bg-surface/80 lg:sticky lg:top-0 lg:h-dvh lg:overflow-y-auto lg:border-l">
          <div className="absolute right-5 top-5 z-20 sm:right-8">
            <button
              type="button"
              onClick={toggleTheme}
              aria-label={resolvedTheme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
              title={resolvedTheme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
              className="inline-flex items-center gap-1.5 rounded-xl border border-border/80 bg-card/80 px-2.5 py-1.5 text-xs font-medium text-muted-foreground hover:text-foreground hover:bg-surface-raised shadow-sm backdrop-blur-md transition-[background-color,color,border-color,transform] duration-150 ease-[var(--ease-out)] active:scale-[0.97] cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/40"
            >
              {resolvedTheme === 'dark' ? (
                <>
                  <Sun className="h-3.5 w-3.5 text-amber-300" />
                  <span>Light</span>
                </>
              ) : (
                <>
                  <Moon className="h-3.5 w-3.5 text-slate-700" />
                  <span>Dark</span>
                </>
              )}
            </button>
          </div>
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-x-0 top-0 h-64 bg-[radial-gradient(ellipse_at_top,var(--glow-primary),transparent_70%)] lg:hidden"
          />

          <div className="relative flex flex-1 flex-col justify-center gap-10 px-5 py-8 sm:px-8 sm:py-12 lg:px-12 xl:px-16">
            <div className="mx-auto w-full max-w-[440px]">
              <div className="mb-10 flex flex-col gap-6 lg:hidden">
                <OpenAutomateBrand size="sm" />
                <HeroSection compact />
              </div>

              <motion.div
                initial={{ opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.6, delay: 0.15, ease: [0.22, 1, 0.36, 1] }}
                className="relative rounded-2xl border border-border/80 bg-card/85 p-6 shadow-[0_24px_60px_-30px_var(--shadow-ink),inset_0_1px_0_var(--inner-hi)] sm:p-8 lg:bg-card/80 lg:p-9 lg:backdrop-blur-md"
              >
                <div aria-hidden="true" className="pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/60 to-transparent" />
                <div className="mb-8">
                  <p className="mb-4 font-mono text-[10.5px] uppercase tracking-[0.18em] text-muted-foreground">
                    Workspace sign-in
                  </p>
                  <h2 className="text-2xl font-semibold tracking-tight text-foreground sm:text-[1.75rem]">
                    Welcome back
                  </h2>
                  <p className="mt-2 text-[15px] text-muted-foreground">
                    Sign in to continue to your automation workspace.
                  </p>
                </div>
                <LoginForm {...formProps} />
                <p className="mt-6 border-t border-border/60 pt-5 text-center text-[13px] text-muted-foreground">
                  Need access? Ask your workspace administrator for an invitation.
                </p>
              </motion.div>
            </div>

            <CompactShowcase className="mx-auto w-full max-w-2xl lg:hidden" />
          </div>

          <LoginFooter
            termsHref={termsHref}
            privacyHref={privacyHref}
            className="relative border-t border-border/70 px-5 py-5 sm:px-8 lg:px-12 xl:px-16"
          />
        </main>
      </div>
    </MotionConfig>
  )
}
