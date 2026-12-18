import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Filter,
  GitCommit,
  RefreshCw,
  Search,
  ShieldAlert,
  Sparkles,
} from 'lucide-react';
import {
  approveHealingProposal,
  fetchActiveFingerprintForObject,
  fetchFingerprintById,
  fetchHealingProposalById,
  fetchHealingProposals,
  fetchHealingSummary,
  rejectHealingProposal,
} from '../../api/healing';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  ElementFingerprintRecord,
  HealingProposal,
  HealingProposalSummary,
} from '../../types/healing';
import { TestObjectSummary } from '../../types';
import { ApproveProposalDialog, RejectProposalDialog } from './HealingActionDialogs';
import { HealingProposalDetailPanel } from './HealingProposalDetailPanel';
import { ActionRiskBadge, HealingStatusBadge } from './HealingStatusBadge';

interface SelfHealingSectionProps {
  projectId: string;
  canWrite: boolean;
  initialObjectId?: string | null;
  initialProposalId?: string | null;
  onObjectUpdated?: () => void;
  onNavigateToObject?: (objectId: string) => void;
}

type ViewScope = 'PENDING' | 'HISTORY' | 'ALL';

export const SelfHealingSection: React.FC<SelfHealingSectionProps> = ({
  projectId,
  canWrite,
  initialObjectId = null,
  initialProposalId = null,
  onObjectUpdated,
  onNavigateToObject,
}) => {
  const [summary, setSummary] = useState<HealingProposalSummary | null>(null);
  const [proposals, setProposals] = useState<HealingProposal[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [page, setPage] = useState(0);
  const pageSize = 20;

  const [viewScope, setViewScope] = useState<ViewScope>('PENDING');
  const [statusFilter, setStatusFilter] = useState<string>('PENDING_APPROVAL');
  const [objectIdFilter, setObjectIdFilter] = useState<string>(initialObjectId || '');
  const [riskFilter, setRiskFilter] = useState<string>('ALL');
  const [minConfidenceFilter, setMinConfidenceFilter] = useState<string>('ALL');
  const [searchQuery, setSearchQuery] = useState<string>('');

  const [objectNames, setObjectNames] = useState<Record<string, string>>({});
  const [selectedProposal, setSelectedProposal] = useState<HealingProposal | null>(null);
  const [fingerprintRecord, setFingerprintRecord] = useState<ElementFingerprintRecord | null>(null);
  const [fingerprintLoading, setFingerprintLoading] = useState(false);

  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Dialog states
  const [approveTarget, setApproveTarget] = useState<HealingProposal | null>(null);
  const [rejectTarget, setRejectTarget] = useState<HealingProposal | null>(null);
  const [isMutating, setIsMutating] = useState(false);
  const [mutationError, setMutationError] = useState<string | null>(null);
  const [bannerMessage, setBannerMessage] = useState<string | null>(null);

  useEffect(() => {
    if (initialObjectId !== null && initialObjectId !== undefined) {
      setObjectIdFilter(initialObjectId);
      setViewScope('ALL');
      setStatusFilter('ALL');
      setPage(0);
    }
  }, [initialObjectId]);

  const loadObjectNames = useCallback(async () => {
    try {
      const list: TestObjectSummary[] = await api.listObjects(projectId);
      const map: Record<string, string> = {};
      list.forEach((o) => {
        map[o.id] = o.name;
      });
      setObjectNames(map);
    } catch {
      // Non-critical enrichment; fallback to objectId
    }
  }, [projectId]);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const effectiveStatus =
        viewScope === 'PENDING'
          ? statusFilter === 'GIT_APPLIED'
            ? 'GIT_APPLIED'
            : 'PENDING_APPROVAL'
          : viewScope === 'HISTORY'
            ? statusFilter === 'ALL' || statusFilter === 'PENDING_APPROVAL'
              ? 'APPROVED'
              : statusFilter
            : statusFilter;

      const [sumRes, listRes] = await Promise.all([
        fetchHealingSummary(projectId),
        fetchHealingProposals(projectId, {
          status: effectiveStatus,
          objectId: objectIdFilter || undefined,
          page,
          size: pageSize,
        }),
      ]);
      setSummary(sumRes);
      setProposals(listRes.content || []);
      setTotalElements(listRes.totalElements ?? 0);
      setTotalPages(listRes.totalPages ?? 0);

      if (initialProposalId) {
        try {
          const direct = await fetchHealingProposalById(projectId, initialProposalId);
          setSelectedProposal(direct);
          return;
        } catch {
          // Fall back to list selection
        }
      }

      setSelectedProposal((prev) => {
        if (prev) {
          const updated = (listRes.content || []).find((p) => p.id === prev.id);
          if (updated) return updated;
        }
        return (listRes.content || [])[0] ?? null;
      });
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(
          err,
          'Unable to load Self-Healing proposals. Check your project permissions and try again.',
          'SelfHealingSection.loadData',
        ),
      );
    } finally {
      setIsLoading(false);
    }
  }, [projectId, viewScope, statusFilter, objectIdFilter, page, initialProposalId]);

  useEffect(() => {
    loadObjectNames();
  }, [loadObjectNames]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  useEffect(() => {
    if (!selectedProposal) {
      setFingerprintRecord(null);
      return;
    }
    let cancelled = false;
    setFingerprintLoading(true);
    const loadFp = async () => {
      try {
        const fp = selectedProposal.referenceFingerprintId
          ? await fetchFingerprintById(projectId, selectedProposal.referenceFingerprintId)
          : await fetchActiveFingerprintForObject(projectId, selectedProposal.objectId);
        if (!cancelled) setFingerprintRecord(fp);
      } catch {
        if (!cancelled) setFingerprintRecord(null);
      } finally {
        if (!cancelled) setFingerprintLoading(false);
      }
    };
    loadFp();
    return () => {
      cancelled = true;
    };
  }, [projectId, selectedProposal]);

  const filteredProposals = useMemo(() => {
    return proposals.filter((p) => {
      if (riskFilter !== 'ALL' && (p.actionRisk || '').toUpperCase() !== riskFilter) {
        return false;
      }
      if (minConfidenceFilter !== 'ALL') {
        const min = Number(minConfidenceFilter);
        if (p.confidenceScore == null || Number(p.confidenceScore) < min) {
          return false;
        }
      }
      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase();
        const objName = (objectNames[p.objectId] || '').toLowerCase();
        const matches =
          p.objectId.toLowerCase().includes(q) ||
          objName.includes(q) ||
          (p.testCaseId || '').toLowerCase().includes(q) ||
          (p.stepId || '').toLowerCase().includes(q) ||
          p.originalValue.toLowerCase().includes(q) ||
          p.proposedValue.toLowerCase().includes(q);
        if (!matches) return false;
      }
      return true;
    });
  }, [proposals, riskFilter, minConfidenceFilter, searchQuery, objectNames]);

  const handleApproveConfirm = async (promoteToPrimary: boolean, reason?: string) => {
    if (!approveTarget || isMutating) return;
    setIsMutating(true);
    setMutationError(null);
    try {
      const updated = await approveHealingProposal(projectId, approveTarget.id, {
        expectedVersion: approveTarget.version,
        promoteToPrimary,
        reason,
      });
      setApproveTarget(null);
      setSelectedProposal(updated);
      setBannerMessage(
        `Approved proposal for ${objectNames[updated.objectId] || updated.objectId}${
          updated.resolvedRevision ? ` (revision ${updated.resolvedRevision})` : ''
        }.`,
      );
      await loadData();
      onObjectUpdated?.();
    } catch (err: unknown) {
      setMutationError(
        getUserFriendlyError(
          err,
          'Approval failed due to a conflict or permission error. Refresh and inspect the current TestObject.',
          'SelfHealingSection.approve',
        ),
      );
    } finally {
      setIsMutating(false);
    }
  };

  const handleRejectConfirm = async (reason?: string) => {
    if (!rejectTarget || isMutating) return;
    setIsMutating(true);
    setMutationError(null);
    try {
      const updated = await rejectHealingProposal(projectId, rejectTarget.id, {
        expectedVersion: rejectTarget.version,
        reason,
      });
      setRejectTarget(null);
      setSelectedProposal(updated);
      setBannerMessage(
        `Rejected proposal for ${objectNames[updated.objectId] || updated.objectId}. Audit history preserved.`,
      );
      await loadData();
    } catch (err: unknown) {
      setMutationError(
        getUserFriendlyError(
          err,
          'Unable to reject proposal. Check your permissions or refresh if modified concurrently.',
          'SelfHealingSection.reject',
        ),
      );
    } finally {
      setIsMutating(false);
    }
  };

  const summaryCards = [
    { label: 'Total Proposals', value: summary?.total ?? 0, tone: 'text-foreground' },
    {
      label: 'Pending Approval',
      value: summary?.pendingApproval ?? 0,
      tone: 'text-amber-600 dark:text-amber-400',
    },
    {
      label: 'Approved',
      value: summary?.approved ?? 0,
      tone: 'text-emerald-600 dark:text-emerald-400',
    },
    {
      label: 'Rejected',
      value: summary?.rejected ?? 0,
      tone: 'text-rose-600 dark:text-rose-400',
    },
    { label: 'Expired', value: summary?.expired ?? 0, tone: 'text-muted-foreground' },
    {
      label: 'Superseded',
      value: summary?.superseded ?? 0,
      tone: 'text-purple-600 dark:text-purple-400',
    },
    {
      label: 'Objects Affected',
      value: summary?.affectedObjects ?? 0,
      tone: 'text-primary',
    },
  ];

  return (
    <div className="space-y-5">
      {/* Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-foreground flex items-center gap-2">
            <Sparkles className="w-5 h-5 text-primary" aria-hidden="true" />
            <span>Self-Healing Proposal Review</span>
          </h2>
          <p className="text-xs text-muted-foreground mt-0.5">
            Review suggested locator updates from recent test runs and approve or reject changes to
            your Object Repository.
          </p>
        </div>
        <button
          type="button"
          onClick={() => loadData()}
          disabled={isLoading}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-border bg-card hover:bg-muted text-xs font-medium text-foreground transition-[background-color,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)] active:scale-[0.97] self-start sm:self-auto"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin' : ''}`} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Overview Metrics Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-2.5">
        {summaryCards.map((card) => (
          <div
            key={card.label}
            className="rounded-xl border border-border bg-card px-3.5 py-3 flex flex-col justify-between"
          >
            <span className="text-[11px] text-muted-foreground">{card.label}</span>
            <span className={`text-xl font-mono font-semibold tabular-nums mt-1 ${card.tone}`}>
              {card.value}
            </span>
          </div>
        ))}
      </div>

      {summary && summary.gitApplied > 0 && (
        <div className="rounded-xl border border-blue-500/35 bg-blue-500/10 px-4 py-3 text-xs text-blue-700 dark:text-blue-300 flex items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <GitCommit className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>
              <strong>{summary.gitApplied}</strong> proposal(s) have already updated their
              TestObject and await final confirmation.
            </span>
          </div>
          <button
            type="button"
            onClick={() => {
              setViewScope('PENDING');
              setStatusFilter('GIT_APPLIED');
              setPage(0);
            }}
            className="px-2.5 py-1 rounded-md border border-blue-500/40 bg-background/70 hover:bg-background font-medium shrink-0 transition-[background-color,transform] duration-150 active:scale-[0.97]"
          >
            Review Pending
          </button>
        </div>
      )}

      {bannerMessage && (
        <div
          role="status"
          className="rounded-xl border border-emerald-500/35 bg-emerald-500/10 px-4 py-2.5 text-xs text-emerald-700 dark:text-emerald-300 flex items-center justify-between gap-2"
        >
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>{bannerMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => setBannerMessage(null)}
            className="text-[11px] underline"
          >
            Dismiss
          </button>
        </div>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-4 py-3 text-xs text-rose-700 dark:text-rose-300 flex items-center justify-between gap-3"
        >
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>{errorMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => loadData()}
            className="px-2.5 py-1 rounded-md border border-rose-500/40 bg-background/80 hover:bg-background font-medium shrink-0"
          >
            Retry
          </button>
        </div>
      )}

      {/* Scope Tabs & Filters */}
      <div className="rounded-xl border border-border bg-card p-3.5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="inline-flex rounded-lg border border-border bg-muted/40 p-0.5" role="tablist">
            {(
              [
                { id: 'PENDING', label: `Pending (${summary?.pendingApproval ?? 0})` },
                { id: 'HISTORY', label: 'History' },
                { id: 'ALL', label: 'All Proposals' },
              ] as const
            ).map((tab) => (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={viewScope === tab.id}
                onClick={() => {
                  setViewScope(tab.id);
                  setPage(0);
                  if (tab.id === 'PENDING') setStatusFilter('PENDING_APPROVAL');
                  else if (tab.id === 'HISTORY') setStatusFilter('APPROVED');
                  else setStatusFilter('ALL');
                }}
                className={`px-3 py-1.5 rounded-md text-xs font-medium transition-colors ${
                  viewScope === tab.id
                    ? 'bg-background text-foreground shadow-sm'
                    : 'text-muted-foreground hover:text-foreground'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2" />
              <input
                type="search"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search object, step, locator..."
                aria-label="Search healing proposals"
                className="pl-8 pr-3 py-1.5 rounded-lg border border-border bg-background text-xs text-foreground w-60 sm:w-64 focus:outline-none focus:ring-2 focus:ring-primary/40"
              />
            </div>

            <select
              aria-label="Filter by status"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value);
                setPage(0);
              }}
              className="px-2.5 py-1.5 rounded-lg border border-border bg-background text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/40"
            >
              <option value="ALL">All Statuses</option>
              <option value="PENDING_APPROVAL">Pending Approval</option>
              <option value="GIT_APPLIED">Git Applied (Recoverable)</option>
              <option value="APPROVED">Approved</option>
              <option value="REJECTED">Rejected</option>
              <option value="EXPIRED">Expired</option>
              <option value="SUPERSEDED">Superseded</option>
            </select>

            <select
              aria-label="Filter by action risk"
              value={riskFilter}
              onChange={(e) => setRiskFilter(e.target.value)}
              className="px-2.5 py-1.5 rounded-lg border border-border bg-background text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/40"
            >
              <option value="ALL">All Risks</option>
              <option value="HIGH">HIGH Risk</option>
              <option value="MEDIUM">MEDIUM Risk</option>
              <option value="LOW">LOW Risk</option>
            </select>

            <select
              aria-label="Filter by minimum confidence"
              value={minConfidenceFilter}
              onChange={(e) => setMinConfidenceFilter(e.target.value)}
              className="px-2.5 py-1.5 rounded-lg border border-border bg-background text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/40"
            >
              <option value="ALL">Any Confidence</option>
              <option value="0.90">&gt;= 90%</option>
              <option value="0.80">&gt;= 80%</option>
              <option value="0.75">&gt;= 75%</option>
            </select>

            {objectIdFilter && (
              <button
                type="button"
                onClick={() => {
                  setObjectIdFilter('');
                  setPage(0);
                }}
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-primary/40 bg-primary/10 text-primary text-xs font-mono"
              >
                <Filter className="w-3 h-3" />
                <span>Object: {objectNames[objectIdFilter] || objectIdFilter} ×</span>
              </button>
            )}
          </div>
        </div>
      </div>

      {/* Master-Detail Proposal Review */}
      {isLoading ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-5 space-y-2">
            {[1, 2, 3].map((i) => (
              <div key={i} className="h-24 rounded-xl border border-border bg-card animate-pulse" />
            ))}
          </div>
          <div className="lg:col-span-7 h-96 rounded-xl border border-border bg-card animate-pulse" />
        </div>
      ) : filteredProposals.length === 0 ? (
        <div className="rounded-xl border border-dashed border-border bg-card/60 p-10 text-center space-y-2">
          <Clock className="w-8 h-8 text-muted-foreground mx-auto" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-foreground">No healing proposals match</h3>
          <p className="text-xs text-muted-foreground max-w-md mx-auto">
            {viewScope === 'PENDING'
              ? 'There are no pending Self-Healing proposals awaiting review in this filter.'
              : 'No proposals matched the selected status, risk, or search criteria.'}
          </p>
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
          {/* Proposal List */}
          <div className="lg:col-span-5 space-y-2.5">
            {filteredProposals.map((p) => {
              const isSelected = selectedProposal?.id === p.id;
              const conf =
                p.confidenceScore != null
                  ? `${(Number(p.confidenceScore) * 100).toFixed(1)}%`
                  : 'N/A';
              const isHigh = (p.actionRisk || '').toUpperCase() === 'HIGH';
              return (
                <button
                  key={p.id}
                  type="button"
                  onClick={() => setSelectedProposal(p)}
                  aria-current={isSelected ? 'true' : undefined}
                  className={`w-full text-left rounded-xl border p-3.5 transition-colors space-y-2 ${
                    isSelected
                      ? 'border-primary bg-primary/5 ring-1 ring-primary/40'
                      : 'border-border bg-card hover:bg-muted/30'
                  }`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <span className="text-xs font-semibold text-foreground block truncate">
                        {objectNames[p.objectId] || p.objectId}
                      </span>
                      <span className="text-[11px] font-mono text-muted-foreground">
                        {p.originalStrategy} → {p.proposedStrategy}
                      </span>
                    </div>
                    <span className="font-mono text-xs font-semibold tabular-nums text-foreground shrink-0">
                      {conf}
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5">
                    <HealingStatusBadge status={p.status} compact />
                    {isHigh && (
                      <span className="inline-flex items-center gap-1 text-[10px] font-mono text-rose-700 dark:text-rose-300">
                        <ShieldAlert className="w-3 h-3" />
                        HIGH
                      </span>
                    )}
                    {!isHigh && <ActionRiskBadge risk={p.actionRisk} />}
                  </div>

                  <div className="flex items-center justify-between text-[11px] text-muted-foreground font-mono">
                    <span className="truncate">
                      {p.testCaseId || '—'} · rev {p.objectRevision || '—'}
                    </span>
                    <span>{new Date(p.createdAt).toLocaleDateString()}</span>
                  </div>
                </button>
              );
            })}

            {/* Pagination */}
            {totalPages > 1 && (
              <div className="flex items-center justify-between pt-2 text-xs text-muted-foreground">
                <span>
                  Page {page + 1} of {totalPages} ({totalElements} total)
                </span>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    disabled={page === 0}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    className="px-2.5 py-1 rounded border border-border bg-card hover:bg-muted disabled:opacity-40"
                  >
                    Previous
                  </button>
                  <button
                    type="button"
                    disabled={page + 1 >= totalPages}
                    onClick={() => setPage((p) => p + 1)}
                    className="px-2.5 py-1 rounded border border-border bg-card hover:bg-muted disabled:opacity-40"
                  >
                    Next
                  </button>
                </div>
              </div>
            )}
          </div>

          {/* Selected Proposal Detail */}
          <div className="lg:col-span-7">
            {selectedProposal ? (
              <HealingProposalDetailPanel
                proposal={selectedProposal}
                objectName={objectNames[selectedProposal.objectId]}
                fingerprintRecord={fingerprintRecord}
                fingerprintLoading={fingerprintLoading}
                canWrite={canWrite}
                onApproveClick={(prop) => {
                  setMutationError(null);
                  setApproveTarget(prop);
                }}
                onRejectClick={(prop) => {
                  setMutationError(null);
                  setRejectTarget(prop);
                }}
                onOpenObject={onNavigateToObject}
              />
            ) : (
              <div className="rounded-xl border border-border bg-card p-8 text-center text-xs text-muted-foreground">
                Select a proposal from the list to inspect its locator diff, confidence breakdown,
                and safety-gate evidence.
              </div>
            )}
          </div>
        </div>
      )}

      <ApproveProposalDialog
        isOpen={Boolean(approveTarget)}
        proposal={approveTarget}
        objectName={approveTarget ? objectNames[approveTarget.objectId] : undefined}
        isSubmitting={isMutating}
        errorMessage={mutationError}
        onConfirm={handleApproveConfirm}
        onClose={() => !isMutating && setApproveTarget(null)}
      />

      <RejectProposalDialog
        isOpen={Boolean(rejectTarget)}
        proposal={rejectTarget}
        objectName={rejectTarget ? objectNames[rejectTarget.objectId] : undefined}
        isSubmitting={isMutating}
        errorMessage={mutationError}
        onConfirm={handleRejectConfirm}
        onClose={() => !isMutating && setRejectTarget(null)}
      />
    </div>
  );
};
