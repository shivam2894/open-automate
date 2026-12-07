import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type { SourceReference, SourceReferenceType } from '../types';
import type {
  FrontendAccessibilityEntry,
  FrontendBuildDeployEntry,
  FrontendCommandEntry,
  FrontendTestingMetrics,
  FrontendTestingTopicEntry,
} from './frontendTypes';

const dref = (
  path: string,
  symbol: string,
  start: number,
  end: number,
  referenceType: SourceReferenceType = 'config'
): SourceReference => ({
  path,
  symbol,
  lineRange: { start, end },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType,
});

export const FRONTEND_TESTING_METRICS: FrontendTestingMetrics = {
  testFiles: 85,
  unitTsFiles: 5,
  componentTsxFiles: 80,
  declaredTestCalls: 665,
  executedTestCases: 673,
  skippedTests: 0,
  todoTests: 0,
  usesMocks: true,
  realBrowserTests: 0,
  automatedA11yTests: 0,
  countMethodology:
    '85 files in frontend/src/test/ (5 .test.ts + 80 .test.tsx, excluding setup.ts) declare 664 it()/test() calls plus 1 it.each([...]) with 9 parameterized cases = 673 executed test cases (0 skipped, 0 todo).',
  evidenceStatus: 'VERIFIED',
  sourceRefs: [
    dref('frontend/vite.config.ts', 'test config', 31, 36, 'config'),
    dref('frontend/src/test/setup.ts', 'setupFiles', 1, 8, 'test'),
  ],
};

export const FRONTEND_TESTING_TOPICS: readonly FrontendTestingTopicEntry[] = [
  {
    id: 'test-topic-vitest-jsdom',
    title: 'Vitest + React Testing Library + jsdom Runner',
    plainLanguageExplanation:
      'Tests run in Node using Vitest 2.1.5 with a simulated browser DOM (jsdom 25.0.1), global matchers from @testing-library/jest-dom, and automatic cleanup after every test.',
    keyFilesAndPatterns: [
      'frontend/vite.config.ts (test.globals: true, environment: "jsdom", css: true)',
      'frontend/src/test/setup.ts (afterEach(cleanup))',
    ],
    evidenceStatus: 'VERIFIED',
    sourceRefs: [
      dref('frontend/vite.config.ts', 'test block', 31, 36, 'config'),
      dref('frontend/src/test/setup.ts', 'cleanup', 1, 8, 'test'),
    ],
  },
  {
    id: 'test-topic-mocking',
    title: 'API, Fetch & Browser API Mocking Conventions',
    plainLanguageExplanation:
      'Vitest integration tests mock ../api/client via vi.mock() in jsdom, whereas real-browser Playwright E2E and @axe-core/playwright accessibility tests (frontend/e2e/, npm run test:e2e, npm run test:e2e:a11y) run in Chromium against Vite with deterministic page.route() API fixtures (e2e/fixtures/mockApi.ts).',
    keyFilesAndPatterns: [
      'vi.mock("../api/client") + vi.mocked(api.*)',
      'frontend/playwright.config.ts + frontend/e2e/*.spec.ts (Chromium + axe-core)',
    ],
    knownGap: 'Playwright browser E2E and axe-core tests run against deterministic mocked API routes rather than a live Control Plane/Nginx stack.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'testing devDeps', 31, 45, 'config')],
  },
  {
    id: 'test-topic-ts-exclusion',
    title: 'TypeScript Production vs. Test & E2E Coverage',
    plainLanguageExplanation:
      'frontend/tsconfig.json excludes src/test and **/*.test.* from production tsc builds, while frontend/tsconfig.test.json (npm run typecheck:test) and frontend/tsconfig.e2e.json (npm run typecheck:e2e) typecheck Vitest and Playwright suites with full strictness; npm run typecheck runs both prod and test checks.',
    keyFilesAndPatterns: [
      'frontend/tsconfig.json exclude array (line 29)',
      'frontend/tsconfig.test.json & frontend/tsconfig.e2e.json (npm run typecheck)',
    ],
    knownGap: 'Resolved in Stage 17B.1 (F16A-05): production and test suites are both typechecked under strict settings.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/tsconfig.json', 'exclude', 28, 30, 'config')],
  },
];

