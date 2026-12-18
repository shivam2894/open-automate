import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  Database,
  FileText,
  GitBranch,
  Pause,
  Play,
  RotateCcw,
} from 'lucide-react';
import {
  SEQUENCE_DIAGRAMS,
  type LearningLevel,
  type SequenceDiagram,
  type SequenceMessage,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface SequenceDiagramExplorerProps {
  selectedSequenceId: string;
  onSelectSequence: (sequenceId: string) => void;
  learningLevel: LearningLevel;
  reducedMotion: boolean;
  onOpenDataFlow: (flowId: string) => void;
  onOpenFeature: (featureId: string) => void;
}

const SPEED_OPTIONS = [0.5, 1, 2] as const;

export const SequenceDiagramExplorer: React.FC<SequenceDiagramExplorerProps> = ({
  selectedSequenceId,
  onSelectSequence,
  learningLevel,
  reducedMotion,
  onOpenDataFlow,
  onOpenFeature,
}) => {
  const activeSequence: SequenceDiagram = useMemo(
    () => SEQUENCE_DIAGRAMS.find((s) => s.id === selectedSequenceId) ?? SEQUENCE_DIAGRAMS[0],
    [selectedSequenceId]
  );

  const [activeStepIndex, setActiveStepIndex] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);
  const [playbackSpeed, setPlaybackSpeed] = useState<(typeof SPEED_OPTIONS)[number]>(1);
  const [activeBranchId, setActiveBranchId] = useState<string>('all');

  const messages = activeSequence.messages;
  const clampedIndex = Math.min(activeStepIndex, Math.max(0, messages.length - 1));
  const activeMessage: SequenceMessage | undefined = messages[clampedIndex];

  // Reset playback state cleanly when switching sequence diagrams
  useEffect(() => {
    setActiveStepIndex(0);
    setIsPlaying(false);
    setActiveBranchId('all');
  }, [activeSequence.id]);

  // Deterministic local playback timer with cleanup on pause/unmount/sequence change
  useEffect(() => {
    if (!isPlaying || messages.length === 0) return;

    const intervalMs = Math.round(1400 / playbackSpeed);
    const timer = window.setInterval(() => {
      setActiveStepIndex((prev) => {
        if (prev >= messages.length - 1) {
          setIsPlaying(false);
          return prev;
        }
        return prev + 1;
      });
    }, intervalMs);

    return () => window.clearInterval(timer);
  }, [isPlaying, playbackSpeed, messages.length]);

  const handlePrev = () => {
    setIsPlaying(false);
    setActiveStepIndex((prev) => Math.max(0, prev - 1));
  };

  const handleNext = () => {
    setIsPlaying(false);
    setActiveStepIndex((prev) => Math.min(messages.length - 1, prev + 1));
  };

  const handleRestart = () => {
    setIsPlaying(false);
    setActiveStepIndex(0);
  };

  const handleSelectBranch = (branchId: string) => {
    setIsPlaying(false);
    setActiveBranchId(branchId);
    if (branchId !== 'all') {
      const branch = activeSequence.branches.find((b) => b.id === branchId);
      if (branch?.targetStepId) {
        const idx = messages.findIndex((m) => m.id === branch.targetStepId);
        if (idx >= 0) setActiveStepIndex(idx);
      }
    }
  };

  const participantById = useMemo(
    () => new Map(activeSequence.participants.map((p) => [p.id, p])),
    [activeSequence.participants]
  );

  return (
    <div className="space-y-5">
      {/* Sequence Selector */}
      <div className="flex flex-wrap gap-2" role="tablist" aria-label="Sequence Diagrams">
        {SEQUENCE_DIAGRAMS.map((seq) => {
          const active = seq.id === activeSequence.id;
          return (
            <button
              key={seq.id}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => onSelectSequence(seq.id)}
              className={`rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                active
                  ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                  : 'border-border/80 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
              }`}
            >
              {seq.title}
            </button>
          );
        })}
      </div>

      {/* Header + Cross-Links */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-base font-semibold text-foreground">{activeSequence.title}</h3>
            <p className="text-xs text-foreground/85 mt-0.5">
              {learningLevel === 'understand'
                ? activeSequence.understandSummary
                : activeSequence.summary}
            </p>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {activeSequence.relatedDataFlowId && (
              <button
                type="button"
                onClick={() => onOpenDataFlow(activeSequence.relatedDataFlowId!)}
                className="rounded-md border border-sky-500/40 bg-sky-500/10 px-2 py-1 text-[11px] text-sky-700 dark:text-sky-300 hover:bg-sky-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                Open Data Flow
              </button>
            )}
            {activeSequence.relatedFeatureIds.map((fid) => (
              <button
                key={fid}
                type="button"
                onClick={() => onOpenFeature(fid)}
                className="rounded-md border border-emerald-500/40 bg-emerald-500/10 px-2 py-1 text-[11px] text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                Feature: {fid.replace('feat-', '')}
              </button>
            ))}
          </div>
        </div>

        {/* Deterministic Playback Toolbar */}
        <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-border/60">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => {
                if (clampedIndex >= messages.length - 1 && !isPlaying) {
                  setActiveStepIndex(0);
                }
                setIsPlaying((p) => !p);
              }}
              aria-label={isPlaying ? 'Pause playback' : 'Play sequence'}
              className="inline-flex items-center gap-1.5 rounded-lg border border-primary/50 bg-primary/15 px-3 py-1.5 text-xs font-semibold text-primary hover:bg-primary/25 active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              {isPlaying ? (
                <>
                  <Pause className="w-3.5 h-3.5" aria-hidden="true" />
                  Pause
                </>
              ) : (
                <>
                  <Play className="w-3.5 h-3.5" aria-hidden="true" />
                  Play
                </>
              )}
            </button>

            <button
              type="button"
              onClick={handlePrev}
              disabled={clampedIndex === 0}
              aria-label="Previous step"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs text-foreground disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              <ChevronLeft className="w-3.5 h-3.5" aria-hidden="true" />
              Prev
            </button>

            <button
              type="button"
              onClick={handleNext}
              disabled={clampedIndex >= messages.length - 1}
              aria-label="Next step"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs text-foreground disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              Next
              <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>

            <button
              type="button"
              onClick={handleRestart}
              aria-label="Restart sequence"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              <RotateCcw className="w-3.5 h-3.5" aria-hidden="true" />
              Restart
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-1" role="group" aria-label="Playback speed">
              {SPEED_OPTIONS.map((spd) => (
                <button
                  key={spd}
                  type="button"
                  onClick={() => setPlaybackSpeed(spd)}
                  aria-pressed={playbackSpeed === spd}
                  className={`rounded border px-2 py-1 text-[11px] font-mono tabular-nums cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                    playbackSpeed === spd
                      ? 'border-primary bg-primary/15 text-primary font-semibold'
                      : 'border-border/70 bg-background/60 text-muted-foreground'
                  }`}
                >
                  {spd}x
                </button>
              ))}
            </div>

            <span
              className="text-xs font-mono tabular-nums text-muted-foreground"
              aria-live="polite"
            >
              Step {clampedIndex + 1} of {messages.length}
            </span>
          </div>
        </div>

        {/* Branch Selector */}
        {activeSequence.branches.length > 0 && (
          <div className="flex flex-wrap items-center gap-1.5 pt-2">
            <span className="text-[11px] font-semibold uppercase text-muted-foreground flex items-center gap-1 mr-1">
              <GitBranch className="w-3 h-3" aria-hidden="true" />
              Branches:
            </span>
            <button
              type="button"
              onClick={() => handleSelectBranch('all')}
              aria-pressed={activeBranchId === 'all'}
              className={`rounded border px-2 py-0.5 text-[11px] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                activeBranchId === 'all'
                  ? 'border-primary bg-primary/15 text-primary'
                  : 'border-border/70 bg-background/60 text-muted-foreground'
              }`}
            >
              All Paths
            </button>
            {activeSequence.branches.map((br) => (
              <button
                key={br.id}
                type="button"
                onClick={() => handleSelectBranch(br.id)}
                aria-pressed={activeBranchId === br.id}
                className={`rounded border px-2 py-0.5 text-[11px] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  activeBranchId === br.id
                    ? 'border-amber-400/70 bg-amber-500/15 text-amber-700 dark:text-amber-300 font-semibold'
                    : 'border-border/70 bg-background/60 text-muted-foreground hover:text-foreground'
                }`}
              >
                [{br.kind}] {br.label}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* Full-Width Sequence Lanes + Below-Sequence Step Inspector */}
      <div className="space-y-4">
        <div className="w-full space-y-3">
          {/* Participant Lanes */}
          <div className="rounded-xl border border-border/80 bg-background/70 p-3 space-y-3">
            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-5 gap-2">
              {activeSequence.participants.map((p) => {
                const isParticipantActive =
                  activeMessage &&
                  (activeMessage.fromParticipantId === p.id ||
                    activeMessage.toParticipantId === p.id);
                return (
                  <div
                    key={p.id}
                    className={`rounded-lg border p-2 text-center ${
                      reducedMotion ? '' : 'transition-colors duration-150'
                    } ${
                      isParticipantActive
                        ? 'border-primary bg-primary/15 text-foreground'
                        : 'border-border/70 bg-[var(--surface-card-muted)] text-muted-foreground'
                    }`}
                  >
                    <div className="text-xs font-semibold truncate">{p.label}</div>
                    <div className="text-[10px] truncate">{p.role}</div>
                  </div>
                );
              })}
            </div>

            {/* Ordered Sequence Messages */}
            <div className="space-y-2" role="list" aria-label="Sequence steps">
              {messages.map((msg, idx) => {
                const isSelected = idx === clampedIndex;
                const fromP = participantById.get(msg.fromParticipantId)?.label ?? msg.fromParticipantId;
                const toP = participantById.get(msg.toParticipantId)?.label ?? msg.toParticipantId;
                const matchesBranch = activeBranchId === 'all' || msg.branchId === activeBranchId;

                return (
                  <button
                    key={msg.id}
                    type="button"
                    role="listitem"
                    onClick={() => {
                      setIsPlaying(false);
                      setActiveStepIndex(idx);
                    }}
                    aria-current={isSelected ? 'step' : undefined}
                    className={`w-full text-left rounded-lg border p-2.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                      reducedMotion ? '' : 'transition-colors duration-150'
                    } ${
                      isSelected
                        ? 'border-primary bg-primary/15 ring-1 ring-primary/40'
                        : matchesBranch
                          ? 'border-border/70 bg-[var(--surface-card-muted)] hover:border-primary/40'
                          : 'border-border/40 bg-background/40 opacity-50'
                    }`}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2 text-[11px]">
                      <span className="font-mono font-semibold text-primary tabular-nums">
                        #{msg.stepNumber} {fromP} <ArrowRight className="inline w-3 h-3 mx-0.5" aria-hidden="true" /> {toP}
                      </span>
                      <div className="flex items-center gap-1.5">
                        {msg.branchId && (
                          <span className="rounded bg-amber-500/15 border border-amber-500/40 px-1.5 py-0.5 text-[10px] font-mono text-amber-700 dark:text-amber-300">
                            branch
                          </span>
                        )}
                        <span className="rounded bg-background/80 border border-border/60 px-1.5 py-0.5 text-[10px] font-mono text-muted-foreground">
                          {msg.mechanism} • {msg.syncMode}
                        </span>
                      </div>
                    </div>
                    <div className="text-xs font-medium text-foreground mt-1">{msg.operation}</div>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Textual Equivalent */}
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2"
            role="region"
            aria-label="Textual equivalent of sequence diagram"
          >
            <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual Sequence Transcript
            </h4>
            <p className="text-[11px] text-muted-foreground">
              Participants: {activeSequence.participants.map((p) => p.label).join(' → ')}
            </p>
            <ol className="space-y-1 text-xs text-foreground/90 list-decimal list-inside">
              {messages.map((m) => (
                <li key={m.id}>
                  <span className="font-mono text-sky-700 dark:text-sky-300">
                    [{participantById.get(m.fromParticipantId)?.label} →{' '}
                    {participantById.get(m.toParticipantId)?.label}]
                  </span>{' '}
                  {m.operation} ({m.syncMode})
                </li>
              ))}
            </ol>
          </div>
        </div>

        {/* Active Step Inspector (below sequence) */}
        <div className="w-full">
          {activeMessage && (
            <div
              className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3.5"
              role="region"
              aria-label="Active sequence step details"
            >
              <div>
                <span className="text-[10px] font-mono uppercase text-primary tabular-nums">
                  Step {activeMessage.stepNumber} of {messages.length} • {activeMessage.mechanism} ({activeMessage.syncMode})
                </span>
                <h4 className="text-sm font-semibold text-foreground mt-1">
                  {activeMessage.operation}
                </h4>
              </div>

              <div className="text-xs text-foreground/90 leading-relaxed">
                {learningLevel === 'understand'
                  ? activeMessage.understandNote
                  : activeMessage.whyItHappens}
              </div>

              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5 text-xs">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1">
                  Data Transferred
                </div>
                <div className="text-foreground/90">{activeMessage.payloadDescription}</div>
              </div>

              {activeMessage.databaseInteraction && (
                <div className="rounded-lg border border-amber-500/30 bg-amber-500/10 p-2.5 text-xs">
                  <div className="text-[10px] font-semibold uppercase text-amber-700 dark:text-amber-300 mb-1 flex items-center gap-1">
                    <Database className="w-3 h-3" aria-hidden="true" />
                    Database Interaction
                  </div>
                  <div className="font-mono text-amber-800 dark:text-amber-200">{activeMessage.databaseInteraction}</div>
                </div>
              )}

              <div>
                <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                  Source References
                </div>
                <SourceRefList refs={activeMessage.sourceRefs} />
              </div>

              {activeSequence.testRefs.length > 0 && (
                <div>
                  <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                    Related Tests
                  </div>
                  <ul className="space-y-1 text-[11px]">
                    {activeSequence.testRefs.map((t) => (
                      <li key={t.path} className="rounded border border-border/60 bg-background/60 p-2">
                        <div className="font-mono text-emerald-700 dark:text-emerald-300">{t.suiteName}</div>
                        <div className="text-muted-foreground">{t.path}</div>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
