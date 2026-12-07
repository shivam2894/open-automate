import React from 'react';
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import {
  FRONTEND_DIAGRAMS,
  FRONTEND_WORKFLOW_PLAYBOOKS,
  GUIDE_SECTIONS,
  STAGE16_FINDINGS,
} from '../data/architecture-guide';
import { FrontendExplorerSection } from '../components/admin/architecture/frontend/FrontendExplorerSection';
import { FrontendArchitectureGraph } from '../components/admin/architecture/frontend/FrontendArchitectureGraph';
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

describe('Stage 16C — Frontend Architecture & Engineering Explorer UI', () => {
  it('registers Section 17 in GUIDE_SECTIONS and supports ?tab=frontend deep-linking, Back/Forward, query preservation, and fallbacks', async () => {
    expect(
      GUIDE_SECTIONS.some((s) => s.id === 'frontend-architecture-explorer' && s.status === 'available')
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
      <MemoryRouter initialEntries={['/admin/architecture?tab=frontend&sub=workflows&item=wf-07-connect-realtime&foo=bar']}>
        <Probe />
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('frontend-architecture-section')).toBeInTheDocument();
      expect(screen.getByTestId('frontend-workflows-view')).toBeInTheDocument();
      expect(screen.getByText(/Workflow 7 of 16/i)).toBeInTheDocument();
    });
    expect(latestSearch).toContain('foo=bar');

    // Invalid sub fallback
    navFn!('/admin/architecture?tab=frontend&sub=nonexistent-sub&foo=bar');
    await waitFor(() => {
      expect(
        screen.getByText(/Requested frontend subsection was not found; showing Overview fallback/i)
      ).toBeInTheDocument();
      expect(screen.getByTestId('frontend-overview-view')).toBeInTheDocument();
    });

    // Invalid item fallback
    navFn!('/admin/architecture?tab=frontend&sub=workflows&item=bogus-item&foo=bar');
    await waitFor(() => {
      expect(
        screen.getByText(/Requested item "bogus-item" was not found in Stage 16 metadata/i)
      ).toBeInTheDocument();
    });

    // Browser Back restores previous route
    navFn!(-1);
    await waitFor(() => {
      expect(latestSearch).toContain('sub=nonexistent-sub');
      expect(latestSearch).toContain('foo=bar');
    });
  });

  it('renders all 8 Frontend Explorer views and preserves reconciled route counts, AccessLens absence, and 12 findings', async () => {
    const onOpenStage = vi.fn();
    const { rerender } = render(
      <FrontendExplorerSection
        activeSubSection="overview"
        onNavigateSubSection={vi.fn()}
        onOpenStage={onOpenStage}
      />
    );

    expect(screen.getByTestId('frontend-overview-view')).toBeInTheDocument();
    expect(screen.getByText(/NOT FOUND IN CURRENT REPOSITORY/i)).toBeInTheDocument();

    rerender(
      <FrontendExplorerSection activeSubSection="bootstrap-routing" onNavigateSubSection={vi.fn()} />
    );
    expect(screen.getByTestId('frontend-bootstrap-routing-view')).toBeInTheDocument();
    expect(screen.getByText(/25 JSX <Route> = 4 wrappers \+ 21 leaf/i)).toBeInTheDocument();

    rerender(
      <FrontendExplorerSection
        activeSubSection="security-api"
        onNavigateSubSection={vi.fn()}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByTestId('frontend-security-api-view')).toBeInTheDocument();
    expect(screen.getByText(/Frontend Route Guards Are UX-Only/i)).toBeInTheDocument();

    rerender(
      <FrontendExplorerSection
        activeSubSection="state-data"
        onNavigateSubSection={vi.fn()}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByTestId('frontend-state-view')).toBeInTheDocument();
    expect(screen.getByText(/No Redux, Zustand, or React Query/i)).toBeInTheDocument();

    rerender(
      <FrontendExplorerSection activeSubSection="components-design" onNavigateSubSection={vi.fn()} />
    );
    expect(screen.getByTestId('frontend-components-design-view')).toBeInTheDocument();

    rerender(
      <FrontendExplorerSection
        activeSubSection="realtime-resilience"
        onNavigateSubSection={vi.fn()}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByTestId('frontend-realtime-resilience-view')).toBeInTheDocument();
    for (const f of STAGE16_FINDINGS) {
      expect(screen.getByText(f.id)).toBeInTheDocument();
    }

    rerender(
      <FrontendExplorerSection
        activeSubSection="testing-build"
        onNavigateSubSection={vi.fn()}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByTestId('frontend-delivery-view')).toBeInTheDocument();
    expect(screen.getByText(/Stage 16A Discovery Snapshot/i)).toBeInTheDocument();

    rerender(
      <FrontendExplorerSection
        activeSubSection="workflows"
        onNavigateSubSection={vi.fn()}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByTestId('frontend-workflows-view')).toBeInTheDocument();
    expect(screen.getAllByRole('option')).toHaveLength(FRONTEND_WORKFLOW_PLAYBOOKS.length);
  });

  it('supports workflow filtering, step-by-step navigation, and section search', () => {
    const onNavigateSub = vi.fn();
    render(
      <FrontendExplorerSection
        activeSubSection="workflows"
        onNavigateSubSection={onNavigateSub}
      />
    );

    const nextBtn = screen.getByRole('button', { name: /Next Step/i });
    expect(screen.getByText(/Step 1 of/i)).toBeInTheDocument();
    fireEvent.click(nextBtn);
    expect(screen.getByText(/Step 2 of/i)).toBeInTheDocument();

    const filterInput = screen.getByLabelText(/Filter developer workflows/i);
    fireEvent.change(filterInput, { target: { value: 'CSRF' } });
    expect(screen.getByText(/Handle Authentication, CSRF and Session Expiration/i)).toBeInTheDocument();

    const globalSearch = screen.getByLabelText(/Search Frontend Architecture Explorer/i);
    fireEvent.change(globalSearch, { target: { value: 'F16A-01' } });
    fireEvent.click(screen.getByText(/F16A-01: No global mid-session 401/i));
    expect(onNavigateSub).toHaveBeenCalledWith('realtime-resilience', 'F16A-01');
  });

  it('renders all 5 full-width interactive diagrams with node selection, textual equivalents, Fit/Reset, and reduced motion', () => {
    const originalMatchMedia = window.matchMedia;
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: query.includes('prefers-reduced-motion'),
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));

    try {
      for (const diagram of FRONTEND_DIAGRAMS) {
        const { unmount } = render(<FrontendArchitectureGraph diagram={diagram} />);
        expect(screen.getByTestId(`frontend-diagram-${diagram.id}`)).toBeInTheDocument();
        expect(
          document.querySelector('[data-diagram-layout="full-width"]')
        ).toBeInTheDocument();
        expect(document.querySelector('[data-reduced-motion="true"]')).toBeInTheDocument();

        // Keyboard node selection
        const secondNode = diagram.nodes[1];
        const escapedLabel = secondNode.label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        fireEvent.click(screen.getByRole('button', { name: new RegExp(escapedLabel, 'i') }));
        expect(screen.getByText(secondNode.description)).toBeInTheDocument();

        // Fit & Reset buttons
        fireEvent.click(screen.getByRole('button', { name: /^Fit$/i }));
        fireEvent.click(screen.getByRole('button', { name: /^Reset$/i }));

        // Textual Equivalent toggle
        fireEvent.click(screen.getByRole('button', { name: /Textual Equivalent/i }));
        expect(screen.getByText(diagram.textualEquivalent[0])).toBeInTheDocument();

        unmount();
      }
    } finally {
      window.matchMedia = originalMatchMedia;
    }
  });
});
