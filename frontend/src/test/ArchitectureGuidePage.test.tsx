import React, { Suspense } from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route, Outlet } from 'react-router-dom';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';
import {
  OnboardingPathSection,
  getOnboardingStorageKey,
  loadCompletedStepIds,
} from '../components/admin/architecture/OnboardingPathSection';
import { ChunkErrorBoundary } from '../components/admin/architecture/ChunkErrorBoundary';
import { createRetryableLazy } from '../components/admin/architecture/retryableLazy';
import { DevAdminRoute } from '../components/auth/DevAdminRoute';
import { AppLayout } from '../components/layout/AppLayout';
import {
  ARCHITECTURE_COMPONENTS,
  ARCHITECTURE_RELATIONSHIPS,
  DIAGRAM_VIEWS,
  GUIDE_SECTIONS,
  LEARNING_LEVELS,
  ONBOARDING_STEPS,
  STAGE_0_BASELINE_SHA,
  buildDevVsCodeUrl,
  buildGitHubSourceUrl,
  buildReactFlowGraph,
  computeFeatureCatalogReferenceMetrics,
  validateArchitectureMetadata,
  validateFeatureCatalogMetadata,
  type SourceReference,
} from '../data/architecture-guide';
import { FEATURE_CATALOG } from '../data/architecture-guide/featureCatalog';
import * as AuthContextModule from '../context/AuthContext';
import { api } from '../api/client';
import type { UserSafeProfile } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    getProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
  },
}));

// Mock lazy ReactFlow canvas in jsdom so ArchitectureExplorer tests verify view switching,
// textual representation, and inspector behavior without requiring canvas/ResizeObserver layout.
vi.mock('../components/admin/architecture/ArchitectureFlowCanvas', () => ({
  default: ({
    view,
    onSelectComponent,
    onSelectRelationship,
  }: {
    view: { id: string; title: string; nodes: { componentId: string }[]; relationshipIds: string[] };
    onSelectComponent: (id: string) => void;
    onSelectRelationship: (id: string) => void;
  }) => (
    <div data-testid="mock-reactflow-canvas" data-view-id={view.id}>
      <span>{view.title}</span>
      {view.nodes[0] && (
        <button
          type="button"
          onClick={() => onSelectComponent(view.nodes[0].componentId)}
        >
          Canvas Select First Node
        </button>
      )}
      {view.relationshipIds[0] && (
        <button
          type="button"
          onClick={() => onSelectRelationship(view.relationshipIds[0])}
        >
          Canvas Select First Edge
        </button>
      )}
    </div>
  ),
}));

function buildAuthValue(roles: string[]): ReturnType<typeof AuthContextModule.useAuth> {
  const user: UserSafeProfile = {
    id: 'user-1',
    email: 'devadmin@openautomate.local',
    fullName: 'Dev Admin',
    status: 'ACTIVE',
    mustChangePassword: false,
    lastLoginAt: null,
    roles,
  };
  return {
    user,
    isAuthenticated: true,
    isLoading: false,
    mustChangePassword: false,
    login: vi.fn(),
    logout: vi.fn(),
    changePassword: vi.fn(),
    refreshSession: vi.fn(),
  };
}

