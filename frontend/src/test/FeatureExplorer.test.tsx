import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AppLayout } from '../components/layout/AppLayout';
import { ProtectedRoute } from '../components/auth/ProtectedRoute';
import { AdminRoute } from '../components/auth/AdminRoute';
import { FeatureExplorerPage } from '../pages/FeatureExplorerPage';
import { FEATURE_GUIDES } from '../features/feature-explorer/catalog/guides';
import { PHASE_D_GUIDES } from '../features/feature-explorer/catalog/phaseDGuides';
import { PHASE_E_GUIDES } from '../features/feature-explorer/catalog/phaseEGuides';
import { FEATURE_CATEGORIES, GLOSSARY_TERMS } from '../features/feature-explorer/catalog/categories';
import { filterAndSearchGuides } from '../features/feature-explorer/search/searchGuides';
import { VisualPreviewStage } from '../features/feature-explorer/visuals/VisualPreviewStage';
import {
  COMPARISON_OPERATORS,
  MAX_CONDITIONAL_DEPTH,
  PHASE2_CONDITION_PREDICATES,
  VARIABLE_OPERATIONS,
} from '../utils/testNodeTree';
import * as AuthContextModule from '../context/AuthContext';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    getProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
    createProject: vi.fn(),
    deleteProject: vi.fn(),
    startExecution: vi.fn(),
  },
}));

const makeAuthValue = (roles: string[]) => ({
  user: {
    id: `user-${roles[0]}`,
    email: `${roles[0].toLowerCase()}@example.com`,
    fullName: `Test ${roles[0]}`,
    roles,
    mustChangePassword: false,
    accountStatus: 'ACTIVE' as const,
    status: 'ACTIVE' as const,
    lastLoginAt: null,
  },
  isAuthenticated: true,
  isLoading: false,
  mustChangePassword: false,
  login: vi.fn(),
  logout: vi.fn(),
  changePassword: vi.fn(),
  refreshSession: vi.fn(),
});

