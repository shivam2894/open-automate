import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import {
  CI_QUALITY_GAP_FINDINGS,
  CI_QUALITY_GATE_STAGES,
  GUIDE_SECTIONS,
  TEST_INFRASTRUCTURE_CATALOG,
  TEST_SUITES_CATALOG,
  TEST_TRACEABILITY_CATALOG,
  TESTING_PLAYBOOKS,
  TESTING_SURFACES,
} from '../data/architecture-guide';
import { TestingExplorerSection } from '../components/admin/architecture/testing/TestingExplorerSection';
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

describe('Stage 14C — Testing & Quality Engineering Explorer UI', () => {
  it('registers Section 16 and supports tab=testing, deep links, invalid fallback, Back/Forward, and query param preservation', async () => {
    expect(
      GUIDE_SECTIONS.some((s) => s.id === 'testing-quality-explorer' && s.status === 'available')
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
          '/admin/architecture?tab=testing&sub=suites&item=suite-backend-cross-project-idor&foo=bar',
        ]}
      >
        <Probe />
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(
        screen.getByRole('heading', { name: /OpenAutomate Testing, CI Quality Gates & Traceability/i })
      ).toBeInTheDocument();
      expect(
        screen.getByRole('heading', { name: 'CrossProjectIdorSecurityTest' })
      ).toBeInTheDocument();
    });
    expect(latestSearch).toContain('foo=bar');

    // Invalid sub falls back safely to overview
    navFn!('/admin/architecture?tab=testing&sub=nonexistent-sub&foo=bar');
    await waitFor(() => {
      expect(
        screen.getByText(/Unrecognized testing subsection in URL/i)
      ).toBeInTheDocument();
    });
    expect(latestSearch).toContain('foo=bar');

    // Navigate to ci-gates and then Back
    navFn!('/admin/architecture?tab=testing&sub=ci-gates&item=F14A-01&foo=bar');
    await waitFor(() => {
      const detail = screen.getByLabelText('Selected Quality Gate Finding Detail');
      expect(
        within(detail).getByText(/Jenkinsfile invokes unconfigured Checkstyle & SpotBugs plugins/i)
      ).toBeInTheDocument();
    });

    navFn!(-1);
    await waitFor(() => {
      expect(
        screen.getByText(/Unrecognized testing subsection in URL/i)
      ).toBeInTheDocument();
    });
  });

  it('View 1 (Overview): renders all 6 testing surfaces with distinct, non-combined metrics', () => {
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="overview"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    for (const surface of TESTING_SURFACES) {
      expect(screen.getByRole('region', { name: surface.name })).toBeInTheDocument();
    }
    expect(screen.getByText(/1581 JUnit @Test annotations/i)).toBeInTheDocument();
    expect(screen.getByText(/512 JUnit @Test annotations/i)).toBeInTheDocument();
    expect(screen.getByText(/602 Vitest it\(\)\/test\(\) calls/i)).toBeInTheDocument();
    expect(screen.getByText(/Empty Placeholder Files \(0 bytes\)/i)).toBeInTheDocument();
  });

  it('View 2 (Architecture): lazy-loads ReactFlow graph, supports node selection and accessible textual equivalent', async () => {
    const onNav = vi.fn();
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="architecture"
          onNavigateSubSection={onNav}
        />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(
        screen.getByRole('region', { name: /Interactive Test Architecture Graph/i })
      ).toBeInTheDocument();
    });
    expect(
      screen.getByRole('region', { name: /Test Architecture Textual Equivalent/i })
    ).toBeInTheDocument();

    const toggleBtn = screen.getByRole('button', { name: /Hide Textual Equivalent/i });
    fireEvent.click(toggleBtn);
    expect(
      screen.queryByRole('region', { name: /Test Architecture Textual Equivalent/i })
    ).not.toBeInTheDocument();
  });

  it('View 3 (Test Suites): renders all 24 suites, filters by search/surface, and shows detail & run command', () => {
    const onNav = vi.fn();
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="suites"
          onNavigateSubSection={onNav}
        />
      </MemoryRouter>
    );

    const list = screen.getByRole('list', { name: 'Representative Test Suites' });
    const items = within(list).getAllByRole('listitem');
    expect(items).toHaveLength(TEST_SUITES_CATALOG.length);
    expect(TEST_SUITES_CATALOG).toHaveLength(24);

    const searchInput = screen.getByPlaceholderText(/Search suite, file path, target class/i);
    fireEvent.change(searchInput, { target: { value: 'PlaywrightCrossBrowserNetworkMock' } });
    expect(within(list).getAllByRole('listitem')).toHaveLength(1);
    expect(
      screen.getByRole('heading', { name: 'PlaywrightCrossBrowserNetworkMockIntegrationTest' })
    ).toBeInTheDocument();
  });

  it('View 4 (Environments): renders all 9 infrastructure entries and scope distinction', () => {
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="environments"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    const list = screen.getByRole('list', { name: 'Test Infrastructure Components' });
    expect(within(list).getAllByRole('listitem')).toHaveLength(TEST_INFRASTRUCTURE_CATALOG.length);
    expect(TEST_INFRASTRUCTURE_CATALOG).toHaveLength(9);
    expect(screen.getByText(/Not every backend test needs every external service/i)).toBeInTheDocument();
  });

  it('View 5 (CI Gates): renders all 11 Jenkins stages in order and all 8 F14A findings', () => {
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="ci-gates"
          selectedItemId="F14A-02"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    const stageList = screen.getByRole('list', { name: 'Jenkins Pipeline Stages' });
    const findingList = screen.getByRole('list', { name: 'Quality Gate Findings' });
    expect(within(stageList).getAllByRole('listitem')).toHaveLength(11);
    expect(within(findingList).getAllByRole('listitem')).toHaveLength(8);
    expect(CI_QUALITY_GATE_STAGES).toHaveLength(11);
    expect(CI_QUALITY_GAP_FINDINGS).toHaveLength(8);

    for (const s of CI_QUALITY_GATE_STAGES) {
      expect(within(stageList).getByText(s.stageName)).toBeInTheDocument();
    }
    for (const f of CI_QUALITY_GAP_FINDINGS) {
      expect(within(findingList).getByText(f.id)).toBeInTheDocument();
    }
    expect(screen.getAllByText(/Broken \/ Unconfigured/i).length).toBeGreaterThanOrEqual(1);
  });

  it('View 6 (Traceability): renders all 15 domains with verification statuses and visible gap notes', () => {
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="traceability"
          selectedItemId="trace-14-dataset-snapshot-concurrency"
          onNavigateSubSection={vi.fn()}
        />
      </MemoryRouter>
    );

    const list = screen.getByRole('list', { name: 'Feature-to-Test Traceability Domains' });
    expect(within(list).getAllByRole('listitem')).toHaveLength(TEST_TRACEABILITY_CATALOG.length);
    expect(TEST_TRACEABILITY_CATALOG).toHaveLength(15);
    expect(screen.getByText(/Verification Gap \/ Qualification/i)).toBeInTheDocument();
    expect(
      screen.getByText(/0-byte empty placeholder files \(F14A-05\)/i)
    ).toBeInTheDocument();
  });

  it('View 7 (Playbooks) & Global Search: renders all 12 playbooks, copy command, and Cmd/Ctrl+K search', () => {
    const onNav = vi.fn();
    render(
      <MemoryRouter>
        <TestingExplorerSection
          activeSubSection="playbooks"
          onNavigateSubSection={onNav}
        />
      </MemoryRouter>
    );

    const list = screen.getByRole('list', { name: 'Testing Playbooks' });
    expect(within(list).getAllByRole('listitem')).toHaveLength(TESTING_PLAYBOOKS.length);
    expect(TESTING_PLAYBOOKS).toHaveLength(12);

    const copyButtons = screen.getAllByRole('button', { name: /Copy:/i });
    expect(copyButtons.length).toBeGreaterThanOrEqual(1);
    fireEvent.click(copyButtons[0]);

    // Global search Cmd/Ctrl+K
    fireEvent.keyDown(window, { key: 'k', ctrlKey: true });
    const globalSearch = screen.getByLabelText(/Search testing explorer/i);
    expect(document.activeElement).toBe(globalSearch);

    fireEvent.change(globalSearch, { target: { value: 'F14A-01' } });
    expect(
      screen.getByRole('region', { name: /Testing Explorer Search Results/i })
    ).toBeInTheDocument();

    fireEvent.click(
      screen.getByText(/F14A-01: Jenkinsfile invokes unconfigured Checkstyle/i)
    );
    expect(onNav).toHaveBeenCalledWith('ci-gates', 'F14A-01');
  });
});