describe('Architecture Guide Metadata, Validation & Source-Link Hardening', () => {
  it('registers all 18 sections with available statuses', () => {
    expect(GUIDE_SECTIONS).toHaveLength(18);
    expect(new Set(GUIDE_SECTIONS.map((s) => s.id)).size).toBe(18);
    expect(GUIDE_SECTIONS.map((s) => s.sortOrder)).toEqual([
      1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18,
    ]);

    const availableIds = GUIDE_SECTIONS.filter((s) => s.status === 'available').map((s) => s.id);
    expect(availableIds).toEqual([
      'system-overview',
      'architecture-explorer',
      'feature-catalog',
      'data-flow-messaging',
      'execution-engine',
      'database-storage',
      'security-architecture',
      'configuration-explorer',
      'monitoring-observability',
      'deployment-explorer',
      'troubleshooting-trees',
      'adrs-glossary',
      'developer-extension-guide',
      'api-integration-explorer',
      'testing-quality-explorer',
      'performance-scalability-explorer',
      'frontend-architecture-explorer',
      'local-agent-desktop-architecture',
    ]);
  });

  it('hardens SourceReference URLs against traversal, encoding, backslashes, and injection', () => {
    const validRef: SourceReference = {
      path: 'frontend/src/App.tsx',
      symbol: 'App',
      lineRange: { start: 1, end: 65 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'entry-point',
    };
    expect(buildGitHubSourceUrl(validRef)).toBe(
      `https://github.com/shivam2894/open-automate/blob/${STAGE_0_BASELINE_SHA}/frontend/src/App.tsx#L1-L65`
    );

    expect(buildGitHubSourceUrl({ ...validRef, path: '../../etc/passwd' })).toBeNull();
    expect(buildGitHubSourceUrl({ ...validRef, path: '/abs/path.ts' })).toBeNull();
    expect(buildGitHubSourceUrl({ ...validRef, path: 'frontend\\src\\App.tsx' })).toBeNull();
    expect(buildGitHubSourceUrl({ ...validRef, path: 'frontend/%2e%2e/secret.ts' })).toBeNull();
    expect(buildGitHubSourceUrl({ ...validRef, path: 'frontend/src/App.tsx?raw=1' })).toBeNull();
    expect(buildGitHubSourceUrl({ ...validRef, path: 'frontend/src/App.tsx#L99' })).toBeNull();
    expect(buildGitHubSourceUrl({ ...validRef, commitSha: 'not-a-sha!' })).toBeNull();
    expect(
      buildGitHubSourceUrl({ ...validRef, lineRange: { start: 20, end: 5 } })
    ).toBe(
      `https://github.com/shivam2894/open-automate/blob/${STAGE_0_BASELINE_SHA}/frontend/src/App.tsx`
    );
    expect(buildDevVsCodeUrl(validRef)).toBeNull();
  });

  it('passes validateArchitectureMetadata for all Stage 2 components, relationships, and 3 views', () => {
    const result = validateArchitectureMetadata(
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS,
      DIAGRAM_VIEWS
    );
    expect(result.valid).toBe(true);
    expect(result.errors).toEqual([]);

    // Rejects broken relationship target
    const invalidResult = validateArchitectureMetadata(
      ARCHITECTURE_COMPONENTS,
      [
        ...ARCHITECTURE_RELATIONSHIPS,
        {
          id: 'rel-invalid',
          fromComponentId: 'ctx-browser-spa',
          toComponentId: 'non-existent-node',
          kind: 'http-api',
          mechanism: 'HTTP',
          direction: 'unidirectional',
          syncMode: 'sync',
          description: 'Invalid',
          viewIds: ['logical-architecture'],
          evidenceRefs: [],
          evidenceStatus: 'unverified',
        },
      ],
      DIAGRAM_VIEWS
    );
    expect(invalidResult.valid).toBe(false);
    expect(invalidResult.errors.some((e) => e.includes('non-existent-node'))).toBe(true);
  });

  it('converts domain diagram views into React Flow nodes and edges via pure adapter', () => {
    const view = DIAGRAM_VIEWS.find((v) => v.id === 'logical-architecture')!;
    const { nodes, edges } = buildReactFlowGraph(
      view,
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS,
      'log-control-plane',
      null
    );
    expect(nodes.some((n) => n.id === 'log-control-plane')).toBe(true);
    expect(edges.length).toBe(view.relationshipIds.length);
  });
});

describe('ArchitectureGuidePage — Shell, System Overview, Onboarding & 3-View Explorer', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue([]);
  });

  it('renders Guide Home with 3 learning levels, 2 available sections, and 11 planned sections', () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    expect(
      screen.getByRole('heading', {
        level: 1,
        name: /OpenAutomate Architecture & Engineering Guide/i,
      })
    ).toBeInTheDocument();

    for (const level of LEARNING_LEVELS) {
      expect(screen.getByRole('heading', { level: 3, name: level.title })).toBeInTheDocument();
    }
    expect(screen.getAllByText('Available')).toHaveLength(18);
    expect(screen.queryAllByText('Planned')).toHaveLength(0);
  });

  it('renders System Overview with Local vs Grid distinction and interactive component details', () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: 'System Overview' }));

    expect(screen.getByText(/Local Execution Path/i)).toBeInTheDocument();
    expect(screen.getByText(/Grid \/ Worker Execution Path/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Execution Worker \(worker\)/i }));
    expect(
      screen.getByRole('heading', { level: 4, name: /Execution Worker \(worker\)/i })
    ).toBeInTheDocument();
  });

  it('renders 10-step Developer Onboarding Path and persists progress locally', () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: 'Developer Onboarding' }));
    expect(screen.getByText(`0 / ${ONBOARDING_STEPS.length} (0%)`)).toBeInTheDocument();

    const markBtn = screen.getByRole('button', { name: /Mark step 1 complete/i });
    fireEvent.click(markBtn);
    expect(screen.getByText(`1 / ${ONBOARDING_STEPS.length} (10%)`)).toBeInTheDocument();
    expect(localStorage.getItem(getOnboardingStorageKey(null))).toContain(
      ONBOARDING_STEPS[0].id
    );
  });

  it('switches across all 3 Architecture Explorer views, exposes textual equivalent, and inspects nodes/edges', async () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: '3-View Explorer' }));

    await waitFor(() => {
      expect(screen.getByTestId('mock-reactflow-canvas')).toHaveAttribute(
        'data-view-id',
        'system-context'
      );
    });

    // Accessible textual view is present
    expect(screen.getByText(/Accessible Textual View/i)).toBeInTheDocument();

    // Switch to View 2 (Logical) and View 3 (Deployment)
    fireEvent.click(screen.getByRole('tab', { name: /View 2 — Logical Component Architecture/i }));
    await waitFor(() => {
      expect(screen.getByTestId('mock-reactflow-canvas')).toHaveAttribute(
        'data-view-id',
        'logical-architecture'
      );
    });

    fireEvent.click(screen.getByRole('tab', { name: /View 3 — Deployment & Infrastructure Topology/i }));
    await waitFor(() => {
      expect(screen.getByTestId('mock-reactflow-canvas')).toHaveAttribute(
        'data-view-id',
        'deployment-topology'
      );
    });

    // Select node & edge via canvas callbacks
    fireEvent.click(screen.getByRole('button', { name: 'Canvas Select First Node' }));
    expect(screen.getByLabelText('Component details')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Canvas Select First Edge' }));
    expect(screen.getByLabelText('Relationship details')).toBeInTheDocument();
  });
});

