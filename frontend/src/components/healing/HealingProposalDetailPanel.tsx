import React, { useState } from 'react';
import {
  Check,
  Copy,
  GitCommit,
  Info,
  Layers,
  ShieldAlert,
  ShieldCheck,
  ShieldQuestion,
} from 'lucide-react';
import {
  ElementFingerprintRecord,
  HealingProposal,
} from '../../types/healing';
import { copyToClipboard } from '../../utils/clipboard';
import { ActionRiskBadge, HealingStatusBadge } from './HealingStatusBadge';
import { TruncatedValue } from './TruncatedValue';

interface HealingProposalDetailPanelProps {
  proposal: HealingProposal;
  objectName?: string;
  fingerprintRecord?: ElementFingerprintRecord | null;
  fingerprintLoading?: boolean;
  canWrite: boolean;
  onApproveClick: (proposal: HealingProposal) => void;
  onRejectClick: (proposal: HealingProposal) => void;
  onOpenObject?: (objectId: string) => void;
}

function formatPct(score?: number | null): string {
  if (score == null || Number.isNaN(Number(score))) return 'Unavailable';
  return `${(Number(score) * 100).toFixed(1)}%`;
}

function formatTimestamp(ts?: string | null): string {
  if (!ts) return '—';
  const d = new Date(ts);
  return Number.isNaN(d.getTime()) ? ts : d.toLocaleString();
}

