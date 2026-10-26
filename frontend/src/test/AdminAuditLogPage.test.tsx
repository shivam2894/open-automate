import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { AdminAuditLogPage } from '../pages/AdminAuditLogPage';
import { api } from '../api/client';
import { AuditPageResponse, SecurityAuditEvent } from '../types';

vi.mock('../api/client', () => ({
  api: {
    queryAuditEvents: vi.fn(),
    exportAuditEventsCsv: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number) {
      super(message);
      this.status = status;
    }
  },
}));

const mockAuditEvents: SecurityAuditEvent[] = [
  {
    id: 'ev-1111-1111-1111',
    eventType: 'LOGIN_SUCCESS',
    userId: 'usr-1111-1111-1111',
    userEmail: 'alice@openautomate.local',
    ipAddress: '192.168.1.10',
    userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)',
    projectId: null,
    serviceAccountId: null,
    details: '{"loginType":"PASSWORD","mfa":false}',
    createdAt: '2026-10-26T12:00:00Z',
  },
  {
    id: 'ev-2222-2222-2222',
    eventType: 'PROJECT_CREATED',
    userId: 'usr-2222-2222-2222',
    userEmail: 'bob@openautomate.local',
    ipAddress: '10.0.0.5',
    userAgent: 'curl/7.68.0',
    projectId: 'proj-ecommerce',
    serviceAccountId: null,
    details: '{"projectName":"E-Commerce Portal","type":"WEB"}',
    createdAt: '2026-10-26T11:30:00Z',
  },
  {
    id: 'ev-3333-3333-3333',
    eventType: 'AUTHENTICATION_FAILURE',
    userId: null,
    userEmail: 'attacker@unknown.domain',
    ipAddress: '203.0.113.45',
    userAgent: 'Python/3.9 requests',
    projectId: null,
    serviceAccountId: null,
    details: '{"reason":"BadCredentials"}',
    createdAt: '2026-10-26T10:15:00Z',
  },
];

const mockPageResponse: AuditPageResponse = {
  content: mockAuditEvents,
  page: 0,
  size: 25,
  totalElements: 3,
  totalPages: 1,
  last: true,
};

