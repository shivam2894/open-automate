import React from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  GitCommit,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  ShieldQuestion,
  XCircle,
} from 'lucide-react';
import { HealingProposalStatus } from '../../types/healing';

interface StatusMeta {
  label: string;
  classes: string;
  Icon: React.FC<{ className?: string }>;
}

const STATUS_META: Record<HealingProposalStatus, StatusMeta> = {
  PENDING_APPROVAL: {
    label: 'Pending Approval',
    classes: 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30',
    Icon: Clock,
  },
  GIT_APPLIED: {
    label: 'Git Update Applied (Recoverable)',
    classes: 'bg-blue-500/15 text-blue-700 dark:text-blue-300 border-blue-500/30',
    Icon: GitCommit,
  },
  APPROVED: {
    label: 'Approved',
    classes: 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30',
    Icon: CheckCircle2,
  },
  REJECTED: {
    label: 'Rejected',
    classes: 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/30',
    Icon: XCircle,
  },
  EXPIRED: {
    label: 'Expired',
    classes: 'bg-muted text-muted-foreground border-border',
    Icon: Clock,
  },
  SUPERSEDED: {
    label: 'Superseded',
    classes: 'bg-purple-500/15 text-purple-700 dark:text-purple-300 border-purple-500/30',
    Icon: RefreshCw,
  },
};

export const HealingStatusBadge: React.FC<{ status: HealingProposalStatus; compact?: boolean }> = ({
  status,
  compact = false,
}) => {
  const meta = STATUS_META[status] ?? {
    label: status,
    classes: 'bg-muted text-muted-foreground border-border',
    Icon: ShieldQuestion,
  };
  const { Icon } = meta;

  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full border font-mono font-medium ${
        compact ? 'px-2 py-0.5 text-[11px]' : 'px-2.5 py-0.5 text-xs'
      } ${meta.classes}`}
      aria-label={`Status: ${meta.label}`}
    >
      <Icon className="w-3 h-3 shrink-0" aria-hidden="true" />
      <span>{meta.label}</span>
    </span>
  );
};

export const ActionRiskBadge: React.FC<{ risk?: string | null }> = ({ risk }) => {
  const normalized = (risk || 'UNKNOWN').toUpperCase();
  if (normalized === 'HIGH') {
    return (
      <span
        className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-mono font-semibold bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/35"
        aria-label="Action risk: HIGH"
      >
        <ShieldAlert className="w-3 h-3 shrink-0" aria-hidden="true" />
        <span>HIGH RISK</span>
      </span>
    );
  }
  if (normalized === 'MEDIUM') {
    return (
      <span
        className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-mono font-medium bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30"
        aria-label="Action risk: MEDIUM"
      >
        <AlertTriangle className="w-3 h-3 shrink-0" aria-hidden="true" />
        <span>MEDIUM RISK</span>
      </span>
    );
  }
  if (normalized === 'LOW') {
    return (
      <span
        className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-mono font-medium bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30"
        aria-label="Action risk: LOW"
      >
        <ShieldCheck className="w-3 h-3 shrink-0" aria-hidden="true" />
        <span>LOW RISK</span>
      </span>
    );
  }
  return (
    <span
      className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-mono font-medium bg-muted text-muted-foreground border-border"
      aria-label={`Action risk: ${normalized}`}
    >
      <ShieldQuestion className="w-3 h-3 shrink-0" aria-hidden="true" />
      <span>{normalized}</span>
    </span>
  );
};
