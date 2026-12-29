import React, { useState } from 'react';
import {
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Cpu,
  Database,
  Globe,
  HardDrive,
  KeyRound,
  Layers,
  Lock,
  Monitor,
  Network,
  Package,
  Shield,
  Terminal,
} from 'lucide-react';
import { ds, TopCardHighlight } from '../../../../styles/design-system';
import { GuideSubNav, type GuideSubNavItem } from '../shared/GuideSubNav';
import {
  EXECUTION_TARGET_COMPARISON,
  LOCAL_AGENT_DIAGRAMS,
  LOCAL_AGENT_TRACEABILITY,
  PLATFORM_VERIFICATION_MATRIX,
  type LocalAgentSubSectionId,
  type VerificationBadgeStatus,
} from '../../../../data/architecture-guide/local-agent/localAgentArchitectureCatalog';

interface LocalAgentArchitectureSectionProps {
  activeSubSection: LocalAgentSubSectionId;
  onSelectSubSection: (sub: LocalAgentSubSectionId) => void;
}

const SUB_NAV_ITEMS: readonly GuideSubNavItem[] = [
  { id: 'overview', label: 'System & Desktop GUI', Icon: Monitor },
  { id: 'execution-targets', label: '3 Execution Targets', Icon: Layers },
  { id: 'ipc-security', label: 'Local IPC & Security', Icon: Lock },
  { id: 'lifecycle-credentials', label: 'Lifecycle, DB & Browsers', Icon: Database },
  { id: 'packaging-distribution', label: 'Packaging & Release', Icon: Package },
  { id: 'diagrams-verification', label: '10 Diagrams & Verification', Icon: Network },
];

const STATUS_BADGE_CLASSES: Record<VerificationBadgeStatus, string> = {
  TESTED: 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/40',
  IMPLEMENTED: 'bg-cyan-500/15 text-cyan-700 dark:text-cyan-300 border-cyan-500/40',
  'NOT VERIFIED': 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/40',
};

const LAYER_STYLES: Record<string, string> = {
  user: 'border-cyan-400/50 bg-cyan-500/10 text-cyan-800 dark:text-cyan-200',
  desktop: 'border-emerald-400/50 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200',
  ipc: 'border-amber-400/50 bg-amber-500/10 text-amber-800 dark:text-amber-200',
  'control-plane': 'border-indigo-400/50 bg-indigo-500/10 text-indigo-800 dark:text-indigo-200',
  data: 'border-slate-400/50 bg-slate-500/10 text-foreground',
  execution: 'border-teal-400/50 bg-teal-500/10 text-teal-800 dark:text-teal-200',
};

