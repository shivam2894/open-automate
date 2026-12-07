import type { CiQualityGapFinding, CiQualityGateStage } from './testingTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Complete inventory of all 11 stages defined in unused legacy root Jenkinsfile (454 lines).
 * Note: Jenkinsfile.deploy is the canonical, actively used deployment pipeline.
 */
export const CI_QUALITY_GATE_STAGES: readonly CiQualityGateStage[] = [
  {
    id: 'ci-stage-01-preflight',
    stageNumber: 1,
    stageName: 'Toolchain & Pre-Flight Validation',
    status: 'configured-in-jenkinsfile',
    commands: ['mvn -version', 'npm --version', 'docker --version', 'docker compose version'],
    condition: 'Always runs',
    summary:
      'Verifies Maven, Node/npm, Docker, and Docker Compose toolchain availability on the Jenkins agent.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Toolchain & Pre-Flight Validation')",
        lineRange: { start: 53, end: 72 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-02-static-analysis',
    stageNumber: 2,
    stageName: 'Static Analysis & Vulnerability Gates',
    status: 'broken-or-unconfigured',
    commands: [
      'mvn checkstyle:check spotbugs:check -B',
      'npm ci && npm run lint && npm run typecheck',
    ],
    condition: 'Always runs (parallel sub-stages)',
    summary:
      'Runs Backend Static Analysis, Frontend Lint & Typecheck, and Filesystem Dependency & Secret Scan in unused legacy Jenkinsfile. Canonical Jenkinsfile.deploy does not invoke Checkstyle/SpotBugs (not configured in pom.xml).',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Static Analysis & Vulnerability Gates')",
        lineRange: { start: 73, end: 104 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-03-surefire',
    stageNumber: 3,
    stageName: 'Backend Unit & Slice Tests (Surefire)',
    status: 'configured-in-jenkinsfile',
    commands: ['mvn clean test -B -DforkCount=2 -DreuseForks=true'],
    condition: 'Always runs',
    summary:
      'Executes Maven Surefire (*Test.java) across Maven modules. Also inadvertently runs 27 backend @SpringBootTest classes named *Test.java.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Backend Unit & Slice Tests (Surefire)')",
        lineRange: { start: 105, end: 118 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-04-failsafe',
    stageNumber: 4,
    stageName: 'Containerized Integration Tests (Failsafe)',
    status: 'configured-in-jenkinsfile',
    commands: ['mvn failsafe:integration-test failsafe:verify -B'],
    condition: 'Always runs',
    summary:
      'Runs Maven Failsafe (*IntegrationTest.java) for backend (85 @SpringBootTest suites). execution-core omits maven-failsafe-plugin so its 10 *IntegrationTest.java suites are skipped.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Containerized Integration Tests (Failsafe)')",
        lineRange: { start: 119, end: 132 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-05-frontend-vitest',
    stageNumber: 5,
    stageName: 'Frontend Vitest & Bundling',
    status: 'configured-in-jenkinsfile',
    commands: ['npm test -- --run', 'npm run build'],
    condition: 'Always runs',
    summary:
      'Runs frontend Vitest suite in jsdom and builds the production Vite bundle. Does not invoke npm run validate:guide or audit-production-assets CLI directly.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Frontend Vitest & Bundling')",
        lineRange: { start: 133, end: 144 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-06-observability-validation',
    stageNumber: 6,
    stageName: 'Observability Rule & Pipeline Validation',
    status: 'configured-in-jenkinsfile',
    commands: ['promtool / loki / alloy config checks'],
    condition: 'Always runs',
    summary:
      'Validates Prometheus alert rules, Loki configuration, and Grafana Alloy pipeline definitions.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Observability Rule & Pipeline Validation')",
        lineRange: { start: 145, end: 164 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-07-image-build-scan',
    stageNumber: 7,
    stageName: 'Image Build & Container Security Scan',
    status: 'configured-in-jenkinsfile',
    commands: [
      'docker build control-plane',
      'docker build worker',
    ],
    condition: 'Always runs',
    summary:
      'Builds control-plane and worker container images and performs container vulnerability scanning.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Image Build & Container Security Scan')",
        lineRange: { start: 165, end: 187 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-08-registry-push',
    stageNumber: 8,
    stageName: 'Registry Publication & Digest Capture',
    status: 'configured-in-jenkinsfile',
    commands: ['docker login', 'docker push', 'docker inspect RepoDigests'],
    condition: "when { branch 'main' }",
    summary:
      'Authenticates to the container registry, pushes immutable tagged images, and captures SHA-256 repo digests.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Registry Publication & Digest Capture')",
        lineRange: { start: 188, end: 218 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-09-remote-staging',
    stageNumber: 9,
    stageName: 'Remote Staging & Bundle Transfer',
    status: 'configured-in-jenkinsfile',
    commands: ['scp / ssh deployment bundle transfer'],
    condition: "when { branch 'main' }",
    summary:
      'Transfers immutable deployment bundle and manifests to the target host over SSH.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Remote Staging & Bundle Transfer')",
        lineRange: { start: 219, end: 244 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-10-transactional-deploy',
    stageNumber: 10,
    stageName: 'Transactional Deployment & Telemetry Gates',
    status: 'configured-in-jenkinsfile',
    commands: ['remote deploy & health/telemetry gate verification'],
    condition: "when { branch 'main' }",
    summary:
      'Executes transactional deployment with automated health and telemetry gate verification and rollback handling.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Transactional Deployment & Telemetry Gates')",
        lineRange: { start: 245, end: 404 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'ci-stage-11-release-promotion',
    stageNumber: 11,
    stageName: 'Release Promotion',
    status: 'configured-in-jenkinsfile',
    commands: ['docker tag ...:latest', 'docker push ...:latest'],
    condition: "when { branch 'main' }",
    summary:
      'Promotes verified control-plane and worker images to the :latest tag after deployment gates pass.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: "stage('Release Promotion')",
        lineRange: { start: 405, end: 454 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];

/**
 * Verified Stage 14A quality & CI gate gap findings (F14A-01 through F14A-08).
 */
export const CI_QUALITY_GAP_FINDINGS: readonly CiQualityGapFinding[] = [
  {
    id: 'F14A-01',
    title: 'Jenkinsfile invokes unconfigured Checkstyle & SpotBugs plugins',
    severity: 'high',
    status: 'broken-or-unconfigured',
    affectedSurfaces: ['backend', 'execution-core', 'worker'],
    summary:
      'Legacy unused root Jenkinsfile Stage 2 executes `mvn checkstyle:check spotbugs:check -B`, but neither plugin is configured in root or module POMs. Canonical Jenkinsfile.deploy does not use this gate.',
    recommendation:
      'Use Jenkinsfile.deploy as the canonical pipeline; only add Checkstyle/SpotBugs to pom.xml if legacy root Jenkinsfile is ever reactivated.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: 'mvn checkstyle:check spotbugs:check -B',
        lineRange: { start: 75, end: 79 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'pom.xml',
        symbol: 'build.plugins',
        lineRange: { start: 1, end: 160 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F14A-02',
    title: 'execution-core omits maven-failsafe-plugin (10 *IntegrationTest.java skipped)',
    severity: 'high',
    status: 'unwired-from-ci',
    affectedSurfaces: ['execution-core'],
    summary:
      'execution-core/pom.xml does not declare maven-failsafe-plugin, so 10 Playwright *IntegrationTest.java suites (72 @Test methods) are skipped by both Surefire and Failsafe.',
    recommendation:
      'Add maven-failsafe-plugin execution in execution-core/pom.xml or run them explicitly in CI with Playwright browsers installed.',
    sourceRefs: [
      {
        path: 'execution-core/pom.xml',
        symbol: 'execution-core plugins',
        lineRange: { start: 1, end: 77 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F14A-03',
    title: '27 backend @SpringBootTest classes run in Surefire instead of Failsafe',
    severity: 'medium',
    status: 'configured-in-jenkinsfile',
    affectedSurfaces: ['backend'],
    summary:
      '27 full-context @SpringBootTest classes end in *Test.java instead of *IntegrationTest.java, causing Stage 3 Surefire to require live PostgreSQL, Redis, and RabbitMQ.',
    recommendation:
      'Standardize @SpringBootTest classes to *IntegrationTest.java or document Surefire external service prerequisites clearly.',
    sourceRefs: [
      {
        path: 'backend/pom.xml',
        symbol: 'surefire / failsafe configuration',
        lineRange: { start: 1, end: 289 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F14A-04',
    title: 'Extension, Architecture Guide validator, Python ops tests, and k6 scripts unwired from Jenkinsfile',
    severity: 'high',
    status: 'unwired-from-ci',
    affectedSurfaces: ['extension', 'frontend', 'ops-and-load'],
    summary:
      'All 11 extension Vitest suites, `npm run validate:guide`, `audit-production-assets.mjs` CLI, both Python deployment unittest files, and all 4 k6 load scripts are omitted from Jenkinsfile.',
    recommendation:
      'Wire extension `npm test`, frontend `npm run validate:guide`, and Python `python3 -m unittest` into Jenkinsfile pre-build gates.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: 'Frontend Vitest & Bundling',
        lineRange: { start: 133, end: 144 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'extension/package.json',
        symbol: 'scripts.test',
        lineRange: { start: 1, end: 21 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F14A-05',
    title: 'Two 0-byte empty placeholder test files exist in backend/src/test/java',
    severity: 'low',
    status: 'broken-or-unconfigured',
    affectedSurfaces: ['backend'],
    summary:
      'ConcurrentDatasetSnapshotConsistencyTest.java and EndToEndSensitivityAndTraceSuppressionIntegrationTest.java are 0-byte files providing zero test coverage.',
    recommendation:
      'Either implement the intended test cases or remove the empty placeholder files.',
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/data/ConcurrentDatasetSnapshotConsistencyTest.java',
        symbol: 'Empty placeholder file',
        lineRange: { start: 1, end: 1 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'backend/src/test/java/com/openautomate/service/execution/EndToEndSensitivityAndTraceSuppressionIntegrationTest.java',
        symbol: 'Empty placeholder file',
        lineRange: { start: 1, end: 1 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'F14A-06',
    title: '@WebMvcTest controller slices disable Spring Security filters (addFilters = false)',
    severity: 'medium',
    status: 'configured-in-jenkinsfile',
    affectedSurfaces: ['backend'],
    summary:
      'Most of the 16 @WebMvcTest controller slice tests configure @AutoConfigureMockMvc(addFilters = false), bypassing JWT/session/CSRF filter chains.',
    recommendation:
      'Rely on full-context security integration tests (CrossProjectIdorSecurityTest, Stage8FIntegratedSecurityLifecycleTest, Stage8E*SecurityTest) for auth/RBAC verification.',
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java',
        symbol: '@WebMvcTest + @AutoConfigureMockMvc(addFilters = false)',
        lineRange: { start: 1, end: 80 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'F14A-07',
    title: 'Zero @DataJpaTest slices and zero Testcontainers despite BOM declaration',
    severity: 'low',
    status: 'manual-or-optional',
    affectedSurfaces: ['backend'],
    summary:
      'testcontainers-bom 1.20.4 is declared in root pom.xml, but no backend test uses Testcontainers or @DataJpaTest; external PostgreSQL/Redis/RabbitMQ services are required.',
    recommendation:
      'Document external service prerequisites clearly for developers or selectively adopt Testcontainers.',
    sourceRefs: [
      {
        path: 'pom.xml',
        symbol: 'testcontainers-bom 1.20.4',
        lineRange: { start: 1, end: 160 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F14A-08',
    title: 'Frontend Vitest full-suite contention requires --testTimeout=15000 (Playwright E2E active in frontend/e2e/)',
    severity: 'low',
    status: 'manual-or-optional',
    affectedSurfaces: ['frontend'],
    summary:
      'Real-browser Playwright E2E and axe-core accessibility suites now run via `npm run test:e2e` and `npm run test:e2e:a11y` (frontend/e2e/), while heavy ArchitectureGuidePage Vitest suites require --testTimeout=15000 under full-suite parallel load.',
    recommendation:
      'Always pass --testTimeout=15000 when running the full frontend Vitest suite, and run `npm run test:e2e` + `npm run test:e2e:a11y` for browser E2E verification.',
    sourceRefs: [
      {
        path: 'frontend/vite.config.ts',
        symbol: 'defineConfig.test',
        lineRange: { start: 1, end: 37 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];
