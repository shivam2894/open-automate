export type LocalAgentSubSectionId =
  | 'overview'
  | 'execution-targets'
  | 'ipc-security'
  | 'lifecycle-credentials'
  | 'packaging-distribution'
  | 'diagrams-verification';

export type VerificationBadgeStatus = 'IMPLEMENTED' | 'TESTED' | 'NOT VERIFIED';

export interface LocalAgentDiagramNode {
  id: string;
  label: string;
  sublabel: string;
  layer: 'user' | 'desktop' | 'ipc' | 'control-plane' | 'data' | 'execution';
  x: number;
  y: number;
}

export interface LocalAgentDiagramEdge {
  from: string;
  to: string;
  protocol: string;
  trustBoundary?: boolean;
}

export interface LocalAgentDiagramSpec {
  id: string;
  number: number;
  title: string;
  summary: string;
  sourceBasis: string[];
  nodes: LocalAgentDiagramNode[];
  edges: LocalAgentDiagramEdge[];
  accessibleDescription: string;
}

export interface ExecutionTargetComparisonRow {
  target: 'LOCAL_ENGINE' | 'DISTRIBUTED_GRID' | 'PERSONAL_AGENT';
  displayName: string;
  runtimeLocation: string;
  dispatchMechanism: string;
  networkBoundary: string;
  suiteBehavior: string;
  sourceRef: string;
}

export interface PlatformVerificationRow {
  platform: string;
  artifact: string;
  ipcTransport: string;
  credentialStore: string;
  buildStatus: VerificationBadgeStatus;
  cliStatus: VerificationBadgeStatus;
  guiStatus: VerificationBadgeStatus;
  notes: string;
}

export interface TraceabilityModuleEntry {
  area: string;
  modulePath: string;
  keySymbols: string[];
  responsibility: string;
}

export const EXECUTION_TARGET_COMPARISON: readonly ExecutionTargetComparisonRow[] = [
  {
    target: 'LOCAL_ENGINE',
    displayName: 'Local Engine',
    runtimeLocation: 'Control Plane JVM (`backend/`) running `execution-core` in-process',
    dispatchMechanism: 'Direct synchronous/async backend execution without Grid dispatch queue',
    networkBoundary: 'Executes inside server container/host network',
    suiteBehavior: 'Default fallback for historical NULL `execution_target` rows; `distributed=false` -> `LOCAL_ENGINE`, `distributed=null` -> `hasActiveWorkers()` heuristic; `SHARED_SESSION` restricted strictly to `LOCAL_ENGINE`',
    sourceRef: 'backend/src/main/java/com/openautomate/service/execution/ExecutionTargetResolver.java',
  },
  {
    target: 'DISTRIBUTED_GRID',
    displayName: 'Distributed Grid',
    runtimeLocation: 'Shared `worker/` container fleet polling `/api/v1/grid/workers/*`',
    dispatchMechanism: 'Enqueued in `execution_dispatch_queue` (`target_scope = SHARED_GRID`); any eligible shared worker claims',
    networkBoundary: 'Outbound HTTPS polling only; zero inbound ports; no DB/Redis/RabbitMQ access',
    suiteBehavior: 'Suites fan out child executions across eligible shared Grid workers',
    sourceRef: 'backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java',
  },
  {
    target: 'PERSONAL_AGENT',
    displayName: 'My Local PC (Personal Agent)',
    runtimeLocation: 'User workstation (`local-agent/` Java 21 daemon + Playwright) managed by `local-agent-gui`',
    dispatchMechanism: 'Enqueued in `execution_dispatch_queue` (`target_scope = PERSONAL_AGENT`, `target_owner_user_id`, `target_worker_id`)',
    networkBoundary: 'Outbound HTTPS to `/api/v1/local-agents/runtime/{workerId}/*`; zero inbound TCP; accesses user localhost/VPN apps',
    suiteBehavior: 'Pinned to the user’s selected `target_worker_id` for the entire Test Suite; `SHARED_SESSION` rejected; scheduled `PERSONAL_AGENT` runs deferred in V1',
    sourceRef: 'backend/src/main/java/com/openautomate/service/localagent/PersonalAgentLifecycleService.java',
  },
] as const;