export const LocalAgentArchitectureSection: React.FC<LocalAgentArchitectureSectionProps> = ({
  activeSubSection,
  onSelectSubSection,
}) => {
  const [selectedDiagramId, setSelectedDiagramId] = useState<string>(LOCAL_AGENT_DIAGRAMS[0].id);
  const [expandedTraceArea, setExpandedTraceArea] = useState<string | null>(
    LOCAL_AGENT_TRACEABILITY[0].area
  );

  const activeDiagram =
    LOCAL_AGENT_DIAGRAMS.find((d) => d.id === selectedDiagramId) ?? LOCAL_AGENT_DIAGRAMS[0];

  return (
    <div className="space-y-6">
      {/* Header Card */}
      <section aria-labelledby="local-agent-arch-heading" className={`${ds.card.base} p-6 space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-2 max-w-3xl">
            <p className={ds.typography.categoryPreHeader}>
              Local Agent V1 · Revision 2.6 Baseline (Frozen)
            </p>
            <h2 id="local-agent-arch-heading" className={ds.typography.h2}>
              Local Agent, Desktop GUI &amp; Local IPC Architecture
            </h2>
            <p className={ds.typography.bodyMuted}>
              OpenAutomate Local Agent lets users run Playwright browser tests on their own
              workstation (<strong className="text-foreground">My Local PC</strong>) using a{' '}
              <strong className="text-foreground">bundled Java 21 Spring Boot daemon</strong>{' '}
              managed by an <strong className="text-foreground">Electron + React Desktop GUI</strong>{' '}
              or the <strong className="text-foreground">CLI</strong> over zero-TCP, owner-only local IPC.
            </p>
          </div>
          <div className="flex flex-wrap gap-2 text-[11px]">
            <span className={`px-2.5 py-1 rounded-lg border font-semibold ${STATUS_BADGE_CLASSES.TESTED}`}>
              Zero Inbound TCP
            </span>
            <span className={`px-2.5 py-1 rounded-lg border font-semibold ${STATUS_BADGE_CLASSES.IMPLEMENTED}`}>
              Bundled Java 21
            </span>
          </div>
        </div>

        <GuideSubNav
          ariaLabel="Local Agent Architecture Subsections"
          items={SUB_NAV_ITEMS}
          activeId={activeSubSection}
          onSelect={(id) => onSelectSubSection(id as LocalAgentSubSectionId)}
        />
      </section>

      {/* Subsection 1: System & Desktop GUI */}
      {activeSubSection === 'overview' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <div className={`${ds.card.flat} p-4 space-y-2`}>
              <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
                <Cpu className="w-4 h-4 text-primary" aria-hidden="true" />
                <span>Shared Java 21 Daemon (`local-agent/`)</span>
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                Single Spring Boot 4.1.2 headless runtime handling Control Plane pairing, 15s
                heartbeats, scoped execution polling, Playwright browser provisioning, and OS
                credential storage. Guarded by <code className={ds.typography.codeSnippet}>AgentInstanceLock</code>.
              </p>
            </div>
            <div className={`${ds.card.flat} p-4 space-y-2`}>
              <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
                <Monitor className="w-4 h-4 text-emerald-400" aria-hidden="true" />
                <span>Electron + React GUI (`local-agent-gui/`)</span>
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                Sandboxed desktop management shell (<code className={ds.typography.codeSnippet}>contextIsolation: true</code>,{' '}
                <code className={ds.typography.codeSnippet}>nodeIntegration: false</code>,{' '}
                <code className={ds.typography.codeSnippet}>sandbox: true</code>). Closing the GUI keeps an active daemon running.
              </p>
            </div>
            <div className={`${ds.card.flat} p-4 space-y-2`}>
              <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
                <Terminal className="w-4 h-4 text-cyan-400" aria-hidden="true" />
                <span>GUI &amp; CLI Coexistence</span>
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                The Desktop GUI and CLI (<code className={ds.typography.codeSnippet}>standby</code>,{' '}
                <code className={ds.typography.codeSnippet}>pair</code>,{' '}
                <code className={ds.typography.codeSnippet}>status</code>,{' '}
                <code className={ds.typography.codeSnippet}>doctor</code>,{' '}
                <code className={ds.typography.codeSnippet}>unpair</code>) are two interfaces to the exact same daemon and state directory.
              </p>
            </div>
          </div>

          <section aria-labelledby="seven-screens-heading" className={`${ds.card.base} p-5 space-y-3`}>
            <h3 id="seven-screens-heading" className="text-sm font-semibold text-foreground">
              Desktop Application — Seven Implemented Screens
            </h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 text-xs">
              {[
                { name: '1. Overview', desc: 'Live daemon/connection state, Getting Started checklist, browser readiness, and credential store status.' },
                { name: '2. Connect / Pair', desc: 'Server URL, computer display name, and one-time pairing token (oap_...) cleared from memory immediately.' },
                { name: '3. Agent Controls', desc: 'Start, Stop, Restart, and Refresh controls over local IPC; attaches to CLI-started daemons without duplicates.' },
                { name: '4. Browsers', desc: 'Displays Chromium, Firefox, and WebKit readiness in ms-playwright cache and triggers daemon-side provisioning.' },
                { name: '5. Settings', desc: 'Persists serverUrl, agentName, dark/light theme, log level, and OS login / auto-start preferences in settings.json.' },
                { name: '6. Diagnostics', desc: 'Displays redacted runtime health, state directory path, masked errors, and safe JSON diagnostics export.' },
                { name: '7. About', desc: 'Displays agent/protocol version, OS/architecture, bundled JDK 21 runtime info, and links to OpenAutomate docs.' },
              ].map((s) => (
                <div key={s.name} className={`${ds.card.flat} p-3 space-y-1`}>
                  <div className="font-semibold text-foreground">{s.name}</div>
                  <p className="text-muted-foreground leading-relaxed">{s.desc}</p>
                </div>
              ))}
            </div>
          </section>
        </div>
      )}

      {/* Subsection 2: 3 Execution Targets */}
      {activeSubSection === 'execution-targets' && (
        <section aria-labelledby="exec-targets-heading" className={`${ds.card.base} p-5 space-y-4`}>
          <h3 id="exec-targets-heading" className="text-sm font-semibold text-foreground">
            Execution Targets: LOCAL_ENGINE vs. DISTRIBUTED_GRID vs. PERSONAL_AGENT
          </h3>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="border-b border-border text-muted-foreground">
                  <th className="py-2 pr-3">Target</th>
                  <th className="py-2 pr-3">Runtime Location</th>
                  <th className="py-2 pr-3">Dispatch Mechanism</th>
                  <th className="py-2 pr-3">Network Boundary</th>
                  <th className="py-2">Suite &amp; Legacy Rules</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/60">
                {EXECUTION_TARGET_COMPARISON.map((row) => (
                  <tr key={row.target} className="align-top">
                    <td className="py-3 pr-3 font-semibold text-foreground whitespace-nowrap">
                      <div>{row.target}</div>
                      <div className="text-[11px] font-normal text-muted-foreground">{row.displayName}</div>
                    </td>
                    <td className="py-3 pr-3 text-muted-foreground">{row.runtimeLocation}</td>
                    <td className="py-3 pr-3 text-muted-foreground">{row.dispatchMechanism}</td>
                    <td className="py-3 pr-3 text-muted-foreground">{row.networkBoundary}</td>
                    <td className="py-3 text-muted-foreground">{row.suiteBehavior}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {/* Subsection 3: Local IPC & Security */}
      {activeSubSection === 'ipc-security' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className={`${ds.card.base} p-5 space-y-2`}>
              <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
                <Lock className="w-4 h-4 text-emerald-400" aria-hidden="true" />
                <span>macOS &amp; Linux — Unix Domain Socket IPC</span>
              </div>
              <ul className="text-xs text-muted-foreground space-y-1.5 list-disc pl-4">
                <li>Endpoint: <code className={ds.typography.codeSnippet}>&lt;stateDir&gt;/agent.sock</code> with POSIX <code className={ds.typography.codeSnippet}>0600</code> owner-only permissions.</li>
                <li>Per-session 256-bit random <code className={ds.typography.codeSnippet}>ipc.token</code> (<code className={ds.typography.codeSnippet}>0600</code>), verified in constant time.</li>
                <li>Newline-delimited JSON (NDJSON) with 64 KB (<code className={ds.typography.codeSnippet}>65,536</code> bytes) request cap.</li>
              </ul>
            </div>
            <div className={`${ds.card.base} p-5 space-y-2`}>
              <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
                <Shield className="w-4 h-4 text-cyan-400" aria-hidden="true" />
                <span>Windows — Win32 Named Pipe IPC (JNA)</span>
              </div>
              <ul className="text-xs text-muted-foreground space-y-1.5 list-disc pl-4">
                <li>Endpoint: <code className={ds.typography.codeSnippet}>\\.\pipe\openautomate-local-agent-&lt;sha256_12&gt;</code> via <code className={ds.typography.codeSnippet}>WindowsNamedPipeIpcTransport</code>.</li>
                <li>DACL <code className={ds.typography.codeSnippet}>D:(A;;GA;;;OW)</code> (runtime SDDL <code className={ds.typography.codeSnippet}>O:BAG:DUD:(A;;FA;;;OW)</code>) — owner-only access, zero Everyone/Users ACEs.</li>
                <li>Same <code className={ds.typography.codeSnippet}>ipc.token</code> authentication, 64 KB cap, and <code className={ds.typography.codeSnippet}>SecretMasker</code> redaction.</li>
              </ul>
            </div>
          </div>

          <section className={`${ds.card.flat} p-4 space-y-2 text-xs text-muted-foreground`}>
            <div className="font-semibold text-foreground flex items-center gap-2">
              <KeyRound className="w-4 h-4 text-amber-400" aria-hidden="true" />
              <span>OS Credential Stores &amp; Electron Security Boundary</span>
            </div>
            <p>
              Long-lived <code className={ds.typography.codeSnippet}>oat_pa_...</code> credentials (issued via dedicated single-use{' '}
              <code className={ds.typography.codeSnippet}>oap_...</code> pairing tokens, separate from PATs) are stored in{' '}
              <strong className="text-foreground">macOS Keychain</strong> (<code className={ds.typography.codeSnippet}>MacOsKeychainCredentialStoreProvider</code>),{' '}
              <strong className="text-foreground">Windows Credential Manager</strong> (<code className={ds.typography.codeSnippet}>WindowsCredentialStoreProvider</code>), or{' '}
              <strong className="text-foreground">Linux Secret Service</strong> (<code className={ds.typography.codeSnippet}>LinuxSecretServiceCredentialStoreProvider</code>, with{' '}
              <code className={ds.typography.codeSnippet}>EncryptedFileCredentialStoreProvider</code> / <code className={ds.typography.codeSnippet}>PlaintextFileCredentialStoreProvider</code> headless fallback).
              The React renderer has no Node.js or socket access; <code className={ds.typography.codeSnippet}>preload.ts</code> exposes only typed{' '}
              <code className={ds.typography.codeSnippet}>window.openAutomateDesktop</code> IPC methods.
            </p>
          </section>
        </div>
      )}

      {/* Subsection 4: Lifecycle, DB & Browsers */}
      {activeSubSection === 'lifecycle-credentials' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className={`${ds.card.base} p-5 space-y-2`}>
              <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
                <Database className="w-4 h-4 text-indigo-400" aria-hidden="true" />
                <span>Control Plane Database (Flyway V4 &amp; V5)</span>
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                Only the Spring Boot Control Plane accesses PostgreSQL, Redis, and RabbitMQ. Migrations{' '}
                <code className={ds.typography.codeSnippet}>V4__personal_agent_support.sql</code> and{' '}
                <code className={ds.typography.codeSnippet}>V5__personal_agent_concurrent_indexes.sql</code> add{' '}
                <code className={ds.typography.codeSnippet}>local_agent_pairing_tokens</code>,{' '}
                <code className={ds.typography.codeSnippet}>local_agent_credentials</code>,{' '}
                <code className={ds.typography.codeSnippet}>execution_target</code>,{' '}
                <code className={ds.typography.codeSnippet}>worker_scope</code>, and{' '}
                <code className={ds.typography.codeSnippet}>target_scope</code> without breaking existing Grid rows.
              </p>
            </div>
            <div className={`${ds.card.base} p-5 space-y-2`}>
              <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
                <Globe className="w-4 h-4 text-emerald-400" aria-hidden="true" />
                <span>Playwright Browser Automation &amp; Recovery</span>
              </div>
              <p className="text-xs text-muted-foreground leading-relaxed">
                <code className={ds.typography.codeSnippet}>BrowserProvisioningService</code> manages{' '}
                <strong className="text-foreground">Chromium</strong>,{' '}
                <strong className="text-foreground">Firefox</strong>, and{' '}
                <strong className="text-foreground">WebKit</strong> inside the user’s <code className={ds.typography.codeSnippet}>ms-playwright</code> cache.
                Executions use <code className={ds.typography.codeSnippet}>claimGeneration</code> fencing, single-use cancel-ack tokens, and a{' '}
                <strong className="text-foreground">120s recovery deadline</strong> (90s lease + 30s grace, 15s sweep, no auto-retry; pre-start disconnects become{' '}
                <code className={ds.typography.codeSnippet}>CANCELLED</code>/<code className={ds.typography.codeSnippet}>FENCED</code>, post-start become{' '}
                <code className={ds.typography.codeSnippet}>ERROR</code> + <code className={ds.typography.codeSnippet}>OUTCOME_UNKNOWN</code>).
              </p>
            </div>
          </div>

          {/* Expandable Source Traceability */}
          <section className={`${ds.card.base} p-5 space-y-3`}>
            <h3 className="text-sm font-semibold text-foreground">Source-Code Traceability (Progressive Disclosure)</h3>
            <div className="space-y-2">
              {LOCAL_AGENT_TRACEABILITY.map((item) => {
                const isOpen = expandedTraceArea === item.area;
                return (
                  <div key={item.area} className="rounded-xl border border-border/80 bg-card/50">
                    <button
                      type="button"
                      onClick={() => setExpandedTraceArea(isOpen ? null : item.area)}
                      aria-expanded={isOpen}
                      className="w-full flex items-center justify-between px-4 py-3 text-left text-xs font-semibold text-foreground hover:bg-muted/30 rounded-xl cursor-pointer"
                    >
                      <span>{item.area}</span>
                      {isOpen ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
                    </button>
                    {isOpen && (
                      <div className="px-4 pb-3 pt-1 text-xs text-muted-foreground space-y-1.5 border-t border-border/50">
                        <div>
                          <span className="font-medium text-foreground">Path: </span>
                          <code className={ds.typography.codeSnippet}>{item.modulePath}</code>
                        </div>
                        <div>
                          <span className="font-medium text-foreground">Key Symbols: </span>
                          {item.keySymbols.join(', ')}
                        </div>
                        <p>{item.responsibility}</p>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </section>
        </div>
      )}

      {/* Subsection 5: Packaging & Release */}
      {activeSubSection === 'packaging-distribution' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <div className={`${ds.card.flat} p-4 space-y-1.5 text-xs`}>
              <div className="font-semibold text-foreground">macOS (`.dmg`)</div>
              <p className="text-muted-foreground">
                Electron `.app` + bundled `jlink` Java 21 daemon in `Contents/Resources/daemon/`. Zero system Java or Node.js required.
              </p>
            </div>
            <div className={`${ds.card.flat} p-4 space-y-1.5 text-xs`}>
              <div className="font-semibold text-foreground">Windows (`.msi`)</div>
              <p className="text-muted-foreground">
                Electron `.exe` + Desktop/Start Menu shortcuts + `resources\daemon\` Java 21 runtime. Uninstalling preserves user state directory.
              </p>
            </div>
            <div className={`${ds.card.flat} p-4 space-y-1.5 text-xs`}>
              <div className="font-semibold text-foreground">Linux (`.deb`)</div>
              <p className="text-muted-foreground">
                Installs to `/opt/OpenAutomate Local Agent/` with `.desktop` entry, `512x512` icon, bundled Java 21 CLI, and state-preserving removal.
              </p>
            </div>
          </div>

          <section className={`${ds.card.base} p-5 space-y-2 text-xs text-muted-foreground`}>
            <div className="font-semibold text-foreground flex items-center gap-2">
              <HardDrive className="w-4 h-4 text-primary" aria-hidden="true" />
              <span>Unsigned Website Distribution &amp; Integrity Model</span>
            </div>
            <p>
              GitHub Actions (<code className={ds.typography.codeSnippet}>.github/workflows/local-agent-release.yml</code>) builds all 4 native targets, runs{' '}
              <code className={ds.typography.codeSnippet}>LocalAgentRealBackendE2EIT</code>, enforces 4-platform completeness via{' '}
              <code className={ds.typography.codeSnippet}>verify-release.sh</code>, and serves both native Desktop GUI installers and the cross-platform CLI JAR (<code className={ds.typography.codeSnippet}>.jar</code>, <code className={ds.typography.codeSnippet}>.pdf</code>, <code className={ds.typography.codeSnippet}>.sha256</code>) through{' '}
              <code className={ds.typography.codeSnippet}>LocalAgentDownloadController</code> (<code className={ds.typography.codeSnippet}>/api/v1/downloads/local-agent/*</code>, backed by <code className={ds.typography.codeSnippet}>OPENAUTOMATE_LOCAL_AGENT_DIST_DIR</code>).
              <code className={ds.typography.codeSnippet}>LocalAgentsPage</code> autodetects and preselects the user’s OS &amp; architecture (<code className={ds.typography.codeSnippet}>getDefaultPlatformFilter</code>) and links directly to the <code className={ds.typography.codeSnippet}>OpenAutomate-Local-Agent-Setup-and-Troubleshooting-Guide.pdf</code> guide.
              Initial website distribution is intentionally <strong className="text-foreground">unsigned</strong> (no Apple notarization, Windows Authenticode, or Linux GPG):{' '}
              <strong className="text-foreground">SHA-256 checksums verify download integrity, not publisher identity</strong>.
            </p>
          </section>
        </div>
      )}

      {/* Subsection 6: 10 Diagrams & Verification Matrix */}
      {activeSubSection === 'diagrams-verification' && (
        <div className="space-y-6">
          <section aria-labelledby="diagrams-heading" className={`${ds.card.base} p-5 space-y-4`}>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 id="diagrams-heading" className="text-sm font-semibold text-foreground">
                  Source-Grounded Architecture Diagrams (10 Views)
                </h3>
                <p className="text-xs text-muted-foreground">
                  Select any diagram to inspect process boundaries, trust boundaries, and verified protocols.
                </p>
              </div>
            </div>

            <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Local Agent Architecture Diagrams">
              {LOCAL_AGENT_DIAGRAMS.map((d) => {
                const selected = d.id === activeDiagram.id;
                return (
                  <button
                    key={d.id}
                    type="button"
                    role="tab"
                    aria-selected={selected}
                    onClick={() => setSelectedDiagramId(d.id)}
                    className={`px-2.5 py-1.5 rounded-lg border text-xs font-medium transition-colors cursor-pointer ${
                      selected
                        ? 'border-primary/70 bg-primary/15 text-primary font-semibold'
                        : 'border-border/70 bg-card/60 text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    {d.number}. {d.title.replace(/^\d+\.\s*/, '')}
                  </button>
                );
              })}
            </div>

            <div
              role="region"
              aria-label={activeDiagram.title}
              className="rounded-xl border border-border/80 bg-background/70 p-4 space-y-4"
            >
              <div className="space-y-1">
                <div className="text-sm font-semibold text-foreground">{activeDiagram.title}</div>
                <p className="text-xs text-muted-foreground">{activeDiagram.summary}</p>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
                {activeDiagram.nodes.map((node) => (
                  <div
                    key={node.id}
                    className={`rounded-xl border p-3 space-y-1 ${LAYER_STYLES[node.layer] ?? LAYER_STYLES.user}`}
                  >
                    <div className="text-xs font-semibold">{node.label}</div>
                    <div className="text-[11px] opacity-85">{node.sublabel}</div>
                  </div>
                ))}
              </div>

              <div className="space-y-1.5">
                <div className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                  Connections &amp; Trust Boundaries
                </div>
                <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs">
                  {activeDiagram.edges.map((edge, idx) => {
                    const fromLabel = activeDiagram.nodes.find((n) => n.id === edge.from)?.label ?? edge.from;
                    const toLabel = activeDiagram.nodes.find((n) => n.id === edge.to)?.label ?? edge.to;
                    return (
                      <div
                        key={`${edge.from}-${edge.to}-${idx}`}
                        className="flex items-center justify-between gap-2 rounded-lg border border-border/60 bg-card/60 px-3 py-2"
                      >
                        <span className="text-foreground font-medium">
                          {fromLabel} → {toLabel}
                        </span>
                        <span className="text-[11px] text-cyan-700 dark:text-cyan-300 shrink-0">
                          {edge.protocol}
                          {edge.trustBoundary ? ' · Trust Boundary' : ''}
                        </span>
                      </div>
                    );
                  })}
                </div>
              </div>

              <p className="text-[11px] text-muted-foreground">
                <strong className="text-foreground">Screen-Reader Summary:</strong> {activeDiagram.accessibleDescription}
              </p>
              <p className="text-[11px] text-muted-foreground">
                <strong className="text-foreground">Source Basis:</strong> {activeDiagram.sourceBasis.join(' · ')}
              </p>
            </div>
          </section>

          {/* Platform Verification Matrix */}
          <section aria-labelledby="platform-matrix-heading" className={`${ds.card.base} p-5 space-y-3`}>
            <h3 id="platform-matrix-heading" className="text-sm font-semibold text-foreground flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-emerald-400" aria-hidden="true" />
              <span>Platform Implementation vs. Runtime Verification Matrix</span>
            </h3>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs border-collapse">
                <thead>
                  <tr className="border-b border-border text-muted-foreground">
                    <th className="py-2 pr-3">Platform</th>
                    <th className="py-2 pr-3">Build</th>
                    <th className="py-2 pr-3">CLI</th>
                    <th className="py-2 pr-3">Desktop GUI</th>
                    <th className="py-2">IPC, Credential Store &amp; Notes</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border/60">
                  {PLATFORM_VERIFICATION_MATRIX.map((row) => (
                    <tr key={row.platform} className="align-top">
                      <td className="py-3 pr-3 font-semibold text-foreground whitespace-nowrap">
                        {row.platform}
                      </td>
                      <td className="py-3 pr-3">
                        <span className={`px-2 py-0.5 rounded border text-[10px] font-semibold ${STATUS_BADGE_CLASSES[row.buildStatus]}`}>
                          {row.buildStatus}
                        </span>
                      </td>
                      <td className="py-3 pr-3">
                        <span className={`px-2 py-0.5 rounded border text-[10px] font-semibold ${STATUS_BADGE_CLASSES[row.cliStatus]}`}>
                          {row.cliStatus}
                        </span>
                      </td>
                      <td className="py-3 pr-3">
                        <span className={`px-2 py-0.5 rounded border text-[10px] font-semibold ${STATUS_BADGE_CLASSES[row.guiStatus]}`}>
                          {row.guiStatus}
                        </span>
                      </td>
                      <td className="py-3 text-muted-foreground space-y-1">
                        <div>{row.ipcTransport} · {row.credentialStore}</div>
                        <div>{row.notes}</div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        </div>
      )}
    </div>
  );
};

export default LocalAgentArchitectureSection;
