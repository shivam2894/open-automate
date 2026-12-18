import React, { useState } from 'react';
import { BookOpen, ChevronDown, ChevronRight, Code2, Compass, Layers, ShieldCheck, Wrench } from 'lucide-react';
import { GlossaryTerm } from './GlossaryTerm';
import { PrerequisitesPanel } from './OfficialDocsPrimitives';

export type GuideEvidenceStatus =
  | 'VERIFIED'
  | 'PARTIALLY VERIFIED'
  | 'INFERRED'
  | 'HISTORICAL';

export interface SectionPlainLanguageGuideData {
  sectionTabId: string;
  title: string;
  plainSummary: string;
  whyItExists: string;
  whenUsed: string;
  howItWorksSteps: readonly string[];
  implementationNotes: readonly string[];
  failureAndRecovery: string;
  howToModify: string;
  historicalContext?: string;
  migratedDocInsights: readonly {
    title: string;
    detail: string;
    evidenceStatus: GuideEvidenceStatus;
  }[];
  keyTermIds: readonly string[];
}

interface PlainLanguageExplainerProps {
  guide: SectionPlainLanguageGuideData;
  defaultExpanded?: boolean;
}

const EVIDENCE_BADGE_CLASS: Record<GuideEvidenceStatus, string> = {
  VERIFIED: 'border-emerald-500/40 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300',
  'PARTIALLY VERIFIED': 'border-amber-500/40 bg-amber-500/15 text-amber-800 dark:text-amber-200',
  INFERRED: 'border-sky-500/40 bg-sky-500/15 text-sky-800 dark:text-sky-200',
  HISTORICAL: 'border-slate-500/40 bg-slate-500/15 text-foreground/85',
};

/**
 * Progressive-disclosure learning header rendered at the top of each Architecture Guide section:
 * Level 1 (Understand) always visible; Level 2 & 3 (How it works, Implementation, Failure handling,
 * Modify guide, and Migrated Architecture Decisions) expandable on demand.
 */
