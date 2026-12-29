import React from 'react';

/**
 * OpenAutomate Unified Design System Tokens & Classes
 * Direct extension of the V0 Vercel AI design system extracted from the login showcase.
 */

export const ds = {
  // Chrome Surfaces (navigation bars, floating headers, sidebars — never inside opacity/blur transitions)
  chrome: {
    bar: 'border-b border-border/70 bg-[var(--surface-chrome)] backdrop-blur-md',
    sidebar: 'border-r border-border/70 bg-[var(--surface-chrome)] backdrop-blur-md',
  },

  // Surface & Card Styles (solid fills for crisp readability and zero animation freeze)
  card: {
    base: 'relative rounded-2xl border border-border/80 bg-[var(--surface-card)] shadow-[0_24px_60px_-30px_var(--shadow-ink)]',
    flat: 'rounded-xl border border-border/70 bg-[var(--surface-card-muted)] shadow-sm',
    elevated: 'relative rounded-2xl border border-border bg-card shadow-[0_32px_80px_-24px_var(--shadow-ink)]',
    interactive: 'relative rounded-xl border border-border/70 bg-[var(--surface-card-muted)] hover:bg-[var(--surface-card)] hover:border-input-strong transition-[background-color,border-color,box-shadow,transform] duration-150 ease-[var(--ease-out)] cursor-pointer shadow-sm hover:shadow-md',
    header: 'flex items-center justify-between border-b border-border/70 px-6 py-4 bg-surface/60',
    topHighlight: 'pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/60 to-transparent',
  },

  // Button Styles
  button: {
    primary:
      'inline-flex items-center justify-center gap-2 rounded-lg bg-primary-strong text-primary-foreground font-semibold px-4 py-2 text-xs md:text-sm shadow-[0_8px_24px_-10px_var(--glow-primary-strong),inset_0_1px_0_var(--inner-hi)] hover:bg-primary active:scale-[0.97] transition-[background-color,box-shadow,transform] duration-150 ease-[var(--ease-out)] cursor-pointer disabled:opacity-50 disabled:pointer-events-none',
    secondary:
      'inline-flex items-center justify-center gap-2 rounded-lg border border-border/80 bg-surface/80 text-foreground font-medium px-4 py-2 text-xs md:text-sm hover:bg-surface-raised hover:border-input-strong active:scale-[0.97] transition-[background-color,border-color,transform] duration-150 ease-[var(--ease-out)] cursor-pointer disabled:opacity-50 disabled:pointer-events-none',
    ghost:
      'inline-flex items-center justify-center gap-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface/60 px-3 py-1.5 text-xs active:scale-[0.97] transition-[background-color,color,transform] duration-150 ease-[var(--ease-out)] cursor-pointer disabled:opacity-50 disabled:pointer-events-none',
    outline:
      'inline-flex items-center justify-center gap-2 rounded-lg border border-border bg-transparent text-foreground hover:bg-surface/50 hover:border-input-strong px-3.5 py-1.5 text-xs font-medium active:scale-[0.97] transition-[background-color,border-color,transform] duration-150 ease-[var(--ease-out)] cursor-pointer',
    destructive:
      'inline-flex items-center justify-center gap-1.5 rounded-lg border border-destructive/40 bg-destructive/10 text-destructive font-medium px-3.5 py-2 text-xs hover:bg-destructive/20 active:scale-[0.97] transition-[background-color,border-color,transform] duration-150 ease-[var(--ease-out)] cursor-pointer disabled:opacity-50 disabled:pointer-events-none',
    icon:
      'p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 border border-transparent hover:border-border/60 active:scale-[0.96] transition-[background-color,border-color,color,transform] duration-150 ease-[var(--ease-out)] cursor-pointer disabled:opacity-50',
  },

  // Input & Form Styles
  input: {
    base:
      'h-10 w-full rounded-lg border border-border bg-background/70 px-3.5 text-[13.5px] text-foreground shadow-[inset_0_1px_0_var(--inner-hi)] placeholder:text-muted-foreground/60 hover:border-input-strong focus:outline-none focus:border-primary focus:ring-2 focus:ring-primary/20 transition-[border-color,box-shadow] duration-150 ease-[var(--ease-out)] disabled:opacity-50',
    search:
      'h-10 w-full rounded-lg border border-border bg-background/70 pl-9 pr-3.5 text-[13.5px] text-foreground shadow-[inset_0_1px_0_var(--inner-hi)] placeholder:text-muted-foreground/60 hover:border-input-strong focus:outline-none focus:border-primary focus:ring-2 focus:ring-primary/20 transition-[border-color,box-shadow] duration-150 ease-[var(--ease-out)]',
    select:
      'h-10 rounded-lg border border-border bg-background/80 px-3 text-[13.5px] text-foreground shadow-[inset_0_1px_0_var(--inner-hi)] hover:border-input-strong focus:outline-none focus:border-primary focus:ring-2 focus:ring-primary/20 transition-[border-color,box-shadow] duration-150 ease-[var(--ease-out)] cursor-pointer',
    textarea:
      'w-full rounded-lg border border-border bg-background/70 p-3 text-[13.5px] text-foreground shadow-[inset_0_1px_0_var(--inner-hi)] placeholder:text-muted-foreground/60 hover:border-input-strong focus:outline-none focus:border-primary focus:ring-2 focus:ring-primary/20 transition-[border-color,box-shadow] duration-150 ease-[var(--ease-out)]',
  },

  // Technical Badges & Status Pills
  badge: {
    tech: 'inline-flex items-center gap-1.5 rounded-full border border-border/80 bg-surface/75 px-3 py-1 font-mono text-xs text-muted-foreground shadow-sm',
    primary: 'inline-flex items-center gap-1.5 rounded-full border border-primary/30 bg-primary/10 px-3 py-0.5 font-mono text-xs text-primary font-medium',
    success: 'inline-flex items-center gap-1 rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 font-mono text-[11px] text-emerald-700 dark:text-emerald-300 font-medium',
    warning: 'inline-flex items-center gap-1 rounded-full border border-amber-500/30 bg-amber-500/10 px-2.5 py-0.5 font-mono text-[11px] text-amber-700 dark:text-amber-300 font-medium',
    error: 'inline-flex items-center gap-1 rounded-full border border-rose-500/30 bg-rose-500/10 px-2.5 py-0.5 font-mono text-[11px] text-rose-700 dark:text-rose-300 font-medium',
    cyan: 'inline-flex items-center gap-1 rounded-full border border-cyan/30 bg-cyan/10 px-2.5 py-0.5 font-mono text-[11px] text-cyan font-medium',
    purple: 'inline-flex items-center gap-1 rounded-full border border-purple-500/30 bg-purple-500/10 px-2.5 py-0.5 font-mono text-[11px] text-purple-700 dark:text-purple-300 font-medium',
  },

  // Typography Hierarchy
  typography: {
    categoryPreHeader: 'font-mono text-[10.5px] uppercase tracking-[0.18em] text-muted-foreground',
    h1: 'text-2xl md:text-3xl font-bold tracking-tight text-foreground',
    h2: 'text-xl md:text-2xl font-bold tracking-tight text-foreground',
    h3: 'text-base md:text-lg font-semibold tracking-tight text-foreground',
    bodyMuted: 'text-xs md:text-sm text-muted-foreground leading-relaxed',
    codeSnippet: 'font-mono text-xs bg-background/80 border border-border/60 rounded px-1.5 py-0.5 text-foreground',
  },

  // Data Table Styles
  table: {
    wrapper: 'overflow-hidden rounded-xl border border-border/80 bg-[var(--surface-card)] shadow-sm',
    header: 'border-b border-border/70 bg-surface/90 font-mono text-[11px] uppercase tracking-wider text-muted-foreground',
    th: 'px-4 py-3 text-left font-mono text-[11px] font-semibold uppercase tracking-wider text-muted-foreground select-none',
    row: 'border-b border-border/30 hover:bg-surface-raised/40 transition-colors',
    td: 'px-4 py-3 text-xs text-foreground/90 align-middle',
  },
};

