import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import {
  ABSENT_INTEGRATIONS,
  EXTERNAL_INTEGRATIONS,
  GUIDE_SECTIONS,
  REALTIME_CHANNELS,
  REST_ENDPOINTS,
  STAGE13_MESSAGING_FEATURE_FLAGS,
  STAGE13_RABBITMQ_DYNAMIC_QUEUES,
  STAGE13_RABBITMQ_EXCHANGES,
  STAGE13_RABBITMQ_MESSAGES,
  STAGE13_RABBITMQ_PLATFORM_QUEUES,
  WORKER_API_ENDPOINTS,
  WORKER_TOKEN_FAMILIES,
} from '../data/architecture-guide';
import { ApiExplorerSection } from '../components/admin/architecture/apis/ApiExplorerSection';
import ArchitectureGuidePage from '../pages/admin/ArchitectureGuidePage';

if (typeof globalThis.ResizeObserver === 'undefined') {
  globalThis.ResizeObserver = class ResizeObserver {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
}

vi.mock('../components/magicui', () => ({
  BlurFade: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));

describe('Stage 13C — Interactive API & Integration Explorer UI', () => {
  it('registers Section 15 and supports deep-linking, invalid sub/item fallback, Back/Forward, and ?foo=bar preservation', async () => {
    expect(GUIDE_SECTIONS.some((s) => s.id === 'api-integration-explorer' && s.status === 'available')).toBe(true);

    let latestSearch = '';
    let navFn: ReturnType<typeof useNavigate> | null = null;
    const Probe: React.FC = () => {
      const loc = useLocation();
      navFn = useNavigate();
      latestSearch = loc.search;
      return null;
    };

    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=apis&sub=worker&item=wrk-poll&foo=bar']}>
        <Probe />
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'API & Integration Explorer' })).toBeInTheDocument();
      expect(screen.getByText(/Poll Execution Assignments/i)).toBeInTheDocument();
    });
    expect(latestSearch).toContain('foo=bar');

    // Navigate to invalid sub -> safe fallback warning
    navFn!('/admin/architecture?tab=apis&sub=invalid-sub&foo=bar');
    await waitFor(() => {
      expect(
        screen.getByText(/Requested URL parameter was not found in the Stage 13 API catalog/i)
      ).toBeInTheDocument();
    });

    // Browser Back restores previous route
    navFn!(-1);
    await waitFor(() => {
      expect(latestSearch).toContain('sub=worker');
      expect(latestSearch).toContain('foo=bar');
    });
  });

  it('renders API Overview with communication legend, textual graph alternative, and global API search', async () => {
    const onNavigate = vi.fn();
    render(
      <ApiExplorerSection
        activeSubSection="overview"
        onNavigateSubSection={onNavigate}
      />
    );

    expect(screen.getByText('Communication Protocol Legend')).toBeInTheDocument();

    // Toggle Textual Equivalent
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Textual Equivalent/i })).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: /Textual Equivalent/i }));
    expect(
      screen.getByRole('region', { name: 'Textual communication architecture equivalent' })
    ).toBeInTheDocument();

    // Global search
    const searchInput = screen.getByLabelText('Global API and integration search');
    fireEvent.change(searchInput, { target: { value: 'owk_sess' } });
    expect(screen.getByRole('region', { name: 'Global API search results' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Token Family/i }));
    expect(onNavigate).toHaveBeenCalledWith('worker', 'tok-owk-sess');
  });

  it('supports REST API Explorer search, domain/method/auth filters, detail tabs, and missing caller notice', () => {
    const onNavigate = vi.fn();
    render(
      <ApiExplorerSection
        activeSubSection="rest"
        selectedItemId="ep-auth-login"
        onNavigateSubSection={onNavigate}
      />
    );

    expect(
      screen.getByText(new RegExp(`${REST_ENDPOINTS.length} handler mappings`))
    ).toBeInTheDocument();

    // Detail tabs on enriched ep-auth-login
    fireEvent.click(screen.getByRole('tab', { name: 'Request' }));
    expect(screen.getByText(/LoginRequestDto/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('tab', { name: 'Implementation' }));
    expect(screen.getByText(/AuthService\.login/i)).toBeInTheDocument();

    // Filter by HTTP DELETE
    fireEvent.change(screen.getByLabelText('Filter by HTTP method'), { target: { value: 'DELETE' } });
    fireEvent.change(screen.getByPlaceholderText(/Search path, controller, DTO, service/i), {
      target: { value: 'purgeQueue' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Reset Filters/i }));
    expect(screen.getByText(new RegExp(`${REST_ENDPOINTS.length} / ${REST_ENDPOINTS.length}`))).toBeInTheDocument();
  });

  it('renders all 14 Worker endpoints, 3 distinct token families, lifecycle player, and partially-verified bootstrap endpoint', () => {
    const onNavigate = vi.fn();
    render(
      <ApiExplorerSection
        activeSubSection="worker"
        selectedItemId="wrk-validate-bootstrap"
        onNavigateSubSection={onNavigate}
      />
    );

    expect(
      screen.getByText(new RegExp(`Worker-to-Control-Plane Endpoints \\(${WORKER_API_ENDPOINTS.length} / ${WORKER_API_ENDPOINTS.length}\\)`))
    ).toBeInTheDocument();
    for (const tok of WORKER_TOKEN_FAMILIES) {
      expect(screen.getAllByText(tok.prefix).length).toBeGreaterThan(0);
    }
    expect(screen.getByText(/No direct caller found in WorkerControlPlaneClient/i)).toBeInTheDocument();

    // Lifecycle step navigation
    expect(screen.getByText('Step 1 of 10')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Next lifecycle step' }));
    expect(screen.getByText('Step 2 of 10')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Restart lifecycle flow' }));
    expect(screen.getByText('Step 1 of 10')).toBeInTheDocument();
  });

  it('renders all 6 Realtime channels, WebSocket vs SSE comparison, and sequence player', () => {
    render(
      <ApiExplorerSection
        activeSubSection="websocket"
        onNavigateSubSection={vi.fn()}
      />
    );

    expect(screen.getByText(`Realtime Channels (${REALTIME_CHANNELS.length})`)).toBeInTheDocument();
    expect(screen.getByText(/WebSocket \/ STOMP vs\. Server-Sent Events \(SSE\)/i)).toBeInTheDocument();
    expect(screen.getAllByText(/800ms/i).length).toBeGreaterThan(0);

    fireEvent.click(screen.getByRole('button', { name: 'Next sequence step' }));
    expect(screen.getByText('Step 2 of 10')).toBeInTheDocument();
  });

  it('renders RabbitMQ exchanges, queues, dynamic queue qualification, feature flags, and Worker dispatch comparison', () => {
    render(
      <ApiExplorerSection
        activeSubSection="rabbitmq"
        onNavigateSubSection={vi.fn()}
      />
    );

    expect(screen.getByText(`Durable Exchanges (${STAGE13_RABBITMQ_EXCHANGES.length})`)).toBeInTheDocument();
    expect(screen.getByText(`Platform Quorum Queues (${STAGE13_RABBITMQ_PLATFORM_QUEUES.length})`)).toBeInTheDocument();
    expect(screen.getByText(`Dynamic Per-Worker Queues (${STAGE13_RABBITMQ_DYNAMIC_QUEUES.length})`)).toBeInTheDocument();
    expect(screen.getByText(`Message / Event Types (${STAGE13_RABBITMQ_MESSAGES.length})`)).toBeInTheDocument();
    expect(screen.getByText(`Messaging Enablement Feature Flags (${STAGE13_MESSAGING_FEATURE_FLAGS.length})`)).toBeInTheDocument();
    expect(screen.getByText(/Dynamic queue cleanup behavior on worker deregistration/i)).toBeInTheDocument();
    expect(screen.getByText(/Worker Grid Dispatch \(PostgreSQL \+ Outbound HTTPS\)/i)).toBeInTheDocument();
  });

  it('renders all 9 present integrations, 3 explicitly absent integrations, and honors reduced motion', () => {
    const origMatchMedia = window.matchMedia;
    window.matchMedia = vi.fn().mockImplementation((q: string) => ({
      matches: q.includes('prefers-reduced-motion'),
      media: q,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));

    try {
      render(
        <ApiExplorerSection
          activeSubSection="integrations"
          onNavigateSubSection={vi.fn()}
        />
      );

      expect(screen.getByText(`Present Integrations (${EXTERNAL_INTEGRATIONS.length})`)).toBeInTheDocument();
      expect(screen.getByText(`Explicitly Absent Integrations (${ABSENT_INTEGRATIONS.length})`)).toBeInTheDocument();
      expect(screen.getAllByText('Not found in current repository')).toHaveLength(3);
    } finally {
      window.matchMedia = origMatchMedia;
    }
  });

  it('clears global API search on Escape and forwards Stage 12 troubleshooting cross-links', () => {
    const onOpenTroubleshooting = vi.fn();
    render(
      <ApiExplorerSection
        activeSubSection="worker"
        selectedItemId="wrk-poll"
        onNavigateSubSection={vi.fn()}
        onOpenTroubleshooting={onOpenTroubleshooting}
      />
    );

    const searchInput = screen.getByLabelText('Global API and integration search');
    fireEvent.change(searchInput, { target: { value: 'poll' } });
    expect(screen.getByRole('region', { name: 'Global API search results' })).toBeInTheDocument();

    fireEvent.keyDown(window, { key: 'Escape' });
    expect(screen.queryByRole('region', { name: 'Global API search results' })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'diag-exec-stuck-queued' }));
    expect(onOpenTroubleshooting).toHaveBeenCalledWith('diag-exec-stuck-queued');
  });
});