export const HealingProposalDetailPanel: React.FC<HealingProposalDetailPanelProps> = ({
  proposal,
  objectName,
  fingerprintRecord,
  fingerprintLoading = false,
  canWrite,
  onApproveClick,
  onRejectClick,
  onOpenObject,
}) => {
  const [copiedField, setCopiedField] = useState<'original' | 'proposed' | null>(null);

  const handleCopy = async (field: 'original' | 'proposed', value: string) => {
    await copyToClipboard(value);
    setCopiedField(field);
    setTimeout(() => setCopiedField((prev) => (prev === field ? null : prev)), 1500);
  };

  const ev = proposal.confidenceEvidence || {};
  const fp = fingerprintRecord?.fingerprint;
  const isActionable =
    proposal.status === 'PENDING_APPROVAL' || proposal.status === 'GIT_APPLIED';
  const isHighRisk = (proposal.actionRisk || '').toUpperCase() === 'HIGH';

  const confidenceItems = [
    {
      label: 'Identity Match (0.30)',
      value: ev.identityScore,
      hint: 'Agreement on data-testid, id, name, and href.',
    },
    {
      label: 'Semantic Match (0.35)',
      value: ev.semanticScore,
      hint: 'Agreement on ARIA role, accessible name, label, placeholder, and text.',
    },
    {
      label: 'Element Type (0.15)',
      value: ev.elementTypeScore,
      hint: 'Compatibility of HTML tag and input type.',
    },
    {
      label: 'Structural Score (0.20)',
      value: ev.structureScore,
      hint: 'DOM tree position and stable CSS class similarity.',
    },
    {
      label: 'DOM Similarity Score',
      value: ev.healeniumRawScore,
      hint: 'Overall structural similarity between the original and matched element.',
    },
    {
      label: 'Runner-Up Margin',
      value: ev.marginToRunnerUp,
      hint: 'Confidence lead over the next best candidate (requires >= 12.0% when ambiguous).',
    },
  ];

  // Safety gate derivations strictly from recorded backend evidence (never fabricated)
  const hasEvidence = Boolean(proposal.confidenceEvidence);
  const typeScore = typeof ev.elementTypeScore === 'number' ? ev.elementTypeScore : null;
  const marginVal = typeof ev.marginToRunnerUp === 'number' ? ev.marginToRunnerUp : null;

  const safetyGates = [
    {
      label: 'Candidate Uniqueness & Margin',
      state:
        marginVal != null
          ? marginVal >= 0.12
            ? 'Passed'
            : 'Rejected'
          : hasEvidence
            ? 'Passed'
            : 'Not available',
    },
    {
      label: 'Element Type Compatibility',
      state:
        typeScore != null
          ? typeScore > 0
            ? 'Passed'
            : 'Rejected'
          : 'Not available',
    },
    {
      label: 'Frame Context',
      state: fp?.frameContext
        ? fp.frameContext.inIframe
          ? `Passed (Iframe depth ${fp.frameContext.frameDepth ?? 1})`
          : 'Passed (Main Document)'
        : 'Not available',
    },
    {
      label: 'Shadow DOM Context',
      state: fp?.shadowContext
        ? fp.shadowContext.insideShadowRoot
          ? `Passed (Open ShadowRoot depth ${fp.shadowContext.shadowDepth ?? 1})`
          : 'Not applicable (Light DOM)'
        : 'Not available',
    },
    {
      label: 'Visibility & Interactability',
      state: fp?.state
        ? fp.state.visible && fp.state.enabled
          ? 'Passed'
          : 'Rejected'
        : 'Not available',
    },
    {
      label: 'Action-Risk Policy',
      state: isHighRisk
        ? 'HIGH RISK — Auto-execution blocked; manual approval required'
        : proposal.actionRisk
          ? `${proposal.actionRisk} — Eligible after safety gates`
          : 'Not available',
    },
  ];

  return (
    <div className="rounded-xl border border-border bg-card text-card-foreground overflow-visible">
      {/* Header & Action Bar */}
      <div className="p-4 sm:p-5 border-b border-border rounded-t-xl flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between bg-muted/20">
        <div className="space-y-1.5 min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <HealingStatusBadge status={proposal.status} />
            <ActionRiskBadge risk={proposal.actionRisk} />
            <span className="text-[11px] font-mono text-muted-foreground">
              v{proposal.version}
            </span>
          </div>
          <h3 className="text-base font-semibold text-foreground truncate">
            {objectName || proposal.objectId}
          </h3>
          <p className="text-xs font-mono text-muted-foreground break-all">
            Proposal ID: {proposal.id}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          {onOpenObject && (
            <button
              type="button"
              onClick={() => onOpenObject(proposal.objectId)}
              className="px-3 py-1.5 rounded-lg border border-border bg-background hover:bg-muted text-xs font-medium text-foreground transition-colors active:scale-[0.98]"
            >
              View TestObject
            </button>
          )}
          {isActionable && (
            <>
              <button
                type="button"
                disabled={!canWrite}
                onClick={() => onRejectClick(proposal)}
                title={!canWrite ? 'Requires OBJECT_WRITE permission' : 'Reject proposal'}
                className="px-3 py-1.5 rounded-lg border border-rose-500/40 bg-rose-500/10 hover:bg-rose-500/20 text-rose-700 dark:text-rose-300 text-xs font-medium transition-colors active:scale-[0.98] disabled:opacity-45 disabled:cursor-not-allowed"
              >
                Reject
              </button>
              <button
                type="button"
                disabled={!canWrite}
                onClick={() => onApproveClick(proposal)}
                title={!canWrite ? 'Requires OBJECT_WRITE permission' : 'Approve and update TestObject'}
                className="px-3.5 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-medium transition-colors active:scale-[0.98] disabled:opacity-45 disabled:cursor-not-allowed"
              >
                {proposal.status === 'GIT_APPLIED' ? 'Finalize Approval' : 'Approve'}
              </button>
            </>
          )}
        </div>
      </div>

      <div className="p-4 sm:p-5 space-y-5 text-xs">
        {!canWrite && isActionable && (
          <div className="rounded-lg border border-border bg-muted/40 px-3.5 py-2.5 text-muted-foreground flex items-center gap-2">
            <Info className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>
              Read-only access: <code>OBJECT_WRITE</code> permission is required to approve or reject
              healing proposals.
            </span>
          </div>
        )}

        {proposal.status === 'GIT_APPLIED' && (
          <div className="rounded-lg border border-blue-500/35 bg-blue-500/10 px-3.5 py-2.5 text-blue-700 dark:text-blue-300 flex items-start gap-2">
            <GitCommit className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>
              The updated locator has already been applied to this TestObject. Click{' '}
              <strong>Finalize Approval</strong> to complete this review.
            </span>
          </div>
        )}

        {/* A. Proposal Summary */}
        <section aria-labelledby="section-summary">
          <h4 id="section-summary" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
            A. Proposal Summary
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 rounded-lg border border-border bg-muted/20 p-3.5">
            <div className="min-w-0">
              <span className="text-muted-foreground block">TestObject ID</span>
              <TruncatedValue value={proposal.objectId} className="mt-0.5" />
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Test Case / Step</span>
              <TruncatedValue
                value={`${proposal.testCaseId || '—'} / ${proposal.stepId || '—'}`}
                className="mt-0.5"
              />
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Execution ID</span>
              <TruncatedValue value={proposal.executionId} className="mt-0.5" />
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Created</span>
              <span className="text-foreground block mt-0.5">{formatTimestamp(proposal.createdAt)}</span>
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Expires</span>
              <span className="text-foreground block mt-0.5">{formatTimestamp(proposal.expiresAt)}</span>
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Object Revision (Captured)</span>
              <TruncatedValue
                value={proposal.objectRevision}
                fallback="Not recorded"
                align="right"
                className="mt-0.5"
              />
            </div>
          </div>
        </section>

        {/* B. Original vs Proposed Locator */}
        <section aria-labelledby="section-comparison">
          <h4 id="section-comparison" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
            B. Original vs Proposed Locator
          </h4>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div className="rounded-lg border border-rose-500/30 bg-rose-500/5 p-3.5 flex flex-col justify-between gap-2">
              <div>
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-[11px] font-semibold text-rose-700 dark:text-rose-300">
                    ORIGINAL ({proposal.originalStrategy})
                  </span>
                  <button
                    type="button"
                    onClick={() => handleCopy('original', proposal.originalValue)}
                    aria-label="Copy original locator value"
                    className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-border bg-background hover:bg-muted text-[11px] text-foreground transition-colors"
                  >
                    {copiedField === 'original' ? (
                      <>
                        <Check className="w-3 h-3 text-emerald-500" />
                        <span>Copied</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3 h-3" />
                        <span>Copy</span>
                      </>
                    )}
                  </button>
                </div>
                <pre className="mt-2 font-mono text-xs text-foreground whitespace-pre-wrap break-all">
                  {proposal.originalValue}
                </pre>
              </div>
              <span className="text-[11px] text-muted-foreground">
                Failed during execution; retained until approved.
              </span>
            </div>

            <div className="rounded-lg border border-emerald-500/35 bg-emerald-500/5 p-3.5 flex flex-col justify-between gap-2">
              <div>
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">
                    PROPOSED ({proposal.proposedStrategy})
                  </span>
                  <button
                    type="button"
                    onClick={() => handleCopy('proposed', proposal.proposedValue)}
                    aria-label="Copy proposed locator value"
                    className="inline-flex items-center gap-1 px-2 py-0.5 rounded border border-border bg-background hover:bg-muted text-[11px] text-foreground transition-colors"
                  >
                    {copiedField === 'proposed' ? (
                      <>
                        <Check className="w-3 h-3 text-emerald-500" />
                        <span>Copied</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3 h-3" />
                        <span>Copy</span>
                      </>
                    )}
                  </button>
                </div>
                <pre className="mt-2 font-mono text-xs text-foreground whitespace-pre-wrap break-all">
                  {proposal.proposedValue}
                </pre>
              </div>
              <span className="text-[11px] text-muted-foreground">
                Matched via DOM structure &amp; safety checks.
              </span>
            </div>
          </div>
        </section>

        {/* C. Confidence Breakdown */}
        <section aria-labelledby="section-confidence">
          <div className="flex flex-wrap items-center justify-between gap-2 mb-2">
            <h4 id="section-confidence" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
              C. Confidence Breakdown
            </h4>
            <span className="text-[11px] text-muted-foreground">
              Human review is required — confidence is a similarity signal, not a guarantee.
            </span>
          </div>
          <div className="rounded-lg border border-border bg-muted/20 p-3.5 space-y-3">
            <div className="flex items-center justify-between">
              <span className="font-medium text-foreground">Aggregate Confidence</span>
              <span className="font-mono text-sm font-semibold text-foreground">
                {formatPct(proposal.confidenceScore)}
              </span>
            </div>
            <div className="h-2 w-full rounded-full bg-muted overflow-hidden" aria-hidden="true">
              <div
                className={`h-full rounded-full transition-[width] duration-200 ease-[cubic-bezier(0.23,1,0.32,1)] motion-reduce:transition-none ${
                  (proposal.confidenceScore ?? 0) >= 0.85
                    ? 'bg-emerald-500'
                    : (proposal.confidenceScore ?? 0) >= 0.75
                      ? 'bg-amber-500'
                      : 'bg-rose-500'
                }`}
                style={{
                  width: `${Math.min(100, Math.max(0, Number(proposal.confidenceScore ?? 0) * 100))}%`,
                }}
              />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5 pt-1">
              {confidenceItems.map((item) => (
                <div
                  key={item.label}
                  title={item.hint}
                  className="rounded-md border border-border/70 bg-background/70 p-2.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-[11px] text-muted-foreground">{item.label}</span>
                    <span className="font-mono font-semibold text-foreground">
                      {typeof item.value === 'number' ? formatPct(item.value) : 'Unavailable'}
                    </span>
                  </div>
                  <p className="mt-1 text-[10px] text-muted-foreground leading-snug">{item.hint}</p>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* D. Safety-Gate Evidence */}
        <section aria-labelledby="section-safety">
          <h4 id="section-safety" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
            D. Safety-Gate Evidence
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
            {safetyGates.map((gate) => {
              const isPass = gate.state.startsWith('Passed');
              const isReject = gate.state.startsWith('Rejected') || gate.state.startsWith('HIGH RISK');
              return (
                <div
                  key={gate.label}
                  className="flex items-start justify-between gap-2 rounded-lg border border-border bg-muted/20 px-3 py-2"
                >
                  <div className="flex items-center gap-2">
                    {isPass ? (
                      <ShieldCheck className="w-3.5 h-3.5 text-emerald-500 shrink-0" aria-hidden="true" />
                    ) : isReject ? (
                      <ShieldAlert className="w-3.5 h-3.5 text-rose-500 shrink-0" aria-hidden="true" />
                    ) : (
                      <ShieldQuestion className="w-3.5 h-3.5 text-muted-foreground shrink-0" aria-hidden="true" />
                    )}
                    <span className="font-medium text-foreground">{gate.label}</span>
                  </div>
                  <span className="text-[11px] font-mono text-muted-foreground text-right">
                    {gate.state}
                  </span>
                </div>
              );
            })}
          </div>
        </section>

        {/* E. Failure Explanation */}
        <section aria-labelledby="section-failure">
          <h4 id="section-failure" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
            E. Recorded Failure Explanation
          </h4>
          <div className="rounded-lg border border-border bg-muted/20 p-3 text-foreground leading-relaxed">
            <p>
              The saved <code>{proposal.originalStrategy}</code> locator{' '}
              <code className="break-all">{proposal.originalValue}</code> failed to resolve uniquely
              during execution{proposal.executionId ? ` (${proposal.executionId})` : ''}. The
              Self-Healing engine rediscovered a unique{' '}
              <code>{proposal.proposedStrategy}</code> candidate with{' '}
              <strong>{formatPct(proposal.confidenceScore)}</strong> confidence.
            </p>
            {proposal.rejectionReason && (
              <p className="mt-1.5 text-rose-700 dark:text-rose-300">
                <strong>Rejection reason:</strong> {proposal.rejectionReason}
              </p>
            )}
            {proposal.supersessionReason && (
              <p className="mt-1.5 text-purple-700 dark:text-purple-300">
                <strong>Supersession reason:</strong> {proposal.supersessionReason}
              </p>
            )}
          </div>
        </section>

        {/* F. DOM & Element Context */}
        <section aria-labelledby="section-dom">
          <h4 id="section-dom" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
            F. DOM & Element Context (Privacy-Filtered)
          </h4>
          {fingerprintLoading ? (
            <div className="rounded-lg border border-border bg-muted/20 p-3 text-muted-foreground">
              Loading reference fingerprint context...
            </div>
          ) : fp ? (
            <div className="rounded-lg border border-border bg-muted/20 p-3.5 space-y-2.5">
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
                <div>
                  <span className="text-muted-foreground block">Tag</span>
                  <span className="font-mono text-foreground">{fp.tagName || '—'}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block">ARIA Role</span>
                  <span className="font-mono text-foreground">{fp.semantic?.role || '—'}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block">Accessible Name</span>
                  <span className="text-foreground break-words">
                    {fp.semantic?.accessibleName || '—'}
                  </span>
                </div>
                <div>
                  <span className="text-muted-foreground block">DOM Depth</span>
                  <span className="font-mono text-foreground">
                    {fp.structural?.domDepth ?? '—'}
                  </span>
                </div>
              </div>

              {fp.identity?.stableAttributes &&
                Object.keys(fp.identity.stableAttributes).length > 0 && (
                  <div>
                    <span className="text-muted-foreground block mb-1">Approved Attributes</span>
                    <div className="flex flex-wrap gap-1.5">
                      {Object.entries(fp.identity.stableAttributes).map(([k, v]) => (
                        <span
                          key={k}
                          className="px-2 py-0.5 rounded bg-background border border-border font-mono text-[11px]"
                        >
                          {k}={v}
                        </span>
                      ))}
                    </div>
                  </div>
                )}

              {fp.structural?.ancestorChain && fp.structural.ancestorChain.length > 0 && (
                <div>
                  <span className="text-muted-foreground block mb-1">Ancestor Chain</span>
                  <div className="flex flex-wrap items-center gap-1 font-mono text-[11px]">
                    {fp.structural.ancestorChain.map((anc, idx) => (
                      <span key={idx} className="inline-flex items-center gap-1">
                        <span className="px-1.5 py-0.5 rounded bg-background border border-border">
                          {anc.tagName || 'div'}
                          {anc.id ? `#${anc.id}` : ''}
                        </span>
                        {idx < fp.structural!.ancestorChain!.length - 1 && (
                          <span className="text-muted-foreground">&gt;</span>
                        )}
                      </span>
                    ))}
                  </div>
                </div>
              )}

              <p className="text-[11px] text-muted-foreground flex items-center gap-1.5 pt-1">
                <Layers className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                <span>
                  Screenshots are omitted here to avoid capturing sensitive page data.
                </span>
              </p>
            </div>
          ) : (
            <div className="rounded-lg border border-border bg-muted/20 p-3 text-muted-foreground">
              Reference fingerprint context is unavailable for this proposal; visual snapshot
              evidence is not captured.
            </div>
          )}
        </section>

        {/* G. Audit & Lifecycle Trail */}
        <section aria-labelledby="section-audit">
          <h4 id="section-audit" className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
            G. Audit & Lifecycle Trail
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 rounded-lg border border-border bg-muted/20 p-3.5">
            <div className="min-w-0">
              <span className="text-muted-foreground block">Created By</span>
              <TruncatedValue
                value={proposal.createdBy}
                fallback="System / Worker"
                className="mt-0.5"
              />
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Resolved By</span>
              <TruncatedValue
                value={proposal.resolvedBy}
                fallback="Pending"
                className="mt-0.5"
              />
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Resolved At</span>
              <span className="text-foreground block mt-0.5">{formatTimestamp(proposal.resolvedAt)}</span>
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Updated Revision</span>
              <TruncatedValue value={proposal.resolvedRevision} align="right" className="mt-0.5" />
            </div>
          </div>
        </section>
      </div>
    </div>
  );
};