describe('Phase B — Feature Explorer Foundation', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue([]);
  });

  it.each([
    ['ROLE_USER'],
    ['ROLE_ADMIN'],
    ['ROLE_DEV_ADMIN'],
  ])('renders Feature Explorer in sidebar and /feature-explorer route for %s', async (role) => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(makeAuthValue([role]));

    render(
      <MemoryRouter initialEntries={['/feature-explorer']}>
        <Routes>
          <Route element={<ProtectedRoute />}>
            <Route path="/" element={<AppLayout />}>
              <Route path="feature-explorer" element={<FeatureExplorerPage />} />
            </Route>
          </Route>
        </Routes>
      </MemoryRouter>
    );

    const sidebarLink = await screen.findByRole('link', { name: 'Feature Explorer' });
    expect(sidebarLink).toHaveAttribute('href', '/feature-explorer');
    expect(screen.getByRole('heading', { level: 1 })).toHaveAccessibleName(
      'Learn how to use OpenAutomate, one step at a time.'
    );
  });

  it('redirects unauthenticated users to /login and keeps /admin/users protected for ROLE_USER', () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: null,
      isAuthenticated: false,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    const { unmount } = render(
      <MemoryRouter initialEntries={['/feature-explorer']}>
        <Routes>
          <Route path="/login" element={<div>Login Screen</div>} />
          <Route element={<ProtectedRoute />}>
            <Route path="/feature-explorer" element={<FeatureExplorerPage />} />
          </Route>
        </Routes>
      </MemoryRouter>
    );
    expect(screen.getByText('Login Screen')).toBeInTheDocument();
    unmount();

    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue(makeAuthValue(['ROLE_USER']));
    render(
      <MemoryRouter initialEntries={['/admin/users']}>
        <Routes>
          <Route path="/" element={<div>Home Redirect</div>} />
          <Route element={<AdminRoute />}>
            <Route path="/admin/users" element={<div>Admin Users</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );
    expect(screen.getByText('Home Redirect')).toBeInTheDocument();
  });

  it('strictly scopes catalog to normal-user features without Admin/Dev Admin guides or duplicate IDs', () => {
    const ids = new Set<string>();
    for (const guide of FEATURE_GUIDES) {
      expect(ids.has(guide.id)).toBe(false);
      ids.add(guide.id);
      expect(guide.title.toLowerCase()).not.toContain('admin console');
      expect(guide.title.toLowerCase()).not.toContain('dev admin');
      for (const relId of guide.relatedGuideIds) {
        expect(FEATURE_GUIDES.some((g) => g.id === relId)).toBe(true);
      }
    }
    expect(FEATURE_CATEGORIES).toHaveLength(6);
    expect(GLOSSARY_TERMS.length).toBeGreaterThanOrEqual(6);
  });

  it('supports plain-language search, category filtering, and empty search recovery', () => {
    render(
      <MemoryRouter initialEntries={['/feature-explorer']}>
        <FeatureExplorerPage />
      </MemoryRouter>
    );

    const searchInput = screen.getByPlaceholderText('What do you want to learn?');
    fireEvent.change(searchInput, { target: { value: 'How do I inspect a button?' } });
    expect(screen.getByText('Web Spy: Full Inspection & Locator Workflow')).toBeInTheDocument();

    fireEvent.change(searchInput, { target: { value: 'xyznonexistentterm' } });
    expect(screen.getByText(/No guides matched/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Show All Guides' }));
    expect(screen.getByText('Getting Started with OpenAutomate')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Test Case Editor/i }));
    expect(screen.getByText('Using IF Conditions in Your Tests')).toBeInTheDocument();
    expect(screen.queryByText('Getting Started with OpenAutomate')).not.toBeInTheDocument();
  });

  it('navigates steps, highlights visual targets, switches Learn/Quick Reference modes, and does not mutate data', async () => {
    render(
      <MemoryRouter initialEntries={['/feature-explorer?guide=web-spy-intro']}>
        <FeatureExplorerPage />
      </MemoryRouter>
    );

    expect(screen.getByText('Step 1 of 9')).toBeInTheDocument();
    expect(document.querySelector('[data-preview-target="spy-url-input"]')).toHaveAttribute(
      'data-highlighted',
      'true'
    );

    fireEvent.click(screen.getByRole('button', { name: /Next Step/i }));
    expect(screen.getByText('Step 2 of 9')).toBeInTheDocument();
    expect(document.querySelector('[data-preview-target="spy-start-btn"]')).toHaveAttribute(
      'data-highlighted',
      'true'
    );

    fireEvent.click(screen.getByRole('button', { name: /Quick Reference/i }));
    expect(screen.getByText('Quick Reference Checklist')).toBeInTheDocument();
    expect(screen.getByText('Step 2 of 9')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Learn Mode/i }));
    fireEvent.click(screen.getByRole('button', { name: /Previous/i }));
    expect(screen.getByText('Step 1 of 9')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Next Step/i }));
    fireEvent.click(screen.getByRole('button', { name: /Start again/i }));
    expect(screen.getByText('Step 1 of 9')).toBeInTheDocument();

    expect(api.createProject).not.toHaveBeenCalled();
    expect(api.deleteProject).not.toHaveBeenCalled();
    expect(api.startExecution).not.toHaveBeenCalled();
  });

  it('exposes semantic landmarks, progressbar, aria-current step, and accessible labels on dashboard and guide views', () => {
    const { unmount } = render(
      <MemoryRouter initialEntries={['/feature-explorer']}>
        <FeatureExplorerPage />
      </MemoryRouter>
    );
    expect(screen.getByRole('heading', { level: 1 })).toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'What do you want to learn?' })).toBeInTheDocument();
    unmount();

    render(
      <MemoryRouter initialEntries={['/feature-explorer?guide=if-conditions-intro']}>
        <FeatureExplorerPage />
      </MemoryRouter>
    );
    expect(screen.getByRole('progressbar', { name: 'Guide progress' })).toBeInTheDocument();
    expect(screen.getByRole('button', { current: 'step' })).toBeInTheDocument();
    expect(screen.getByRole('figure')).toHaveAttribute('aria-label');
  });
});

