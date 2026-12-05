import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import {
  GUIDE_SECTIONS,
  LOAD_TEST_SCRIPTS,
  PERFORMANCE_ALERT_RULES,
  PERFORMANCE_COMPONENTS,
  PERFORMANCE_DASHBOARDS,
  PERFORMANCE_FAILURE_SCENARIOS,
  PERFORMANCE_METRICS,
  PERFORMANCE_PLAYBOOKS,
  PROMETHEUS_SCRAPE_JOBS,
  SCALABILITY_DIMENSIONS,
  STAGE15_FINDINGS,
} from '../data/architecture-guide';
import { PerformanceExplorerSection } from '../components/admin/architecture/performance/PerformanceExplorerSection';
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

describe('Stage 15C — Performance, Load Testing & Scalability Explorer UI', () => {
  it('registers Section 17 and supports tab=performance, deep links, invalid fallback, Back/Forward, and query param preservation', async () => {
    expect(
      GUIDE_SECTIONS.some(
        (s) => s.id === 'performance-scalability-explorer' && s.status === 'available'
      )
    ).toBe(true);

    let latestSearch = '';
    let navFn: ReturnType<typeof useNavigate> | null = null;
    const Probe: React.FC = () => {
      const loc = useLocation();
      navFn = useNavigate();
      latestSearch = loc.search;
      return null;
    };

    render(
      <MemoryRouter
        initialEntries={[
          '/admin/architecture?tab=performance&sub=load-tests&item=perf-scenario-b&foo=bar',
        ]}
      >
        <Probe />
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(
        screen.getByRole('heading', {
          name: /OpenAutomate Performance Architecture, Load Scripts & Capacity Model/i,
        })
      ).toBeInTheDocument();
      expect(
        screen.getByRole('heading', { name: /Scenario B — Grid Dispatch Burst/i })
      ).toBeInTheDocument();
    });
    expect(latestSearch).toContain('foo=bar');

    // Invalid sub falls back safely
    navFn!('/admin/architecture?tab=performance&sub=bogus-sub&foo=bar');
    await waitFor(() => {
      expect(
        screen.getByText(/Unrecognized performance subsection in URL/i)
      ).toBeInTheDocument();
    });
    expect(latestSearch).toContain('foo=bar');

    // Navigate to scalability item and Back
    navFn!('/admin/architecture?tab=performance&sub=scalability&item=scale-grid-workers&foo=bar');
    await waitFor(() => {
      expect(
        screen.getByRole('heading', { name: 'Grid Worker Fleet' })
      ).toBeInTheDocument();
    });

    navFn!(-1);
    await waitFor(() => {
      expect(
        screen.getByText(/Unrecognized performance subsection in URL/i)
      ).toBeInTheDocument();
    });
  });

  it('View 1 (Overview): renders all 7 architecture areas, 6 Stage 15A findings, and unknown-capacity disclosures', () => {
    render(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="overview"
          selectedItemId="F15A-02"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    for (const comp of PERFORMANCE_COMPONENTS) {
      expect(screen.getByText(comp.name)).toBeInTheDocument();
    }

    const findingsList = screen.getByRole('list', { name: 'Stage 15A Findings' });
    expect(within(findingsList).getAllByRole('listitem')).toHaveLength(6);
    for (const f of STAGE15_FINDINGS) {
      expect(within(findingsList).getByText(f.id)).toBeInTheDocument();
    }
    const findingDetail = screen.getByLabelText('Selected Stage 15A Finding Detail');
    expect(
      within(findingDetail).getByText(/API-token fallback in auth.js/i)
    ).toBeInTheDocument();
    expect(screen.getByText(/0 retained benchmark results/i)).toBeInTheDocument();
  });

  it('View 2 (Architecture): lazy-loads ReactFlow graph, supports node selection and accessible textual equivalent', async () => {
    render(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="architecture"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(
        screen.getByRole('region', { name: /Interactive Performance Architecture Graph/i })
      ).toBeInTheDocument();
    });
    expect(
      screen.getByRole('region', { name: /Performance Architecture Textual Equivalent/i })
    ).toBeInTheDocument();

    const toggleBtn = screen.getByRole('button', { name: /Hide Textual Equivalent/i });
    fireEvent.click(toggleBtn);
    expect(
      screen.queryByRole('region', { name: /Performance Architecture Textual Equivalent/i })
    ).not.toBeInTheDocument();
  });

  it('View 3 (Load Tests): renders all 5 scripts as script-exists-not-executed with 0 retained runs and no Execute button', () => {
    render(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="load-tests"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    const list = screen.getByRole('list', { name: 'Load Test and Preflight Scripts' });
    expect(within(list).getAllByRole('listitem')).toHaveLength(5);
    expect(LOAD_TEST_SCRIPTS).toHaveLength(5);
    expect(screen.getAllByText('script-exists-not-executed').length).toBeGreaterThanOrEqual(5);
    expect(screen.queryByRole('button', { name: /Execute|Run Load Test/i })).not.toBeInTheDocument();
  });

  it('View 4 (Metrics & Observability): renders 42 metrics, 8 scrape jobs, 14 dashboards, and 20 alerts (13 perf)', () => {
    render(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="metrics"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    const metricsList = screen.getByRole('list', { name: 'Custom Java Micrometer Metrics' });
    expect(within(metricsList).getAllByRole('listitem')).toHaveLength(42);

    // Worker metric must show scraped: no
    const scrapeSelect = screen.getByLabelText('Filter by scrape status');
    fireEvent.change(scrapeSelect, { target: { value: 'not-scraped' } });
    expect(within(metricsList).getAllByRole('listitem')).toHaveLength(1);
    expect(
      within(metricsList).getByText('openautomate_worker_telemetry_drops_total')
    ).toBeInTheDocument();

    // Switch to Scrape Jobs tab
    fireEvent.click(screen.getByRole('tab', { name: /Scrape Jobs \(8\)/i }));
    expect(
      within(screen.getByRole('list', { name: 'Prometheus Scrape Jobs' })).getAllByRole('listitem')
    ).toHaveLength(PROMETHEUS_SCRAPE_JOBS.length);

    // Switch to Dashboards tab
    fireEvent.click(screen.getByRole('tab', { name: /Grafana Dashboards \(14\)/i }));
    expect(
      within(screen.getByRole('list', { name: 'Grafana Dashboards' })).getAllByRole('listitem')
    ).toHaveLength(PERFORMANCE_DASHBOARDS.length);

    // Switch to Alerts tab & verify 13 performance vs 7 other
    fireEvent.click(screen.getByRole('tab', { name: /Alert Rules \(13 perf \/ 20 total\)/i }));
    const alertsList = screen.getByRole('list', { name: 'Prometheus Alert Rules' });
    expect(within(alertsList).getAllByRole('listitem')).toHaveLength(PERFORMANCE_ALERT_RULES.length);
    fireEvent.click(screen.getByRole('button', { name: /Performance & Capacity \(13\)/i }));
    expect(within(alertsList).getAllByRole('listitem')).toHaveLength(13);
  });

  it('View 5 (Scalability): renders all 6 scalability dimensions and explicit unknown capacities', () => {
    render(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="scalability"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    const list = screen.getByRole('list', { name: 'Scalability Dimensions' });
    expect(within(list).getAllByRole('listitem')).toHaveLength(SCALABILITY_DIMENSIONS.length);
    expect(screen.getByText(/Explicit Unknown Capacities/i)).toBeInTheDocument();
  });

  it('View 6 (Troubleshooting) & View 7 (Playbooks) + Cmd/Ctrl+K Search', () => {
    const onNav = vi.fn();
    const { rerender } = render(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="troubleshooting"
          onNavigateSubSection={onNav}
        />
      </MemoryRouter>
    );

    const scList = screen.getByRole('list', { name: 'Performance Failure Scenarios' });
    expect(within(scList).getAllByRole('listitem')).toHaveLength(
      PERFORMANCE_FAILURE_SCENARIOS.length
    );
    expect(screen.getByText(/Guided Diagnostic Step 1 of 2/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /^Next$/i }));
    expect(screen.getByText(/Guided Diagnostic Step 2 of 2/i)).toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <PerformanceExplorerSection
          activeSubSection="playbooks"
          onNavigateSubSection={onNav}
        />
      </MemoryRouter>
    );

    const pbList = screen.getByRole('list', { name: 'Performance Playbooks' });
    expect(within(pbList).getAllByRole('listitem')).toHaveLength(PERFORMANCE_PLAYBOOKS.length);
    const copyBtns = screen.getAllByRole('button', { name: /Copy:/i });
    fireEvent.click(copyBtns[0]);

    // Global search Ctrl+K
    fireEvent.keyDown(window, { key: 'k', ctrlKey: true });
    const searchInput = screen.getByLabelText(/Search performance explorer/i);
    expect(document.activeElement).toBe(searchInput);
    fireEvent.change(searchInput, { target: { value: 'F15A-01' } });
    fireEvent.click(screen.getByText(/F15A-01: External default host/i));
    expect(onNav).toHaveBeenCalledWith('overview', 'F15A-01');
  });
});
