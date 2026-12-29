import React from 'react';
import {
  FRONTEND_DESIGN_SYSTEM,
  FRONTEND_FORM_PATTERNS,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';
import { EvidenceBadge, FindingsCalloutList } from './FrontendSharedPrimitives';

const COMPONENT_EXTENSION_WORKFLOW = [
  '1. Locate an existing similar component in src/components/common/ or src/components/<domain>/.',
  '2. Inspect its props, loading/empty/error states, and modal/dialog Escape behavior.',
  '3. Decide placement: cross-feature primitives belong in common/, domain UIs in <domain>/.',
  '4. Reuse ds.* classes (src/styles/design-system.tsx), OKLCH Tailwind tokens, and cn().',
  '5. Add Vitest + Testing Library coverage in frontend/src/test/.',
  '6. Verify keyboard navigation, focus-visible rings, reduced-motion, and narrow viewports.',
] as const;

export const FrontendComponentsDesignView: React.FC = () => {
  return (
    <div className="space-y-6" data-testid="frontend-components-design-view">
      {/* Design System Layers */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Design System &amp; Styling Architecture ({FRONTEND_DESIGN_SYSTEM.length})
        </h3>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {FRONTEND_DESIGN_SYSTEM.map((item) => (
            <div key={item.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h4 className="text-xs font-semibold text-foreground">{item.title}</h4>
                <EvidenceBadge status={item.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                {item.plainLanguageExplanation}
              </p>
              <div className="flex flex-wrap gap-1.5">
                {item.keySymbols.map((sym) => (
                  <span
                    key={sym}
                    className="rounded-md border border-border/70 bg-[var(--surface-card-muted)] px-2 py-0.5 font-mono text-[10px] text-cyan-800 dark:text-cyan-200"
                  >
                    {sym}
                  </span>
                ))}
              </div>
              <SourceRefList refs={item.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Form Validation Patterns */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Form &amp; Validation Patterns ({FRONTEND_FORM_PATTERNS.length} — Controlled State, No RHF/Zod)
        </h3>
        <div className="space-y-2.5">
          {FRONTEND_FORM_PATTERNS.map((fp) => (
            <div key={fp.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h4 className="text-xs font-semibold text-foreground">{fp.patternName}</h4>
                  <p className="font-mono text-[11px] text-cyan-700 dark:text-cyan-300">{fp.representativeComponent}</p>
                </div>
                <EvidenceBadge status={fp.evidenceStatus} />
              </div>
              <div className="grid grid-cols-1 md:grid-cols-3 gap-2 text-[11px] rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
                <div>
                  <strong className="text-foreground">State:</strong>{' '}
                  <span className="text-muted-foreground">{fp.stateApproach}</span>
                </div>
                <div>
                  <strong className="text-foreground">Validation:</strong>{' '}
                  <span className="text-muted-foreground">{fp.validationMechanism}</span>
                </div>
                <div>
                  <strong className="text-foreground">Errors &amp; A11y:</strong>{' '}
                  <span className="text-muted-foreground">{fp.errorAndA11yHandling}</span>
                </div>
              </div>
              <SourceRefList refs={fp.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Practical Component Extension Checklist */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-2.5">
        <h3 className="text-sm font-semibold text-foreground">
          Practical Component-Extension Workflow
        </h3>
        <ol className="space-y-1.5 text-xs text-muted-foreground">
          {COMPONENT_EXTENSION_WORKFLOW.map((step) => (
            <li key={step} className="leading-relaxed">
              {step}
            </li>
          ))}
        </ol>
      </div>

      <FindingsCalloutList findingIds={['F16A-11', 'F16A-12']} />
    </div>
  );
};
