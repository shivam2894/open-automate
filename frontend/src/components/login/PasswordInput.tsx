'use client'

import { useState, type ComponentProps } from 'react'
import { Eye, EyeOff, KeyRound } from 'lucide-react'
import { Input } from '@/components/login/primitives/input'
import { cn } from '@/lib/utils'
import { fieldIconClass, fieldInputClass } from './field-styles'

type PasswordInputProps = Omit<ComponentProps<typeof Input>, 'type'>

export function PasswordInput({ className, ...props }: PasswordInputProps) {
  const [visible, setVisible] = useState(false)

  return (
    <div className="group/field relative">
      <KeyRound className={fieldIconClass} aria-hidden="true" />
      <Input type={visible ? 'text' : 'password'} className={cn(fieldInputClass, 'pr-12', className)} {...props} />
      <button
        type="button"
        onClick={() => setVisible((v) => !v)}
        aria-label={visible ? 'Hide entered text' : 'Show entered text'}
        title={visible ? 'Hide password' : 'Show password'}
        aria-pressed={visible}
        aria-controls={props.id}
        className="absolute right-1.5 top-1/2 grid size-9 -translate-y-1/2 place-items-center rounded-md text-muted-foreground transition-colors hover:bg-accent hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
      >
        {visible ? <EyeOff className="size-4" aria-hidden="true" /> : <Eye className="size-4" aria-hidden="true" />}
      </button>
    </div>
  )
}