describe('AdminAuditLogPage (Milestone 12 Phase 2)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.queryAuditEvents).mockResolvedValue(mockPageResponse);
  });

  it('renders page header, search filters, and audit table', async () => {
    render(<AdminAuditLogPage />);

    expect(screen.getByText('Audit Log Explorer')).toBeInTheDocument();
    expect(screen.getByText(/Immutable platform audit trail/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getAllByText('LOGIN_SUCCESS').length).toBeGreaterThan(0);
      expect(screen.getAllByText('PROJECT_CREATED').length).toBeGreaterThan(0);
      expect(screen.getAllByText('AUTHENTICATION_FAILURE').length).toBeGreaterThan(0);
      expect(screen.getByText('alice@openautomate.local')).toBeInTheDocument();
      expect(screen.getByText('bob@openautomate.local')).toBeInTheDocument();
      expect(screen.getByText('proj-ecommerce')).toBeInTheDocument();
    });
  });

  it('renders empty state when no audit records match', async () => {
    vi.mocked(api.queryAuditEvents).mockResolvedValue({
      content: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
      last: true,
    });

    render(<AdminAuditLogPage />);

    await waitFor(() => {
      expect(screen.getByText('No Audit Events Found')).toBeInTheDocument();
    });
  });

  it('validates invalid date range before submitting query', async () => {
    render(<AdminAuditLogPage />);

    const fromInput = screen.getByLabelText(/Start Timestamp/i);
    const toInput = screen.getByLabelText(/End Timestamp/i);
    const applyBtn = screen.getByRole('button', { name: /Apply Filters/i });

    // Set from later than to
    fireEvent.change(fromInput, { target: { value: '2026-10-26T15:00' } });
    fireEvent.change(toInput, { target: { value: '2026-10-26T10:00' } });

    fireEvent.click(applyBtn);

    await waitFor(() => {
      expect(screen.getByText(/Start date must be before or equal to End date/i)).toBeInTheDocument();
      expect(api.queryAuditEvents).toHaveBeenCalledTimes(1); // Only initial load, not the invalid filter
    });
  });

  it('applies filters and resets filters', async () => {
    render(<AdminAuditLogPage />);

    const actorInput = screen.getByLabelText(/Actor/i);
    const eventTypeSelect = screen.getByLabelText(/Event Type/i);
    const projectInput = screen.getByLabelText(/Project ID/i);
    const applyBtn = screen.getByRole('button', { name: /Apply Filters/i });

    fireEvent.change(actorInput, { target: { value: 'alice' } });
    fireEvent.change(eventTypeSelect, { target: { value: 'LOGIN_SUCCESS' } });
    fireEvent.change(projectInput, { target: { value: 'proj-alpha' } });

    fireEvent.click(applyBtn);

    await waitFor(() => {
      expect(api.queryAuditEvents).toHaveBeenCalledWith({
        actor: 'alice',
        eventType: 'LOGIN_SUCCESS',
        projectId: 'proj-alpha',
        page: 0,
        size: 25,
      });
    });

    // Reset filters
    const resetBtn = screen.getByRole('button', { name: /Reset Filters/i });
    fireEvent.click(resetBtn);

    await waitFor(() => {
      expect(api.queryAuditEvents).toHaveBeenCalledWith({
        page: 0,
        size: 25,
      });
    });
  });

  it('opens details drawer displaying formatted JSON payload and copies to clipboard', async () => {
    const writeTextMock = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, {
      clipboard: {
        writeText: writeTextMock,
      },
    });

    render(<AdminAuditLogPage />);

    await waitFor(() => {
      expect(screen.getAllByText('LOGIN_SUCCESS').length).toBeGreaterThan(0);
    });

    // Click Details button on first row
    const detailButtons = screen.getAllByRole('button', { name: /Details/i });
    fireEvent.click(detailButtons[0]);

    // Modal is open
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Audit Event Detail/i })).toBeInTheDocument();
      expect(screen.getByText(/Payload Details \(JSONB\)/i)).toBeInTheDocument();
      expect(screen.getByText(/"loginType": "PASSWORD"/i)).toBeInTheDocument();
    });

    // Click Copy JSON
    const copyBtn = screen.getByRole('button', { name: /Copy JSON/i });
    fireEvent.click(copyBtn);

    await waitFor(() => {
      expect(writeTextMock).toHaveBeenCalled();
      expect(screen.getByText('Copied!')).toBeInTheDocument();
    });

    // Close modal
    const closeBtn = screen.getByRole('button', { name: /Close Dialog/i });
    fireEvent.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByRole('heading', { name: /Audit Event Detail/i })).not.toBeInTheDocument();
    });
  });

  it('triggers CSV export download with applied filters', async () => {
    const mockBlob = new Blob(['id,timestamp,event_type\n1,2026-10-26,LOGIN'], { type: 'text/csv' });
    vi.mocked(api.exportAuditEventsCsv).mockResolvedValue(mockBlob);

    // Mock createObjectURL & revokeObjectURL
    const createObjectURLMock = vi.fn().mockReturnValue('blob:mock-url');
    const revokeObjectURLMock = vi.fn();
    window.URL.createObjectURL = createObjectURLMock;
    window.URL.revokeObjectURL = revokeObjectURLMock;

    render(<AdminAuditLogPage />);

    await waitFor(() => {
      expect(screen.getAllByText('LOGIN_SUCCESS').length).toBeGreaterThan(0);
    });

    const exportBtn = screen.getByRole('button', { name: /Export CSV/i });
    fireEvent.click(exportBtn);

    await waitFor(() => {
      expect(api.exportAuditEventsCsv).toHaveBeenCalledWith({});
      expect(createObjectURLMock).toHaveBeenCalledWith(mockBlob);
      expect(revokeObjectURLMock).toHaveBeenCalledWith('blob:mock-url');
      expect(screen.getByText(/Audit log CSV exported successfully/i)).toBeInTheDocument();
    });
  });

  it('renders error banner when loading audit events fails', async () => {
    vi.mocked(api.queryAuditEvents).mockRejectedValue(new Error('Internal server error'));

    render(<AdminAuditLogPage />);

    await waitFor(() => {
      expect(screen.getByText('Internal server error')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Retry/i })).toBeInTheDocument();
    });
  });
});
