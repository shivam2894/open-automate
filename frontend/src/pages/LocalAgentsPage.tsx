import React, { useEffect, useState } from 'react';
import {
  Laptop,
  Plus,
  RefreshCw,
  Pencil,
  Trash2,
  CheckCircle2,
  Clock,
  WifiOff,
  ShieldOff,
  Terminal,
  Download,
  ShieldAlert,
  ShieldCheck,
  Check,
  X,
  HelpCircle,
  ChevronDown,
  ChevronUp,
  AlertTriangle,
  Copy,
} from 'lucide-react';
import { LocalAgentSummary } from '../types';
import {
  detectHighEntropyArchitecture,
  detectUserPlatform,
  fetchLocalAgentDownloadManifest,
  fetchLocalAgents,
  getDefaultPlatformFilter,
  getLocalAgentFriendlyStatus,
  getPlatformDisplayLabel,
  LOCAL_AGENT_PLATFORM_OPTIONS,
  LocalAgentDownloadManifest,
  LocalAgentPlatformFilter,
  matchesPlatformFilter,
  renameLocalAgent,
  revokeLocalAgent,
} from '../api/localAgents';
import { useToast } from '../context/ToastContext';
import { AddLocalAgentModal } from '../components/localagent/AddLocalAgentModal';
import { ConfirmModal } from '../components/common/ConfirmModal';