export const PLATFORM_VERIFICATION_MATRIX: readonly PlatformVerificationRow[] = [
  {
    platform: 'macOS Intel (x86_64)',
    artifact: 'openautomate-local-agent-<ver>-macos-x86_64.dmg',
    ipcTransport: 'Unix domain socket (`<stateDir>/agent.sock`, 0600) + `ipc.token`',
    credentialStore: 'macOS Keychain (`MacOsKeychainCredentialStoreProvider`)',
    buildStatus: 'TESTED',
    cliStatus: 'TESTED',
    guiStatus: 'TESTED',
    notes: 'Interactive 7-screen Electron GUI, Unix socket IPC, Coexistence A–E, and Real-Backend E2E verified (Phases G2, G3, 7). Unsigned DEVELOPMENT build.',
  },
  {
    platform: 'Windows x86-64',
    artifact: 'openautomate-local-agent-<ver>-windows-x86_64.msi',
    ipcTransport: 'Win32 Named Pipe (`\\\\.\\pipe\\openautomate-local-agent-<hash>`, SDDL `O:BAG:DUD:(A;;FA;;;OW)`)',
    credentialStore: 'Windows Credential Manager (`WindowsCredentialStoreProvider`)',
    buildStatus: 'TESTED',
    cliStatus: 'TESTED',
    guiStatus: 'TESTED',
    notes: 'Session 1 interactive 7-screen GUI, Named Pipe DACL, Coexistence A–E, and unit/frontend suites verified (Phase G4). Second non-admin user pipe probe and live Control Plane pairing from Windows host remain NOT VERIFIED.',
  },
  {
    platform: 'macOS Apple Silicon (arm64)',
    artifact: 'openautomate-local-agent-<ver>-macos-arm64.dmg',
    ipcTransport: 'Unix domain socket (`<stateDir>/agent.sock`, 0600) + `ipc.token`',
    credentialStore: 'macOS Keychain (`MacOsKeychainCredentialStoreProvider`)',
    buildStatus: 'TESTED',
    cliStatus: 'TESTED',
    guiStatus: 'NOT VERIFIED',
    notes: 'Native CI build (`macos-15`) and 18/18 tests verified; physical ARM64 interactive desktop GUI launch not tested.',
  },
  {
    platform: 'Linux x86-64',
    artifact: 'openautomate-local-agent-<ver>-linux-x86_64.deb',
    ipcTransport: 'Unix domain socket (`<stateDir>/agent.sock`, 0600) + `ipc.token`',
    credentialStore: 'Linux Secret Service (`LinuxSecretServiceCredentialStoreProvider`) with `EncryptedFileCredentialStoreProvider` / `PlaintextFileCredentialStoreProvider` headless fallback',
    buildStatus: 'TESTED',
    cliStatus: 'TESTED',
    guiStatus: 'NOT VERIFIED',
    notes: 'CI build (`ubuntu-24.04`), `.deb` install, `.desktop`/512px icon, bundled Java 21 CLI, and state-preserving uninstall verified in Ubuntu 24.04 container; interactive Linux desktop GUI launch not tested.',
  },
] as const;

