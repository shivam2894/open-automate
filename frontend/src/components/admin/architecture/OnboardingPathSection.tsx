import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRight,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Circle,
  Clock,
  Network,
  RotateCcw,
} from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import { useAuth } from '../../../context/AuthContext';
import {
  ONBOARDING_STEPS,
  type DiagramViewId,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

const STORAGE_KEY_PREFIX = 'openautomate_arch_onboarding_completed';
const VALID_STEP_IDS = new Set(ONBOARDING_STEPS.map((s) => s.id));

export function getOnboardingStorageKey(userId?: string | null): string {
  const safeId = userId && userId.trim().length > 0 ? userId.trim() : 'anonymous';
  return `${STORAGE_KEY_PREFIX}:${safeId}`;
}

export function loadCompletedStepIds(storageKey: string): string[] {
  try {
    const raw = localStorage.getItem(storageKey);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    const seen = new Set<string>();
    const result: string[] = [];
    for (const item of parsed) {
      if (typeof item === 'string' && VALID_STEP_IDS.has(item) && !seen.has(item)) {
        seen.add(item);
        result.push(item);
      }
    }
    return result;
  } catch {
    return [];
  }
}

export function saveCompletedStepIds(storageKey: string, ids: readonly string[]): void {
  try {
    localStorage.setItem(storageKey, JSON.stringify(ids));
  } catch {
    // Ignore storage quota / disabled storage errors
  }
}

interface OnboardingPathSectionProps {
  onOpenExplorer: (viewId?: DiagramViewId) => void;
}

export const OnboardingPathSection: React.FC<OnboardingPathSectionProps> = ({
  onOpenExplorer,
}) => {
  const { user } = useAuth();
  const storageKey = useMemo(() => getOnboardingStorageKey(user?.id), [user?.id]);

  const [progressState, setProgressState] = useState<{
    ownerKey: string;
    ids: string[];
  }>(() => ({
    ownerKey: storageKey,
    ids: loadCompletedStepIds(storageKey),
  }));

  const [expandedStepId, setExpandedStepId] = useState<string>(
    ONBOARDING_STEPS[0]?.id ?? ''
  );

  // Sync React state to the active identity's stored progress without writing cross-identity state.
  useEffect(() => {
    if (progressState.ownerKey !== storageKey) {
      setProgressState({
        ownerKey: storageKey,
        ids: loadCompletedStepIds(storageKey),
      });
    }
  }, [storageKey, progressState.ownerKey]);

  const completedIds = useMemo(
    () =>
      progressState.ownerKey === storageKey
        ? progressState.ids
        : loadCompletedStepIds(storageKey),
    [progressState, storageKey]
  );

  const toggleCompleted = (stepId: string) => {
    if (!VALID_STEP_IDS.has(stepId)) return;
    const nextIds = completedIds.includes(stepId)
      ? completedIds.filter((id) => id !== stepId)
      : [...completedIds, stepId];
    setProgressState({ ownerKey: storageKey, ids: nextIds });
    saveCompletedStepIds(storageKey, nextIds);
  };

  const handleResetProgress = () => {
    setProgressState({ ownerKey: storageKey, ids: [] });
    try {
      localStorage.removeItem(storageKey);
    } catch {
      // Ignore storage errors
    }
  };

  const completedCount = completedIds.length;
  const totalCount = ONBOARDING_STEPS.length;
  const progressPercent = Math.round((completedCount / totalCount) * 100);

  return (
    <section aria-labelledby="onboarding-heading" className="space-y-5">
      {/* Progress Summary Header */}
      <div className={`${ds.card.base} p-6 space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1.5 max-w-2xl">
            <p className={ds.typography.categoryPreHeader}>Developer Onboarding Path</p>
            <h2 id="onboarding-heading" className={ds.typography.h2}>
              10-Step Guided Repository Walkthrough
            </h2>
            <p className={ds.typography.bodyMuted}>
              Follow this verified sequence to understand OpenAutomate from the 5-area layout down to
              Local vs. Grid execution, Flyway persistence, 19-container deployment, and observability.
              Progress is saved locally in your browser.
            </p>
          </div>

          <div className={`${ds.card.flat} px-4 py-3 min-w-[210px] space-y-2`}>
            <div className="flex items-center justify-between gap-2 text-xs font-mono">
              <span className="text-muted-foreground">Progress</span>
              <div className="flex items-center gap-2">
                <span className="text-primary font-semibold">
                  {completedCount} / {totalCount} ({progressPercent}%)
                </span>
                {completedCount > 0 && (
                  <button
                    type="button"
                    onClick={handleResetProgress}
                    aria-label="Reset onboarding progress"
                    className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[10px] text-muted-foreground hover:text-foreground border border-border/60 hover:bg-surface-raised cursor-pointer"
                  >
                    <RotateCcw className="w-2.5 h-2.5" aria-hidden="true" />
                    <span>Reset</span>
                  </button>
                )}
              </div>
            </div>
            <div
              role="progressbar"
              aria-valuenow={progressPercent}
              aria-valuemin={0}
              aria-valuemax={100}
              aria-label="Onboarding completion progress"
              className="w-full h-2 rounded-full bg-surface-raised overflow-hidden"
            >
              <div
                className="h-full bg-primary transition-all duration-300"
                style={{ width: `${progressPercent}%` }}
              />
            </div>
          </div>
        </div>
      </div>

      {/* Steps Accordion */}
      <ol className="space-y-3">
        {ONBOARDING_STEPS.map((step) => {
          const isCompleted = completedIds.includes(step.id);
          const isExpanded = expandedStepId === step.id;
          const nextStep = step.nextStepId
            ? ONBOARDING_STEPS.find((s) => s.id === step.nextStepId)
            : undefined;

          return (
            <li
              key={step.id}
              className={`${ds.card.flat} overflow-hidden ${
                isExpanded ? 'border-primary/50' : ''
              }`}
            >
              <div className="flex items-center justify-between gap-3 p-4">
                <button
                  type="button"
                  onClick={() =>
                    setExpandedStepId(isExpanded ? '' : step.id)
                  }
                  aria-expanded={isExpanded}
                  className="flex items-center gap-3 min-w-0 flex-1 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary rounded cursor-pointer"
                >
                  <span className="font-mono text-xs font-bold px-2 py-1 rounded-md bg-surface-raised border border-border/80 text-cyan shrink-0">
                    {String(step.stepNumber).padStart(2, '0')}
                  </span>
                  <div className="min-w-0">
                    <h3 className="text-sm font-semibold text-foreground truncate">
                      {step.title}
                    </h3>
                    <p className="text-xs text-muted-foreground truncate">
                      {step.learningObjective}
                    </p>
                  </div>
                  {isExpanded ? (
                    <ChevronDown className="w-4 h-4 text-muted-foreground shrink-0 ml-auto" aria-hidden="true" />
                  ) : (
                    <ChevronRight className="w-4 h-4 text-muted-foreground shrink-0 ml-auto" aria-hidden="true" />
                  )}
                </button>

                <div className="flex items-center gap-2 shrink-0">
                  <span className="hidden sm:inline-flex items-center gap-1 font-mono text-[11px] text-muted-foreground">
                    <Clock className="w-3 h-3" aria-hidden="true" />
                    <span>~{step.estimatedMinutes}m</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => toggleCompleted(step.id)}
                    aria-pressed={isCompleted}
                    aria-label={
                      isCompleted
                        ? `Mark step ${step.stepNumber} incomplete`
                        : `Mark step ${step.stepNumber} complete`
                    }
                    className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                      isCompleted
                        ? 'border-emerald-500/40 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                        : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    {isCompleted ? (
                      <>
                        <CheckCircle2 className="w-3.5 h-3.5" aria-hidden="true" />
                        <span>Completed</span>
                      </>
                    ) : (
                      <>
                        <Circle className="w-3.5 h-3.5" aria-hidden="true" />
                        <span>Mark Done</span>
                      </>
                    )}
                  </button>
                </div>
              </div>

              {isExpanded && (
                <div className="px-4 pb-4 pt-2 border-t border-border/60 space-y-4">
                  <p className="text-xs text-foreground/90 leading-relaxed">
                    {step.explanation}
                  </p>

                  <div className="space-y-1.5">
                    <p className={ds.typography.categoryPreHeader}>Key Repository Paths</p>
                    <div className="flex flex-wrap gap-1.5">
                      {step.keyPaths.map((kp) => (
                        <code key={kp} className={ds.typography.codeSnippet}>
                          {kp}
                        </code>
                      ))}
                    </div>
                  </div>

                  <div className="space-y-1.5">
                    <p className={ds.typography.categoryPreHeader}>Verified Source References</p>
                    <SourceRefList refs={step.sourceRefs} />
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-border/50">
                    {step.relatedViewId ? (
                      <button
                        type="button"
                        onClick={() => onOpenExplorer(step.relatedViewId)}
                        className={ds.button.outline}
                      >
                        <Network className="w-3.5 h-3.5 text-cyan" aria-hidden="true" />
                        <span>Open Related Architecture View</span>
                      </button>
                    ) : (
                      <span />
                    )}

                    {nextStep && (
                      <button
                        type="button"
                        onClick={() => setExpandedStepId(nextStep.id)}
                        className={ds.button.secondary}
                      >
                        <span>Next: {nextStep.title}</span>
                        <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
                      </button>
                    )}
                  </div>
                </div>
              )}
            </li>
          );
        })}
      </ol>
    </section>
  );
};
