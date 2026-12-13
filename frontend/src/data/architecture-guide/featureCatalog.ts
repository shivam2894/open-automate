import { STAGE_0_BASELINE_SHA } from './sourceLinks';
import type { FeatureCatalogEntry } from './types';

export const FEATURE_CATALOG: readonly FeatureCatalogEntry[] = [
  {
    id: 'feat-auth-rbac',
    name: 'Authentication, CSRF & Role-Based Access Control',
    summary:
      'Stateful JSESSIONID HTTP session authentication, CSRF token priming, IP lockout protection, and Dev Admin / Admin / Project RBAC.',
    overview: {
      whatItDoes:
        'Authenticates platform users, enforces CSRF protection on mutating requests, manages password changes and personal access tokens, and gates Admin and Dev Admin routes.',
      whyItExists:
        'Protects multi-project workspaces, execution controls, and operational consoles with strict role separation (ROLE_USER, ROLE_ADMIN, ROLE_DEV_ADMIN).',
      userEntryPoint: 'LoginPage (/login), Profile menu, and DevAdminRoute (/admin/*)',
      responsibilities: [
        'Prime CSRF tokens and manage session authentication via /api/v1/auth/*',
        'Enforce route-level guards (ProtectedRoute, AdminRoute, DevAdminRoute) in the SPA',
        'Enforce backend Spring Security filter chain, IP lockouts, and project memberships',
      ],
      boundaries: [
        'POST /api/v1/incidents/webhook and /api/v1/auth/bootstrap-dev-admin have explicit CSRF/permitAll rules in SecurityConfig',
        'Dev Admin consoles (/admin/architecture, logs, metrics, DLQ) require ROLE_DEV_ADMIN',
      ],
    },
    category: 'Security',
    productAreas: ['frontend', 'backend'],
    implementationTrace: [
      {
        id: 'auth-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'LoginPage & Route Guards',
        description: 'Renders login form, enforces mustChangePassword modal, and gates Admin/Dev Admin routes.',
        sourceRefs: [
          { path: 'frontend/src/pages/LoginPage.tsx', symbol: 'LoginPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/auth/DevAdminRoute.tsx', symbol: 'DevAdminRoute', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'auth-client',
        layer: 'frontend-client',
        layerLabel: 'Frontend State & API Client',
        title: 'AuthContext & authFetch',
        description: 'Primes CSRF cookie via /api/v1/auth/csrf and manages authenticated user session state.',
        sourceRefs: [
          { path: 'frontend/src/context/AuthContext.tsx', symbol: 'AuthProvider', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'frontend/src/api/client.ts', symbol: 'authFetch', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'auth-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'AuthController & ApiTokenController',
        description: 'Exposes /api/v1/auth/* and /api/v1/auth/tokens endpoints protected by Spring Security.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/AuthController.java', symbol: 'AuthController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/config/SecurityConfig.java', symbol: 'SecurityConfig', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'auth-service',
        layer: 'business-service',
        layerLabel: 'Business Service',
        title: 'AuthenticationService & SecurityAuditService',
        description: 'Validates credentials, records security audit events, and enforces project-level authorization.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/auth/AuthenticationService.java', symbol: 'AuthenticationService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/auth/SecurityAuditService.java', symbol: 'SecurityAuditService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'auth-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL Persistence',
        title: 'Users, Roles, Tokens & Audit Tables',
        description: 'Persists users, user_platform_roles, api_tokens, ip_lockout_records, and security_audit_events.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'users', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [
        { path: 'frontend/src/pages/LoginPage.tsx', symbol: 'LoginPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/pages/PersonalAccessTokensPage.tsx', symbol: 'PersonalAccessTokensPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      components: [
        { path: 'frontend/src/components/auth/DevAdminRoute.tsx', symbol: 'DevAdminRoute', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/auth/AdminRoute.tsx', symbol: 'AdminRoute', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/auth/ProtectedRoute.tsx', symbol: 'ProtectedRoute', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [
        { path: 'frontend/src/context/AuthContext.tsx', symbol: 'useAuth', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'frontend/src/api/client.ts', symbol: 'authFetch', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/AuthController.java', symbol: 'AuthController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/ApiTokenController.java', symbol: 'ApiTokenController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/auth/AuthenticationService.java', symbol: 'AuthenticationService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java', symbol: 'ProjectSecurityService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [],
      securityNotes: 'SecurityConfig configures CSRF, CORS, and role-based matchers across REST and STOMP endpoints.',
    },
    apis: [
      { method: 'GET', path: '/api/v1/auth/csrf', controller: 'AuthController', purpose: 'Prime CSRF token cookie' },
      { method: 'POST', path: '/api/v1/auth/login', controller: 'AuthController', purpose: 'Authenticate user session' },
      { method: 'GET', path: '/api/v1/auth/me', controller: 'AuthController', purpose: 'Return authenticated user profile and roles' },
      { method: 'POST', path: '/api/v1/auth/tokens', controller: 'ApiTokenController', purpose: 'Create Personal Access Token' },
    ],
    databaseRefs: [
      { table: 'users', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Core platform user accounts and credential hashes' },
      { table: 'user_platform_roles', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Platform-wide role assignments (ROLE_USER, ROLE_ADMIN, ROLE_DEV_ADMIN)' },
      { table: 'api_tokens', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Hashed Personal Access Tokens' },
      { table: 'security_audit_events', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Immutable security audit trail' },
    ],
    testRefs: [
      { path: 'frontend/src/test/AuthIntegration.test.tsx', suiteName: 'AuthIntegration', scope: 'frontend', verifies: 'Login, session refresh, and role-guarded routing flows' },
      { path: 'backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java', suiteName: 'AuthControllerIntegrationTest', scope: 'backend', verifies: 'Authentication, CSRF, and session endpoints' },
      { path: 'backend/src/test/java/com/openautomate/config/SecurityConfigurationIntegrationTest.java', suiteName: 'SecurityConfigurationIntegrationTest', scope: 'backend', verifies: 'Spring Security filter chain and endpoint authorization' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-project-management',
    name: 'Project Management & Workspace Governance',
    summary:
      'Create, import, delete, and govern automation projects, memberships, service accounts, and concurrency quotas.',
    overview: {
      whatItDoes:
        'Manages project lifecycles, workspace directory initialization on disk, project memberships, service accounts, and Admin Project Governance.',
      whyItExists:
        'Isolates test cases, object repositories, datasets, Git repositories, and execution quotas per project.',
      userEntryPoint: 'ProjectsListPage (/projects), ProjectWorkspacePage (/projects/:projectId), AdminProjectsPage (/admin/projects)',
      responsibilities: [
        'Create, import, and delete project records and workspace directories',
        'Manage per-project memberships, service accounts, and Admin ownership transfers',
        'Reconcile database project registry with filesystem workspaces',
      ],
      boundaries: [
        'Workspace filesystem directories are persisted on Control Plane projects-data volume',
        'Project creation/deletion acquires distributed project/registry locks',
      ],
    },
    category: 'Project Management',
    productAreas: ['frontend', 'backend'],
    implementationTrace: [
      {
        id: 'proj-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'ProjectsListPage & ProjectWorkspacePage',
        description: 'Project listing, creation/import modals, member management, and workspace navigation.',
        sourceRefs: [
          { path: 'frontend/src/pages/ProjectsListPage.tsx', symbol: 'ProjectsListPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'proj-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'ProjectController, ProjectMembershipController & AdminProjectController',
        description: 'Serves /api/v1/projects/*, membership, service account, and admin governance endpoints.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/ProjectController.java', symbol: 'ProjectController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/controller/AdminProjectController.java', symbol: 'AdminProjectController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'proj-service',
        layer: 'business-service',
        layerLabel: 'Business Service',
        title: 'ProjectService, ProjectRegistryService & ProjectFilesystemService',
        description: 'Coordinates DB metadata, workspace filesystem layout, and import/reconciliation workflows.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/ProjectService.java', symbol: 'ProjectService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/ProjectFilesystemService.java', symbol: 'ProjectFilesystemService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'proj-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL Persistence',
        title: 'Projects, Memberships & Quotas',
        description: 'Stores project registry, memberships, service accounts, and concurrency quotas.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'projects', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [
        { path: 'frontend/src/pages/ProjectsListPage.tsx', symbol: 'ProjectsListPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/pages/AdminProjectsPage.tsx', symbol: 'AdminProjectsPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      components: [
        { path: 'frontend/src/components/projects/CreateProjectModal.tsx', symbol: 'CreateProjectModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/projects/ProjectMembersSection.tsx', symbol: 'ProjectMembersSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [
        { path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/ProjectController.java', symbol: 'ProjectController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java', symbol: 'ProjectMembershipController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/ServiceAccountController.java', symbol: 'ServiceAccountController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/ProjectService.java', symbol: 'ProjectService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'backend/src/main/java/com/openautomate/service/ProjectImportService.java', symbol: 'ProjectImportService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [],
    },
    apis: [
      { method: 'GET', path: '/api/v1/projects', controller: 'ProjectController', purpose: 'List accessible projects' },
      { method: 'POST', path: '/api/v1/projects', controller: 'ProjectController', purpose: 'Create project and initialize workspace' },
      { method: 'GET', path: '/api/v1/admin/projects', controller: 'AdminProjectController', purpose: 'Admin governance overview of all projects' },
    ],
    databaseRefs: [
      { table: 'projects', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Project metadata and workspace identifiers' },
      { table: 'project_memberships', migration: 'V1__init_openautomate_platform.sql', responsibility: 'User roles within a project' },
      { table: 'service_accounts', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Project-scoped non-human service accounts' },
      { table: 'project_concurrency_quotas', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Concurrent execution limits per project' },
    ],
    testRefs: [
      { path: 'frontend/src/test/ProjectsListPage.test.tsx', suiteName: 'ProjectsListPage', scope: 'frontend', verifies: 'Project listing and creation/deletion workflows' },
      { path: 'frontend/src/test/AdminProjectGovernance.test.tsx', suiteName: 'AdminProjectGovernance', scope: 'frontend', verifies: 'Admin project governance and ownership transfer UI' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-test-authoring',
    name: 'Test Case & Flow Authoring',
    summary:
      'Visual authoring of structured TestNode ASTs (actions, conditionals, loops, try/catch, wait, retry, reusable components) with backend validation.',
    overview: {
      whatItDoes:
        'Enables engineers to author test cases, reusable FlowComponents, and TestSuites using a hierarchical 9-subtype TestNode flow tree.',
      whyItExists:
        'Provides deterministic, serializable browser automation flows shared identically between Local and Grid execution.',
      userEntryPoint: 'ProjectWorkspacePage -> Test Cases / Flow Components / Test Suites tabs',
      responsibilities: [
        'Edit hierarchical TestNode trees (Action, Conditional, Loop, LoopControl, TryCatch, Retry, Wait, Variable, CallComponent)',
        'Validate test case structure and object references before execution',
        'Persist test cases and reusable components to project workspaces',
      ],
      boundaries: [
        'Test cases and flow components are stored as workspace JSON files managed by filesystem services',
        'Suites and schedules are persisted in PostgreSQL',
      ],
    },
    category: 'Test Authoring',
    productAreas: ['frontend', 'backend', 'execution-core'],
    implementationTrace: [
      {
        id: 'ta-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'TestCaseEditor, ComponentLibrarySection & TestNodeTreeEditor',
        description: 'Interactive tree editor with specialized cards for actions, conditionals, loops, try/catch, wait, and component calls in both test cases and reusable FlowComponents (accessible via the Components sidebar item in AppLayout).',
        sourceRefs: [
          { path: 'frontend/src/components/tests/TestCaseEditor.tsx', symbol: 'TestCaseEditor', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/tests/ComponentLibrarySection.tsx', symbol: 'ComponentLibrarySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/tests/TestNodeTreeEditor.tsx', symbol: 'TestNodeTreeEditor', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'ta-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'TestCaseController, FlowComponentController & TestSuiteController',
        description: 'CRUD and validation endpoints for test cases, reusable flow components, and test suites.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/TestCaseController.java', symbol: 'TestCaseController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/controller/FlowComponentController.java', symbol: 'FlowComponentController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'ta-service',
        layer: 'business-service',
        layerLabel: 'Business Service',
        title: 'TestCaseService & TestCaseValidationService',
        description: 'Validates AST integrity, component parameters, and object references.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/TestCaseService.java', symbol: 'TestCaseService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/TestCaseValidationService.java', symbol: 'TestCaseValidationService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'ta-core',
        layer: 'execution-layer',
        layerLabel: 'Shared Execution Core',
        title: 'TestNode AST & FlowComponent Model',
        description: 'Defines polymorphic Jackson-annotated flow nodes shared by Control Plane and Workers.',
        sourceRefs: [
          { path: 'execution-core/src/main/java/com/openautomate/model/flow/ActionNode.java', symbol: 'ActionNode', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
          { path: 'execution-core/src/main/java/com/openautomate/model/flow/ConditionalNode.java', symbol: 'ConditionalNode', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [
        { path: 'frontend/src/components/tests/TestCaseEditor.tsx', symbol: 'TestCaseEditor', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/tests/ConditionalBlockCard.tsx', symbol: 'ConditionalBlockCard', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/suites/TestSuiteListSection.tsx', symbol: 'TestSuiteListSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [{ path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/TestCaseController.java', symbol: 'TestCaseController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/TestSuiteController.java', symbol: 'TestSuiteController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/TestCaseFilesystemService.java', symbol: 'TestCaseFilesystemService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'backend/src/main/java/com/openautomate/service/FlowComponentService.java', symbol: 'FlowComponentService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [],
    },
    executionLayerRefs: {
      coreClasses: [
        { path: 'execution-core/src/main/java/com/openautomate/model/flow/TestNode.java', symbol: 'TestNode', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
        { path: 'execution-core/src/main/java/com/openautomate/model/flow/FlowComponent.java', symbol: 'FlowComponent', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
      ],
      workerClasses: [],
      lifecycleNotes: 'execution-core defines the canonical AST serialized by backend and executed by both Local and Grid runners.',
    },
    apis: [
      { method: 'GET', path: '/api/v1/projects/{projectId}/test-cases', controller: 'TestCaseController', purpose: 'List project test cases' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/test-cases', controller: 'TestCaseController', purpose: 'Create or update test case flow' },
      { method: 'GET', path: '/api/v1/projects/{projectId}/components', controller: 'FlowComponentController', purpose: 'List reusable flow components' },
    ],
    databaseRefs: [
      { table: 'suite_executions', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Tracks suite-level runs containing test case executions' },
      { table: 'suite_schedules', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Scheduled cron triggers for test suites' },
    ],
    testRefs: [
      { path: 'frontend/src/test/TestCaseEditor.test.tsx', suiteName: 'TestCaseEditor', scope: 'frontend', verifies: 'Step editing, validation, and flow node interactions' },
      { path: 'frontend/src/test/Phase3ConditionalEditor.test.tsx', suiteName: 'Phase3ConditionalEditor', scope: 'frontend', verifies: 'Conditional branching authoring UI' },
      { path: 'execution-core/src/test/java/com/openautomate/model/flow/TestNodeSerializationTest.java', suiteName: 'TestNodeSerializationTest', scope: 'execution-core', verifies: 'Polymorphic TestNode JSON serialization parity' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-execution-core'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-core'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-object-repository',
    name: 'Object Repository Management',
    summary:
      'Centralized catalog of TestObjects with ranked multi-strategy locators, iframe ancestry, and workspace persistence.',
    overview: {
      whatItDoes:
        'Stores reusable UI element definitions (TestObject) with prioritized locator strategies (id, data-testid, css, xpath, aria, text) and frame ancestry.',
      whyItExists:
        'Decouples element selectors from test steps so locator updates propagate across all referencing test cases.',
      userEntryPoint: 'ProjectWorkspacePage -> Object Repository tab (ObjectRepositorySection)',
      responsibilities: [
        'Create, edit, inspect, and delete reusable TestObjects and their ranked locators',
        'Persist object definitions to project workspace storage',
        'Supply resolved locators to StepExecutor during test execution',
      ],
      boundaries: [
        'Object definitions are stored in the project workspace filesystem via ObjectRepositoryFilesystemService',
      ],
    },
    category: 'Object Management',
    productAreas: ['frontend', 'backend', 'execution-core'],
    implementationTrace: [
      {
        id: 'obj-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'ObjectRepositorySection & ObjectModal',
        description: 'Searchable object catalog with locator priority editing and detail inspection.',
        sourceRefs: [
          { path: 'frontend/src/components/objects/ObjectRepositorySection.tsx', symbol: 'ObjectRepositorySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/objects/ObjectModal.tsx', symbol: 'ObjectModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'obj-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'ObjectRepositoryController',
        description: 'Serves /api/v1/projects/{projectId}/objects CRUD endpoints.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java', symbol: 'ObjectRepositoryController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'obj-service',
        layer: 'business-service',
        layerLabel: 'Business Service',
        title: 'ObjectRepositoryService & ObjectRepositoryFilesystemService',
        description: 'Validates and persists TestObject definitions in the project workspace.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/ObjectRepositoryService.java', symbol: 'ObjectRepositoryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/ObjectRepositoryFilesystemService.java', symbol: 'ObjectRepositoryFilesystemService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'obj-core',
        layer: 'execution-layer',
        layerLabel: 'Shared Execution Core',
        title: 'TestObject & LocatorStrategy',
        description: 'Shared domain models for multi-strategy locator resolution and frame ancestry.',
        sourceRefs: [
          { path: 'execution-core/src/main/java/com/openautomate/model/TestObject.java', symbol: 'TestObject', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
          { path: 'execution-core/src/main/java/com/openautomate/model/LocatorStrategy.java', symbol: 'LocatorStrategy', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [
        { path: 'frontend/src/components/objects/ObjectRepositorySection.tsx', symbol: 'ObjectRepositorySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/objects/ObjectDetailModal.tsx', symbol: 'ObjectDetailModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [{ path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java', symbol: 'ObjectRepositoryController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/ObjectRepositoryService.java', symbol: 'ObjectRepositoryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    executionLayerRefs: {
      coreClasses: [
        { path: 'execution-core/src/main/java/com/openautomate/model/TestObject.java', symbol: 'TestObject', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
        { path: 'execution-core/src/main/java/com/openautomate/model/TestObjectLocator.java', symbol: 'TestObjectLocator', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
      ],
      workerClasses: [],
      lifecycleNotes: 'Execution packages bundle TestObjects so Workers resolve locators without querying Control Plane mid-step.',
    },
    apis: [
      { method: 'GET', path: '/api/v1/projects/{projectId}/objects', controller: 'ObjectRepositoryController', purpose: 'List project TestObjects' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/objects', controller: 'ObjectRepositoryController', purpose: 'Create or save TestObject' },
    ],
    databaseRefs: [],
    testRefs: [
      { path: 'frontend/src/test/ObjectRepositorySection.test.tsx', suiteName: 'ObjectRepositorySection', scope: 'frontend', verifies: 'Object repository listing, filtering, and CRUD UI' },
      { path: 'backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java', suiteName: 'ObjectRepositoryControllerIntegrationTest', scope: 'backend', verifies: 'Object repository REST persistence and security' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-execution-core'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-core'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-web-spy',
    name: 'Web Spy & Object Inspection',
    summary:
      'Live browser DOM inspection via Chrome MV3 Extension to capture elements, score locators, and save TestObjects.',
    overview: {
      whatItDoes:
        'Connects the React SPA to the Chrome MV3 extension to highlight elements on target web pages, compute ranked locators, and stage/save them into the Object Repository.',
      whyItExists:
        'Eliminates manual DevTools selector authoring by generating resilient locators across Shadow DOM and iframes.',
      userEntryPoint: 'ProjectWorkspacePage -> Web Spy tab (WebSpySection)',
      responsibilities: [
        'Start/stop live spy sessions over the Chrome extension bridge',
        'Compute canonical 8-strategy locator scores and frame ancestry',
        'Persist captured elements via WebSpyController into Object Repository',
      ],
      boundaries: [
        'Requires the Chrome MV3 extension paired to the active OpenAutomate origin',
      ],
    },
    category: 'Browser Automation',
    productAreas: ['frontend', 'backend', 'extension'],
    implementationTrace: [
      {
        id: 'spy-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'WebSpySection',
        description: 'Manages spy target URL, staged captured objects, and save-to-repository actions.',
        sourceRefs: [
          { path: 'frontend/src/components/spy/WebSpySection.tsx', symbol: 'WebSpySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'spy-ext',
        layer: 'frontend-client',
        layerLabel: 'Extension Bridge & Content Agent',
        title: 'useExtensionBridge, spy-agent & locator-engine',
        description: 'Relays spy commands via window.postMessage to the extension content script for DOM highlighting and locator scoring.',
        sourceRefs: [
          { path: 'frontend/src/hooks/useExtensionBridge.ts', symbol: 'useExtensionBridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'extension/src/content/spy-agent.ts', symbol: 'spy-agent', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'extension/src/content/locator-engine.ts', symbol: 'locator-engine', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'spy-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'WebSpyController',
        description: 'Exposes /api/v1/projects/{projectId}/spy endpoints to persist inspected elements.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/WebSpyController.java', symbol: 'WebSpyController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [{ path: 'frontend/src/components/spy/WebSpySection.tsx', symbol: 'WebSpySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      hooksAndClients: [{ path: 'frontend/src/hooks/useExtensionBridge.ts', symbol: 'useExtensionBridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/WebSpyController.java', symbol: 'WebSpyController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/ObjectRepositoryService.java', symbol: 'ObjectRepositoryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    extensionRefs: {
      modules: [
        { path: 'extension/src/content/spy-agent.ts', symbol: 'spy-agent', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'extension/src/content/spy-hud.ts', symbol: 'spy-hud', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'extension/src/content/locator-engine.ts', symbol: 'locator-engine', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'extension/src/content/frame-discovery.ts', symbol: 'frame-discovery', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      bridgeNotes: 'Communicates through webapp-bridge.ts and service-worker.ts using OPENAUTOMATE_WEBAPP origin-validated messages.',
    },
    apis: [
      { method: 'POST', path: '/api/v1/projects/{projectId}/spy', controller: 'WebSpyController', purpose: 'Save spied element to Object Repository' },
    ],
    databaseRefs: [],
    testRefs: [
      { path: 'frontend/src/test/WebSpyExtensionIntegration.test.tsx', suiteName: 'WebSpyExtensionIntegration', scope: 'frontend', verifies: 'Web Spy extension bridge event handling and object capture' },
      { path: 'extension/src/test/spy.test.ts', suiteName: 'spy.test', scope: 'extension', verifies: 'Extension spy-agent DOM inspection and HUD behavior' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'ctx-extension', 'ext-target-apps', 'log-control-plane'],
    relatedRelationshipIds: ['rel-ctx-ext-spa', 'rel-ctx-ext-targets', 'rel-log-spa-cp'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-web-recorder',
    name: 'Web Recorder & Flow Synthesis',
    summary:
      'Records live user browser interactions via Chrome MV3 Extension and synthesizes structured TestCases and TestObjects.',
    overview: {
      whatItDoes:
        'Captures clicks, typing, radios, selects, navigations, native browser dialogs (alert/confirm/prompt), and multi-tab/window switches on target web apps and converts them into OpenAutomate TestCases and Object Repository entries.',
      whyItExists:
        'Accelerates test creation by turning manual walkthroughs into maintainable, object-backed flows.',
      userEntryPoint: 'ProjectWorkspacePage -> Web Recorder tab (WebRecorderSection)',
      responsibilities: [
        'Start/pause/stop recording sessions across tracked tabs and popup windows (SWITCH_TAB, CLOSE_TAB, SWITCH_TO_MAIN_TAB)',
        'Intercept native alert/confirm/prompt dialogs via MAIN-world hook and coalesce into HANDLE_DIALOG steps',
        'Scrub sensitive inputs in recorder-agent before transmitting steps',
        'Synthesize and save TestCase + TestObject artifacts via WebRecorderController',
      ],
      boundaries: [
        'Requires paired Chrome MV3 extension; sensitive password values are redacted by recorder-agent',
      ],
    },
    category: 'Browser Automation',
    productAreas: ['frontend', 'backend', 'extension'],
    implementationTrace: [
      {
        id: 'rec-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'WebRecorderSection',
        description: 'Displays live recorded steps, target URL controls, and save-as-testcase workflow.',
        sourceRefs: [
          { path: 'frontend/src/components/recorder/WebRecorderSection.tsx', symbol: 'WebRecorderSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'rec-ext',
        layer: 'frontend-client',
        layerLabel: 'Extension Recorder Agent',
        title: 'recorder-agent, service-worker & recorder-hud',
        description: 'Captures DOM interactions (including capture-phase SELECT_RADIO, visibility-checked icon targets, and ISO-guarded calendar dates), MAIN-world native dialogs (HANDLE_DIALOG), and multi-tab/window switches across tracked tabs.',
        sourceRefs: [
          { path: 'extension/src/content/recorder-agent.ts', symbol: 'recorder-agent', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'extension/src/background/service-worker.ts', symbol: 'service-worker', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entry-point' },
          { path: 'extension/src/content/recorder-hud.ts', symbol: 'recorder-hud', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'rec-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'WebRecorderController',
        description: 'Exposes /api/v1/projects/{projectId}/recorder endpoints to save recorded steps into TestCases.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/WebRecorderController.java', symbol: 'WebRecorderController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [{ path: 'frontend/src/components/recorder/WebRecorderSection.tsx', symbol: 'WebRecorderSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      hooksAndClients: [{ path: 'frontend/src/hooks/useExtensionBridge.ts', symbol: 'useExtensionBridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/WebRecorderController.java', symbol: 'WebRecorderController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/TestCaseService.java', symbol: 'TestCaseService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    extensionRefs: {
      modules: [
        { path: 'extension/src/content/recorder-agent.ts', symbol: 'recorder-agent', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'extension/src/background/service-worker.ts', symbol: 'service-worker', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entry-point' },
        { path: 'extension/src/content/recorder-hud.ts', symbol: 'recorder-hud', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      bridgeNotes: 'Streams recorded events (including MAIN-world dialog hook messages and multi-tab/window switches) back to useExtensionBridge over chrome.runtime + postMessage.',
    },
    apis: [
      { method: 'POST', path: '/api/v1/projects/{projectId}/recorder', controller: 'WebRecorderController', purpose: 'Save recorded flow as TestCase and TestObjects' },
    ],
    databaseRefs: [],
    testRefs: [
      { path: 'frontend/src/test/WebRecorderExtensionIntegration.test.tsx', suiteName: 'WebRecorderExtensionIntegration', scope: 'frontend', verifies: 'Recorder session lifecycle and step capture' },
      { path: 'extension/src/test/recorder.test.ts', suiteName: 'recorder.test', scope: 'extension', verifies: 'Extension recorder event capture and redaction' },
      { path: 'extension/src/test/dialog-and-tabs.test.ts', suiteName: 'dialog-and-tabs.test', scope: 'extension', verifies: 'Native dialog coalescing and multi-tab/window switching' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'ctx-extension', 'ext-target-apps', 'log-control-plane'],
    relatedRelationshipIds: ['rel-ctx-ext-spa', 'rel-ctx-ext-targets', 'rel-log-spa-cp'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-extension-bridge',
    name: 'Chrome MV3 Extension Bridge & Distribution',
    summary:
      'Origin-validated pairing protocol between React SPA and Chrome MV3 Extension, plus in-app extension bundle download.',
    overview: {
      whatItDoes:
        'Pairs the OpenAutomate web app with the Chrome MV3 extension, monitors extension connection health via PING/PONG heartbeats, and serves extension downloads.',
      whyItExists:
        'Provides a secure, zero-CORS-leak bridge between the authenticated SPA and target browser tabs.',
      userEntryPoint: 'Top bar Extension status pill & ExtensionPairingModal',
      responsibilities: [
        'Manage connection states (NOT_DETECTED, DETECTED_UNPAIRED, PAIRED, CONNECTION_LOST)',
        'Validate message origins in webapp-bridge.ts and service-worker.ts',
        'Serve packaged Chrome extension ZIP via ExtensionDownloadController',
      ],
      boundaries: [
        'Extension pairing is bound to validated web app origins in extension/manifest.json and constants.ts',
      ],
    },
    category: 'Integrations',
    productAreas: ['frontend', 'backend', 'extension'],
    implementationTrace: [
      {
        id: 'ext-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'ExtensionPairingModal & Topbar Status',
        description: 'Guides users through pairing and downloading the Chrome MV3 extension.',
        sourceRefs: [
          { path: 'frontend/src/components/extension/ExtensionPairingModal.tsx', symbol: 'ExtensionPairingModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'ext-hook',
        layer: 'frontend-client',
        layerLabel: 'Frontend Bridge Hook',
        title: 'useExtensionBridge',
        description: 'Handles PING/PONG heartbeats, pairing handshake, and message routing.',
        sourceRefs: [
          { path: 'frontend/src/hooks/useExtensionBridge.ts', symbol: 'useExtensionBridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'ext-mv3',
        layer: 'execution-layer',
        layerLabel: 'Chrome MV3 Extension',
        title: 'webapp-bridge & service-worker',
        description: 'Validates origins/nonces and coordinates content scripts across browser tabs.',
        sourceRefs: [
          { path: 'extension/src/content/webapp-bridge.ts', symbol: 'webapp-bridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'extension/src/background/service-worker.ts', symbol: 'service-worker', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entry-point' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'ext-dl',
        layer: 'backend-api',
        layerLabel: 'Backend Distribution API',
        title: 'ExtensionDownloadController',
        description: 'Serves the Chrome extension package from /api/v1/downloads.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/ExtensionDownloadController.java', symbol: 'ExtensionDownloadController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [],
      components: [{ path: 'frontend/src/components/extension/ExtensionPairingModal.tsx', symbol: 'ExtensionPairingModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      hooksAndClients: [{ path: 'frontend/src/hooks/useExtensionBridge.ts', symbol: 'useExtensionBridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/ExtensionDownloadController.java', symbol: 'ExtensionDownloadController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/extension/ExtensionDistributionService.java', symbol: 'ExtensionDistributionService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    extensionRefs: {
      modules: [
        { path: 'extension/manifest.json', symbol: 'manifest.json', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' },
        { path: 'extension/src/content/webapp-bridge.ts', symbol: 'webapp-bridge', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'extension/src/background/service-worker.ts', symbol: 'service-worker', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entry-point' },
      ],
      bridgeNotes: 'Rejects untrusted origins and validates message payloads in extension/src/common/validation.ts.',
    },
    apis: [
      { method: 'GET', path: '/api/v1/downloads/openautomate-extension.zip', controller: 'ExtensionDownloadController', purpose: 'Download packaged Chrome MV3 extension' },
    ],
    databaseRefs: [],
    testRefs: [
      { path: 'frontend/src/test/ExtensionBridge.test.tsx', suiteName: 'ExtensionBridge', scope: 'frontend', verifies: 'Pairing workflow and heartbeat connection state machine' },
      { path: 'extension/src/test/pairing.test.ts', suiteName: 'pairing.test', scope: 'extension', verifies: 'Origin validation and pairing handshake' },
      { path: 'backend/src/test/java/com/openautomate/controller/ExtensionDownloadControllerTest.java', suiteName: 'ExtensionDownloadControllerTest', scope: 'backend', verifies: 'Extension package download endpoint' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'ctx-extension', 'log-control-plane'],
    relatedRelationshipIds: ['rel-ctx-ext-spa', 'rel-log-spa-cp'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-local-execution',
    name: 'Local Browser Execution (In-Process)',
    summary:
      'In-process Playwright execution inside the Control Plane via ExecutionController, ExecutionService, and FlowExecutionEngine.',
    overview: {
      whatItDoes:
        'Runs a single test case or suite locally inside the Control Plane JVM using Playwright, streaming step progress and persisting results and artifacts.',
      whyItExists:
        'Provides immediate feedback and local execution capability without requiring external Grid worker dispatch.',
      userEntryPoint: 'TestCaseEditor / TestSuiteListSection -> Run (Local mode)',
      responsibilities: [
        'Create execution record and acquire project/concurrency guards',
        'Invoke FlowExecutionEngine and StepExecutor in-process inside ExecutionService',
        'Persist Execution, StepExecutionResult, and artifact records to PostgreSQL and disk',
      ],
      boundaries: [
        'Shares FlowExecutionEngine and StepExecutor with Grid workers via execution-core',
        'Consumes Control Plane CPU/memory rather than offloading to worker containers',
      ],
    },
    category: 'Execution & Orchestration',
    productAreas: ['frontend', 'backend', 'execution-core'],
    implementationTrace: [
      {
        id: 'lexec-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'ExecutionSettingsModal & Run Trigger',
        description: 'Configures browser engine (Chromium/Firefox/WebKit), headless mode, and starts local execution.',
        sourceRefs: [
          { path: 'frontend/src/components/execution/ExecutionSettingsModal.tsx', symbol: 'ExecutionSettingsModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'lexec-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'ExecutionController',
        description: 'Accepts execution trigger and cancellation requests under /api/v1/projects/{projectId}.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/ExecutionController.java', symbol: 'ExecutionController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'lexec-service',
        layer: 'business-service',
        layerLabel: 'Control Plane Service',
        title: 'ExecutionService',
        description: 'Orchestrates in-process browser session setup, FlowExecutionEngine invocation, and result persistence.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionService.java', symbol: 'ExecutionService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'lexec-core',
        layer: 'execution-layer',
        layerLabel: 'Shared Execution Core',
        title: 'FlowExecutionEngine & StepExecutor',
        description: 'Walks the TestNode AST, resolves TestObject locators, executes Playwright actions, and records step telemetry.',
        sourceRefs: [
          { path: 'execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java', symbol: 'FlowExecutionEngine', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java', symbol: 'StepExecutor', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'lexec-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL Persistence',
        title: 'executions & step_execution_results',
        description: 'Stores execution lifecycle state, step outcomes, and locator attempts.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'executions', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [{ path: 'frontend/src/components/execution/ExecutionSettingsModal.tsx', symbol: 'ExecutionSettingsModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      hooksAndClients: [{ path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/ExecutionController.java', symbol: 'ExecutionController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionService.java', symbol: 'ExecutionService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    executionLayerRefs: {
      coreClasses: [
        { path: 'execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java', symbol: 'FlowExecutionEngine', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java', symbol: 'StepExecutor', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      workerClasses: [],
      lifecycleNotes: 'ExecutionService instantiates FlowExecutionEngine directly inside Control Plane for local runs.',
    },
    apis: [
      { method: 'POST', path: '/api/v1/projects/{projectId}/test-cases/{testCaseId}/executions', controller: 'ExecutionController', purpose: 'Start test case execution' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/executions/{executionId}/cancel', controller: 'ExecutionController', purpose: 'Cancel an active execution' },
    ],
    databaseRefs: [
      { table: 'executions', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Execution run state, mode, browser, and timestamps' },
      { table: 'step_execution_results', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Per-step status, timing, and error details' },
      { table: 'step_locator_attempts', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Locator strategy fallback attempts per step' },
    ],
    testRefs: [
      { path: 'backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java', suiteName: 'ExecutionControllerTest', scope: 'backend', verifies: 'Local execution trigger and cancellation endpoints' },
      { path: 'execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java', suiteName: 'StepExecutorTest', scope: 'execution-core', verifies: 'Step execution and locator resolution behavior' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-execution-core', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-core', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-grid-execution',
    name: 'Distributed Grid Execution & Worker Lifecycle',
    summary:
      '7-tier PostgreSQL-locked dispatch queue, outbound worker HTTP polling, fencing tokens, and remote Playwright execution.',
    overview: {
      whatItDoes:
        'Enqueues distributed runs into execution_dispatch_queue, dispatches assignments to polling headless Worker containers with fencing tokens, and manages worker registration, leases, and SIGUSR1 draining.',
      whyItExists:
        'Scales browser automation horizontally across isolated worker containers without exposing worker inbound ports.',
      userEntryPoint: 'ExecutionSettings (Grid mode), GridWorkersPage (/admin/grid/workers), GridQueuePage (/admin/grid/queue)',
      responsibilities: [
        'Enqueue and claim assignments under 7-tier PostgreSQL lock ordering',
        'Register workers, monitor heartbeats, and enforce fencing tokens on ack/start/progress/complete',
        'Stage execution packages and run FlowExecutionEngine inside RemoteExecutionRunner',
      ],
      boundaries: [
        'Workers have RabbitAutoConfiguration excluded and communicate exclusively via outbound HTTP/HTTPS polling to Control Plane',
        'Cancellation and recovery are handled by GridCancellationWatchdogService and GridExecutionRecoveryService',
      ],
    },
    category: 'Execution & Orchestration',
    productAreas: ['frontend', 'backend', 'execution-core', 'worker'],
    implementationTrace: [
      {
        id: 'grid-admin-ui',
        layer: 'ui',
        layerLabel: 'Admin Console UI',
        title: 'GridWorkersPage & GridQueuePage',
        description: 'Inspects worker fleet status, queue depth, and triggers drain/resume/purge actions.',
        sourceRefs: [
          { path: 'frontend/src/pages/admin/GridWorkersPage.tsx', symbol: 'GridWorkersPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/pages/admin/GridQueuePage.tsx', symbol: 'GridQueuePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'grid-coord',
        layer: 'business-service',
        layerLabel: 'Control Plane Coordination',
        title: 'CanonicalExecutionCoordinationService & ExecutionDispatchService',
        description: 'Enforces 7-tier lock ordering, concurrency reservations, and fenced worker assignments.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java', symbol: 'CanonicalExecutionCoordinationService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', symbol: 'ExecutionDispatchService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'grid-api',
        layer: 'backend-api',
        layerLabel: 'Grid Polling API',
        title: 'GridHandshakeController, GridWorkerController & GridAssignmentController',
        description: 'Handles /api/v1/grid/* handshake, registration, heartbeats, assignment poll/ack/start/progress/complete.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/GridAssignmentController.java', symbol: 'GridAssignmentController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/controller/GridWorkerController.java', symbol: 'GridWorkerController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'grid-worker',
        layer: 'execution-layer',
        layerLabel: 'Worker Execution Plane',
        title: 'WorkerControlPlaneClient & RemoteExecutionRunner',
        description: 'Polls Control Plane, stages ExecutionAssignmentPackage, runs FlowExecutionEngine, and reports results.',
        sourceRefs: [
          { path: 'worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java', symbol: 'WorkerControlPlaneClient', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java', symbol: 'RemoteExecutionRunner', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'grid-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL Dispatch Tables',
        title: 'execution_dispatch_queue, execution_workers & worker_session_leases',
        description: 'Persists durable dispatch queue, worker capabilities, reservations, and fenced leases.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'execution_dispatch_queue', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [
        { path: 'frontend/src/pages/admin/GridWorkersPage.tsx', symbol: 'GridWorkersPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/pages/admin/GridQueuePage.tsx', symbol: 'GridQueuePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      components: [],
      hooksAndClients: [{ path: 'frontend/src/api/gridAdmin.ts', symbol: 'fetchGridWorkers', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/GridAssignmentController.java', symbol: 'GridAssignmentController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/GridHandshakeController.java', symbol: 'GridHandshakeController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java', symbol: 'GridWorkerAdminController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java', symbol: 'CanonicalExecutionCoordinationService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', symbol: 'GridExecutionRecoveryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [
        { path: 'backend/src/main/java/com/openautomate/repository/ExecutionDispatchQueueJpaRepository.java', symbol: 'ExecutionDispatchQueueJpaRepository', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
      ],
    },
    executionLayerRefs: {
      coreClasses: [
        { path: 'execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java', symbol: 'ExecutionAssignmentPackage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'entity' },
        { path: 'execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java', symbol: 'FlowExecutionEngine', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      workerClasses: [
        { path: 'worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', symbol: 'WorkerLifecycleManager', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java', symbol: 'WorkerControlPlaneClient', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java', symbol: 'RemoteExecutionRunner', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      lifecycleNotes: 'Workers authenticate via GridHandshakeController and poll /assignments/poll over outbound HTTP/HTTPS.',
    },
    apis: [
      { method: 'POST', path: '/api/v1/grid/handshake', controller: 'GridHandshakeController', purpose: 'Worker handshake and session token issuance' },
      { method: 'POST', path: '/api/v1/grid/workers/{workerId}/assignments/poll', controller: 'GridAssignmentController', purpose: 'Worker polls for queued execution assignment' },
      { method: 'POST', path: '/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete', controller: 'GridAssignmentController', purpose: 'Submit fenced execution completion result' },
    ],
    databaseRefs: [
      { table: 'execution_dispatch_queue', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Queued and in-flight distributed execution jobs' },
      { table: 'execution_workers', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Registered worker nodes and operational status' },
      { table: 'concurrency_reservations', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Project concurrency quota reservations' },
      { table: 'worker_session_leases', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Fenced worker assignment leases' },
    ],
    testRefs: [
      { path: 'backend/src/test/java/com/openautomate/controller/GridDispatchEndToEndIntegrationTest.java', suiteName: 'GridDispatchEndToEndIntegrationTest', scope: 'backend', verifies: 'End-to-end Grid queue dispatch, claim, and completion' },
      { path: 'backend/src/test/java/com/openautomate/controller/GridAtomicFencingAndIdempotencyIntegrationTest.java', suiteName: 'GridAtomicFencingAndIdempotencyIntegrationTest', scope: 'backend', verifies: 'Fencing token rejection of stale workers' },
      { path: 'worker/src/test/java/com/openautomate/worker/execution/RemoteExecutionRunnerTest.java', suiteName: 'RemoteExecutionRunnerTest', scope: 'worker', verifies: 'Remote execution lifecycle and cancellation' },
    ],
    configAndObservability: {
      properties: ['OPENAUTOMATE_WORKER_CONTROL_PLANE_URL'],
      envVars: ['OPENAUTOMATE_WORKER_CONTROL_PLANE_URL', 'OTEL_EXPORTER_OTLP_ENDPOINT'],
      metricsOrLogs: ['WorkerGridMetricsService', 'openautomate-worker-1..3 OTLP -> Alloy'],
      sourceRefs: [
        { path: 'docker/docker-compose.yml', symbol: 'openautomate-worker-1', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' },
      ],
    },
    relatedComponentIds: ['log-control-plane', 'log-worker', 'log-execution-core', 'log-postgres', 'dep-workers'],
    relatedRelationshipIds: ['rel-log-worker-cp', 'rel-log-worker-core', 'rel-log-cp-pg', 'rel-dep-workers-cp'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-execution-progress-reporting',
    name: 'Live Execution Progress & Result Reporting',
    summary:
      'Native WebSocket STOMP streaming (/ws/executions), Redis State Pub/Sub & snapshot recovery, and PostgreSQL fallback.',
    overview: {
      whatItDoes:
        'Streams live execution step updates to the browser via STOMP WebSockets while persisting Redis snapshots and falling back to PostgreSQL when Redis lacks a terminal snapshot.',
      whyItExists:
        'Gives engineers real-time visibility into Local and Grid runs without polling loops, while guaranteeing consistent terminal state on reconnect or refresh.',
      userEntryPoint: 'ExecutionHistorySection, ExecutionResultsModal, ExecutionTreeViewer',
      responsibilities: [
        'Subscribe to /ws/executions via useExecutionStream and recover missed updates from snapshots',
        'Publish/subscribe execution state through Redis State (Port 6380)',
        'Serve historical execution analytics and PostgreSQL-backed fallback snapshots',
      ],
      boundaries: [
        'If Redis snapshot is missing or non-terminal for a finished run, ExecutionSnapshotService falls back to PostgreSQL',
      ],
    },
    category: 'Reporting & Observability',
    productAreas: ['frontend', 'backend', 'infrastructure'],
    implementationTrace: [
      {
        id: 'prog-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'ExecutionHistorySection & ExecutionResultsModal',
        description: 'Displays live and historical run statuses, step trees, and expandable failure diagnostics.',
        sourceRefs: [
          { path: 'frontend/src/components/execution/ExecutionHistorySection.tsx', symbol: 'ExecutionHistorySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/execution/ExecutionResultsModal.tsx', symbol: 'ExecutionResultsModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'prog-ws',
        layer: 'frontend-client',
        layerLabel: 'WebSocket STOMP Hook',
        title: 'useExecutionStream',
        description: 'Connects to /ws/executions over native WebSocket STOMP with snapshot recovery.',
        sourceRefs: [
          { path: 'frontend/src/hooks/useExecutionStream.ts', symbol: 'useExecutionStream', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'prog-service',
        layer: 'business-service',
        layerLabel: 'Snapshot & Analytics Services',
        title: 'ExecutionSnapshotService & ExecutionAnalyticsService',
        description: 'Maintains Redis State snapshots (with PostgreSQL terminal fallback) and project execution analytics.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionSnapshotService.java', symbol: 'ExecutionSnapshotService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/analytics/ExecutionAnalyticsService.java', symbol: 'ExecutionAnalyticsService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'prog-redis-pg',
        layer: 'persistence',
        layerLabel: 'Redis State & PostgreSQL',
        title: 'Redis State (:6380) & PostgreSQL',
        description: 'Redis State carries live Pub/Sub and snapshots; PostgreSQL holds authoritative terminal execution state.',
        sourceRefs: [
          { path: 'docker/docker-compose.yml', symbol: 'openautomate-redis-state', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [
        { path: 'frontend/src/components/execution/ExecutionHistorySection.tsx', symbol: 'ExecutionHistorySection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/execution/ExecutionTreeViewer.tsx', symbol: 'ExecutionTreeViewer', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [{ path: 'frontend/src/hooks/useExecutionStream.ts', symbol: 'useExecutionStream', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/ExecutionController.java', symbol: 'ExecutionController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java', symbol: 'ExecutionAnalyticsController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionSnapshotService.java', symbol: 'ExecutionSnapshotService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [],
    },
    apis: [
      { method: 'WS/STOMP', path: '/ws/executions', controller: 'WebSocketConfig', purpose: 'Stream real-time step and execution progress' },
      { method: 'GET', path: '/api/v1/projects/{projectId}/analytics', controller: 'ExecutionAnalyticsController', purpose: 'Query execution pass/fail trends and durations' },
    ],
    databaseRefs: [
      { table: 'executions', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Authoritative terminal status and timing fallback' },
    ],
    testRefs: [
      { path: 'frontend/src/test/ExecutionStreamRecovery.test.tsx', suiteName: 'ExecutionStreamRecovery', scope: 'frontend', verifies: 'STOMP reconnect and snapshot recovery' },
      { path: 'frontend/src/test/ExecutionAnalyticsSection.test.tsx', suiteName: 'ExecutionAnalyticsSection', scope: 'frontend', verifies: 'Analytics charts and execution summary metrics' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-redis-state', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-rstate', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-execution-artifacts',
    name: 'Execution Artifacts & Playwright Trace Viewer',
    summary:
      'Captures screenshots, videos, and Playwright traces from Local or Grid workers, persists artifact leases, and renders TraceViewerModal.',
    overview: {
      whatItDoes:
        'Uploads screenshots, videos, and Playwright trace ZIPs from workers (or local runs) to Control Plane artifacts-data storage and lets engineers inspect them in TraceViewerModal / TraceViewerSection.',
      whyItExists:
        'Gives developers visual and network-level post-mortem debugging for failed browser runs.',
      userEntryPoint: 'ExecutionResultsModal -> TraceViewerModal, and TraceViewerSection',
      responsibilities: [
        'Stream artifact uploads from Grid workers via GridArtifactService with upload lease coordination',
        'Query and serve execution artifacts via ExecutionArtifactQueryController and ImportedTraceController',
        'Render step screenshots, videos, and Playwright traces in the SPA',
      ],
      boundaries: [
        'Artifacts are stored on Control Plane artifacts-data volume with PostgreSQL lease/reconciliation tables',
      ],
    },
    category: 'Reporting & Observability',
    productAreas: ['frontend', 'backend', 'execution-core', 'worker'],
    implementationTrace: [
      {
        id: 'art-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'TraceViewerModal & TraceViewerSection',
        description: 'Displays Playwright trace timeline, screenshots, and imported trace inspection.',
        sourceRefs: [
          { path: 'frontend/src/components/execution/TraceViewerModal.tsx', symbol: 'TraceViewerModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/trace/TraceViewerSection.tsx', symbol: 'TraceViewerSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'art-api',
        layer: 'backend-api',
        layerLabel: 'Artifact Query & Upload APIs',
        title: 'ExecutionArtifactQueryController & ImportedTraceController',
        description: 'Serves execution artifacts (/api/v1/executions/{executionId}/artifacts) and imported traces.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java', symbol: 'ExecutionArtifactQueryController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/controller/ImportedTraceController.java', symbol: 'ImportedTraceController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'art-service',
        layer: 'business-service',
        layerLabel: 'Artifact Storage & Upload Service',
        title: 'GridArtifactService',
        description: 'Coordinates artifact upload leases and persists artifact files to artifacts-data.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/grid/GridArtifactService.java', symbol: 'GridArtifactService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'art-core',
        layer: 'execution-layer',
        layerLabel: 'Video & Trace Capture',
        title: 'BrowserVideoManager & WorkerControlPlaneClient',
        description: 'Captures video/trace artifacts in execution-core and uploads them from Worker.',
        sourceRefs: [
          { path: 'execution-core/src/main/java/com/openautomate/service/execution/BrowserVideoManager.java', symbol: 'BrowserVideoManager', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java', symbol: 'WorkerControlPlaneClient', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'art-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL Artifact Tables',
        title: 'execution_artifacts, imported_traces & artifact_upload_leases',
        description: 'Tracks artifact metadata, upload leases, and reconciliation claims.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'execution_artifacts', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [],
      components: [
        { path: 'frontend/src/components/execution/TraceViewerModal.tsx', symbol: 'TraceViewerModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/trace/TraceViewerSection.tsx', symbol: 'TraceViewerSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [{ path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java', symbol: 'ExecutionArtifactQueryController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/ImportedTraceController.java', symbol: 'ImportedTraceController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/grid/GridArtifactService.java', symbol: 'GridArtifactService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    apis: [
      { method: 'GET', path: '/api/v1/executions/{executionId}/artifacts', controller: 'ExecutionArtifactQueryController', purpose: 'List and download execution artifacts' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/traces/imported', controller: 'ImportedTraceController', purpose: 'Import external Playwright trace archive' },
    ],
    databaseRefs: [
      { table: 'execution_artifacts', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Metadata and storage paths for screenshots, videos, and traces' },
      { table: 'imported_traces', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Standalone imported Playwright traces' },
      { table: 'artifact_upload_leases', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Distributed artifact upload coordination leases' },
    ],
    testRefs: [
      { path: 'frontend/src/test/TraceViewer.test.tsx', suiteName: 'TraceViewer', scope: 'frontend', verifies: 'Trace viewer UI and timeline rendering' },
      { path: 'backend/src/test/java/com/openautomate/controller/GridArtifactStreamingIntegrationTest.java', suiteName: 'GridArtifactStreamingIntegrationTest', scope: 'backend', verifies: 'Worker artifact upload streaming and lease coordination' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-worker', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-worker-cp', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-git-collaboration',
    name: 'Project Git Synchronization & Versioning',
    summary:
      'JGit 7.1 repository management for commits, branches, diffs, encrypted remote credentials, fetch/pull/push, and conflict resolution.',
    overview: {
      whatItDoes:
        'Turns each project workspace into a versioned Git repository with branch management, file diffs, encrypted remote credentials, and interactive conflict resolution.',
      whyItExists:
        'Enables teams to collaborate on test cases, objects, and datasets using standard Git workflows inside OpenAutomate.',
      userEntryPoint: 'ProjectWorkspacePage -> Git Collaboration tab (GitCollaborationSection)',
      responsibilities: [
        'Inspect working tree changes, stage/commit, and view diffs',
        'Manage branches, remotes, and encrypted Git credentials',
        'Execute fetch/pull/push with JGit 7.1 and resolve merge conflicts in the UI',
      ],
      boundaries: [
        'Remote push/pull communicates with External Git Remotes over HTTPS/SSH from Control Plane',
      ],
    },
    category: 'Integrations',
    productAreas: ['frontend', 'backend'],
    implementationTrace: [
      {
        id: 'git-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'GitCollaborationSection & ConflictResolutionModal',
        description: 'Provides commit staging, DiffViewer, branch switching, remote management, and conflict resolution.',
        sourceRefs: [
          { path: 'frontend/src/components/git/GitCollaborationSection.tsx', symbol: 'GitCollaborationSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/git/ConflictResolutionModal.tsx', symbol: 'ConflictResolutionModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'git-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'ProjectGitController',
        description: 'Serves /api/v1/projects/{projectId}/git/* endpoints for status, commit, branch, remote, pull, and push.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/ProjectGitController.java', symbol: 'ProjectGitController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'git-service',
        layer: 'business-service',
        layerLabel: 'JGit Services',
        title: 'GitRepositoryService & GitCredentialEncryptionService',
        description: 'Executes JGit 7.1 operations under workspace locks and encrypts stored remote credentials.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/git/GitRepositoryService.java', symbol: 'GitRepositoryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/git/GitCredentialEncryptionService.java', symbol: 'GitCredentialEncryptionService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'git-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL & Remote Git',
        title: 'project_git_credentials & External Git Remotes',
        description: 'Stores encrypted remote credentials in PostgreSQL and syncs repositories with external Git hosts.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'project_git_credentials', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [
        { path: 'frontend/src/components/git/GitCollaborationSection.tsx', symbol: 'GitCollaborationSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/git/DiffViewer.tsx', symbol: 'DiffViewer', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [{ path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/ProjectGitController.java', symbol: 'ProjectGitController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/git/GitRepositoryService.java', symbol: 'GitRepositoryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'backend/src/main/java/com/openautomate/service/git/ProjectGitCredentialService.java', symbol: 'ProjectGitCredentialService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [],
    },
    apis: [
      { method: 'GET', path: '/api/v1/projects/{projectId}/git/status', controller: 'ProjectGitController', purpose: 'Inspect workspace Git status and changed files' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/git/commit', controller: 'ProjectGitController', purpose: 'Commit staged workspace changes' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/git/push', controller: 'ProjectGitController', purpose: 'Push commits to configured remote' },
    ],
    databaseRefs: [
      { table: 'project_git_credentials', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Encrypted HTTPS/SSH credentials for project Git remotes' },
    ],
    testRefs: [
      { path: 'frontend/src/test/GitCollaboration.test.tsx', suiteName: 'GitCollaboration', scope: 'frontend', verifies: 'Git status, commit, branch, remote, and conflict resolution UI' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'ext-git-remotes', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-ctx-platform-git', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-data-driven-testing',
    name: 'Data-Driven Datasets & Variable Mapping',
    summary:
      'CSV/Excel dataset import, grid editing, variable mapping, and immutable execution dataset snapshots.',
    overview: {
      whatItDoes:
        'Imports tabular datasets, edits rows/columns in DatasetGridEditor, maps columns to test case variables, and freezes immutable snapshots during suite/test execution.',
      whyItExists:
        'Enables repeatable data-driven test iterations across both Local and Grid execution without mutating active runs.',
      userEntryPoint: 'ProjectWorkspacePage -> Datasets tab (DatasetManagementSection)',
      responsibilities: [
        'Upload, edit, and map project datasets to test case variables',
        'Create immutable dataset_execution_snapshots when runs start',
      ],
      boundaries: [
        'Grid workers receive resolved iteration data inside ExecutionAssignmentPackage',
      ],
    },
    category: 'Test Authoring',
    productAreas: ['frontend', 'backend'],
    implementationTrace: [
      {
        id: 'data-ui',
        layer: 'ui',
        layerLabel: 'User Interface',
        title: 'DatasetManagementSection & DatasetGridEditor',
        description: 'Dataset import, spreadsheet grid editing, and variable-to-column mapping modals.',
        sourceRefs: [
          { path: 'frontend/src/components/data/DatasetManagementSection.tsx', symbol: 'DatasetManagementSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/components/data/DatasetGridEditor.tsx', symbol: 'DatasetGridEditor', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'data-api',
        layer: 'backend-api',
        layerLabel: 'Backend API',
        title: 'DatasetController',
        description: 'Serves /api/v1/projects/{projectId}/datasets/* endpoints.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/DatasetController.java', symbol: 'DatasetController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'data-service',
        layer: 'business-service',
        layerLabel: 'Dataset Services',
        title: 'ProjectDatasetService & DatasetMappingService',
        description: 'Manages dataset persistence, row editing, and variable mappings.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/data/ProjectDatasetService.java', symbol: 'ProjectDatasetService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/data/DatasetMappingService.java', symbol: 'DatasetMappingService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'data-db',
        layer: 'persistence',
        layerLabel: 'PostgreSQL Persistence',
        title: 'datasets, dataset_variable_mappings & dataset_execution_snapshots',
        description: 'Stores dataset definitions, variable bindings, and immutable execution snapshots.',
        sourceRefs: [
          { path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', symbol: 'datasets', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'migration' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [{ path: 'frontend/src/pages/ProjectWorkspacePage.tsx', symbol: 'ProjectWorkspacePage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' }],
      components: [
        { path: 'frontend/src/components/data/DatasetManagementSection.tsx', symbol: 'DatasetManagementSection', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/components/data/DatasetMappingModal.tsx', symbol: 'DatasetMappingModal', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      hooksAndClients: [{ path: 'frontend/src/api/client.ts', symbol: 'api', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
    },
    backendRefs: {
      controllers: [{ path: 'backend/src/main/java/com/openautomate/controller/DatasetController.java', symbol: 'DatasetController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' }],
      services: [{ path: 'backend/src/main/java/com/openautomate/service/data/ProjectDatasetService.java', symbol: 'ProjectDatasetService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' }],
      repositories: [],
    },
    apis: [
      { method: 'GET', path: '/api/v1/projects/{projectId}/datasets', controller: 'DatasetController', purpose: 'List project datasets' },
      { method: 'POST', path: '/api/v1/projects/{projectId}/datasets/{datasetId}/save', controller: 'DatasetController', purpose: 'Save edited dataset rows' },
    ],
    databaseRefs: [
      { table: 'datasets', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Dataset metadata and schema' },
      { table: 'dataset_variable_mappings', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Column-to-variable bindings' },
      { table: 'dataset_execution_snapshots', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Frozen dataset snapshot per execution' },
    ],
    testRefs: [
      { path: 'frontend/src/test/DatasetUploadAndManagement.test.tsx', suiteName: 'DatasetUploadAndManagement', scope: 'frontend', verifies: 'Dataset upload, grid editing, and mapping workflows' },
      { path: 'backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java', suiteName: 'DatasetControllerTest', scope: 'backend', verifies: 'Dataset REST API and persistence' },
      { path: 'backend/src/test/java/com/openautomate/controller/Phase4DataDrivenGridIsolationIntegrationTest.java', suiteName: 'Phase4DataDrivenGridIsolationIntegrationTest', scope: 'backend', verifies: 'Snapshot isolation for data-driven Grid runs' },
    ],
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-postgres'],
    relatedRelationshipIds: ['rel-log-spa-cp', 'rel-log-cp-pg'],
    evidenceStatus: 'verified',
  },
  {
    id: 'feat-admin-observability-incidents',
    name: 'Admin Observability, Incidents & DLQ Replay',
    summary:
      'Dev Admin consoles for Prometheus/Micrometer metrics, Loki log exploration, Alertmanager incident webhooks, and RabbitMQ DLQ replay.',
    overview: {
      whatItDoes:
        'Exposes system health metrics, Loki application logs, Alertmanager-driven incidents, and RabbitMQ Dead-Letter Queue inspection/replay inside the Dev Admin Console.',
      whyItExists:
        'Provides self-contained operational visibility and recovery controls for platform administrators.',
      userEntryPoint: 'Dev Admin Console (/admin/logs, /admin/metrics, /admin/incidents, /admin/dlq)',
      responsibilities: [
        'Query Prometheus/Micrometer metrics and Loki logs via AdminMetricsController and AdminLogController',
        'Ingest Alertmanager webhooks via AlertmanagerWebhookController into infrastructure_incidents',
        'Inspect and replay DLQ archive records via AdminDlqController and OutboxRelayService',
      ],
      boundaries: [
        'All Dev Admin endpoints require ROLE_DEV_ADMIN (except Alertmanager webhook /api/v1/incidents/webhook)',
      ],
    },
    category: 'Reporting & Observability',
    productAreas: ['frontend', 'backend', 'infrastructure'],
    implementationTrace: [
      {
        id: 'obs-ui',
        layer: 'ui',
        layerLabel: 'Dev Admin Console UI',
        title: 'AdminMetricsPage, AdminLogExplorerPage, IncidentsPage & DlqRecordsPage',
        description: 'Renders metrics charts, log streams, active incidents, and DLQ replay actions.',
        sourceRefs: [
          { path: 'frontend/src/pages/AdminMetricsPage.tsx', symbol: 'AdminMetricsPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/pages/admin/IncidentsPage.tsx', symbol: 'IncidentsPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
          { path: 'frontend/src/pages/admin/DlqRecordsPage.tsx', symbol: 'DlqRecordsPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'obs-api',
        layer: 'backend-api',
        layerLabel: 'Admin & Webhook APIs',
        title: 'AdminMetricsController, AdminLogController, AlertmanagerWebhookController & AdminDlqController',
        description: 'Serves operational telemetry, incident webhooks, and DLQ replay endpoints.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/controller/AdminMetricsController.java', symbol: 'AdminMetricsController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/controller/AlertmanagerWebhookController.java', symbol: 'AlertmanagerWebhookController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
          { path: 'backend/src/main/java/com/openautomate/controller/AdminDlqController.java', symbol: 'AdminDlqController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'obs-service',
        layer: 'business-service',
        layerLabel: 'Telemetry & Relay Services',
        title: 'SystemTelemetryService, LokiLogProxyService & OutboxRelayService',
        description: 'Aggregates platform metrics, queries Loki, and relays replayed DLQ events via transactional outbox.',
        sourceRefs: [
          { path: 'backend/src/main/java/com/openautomate/service/admin/SystemTelemetryService.java', symbol: 'SystemTelemetryService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/admin/LokiLogProxyService.java', symbol: 'LokiLogProxyService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
          { path: 'backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java', symbol: 'OutboxRelayService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        ],
        evidenceStatus: 'verified',
      },
      {
        id: 'obs-infra',
        layer: 'external-infra',
        layerLabel: 'Observability & Messaging Stack',
        title: 'Prometheus, Loki, Alertmanager & RabbitMQ',
        description: 'Scrapes Control Plane /actuator/prometheus, ingests OTLP via Alloy, fires incident webhooks, and hosts DLQ.',
        sourceRefs: [
          { path: 'docker/docker-compose.yml', symbol: 'openautomate-prometheus', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' },
        ],
        evidenceStatus: 'verified',
      },
    ],
    frontendRefs: {
      pages: [
        { path: 'frontend/src/pages/AdminMetricsPage.tsx', symbol: 'AdminMetricsPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
        { path: 'frontend/src/pages/AdminLogExplorerPage.tsx', symbol: 'AdminLogExplorerPage', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'component' },
      ],
      components: [],
      hooksAndClients: [
        { path: 'frontend/src/api/adminIncidents.ts', symbol: 'fetchIncidents', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
        { path: 'frontend/src/api/adminDlq.ts', symbol: 'fetchDlqRecords', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
    },
    backendRefs: {
      controllers: [
        { path: 'backend/src/main/java/com/openautomate/controller/AdminMetricsController.java', symbol: 'AdminMetricsController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
        { path: 'backend/src/main/java/com/openautomate/controller/AdminDlqController.java', symbol: 'AdminDlqController', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'controller' },
      ],
      services: [
        { path: 'backend/src/main/java/com/openautomate/service/admin/AlertmanagerIncidentWebhookService.java', symbol: 'AlertmanagerIncidentWebhookService', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'service' },
      ],
      repositories: [],
    },
    apis: [
      { method: 'GET', path: '/api/v1/admin/metrics', controller: 'AdminMetricsController', purpose: 'Fetch Control Plane and platform health metrics' },
      { method: 'POST', path: '/api/v1/incidents/webhook', controller: 'AlertmanagerWebhookController', purpose: 'Receive Alertmanager firing/resolved webhooks' },
      { method: 'GET', path: '/api/v1/admin/dlq/records', controller: 'AdminDlqController', purpose: 'List archived DLQ records for inspection/replay' },
    ],
    databaseRefs: [
      { table: 'infrastructure_incidents', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Alertmanager-backed platform incidents' },
      { table: 'dlq_archive_records', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Archived poison messages from RabbitMQ DLQ' },
      { table: 'transactional_outbox', migration: 'V1__init_openautomate_platform.sql', responsibility: 'Durable outbox events and DLQ replays' },
    ],
    testRefs: [
      { path: 'frontend/src/test/AdminMetricsPage.test.tsx', suiteName: 'AdminMetricsPage', scope: 'frontend', verifies: 'Admin metrics dashboard rendering and telemetry queries' },
      { path: 'backend/src/test/java/com/openautomate/controller/AlertmanagerWebhookControllerTest.java', suiteName: 'AlertmanagerWebhookControllerTest', scope: 'backend', verifies: 'Alertmanager webhook ingestion and incident creation' },
    ],
    configAndObservability: {
      properties: ['MANAGEMENT_SERVER_ADDRESS', 'OPENAUTOMATE_LOKI_URL'],
      envVars: ['MANAGEMENT_SERVER_ADDRESS', 'OTEL_EXPORTER_OTLP_ENDPOINT', 'OPENAUTOMATE_LOKI_URL'],
      metricsOrLogs: ['openautomate_quota_starvation_total', 'openautomate_quota_reconciliation_drift_total'],
      sourceRefs: [
        { path: 'docker/docker-compose.yml', symbol: 'MANAGEMENT_SERVER_ADDRESS', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' },
      ],
    },
    relatedComponentIds: ['ctx-browser-spa', 'log-control-plane', 'log-observability', 'log-rabbitmq', 'dep-prometheus', 'dep-alertmanager'],
    relatedRelationshipIds: ['rel-log-cp-obs', 'rel-log-cp-rmq', 'rel-dep-alert-cp'],
    evidenceStatus: 'verified',
  },
];