export const LocalAgentsPage: React.FC = () => {
  const toast = useToast();
  const [agents, setAgents] = useState<LocalAgentSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);

  const [editingWorkerId, setEditingWorkerId] = useState<string | null>(null);
  const [editName, setEditName] = useState('');
  const [renaming, setRenaming] = useState(false);

  const [revokeTarget, setRevokeTarget] = useState<LocalAgentSummary | null>(null);
  const [revoking, setRevoking] = useState(false);
  const [downloadManifest, setDownloadManifest] = useState<LocalAgentDownloadManifest | null>(null);
  const [manifestLoading, setManifestLoading] = useState(true);
  const [manifestError, setManifestError] = useState<string | null>(null);
  const userPlatform = detectUserPlatform();
  const initialArch: 'arm64' | 'x86_64' | 'unknown' =
    userPlatform.archReliable && userPlatform.arch ? userPlatform.arch : 'unknown';
  const [detectedArch, setDetectedArch] = useState<'arm64' | 'x86_64' | 'unknown'>(initialArch);
  const [platformFilter, setPlatformFilter] = useState<LocalAgentPlatformFilter>(() =>
    getDefaultPlatformFilter(userPlatform, initialArch)
  );
  const [userOverrodeFilter, setUserOverrodeFilter] = useState(false);
  const [guideOpen, setGuideOpen] = useState(false);
  const [guideOs, setGuideOs] = useState<'macos' | 'windows' | 'linux'>(
    userPlatform.os === 'windows' || userPlatform.os === 'linux' ? userPlatform.os : 'macos'
  );
  const [cleanupOpen, setCleanupOpen] = useState(false);
  const [cleanupOs, setCleanupOs] = useState<'macos' | 'windows' | 'linux'>(
    userPlatform.os === 'windows' || userPlatform.os === 'linux' ? userPlatform.os : 'macos'
  );
  const [copiedCommandId, setCopiedCommandId] = useState<string | null>(null);

  const handleCopyCommand = async (id: string, command: string) => {
    try {
      await navigator.clipboard.writeText(command);
      setCopiedCommandId(id);
      toast.success('Command copied to clipboard.');
      setTimeout(() => {
        setCopiedCommandId((prev) => (prev === id ? null : prev));
      }, 2000);
    } catch {
      toast.error('Failed to copy command.');
    }
  };

  const loadAgents = async (quiet = false) => {
    if (!quiet) setLoading(true);
    setError(null);
    try {
      const list = await fetchLocalAgents();
      setAgents(Array.isArray(list) ? list : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load Local Agents');
    } finally {
      if (!quiet) setLoading(false);
    }
  };

  const loadManifest = async () => {
    setManifestLoading(true);
    setManifestError(null);
    try {
      const manifest = await fetchLocalAgentDownloadManifest();
      setDownloadManifest(manifest);
    } catch (err) {
      setManifestError(err instanceof Error ? err.message : 'Failed to load desktop installer manifest');
      setDownloadManifest({
        available: false,
        agentVersion: '1.0.0',
        protocolVersion: '1.0',
        generatedAt: null,
        artifacts: [],
      });
    } finally {
      setManifestLoading(false);
    }
  };

  useEffect(() => {
    void loadAgents(false);
    void loadManifest();
    if (userPlatform.os === 'macos' && !userPlatform.archReliable) {
      void detectHighEntropyArchitecture().then((arch) => {
        if (arch !== 'unknown') {
          setDetectedArch(arch);
          if (!userOverrodeFilter) {
            setPlatformFilter(getDefaultPlatformFilter(userPlatform, arch));
          }
        }
      });
    }
    const interval = window.setInterval(() => {
      if (typeof document === 'undefined' || document.visibilityState === 'visible') {
        void loadAgents(true);
      }
    }, 10000);
    return () => window.clearInterval(interval);
  }, []);

  const handleStartRename = (agent: LocalAgentSummary) => {
    setEditingWorkerId(agent.workerId);
    setEditName(agent.displayName);
  };

  const handleSaveRename = async (workerId: string) => {
    const trimmed = editName.trim();
    if (!trimmed || trimmed.length > 80) {
      toast.error('Agent name must be between 1 and 80 characters.');
      return;
    }
    setRenaming(true);
    try {
      const updated = await renameLocalAgent(workerId, trimmed);
      setAgents((prev) => prev.map((a) => (a.workerId === workerId ? updated : a)));
      setEditingWorkerId(null);
      toast.success(`Renamed computer to "${updated.displayName}".`);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to rename agent');
    } finally {
      setRenaming(false);
    }
  };

  const handleConfirmRevoke = async () => {
    if (!revokeTarget) return;
    setRevoking(true);
    try {
      await revokeLocalAgent(revokeTarget.workerId);
      setAgents((prev) => prev.filter((a) => a.workerId !== revokeTarget.workerId));
      toast.success(`Revoked access for "${revokeTarget.displayName}".`);
      setRevokeTarget(null);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to revoke agent');
    } finally {
      setRevoking(false);
    }
  };

  const formatTimestamp = (iso?: string) => {
    if (!iso) return '—';
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? iso : d.toLocaleString();
  };

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <Laptop className="w-5 h-5 text-sky-400" />
            Local Agents
          </h1>
          <p className="text-xs text-muted-foreground mt-1">
            Connect your personal computers to execute tests on your local CPU, browsers, VPN, and internal apps.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => void loadAgents(false)}
            disabled={loading}
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-medium bg-surface border border-border text-foreground hover:bg-surface-raised transition-colors"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            Refresh
          </button>
          <button
            type="button"
            onClick={() => setIsAddModalOpen(true)}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-sky-600 hover:bg-sky-500 text-white transition-colors"
          >
            <Plus className="w-4 h-4" />
            Add Local Agent
          </button>
        </div>
      </div>

      {error && (
        <div role="alert" className="p-4 rounded-xl bg-rose-950/40 border border-rose-800/60 text-xs text-rose-200">
          {error}
        </div>
      )}

      {/* Empty State */}
      {!loading && !error && agents.length === 0 && (
        <div className="p-6 sm:p-8 rounded-2xl bg-surface border border-border">
          <div className="flex items-start gap-3">
            <div className="p-2.5 rounded-xl bg-sky-500/10 border border-sky-500/20 text-sky-400 shrink-0">
              <Laptop className="w-6 h-6" />
            </div>
            <div className="space-y-2">
              <h2 className="text-base font-semibold text-foreground">No computers paired yet</h2>
              <p className="text-xs text-muted-foreground leading-relaxed max-w-2xl">
                A Local Agent lets you run OpenAutomate tests directly on your own computer instead of shared server workers.
                Use it when your tests need local network access, corporate VPN connectivity, or localhost applications.
              </p>
            </div>
          </div>
        </div>
      )}

      {/* Agent Cards */}
      {agents.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {agents.map((agent) => {
            const st = getLocalAgentFriendlyStatus(agent);
            const isEditing = editingWorkerId === agent.workerId;
            return (
              <div
                key={agent.workerId}
                className="p-5 rounded-2xl bg-surface border border-border space-y-4 flex flex-col justify-between"
              >
                <div className="space-y-3">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0 flex-1">
                      {isEditing ? (
                        <div className="flex items-center gap-1.5">
                          <input
                            type="text"
                            value={editName}
                            onChange={(e) => setEditName(e.target.value)}
                            aria-label="Agent display name"
                            maxLength={80}
                            className="w-full px-2.5 py-1 rounded-lg bg-background border border-border text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-sky-500"
                          />
                          <button
                            type="button"
                            disabled={renaming}
                            onClick={() => void handleSaveRename(agent.workerId)}
                            aria-label="Save agent name"
                            className="p-1.5 rounded-lg bg-emerald-600/20 text-emerald-300 border border-emerald-600/40 hover:bg-emerald-600/30"
                          >
                            <Check className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => setEditingWorkerId(null)}
                            aria-label="Cancel rename"
                            className="p-1.5 rounded-lg bg-slate-800 text-slate-300 hover:bg-slate-700"
                          >
                            <X className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      ) : (
                        <h3 className="text-sm font-semibold text-foreground truncate">{agent.displayName}</h3>
                      )}
                      <p className="text-[11px] text-muted-foreground mt-0.5">
                        {[agent.os, agent.arch, agent.agentVersion ? `Agent v${agent.agentVersion}` : null]
                          .filter(Boolean)
                          .join(' · ') || 'Personal Computer'}
                      </p>
                    </div>

                    <span
                      className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[11px] font-medium border shrink-0 ${
                        st.tone === 'online'
                          ? 'bg-emerald-950/70 text-emerald-300 border-emerald-700/50'
                          : st.tone === 'busy'
                            ? 'bg-amber-950/70 text-amber-300 border-amber-700/50'
                            : st.tone === 'revoked'
                              ? 'bg-rose-950/70 text-rose-300 border-rose-700/50'
                              : 'bg-slate-800 text-slate-400 border-slate-700'
                      }`}
                    >
                      {st.tone === 'online' && <CheckCircle2 className="w-3 h-3" />}
                      {st.tone === 'busy' && <Clock className="w-3 h-3" />}
                      {st.tone === 'offline' && <WifiOff className="w-3 h-3" />}
                      {st.tone === 'revoked' && <ShieldOff className="w-3 h-3" />}
                      {st.label}
                    </span>
                  </div>

                  <div className="grid grid-cols-2 gap-2 text-[11px] bg-background/50 p-3 rounded-xl border border-border">
                    <div>
                      <span className="text-muted-foreground block">Availability</span>
                      <span className="font-medium text-foreground">
                        {st.eligible ? 'Ready for executions' : 'Unavailable'}
                      </span>
                    </div>
                    <div>
                      <span className="text-muted-foreground block">Last Heartbeat</span>
                      <span className="font-medium text-foreground">{formatTimestamp(agent.lastHeartbeatAt)}</span>
                    </div>
                    <div>
                      <span className="text-muted-foreground block">Paired</span>
                      <span className="font-medium text-foreground">{formatTimestamp(agent.pairedAt)}</span>
                    </div>
                    <div>
                      <span className="text-muted-foreground block">Browsers</span>
                      <span className="font-medium text-foreground">
                        {agent.browserCapabilities && agent.browserCapabilities.length > 0
                          ? agent.browserCapabilities.map((b) => b.browserEngine).join(', ')
                          : 'Chromium, Firefox, WebKit'}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="flex items-center justify-end gap-2 pt-2 border-t border-border">
                  <button
                    type="button"
                    onClick={() => handleStartRename(agent)}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                  >
                    <Pencil className="w-3.5 h-3.5" />
                    Rename
                  </button>
                  <button
                    type="button"
                    onClick={() => setRevokeTarget(agent)}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs text-rose-400 hover:text-rose-300 hover:bg-rose-950/40 transition-colors"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    Revoke Access
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Installer Manifest Error Banner */}
      {manifestError && !manifestLoading && (
        <div
          role="alert"
          className="p-4 rounded-xl bg-rose-950/30 border border-rose-500/30 text-xs text-rose-200 flex items-center justify-between gap-3"
        >
          <div className="flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />
            <span>Could not load desktop installer list: {manifestError}</span>
          </div>
          <button
            type="button"
            onClick={() => void loadManifest()}
            className="px-3 py-1 rounded-lg bg-rose-500/20 hover:bg-rose-500/30 text-rose-200 font-medium transition-colors"
          >
            Retry
          </button>
        </div>
      )}

      {/* Published Desktop Installers */}
      {downloadManifest?.available && downloadManifest.artifacts.length > 0 && (
        <div className="p-5 rounded-2xl bg-surface border border-border space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-sm font-semibold text-foreground flex flex-wrap items-center gap-2">
                <Download className="w-4 h-4 text-sky-400" />
                <span>Desktop Installers (v{downloadManifest.agentVersion})</span>
                {downloadManifest.releaseChannel && (
                  <span
                    className={`px-2 py-0.5 rounded-full text-[10px] font-medium border ${
                      downloadManifest.releaseChannel === 'STABLE'
                        ? 'bg-emerald-500/15 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300 border-emerald-500/30 dark:border-emerald-700/50'
                        : downloadManifest.releaseChannel === 'RELEASE_CANDIDATE'
                          ? 'bg-sky-500/15 text-sky-700 dark:bg-sky-950/60 dark:text-sky-300 border-sky-500/30 dark:border-sky-700/50'
                          : 'bg-amber-500/15 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300 border-amber-500/30 dark:border-amber-700/50'
                    }`}
                  >
                    {downloadManifest.releaseChannel === 'STABLE'
                      ? 'Stable'
                      : downloadManifest.releaseChannel === 'RELEASE_CANDIDATE'
                        ? 'Release Candidate'
                        : 'Development'}
                  </span>
                )}
              </h2>
              <p className="text-[11px] text-muted-foreground mt-0.5">
                Desktop GUI &amp; CLI installers with bundled JDK 21 runtime (no Node.js or Java install required) · Protocol v{downloadManifest.protocolVersion} · Detected platform: {userPlatform.label}{detectedArch !== 'unknown' ? ` (${detectedArch})` : ''}.
              </p>
            </div>
            {downloadManifest.releaseNotesAvailable && downloadManifest.releaseNotesUrl && (
              <a
                href={downloadManifest.releaseNotesUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="text-xs font-medium text-sky-700 dark:text-sky-400 hover:text-sky-600 dark:hover:text-sky-300 underline-offset-2 hover:underline"
              >
                Release Notes
              </a>
            )}
          </div>

          {userPlatform.os === 'macos' && detectedArch === 'unknown' && (
            <div className="p-3 rounded-xl bg-sky-500/10 border border-sky-500/30 text-[11px] text-sky-800 dark:bg-sky-950/30 dark:text-sky-200">
              macOS CPU architecture cannot be detected reliably from your browser. Choose{' '}
              <strong>Apple Silicon (ARM64)</strong> for M1–M4 Macs or <strong>Intel (x86_64)</strong> for Intel Macs.
            </div>
          )}

          {userPlatform.os === 'unknown' && (
            <div className="p-3 rounded-xl bg-amber-500/10 border border-amber-500/30 text-[11px] text-amber-800 dark:bg-amber-950/30 dark:text-amber-200">
              Your operating system could not be detected automatically. Select your platform below to filter installers.
            </div>
          )}

          <div
            role="group"
            aria-label="Filter installers by platform"
            className="flex flex-wrap items-center gap-1.5"
          >
            {LOCAL_AGENT_PLATFORM_OPTIONS.map((option) => {
              const active = platformFilter === option.id;
              return (
                <button
                  key={option.id}
                  type="button"
                  aria-pressed={active}
                  onClick={() => {
                    setUserOverrodeFilter(true);
                    setPlatformFilter(option.id);
                  }}
                  className={`px-2.5 py-1 rounded-lg text-[11px] font-medium border transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 active:scale-[0.98] ${
                    active
                      ? 'bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200 border-sky-500/40 dark:border-sky-500/50'
                      : 'bg-background/60 text-muted-foreground border-border hover:text-foreground hover:border-slate-600'
                  }`}
                >
                  {option.label}
                </button>
              );
            })}
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
            {downloadManifest.artifacts
              .filter((art) => matchesPlatformFilter(art, platformFilter))
              .map((art) => {
                const osMatches = userPlatform.os !== 'unknown' && art.os.toLowerCase() === userPlatform.os;
                const isRecommended = osMatches && (detectedArch === 'unknown' || art.arch.toLowerCase() === detectedArch);
                const sizeMb = (art.sizeBytes / (1024 * 1024)).toFixed(1);
                return (
                  <div
                    key={art.filename}
                    className={`p-3.5 rounded-xl border space-y-2.5 ${
                      isRecommended
                        ? 'bg-sky-500/10 border-sky-500/40 dark:bg-sky-950/20'
                        : 'bg-background/60 border-border'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-foreground">
                        {getPlatformDisplayLabel(art.os, art.arch)} · .{art.packageType}
                      </span>
                      {isRecommended && (
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-300 border border-sky-500/30">
                          Recommended
                        </span>
                      )}
                    </div>

                    <div className="text-[11px] text-muted-foreground space-y-1">
                      <div className="truncate font-mono text-[10px] text-foreground/80" title={art.filename}>
                        {art.filename} ({sizeMb} MB)
                      </div>
                      <div className="flex items-center gap-1">
                        {art.signed ? (
                          <span className="inline-flex items-center gap-1 text-emerald-700 dark:text-emerald-400">
                            <ShieldCheck className="w-3 h-3" />
                            Signed
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 text-amber-700 dark:text-amber-300">
                            <ShieldAlert className="w-3 h-3" />
                            Unsigned Dev Build
                          </span>
                        )}
                      </div>
                    </div>

                    <div className="pt-1 flex flex-wrap items-center gap-2">
                      <a
                        href={art.downloadUrl}
                        download={art.filename}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-sky-600 hover:bg-sky-500 text-white transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-400 active:scale-[0.98]"
                      >
                        <Download className="w-3.5 h-3.5" />
                        Download
                      </a>
                      {art.os.toLowerCase() === 'linux' && art.signed && (
                        <>
                          <a
                            href={`/${art.filename}.asc`}
                            download={`${art.filename}.asc`}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-[11px] font-medium border border-emerald-500/40 bg-emerald-500/10 text-emerald-300 hover:bg-emerald-500/20 transition-colors"
                          >
                            GPG Signature (.asc)
                          </a>
                          <a
                            href="/openautomate-local-agent-signing-key.asc"
                            download="openautomate-local-agent-signing-key.asc"
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-[11px] font-medium border border-border bg-background/60 text-muted-foreground hover:text-foreground transition-colors"
                          >
                            Public Key
                          </a>
                        </>
                      )}
                    </div>
                  </div>
                );
              })}
          </div>

          {downloadManifest.artifacts.filter((art) => matchesPlatformFilter(art, platformFilter)).length === 0 && (
            <div className="p-4 rounded-xl bg-background/60 border border-border text-xs text-muted-foreground flex items-center justify-between gap-3">
              <span>No installers match the selected platform filter.</span>
              <button
                type="button"
                onClick={() => setPlatformFilter('all')}
                className="text-sky-400 hover:text-sky-300 font-medium"
              >
                Show All Platforms
              </button>
            </div>
          )}
        </div>
      )}

      {/* Standalone CLI Tool & Commands Guide */}
      <div className="p-5 rounded-2xl bg-surface border border-border flex flex-wrap items-center justify-between gap-4">
        <div className="space-y-1">
          <h2 className="text-sm font-semibold text-foreground flex items-center gap-2">
            <Terminal className="w-4 h-4 text-sky-400" />
            <span>Standalone CLI Tool (Cross-Platform JAR)</span>
          </h2>
          <p className="text-[11px] text-muted-foreground">
            Same <code>openautomate-local-agent-1.0.0.jar</code> file works on macOS, Windows, and Linux (requires Java 21+).
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <a
            href="/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0.jar"
            download="openautomate-local-agent-1.0.0.jar"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-sky-600 hover:bg-sky-500 text-white transition-colors"
          >
            <Download className="w-3.5 h-3.5" />
            Download CLI JAR
          </a>
          <a
            href="/OpenAutomate-Local-Agent-CLI-Commands-Guide.pdf"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-[11px] font-medium border border-sky-500/40 bg-sky-500/10 text-sky-800 dark:text-sky-300 hover:bg-sky-500/20 transition-colors"
          >
            CLI Commands Guide (PDF)
          </a>
        </div>
      </div>

      {/* Setup, Verification & Troubleshooting Guide */}
      <div className="p-5 rounded-2xl bg-surface border border-border space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <button
            type="button"
            aria-expanded={guideOpen}
            onClick={() => setGuideOpen((prev) => !prev)}
            className="flex-1 flex items-center justify-between gap-3 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 rounded-lg"
          >
            <div className="flex items-center gap-2">
              <HelpCircle className="w-4 h-4 text-sky-400 shrink-0" />
              <div>
                <h2 className="text-sm font-semibold text-foreground">Setup &amp; Troubleshooting</h2>
                <p className="text-[11px] text-muted-foreground">
                  Step-by-step instructions to install, pair, run your first test on My Local PC, and uninstall cleanly.
                </p>
              </div>
            </div>
            {guideOpen ? (
              <ChevronUp className="w-4 h-4 text-muted-foreground shrink-0" />
            ) : (
              <ChevronDown className="w-4 h-4 text-muted-foreground shrink-0" />
            )}
          </button>
          <a
            href="/OpenAutomate-Local-Agent-Setup-and-Troubleshooting-Guide.pdf"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-[11px] font-medium border border-sky-500/40 bg-sky-500/10 text-sky-800 dark:text-sky-300 hover:bg-sky-500/20 transition-colors shrink-0"
          >
            Setup &amp; Troubleshooting Guide (PDF)
          </a>
        </div>

        {guideOpen && (
          <div className="pt-2 border-t border-border space-y-4 text-xs text-muted-foreground">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <div className="p-3 rounded-xl bg-background/60 border border-border space-y-1">
                <div className="font-semibold text-foreground">1. Install</div>
                <p className="text-[11px]">
                  Download your OS installer above and install the app.
                </p>
              </div>
              <div className="p-3 rounded-xl bg-background/60 border border-border space-y-1">
                <div className="font-semibold text-foreground">2. Pair Once &amp; Start</div>
                <p className="text-[11px]">
                  Click <strong>Add Local Agent</strong> above, run the one-time <code>pair</code> command, then keep the agent running.
                </p>
              </div>
              <div className="p-3 rounded-xl bg-background/60 border border-border space-y-1">
                <div className="font-semibold text-foreground">3. Run on My Local PC</div>
                <p className="text-[11px]">
                  Open any Test Case or Test Suite, select <strong>My Local PC</strong> as the execution target, and click Execute.
                </p>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Operating system guide">
              {(['macos', 'windows', 'linux'] as const).map((osKey) => (
                <button
                  key={osKey}
                  type="button"
                  aria-pressed={guideOs === osKey}
                  onClick={() => setGuideOs(osKey)}
                  className={`px-2.5 py-1 rounded-lg text-[11px] font-medium border transition-colors ${
                    guideOs === osKey
                      ? 'bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200 border-sky-500/40 dark:border-sky-500/50'
                      : 'bg-background/60 text-muted-foreground border-border hover:text-foreground'
                  }`}
                >
                  {osKey === 'macos' ? 'macOS (.dmg)' : osKey === 'windows' ? 'Windows (.msi)' : 'Linux (.deb)'}
                </button>
              ))}
            </div>

            {guideOs === 'macos' && (
              <div className="p-3.5 rounded-xl bg-background/60 border border-border space-y-2 text-[11px]">
                <div><strong className="text-foreground">Install:</strong> Open the <code>.dmg</code> and drag <code>OpenAutomate Local Agent.app</code> into <code>/Applications</code>.</div>
                <div><strong className="text-foreground">Unsigned dev build prompt:</strong> If macOS Gatekeeper blocks an unsigned development build, Control-click the app in Applications and choose <strong>Open</strong>, or run <code>xattr -dr com.apple.quarantine "/Applications/OpenAutomate Local Agent.app"</code>.</div>
                <div><strong className="text-foreground">Health check &amp; browsers:</strong> Run <code>"/Applications/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent" doctor</code> and <code>install-browsers</code>.</div>
                <div><strong className="text-foreground">Uninstall:</strong> Run the packaged uninstall script or remove <code>/Applications/OpenAutomate Local Agent.app</code> and <code>~/.openautomate-local-agent</code>.</div>
              </div>
            )}

            {guideOs === 'windows' && (
              <div className="p-3.5 rounded-xl bg-background/60 border border-border space-y-2 text-[11px]">
                <div><strong className="text-foreground">Install:</strong> Run the <code>.msi</code> installer (installs per-user under <code>%LOCALAPPDATA%\OpenAutomate Local Agent\</code>).</div>
                <div><strong className="text-foreground">Unsigned dev build prompt:</strong> If Windows SmartScreen warns on an unsigned development build, click <strong>More info</strong> → <strong>Run anyway</strong>.</div>
                <div><strong className="text-foreground">Health check &amp; browsers:</strong> Run <code>"%LOCALAPPDATA%\OpenAutomate Local Agent\OpenAutomate Local Agent.exe" doctor</code> and <code>install-browsers</code>.</div>
                <div><strong className="text-foreground">Uninstall:</strong> Use <strong>Settings → Apps → Installed apps → OpenAutomate Local Agent</strong> and optionally clear <code>%LOCALAPPDATA%\OpenAutomate\LocalAgent</code>.</div>
              </div>
            )}

            {guideOs === 'linux' && (
              <div className="p-3.5 rounded-xl bg-background/60 border border-border space-y-2 text-[11px]">
                <div><strong className="text-foreground">Install:</strong> <code>sudo dpkg -i OpenAutomate-Local-Agent-*.deb &amp;&amp; sudo apt-get install -f</code></div>
                <div><strong className="text-foreground">Health check &amp; browsers:</strong> Run <code>/opt/openautomate-local-agent/bin/openautomate-local-agent doctor</code> and <code>install-browsers</code>.</div>
                <div><strong className="text-foreground">Uninstall:</strong> <code>sudo apt remove openautomate-local-agent</code> (remove <code>~/.openautomate-local-agent</code> if you also want to clear credentials).</div>
              </div>
            )}
          </div>
        )}
      </div>

      {/* Complete Uninstall & Cleanup Guide */}
      <div className="p-5 rounded-2xl bg-surface border border-border space-y-3">
        <button
          type="button"
          aria-expanded={cleanupOpen}
          onClick={() => setCleanupOpen((prev) => !prev)}
          className="w-full flex items-center justify-between gap-3 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 rounded-lg"
        >
          <div className="flex items-center gap-2">
            <Trash2 className="w-4 h-4 text-rose-400 shrink-0" />
            <div>
              <h2 className="text-sm font-semibold text-foreground">Complete Uninstall &amp; Cleanup (Desktop App &amp; CLI)</h2>
              <p className="text-[11px] text-muted-foreground">
                Step-by-step commands to completely remove the Local Agent desktop app, CLI JAR, background services, logs, and saved credentials.
              </p>
            </div>
          </div>
          {cleanupOpen ? (
            <ChevronUp className="w-4 h-4 text-muted-foreground shrink-0" />
          ) : (
            <ChevronDown className="w-4 h-4 text-muted-foreground shrink-0" />
          )}
        </button>

        {cleanupOpen && (
          <div className="pt-3 border-t border-border space-y-4 text-xs text-muted-foreground">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Cleanup operating system">
                {(['macos', 'windows', 'linux'] as const).map((osKey) => (
                  <button
                    key={osKey}
                    type="button"
                    aria-pressed={cleanupOs === osKey}
                    onClick={() => setCleanupOs(osKey)}
                    className={`px-2.5 py-1 rounded-lg text-[11px] font-medium border transition-colors ${
                      cleanupOs === osKey
                        ? 'bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200 border-sky-500/40 dark:border-sky-500/50'
                        : 'bg-background/60 text-muted-foreground border-border hover:text-foreground'
                    }`}
                  >
                    {osKey === 'macos' ? 'macOS' : osKey === 'windows' ? 'Windows (PowerShell)' : 'Linux (.deb / CLI)'}
                  </button>
                ))}
              </div>
              <span className="text-[11px] text-muted-foreground">
                Tip: Also click <strong className="text-foreground">Revoke Access</strong> on the paired computer card above if retiring the machine.
              </span>
            </div>

            {cleanupOs === 'macos' && (
              <div className="space-y-3 text-[11px]">
                {[
                  {
                    id: 'mac-stop',
                    title: '1. Stop running agent processes & unload LaunchAgent',
                    cmd: `launchctl bootout "gui/$(id -u)" "$HOME/Library/LaunchAgents/com.openautomate.localagent.plist" 2>/dev/null || true\npkill -f "OpenAutomate Local Agent" 2>/dev/null || true\npkill -f "openautomate-local-agent" 2>/dev/null || true`,
                  },
                  {
                    id: 'mac-files',
                    title: '2. Remove Desktop App, state directory, GUI settings, LaunchAgent & logs',
                    cmd: `rm -rf "/Applications/OpenAutomate Local Agent.app" \\\n       "$HOME/Applications/OpenAutomate Local Agent.app" \\\n       "$HOME/.openautomate-local-agent" \\\n       "$HOME/Library/Application Support/openautomate-local-agent-gui" \\\n       "$HOME/Library/LaunchAgents/com.openautomate.localagent.plist" \\\n       "$HOME/Library/Logs/OpenAutomate Local Agent" \\\n       "$HOME/Library/Caches/com.openautomate.local-agent" \\\n       "$HOME/Library/Preferences/com.openautomate.local-agent.plist"`,
                  },
                  {
                    id: 'mac-keychain',
                    title: '3. Remove saved Keychain pairing credential & any downloaded CLI JAR',
                    cmd: `security delete-generic-password -s "com.openautomate.local-agent" 2>/dev/null || true\nrm -f "$HOME/Downloads/openautomate-local-agent-"*.jar "$HOME/Downloads/openautomate-local-agent-"*.dmg`,
                  },
                ].map((step) => (
                  <div key={step.id} className="p-3 rounded-xl bg-background/60 border border-border space-y-2">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-foreground">{step.title}</span>
                      <button
                        type="button"
                        onClick={() => void handleCopyCommand(step.id, step.cmd)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded-md text-[10px] font-medium border border-border bg-surface hover:bg-muted text-muted-foreground hover:text-foreground transition-colors"
                      >
                        {copiedCommandId === step.id ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                        {copiedCommandId === step.id ? 'Copied' : 'Copy'}
                      </button>
                    </div>
                    <pre className="p-2.5 rounded-lg bg-black/40 border border-border/60 font-mono text-[10px] text-foreground/90 overflow-x-auto whitespace-pre-wrap break-all">{step.cmd}</pre>
                  </div>
                ))}
              </div>
            )}

            {cleanupOs === 'windows' && (
              <div className="space-y-3 text-[11px]">
                {[
                  {
                    id: 'win-stop',
                    title: '1. Stop running Desktop App and Local Agent daemon processes',
                    cmd: `taskkill /F /IM "OpenAutomate Local Agent.exe" /T 2>$null\nGet-CimInstance Win32_Process -Filter "CommandLine LIKE '%openautomate-local-agent%'" | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }`,
                  },
                  {
                    id: 'win-uninstall',
                    title: '2. Uninstall the MSI package (via Settings → Apps → OpenAutomate Local Agent, or PowerShell)',
                    cmd: `Get-Package -Name "*OpenAutomate Local Agent*" -ErrorAction SilentlyContinue | Uninstall-Package -Force`,
                  },
                  {
                    id: 'win-files',
                    title: '3. Remove user state, Electron GUI data, startup entry & downloaded files',
                    cmd: `Remove-Item -Recurse -Force "$env:USERPROFILE\\.openautomate-local-agent", "$env:APPDATA\\openautomate-local-agent-gui", "$env:LOCALAPPDATA\\OpenAutomate", "$env:LOCALAPPDATA\\OpenAutomate Local Agent" -ErrorAction SilentlyContinue\nRemove-ItemProperty -Path "HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Run" -Name "OpenAutomateLocalAgent" -ErrorAction SilentlyContinue\nRemove-Item "$env:USERPROFILE\\Downloads\\openautomate-local-agent-*.jar", "$env:USERPROFILE\\Downloads\\openautomate-local-agent-*.msi" -ErrorAction SilentlyContinue`,
                  },
                  {
                    id: 'win-cred',
                    title: '4. Remove saved Windows Credential Manager entries',
                    cmd: `cmdkey /list | Select-String "com.openautomate.local-agent" | ForEach-Object { if ($_ -match "Target:\\s*(.+)$") { cmdkey /delete:$($Matches[1].Trim()) } }`,
                  },
                ].map((step) => (
                  <div key={step.id} className="p-3 rounded-xl bg-background/60 border border-border space-y-2">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-foreground">{step.title}</span>
                      <button
                        type="button"
                        onClick={() => void handleCopyCommand(step.id, step.cmd)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded-md text-[10px] font-medium border border-border bg-surface hover:bg-muted text-muted-foreground hover:text-foreground transition-colors"
                      >
                        {copiedCommandId === step.id ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                        {copiedCommandId === step.id ? 'Copied' : 'Copy'}
                      </button>
                    </div>
                    <pre className="p-2.5 rounded-lg bg-black/40 border border-border/60 font-mono text-[10px] text-foreground/90 overflow-x-auto whitespace-pre-wrap break-all">{step.cmd}</pre>
                  </div>
                ))}
              </div>
            )}

            {cleanupOs === 'linux' && (
              <div className="space-y-3 text-[11px]">
                {[
                  {
                    id: 'lin-stop',
                    title: '1. Stop running processes & disable systemd user service',
                    cmd: `systemctl --user disable --now openautomate-local-agent.service 2>/dev/null || true\npkill -f "OpenAutomate Local Agent" 2>/dev/null || true\npkill -f "openautomate-local-agent" 2>/dev/null || true`,
                  },
                  {
                    id: 'lin-pkg',
                    title: '2. Purge the .deb package',
                    cmd: `sudo apt-get remove --purge -y openautomate-local-agent`,
                  },
                  {
                    id: 'lin-files',
                    title: '3. Remove user state, GUI config, autostart files, keyring secret & downloaded JAR',
                    cmd: `rm -rf "$HOME/.openautomate-local-agent" \\\n       "$HOME/.config/openautomate-local-agent-gui" \\\n       "$HOME/.config/systemd/user/openautomate-local-agent.service" \\\n       "$HOME/.config/autostart/openautomate-local-agent.desktop"\nsecret-tool clear service com.openautomate.local-agent 2>/dev/null || true\nrm -f "$HOME/Downloads/openautomate-local-agent-"*.jar "$HOME/Downloads/openautomate-local-agent-"*.deb`,
                  },
                ].map((step) => (
                  <div key={step.id} className="p-3 rounded-xl bg-background/60 border border-border space-y-2">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-foreground">{step.title}</span>
                      <button
                        type="button"
                        onClick={() => void handleCopyCommand(step.id, step.cmd)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded-md text-[10px] font-medium border border-border bg-surface hover:bg-muted text-muted-foreground hover:text-foreground transition-colors"
                      >
                        {copiedCommandId === step.id ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                        {copiedCommandId === step.id ? 'Copied' : 'Copy'}
                      </button>
                    </div>
                    <pre className="p-2.5 rounded-lg bg-black/40 border border-border/60 font-mono text-[10px] text-foreground/90 overflow-x-auto whitespace-pre-wrap break-all">{step.cmd}</pre>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      <AddLocalAgentModal
        isOpen={isAddModalOpen}
        existingWorkerIds={agents.map((a) => a.workerId)}
        onClose={() => setIsAddModalOpen(false)}
        onPaired={(agent) => {
          setAgents((prev) => [agent, ...prev]);
          toast.success(`Paired "${agent.displayName}".`);
        }}
      />

      <ConfirmModal
        isOpen={Boolean(revokeTarget)}
        onCancel={() => setRevokeTarget(null)}
        onConfirm={() => void handleConfirmRevoke()}
        title="Revoke Local Agent Access?"
        message={
          revokeTarget
            ? `Revoking "${revokeTarget.displayName}" immediately removes its authorization to poll or execute tests. Any active execution on this computer will be cancelled by the Control Plane.`
            : ''
        }
        confirmLabel={revoking ? 'Revoking...' : 'Revoke Access'}
        isDanger={true}
        isLoading={revoking}
      />
    </div>
  );
};
