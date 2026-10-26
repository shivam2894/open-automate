'use client'

import { useId, useState, type FormEvent } from 'react'
import { ArrowRight, CircleAlert, KeySquare, LoaderCircle, Mail, TriangleAlert } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { Button } from '@/components/login/primitives/button'
import { Input } from '@/components/login/primitives/input'
import { cn } from '@/lib/utils'
import { fieldIconClass, fieldInputClass } from './field-styles'
import { PasswordInput } from './PasswordInput'

export type LoginFormValues = {
  email: string
  password: string
  remember?: boolean
}

export type LoginFormProps = {
  /**
   * Called with the form values after local required-field checks pass.
   * When omitted, the form runs in demo mode and only showcases loading and error states.
   */
  onSubmit?: (values: LoginFormValues) => void | Promise<void>
  /** Controlled loading state. Overrides the internal state when provided. */
  isLoading?: boolean
  /** Controlled form-level error. Pass `null` to clear. Overrides the internal demo error when provided. */
  error?: string | undefined | null
  /** Optional provider-agnostic alternative sign-in action (e.g. your SSO flow). */
  onAlternativeSignIn?: () => void
  alternativeSignInLabel?: string | undefined
  showAlternativeSignIn?: boolean
  defaultValues?: Partial<LoginFormValues>
  className?: string | undefined
}

type FieldErrors = Partial<Record<'email' | 'password', string>>

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const DEMO_ERROR =
  'This is a sample error state. The form is a design preview and is not connected to an authentication service.'

function validate({ email, password }: LoginFormValues): FieldErrors {
  const errors: FieldErrors = {}
  if (!email.trim()) errors.email = 'Email address is required.'
  else if (!EMAIL_PATTERN.test(email.trim())) errors.email = 'Enter a valid email address.'
  if (!password) errors.password = 'Password is required.'
  return errors
}

