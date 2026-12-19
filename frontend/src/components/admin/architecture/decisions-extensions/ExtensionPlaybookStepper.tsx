import React from 'react';
import {
  AlertTriangle,
  BookOpen,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Info,
  RotateCcw,
  Shield,
  Terminal,
} from 'lucide-react';
import {
  ADR_CATALOG,
  type ExtensionPlaybook,
  type VerificationClassification,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';
import { CrossStageLinksBar, type OpenStageFn } from './CrossStageLinksBar';

interface ExtensionPlaybookStepperProps {
  playbook: ExtensionPlaybook;
  selectedStepNumber: number | null;
  onSelectStep: (stepNumber: number) => void;
  onOpenAdr?: (adrId: string) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
}

const CLASS_BADGE: Record<VerificationClassification, string> = {
  Required: 'border-emerald-500/40 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300',
  Conditional: 'border-cyan/40 bg-cyan/15 text-cyan',
  Manual: 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300',
  'Runtime-Only': 'border-rose-500/40 bg-rose-500/15 text-rose-700 dark:text-rose-300',
};

export const ExtensionPlaybookStepper: React.FC<ExtensionPlaybookStepperProps> = ({
  playbook,
  selectedStepNumber,
  onSelectStep,
  onOpenAdr,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const stepIdx =
    selectedStepNumber && selectedStepNumber >= 1 && selectedStepNumber <= playbook.steps.length
      ? selectedStepNumber - 1
      : 0;
  const activeStep = playbook.steps[stepIdx] ?? playbook.steps[0];

  return (
    <div className="rounded-xl border border-border/80 bg-card/80 p-5 space-y-5">
      <div className="border-b border-border/60 pb-4 space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-base font-semibold text-foreground">{playbook.title}</h3>
          <div className="flex flex-wrap gap-1.5">
            <span className="rounded border border-cyan/40 bg-cyan/10 px-2 py-0.5 text-[10px] font-mono text-cyan">
              {playbook.category}
            </span>
            <span className="rounded border border-border bg-surface px-2 py-0.5 text-[10px] font-mono text-muted-foreground">
              {playbook.learningLevel}
            </span>
          </div>
        </div>
        <p className="text-xs text-foreground leading-relaxed">{playbook.purpose}</p>
        <p className="text-xs text-muted-foreground">
          <strong>When to use:</strong> {playbook.whenToUse}
        </p>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
        <div className="rounded-lg border border-border/70 bg-surface/60 p-3.5 space-y-1.5">
          <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
            Prerequisites ({playbook.prerequisites.length})
          </div>
          <ul className="space-y-1 text-foreground list-disc list-inside">
            {playbook.prerequisites.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ul>
        </div>

        <div className="min-w-0 rounded-lg border border-border/70 bg-surface/60 p-3.5 space-y-1.5">
          <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
            Starting Files &amp; Symbols ({playbook.affectedModules.join(', ')})
          </div>
          <ul className="space-y-1 font-mono text-[11px] text-cyan [overflow-wrap:anywhere]">
            {playbook.startingFilesAndSymbols.map((s) => (
              <li key={s} className="[overflow-wrap:anywhere]">• {s}</li>
            ))}
          </ul>
        </div>
      </div>

      <div className="rounded-xl border border-primary/35 bg-surface/70 p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap gap-1.5">
            {playbook.steps.map((st) => {
              const isCurrent = st.order === activeStep.order;
              return (
                <button
                  key={st.order}
                  type="button"
                  onClick={() => onSelectStep(st.order)}
                  aria-current={isCurrent ? 'step' : undefined}
                  className={`rounded-lg border px-2.5 py-1 text-xs font-mono cursor-pointer ${
                    isCurrent
                      ? 'border-primary bg-primary/20 text-primary font-semibold'
                      : 'border-border/70 bg-card text-muted-foreground hover:text-foreground'
                  }`}
                >
                  Step {st.order}
                </button>
              );
            })}
          </div>

          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => onSelectStep(1)}
              disabled={activeStep.order <= 1}
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-card px-2.5 py-1 text-xs text-muted-foreground hover:text-foreground disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
              aria-label="Reset to first playbook step"
            >
              <RotateCcw className="w-3 h-3" aria-hidden="true" />
              <span>Start</span>
            </button>
            <button
              type="button"
              onClick={() => onSelectStep(Math.max(1, activeStep.order - 1))}
              disabled={activeStep.order <= 1}
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-card px-2.5 py-1 text-xs text-muted-foreground hover:text-foreground disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
              aria-label="Previous playbook step"
            >
              <ChevronLeft className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Previous</span>
            </button>
            <button
              type="button"
              onClick={() => onSelectStep(Math.min(playbook.steps.length, activeStep.order + 1))}
              disabled={activeStep.order >= playbook.steps.length}
              className="inline-flex items-center gap-1 rounded-lg border border-primary/50 bg-primary/15 px-2.5 py-1 text-xs font-medium text-primary hover:bg-primary/20 disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
              aria-label="Next playbook step"
            >
              <span>Next</span>
              <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>

        <div className="space-y-3 text-xs">
          <h4 className="text-sm font-semibold text-foreground">
            Step {activeStep.order} of {playbook.steps.length}: {activeStep.title}
          </h4>
          <p className="text-foreground leading-relaxed">{activeStep.instruction}</p>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div className="min-w-0 rounded-lg border border-border/70 bg-card/70 p-3">
              <div className="text-[10px] font-mono uppercase text-muted-foreground">Target Files</div>
              <ul className="mt-1 space-y-0.5 font-mono text-[11px] text-cyan [overflow-wrap:anywhere]">
                {activeStep.targetFiles.map((tf) => (
                  <li key={tf} className="[overflow-wrap:anywhere]">• {tf}</li>
                ))}
              </ul>
            </div>
            <div className="min-w-0 rounded-lg border border-emerald-500/30 bg-emerald-500/[0.05] p-3">
              <div className="text-[10px] font-mono uppercase text-emerald-700 dark:text-emerald-300">
                Verification Instruction (Manual / Static)
              </div>
              <div className="mt-1 font-mono text-foreground [overflow-wrap:anywhere]">{activeStep.verificationHint}</div>
            </div>
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
        <div className="rounded-lg border border-border/70 bg-surface/60 p-3.5 space-y-1.5">
          <div className="flex items-center gap-1.5 text-[10px] font-mono uppercase text-muted-foreground">
            <Info className="w-3 h-3 text-cyan" aria-hidden="true" />
            <span>Contracts &amp; Compatibility</span>
          </div>
          <p className="text-foreground leading-relaxed">{playbook.contractsAndCompatibility}</p>
        </div>
        <div className="rounded-lg border border-rose-500/30 bg-rose-500/[0.05] p-3.5 space-y-1.5">
          <div className="flex items-center gap-1.5 text-[10px] font-mono uppercase text-rose-700 dark:text-rose-300">
            <Shield className="w-3 h-3" aria-hidden="true" />
            <span>Security Implications</span>
          </div>
          <p className="text-foreground leading-relaxed">{playbook.securityImplications}</p>
        </div>
      </div>

      <div className="rounded-lg border border-amber-500/35 bg-amber-500/[0.06] p-3.5 space-y-1.5 text-xs">
        <div className="flex items-center gap-1.5 text-[10px] font-mono uppercase text-amber-700 dark:text-amber-300">
          <AlertTriangle className="w-3 h-3" aria-hidden="true" />
          <span>Common Mistakes &amp; What Not to Modify</span>
        </div>
        <ul className="space-y-1 text-foreground list-disc list-inside">
          {playbook.commonMistakesAndDoNotModify.map((m) => (
            <li key={m}>{m}</li>
          ))}
        </ul>
      </div>

      <div className="space-y-2 text-xs">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-1.5 text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
            <Terminal className="w-3.5 h-3.5 text-primary" aria-hidden="true" />
            <span>Verification Commands &amp; Tests ({playbook.testsToAddOrUpdate.join(' · ')})</span>
          </div>
          <span className="text-[10px] font-mono text-muted-foreground">
            Explanatory guide only — commands are not executed automatically
          </span>
        </div>
        <div className="space-y-1.5">
          {playbook.verificationCommands.map((vc, idx) => (
            <div
              key={`${vc.module}-${idx}`}
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border/70 bg-surface/70 px-3 py-2"
            >
              <div className="min-w-0">
                <code className="font-mono text-cyan break-all">{vc.command}</code>
                <div className="text-[11px] text-muted-foreground mt-0.5">{vc.notes}</div>
              </div>
              <span className={`shrink-0 rounded border px-2 py-0.5 text-[10px] font-mono ${CLASS_BADGE[vc.classification]}`}>
                {vc.module} · {vc.classification}
              </span>
            </div>
          ))}
        </div>
      </div>

      {playbook.relatedAdrIds.length > 0 && (
        <div className="space-y-1.5 text-xs">
          <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
            Related Architecture Decisions
          </div>
          <div className="flex flex-wrap gap-1.5">
            {playbook.relatedAdrIds.map((adrId) => {
              const adr = ADR_CATALOG.find((a) => a.id === adrId);
              return (
                <button
                  key={adrId}
                  type="button"
                  onClick={() => onOpenAdr?.(adrId)}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
                >
                  <BookOpen className="w-3 h-3" aria-hidden="true" />
                  <span>{adr ? `${adr.adrNumber ?? 'Stage 0'}: ${adr.title}` : adrId}</span>
                </button>
              );
            })}
          </div>
        </div>
      )}

      <div className="space-y-1.5">
        <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
          Cross-Stage Architecture Links
        </div>
        <CrossStageLinksBar
          links={playbook.crossStageLinks}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenStage={onOpenStage}
        />
      </div>

      <div className="flex items-center gap-1.5 text-[11px] font-mono text-emerald-700 dark:text-emerald-300">
        <CheckCircle2 className="w-3.5 h-3.5" aria-hidden="true" />
        <span>Source References</span>
      </div>
      <SourceRefList refs={playbook.sourceFiles} />
    </div>
  );
};