describe('Architecture Guide Routing & DevAdminRoute Authorization', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue([]);
  });

  it('allows ROLE_DEV_ADMIN to access /admin/architecture', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(buildAuthValue(['ROLE_DEV_ADMIN']));

    render(
      <MemoryRouter initialEntries={['/admin/architecture']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route element={<DevAdminRoute />}>
              <Route path="admin/architecture" element={<ArchitectureGuidePage />} />
            </Route>
          </Route>
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(
        screen.getByRole('heading', {
          level: 1,
          name: /OpenAutomate Architecture & Engineering Guide/i,
        })
      ).toBeInTheDocument();
    });
  });

  it('blocks ROLE_ADMIN (without ROLE_DEV_ADMIN) from /admin/architecture', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(buildAuthValue(['ROLE_ADMIN']));

    render(
      <MemoryRouter initialEntries={['/admin/architecture']}>
        <Routes>
          <Route
            path="/"
            element={
              <div>
                <div data-testid="home-fallback">Home</div>
                <Outlet />
              </div>
            }
          >
            <Route element={<DevAdminRoute />}>
              <Route path="admin/architecture" element={<ArchitectureGuidePage />} />
            </Route>
          </Route>
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('home-fallback')).toBeInTheDocument();
    });
  });
});

describe('Stage 2A Audit — Validation, Explorer Interaction, Textual View & Onboarding Persistence', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(buildAuthValue(['ROLE_DEV_ADMIN']));
  });

  it('rejects verified components/relationships missing evidence, invalid status, or bad lineRange', () => {
    const missingRefs = validateArchitectureMetadata(
      [
        ...ARCHITECTURE_COMPONENTS,
        {
          id: 'comp-no-refs',
          displayName: 'Missing Refs',
          description: 'Verified component without sourceRefs',
          category: 'backend',
          kindLabel: 'Service',
          responsibilities: ['test'],
          sourceRefs: [],
          relatedSectionIds: ['architecture-explorer'],
          viewIds: ['logical-architecture'],
          relatedComponentIds: [],
          evidenceStatus: 'verified',
        },
      ],
      ARCHITECTURE_RELATIONSHIPS,
      DIAGRAM_VIEWS
    );
    expect(missingRefs.valid).toBe(false);
    expect(missingRefs.errors.some((e) => e.includes('comp-no-refs'))).toBe(true);

    const badLineRange = validateArchitectureMetadata(
      [
        {
          ...ARCHITECTURE_COMPONENTS[0],
          sourceRefs: [
            {
              ...ARCHITECTURE_COMPONENTS[0].sourceRefs[0],
              lineRange: { start: 50, end: 10 },
            },
          ],
        },
        ...ARCHITECTURE_COMPONENTS.slice(1),
      ],
      ARCHITECTURE_RELATIONSHIPS,
      DIAGRAM_VIEWS
    );
    expect(badLineRange.valid).toBe(false);
    expect(badLineRange.errors.some((e) => e.includes('Invalid lineRange'))).toBe(true);
  });

  it('clears component and relationship selection on view switch and clear button, and renders Textual Equivalent evidence', async () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: /3-View Explorer/i }));

    await waitFor(() => {
      expect(screen.getByTestId('mock-reactflow-canvas')).toBeInTheDocument();
    });

    // Select a node and verify inspector opens
    fireEvent.click(screen.getByRole('button', { name: 'Canvas Select First Node' }));
    expect(screen.getByLabelText('Component details')).toBeInTheDocument();

    // Switch to View 2 — stale selection from View 1 must be cleared!
    fireEvent.click(screen.getByRole('tab', { name: /View 2 — Logical Component Architecture/i }));
    expect(screen.queryByLabelText('Component details')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Architecture item inspector')).toBeInTheDocument();

    // Select edge, then clear via Clear selection button
    fireEvent.click(screen.getByRole('button', { name: 'Canvas Select First Edge' }));
    expect(screen.getByLabelText('Relationship details')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Clear selection' }));
    expect(screen.getByLabelText('Architecture item inspector')).toBeInTheDocument();

    // Toggle Textual Equivalent and verify evidence paths are rendered inline
    fireEvent.click(screen.getByRole('button', { name: /Textual Equivalent/i }));
    expect(screen.queryByTestId('mock-reactflow-canvas')).not.toBeInTheDocument();
    expect(screen.getAllByText(/Evidence:/i).length).toBeGreaterThan(0);

    // Switch to View 3 and verify accurate 30 service mounts / 10 named volumes wording
    fireEvent.click(screen.getByRole('tab', { name: /View 3 — Deployment & Infrastructure Topology/i }));
    expect(screen.getByText(/30 service mounts total/i)).toBeInTheDocument();
  });

  it('sanitizes corrupt/duplicate/unknown onboarding localStorage entries and handles storage errors safely', () => {
    const key = getOnboardingStorageKey('user-1');

    // Invalid JSON
    localStorage.setItem(key, '{bad-json');
    expect(loadCompletedStepIds(key)).toEqual([]);

    // Non-array JSON
    localStorage.setItem(key, JSON.stringify({ step: 1 }));
    expect(loadCompletedStepIds(key)).toEqual([]);

    // Unknown + duplicate + valid step IDs
    const validId = ONBOARDING_STEPS[0].id;
    localStorage.setItem(key, JSON.stringify([validId, validId, 'removed-step-id', 42]));
    expect(loadCompletedStepIds(key)).toEqual([validId]);

    // Storage throwing
    const getSpy = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('SecurityError');
    });
    expect(loadCompletedStepIds(key)).toEqual([]);
    getSpy.mockRestore();
  });

  it('persists onboarding progress across tab navigation, supports Reset, and isolates per authenticated user', () => {
    const { unmount } = render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: /Developer Onboarding/i }));
    fireEvent.click(screen.getByRole('button', { name: /Mark step 1 complete/i }));
    fireEvent.click(screen.getByRole('button', { name: /Mark step 2 complete/i }));
    expect(screen.getByText('2 / 10 (20%)')).toBeInTheDocument();

    // Navigate away to Guide Home and back
    fireEvent.click(screen.getByRole('button', { name: /Guide Home/i }));
    fireEvent.click(screen.getByRole('button', { name: /Developer Onboarding/i }));
    expect(screen.getByText('2 / 10 (20%)')).toBeInTheDocument();

    // Simulate page refresh by unmounting & remounting as same user-1
    unmount();
    const view2 = render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    fireEvent.click(screen.getByRole('button', { name: /Developer Onboarding/i }));
    expect(screen.getByText('2 / 10 (20%)')).toBeInTheDocument();

    // Reset progress clears state & storage
    fireEvent.click(screen.getByRole('button', { name: /Reset onboarding progress/i }));
    expect(screen.getByText('0 / 10 (0%)')).toBeInTheDocument();

    // Complete step 1 as user-1, then switch to user-2 -> user-2 must start at 0 / 10
    fireEvent.click(screen.getByRole('button', { name: /Mark step 1 complete/i }));
    expect(screen.getByText('1 / 10 (10%)')).toBeInTheDocument();
    view2.unmount();

    const user2Auth = buildAuthValue(['ROLE_DEV_ADMIN']);
    user2Auth.user = { ...user2Auth.user!, id: 'user-2' };
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(user2Auth);

    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    fireEvent.click(screen.getByRole('button', { name: /Developer Onboarding/i }));
    expect(screen.getByText('0 / 10 (0%)')).toBeInTheDocument();
  });
});

