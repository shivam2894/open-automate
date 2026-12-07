import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import {
  ADR_CATALOG,
  AUTHORIZATION_ROLES,
  DATABASE_TABLES,
  EXTENSION_PLAYBOOKS,
  GLOSSARY_TERMS,
  TRUST_BOUNDARIES,
  UNIFIED_STORAGE_SYSTEMS,
} from '../data/architecture-guide';
import { CrossStageLinksBar } from '../components/admin/architecture/decisions-extensions/CrossStageLinksBar';
import { DecisionsAndGlossarySection } from '../components/admin/architecture/decisions-extensions/DecisionsAndGlossarySection';
import { DeveloperExtensionSection } from '../components/admin/architecture/decisions-extensions/DeveloperExtensionSection';
import { ExtensionImpactGraph } from '../components/admin/architecture/decisions-extensions/ExtensionImpactGraph';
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

describe('Stage 11C — Architecture Decisions, Glossary & Developer Extension Guide UI', () => {
  it('supports deep links for decisions (ADR & ?term=), extensions (&step=), and graceful invalid param fallback', async () => {
    const { unmount } = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=decisions&item=adr-030-dev-admin-role']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Architecture Decisions \(ADRs\) & Domain Glossary/i })).toBeInTheDocument();
    });
    expect(screen.getAllByText(/Platform-Level DEV_ADMIN Role/i).length).toBeGreaterThan(0);
    expect(screen.queryByText(/Duplicate historical number ADR-30/i)).not.toBeInTheDocument();
    unmount();

    const { unmount: unmountTerm } = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=decisions&term=term-worker-polling']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Worker Outbound HTTP Polling' })).toBeInTheDocument();
    });
    unmountTerm();

    const { unmount: unmountExt } = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=extensions&item=ext-browser-action&step=3']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getByText(/Step 3 of 3:/i)).toBeInTheDocument();
    });
    unmountExt();

    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=decisions&sub=invalid-sub&item=nonexistent']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getByText(`ADRs (${ADR_CATALOG.length} / ${ADR_CATALOG.length})`)).toBeInTheDocument();
    });
  });

  it('renders ADR Explorer filters, neutral unknown rationale notice, Reconciliation Matrix, and Glossary cross-links', () => {
    const onNav = vi.fn();
    const { rerender } = render(
      <DecisionsAndGlossarySection
        activeSubSection="adrs"
        selectedItemId="adr-006-outbound-worker-comm"
        onNavigateSubSection={onNav}
      />
    );

    expect(screen.queryByText(/Historical rationale is not available in the current documentation\./i)).not.toBeInTheDocument();
    expect(screen.getAllByText('verified-implemented').length).toBeGreaterThan(0);

    fireEvent.click(screen.getByRole('button', { name: /Duplicate # Collisions/i }));
    expect(screen.getByText(/ADRs \(0 \/ 43\)/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Worker Outbound HTTP Polling' }));
    expect(onNav).toHaveBeenCalledWith('glossary', 'term-worker-polling');

    rerender(
      <DecisionsAndGlossarySection
        activeSubSection="reconciliation"
        selectedItemId={null}
        onNavigateSubSection={onNav}
      />
    );
    expect(screen.getByText(/ADR Reconciliation & Documentation Drift Matrix/i)).toBeInTheDocument();

    rerender(
      <DecisionsAndGlossarySection
        activeSubSection="glossary"
        selectedItemId="term-claim-generation"
        onNavigateSubSection={onNav}
      />
    );
    expect(screen.getByText(`Terms (${GLOSSARY_TERMS.length} / ${GLOSSARY_TERMS.length})`)).toBeInTheDocument();
    expect(screen.getByText('General Technical Definition')).toBeInTheDocument();
    expect(screen.getByText('OpenAutomate Implementation Meaning')).toBeInTheDocument();
  });

  it('renders all 10 extension playbooks, interactive stepper, local-setup, verification matrix, and impact graph', () => {
    const onNav = vi.fn();
    const onOpenDec = vi.fn();
    const { rerender } = render(
      <DeveloperExtensionSection
        activeSubSection="playbooks"
        selectedItemId="ext-local-dev-grid"
        selectedStepNumber={1}
        onNavigateSubSection={onNav}
        onOpenDecisions={onOpenDec}
      />
    );

    expect(screen.getByText(`Playbooks (${EXTENSION_PLAYBOOKS.length} / ${EXTENSION_PLAYBOOKS.length})`)).toBeInTheDocument();
    expect(screen.getByText(/Step 1 of 6:/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Next playbook step' }));
    expect(onNav).toHaveBeenCalledWith('playbooks', 'ext-local-dev-grid', 2);

    rerender(
      <DeveloperExtensionSection
        activeSubSection="local-setup"
        selectedItemId="ext-local-dev-grid"
        selectedStepNumber={1}
        onNavigateSubSection={onNav}
      />
    );
    expect(screen.getByText(/NOT required by worker/i)).toBeInTheDocument();

    rerender(
      <DeveloperExtensionSection
        activeSubSection="checklists"
        selectedItemId={null}
        selectedStepNumber={null}
        onNavigateSubSection={onNav}
      />
    );
    expect(screen.getByText(/Multi-Module Verification Matrix/i)).toBeInTheDocument();
  });

  it('provides accessible textual equivalent and evidence-classified edges on ExtensionImpactGraph', () => {
    const onSelect = vi.fn();
    render(<ExtensionImpactGraph selectedPlaybookId="ext-browser-action" onSelectPlaybook={onSelect} />);

    expect(screen.getByRole('button', { name: 'Fit impact graph to view' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reset impact graph viewport' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Textual Equivalent/i }));
    expect(screen.getByRole('region', { name: 'Textual impact graph equivalent' })).toBeInTheDocument();
    expect(screen.getAllByText('Verified Source').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Inferred / Conceptual').length).toBeGreaterThan(0);

    fireEvent.click(screen.getByRole('button', { name: /2\. Add a New Browser Action/i }));
    expect(onSelect).toHaveBeenCalledWith('ext-browser-action');
  });

  it('preserves unrelated query params on deep-link updates and supports browser Back/Forward across decisions and extensions', async () => {
    let latestSearch = '';
    let navFn: ReturnType<typeof useNavigate> | null = null;
    function RouterObserver() {
      const location = useLocation();
      const navigate = useNavigate();
      latestSearch = location.search;
      navFn = navigate;
      return null;
    }

    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=decisions&foo=bar&item=adr-001-domain-model']}>
        <RouterObserver />
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Architecture Decisions \(ADRs\) & Domain Glossary/i })).toBeInTheDocument();
    });

    // Select a different ADR and verify URL updates while preserving foo=bar
    fireEvent.click(screen.getByRole('button', { name: /Platform-Level DEV_ADMIN Role/i }));
    await waitFor(() => {
      expect(latestSearch).toContain('foo=bar');
      expect(latestSearch).toContain('item=adr-030-dev-admin-role');
    });

    // Browser Back restores previous ADR selection and preserves foo=bar
    navFn!(-1);
    await waitFor(() => {
      expect(latestSearch).toContain('foo=bar');
      expect(latestSearch).toContain('item=adr-001-domain-model');
    });

    // Browser Forward restores ADR-030
    navFn!(1);
    await waitFor(() => {
      expect(latestSearch).toContain('item=adr-030-dev-admin-role');
    });

    // Switch to Glossary sub-tab, select a term, verify ?term= & Back/Forward
    fireEvent.click(screen.getByRole('button', { name: /Domain Glossary/i }));
    await waitFor(() => {
      expect(latestSearch).toContain('sub=glossary');
      expect(latestSearch).toContain('foo=bar');
    });
    fireEvent.click(screen.getByRole('button', { name: /Worker Outbound HTTP Polling/i }));
    await waitFor(() => {
      expect(latestSearch).toContain('item=term-worker-polling');
      expect(latestSearch).toContain('foo=bar');
    });

    // Switch to Extension Guide tab, step forward, verify ?step= & Back/Forward
    fireEvent.click(screen.getByRole('button', { name: /Extension Guide/i }));
    await waitFor(() => {
      expect(screen.getByText(/Step 1 of 6:/i)).toBeInTheDocument();
      expect(latestSearch).toContain('tab=extensions');
      expect(latestSearch).toContain('foo=bar');
    });
    fireEvent.click(screen.getByRole('button', { name: 'Next playbook step' }));
    await waitFor(() => {
      expect(screen.getByText(/Step 2 of 6:/i)).toBeInTheDocument();
      expect(latestSearch).toContain('step=2');
      expect(latestSearch).toContain('foo=bar');
    });
    navFn!(-1);
    await waitFor(() => {
      expect(screen.getByText(/Step 1 of 6:/i)).toBeInTheDocument();
    });
  });

  it('renders Stage 6 and Stage 7 cross-stage labels accurately and forwards sub-section targets on click', () => {
    const onOpenStage = vi.fn();
    const table = DATABASE_TABLES[0];
    const storageSystem = UNIFIED_STORAGE_SYSTEMS[0];
    const boundary = TRUST_BOUNDARIES[0];
    const role = AUTHORIZATION_ROLES[0];
    const boundaryLabel = `${boundary.fromComponentId} → ${boundary.toComponentId}`;

    render(
      <CrossStageLinksBar
        links={{
          stage6Ids: [table.id, storageSystem.id],
          stage7Ids: [boundary.id, role.id],
        }}
        onOpenStage={onOpenStage}
      />
    );

    fireEvent.click(screen.getByRole('button', { name: new RegExp(table.name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')) }));
    expect(onOpenStage).toHaveBeenCalledWith('storage', 'schema', table.id);

    fireEvent.click(screen.getByRole('button', { name: new RegExp(storageSystem.system.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')) }));
    expect(onOpenStage).toHaveBeenCalledWith('storage', 'unified-map', storageSystem.id);

    fireEvent.click(screen.getByRole('button', { name: new RegExp(boundaryLabel.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')) }));
    expect(onOpenStage).toHaveBeenCalledWith('security', 'overview', boundary.id);

    fireEvent.click(screen.getByRole('button', { name: new RegExp(role.name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')) }));
    expect(onOpenStage).toHaveBeenCalledWith('security', 'authorization', role.id);
  });
});
