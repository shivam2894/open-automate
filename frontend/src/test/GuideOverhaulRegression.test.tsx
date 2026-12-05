import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { GlossaryTerm } from '../components/admin/architecture/shared/GlossaryTerm';
import { PlainLanguageExplainer } from '../components/admin/architecture/shared/PlainLanguageExplainer';
import { GuideSubNav } from '../components/admin/architecture/shared/GuideSubNav';
import { GlobalGuideSearch } from '../components/admin/architecture/shared/GlobalGuideSearch';
import { FullWidthDiagramContainer } from '../components/admin/architecture/shared/FullWidthDiagramContainer';
import { CrossStageLinksBar } from '../components/admin/architecture/decisions-extensions/CrossStageLinksBar';
import { SECTION_PLAIN_LANGUAGE_GUIDES } from '../data/architecture-guide/sectionPlainLanguageGuides';
import { GLOSSARY_TERMS } from '../data/architecture-guide/decisions-extensions/glossaryCatalog';

describe('Architecture Guide Overhaul Regression Tests', () => {
  it('provides plain-language guides for all 17 content tabs', () => {
    const expectedTabs = [
      'overview',
      'onboarding',
      'explorer',
      'features',
      'flows',
      'engine',
      'storage',
      'security',
      'config',
      'observability',
      'deployment',
      'troubleshooting',
      'decisions',
      'extensions',
      'apis',
      'testing',
      'performance',
    ];
    for (const tab of expectedTabs) {
      const guide = SECTION_PLAIN_LANGUAGE_GUIDES[tab];
      expect(guide, `Missing plain-language guide for ${tab}`).toBeDefined();
      expect(guide.plainSummary.length).toBeGreaterThan(40);
      expect(guide.whyItExists.length).toBeGreaterThan(20);
      expect(guide.howItWorksSteps.length).toBeGreaterThanOrEqual(3);
      expect(guide.keyTermIds.length).toBeGreaterThanOrEqual(2);
    }
  });

  it('expands GLOSSARY_TERMS with foundational and frontend terms', () => {
    expect(GLOSSARY_TERMS.length).toBeGreaterThanOrEqual(35);
    expect(GLOSSARY_TERMS.some((t) => t.category === 'frontend')).toBe(true);
    expect(GLOSSARY_TERMS.some((t) => t.id === 'term-api-rest')).toBe(true);
    expect(GLOSSARY_TERMS.some((t) => t.id === 'term-skip-locked-lease')).toBe(true);
  });

  it('renders inline GlossaryTerm popover with definition and Open in Glossary action', () => {
    const onOpenInGlossary = vi.fn();
    render(<GlossaryTerm termId="term-skip-locked-lease" onOpenInGlossary={onOpenInGlossary} />);

    const trigger = screen.getByRole('button', { name: /SKIP LOCKED & Execution Lease/i });
    fireEvent.click(trigger);

    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getByText(/In OpenAutomate:/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Open in Glossary/i }));
    expect(onOpenInGlossary).toHaveBeenCalledWith('term-skip-locked-lease');
  });

  it('renders PlainLanguageExplainer Level 1 and expands Level 2/3 deep dive', () => {
    const guide = SECTION_PLAIN_LANGUAGE_GUIDES.engine;
    render(<PlainLanguageExplainer guide={guide} />);

    expect(screen.getByText(/Level 1 · Understand in Plain Language/i)).toBeInTheDocument();
    expect(screen.getByText(guide.plainSummary)).toBeInTheDocument();

    const expandBtn = screen.getByRole('button', { name: /Expand How It Works & Code Guide/i });
    fireEvent.click(expandBtn);

    expect(screen.getByText(/Level 2 · How it works step by step/i)).toBeInTheDocument();
    expect(screen.getByText(/Level 3 · Live implementation & key files/i)).toBeInTheDocument();
    expect(screen.getByText(/What happens when something goes wrong/i)).toBeInTheDocument();
  });

  it('renders distinct GuideSubNav with active topic state', () => {
    const onSelect = vi.fn();
    render(
      <GuideSubNav
        ariaLabel="Sample Topics"
        items={[
          { id: 'overview', label: 'Overview' },
          { id: 'rest', label: 'REST APIs', count: 37 },
        ]}
        activeId="rest"
        onSelect={onSelect}
      />
    );

    expect(screen.getByText('Topics')).toBeInTheDocument();
    const activeBtn = screen.getByRole('button', { name: /REST APIs/i });
    expect(activeBtn).toHaveAttribute('aria-current', 'page');

    fireEvent.click(screen.getByRole('button', { name: /Overview/i }));
    expect(onSelect).toHaveBeenCalledWith('overview');
  });

  it('searches across all 17 sections and glossary terms via GlobalGuideSearch', () => {
    const onNavigateTab = vi.fn();
    const onOpenGlossaryTerm = vi.fn();
    render(
      <MemoryRouter>
        <GlobalGuideSearch
          onNavigateTab={onNavigateTab}
          onOpenGlossaryTerm={onOpenGlossaryTerm}
        />
      </MemoryRouter>
    );

    const input = screen.getByRole('searchbox', {
      name: /Search Architecture Guide sections and glossary/i,
    });
    fireEvent.focus(input);
    fireEvent.change(input, { target: { value: 'Playwright' } });

    expect(screen.getByRole('region', { name: /Global guide search results/i })).toBeInTheDocument();
    expect(screen.getByText(/Guide Sections/i)).toBeInTheDocument();
    expect(screen.getByText(/Glossary Terms & Acronyms/i)).toBeInTheDocument();
  });

  it('renders FullWidthDiagramContainer with full-width attribute and textual toggle', () => {
    const onFitView = vi.fn();
    render(
      <FullWidthDiagramContainer
        title="Sample Topology"
        onFitView={onFitView}
        textualAlternative={<div>Textual alternative list</div>}
      >
        <div>Interactive canvas</div>
      </FullWidthDiagramContainer>
    );

    const container = document.querySelector('[data-diagram-layout="full-width"]');
    expect(container).not.toBeNull();
    expect(screen.getByText('Interactive canvas')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Textual Equivalent/i }));
    expect(screen.getByText('Textual alternative list')).toBeInTheDocument();
  });

  it('resolves QUERY_DEFINITIONS and COMPOSE_MANIFESTS in CrossStageLinksBar (F15D-02 fix)', () => {
    const onOpenStage = vi.fn();
    render(
      <CrossStageLinksBar
        links={{
          stage6Ids: ['qry-skip-locked-claim'],
          deploymentIds: ['manifest-canonical'],
        }}
        onOpenStage={onOpenStage}
      />
    );

    expect(screen.queryByText(/Unavailable Stage 6 ref/i)).toBeNull();
    expect(screen.queryByText(/Unavailable Stage 10 ref/i)).toBeNull();
  });
});