describe('Stage 3 — Feature-to-Code Catalog, Detail View, Implementation Trace & Validation', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(buildAuthValue(['ROLE_DEV_ADMIN']));
  });

  it('validates FEATURE_CATALOG and rejects duplicate IDs, broken component refs, and missing evidence', () => {
    const valid = validateFeatureCatalogMetadata(
      FEATURE_CATALOG,
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS
    );
    expect(valid.valid).toBe(true);
    expect(valid.errors).toEqual([]);

    const invalid = validateFeatureCatalogMetadata(
      [
        FEATURE_CATALOG[0],
        {
          ...FEATURE_CATALOG[0],
          relatedComponentIds: ['missing-component-id'],
          relatedRelationshipIds: ['missing-rel-id'],
          implementationTrace: [
            {
              ...FEATURE_CATALOG[0].implementationTrace[0],
              sourceRefs: [],
              evidenceStatus: 'verified',
            },
          ],
        },
      ],
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS
    );
    expect(invalid.valid).toBe(false);
    expect(invalid.errors.some((e) => e.includes('Duplicate feature id'))).toBe(true);
    expect(invalid.errors.some((e) => e.includes('missing-component-id'))).toBe(true);
    expect(invalid.errors.some((e) => e.includes('missing-rel-id'))).toBe(true);
    expect(invalid.errors.some((e) => e.includes('has no sourceRefs'))).toBe(true);
  });

  it('renders Feature Catalog, supports search + category/area filtering, empty state, and clear filters', async () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: /Feature Catalog/i }));

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Traceable Platform Features/i })).toBeInTheDocument();
    });

    const total = FEATURE_CATALOG.length;
    const expectCount = (shown: number) => {
      expect(screen.getByTestId('feature-catalog-count')).toHaveTextContent(
        `Showing ${shown} of ${total} features`
      );
    };

    expectCount(total);

    // Filter by category
    fireEvent.click(screen.getByRole('button', { name: 'Execution & Orchestration' }));
    expectCount(2);

    // Search within category
    const searchInput = screen.getByLabelText(/Search features by name/i);
    fireEvent.change(searchInput, { target: { value: 'Grid' } });
    expectCount(1);
    expect(screen.getByText('Distributed Grid Execution & Worker Lifecycle')).toBeInTheDocument();

    // Trigger empty state
    fireEvent.change(searchInput, { target: { value: 'nonexistent-xyz-feature' } });
    expect(screen.getByText(/No matching features found/i)).toBeInTheDocument();

    // Clear filters restores full catalog
    fireEvent.click(screen.getAllByRole('button', { name: /Clear filters/i })[0]);
    expectCount(total);
  });

  it('opens Feature Detail View, switches trace modes, navigates to Architecture Explorer, and restores catalog on Back', async () => {
    render(
      <MemoryRouter>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: /Feature Catalog/i }));
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Traceable Platform Features/i })).toBeInTheDocument();
    });

    // Open first feature (Auth & RBAC)
    const exploreButtons = screen.getAllByRole('button', { name: /Explore Implementation/i });
    fireEvent.click(exploreButtons[0]);

    const backButton = screen.getByRole('button', { name: /Back to Feature Catalog/i });
    expect(backButton).toBeInTheDocument();
    expect(document.activeElement).toBe(backButton);

    expect(screen.getByText(/A\. Feature Overview/i)).toBeInTheDocument();
    expect(screen.getByText(/B\. Implementation Flow & Trace/i)).toBeInTheDocument();

    // Toggle Textual Trace equivalent
    fireEvent.click(screen.getByRole('button', { name: /Textual Trace/i }));
    expect(screen.getByLabelText('Textual implementation trace')).toBeInTheDocument();

    // Back to catalog
    fireEvent.click(backButton);
    expect(screen.getByRole('heading', { name: /Traceable Platform Features/i })).toBeInTheDocument();

    // Open feature again and jump to Architecture Explorer via related component
    fireEvent.click(screen.getAllByRole('button', { name: /Explore Implementation/i })[0]);
    fireEvent.click(screen.getByRole('button', { name: 'Control Plane (backend)' }));
    await waitFor(() => {
      expect(screen.getByTestId('mock-reactflow-canvas')).toBeInTheDocument();
    });
    expect(screen.getByLabelText('Component details')).toBeInTheDocument();
  });
});