export function LoginForm({
  onSubmit,
  isLoading,
  error,
  onAlternativeSignIn,
  alternativeSignInLabel = 'Continue with single sign-on',
  showAlternativeSignIn = false,
  defaultValues,
  className,
}: LoginFormProps) {
  const id = useId()
  const emailId = `${id}-email`
  const passwordId = `${id}-password`

  const [values, setValues] = useState<LoginFormValues>({
    email: '',
    password: '',
    ...defaultValues,
  })
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [internalLoading, setInternalLoading] = useState(false)
  const [demoError, setDemoError] = useState<string | null>(null)

  const loading = isLoading ?? internalLoading
  const formError = error !== undefined ? error : demoError
  const isDemo = !onSubmit

  function updateField<K extends keyof LoginFormValues>(key: K, value: LoginFormValues[K]) {
    setValues((prev) => ({ ...prev, [key]: value }))
    if (key in fieldErrors) setFieldErrors((prev) => ({ ...prev, [key]: undefined }))
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (loading) return

    const errors = validate(values)
    setFieldErrors(errors)
    setDemoError(null)

    if (errors.email || errors.password) {
      document.getElementById(errors.email ? emailId : passwordId)?.focus()
      return
    }

    setInternalLoading(true)
    try {
      if (onSubmit) {
        await onSubmit(values)
      } else {
        await new Promise((resolve) => setTimeout(resolve, 1400))
        setDemoError(DEMO_ERROR)
      }
    } finally {
      setInternalLoading(false)
    }
  }

  return (
    <form noValidate onSubmit={handleSubmit} aria-busy={loading} className={cn('flex flex-col gap-5', className)}>
      <AnimatePresence initial={false}>
        {formError && (
          <motion.div
            key="form-error"
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            transition={{ duration: 0.25, ease: 'easeOut' }}
            className="overflow-hidden"
          >
            <div
              role="alert"
              className="flex gap-3 rounded-lg border border-destructive/30 bg-destructive/[0.07] p-3.5 text-sm"
            >
              <TriangleAlert className="mt-0.5 size-4 shrink-0 text-destructive" aria-hidden="true" />
              <div>
                <p className="font-medium text-foreground">Unable to sign in</p>
                <p className="mt-0.5 leading-relaxed text-muted-foreground">{formError}</p>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      <div className="flex flex-col gap-2">
        <label htmlFor={emailId} className="text-sm font-medium text-foreground">
          Email address
        </label>
        <div className="group/field relative">
          <Mail className={fieldIconClass} aria-hidden="true" />
          <Input
            id={emailId}
            name="email"
            type="email"
            inputMode="email"
            autoComplete="email"
            placeholder="you@company.com"
            value={values.email}
            onChange={(e) => updateField('email', e.target.value)}
            aria-invalid={Boolean(fieldErrors.email)}
            aria-describedby={fieldErrors.email ? `${emailId}-error` : undefined}
            className={fieldInputClass}
          />
        </div>
        <FieldError id={`${emailId}-error`} message={fieldErrors.email} />
      </div>

      <div className="flex flex-col gap-2">
        <label htmlFor={passwordId} className="text-sm font-medium text-foreground">
          Password
        </label>
        <PasswordInput
          id={passwordId}
          name="password"
          autoComplete="current-password"
          placeholder="Enter your password"
          value={values.password}
          onChange={(e) => updateField('password', e.target.value)}
          aria-invalid={Boolean(fieldErrors.password)}
          aria-describedby={fieldErrors.password ? `${passwordId}-error` : undefined}
        />
        <FieldError id={`${passwordId}-error`} message={fieldErrors.password} />
      </div>


      <Button
        type="submit"
        aria-disabled={loading}
        className="group/submit relative h-11 w-full overflow-hidden rounded-lg bg-primary-strong text-[15px] font-semibold text-primary-foreground shadow-[0_8px_24px_-10px_var(--glow-primary-strong),inset_0_1px_0_var(--inner-hi)] transition-[background-color,box-shadow,transform] hover:bg-primary hover:shadow-[0_10px_30px_-10px_var(--glow-primary-strong),inset_0_1px_0_var(--inner-hi)] focus-visible:ring-4 focus-visible:ring-primary/35 active:scale-[0.99] aria-disabled:cursor-progress"
      >
        <AnimatePresence mode="wait" initial={false}>
          {loading ? (
            <motion.span
              key="loading"
              initial={{ opacity: 0, y: 6 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -6 }}
              transition={{ duration: 0.15 }}
              className="flex items-center gap-2"
            >
              <LoaderCircle className="size-4 animate-spin" aria-hidden="true" />
              Signing in…
            </motion.span>
          ) : (
            <motion.span
              key="idle"
              initial={{ opacity: 0, y: 6 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -6 }}
              transition={{ duration: 0.15 }}
              className="flex items-center gap-2"
            >
              Sign in
              <ArrowRight
                className="size-4 transition-transform duration-200 group-hover/submit:translate-x-0.5"
                aria-hidden="true"
              />
            </motion.span>
          )}
        </AnimatePresence>
      </Button>

      {showAlternativeSignIn && (
        <>
          <div className="flex items-center gap-3" role="separator" aria-label="or">
            <span className="h-px flex-1 bg-border" />
            <span className="font-mono text-[11px] tracking-[0.14em] text-muted-foreground">OR</span>
            <span className="h-px flex-1 bg-border" />
          </div>
          <Button
            type="button"
            variant="outline"
            onClick={onAlternativeSignIn}
            className="h-11 w-full rounded-lg border-border bg-background/40 text-sm font-medium text-foreground hover:border-input-strong hover:bg-accent dark:bg-background/40"
          >
            <KeySquare className="size-4 text-muted-foreground" aria-hidden="true" />
            {alternativeSignInLabel}
          </Button>
        </>
      )}

      {isDemo && (
        <p className="text-center font-mono text-[11px] text-muted-foreground/80">
          Design preview · no credentials are sent
        </p>
      )}
    </form>
  )
}

function FieldError({ id, message }: { id: string; message?: string | undefined }) {
  return (
    <AnimatePresence initial={false}>
      {message && (
        <motion.p
          id={id}
          initial={{ opacity: 0, y: -4 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, y: -4 }}
          transition={{ duration: 0.18 }}
          className="flex items-center gap-1.5 text-[13px] text-destructive"
        >
          <CircleAlert className="size-3.5 shrink-0" aria-hidden="true" />
          {message}
        </motion.p>
      )}
    </AnimatePresence>
  )
}
