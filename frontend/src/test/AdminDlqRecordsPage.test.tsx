import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import React from 'react';
import { DlqRecordsPage } from '../pages/admin/DlqRecordsPage';
import * as adminDlqApi from '../api/adminDlq';

vi.mock('../api/adminDlq', () => ({
  fetchDlqRecords: vi.fn(),
  inspectDlqRecord: vi.fn(),
  replayDlqRecord: vi.fn(),
  discardDlqRecord: vi.fn(),
}));

describe('DlqRecordsPage (Phase 08 DLQ Replay Center)', () => {
  const mockRecords: adminDlqApi.DlqRecord[] = [
    {
      id: 'dlq-1',
      originalMessageId: 'msg-abc-123',
      exchangeName: 'openautomate.execution.control',
      routingKey: 'worker.control.w-1',
      status: 'ARCHIVED',
      failureReason: 'Connection reset by peer after 5 retries',
      payloadSha256: 'a1b2c3d4e5f6',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(adminDlqApi.fetchDlqRecords).mockResolvedValue(mockRecords);
  });

  it('renders page header and archived records', async () => {
    render(<DlqRecordsPage />);
    expect(screen.getByText('Dead-Letter Queue (DLQ) Center')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('msg-abc-123')).toBeInTheDocument();
      expect(screen.getAllByText('ARCHIVED').length).toBeGreaterThan(0);
    });
  });

  it('allows inspecting payload with privacy redaction indicator', async () => {
    vi.mocked(adminDlqApi.inspectDlqRecord).mockResolvedValue({
      id: 'dlq-1',
      originalMessageId: 'msg-abc-123',
      payloadSha256: 'a1b2c3d4e5f6',
      redactedPayload: { executionId: 'exec-1', token: '[REDACTED]' },
      status: 'ARCHIVED',
      failureReason: 'Connection reset by peer after 5 retries',
    });

    render(<DlqRecordsPage />);

    await waitFor(() => {
      expect(screen.getByText('Inspect')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Inspect'));

    await waitFor(() => {
      expect(screen.getByText('Verified Decrypted Payload')).toBeInTheDocument();
      expect(screen.getByText('Verified Authenticated')).toBeInTheDocument();
      expect(screen.getByText(/Sensitive keys have been recursively redacted/)).toBeInTheDocument();
    });
  });

  it('opens replay modal and requires mandatory reason', async () => {
    vi.mocked(adminDlqApi.replayDlqRecord).mockResolvedValue({
      id: 'dlq-1',
      status: 'REPLAY_QUEUED',
      newOutboxId: 'outbox-uuid-777',
    });

    render(<DlqRecordsPage />);

    await waitFor(() => {
      expect(screen.getByText('Replay')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Replay'));
    expect(screen.getByText('Replay Dead-Letter Message')).toBeInTheDocument();

    const textarea = screen.getByPlaceholderText(/Worker bug patched/);
    fireEvent.change(textarea, { target: { value: 'Bug fixed, network restored' } });

    fireEvent.click(screen.getByText('Confirm Replay'));

    await waitFor(() => {
      expect(adminDlqApi.replayDlqRecord).toHaveBeenCalledWith('dlq-1', 'Bug fixed, network restored');
    });
  });

  it('opens discard modal and requires mandatory reason', async () => {
    vi.mocked(adminDlqApi.discardDlqRecord).mockResolvedValue({
      id: 'dlq-1',
      status: 'DISCARDED',
    });

    render(<DlqRecordsPage />);

    await waitFor(() => {
      expect(screen.getByText('Discard')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Discard'));
    expect(screen.getByText('Discard Poison Message')).toBeInTheDocument();

    const textarea = screen.getByPlaceholderText(/Malformed schema/);
    fireEvent.change(textarea, { target: { value: 'Corrupted payload irrecoverable' } });

    fireEvent.click(screen.getByText('Confirm Discard'));

    await waitFor(() => {
      expect(adminDlqApi.discardDlqRecord).toHaveBeenCalledWith('dlq-1', 'Corrupted payload irrecoverable');
    });
  });
});