export const PlainLanguageExplainer: React.FC<PlainLanguageExplainerProps> = ({
  guide,
  defaultExpanded = false,
}) => {
  const [deepDiveOpen, setDeepDiveOpen] = useState(defaultExpanded);

  return (
    <section
      aria-label={`Plain-language guide for ${guide.title}`}
      className="rounded-2xl border border-border/80 bg-[var(--surface-card-muted)] p-5 space-y-4"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1.5 max-w-4xl">
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-500/40 bg-emerald-500/10 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">
              <BookOpen className="h-3 w-3" aria-hidden="true" />
              Overview &amp; Core Concepts
            </span>
            <span className="inline-flex items-center gap-1 rounded-full border border-emerald-500/35 bg-emerald-500/10 px-2 py-0.5 text-[10px] font-semibold text-emerald-700 dark:text-emerald-300">
              <ShieldCheck className="h-3 w-3" aria-hidden="true" />
              VERIFIED AGAINST LIVE CODE
            </span>
          </div>
          <h2 className="text-base font-semibold text-foreground">{guide.title}</h2>
          <p className="text-sm leading-relaxed text-foreground/90">{guide.plainSummary}</p>
        </div>

        <button
          type="button"
          onClick={() => setDeepDiveOpen((prev) => !prev)}
          aria-expanded={deepDiveOpen}
          className="inline-flex items-center gap-1.5 rounded-xl border border-border bg-card px-3.5 py-2 text-xs font-medium text-foreground transition-colors hover:border-primary/50 hover:text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
        >
          {deepDiveOpen ? (
            <ChevronDown className="h-3.5 w-3.5" aria-hidden="true" />
          ) : (
            <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
          )}
          <span>{deepDiveOpen ? 'Hide Technical Deep Dive' : 'Show Technical Deep Dive'}</span>
        </button>
      </div>

      <PrerequisitesPanel sectionTabId={guide.sectionTabId} />

      <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
        <div className="rounded-xl border border-border/70 bg-card/70 p-3.5 space-y-1">
          <p className="font-semibold text-foreground">Why OpenAutomate needs this</p>
          <p className="leading-relaxed text-muted-foreground">{guide.whyItExists}</p>
        </div>
        <div className="rounded-xl border border-border/70 bg-card/70 p-3.5 space-y-1">
          <p className="font-semibold text-foreground">When it is used</p>
          <p className="leading-relaxed text-muted-foreground">{guide.whenUsed}</p>
        </div>
      </div>

      {guide.keyTermIds.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 pt-0.5">
          <span className="text-[11px] font-medium text-muted-foreground">
            Key terms (click or hover to explain):
          </span>
          {guide.keyTermIds.map((termId) => (
            <GlossaryTerm key={termId} termId={termId} />
          ))}
        </div>
      )}

      {deepDiveOpen && (
        <div className="space-y-4 border-t border-border/70 pt-4 text-xs">
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="rounded-xl border border-border/70 bg-card/60 p-4 space-y-2">
              <div className="flex items-center gap-1.5 font-semibold text-foreground">
                <Compass className="h-3.5 w-3.5 text-cyan-400" aria-hidden="true" />
                <span>Execution &amp; Data Flow</span>
              </div>
              <ol className="list-decimal pl-4 space-y-1.5 text-muted-foreground leading-relaxed">
                {guide.howItWorksSteps.map((step, index) => (
                  <li key={index}>{step}</li>
                ))}
              </ol>
            </div>

            <div className="rounded-xl border border-border/70 bg-card/60 p-4 space-y-2">
              <div className="flex items-center gap-1.5 font-semibold text-foreground">
                <Code2 className="h-3.5 w-3.5 text-emerald-400" aria-hidden="true" />
                <span>Codebase Implementation &amp; Files</span>
              </div>
              <ul className="list-disc pl-4 space-y-1.5 text-muted-foreground leading-relaxed">
                {guide.implementationNotes.map((note, index) => (
                  <li key={index}>{note}</li>
                ))}
              </ul>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="rounded-xl border border-amber-500/30 bg-amber-500/5 p-3.5 space-y-1">
              <p className="font-semibold text-amber-800 dark:text-amber-200">What happens when something goes wrong</p>
              <p className="leading-relaxed text-muted-foreground">{guide.failureAndRecovery}</p>
            </div>
            <div className="rounded-xl border border-cyan-500/30 bg-cyan-500/5 p-3.5 space-y-1">
              <div className="flex items-center gap-1.5 font-semibold text-cyan-800 dark:text-cyan-200">
                <Wrench className="h-3.5 w-3.5" aria-hidden="true" />
                <span>How a developer can modify it safely</span>
              </div>
              <p className="leading-relaxed text-muted-foreground">{guide.howToModify}</p>
            </div>
          </div>

          {guide.migratedDocInsights.length > 0 && (
            <div className="space-y-2">
              <div className="flex items-center gap-1.5 font-semibold text-foreground">
                <Layers className="h-3.5 w-3.5 text-primary" aria-hidden="true" />
                <span>Self-Contained Architecture Notes & Design Decisions</span>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {guide.migratedDocInsights.map((insight, index) => (
                  <div
                    key={index}
                    className="rounded-xl border border-border/70 bg-card/60 p-3.5 space-y-1.5"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-foreground">{insight.title}</span>
                      <span
                        className={`rounded-full border px-2 py-0.5 text-[10px] font-semibold ${EVIDENCE_BADGE_CLASS[insight.evidenceStatus]}`}
                      >
                        {insight.evidenceStatus}
                      </span>
                    </div>
                    <p className="leading-relaxed text-muted-foreground">{insight.detail}</p>
                  </div>
                ))}
              </div>
            </div>
          )}

          {guide.historicalContext && (
            <div className="rounded-xl border border-border/70 bg-muted/30 p-3.5 space-y-1">
              <div className="flex items-center gap-2">
                <span className="rounded-full border border-slate-500/40 bg-slate-500/15 px-2 py-0.5 text-[10px] font-semibold text-foreground/85">
                  HISTORICAL CONTEXT
                </span>
                <span className="font-semibold text-foreground">Evolution & prior behavior</span>
              </div>
              <p className="leading-relaxed text-muted-foreground">{guide.historicalContext}</p>
            </div>
          )}
        </div>
      )}
    </section>
  );
};