describe('Stage 3A — Source-Reference Count Reconciliation & Baseline Link Strategy', () => {
  it('computes deterministic feature-to-source associations and deduplicated unique reference counts', () => {
    const metrics = computeFeatureCatalogReferenceMetrics(FEATURE_CATALOG);

    expect(metrics.featureCount).toBe(14);
    expect(metrics.totalAssociations).toBe(251);
    expect(metrics.sourceReferenceAssociations).toBe(218);
    expect(metrics.testReferenceAssociations).toBe(33);
    expect(metrics.uniqueAllReferences).toBe(172);
    expect(metrics.uniqueSourceReferences).toBe(139);
    expect(metrics.uniqueTestReferences).toBe(33);
    expect(metrics.sameFeatureDuplicates).toBe(57);
    expect(metrics.sharedAcrossFeaturesCount).toBe(9);

    // Deterministic across repeated invocations
    expect(computeFeatureCatalogReferenceMetrics(FEATURE_CATALOG)).toEqual(metrics);
  });

  it('validates pinned baseline SHA format, symbol-only links, and URL safety rules', () => {
    expect(STAGE_0_BASELINE_SHA).toMatch(/^[0-9a-f]{40}$/);

    // Symbol-level link without lineRange resolves to pinned baseline SHA blob URL
    expect(
      buildGitHubSourceUrl({
        path: 'backend/src/main/java/com/openautomate/config/WebSocketConfig.java',
        symbol: 'WebSocketConfig',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      })
    ).toBe(
      `https://github.com/shivam2894/open-automate/blob/${STAGE_0_BASELINE_SHA}/backend/src/main/java/com/openautomate/config/WebSocketConfig.java`
    );

    // Invalid SHA or invalid lineRange
    expect(
      buildGitHubSourceUrl({
        path: 'frontend/src/App.tsx',
        commitSha: 'HEAD',
        referenceType: 'entry-point',
      })
    ).toBeNull();
    expect(
      buildGitHubSourceUrl({
        path: 'frontend/src/App.tsx',
        lineRange: { start: 0, end: 10 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'entry-point',
      })
    ).toBe(
      `https://github.com/shivam2894/open-automate/blob/${STAGE_0_BASELINE_SHA}/frontend/src/App.tsx`
    );
  });
});

describe('Stage 3C — Hardening, Isolation, Deep-Linking, Error Recovery & Auth Accuracy', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
  });

  it('F-A-01: prevents cross-identity localStorage leakage on same-mount user switches and rapid transitions', () => {
    const authSpy = vi.spyOn(AuthContextModule, 'useAuth');
    const u1 = buildAuthValue(['ROLE_DEV_ADMIN']);
    u1.user = { ...u1.user!, id: 'user-1' };
    const u2 = buildAuthValue(['ROLE_DEV_ADMIN']);
    u2.user = { ...u2.user!, id: 'user-2' };
    const anon: ReturnType<typeof AuthContextModule.useAuth> = {
      ...buildAuthValue([]),
      user: null,
      isAuthenticated: false,
    };

    // Pre-populate user-2 with step 3
    localStorage.setItem(
      getOnboardingStorageKey('user-2'),
      JSON.stringify([ONBOARDING_STEPS[2].id])
    );

    // Scenario A: Mount as user-1, complete step 1, switch in-place to user-2
    authSpy.mockReturnValue(u1);
    const { rerender } = render(<OnboardingPathSection onOpenExplorer={vi.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: /Mark step 1 complete/i }));
    expect(screen.getByText('1 / 10 (10%)')).toBeInTheDocument();

    authSpy.mockReturnValue(u2);
    rerender(<OnboardingPathSection onOpenExplorer={vi.fn()} />);
    expect(screen.getByText('1 / 10 (10%)')).toBeInTheDocument();
    // user-2 storage must still only have step 3, never step 1 from user-1!
    expect(loadCompletedStepIds(getOnboardingStorageKey('user-2'))).toEqual([
      ONBOARDING_STEPS[2].id,
    ]);

    // Scenario B: Switch in-place from user-2 to anonymous -> anonymous must stay 0 / 10
    authSpy.mockReturnValue(anon);
    rerender(<OnboardingPathSection onOpenExplorer={vi.fn()} />);
    expect(screen.getByText('0 / 10 (0%)')).toBeInTheDocument();
    expect(loadCompletedStepIds(getOnboardingStorageKey(null))).toEqual([]);

    // Scenario C & D: Complete step 2 as anonymous, then rapid transition anonymous -> user-1 -> user-2
    fireEvent.click(screen.getByRole('button', { name: /Mark step 2 complete/i }));
    authSpy.mockReturnValue(u1);
    rerender(<OnboardingPathSection onOpenExplorer={vi.fn()} />);
    authSpy.mockReturnValue(u2);
    rerender(<OnboardingPathSection onOpenExplorer={vi.fn()} />);

    expect(loadCompletedStepIds(getOnboardingStorageKey('user-1'))).toEqual([
      ONBOARDING_STEPS[0].id,
    ]);
    expect(loadCompletedStepIds(getOnboardingStorageKey('user-2'))).toEqual([
      ONBOARDING_STEPS[2].id,
    ]);

    // Scenario E: Reset as user-2 clears only user-2, leaving user-1 intact
    fireEvent.click(screen.getByRole('button', { name: /Reset onboarding progress/i }));
    expect(loadCompletedStepIds(getOnboardingStorageKey('user-2'))).toEqual([]);
    expect(loadCompletedStepIds(getOnboardingStorageKey('user-1'))).toEqual([
      ONBOARDING_STEPS[0].id,
    ]);
  });

  it('F-A-02: describes feat-auth-rbac accurately as stateful JSESSIONID session auth without JWT', () => {
    const authFeature = FEATURE_CATALOG.find((f) => f.id === 'feat-auth-rbac');
    expect(authFeature).toBeDefined();
    expect(authFeature!.summary).toMatch(/JSESSIONID/i);
    expect(authFeature!.summary).not.toMatch(/\bJWT\b/i);
  });

  it('F-A-03: supports URL searchParams deep-linking, invalid/unknown fallback, and Back/Forward', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(buildAuthValue(['ROLE_DEV_ADMIN']));

    // Deep-link directly to Grid Execution feature detail
    const deep = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=features&feature=feat-grid-execution']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(
        screen.getByRole('heading', { level: 2, name: 'Distributed Grid Execution & Worker Lifecycle' })
      ).toBeInTheDocument();
    });
    deep.unmount();

    // Invalid tab falls back safely to Guide Home; unknown feature falls back to catalog list
    const invalid = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=invalid-tab']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    expect(screen.getByText(/Three Ways to Navigate the Platform/i)).toBeInTheDocument();
    invalid.unmount();

    const unknownFeat = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=features&feature=does-not-exist']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Traceable Platform Features/i })).toBeInTheDocument();
    });
    unknownFeat.unmount();
  });

  it('F-A-04: ChunkErrorBoundary catches lazy/render errors and supports controlled retry & reload', () => {
    const consoleSpy = vi.spyOn(console, 'error').mockImplementation(() => {});
    const onReload = vi.fn();
    let shouldThrow = true;

    const FlakyChild: React.FC = () => {
      if (shouldThrow) throw new Error('ChunkLoadError: network failed');
      return <div>Recovered Content</div>;
    };

    render(
      <ChunkErrorBoundary sectionLabel="Test Lazy Section" onReloadPage={onReload}>
        <FlakyChild />
      </ChunkErrorBoundary>
    );

    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.getByText(/Unable to load Test Lazy Section/i)).toBeInTheDocument();

    shouldThrow = false;
    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));
    expect(screen.getByText('Recovered Content')).toBeInTheDocument();
    expect(onReload).not.toHaveBeenCalled();

    consoleSpy.mockRestore();
  });

  it('F-A-04 (Stage 3C.1): genuine rejected React.lazy() imports recover on Retry for both lazy areas and handle persistent failure', async () => {
    const consoleSpy = vi.spyOn(console, 'error').mockImplementation(() => {});

    for (const label of ['Feature-to-Code Catalog', 'Interactive Architecture Canvas']) {
      const onReload = vi.fn();
      const loader = vi
        .fn<() => Promise<{ default: React.ComponentType }>>()
        .mockRejectedValueOnce(new Error(`Failed to fetch dynamically imported module: ${label}`))
        .mockResolvedValueOnce({
          default: () => <div data-testid={`recovered-${label}`}>Loaded {label}</div>,
        });

      const handle = createRetryableLazy(loader);
      const LazyTarget = handle.Component;

      const { unmount } = render(
        <ChunkErrorBoundary sectionLabel={label} onRetry={handle.reset} onReloadPage={onReload}>
          <Suspense fallback={<div>Loading...</div>}>
            <LazyTarget />
          </Suspense>
        </ChunkErrorBoundary>
      );

      // 1. Rejected lazy import displays fallback
      await waitFor(() => {
        expect(screen.getByRole('alert')).toBeInTheDocument();
      });
      expect(loader).toHaveBeenCalledTimes(1);
      expect(onReload).not.toHaveBeenCalled();

      // 2. Activating Retry genuinely re-invokes loader and renders recovered component
      fireEvent.click(screen.getByRole('button', { name: /Retry/i }));
      await waitFor(() => {
        expect(screen.getByTestId(`recovered-${label}`)).toBeInTheDocument();
      });
      expect(loader).toHaveBeenCalledTimes(2);
      expect(onReload).not.toHaveBeenCalled();
      unmount();
    }

    // 3. Persistent failure remains recoverable via explicit Reload Page without automatic reload loop
    const persistentReload = vi.fn();
    const persistentLoader = vi
      .fn<() => Promise<{ default: React.ComponentType }>>()
      .mockRejectedValue(new Error('Persistent 404 chunk'));
    const persistentHandle = createRetryableLazy(persistentLoader);
    const PersistentLazy = persistentHandle.Component;

    render(
      <ChunkErrorBoundary
        sectionLabel="Feature-to-Code Catalog"
        onRetry={persistentHandle.reset}
        onReloadPage={persistentReload}
      >
        <Suspense fallback={<div>Loading...</div>}>
          <PersistentLazy />
        </Suspense>
      </ChunkErrorBoundary>
    );

    await waitFor(() => {
      expect(screen.getByRole('alert')).toBeInTheDocument();
    });
    expect(persistentLoader).toHaveBeenCalledTimes(1);
    expect(persistentReload).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));
    await waitFor(() => {
      expect(persistentLoader).toHaveBeenCalledTimes(2);
      expect(screen.getByRole('alert')).toBeInTheDocument();
    });
    expect(persistentReload).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: /Reload Page/i }));
    expect(persistentReload).toHaveBeenCalledTimes(1);

    consoleSpy.mockRestore();
  });

  it('clears stale ?sub= query param when switching between subsection-capable tabs', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=security&sub=authorization']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    const perfTab = await screen.findByRole('button', { name: /Performance/i });
    fireEvent.click(perfTab);

    await waitFor(() => {
      expect(
        screen.queryByText(/Unrecognized performance subsection in URL/i)
      ).not.toBeInTheDocument();
    });

    const frontendTab = screen.getByRole('button', { name: /Frontend/i });
    fireEvent.click(frontendTab);

    await waitFor(() => {
      expect(
        screen.queryByText(/Requested frontend subsection was not found/i)
      ).not.toBeInTheDocument();
    });
  });
});