/**
 * Ambient backdrop providing the subtle grid mesh and soft ambient radial glows
 * identical to the V0 Login Showcase experience.
 */
export const AmbientCanvasBackdrop: React.FC<{ className?: string }> = ({ className = '' }) => {
  return (
    <div aria-hidden="true" className={`pointer-events-none fixed inset-0 -z-10 overflow-hidden ${className}`}>
      {/* Precision Grid Pattern */}
      <div className="absolute inset-0 bg-[linear-gradient(to_right,var(--grid-line)_1px,transparent_1px),linear-gradient(to_bottom,var(--grid-line)_1px,transparent_1px)] bg-[size:56px_56px] [mask-image:radial-gradient(ellipse_75%_65%_at_50%_35%,black,transparent)]" />
      {/* Top Left Primary Mint Ambient Glow */}
      <div className="absolute -left-32 -top-24 size-[600px] rounded-full bg-primary/[0.06] blur-[150px]" />
      {/* Bottom Right Cyan Ambient Glow */}
      <div className="absolute -right-32 -bottom-24 size-[550px] rounded-full bg-cyan/[0.05] blur-[150px]" />
    </div>
  );
};

/**
 * Decorative Glowing Top Highlight Line for modals and elevated cards
 */
export const TopCardHighlight: React.FC<{ className?: string }> = ({ className = '' }) => {
  return (
    <div
      aria-hidden="true"
      className={`pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/60 to-transparent ${className}`}
    />
  );
};