export const FRONTEND_BUILD_DEPLOYMENT: readonly FrontendBuildDeployEntry[] = [
  {
    id: 'build-vite-config',
    stage: 'vite-config',
    title: 'Vite 5 Build, Manual Chunking & Dev Proxy',
    plainLanguageExplanation:
      'Vite resolves @ -> ./src, splits @xyflow/react into its own "reactflow" chunk, leaves source maps disabled by default, and proxies /api to localhost:8080 in dev.',
    keyBehaviors: [
      'manualChunks: { reactflow: ["@xyflow/react"] }',
      'React.lazy route split for ArchitectureGuidePage + 14 guide section splits',
      'Dev server port 5173 proxying /api -> http://localhost:8080 (no /ws proxy)',
    ],
    relatedFindings: ['F16A-10'],
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/vite.config.ts', 'defineConfig', 6, 37, 'config')],
  },
  {
    id: 'build-ts-config',
    stage: 'typescript-config',
    title: 'Strict TypeScript Configuration',
    plainLanguageExplanation:
      'Uses ES2020 target, bundler module resolution, react-jsx transform, and strict compiler checks (strict, noUnusedLocals, noUnusedParameters, noFallthroughCasesInSwitch).',
    keyBehaviors: ['noEmit: true (Vite handles bundling after tsc checks types)'],
    relatedFindings: ['F16A-05'],
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/tsconfig.json', 'compilerOptions', 2, 27, 'config')],
  },
  {
    id: 'build-env-vars',
    stage: 'env-vars',
    title: 'Build-Time Vite Environment Variables',
    plainLanguageExplanation:
      'Only two VITE_* variables are read in frontend/src: VITE_REPO_BLOB_URL and dev-only VITE_LOCAL_WORKSPACE_ROOT in sourceLinks.ts. API calls always use relative /api/v1.',
    keyBehaviors: ['No VITE_API_URL needed because Nginx serves SPA and proxies /api on the same origin.'],
    relatedFindings: [],
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/src/api/client.ts', 'BASE_URL', 125, 125, 'service')],
  },
  {
    id: 'deploy-nginx-routing',
    stage: 'nginx-routing',
    title: 'Nginx SPA Fallback, WebSocket Proxy & Admin Consoles',
    plainLanguageExplanation:
      'Nginx serves /var/www/frontend/current, falls back / and /admin routes to /index.html, upgrades /ws/ for STOMP WebSockets, proxies /api/, and guards Grafana/RabbitMQ/Portainer with auth_request.',
    keyBehaviors: [
      'try_files $uri $uri/ /index.html on location / and location /admin',
      'proxy_read_timeout 3600s and proxy_buffering off on /ws/',
      'Strips X-Auth-User / X-Auth-Role / X-WEBAUTH-USER before forwarding to backend',
    ],
    relatedFindings: ['F16A-07', 'F16A-08'],
    evidenceStatus: 'VERIFIED',
    sourceRefs: [
      dref('docker/nginx/conf.d/default.conf', 'SPA fallback & WS/API proxies', 70, 120, 'config'),
      dref('docker/nginx/conf.d/default.conf', 'auth_request verify-dev-admin', 218, 255, 'config'),
    ],
  },
  {
    id: 'deploy-jenkins-stage4',
    stage: 'jenkins-deploy',
    title: 'Jenkinsfile.deploy Stage 4 (Deploy Frontend SPA)',
    plainLanguageExplanation:
      'When REDEPLOY_FRONTEND is enabled, Jenkins builds dist via node:20-alpine (npm ci && npm run build), transfers frontend-dist.tar.gz to the VM, extracts to releases/0.1.0, updates current symlink, and reloads Nginx.',
    keyBehaviors: [
      'Strips macOS ._* AppleDouble files before reload',
      'chown -R 101:101 for Nginx worker permissions',
      'Zero-downtime symlink swap + nginx -s reload',
    ],
    relatedFindings: ['F16A-09'],
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('Jenkinsfile.deploy', 'Deploy Frontend SPA', 172, 217, 'config')],
  },
];