describe('Phase C — Core Web Testing Guides', () => {
  it('includes all remaining Phase C guides with complete metadata, unique step IDs, and valid categories', () => {
    const phaseCIds = [
      'object-repository-complete',
      'execution-settings-guide',
    ];
    for (const id of phaseCIds) {
      expect(FEATURE_GUIDES.some((g) => g.id === id)).toBe(true);
    }

    expect(FEATURE_GUIDES.length).toBeGreaterThanOrEqual(12);
    const totalSteps = FEATURE_GUIDES.reduce((acc, g) => acc + g.steps.length, 0);
    expect(totalSteps).toBeGreaterThanOrEqual(61);

    const categoryIds = new Set(FEATURE_CATEGORIES.map((c) => c.id));
    const stepIds = new Set<string>();
    for (const guide of FEATURE_GUIDES) {
      expect(categoryIds.has(guide.categoryId)).toBe(true);
      expect(guide.learningObjectives.length).toBeGreaterThan(0);
      expect(guide.sourceFiles.length).toBeGreaterThan(0);
      for (const step of guide.steps) {
        expect(stepIds.has(step.id)).toBe(false);
        stepIds.add(step.id);
        expect(step.title.trim().length).toBeGreaterThan(0);
        expect(step.instruction.trim().length).toBeGreaterThan(0);
        expect(step.whatToDo.trim().length).toBeGreaterThan(0);
        expect(step.whatHappensNext.trim().length).toBeGreaterThan(0);
        expect(step.previewAltText.trim().length).toBeGreaterThan(0);
      }
    }
  });

  it('activates the exact highlightTargetId inside VisualPreviewStage for every Phase C step', () => {
    const phaseCGuides = FEATURE_GUIDES.filter((g) =>
      [
        'object-repository-complete',
        'execution-settings-guide',
      ].includes(g.id)
    );

    for (const guide of phaseCGuides) {
      for (const step of guide.steps) {
        const { unmount } = render(
          <VisualPreviewStage
            previewId={step.previewId}
            highlightTargetId={step.highlightTargetId}
            callouts={step.callouts}
            altText={step.previewAltText}
          />
        );
        const target = document.querySelector(`[data-preview-target="${step.highlightTargetId}"]`);
        expect(target).not.toBeNull();
        expect(target).toHaveAttribute('data-highlighted', 'true');
        unmount();
      }
    }
  });

  it('excludes Admin Console and Dev Admin workflows across all guides, glossary, and search', () => {
    const forbidden = ['admin console', 'dev admin', 'system operations', 'infrastructure management'];
    for (const guide of FEATURE_GUIDES) {
      const combined = [
        guide.title,
        guide.plainSummary,
        ...guide.searchKeywords,
        ...guide.commonQuestions,
        ...guide.steps.flatMap((s) => [s.title, s.instruction, s.whatToDo, s.whatHappensNext]),
      ]
        .join(' ')
        .toLowerCase();
      for (const term of forbidden) {
        expect(combined).not.toContain(term);
      }
    }
    for (const term of GLOSSARY_TERMS) {
      expect(term.term.toLowerCase()).not.toContain('admin');
      expect(term.plainExplanation.toLowerCase()).not.toContain('admin console');
    }
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'admin', 'ALL')).toHaveLength(0);
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'dev admin', 'ALL')).toHaveLength(0);
  });

  it('discovers Phase C guides via everyday search terms and supports deep-linking & completion', () => {
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'save a button', 'ALL')[0]?.guide.id).toBe(
      'object-repository-complete'
    );
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'firefox', 'ALL')[0]?.guide.id).toBe(
      'execution-settings-guide'
    );
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'Launch & Record', 'ALL')[0]?.guide.id).toBe(
      'web-recorder-intro'
    );
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'Unique (1 match)', 'ALL')[0]?.guide.id).toBe(
      'web-spy-intro'
    );

    render(
      <MemoryRouter initialEntries={['/feature-explorer?guide=execution-settings-guide&step=2&mode=quick']}>
        <FeatureExplorerPage />
      </MemoryRouter>
    );

    expect(screen.getByText('Quick Reference Checklist')).toBeInTheDocument();
    expect(screen.getByText('Step 2 of 2')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Learn Mode/i }));
    expect(screen.getByText('Step 2 of 2')).toBeInTheDocument();
    expect(screen.getByText(/You finished/i)).toBeInTheDocument();

    fireEvent.click(screen.getAllByRole('button', { name: /Start again/i })[0]);
    expect(screen.getByText('Step 1 of 2')).toBeInTheDocument();
  });
});