export const LOCAL_AGENT_TRACEABILITY: readonly TraceabilityModuleEntry[] = [
  {
    area: 'Backend Control Plane (Local Agent)',
    modulePath: 'backend/src/main/java/com/openautomate/',
    keySymbols: [
      'LocalAgentController',
      'LocalAgentRuntimeController',
      'LocalAgentDownloadController',
      'LocalAgentAuthService',
      'LocalAgentAuthenticationFilter',
      'PersonalAgentLifecycleService',
      'PersonalAgentRecoveryService',
      'ExecutionTargetResolver',
    ],
    responsibility: 'Pairing tokens, credential issuance/revocation, ROLE_PERSONAL_AGENT session auth, scoped dispatch/heartbeat/recovery, and installer manifest/artifact serving.',
  },
  {
    area: 'Database & Flyway Migrations',
    modulePath: 'backend/src/main/resources/db/migration/',
    keySymbols: [
      'V4__personal_agent_support.sql',
      'V5__personal_agent_concurrent_indexes.sql',
      'local_agent_pairing_tokens',
      'local_agent_credentials',
      'execution_dispatch_queue',
    ],
    responsibility: 'Additive schema for pairing tokens, hashed agent credentials, execution target columns, worker_scope, and cancel-ack token hashes. Accessed exclusively by Control Plane.',
  },
  {
    area: 'Local Agent Java 21 Daemon & CLI',
    modulePath: 'local-agent/src/main/java/com/openautomate/localagent/',
    keySymbols: [
      'LocalAgentLifecycleManager',
      'LocalIpcServer',
      'WindowsNamedPipeIpcTransport',
      'AgentInstanceLock',
      'AgentSettingsStore',
      'LocalAgentAuthSessionManager',
      'BrowserProvisioningService',
      'SecretMasker',
    ],
    responsibility: 'Headless Spring Boot 4.1.2 daemon + CLI (`standby`, `pair`, `status`, `doctor`, `unpair`), owner-only IPC server, OS credential stores, and Playwright execution.',
  },
  {
    area: 'Desktop GUI (Electron + React)',
    modulePath: 'local-agent-gui/',
    keySymbols: [
      'electron/main.ts',
      'electron/preload.ts',
      'electron/daemonManager.ts',
      'electron/ipcClient.ts',
      'src/App.tsx',
      'Overview / Connect / Controls / Browsers / Settings / Diagnostics / About',
    ],
    responsibility: 'Sandboxed Electron desktop shell (`contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`) managing the shared Java daemon over local IPC.',
  },
  {
    area: 'Web Frontend (Download & Target UI)',
    modulePath: 'frontend/src/',
    keySymbols: [
      'LocalAgentsPage.tsx',
      'AddLocalAgentModal.tsx',
      'ExecutionTargetSelector.tsx',
      'localAgents.ts',
    ],
    responsibility: 'OS/architecture detection, installer manifest & SHA-256 display, in-memory pairing token generation, agent rename/revoke, and "My Local PC" target selection.',
  },
  {
    area: 'Packaging & Release CI/CD',
    modulePath: '.github/workflows/local-agent-release.yml & local-agent/packaging/',
    keySymbols: [
      'build-runtime.sh',
      'package-macos.sh',
      'package-windows.ps1',
      'package-linux.sh',
      'generate-manifest.sh',
      'verify-release.sh',
      'sync-dist.sh',
    ],
    responsibility: '4-platform native matrix (`macos-15-intel`, `macos-15`, `windows-latest`, `ubuntu-24.04`), `LocalAgentRealBackendE2EIT`, draft-first GitHub Release, and atomic `dist/` sync.',
  },
] as const;