export const FRONTEND_ACCESSIBILITY_ITEMS: readonly FrontendAccessibilityEntry[] = [
  {
    id: 'a11y-semantic-landmarks',
    topic: 'semantic-html',
    title: 'Semantic Landmarks (<aside>, <nav>, <main>, <header>)',
    verifiedState: 'AppLayout uses semantic <aside>, <nav>, <main>, and <header> landmarks; guide and metrics tabs add aria-label on <nav>.',
    limitationOrBoundary: 'No automated axe-core CI audit is configured; WCAG compliance is NOT claimed.',
    evidenceStatus: 'PARTIALLY VERIFIED',
    sourceRefs: [
      dref('frontend/src/components/layout/AppLayout.tsx', 'landmarks', 259, 265, 'component'),
      dref('frontend/src/pages/admin/ArchitectureGuidePage.tsx', 'nav aria-label', 745, 755, 'component'),
    ],
  },
  {
    id: 'a11y-keyboard-focus',
    topic: 'keyboard-focus',
    title: 'Keyboard Escape Handling & Focus Rings',
    verifiedState: 'AppLayout closes switcher/user menus on Escape; inputs and buttons use focus:ring / focus-visible:ring-2 and aria-current="page".',
    limitationOrBoundary: 'Focus trapping inside every custom modal has not been exhaustively audited across all 245 components.',
    evidenceStatus: 'PARTIALLY VERIFIED',
    sourceRefs: [
      dref('frontend/src/components/layout/AppLayout.tsx', 'Escape handler', 188, 198, 'component'),
      dref('frontend/src/styles/design-system.tsx', 'input focus rings', 44, 52, 'config'),
    ],
  },
  {
    id: 'a11y-reduced-motion',
    topic: 'reduced-motion',
    title: 'prefers-reduced-motion Compliance',
    verifiedState: 'index.css disables .tour-progress under @media (prefers-reduced-motion: reduce); LoginPage uses <MotionConfig reducedMotion="user">; Architecture Guide explorers check window.matchMedia.',
    limitationOrBoundary: 'Verified in inspected motion components.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/src/index.css', 'prefers-reduced-motion', 90, 105, 'config')],
  },
  {
    id: 'a11y-responsive-nav',
    topic: 'responsive-nav',
    title: 'Desktop Collapsible Sidebar vs Mobile Drawer Gap',
    verifiedState: 'AppLayout sidebar toggles between w-64 and w-16 persisted in localStorage.',
    limitationOrBoundary: 'No mobile slide-over drawer/hamburger navigation exists for narrow viewports (Gap F16A-11).',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [rrefNav('frontend/src/components/layout/AppLayout.tsx', 'sidebar collapse', 259, 290)],
  },
  {
    id: 'a11y-accesslens-separate',
    topic: 'accesslens-boundary',
    title: 'AccessLens Not Present / Not Merged',
    verifiedState: 'Confirmed AccessLens is absent from frontend/ and extension/ (0 repository matches).',
    limitationOrBoundary: 'Do not document or expect AccessLens accessibility tooling inside this repo.',
    evidenceStatus: 'NOT FOUND IN CURRENT REPOSITORY',
    absenceNote: 'Repo-wide grep for "AccessLens" returned 0 matches.',
    sourceRefs: [],
  },
];

function rrefNav(path: string, symbol: string, start: number, end: number): SourceReference {
  return dref(path, symbol, start, end, 'component');
}

export const FRONTEND_COMMAND_CATALOG: readonly FrontendCommandEntry[] = [
  {
    id: 'cmd-npm-dev',
    command: 'npm run dev',
    category: 'npm-script',
    workingDirectory: 'frontend/',
    purpose: 'Start Vite dev server on port 5173 with /api -> http://localhost:8080 proxy.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'scripts.dev', 7, 7, 'config')],
  },
  {
    id: 'cmd-npm-typecheck',
    command: 'npm run typecheck',
    category: 'npm-script',
    workingDirectory: 'frontend/',
    purpose: 'Run tsc --noEmit (alias of npm run lint) across non-test source files.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'scripts.typecheck', 8, 9, 'config')],
  },
  {
    id: 'cmd-npm-test',
    command: 'npm test',
    category: 'npm-script',
    workingDirectory: 'frontend/',
    purpose: 'Execute all 85 Vitest suites (673 cases) once via vitest run.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'scripts.test', 12, 12, 'config')],
  },
  {
    id: 'cmd-npm-validate-guide',
    command: 'npm run validate:guide',
    category: 'npm-script',
    workingDirectory: 'frontend/',
    purpose: 'Bundle Architecture Guide TypeScript catalogs and validate all stage invariants and line ranges.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'scripts.validate:guide', 14, 14, 'config')],
  },
  {
    id: 'cmd-npm-build',
    command: 'npm run build',
    category: 'npm-script',
    workingDirectory: 'frontend/',
    purpose: 'Run tsc && vite build to produce production bundle under frontend/dist/.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'scripts.build', 10, 10, 'config')],
  },
  {
    id: 'cmd-direct-audit-assets',
    command: 'node scripts/audit-production-assets.mjs',
    category: 'direct-executable',
    workingDirectory: 'frontend/',
    purpose: 'Audit production bundle assets after npm run build.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/vite.config.ts', 'build output', 13, 21, 'config')],
  },
  {
    id: 'cmd-seq-full-verify',
    command: 'npx tsc --noEmit && npm run validate:guide && npm test && npm run build',
    category: 'recommended-sequence',
    workingDirectory: 'frontend/',
    purpose: 'Full pre-PR verification sequence covering types, guide metadata, Vitest suite, and Vite production build.',
    evidenceStatus: 'VERIFIED',
    sourceRefs: [dref('frontend/package.json', 'scripts', 6, 15, 'config')],
  },
  {
    id: 'cmd-unsupported-e2e',
    command: 'npm run test:e2e / npx playwright test (in frontend/)',
    category: 'unsupported',
    workingDirectory: 'frontend/',
    purpose: 'Not supported: frontend/package.json has no Playwright/Cypress E2E script or dependency.',
    evidenceStatus: 'NOT FOUND IN CURRENT REPOSITORY',
    sourceRefs: [dref('frontend/package.json', 'scripts & devDependencies', 6, 46, 'config')],
  },
];
