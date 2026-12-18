export type HealingProposalStatus =
  | 'PENDING_APPROVAL'
  | 'GIT_APPLIED'
  | 'APPROVED'
  | 'REJECTED'
  | 'EXPIRED'
  | 'SUPERSEDED';

export type HealingActionRisk = 'LOW' | 'MEDIUM' | 'HIGH';

export type ResolutionOutcome =
  | 'NORMAL_RESOLUTION'
  | 'SAVED_LOCATOR_FALLBACK'
  | 'HEALED_RESOLUTION';

export interface HealingDiagnostic {
  attempted: boolean;
  healed: boolean;
  autoExecuteAllowed: boolean;
  actionRisk: string;
  candidatesEvaluated: number;
  nodesInspected: number;
  truncated: boolean;
  bestConfidence: number;
  runnerUpMargin: number;
  proposedStrategy?: string | null;
  proposedValue?: string | null;
  proposalId?: string | null;
  rejectionReason?: string | null;
  durationMs: number;
}

export interface ConfidenceEvidence {
  identityScore?: number;
  semanticScore?: number;
  elementTypeScore?: number;
  structureScore?: number;
  healeniumRawScore?: number;
  compositeConfidence?: number;
  marginToRunnerUp?: number;
  runnerUpConfidence?: number | null;
  [key: string]: unknown;
}

export interface HealingProposal {
  id: string;
  projectId: string;
  objectId: string;
  testCaseId?: string | null;
  stepId?: string | null;
  executionId?: string | null;
  originalStrategy: string;
  originalValue: string;
  proposedStrategy: string;
  proposedValue: string;
  referenceFingerprintId?: string | null;
  confidenceScore?: number | null;
  confidenceEvidence?: ConfidenceEvidence | null;
  actionRisk?: string | null;
  status: HealingProposalStatus;
  objectRevision?: string | null;
  resolvedRevision?: string | null;
  rejectionReason?: string | null;
  supersessionReason?: string | null;
  createdBy?: string | null;
  resolvedBy?: string | null;
  createdAt: string;
  updatedAt?: string | null;
  expiresAt?: string | null;
  resolvedAt?: string | null;
  version: number;
}

export interface HealingProposalSummary {
  total: number;
  pendingApproval: number;
  gitApplied: number;
  approved: number;
  rejected: number;
  expired: number;
  superseded: number;
  affectedObjects: number;
}

export interface PagedHealingProposals {
  content: HealingProposal[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface ResolveHealingProposalPayload {
  expectedVersion?: number;
  reason?: string;
  promoteToPrimary?: boolean;
}

export interface ElementFingerprintPayload {
  fingerprintVersion?: string;
  objectId?: string;
  capturedAt?: string;
  tagName?: string;
  inputType?: string | null;
  identity?: {
    testId?: string | null;
    testIdAttr?: string | null;
    id?: string | null;
    name?: string | null;
    href?: string | null;
    stableAttributes?: Record<string, string>;
  };
  semantic?: {
    role?: string | null;
    accessibleName?: string | null;
    labelText?: string | null;
    placeholder?: string | null;
    alt?: string | null;
    title?: string | null;
    textPreview?: string | null;
  };
  structural?: {
    stableClasses?: string[];
    domDepth?: number;
    siblingCount?: number;
    ancestorChain?: Array<{
      tagName?: string;
      id?: string | null;
      testId?: string | null;
      role?: string | null;
      stableClasses?: string[];
    }>;
  };
  state?: {
    visible?: boolean;
    enabled?: boolean;
    interactive?: boolean;
    editable?: boolean;
    sensitive?: boolean;
  };
  frameContext?: {
    inIframe?: boolean;
    frameDepth?: number;
    sanitizedUrl?: string | null;
  };
  shadowContext?: {
    insideShadowRoot?: boolean;
    shadowDepth?: number;
    shadowHostChain?: Array<{
      tagName?: string;
      id?: string | null;
      testId?: string | null;
      role?: string | null;
    }>;
  };
}

export interface ElementFingerprintRecord {
  id: string;
  projectId: string;
  objectId: string;
  fingerprintVersion: string;
  status: string;
  capturedAt: string;
  fingerprint?: ElementFingerprintPayload | null;
}
