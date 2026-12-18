import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SelfHealingSection } from '../components/healing/SelfHealingSection';
import { ObjectRepositorySection } from '../components/objects/ObjectRepositorySection';
import * as healingApi from '../api/healing';
import { api } from '../api/client';
import { HealingProposal, HealingProposalSummary } from '../types/healing';

vi.mock('../api/healing');
vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>();
  return {
    ...actual,
    api: {
      ...actual.api,
      listObjects: vi.fn(),
    },
  };
});

const mockSummary: HealingProposalSummary = {
  total: 4,
  pendingApproval: 2,
  gitApplied: 0,
  approved: 1,
  rejected: 1,
  expired: 0,
  superseded: 0,
  affectedObjects: 2,
};

const pendingProposal: HealingProposal = {
  id: 'prop-1',
  projectId: 'proj-1',
  objectId: 'obj-1',
  testCaseId: 'tc-checkout',
  stepId: 'step-3',
  executionId: 'exec-99',
  originalStrategy: 'CSS',
  originalValue: '#old-submit',
  proposedStrategy: 'TEST_ID',
  proposedValue: 'checkout-submit',
  referenceFingerprintId: 'fp-1',
  confidenceScore: 0.92,
  confidenceEvidence: {
    identityScore: 0.95,
    semanticScore: 0.96,
    elementTypeScore: 1.0,
    structureScore: 0.78,
    healeniumRawScore: 0.81,
    compositeConfidence: 0.92,
    marginToRunnerUp: 0.34,
  },
  actionRisk: 'MEDIUM',
  status: 'PENDING_APPROVAL',
  objectRevision: 'rev-100',
  createdAt: '2026-12-19T01:00:00Z',
  expiresAt: '2027-01-18T01:00:00Z',
  version: 0,
};

const highRiskProposal: HealingProposal = {
  ...pendingProposal,
  id: 'prop-2',
  objectId: 'obj-2',
  originalValue: '#old-delete',
  proposedValue: 'delete-account-btn',
  actionRisk: 'HIGH',
  confidenceScore: 0.88,
  version: 1,
};

