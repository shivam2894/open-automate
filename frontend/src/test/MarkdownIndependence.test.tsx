import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ADR_CATALOG } from '../data/architecture-guide/decisions-extensions/adrCatalog';
import { GLOSSARY_TERMS } from '../data/architecture-guide/decisions-extensions/glossaryCatalog';
import { EXTENSION_PLAYBOOKS } from '../data/architecture-guide/decisions-extensions/extensionPlaybooksCatalog';
import { SECTION_PLAIN_LANGUAGE_GUIDES } from '../data/architecture-guide/sectionPlainLanguageGuides';
import { AdrExplorer } from '../components/admin/architecture/decisions-extensions/AdrExplorer';

describe('Phase A.3 — Controlled Markdown-Absence & Independence Proof', () => {
  it('contains zero .md or docs/ references in ADR sourceDocument and sourceFiles', () => {
    expect(ADR_CATALOG.length).toBe(43);
    for (const adr of ADR_CATALOG) {
      expect(adr.sourceDocument).not.toMatch(/\.md\b|docs\//i);
      expect(adr.sourceFiles.length).toBeGreaterThan(0);
      for (const ref of adr.sourceFiles) {
        expect(ref.path).not.toMatch(/\.md\b|docs\//i);
      }
    }
  });

  it('contains zero .md or docs/ references in Glossary, Playbooks, and Section Guides', () => {
    for (const term of GLOSSARY_TERMS) {
      for (const ref of term.sourceFiles) {
        expect(ref.path).not.toMatch(/\.md\b|docs\//i);
      }
    }
    for (const pb of EXTENSION_PLAYBOOKS) {
      for (const step of pb.steps) {
        expect(step.instruction).not.toMatch(/README\.md|docs\//i);
      }
      for (const ref of pb.sourceFiles) {
        expect(ref.path).not.toMatch(/\.md\b|docs\//i);
      }
    }
    for (const guide of Object.values(SECTION_PLAIN_LANGUAGE_GUIDES)) {
      expect(guide.plainSummary).not.toMatch(/docs\//i);
      for (const insight of guide.migratedDocInsights) {
        expect(insight.detail).not.toMatch(/docs\//i);
      }
    }
  });

  it('renders AdrExplorer with zero network fetches for historical Markdown files', () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    render(
      <MemoryRouter>
        <AdrExplorer
          counts={{
            adrs: ADR_CATALOG.length,
            verifiedImplementedAdrs: 31,
            supersededAdrs: 4,
            partiallyImplementedAdrs: 6,
            notImplementedAdrs: 0,
            notVerifiedAdrs: 2,
            unknownRationaleAdrs: 5,
            duplicateAdrNumbers: 2,
            glossaryTerms: GLOSSARY_TERMS.length,
            playbooks: EXTENSION_PLAYBOOKS.length,
            playbookSteps: 33,
            impactEdges: 8,
            uniqueSourceRefs: 72,
          }}
          selectedItemId={ADR_CATALOG[0].id}
          onSelectAdr={vi.fn()}
          onOpenGlossaryTerm={vi.fn()}
        />
      </MemoryRouter>
    );

    expect(screen.getAllByText(ADR_CATALOG[0].title).length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText(ADR_CATALOG[0].decision)).toBeInTheDocument();
    expect(document.body.textContent).not.toMatch(/\.md\b/);
    expect(fetchSpy).not.toHaveBeenCalled();
    fetchSpy.mockRestore();
  });
});