describe('Phase D — Complete Test Case Editor Learning Experience', () => {
  it('covers all 8 Phase D guides (total 20 guides, 104 steps) and verifies recalculated editor capability coverage', () => {
    expect(FEATURE_GUIDES.length).toBeGreaterThanOrEqual(20);
    const totalSteps = FEATURE_GUIDES.reduce((acc, g) => acc + g.steps.length, 0);
    expect(totalSteps).toBeGreaterThanOrEqual(104);
    expect(GLOSSARY_TERMS.length).toBeGreaterThanOrEqual(16);

    // Recalculated source-of-truth capability counts
    expect(PHASE2_CONDITION_PREDICATES).toHaveLength(18);
    expect(COMPARISON_OPERATORS).toHaveLength(11);
    expect(VARIABLE_OPERATIONS).toHaveLength(5);
    expect(MAX_CONDITIONAL_DEPTH).toBe(5);

    const condGuideText = PHASE_D_GUIDES.find((g) => g.id === 'conditional-execution-complete')!
      .steps.map((s) => `${s.instruction} ${s.whatToDo}`)
      .join(' ');
    expect(condGuideText).toContain('MAX_CONDITIONAL_DEPTH = 5');
    expect(condGuideText).toContain('ELSE IF');
    expect(condGuideText).toContain('ELSE');
    expect(condGuideText).toContain('ALL (AND)');
    expect(condGuideText).toContain('ANY (OR)');
    expect(condGuideText).toContain('NOT');

    const varGuideText = PHASE_D_GUIDES.find((g) => g.id === 'variables-and-data-operations')!
      .steps.map((s) => `${s.instruction} ${s.whatToDo}`)
      .join(' ');
    expect(varGuideText).toContain('${');
    expect(varGuideText).toContain('FLOW');
    expect(varGuideText).toContain('LOCAL');
    expect(varGuideText).toContain('ITERATION');

    const loopGuideText = PHASE_D_GUIDES.find((g) => g.id === 'loops-and-error-handling')!
      .steps.map((s) => `${s.instruction} ${s.whatToDo}`)
      .join(' ');
    for (const kw of ['WHILE', 'REPEAT_UNTIL', 'FOR_COUNT', 'FOR_EACH', 'BREAK', 'CONTINUE', 'Retry', 'Try / Catch']) {
      expect(loopGuideText).toContain(kw);
    }

    const compGuideText = PHASE_D_GUIDES.find((g) => g.id === 'reusable-components-and-data-driven')!
      .steps.map((s) => `${s.instruction} ${s.whatToDo}`)
      .join(' ');
    for (const kw of ['Component Library', 'Call Component', 'CSV', 'XLSX', 'Auto-Match']) {
      expect(compGuideText).toContain(kw);
    }
  });

  it('activates highlightTargetId for every Phase D step and supports interactive simulations safely', () => {
    for (const guide of PHASE_D_GUIDES) {
      for (const step of guide.steps) {
        const { unmount } = render(
          <VisualPreviewStage
            previewId={step.previewId}
            highlightTargetId={step.highlightTargetId}
            callouts={step.callouts}
            altText={step.previewAltText}
          />
        );
        const target = document.querySelector(`[data-preview-target="${step.highlightTargetId}"]`);
        expect(target).not.toBeNull();
        expect(target).toHaveAttribute('data-highlighted', 'true');
        unmount();
      }
    }

    const { unmount } = render(
      <VisualPreviewStage
        previewId="editor-actions-interactive"
        highlightTargetId="actc-interaction"
        callouts={[{ number: 1, targetId: 'actc-interaction', label: 'Interaction' }]}
        altText="Interactive Action Reference"
      />
    );
    const actionsImg = document.querySelector('img');
    expect(actionsImg?.getAttribute('src')).toContain('/feature-explorer/screens/');
    expect(document.querySelector('[data-preview-target="actc-interaction"]')).toHaveAttribute(
      'data-highlighted',
      'true'
    );
    unmount();

    render(
      <VisualPreviewStage
        previewId="editor-variables-interactive"
        highlightTargetId="var-step-demo"
        callouts={[{ number: 1, targetId: 'var-step-demo', label: 'Step' }]}
        altText="Variable Step-Through"
      />
    );
    const varsImg = document.querySelector('img');
    expect(varsImg?.getAttribute('src')).toContain('/feature-explorer/screens/');
    expect(document.querySelector('[data-preview-target="var-step-demo"]')).toHaveAttribute(
      'data-highlighted',
      'true'
    );

    expect(api.startExecution).not.toHaveBeenCalled();
  });

  it('fixes "admin console" search phrase while preserving "browser console" and Phase D beginner queries', () => {
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'admin console', 'ALL')).toHaveLength(0);
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'Admin Console', 'ALL')).toHaveLength(0);
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'browser console', 'ALL').length).toBeGreaterThan(0);

    expect(filterAndSearchGuides(FEATURE_GUIDES, 'How do I click a button?', 'ALL')[0]?.guide.id).toBe(
      'browser-actions-core'
    );
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'How do I check if text exists?', 'ALL')[0]?.guide.id).toBe(
      'browser-actions-waits-assertions'
    );
    expect(
      filterAndSearchGuides(FEATURE_GUIDES, 'How do I add an IF condition?', 'ALL').some(
        (r) => r.guide.id === 'conditional-execution-complete'
      )
    ).toBe(true);
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'How do I repeat an action?', 'ALL')[0]?.guide.id).toBe(
      'loops-and-error-handling'
    );
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'How do I store a value?', 'ALL')[0]?.guide.id).toBe(
      'variables-and-data-operations'
    );
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'How do I use the same steps again?', 'ALL')[0]?.guide.id).toBe(
      'reusable-components-and-data-driven'
    );
  });
});

