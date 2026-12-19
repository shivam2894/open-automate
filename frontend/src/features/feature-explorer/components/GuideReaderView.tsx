import React, { useEffect, useRef } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  BookOpen,
  CheckCircle2,
  Clock,
  Lightbulb,
  ListChecks,
  RotateCcw,
} from 'lucide-react';
import { ds } from '../../../styles/design-system';
import { FEATURE_CATEGORIES } from '../catalog/categories';
import { FeatureGuide, GuideLearningMode } from '../types';
import { VisualPreviewStage } from '../visuals/VisualPreviewStage';

interface GuideReaderViewProps {
  guide: FeatureGuide;
  allGuides: FeatureGuide[];
  stepIndex: number;
  mode: GuideLearningMode;
  onBack: () => void;
  onStepChange: (index: number) => void;
  onModeChange: (mode: GuideLearningMode) => void;
  onOpenGuide: (guideId: string) => void;
}

export const GuideReaderView: React.FC<GuideReaderViewProps> = ({
  guide,
  allGuides,
  stepIndex,
  mode,
  onBack,
  onStepChange,
  onModeChange,
  onOpenGuide,
}) => {
  const stepHeadingRef = useRef<HTMLHeadingElement>(null);
  const safeIndex = Math.max(0, Math.min(stepIndex, guide.steps.length - 1));
  const currentStep = guide.steps[safeIndex];
  const isFirst = safeIndex === 0;
  const isLast = safeIndex === guide.steps.length - 1;
  const progressPct = Math.round(((safeIndex + 1) / guide.steps.length) * 100);
  const category = FEATURE_CATEGORIES.find((c) => c.id === guide.categoryId);
  const relatedGuides = guide.relatedGuideIds
    .map((id) => allGuides.find((g) => g.id === id))
    .filter((g): g is FeatureGuide => Boolean(g));

  useEffect(() => {
    if (mode === 'learn' && stepHeadingRef.current) {
      stepHeadingRef.current.focus({ preventScroll: true });
    }
  }, [safeIndex, guide.id, mode]);

  return (
    <div className="space-y-6 pb-12">
      {/* Top Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <button
          type="button"
          onClick={onBack}
          className={`${ds.button.secondary} min-h-[40px]`}
        >
          <ArrowLeft className="w-4 h-4" />
          <span>Back to Feature Explorer</span>
        </button>

        {/* Mode Switcher */}
        <div
          role="group"
          aria-label="Learning mode"
          className="inline-flex rounded-xl border border-border bg-surface/80 p-1"
        >
          <button
            type="button"
            aria-pressed={mode === 'learn'}
            onClick={() => onModeChange('learn')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
              mode === 'learn'
                ? 'bg-primary text-primary-foreground shadow-sm'
                : 'text-muted-foreground hover:text-foreground'
            }`}
          >
            <BookOpen className="w-3.5 h-3.5" />
            <span>Learn Mode</span>
          </button>
          <button
            type="button"
            aria-pressed={mode === 'quick'}
            onClick={() => onModeChange('quick')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
              mode === 'quick'
                ? 'bg-primary text-primary-foreground shadow-sm'
                : 'text-muted-foreground hover:text-foreground'
            }`}
          >
            <ListChecks className="w-3.5 h-3.5" />
            <span>Quick Reference</span>
          </button>
        </div>
      </div>

      {/* Guide Header */}
      <section className={`${ds.card.base} p-5 sm:p-6 space-y-4`}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              {category && (
                <span className={`px-2.5 py-0.5 rounded-full border text-[11px] font-medium ${category.accentClass}`}>
                  {category.name}
                </span>
              )}
              <span className="inline-flex items-center gap-1 text-xs font-mono text-muted-foreground">
                <Clock className="w-3.5 h-3.5" />
                {guide.estimatedMinutes} min
              </span>
            </div>
            <h1 className="text-xl sm:text-2xl font-bold text-foreground">{guide.title}</h1>
            <p className="text-sm text-muted-foreground max-w-2xl leading-relaxed">
              {guide.plainSummary}
            </p>
          </div>

          <button
            type="button"
            onClick={() => onStepChange(0)}
            className={ds.button.ghost}
            title="Start again from Step 1"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Start again</span>
          </button>
        </div>

        {/* Progress Bar */}
        <div className="space-y-1.5">
          <div className="flex items-center justify-between text-xs">
            <span className="font-medium text-foreground" aria-live="polite">
              Step {safeIndex + 1} of {guide.steps.length}
            </span>
            <span className="font-mono text-muted-foreground">{progressPct}%</span>
          </div>
          <div
            role="progressbar"
            aria-valuenow={progressPct}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-label="Guide progress"
            className="h-2 w-full rounded-full bg-muted dark:bg-slate-800 overflow-hidden"
          >
            <div
              className="h-full bg-primary transition-[width] duration-300 ease-out rounded-full"
              style={{ width: `${progressPct}%` }}
            />
          </div>
        </div>
      </section>

      {mode === 'quick' ? (
        /* Quick Reference Mode */
        <section aria-label="Quick Reference Steps" className={`${ds.card.base} p-5 sm:p-6 space-y-4`}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-bold text-foreground">Quick Reference Checklist</h2>
              <p className="text-xs text-muted-foreground">
                A fast summary of every step—click any row to jump back into Learn Mode at that step.
              </p>
            </div>
          </div>

          <ol className="space-y-3">
            {guide.steps.map((s, idx) => (
              <li
                key={s.id}
                className={`p-3.5 rounded-xl border transition-colors ${
                  idx === safeIndex
                    ? 'border-primary/60 bg-primary/5'
                    : 'border-border/70 bg-[var(--surface-card-muted)]'
                }`}
              >
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                  <div className="space-y-1">
                    <div className="flex items-center gap-2">
                      <span className="w-5 h-5 rounded-full bg-primary/20 text-primary text-[11px] font-bold flex items-center justify-center shrink-0">
                        {s.stepNumber}
                      </span>
                      <span className="text-sm font-semibold text-foreground">{s.title}</span>
                    </div>
                    <p className="text-xs text-muted-foreground pl-7">{s.whatToDo}</p>
                    <p className="text-[11px] text-emerald-700 dark:text-emerald-300/90 pl-7">Result: {s.whatHappensNext}</p>
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      onStepChange(idx);
                      onModeChange('learn');
                    }}
                    className={`${ds.button.outline} shrink-0 self-start sm:self-center`}
                  >
                    Show visual
                  </button>
                </div>
              </li>
            ))}
          </ol>
        </section>
      ) : (
        /* Learn Mode */
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          {/* Step Navigator (Left rail on desktop, horizontal pills on mobile) */}
          <nav
            aria-label="Guide steps"
            className="lg:col-span-3 space-y-2 rounded-2xl border border-border/80 bg-[var(--surface-card)] p-3.5"
          >
            <div className={ds.typography.categoryPreHeader}>Steps in this guide</div>
            <ol className="space-y-1.5 pt-1">
              {guide.steps.map((s, idx) => {
                const isCurrent = idx === safeIndex;
                const isDone = idx < safeIndex;
                return (
                  <li key={s.id}>
                    <button
                      type="button"
                      aria-current={isCurrent ? 'step' : undefined}
                      onClick={() => onStepChange(idx)}
                      className={`w-full text-left flex items-center gap-2.5 px-3 py-2.5 min-h-[44px] rounded-xl text-xs transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                        isCurrent
                          ? 'bg-primary/15 text-emerald-800 dark:text-emerald-200 border border-primary/40 font-semibold'
                          : isDone
                          ? 'bg-surface/60 text-foreground border border-transparent hover:border-border/70'
                          : 'text-muted-foreground hover:text-foreground hover:bg-surface/50 border border-transparent'
                      }`}
                    >
                      <span
                        className={`w-6 h-6 rounded-full text-[11px] font-bold flex items-center justify-center shrink-0 ${
                          isCurrent
                            ? 'bg-primary text-primary-foreground'
                            : isDone
                            ? 'bg-emerald-500/20 text-emerald-700 dark:text-emerald-300'
                            : 'bg-muted text-muted-foreground dark:bg-slate-800 dark:text-slate-400'
                        }`}
                      >
                        {isDone ? '✓' : s.stepNumber}
                      </span>
                      <span className="leading-snug">{s.title}</span>
                    </button>
                  </li>
                );
              })}
            </ol>
          </nav>

          {/* Active Step Content + Visual Preview */}
          <div className="lg:col-span-9 space-y-5">
            <article className={`${ds.card.base} p-5 sm:p-6 space-y-5`}>
              <div className="space-y-2">
                <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-500/30 bg-emerald-500/15 px-3 py-0.5 font-mono text-xs text-emerald-800 dark:text-emerald-200 font-medium">
                  Step {currentStep.stepNumber}
                </span>
                <h2
                  ref={stepHeadingRef}
                  tabIndex={-1}
                  className="text-lg sm:text-xl font-bold text-foreground focus:outline-none"
                >
                  {currentStep.title}
                </h2>
                <p className="text-sm text-muted-foreground leading-relaxed">
                  {currentStep.instruction}
                </p>
              </div>

              {/* Isolated Visual Preview with Highlight & Callout */}
              <VisualPreviewStage
                previewId={currentStep.previewId}
                highlightTargetId={currentStep.highlightTargetId}
                callouts={currentStep.callouts}
                altText={currentStep.previewAltText}
              />

              {/* Action & Result Boxes */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/35 border border-emerald-500/30 space-y-1">
                  <div className="text-xs font-bold text-emerald-800 dark:text-emerald-200">What to do</div>
                  <p className="text-xs text-foreground leading-relaxed">{currentStep.whatToDo}</p>
                </div>
                <div className="p-3.5 rounded-xl bg-cyan-50 dark:bg-cyan-950/35 border border-cyan-500/30 space-y-1">
                  <div className="text-xs font-bold text-cyan-800 dark:text-cyan-200">What happens next</div>
                  <p className="text-xs text-foreground leading-relaxed">{currentStep.whatHappensNext}</p>
                </div>
              </div>

              {currentStep.tip && (
                <div className="flex items-start gap-2.5 p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/30 border border-emerald-300 dark:border-emerald-700/40 text-xs text-emerald-900 dark:text-emerald-200">
                  <Lightbulb className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
                  <div>
                    <span className="font-semibold text-emerald-800 dark:text-emerald-300">Helpful tip: </span>
                    {currentStep.tip}
                  </div>
                </div>
              )}

              {currentStep.warning && (
                <div className="flex items-start gap-2.5 p-3.5 rounded-xl bg-amber-50 dark:bg-amber-950/30 border border-amber-300 dark:border-amber-700/40 text-xs text-amber-900 dark:text-amber-200">
                  <AlertTriangle className="w-4 h-4 text-amber-600 dark:text-amber-400 shrink-0 mt-0.5" />
                  <div>
                    <span className="font-semibold text-amber-800 dark:text-amber-300">Watch out: </span>
                    {currentStep.warning}
                  </div>
                </div>
              )}

              {/* Step Controls */}
              <div className="pt-3 border-t border-border/70 flex items-center justify-between gap-3">
                <button
                  type="button"
                  disabled={isFirst}
                  onClick={() => onStepChange(safeIndex - 1)}
                  className={`${ds.button.secondary} min-h-[44px]`}
                >
                  <ArrowLeft className="w-4 h-4" />
                  <span>Previous</span>
                </button>

                {!isLast ? (
                  <button
                    type="button"
                    onClick={() => onStepChange(safeIndex + 1)}
                    className={`${ds.button.primary} min-h-[44px]`}
                  >
                    <span>Next Step</span>
                    <ArrowRight className="w-4 h-4" />
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={onBack}
                    className={`${ds.button.primary} min-h-[44px]`}
                  >
                    <CheckCircle2 className="w-4 h-4" />
                    <span>Finish Guide</span>
                  </button>
                )}
              </div>
            </article>

            {/* Completion Card on Last Step */}
            {isLast && (
              <div className="p-5 rounded-2xl border border-emerald-500/40 bg-emerald-50/70 dark:bg-emerald-950/20 flex flex-wrap items-center justify-between gap-4">
                <div className="flex items-start gap-3">
                  <CheckCircle2 className="w-6 h-6 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
                  <div className="space-y-1">
                    <h3 className="text-sm font-bold text-foreground">
                      You finished &ldquo;{guide.title}&rdquo;!
                    </h3>
                    <p className="text-xs text-muted-foreground">
                      You can revisit any step anytime, switch to Quick Reference, or continue to a related guide below.
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => onStepChange(0)}
                  className={ds.button.secondary}
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Start again</span>
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Related Guides */}
      {relatedGuides.length > 0 && (
        <section aria-labelledby="related-guides-heading" className="space-y-3 pt-2">
          <h2 id="related-guides-heading" className={ds.typography.h3}>
            Related Guides
          </h2>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {relatedGuides.map((rel) => (
              <button
                key={rel.id}
                type="button"
                onClick={() => onOpenGuide(rel.id)}
                className="text-left p-4 rounded-xl border border-border/70 bg-[var(--surface-card-muted)] hover:bg-[var(--surface-card)] hover:border-primary/50 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
              >
                <div className="text-sm font-semibold text-foreground">{rel.title}</div>
                <p className="text-xs text-muted-foreground mt-1 line-clamp-2">{rel.plainSummary}</p>
              </button>
            ))}
          </div>
        </section>
      )}
    </div>
  );
};