describe('Phase 5E Self-Healing Review UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listObjects).mockResolvedValue([
      {
        id: 'obj-1',
        name: 'Checkout Submit Button',
        description: 'Primary checkout CTA',
        category: 'Checkout',
        primaryStrategy: 'CSS',
        primaryValue: '#old-submit',
        locatorCount: 1,
      },
      {
        id: 'obj-2',
        name: 'Delete Account Button',
        description: 'Account deletion',
        category: 'Settings',
        primaryStrategy: 'CSS',
        primaryValue: '#old-delete',
        locatorCount: 1,
      },
    ]);
    vi.mocked(healingApi.fetchHealingSummary).mockResolvedValue(mockSummary);
    vi.mocked(healingApi.fetchHealingProposals).mockResolvedValue({
      content: [pendingProposal, highRiskProposal],
      totalElements: 2,
      totalPages: 1,
      number: 0,
      size: 20,
    });
    vi.mocked(healingApi.fetchFingerprintById).mockResolvedValue({
      id: 'fp-1',
      projectId: 'proj-1',
      objectId: 'obj-1',
      fingerprintVersion: '1.0',
      status: 'ACTIVE',
      capturedAt: '2026-12-19T00:00:00Z',
      fingerprint: {
        tagName: 'button',
        semantic: { role: 'button', accessibleName: 'Continue Order' },
        structural: {
          domDepth: 4,
          ancestorChain: [{ tagName: 'form', id: 'checkout' }],
        },
        state: { visible: true, enabled: true },
        frameContext: { inIframe: false, frameDepth: 0 },
        shadowContext: { insideShadowRoot: false, shadowDepth: 0 },
      },
    });
  });

  it('renders summary metrics, proposal list, detail comparison, confidence & safety evidence', async () => {
    render(<SelfHealingSection projectId="proj-1" canWrite={true} />);

    expect(await screen.findByText('Self-Healing Proposal Review')).toBeInTheDocument();
    expect(screen.getByText('Pending (2)')).toBeInTheDocument();
    expect(screen.getAllByText('Checkout Submit Button').length).toBeGreaterThan(0);
    expect(screen.getAllByText('#old-submit').length).toBeGreaterThan(0);
    expect(screen.getByText('checkout-submit')).toBeInTheDocument();
    expect(screen.getAllByText('92.0%').length).toBeGreaterThan(0);
    expect(await screen.findByText('Continue Order')).toBeInTheDocument();
    expect(screen.getByText('Candidate Uniqueness & Margin')).toBeInTheDocument();
  });

  it('approves a proposal through explicit confirmation dialog with expectedVersion', async () => {
    vi.mocked(healingApi.approveHealingProposal).mockResolvedValue({
      ...pendingProposal,
      status: 'APPROVED',
      resolvedRevision: 'rev-101',
      version: 1,
    });

    const onObjectUpdated = vi.fn();
    render(
      <SelfHealingSection
        projectId="proj-1"
        canWrite={true}
        onObjectUpdated={onObjectUpdated}
      />,
    );

    const approveBtn = await screen.findByRole('button', { name: 'Approve' });
    fireEvent.click(approveBtn);

    expect(await screen.findByText('Approve Self-Healing Proposal')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Confirm Approval' }));

    await waitFor(() => {
      expect(healingApi.approveHealingProposal).toHaveBeenCalledWith('proj-1', 'prop-1', {
        expectedVersion: 0,
        promoteToPrimary: true,
        reason: undefined,
      });
    });
    expect(onObjectUpdated).toHaveBeenCalled();
  });

  it('displays HIGH-risk warning in approval dialog and handles stale 409 conflicts', async () => {
    vi.mocked(healingApi.approveHealingProposal).mockRejectedValue(
      new Error('Stale TestObject: original locator no longer matches canonical object'),
    );

    render(<SelfHealingSection projectId="proj-1" canWrite={true} />);
    await screen.findByText('Self-Healing Proposal Review');

    // Select HIGH-risk proposal
    fireEvent.click(screen.getByText('Delete Account Button'));
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }));

    expect(await screen.findByText('HIGH-RISK ACTION WARNING')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Confirm Approval' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(/Stale TestObject/i);
  });

  it('rejects a proposal with optional reason and preserves audit trail', async () => {
    vi.mocked(healingApi.rejectHealingProposal).mockResolvedValue({
      ...pendingProposal,
      status: 'REJECTED',
      rejectionReason: 'Wrong target button',
      version: 1,
    });

    render(<SelfHealingSection projectId="proj-1" canWrite={true} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Reject' }));

    const textarea = await screen.findByLabelText(/Rejection reason/i);
    fireEvent.change(textarea, { target: { value: 'Wrong target button' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm Rejection' }));

    await waitFor(() => {
      expect(healingApi.rejectHealingProposal).toHaveBeenCalledWith('proj-1', 'prop-1', {
        expectedVersion: 0,
        reason: 'Wrong target button',
      });
    });
  });

  it('disables approve/reject buttons when user lacks OBJECT_WRITE permission', async () => {
    render(<SelfHealingSection projectId="proj-1" canWrite={false} />);
    const approveBtn = await screen.findByRole('button', { name: 'Approve' });
    const rejectBtn = screen.getByRole('button', { name: 'Reject' });
    expect(approveBtn).toBeDisabled();
    expect(rejectBtn).toBeDisabled();
    expect(screen.getByText(/Read-only access:/i)).toBeInTheDocument();
  });

  it('shows empty and recoverable error states cleanly', async () => {
    vi.mocked(healingApi.fetchHealingProposals).mockRejectedValueOnce(new Error('Network down'));
    render(<SelfHealingSection projectId="proj-1" canWrite={true} />);
    expect(await screen.findByRole('alert')).toBeInTheDocument();

    vi.mocked(healingApi.fetchHealingProposals).mockResolvedValueOnce({
      content: [],
      totalElements: 0,
      totalPages: 0,
      number: 0,
      size: 20,
    });
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    expect(await screen.findByText('No healing proposals match')).toBeInTheDocument();
  });

  it('shows Pending Heal indicator in ObjectRepositorySection and navigates to healing', async () => {
    const onOpenHealing = vi.fn();
    render(
      <ObjectRepositorySection
        projectId="proj-1"
        onOpenHealingForObject={onOpenHealing}
      />,
    );

    const badges = await screen.findAllByText('Pending Heal');
    expect(badges.length).toBeGreaterThan(0);
    fireEvent.click(badges[0]);
    expect(onOpenHealing).toHaveBeenCalled();
  });
});