export const LOCAL_AGENT_DIAGRAMS: readonly LocalAgentDiagramSpec[] = [
  {
    id: 'overall-system',
    number: 1,
    title: '1. Overall OpenAutomate System Architecture',
    summary: 'Complete system topology across Browser SPA/Extension, Desktop GUI, Control Plane, Execution Planes, and Datastores.',
    sourceBasis: ['frontend/src/App.tsx', 'backend/', 'worker/', 'local-agent/', 'local-agent-gui/'],
    accessibleDescription:
      'Users interact with the React SPA or Chrome MV3 extension over HTTPS to the Spring Boot Control Plane, or with the Electron Desktop GUI over local IPC to the Local Agent Java daemon. Only the Control Plane accesses PostgreSQL, Redis, and RabbitMQ.',
    nodes: [
      { id: 'spa', label: 'React Web SPA + MV3 Ext', sublabel: 'frontend/ & extension/', layer: 'user', x: 30, y: 40 },
      { id: 'gui', label: 'Desktop GUI (Electron)', sublabel: 'local-agent-gui/ (7 screens)', layer: 'desktop', x: 30, y: 170 },
      { id: 'cp', label: 'Control Plane (Spring Boot)', sublabel: 'backend/ (REST + STOMP)', layer: 'control-plane', x: 320, y: 95 },
      { id: 'pg', label: 'PostgreSQL + Redis + RabbitMQ', sublabel: 'Control Plane Data & Messaging', layer: 'data', x: 630, y: 35 },
      { id: 'grid', label: 'Distributed Grid Workers', sublabel: 'worker/ (execution-core)', layer: 'execution', x: 630, y: 145 },
      { id: 'agent', label: 'Local Agent Daemon (Java 21)', sublabel: 'local-agent/ (Playwright)', layer: 'execution', x: 320, y: 225 },
    ],
    edges: [
      { from: 'spa', to: 'cp', protocol: 'HTTPS / REST + STOMP', trustBoundary: true },
      { from: 'gui', to: 'agent', protocol: 'Local IPC (Unix Socket / Named Pipe)' },
      { from: 'agent', to: 'cp', protocol: 'Outbound HTTPS (/api/v1/local-agents/*)', trustBoundary: true },
      { from: 'grid', to: 'cp', protocol: 'Outbound HTTPS (/api/v1/grid/workers/*)', trustBoundary: true },
      { from: 'cp', to: 'pg', protocol: 'JDBC / Redis / AMQP (Internal)' },
    ],
  },
  {
    id: 'control-vs-execution',
    number: 2,
    title: '2. Control Plane & Execution Plane Boundaries',
    summary: 'Strict isolation: neither Grid Workers nor Personal Local Agents open inbound ports or touch databases.',
    sourceBasis: ['LocalAgentRuntimeController.java', 'WorkerLifecycleManager.java', 'LocalAgentLifecycleManager.java'],
    accessibleDescription:
      'The Control Plane owns PostgreSQL, Redis, RabbitMQ, and dispatch queues. Both Grid Workers and Personal Local Agents pull work exclusively via outbound HTTPS polling.',
    nodes: [
      { id: 'cp', label: 'Control Plane (`backend/`)', sublabel: 'Auth, Dispatch Queue, Lease Recovery', layer: 'control-plane', x: 40, y: 100 },
      { id: 'db', label: 'PostgreSQL / Redis', sublabel: 'System of Record & State', layer: 'data', x: 40, y: 220 },
      { id: 'local', label: 'LOCAL_ENGINE', sublabel: 'In-process execution-core', layer: 'execution', x: 360, y: 35 },
      { id: 'grid', label: 'DISTRIBUTED_GRID', sublabel: 'Shared worker/ fleet (zero inbound TCP)', layer: 'execution', x: 360, y: 130 },
      { id: 'pa', label: 'PERSONAL_AGENT', sublabel: 'User PC local-agent/ (zero inbound TCP)', layer: 'execution', x: 360, y: 225 },
    ],
    edges: [
      { from: 'cp', to: 'db', protocol: 'Internal JDBC / Redis' },
      { from: 'cp', to: 'local', protocol: 'Local JVM Call' },
      { from: 'grid', to: 'cp', protocol: 'Outbound HTTPS Polling', trustBoundary: true },
      { from: 'pa', to: 'cp', protocol: 'Outbound HTTPS Polling', trustBoundary: true },
    ],
  },
  {
    id: 'execution-targets',
    number: 3,
    title: '3. Execution Target Resolution & Dispatch',
    summary: 'ExecutionTargetResolver routes runs to LOCAL_ENGINE, DISTRIBUTED_GRID, or PERSONAL_AGENT ("My Local PC").',
    sourceBasis: ['ExecutionTargetResolver.java', 'ExecutionDispatchService.java', 'PersonalAgentSuitePinningTest.java'],
    accessibleDescription:
      'ExecutionTargetResolver maps explicit executionTarget or legacy distributed flags to LOCAL_ENGINE, DISTRIBUTED_GRID, or PERSONAL_AGENT, enforcing suite pinning and rejecting SHARED_SESSION on PERSONAL_AGENT.',
    nodes: [
      { id: 'req', label: 'Execution Request', sublabel: 'Test Case or Test Suite', layer: 'user', x: 30, y: 115 },
      { id: 'res', label: 'ExecutionTargetResolver', sublabel: 'Target & Legacy Flag Resolution', layer: 'control-plane', x: 280, y: 115 },
      { id: 'q', label: 'execution_dispatch_queue', sublabel: 'SHARED_GRID vs PERSONAL_AGENT', layer: 'data', x: 560, y: 165 },
      { id: 'le', label: 'In-Process Engine', sublabel: 'LOCAL_ENGINE', layer: 'execution', x: 560, y: 45 },
    ],
    edges: [
      { from: 'req', to: 'res', protocol: 'REST POST' },
      { from: 'res', to: 'le', protocol: 'Direct Execution' },
      { from: 'res', to: 'q', protocol: 'Scoped Queue Insert' },
    ],
  },
  {
    id: 'local-agent-components',
    number: 4,
    title: '4. Local Agent Component Architecture',
    summary: 'Desktop GUI and CLI are two interfaces to the exact same Java 21 daemon and <stateDir>/agent.lock.',
    sourceBasis: ['LocalAgentLifecycleManager.java', 'AgentInstanceLock.java', 'daemonManager.ts'],
    accessibleDescription:
      'Electron GUI and CLI commands interact with a single Java 21 Spring Boot daemon guarded by FileChannel.tryLock() on agent.lock.',
    nodes: [
      { id: 'gui', label: 'Electron Desktop GUI', sublabel: '7 React Screens', layer: 'desktop', x: 30, y: 45 },
      { id: 'cli', label: 'Local Agent CLI', sublabel: 'standby / pair / status / doctor', layer: 'user', x: 30, y: 185 },
      { id: 'lock', label: 'AgentInstanceLock', sublabel: '<stateDir>/agent.lock (FileLock)', layer: 'ipc', x: 320, y: 185 },
      { id: 'daemon', label: 'Java 21 Daemon', sublabel: 'Auth, Heartbeat, BrowserProvisioning', layer: 'execution', x: 320, y: 55 },
      { id: 'pw', label: 'Playwright Engines', sublabel: 'Chromium / Firefox / WebKit', layer: 'execution', x: 620, y: 55 },
    ],
    edges: [
      { from: 'gui', to: 'daemon', protocol: 'Local IPC (NDJSON + ipc.token)' },
      { from: 'cli', to: 'lock', protocol: 'Single-Instance FileLock' },
      { from: 'daemon', to: 'lock', protocol: 'Owns OS FileLock' },
      { from: 'daemon', to: 'pw', protocol: 'Local Process Spawn' },
    ],
  },
  {
    id: 'electron-ipc-boundary',
    number: 5,
    title: '5. Electron GUI ↔ Java Daemon IPC Boundary',
    summary: 'Sandboxed React renderer never touches Node.js, filesystem, or sockets directly; preload exposes only typed IPC methods.',
    sourceBasis: ['local-agent-gui/electron/main.ts', 'local-agent-gui/electron/preload.ts', 'local-agent-gui/electron/ipcClient.ts'],
    accessibleDescription:
      'React renderer calls window.openAutomateDesktop via contextBridge; Electron main process validates requests and forwards them via LocalAgentIpcClient to LocalIpcServer.',
    nodes: [
      { id: 'renderer', label: 'React Renderer (Sandboxed)', sublabel: 'contextIsolation: true, nodeIntegration: false', layer: 'desktop', x: 30, y: 110 },
      { id: 'preload', label: 'preload.ts (contextBridge)', sublabel: 'window.openAutomateDesktop', layer: 'ipc', x: 270, y: 110 },
      { id: 'main', label: 'Electron Main + DaemonManager', sublabel: 'LocalAgentIpcClient', layer: 'desktop', x: 500, y: 110 },
      { id: 'java', label: 'LocalIpcServer (Java 21)', sublabel: 'Constant-time ipc.token check', layer: 'execution', x: 740, y: 110 },
    ],
    edges: [
      { from: 'renderer', to: 'preload', protocol: 'Typed Bridge Call', trustBoundary: true },
      { from: 'preload', to: 'main', protocol: 'Electron ipcRenderer.invoke' },
      { from: 'main', to: 'java', protocol: 'Socket / Named Pipe NDJSON', trustBoundary: true },
    ],
  },
  {
    id: 'platform-ipc',
    number: 6,
    title: '6. Platform-Specific Local IPC Architecture',
    summary: 'Zero-TCP local IPC: 0600 Unix domain sockets on macOS/Linux; owner-only Win32 Named Pipes on Windows.',
    sourceBasis: ['LocalIpcServer.java', 'WindowsNamedPipeIpcTransport.java', 'ipcClient.ts'],
    accessibleDescription:
      'On macOS and Linux, LocalIpcServer binds <stateDir>/agent.sock with 0600 permissions. On Windows, WindowsNamedPipeIpcTransport creates \\\\.\\pipe\\openautomate-local-agent-<hash> with SDDL D:(A;;GA;;;OW).',
    nodes: [
      { id: 'client', label: 'LocalAgentIpcClient (Node)', sublabel: 'Reads <stateDir>/ipc.token', layer: 'desktop', x: 30, y: 115 },
      { id: 'unix', label: 'macOS / Linux Unix Socket', sublabel: '<stateDir>/agent.sock (0600)', layer: 'ipc', x: 340, y: 45 },
      { id: 'win', label: 'Windows Named Pipe (JNA)', sublabel: '\\\\.\\pipe\\openautomate-local-agent-<hash>', layer: 'ipc', x: 340, y: 185 },
      { id: 'srv', label: 'LocalIpcServer', sublabel: '64KB limit + SecretMasker', layer: 'execution', x: 660, y: 115 },
    ],
    edges: [
      { from: 'client', to: 'unix', protocol: 'AF_UNIX NDJSON + ipc.token' },
      { from: 'client', to: 'win', protocol: 'Win32 Pipe (SDDL O:BAG:DUD:(A;;FA;;;OW))' },
      { from: 'unix', to: 'srv', protocol: 'Dispatch' },
      { from: 'win', to: 'srv', protocol: 'Dispatch' },
    ],
  },
  {
    id: 'pairing-auth-flow',
    number: 7,
    title: '7. Pairing and Authentication Flow',
    summary: 'One-time pairing token (oap_...) → atomic redemption → long-lived credential (oat_pa_...) in OS store → short-lived session.',
    sourceBasis: ['LocalAgentController.java', 'LocalAgentAuthService.java', 'LocalAgentAuthSessionManager.java'],
    accessibleDescription:
      'User generates a single-use pairing token in the web UI, pastes it into the Desktop GUI or CLI, the daemon redeems it for a long-lived credential stored in OS-protected storage, and exchanges it for short-lived runtime session tokens.',
    nodes: [
      { id: 'web', label: 'Web UI (LocalAgentsPage)', sublabel: 'POST /pairing-tokens (in-memory only)', layer: 'user', x: 30, y: 45 },
      { id: 'gui', label: 'Desktop GUI / CLI', sublabel: 'Submits oap_... once', layer: 'desktop', x: 30, y: 185 },
      { id: 'cp', label: 'LocalAgentAuthService', sublabel: 'POST /register & /auth/session', layer: 'control-plane', x: 340, y: 115 },
      { id: 'os', label: 'OS Credential Store', sublabel: 'Keychain / Win Cred Mgr / Secret Service', layer: 'data', x: 640, y: 115 },
    ],
    edges: [
      { from: 'web', to: 'cp', protocol: 'HTTPS (User Session)' },
      { from: 'gui', to: 'cp', protocol: 'HTTPS POST /register', trustBoundary: true },
      { from: 'gui', to: 'os', protocol: 'Store oat_pa_... Credential' },
      { from: 'cp', to: 'os', protocol: 'Session Token Exchange' },
    ],
  },
  {
    id: 'execution-lifecycle',
    number: 8,
    title: '8. Personal Agent Execution Lifecycle',
    summary: 'Heartbeat, scoped poll, atomic claim with claimGeneration fencing, Playwright run, cancellation ack, and 120s recovery.',
    sourceBasis: ['LocalAgentRuntimeController.java', 'PersonalAgentLifecycleService.java', 'PersonalAgentRecoveryService.java'],
    accessibleDescription:
      'Authenticated Personal Agents send 15s heartbeats, poll scoped assignments, execute Playwright tests locally, support single-use cancel-ack tokens, and trigger 120s disconnect recovery on lease expiry.',
    nodes: [
      { id: 'hb', label: 'Heartbeat & Poll', sublabel: '15s heartbeat + scoped poll', layer: 'execution', x: 30, y: 115 },
      { id: 'claim', label: 'Claim & Fencing', sublabel: 'claimGeneration + workerIncarnationId', layer: 'control-plane', x: 290, y: 45 },
      { id: 'run', label: 'Playwright Execution', sublabel: 'Local browser + SecretMasker', layer: 'execution', x: 560, y: 45 },
      { id: 'rec', label: 'Cancel & 120s Recovery', sublabel: 'CancelAck token + lease expiry', layer: 'control-plane', x: 420, y: 195 },
    ],
    edges: [
      { from: 'hb', to: 'claim', protocol: 'Outbound HTTPS' },
      { from: 'claim', to: 'run', protocol: 'Assigned Execution' },
      { from: 'run', to: 'rec', protocol: 'Progress / Cancel / Disconnect' },
    ],
  },
  {
    id: 'database-persistence',
    number: 9,
    title: '9. Database & Persistence Architecture',
    summary: 'Additive Flyway V4/V5 schema in PostgreSQL; Local Agent has zero direct DB/Redis/RabbitMQ access.',
    sourceBasis: ['V4__personal_agent_support.sql', 'V5__personal_agent_concurrent_indexes.sql'],
    accessibleDescription:
      'Flyway migrations V4 and V5 add local_agent_pairing_tokens, local_agent_credentials, execution_target, target_worker_id, worker_scope, and target_scope. Only the Control Plane reads or writes PostgreSQL.',
    nodes: [
      { id: 'cp', label: 'Control Plane JPA / Flyway', sublabel: 'V4 & V5 Migrations', layer: 'control-plane', x: 40, y: 115 },
      { id: 'creds', label: 'local_agent_pairing_tokens & credentials', sublabel: 'Hashed tokens & revocation state', layer: 'data', x: 360, y: 45 },
      { id: 'exec', label: 'executions / workers / dispatch_queue', sublabel: 'execution_target, worker_scope, target_scope', layer: 'data', x: 360, y: 185 },
      { id: 'agent', label: 'Local Agent (No DB Access)', sublabel: 'Local stateDir: settings.json, agent.lock', layer: 'execution', x: 690, y: 115 },
    ],
    edges: [
      { from: 'cp', to: 'creds', protocol: 'JDBC (PostgreSQL)' },
      { from: 'cp', to: 'exec', protocol: 'JDBC (PostgreSQL)' },
      { from: 'agent', to: 'cp', protocol: 'HTTPS API Only (Zero DB)', trustBoundary: true },
    ],
  },
  {
    id: 'packaging-distribution',
    number: 10,
    title: '10. Desktop Packaging & Release Distribution',
    summary: 'Electron Builder + jlink Java 21 across 4 CI runners, verified manifest.json + .sha256, and unsigned website distribution.',
    sourceBasis: ['.github/workflows/local-agent-release.yml', 'local-agent/packaging/', 'LocalAgentDownloadController.java'],
    accessibleDescription:
      'GitHub Actions builds native .dmg, .msi, and .deb packages with bundled Java 21, verifies completeness and SHA-256 checksums, and serves them via LocalAgentDownloadController and LocalAgentsPage.',
    nodes: [
      { id: 'ci', label: 'GitHub Actions 4-Platform Matrix', sublabel: 'macOS Intel/ARM64, Windows, Linux', layer: 'control-plane', x: 30, y: 115 },
      { id: 'pkg', label: 'Native Installers + Bundled JDK 21', sublabel: '.dmg / .msi / .deb + .sha256', layer: 'desktop', x: 330, y: 45 },
      { id: 'gate', label: 'verify-release.sh & sync-dist.sh', sublabel: 'Completeness & atomic dist/ sync', layer: 'data', x: 330, y: 185 },
      { id: 'web', label: 'Website Download UI', sublabel: '/api/v1/downloads/local-agent/*', layer: 'user', x: 650, y: 115 },
    ],
    edges: [
      { from: 'ci', to: 'pkg', protocol: 'electron-builder + jlink' },
      { from: 'pkg', to: 'gate', protocol: 'SHA-256 & Manifest Gate' },
      { from: 'gate', to: 'web', protocol: 'Atomic dist-dir Sync' },
    ],
  },
] as const;
