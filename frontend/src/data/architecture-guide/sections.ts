import type {
  GuideSection,
  LearningLevel,
} from './types';

export interface LearningLevelDefinition {
  id: LearningLevel;
  title: string;
  subtitle: string;
  description: string;
  audience: string;
}

export const LEARNING_LEVELS: readonly LearningLevelDefinition[] = [
  {
    id: 'understand',
    title: 'Understand',
    subtitle: 'System purpose & mental model',
    description:
      'For developers who want to understand what OpenAutomate does, its five product areas, and how major components fit together.',
    audience: 'New joiners & product-focused engineers',
  },
  {
    id: 'explore',
    title: 'Explore',
    subtitle: 'Relationships, flows & topology',
    description:
      'For developers who want to follow component relationships, Local vs. Grid execution flows, events, and container infrastructure.',
    audience: 'Full-stack & platform engineers',
  },
  {
    id: 'engineer',
    title: 'Engineer',
    subtitle: 'Source code, contracts & operations',
    description:
      'For developers who want to investigate implementation details, source references, REST APIs, database tables, tests, and ADRs.',
    audience: 'Core contributors & SREs',
  },
] as const;

export const GUIDE_SECTIONS: readonly GuideSection[] = [
  {
    id: 'system-overview',
    title: 'System Overview & Onboarding Path',
    description:
      'Platform overview across execution-core, backend Control Plane, worker fleet, React SPA, and Chrome MV3 extension, with guided developer onboarding tracks.',
    category: 'overview',
    learningLevel: 'understand',
    status: 'available',
    icon: 'compass',
    sortOrder: 1,
    plannedCapabilities: ['Developer Onboarding Path', '5-Area Module Map'],
  },
  {
    id: 'architecture-explorer',
    title: 'Architecture Explorer',
    description:
      'Three navigable views: System Context, Logical Component Architecture, and 19-container Deployment Topology, with component and relationship inspection.',
    category: 'architecture',
    learningLevel: 'explore',
    status: 'available',
    icon: 'network',
    sortOrder: 2,
    plannedCapabilities: ['3 Architecture Views', 'Textual Equivalent', 'Node & Edge Inspector'],
  },
  {
    id: 'feature-catalog',
    title: 'Feature-to-Code Catalog',
    description:
      'Searchable capability index with bidirectional traceability connecting UI components, APIs, backend services, execution-core, workers, database tables, tests, and metrics.',
    category: 'architecture',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'layers',
    sortOrder: 3,
    plannedCapabilities: ['Bidirectional Traceability', 'Global Technical Search'],
  },
  {
    id: 'data-flow-messaging',
    title: 'Data Flow, Sequences & Messaging',
    description:
      'Interactive Data Flow Explorer, deterministic 10-sequence Playback Explorer, RabbitMQ & STOMP Event Explorer, Database Transaction Flows, and Execution Lifecycle state machine.',
    category: 'execution',
    learningLevel: 'explore',
    status: 'available',
    icon: 'git-compare',
    sortOrder: 4,
    plannedCapabilities: [
      'Data Flow Explorer',
      'Sequence Playback',
      'Event & Messaging Topology',
      'DB Transaction Boundaries',
      'Execution Lifecycle',
    ],
  },
  {
    id: 'execution-engine',
    title: 'Execution Engine Deep Dive & Simulators',
    description:
      'Shared execution-core (9 TestNode subtypes, 72 ActionTypes, 8 LocatorStrategies), BrowserSessionContext lifecycle, Local vs. Grid callers, and deterministic 10-scenario simulator workbench.',
    category: 'execution',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'cpu',
    sortOrder: 5,
    plannedCapabilities: [
      'Engine Architecture',
      '7-Stage Step Pipeline',
      'Locators & 72 Actions',
      'Control Flow & Simulators',
    ],
  },
  {
    id: 'database-storage',
    title: 'Database & Storage Explorer',
    description:
      'Domain-filtered ER views of all 40 Flyway tables, SQL foreign keys, 7-tier lock ordering, Redis Cache (6379) vs. State (6380) keyspaces, and artifact filesystem storage.',
    category: 'platform',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'database',
    sortOrder: 6,
    plannedCapabilities: ['40-Table ER Explorer', 'Redis Keyspace Map', 'RabbitMQ & Artifact Storage'],
  },
  {
    id: 'security-architecture',
    title: 'Security Architecture',
    description:
      'Stateful JSESSIONID + Cookie CSRF, oat_ PAT/service-account tokens, owk_ worker bootstrap auth, ProjectSecurityService isolation, claimGeneration fencing, and log masking.',
    category: 'platform',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'shield',
    sortOrder: 7,
    plannedCapabilities: ['Auth & Session Flow', 'RBAC & Fencing Matrix', 'Threat & Findings Register'],
  },
  {
    id: 'configuration-explorer',
    title: 'Configuration Explorer',
    description:
      'Non-secret catalog of Control Plane, Worker, Vite, and Docker Compose properties, defaults, environment overrides, and consuming classes.',
    category: 'platform',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'sliders',
    sortOrder: 8,
    plannedCapabilities: ['Property Catalog', 'Environment Matrix', 'Dependency & Precedence Graph'],
  },
  {
    id: 'monitoring-observability',
    title: 'Monitoring & Observability Explorer',
    description:
      'Direct Prometheus scrapes vs. Alloy OTLP pipelines, Micrometer emitters, 27 recording rules, 20 alerts, 14 Grafana dashboards, and 16 diagnostic trees.',
    category: 'operations',
    learningLevel: 'explore',
    status: 'available',
    icon: 'activity',
    sortOrder: 9,
    plannedCapabilities: ['Scrape vs. OTLP Tracer', 'Metric-to-Panel Map', 'Rules & Diagnostics'],
  },
  {
    id: 'deployment-explorer',
    title: 'Deployment Explorer',
    description:
      '19-service, 9-network Compose production topology, Nginx TLS/auth_request routing, Jenkinsfile pipelines, and separation of legacy vs. implemented configs.',
    category: 'operations',
    learningLevel: 'explore',
    status: 'available',
    icon: 'container',
    sortOrder: 10,
    plannedCapabilities: ['9-Network Topology', '19-Service Explorer', 'CI/CD & Lifecycle Player'],
  },
  {
    id: 'troubleshooting-trees',
    title: 'Troubleshooting & Diagnostic Trees',
    description:
      '10 interactive Tier-1 diagnostic trees for queue stalls, worker auth/fencing, Playwright, Flyway, Redis, RabbitMQ, Nginx 502/504, WebSockets, and 401/403.',
    category: 'operations',
    learningLevel: 'explore',
    status: 'available',
    icon: 'stethoscope',
    sortOrder: 11,
    plannedCapabilities: ['10 Interactive Decision Trees', 'Guided Diagnostic Player', 'Cross-Stage Evidence'],
  },
  {
    id: 'adrs-glossary',
    title: 'Architecture Decisions (ADRs) & Glossary',
    description:
      'Source-reconciled Architecture Decision Records (43 entries), duplicate-number & unknown-rationale disclosures, and 18-term OpenAutomate domain glossary.',
    category: 'engineering',
    learningLevel: 'understand',
    status: 'available',
    icon: 'book-open',
    sortOrder: 12,
    plannedCapabilities: ['Reconciled ADR Browser', 'Domain Glossary'],
  },
  {
    id: 'developer-extension-guide',
    title: 'Developer Extension Guide',
    description:
      '10 step-by-step engineering playbooks including Local Dev & First Grid Execution, ActionType, LocatorStrategy, TestNode AST, Flyway, and multi-module verification.',
    category: 'engineering',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'wrench',
    sortOrder: 13,
    plannedCapabilities: ['10 Extension Playbooks', 'Local Dev & Grid Setup'],
  },
  {
    id: 'api-integration-explorer',
    title: 'API & Integration Explorer',
    description:
      'Source-grounded catalog of 37 REST controllers (220 handlers, 241 unique routes), 14 Worker-to-Control-Plane HTTP APIs, WebSocket/STOMP/SSE channels, RabbitMQ Outbox/Inbox topology, and external integrations.',
    category: 'architecture',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'network',
    sortOrder: 14,
    plannedCapabilities: ['REST & Worker API Catalog', 'WebSocket/RabbitMQ Explorer', 'End-to-End Traceability'],
  },
  {
    id: 'testing-quality-explorer',
    title: 'Testing & Quality Engineering Explorer',
    description:
      'Six testing surfaces, 24 representative suites, 9 test infrastructure dependencies, 11-stage Jenkinsfile quality gates, 8 audited gap findings, 15 traceability domains, and 12 local verification playbooks.',
    category: 'engineering',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'wrench',
    sortOrder: 15,
    plannedCapabilities: ['6-Surface Inventory', '11-Stage Jenkins Gates', '15-Domain Traceability'],
  },
  {
    id: 'performance-scalability-explorer',
    title: 'Performance, Load Testing & Scalability',
    description:
      'Seven performance-sensitive architecture areas, 4 k6 load scripts + preflight, 42 custom Micrometer metrics, 8 scrape jobs, 14 dashboards, 20 alerts, 6 scalability dimensions with explicit unknowns, and 7 playbooks.',
    category: 'operations',
    learningLevel: 'engineer',
    status: 'available',
    icon: 'activity',
    sortOrder: 16,
    plannedCapabilities: ['Load Test Inventory', 'Metrics & Dashboards', 'Scalability & Unknowns'],
  },
  {
    id: 'frontend-architecture-explorer',
    title: 'Frontend Architecture & Engineering',
    description:
      'Complete React 18 + TypeScript + Vite SPA guide: 25 route elements (20 concrete paths, 18 page files), auth/CSRF & API client, 5-tier state model, STOMP/SSE/polling resilience, 5 diagrams, 12 findings, and 16 developer workflows.',
    category: 'engineering',
    learningLevel: 'understand',
    status: 'available',
    icon: 'layers',
    sortOrder: 17,
    plannedCapabilities: ['5 Interactive Diagrams', '16 Developer Workflows', 'State, Auth & Realtime'],
  },
  {
    id: 'local-agent-desktop-architecture',
    title: 'Local Agent, Desktop GUI & Local IPC',
    description:
      'Personal Agent ("My Local PC") architecture: bundled Java 21 Spring Boot daemon, Electron + React 7-screen desktop GUI, zero-TCP Unix socket & Windows Named Pipe IPC, OS credential stores, 10 diagrams, and cross-platform packaging.',
    category: 'platform',
    learningLevel: 'explore',
    status: 'available',
    icon: 'cpu',
    sortOrder: 18,
    plannedCapabilities: ['10 Source-Grounded Diagrams', '3 Execution Targets', 'Local IPC & Packaging Matrix'],
  },
] as const;