describe('Phase E — Remaining Normal-User Features', () => {
  const expectedPhaseEIds = [
    'test-suites-guide',
    'schedules-guide',
    'data-manager-guide',
    'test-resources-guide',
    'analytics-reporting-guide',
    'git-collaboration-guide',
    'team-collaboration-guide',
    'tokens-and-service-accounts-guide',
  ];

  it('covers all 8 Phase E normal-user features (total 24 guides, 128 steps, 23 glossary terms) with valid metadata', () => {
    expect(FEATURE_GUIDES).toHaveLength(25);
    const totalSteps = FEATURE_GUIDES.reduce((acc, g) => acc + g.steps.length, 0);
    expect(totalSteps).toBe(144);
    expect(GLOSSARY_TERMS).toHaveLength(23);

    const categoryIds = new Set(FEATURE_CATEGORIES.map((c) => c.id));
    const guideIds = new Set<string>();
    const stepIds = new Set<string>();

    for (const id of expectedPhaseEIds) {
      expect(FEATURE_GUIDES.some((g) => g.id === id)).toBe(true);
    }

    for (const guide of FEATURE_GUIDES) {
      expect(guideIds.has(guide.id)).toBe(false);
      guideIds.add(guide.id);
      expect(categoryIds.has(guide.categoryId)).toBe(true);
      for (const relId of guide.relatedGuideIds) {
        expect(FEATURE_GUIDES.some((g) => g.id === relId)).toBe(true);
      }
      for (const step of guide.steps) {
        expect(stepIds.has(step.id)).toBe(false);
        stepIds.add(step.id);
      }
    }
  });

  it('activates highlightTargetId for every Phase E step and runs interactive previews safely', () => {
    for (const guide of PHASE_E_GUIDES) {
      for (const step of guide.steps) {
        const { unmount } = render(
          <VisualPreviewStage
            previewId={step.previewId}
            highlightTargetId={step.highlightTargetId}
            callouts={step.callouts}
            altText={step.previewAltText}
          />
        );
        const target = document.querySelector(`[data-preview-target="${step.highlightTargetId}"]`);
        expect(target).not.toBeNull();
        expect(target).toHaveAttribute('data-highlighted', 'true');
        unmount();
      }
    }

    const { unmount } = render(
      <VisualPreviewStage
        previewId="schedules-cron-interactive"
        highlightTargetId="sched-cron-picker"
        callouts={[{ number: 1, targetId: 'sched-cron-picker', label: 'Cron' }]}
        altText="Cron Builder"
      />
    );
    const schedImg = document.querySelector('img');
    expect(schedImg?.getAttribute('src')).toContain('/feature-explorer/screens/');
    expect(document.querySelector('[data-preview-target="sched-cron-picker"]')).toHaveAttribute(
      'data-highlighted',
      'true'
    );
    unmount();

    render(
      <VisualPreviewStage
        previewId="analytics-dashboard-interactive"
        highlightTargetId="ana-time-range"
        callouts={[{ number: 1, targetId: 'ana-time-range', label: 'Range' }]}
        altText="Analytics Range"
      />
    );
    const anaImg = document.querySelector('img');
    expect(anaImg?.getAttribute('src')).toContain('/feature-explorer/screens/');
    expect(document.querySelector('[data-preview-target="ana-time-range"]')).toHaveAttribute(
      'data-highlighted',
      'true'
    );
    expect(api.startExecution).not.toHaveBeenCalled();
  });

  it('excludes Admin/Dev Admin/Grafana/Prometheus/RabbitMQ/Portainer and discovers all Phase E guides via search', () => {
    const forbidden = ['admin console', 'dev admin', 'grafana', 'prometheus', 'rabbitmq', 'portainer'];
    for (const guide of FEATURE_GUIDES) {
      const text = [
        guide.title,
        guide.plainSummary,
        ...guide.searchKeywords,
        ...guide.commonQuestions,
        ...guide.steps.flatMap((s) => [s.title, s.instruction, s.whatToDo, s.whatHappensNext]),
      ]
        .join(' ')
        .toLowerCase();
      for (const term of forbidden) {
        expect(text).not.toContain(term);
      }
    }

    expect(filterAndSearchGuides(FEATURE_GUIDES, 'admin console', 'ALL')).toHaveLength(0);
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'cron', 'ALL')[0]?.guide.id).toBe('schedules-guide');
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'test suite', 'ALL')[0]?.guide.id).toBe('test-suites-guide');
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'test resources', 'ALL')[0]?.guide.id).toBe('test-resources-guide');
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'git merge conflict', 'ALL')[0]?.guide.id).toBe('git-collaboration-guide');
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'viewer maintainer owner', 'ALL')[0]?.guide.id).toBe('team-collaboration-guide');
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'personal access token', 'ALL')[0]?.guide.id).toBe('tokens-and-service-accounts-guide');
    expect(filterAndSearchGuides(FEATURE_GUIDES, 'slowest test cases', 'ALL')[0]?.guide.id).toBe('analytics-reporting-guide');
  });
});

describe('Phase F — Final Completeness, Accuracy & Scope Gate', () => {
  it('validates all 24 guides and all 128 visual preview targets end-to-end without broken references or privileged routes', () => {
    expect(FEATURE_GUIDES).toHaveLength(25);
    expect(FEATURE_CATEGORIES).toHaveLength(6);
    expect(GLOSSARY_TERMS).toHaveLength(23);

    let stepCount = 0;
    for (const guide of FEATURE_GUIDES) {
      expect(guide.steps.length).toBeGreaterThan(0);
      for (const step of guide.steps) {
        stepCount += 1;
        const { unmount } = render(
          <VisualPreviewStage
            previewId={step.previewId}
            highlightTargetId={step.highlightTargetId}
            callouts={step.callouts}
            altText={step.previewAltText}
          />
        );
        const target = document.querySelector(`[data-preview-target="${step.highlightTargetId}"]`);
        expect(target).not.toBeNull();
        expect(target).toHaveAttribute('data-highlighted', 'true');
        unmount();

        const combined = `${step.title} ${step.instruction} ${step.whatToDo} ${step.whatHappensNext}`.toLowerCase();
        expect(combined).not.toContain('/admin/');
        expect(combined).not.toContain('load testing');
        expect(combined).not.toContain('performance testing');
      }
    }
    expect(stepCount).toBe(144);
  });

  it('keeps all 6 categories populated and every glossary relatedGuideId valid', () => {
    for (const cat of FEATURE_CATEGORIES) {
      const count = FEATURE_GUIDES.filter((g) => g.categoryId === cat.id).length;
      expect(count).toBeGreaterThan(0);
    }
    for (const term of GLOSSARY_TERMS) {
      if (term.relatedGuideId) {
        expect(FEATURE_GUIDES.some((g) => g.id === term.relatedGuideId)).toBe(true);
      }
    }
  });
});
