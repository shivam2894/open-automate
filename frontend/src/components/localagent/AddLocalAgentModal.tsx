import React, { useEffect, useState } from 'react';
import {
  X,
  Copy,
  Check,
  Laptop,
  Clock,
  Terminal,
  RefreshCw,
  CheckCircle2,
  AlertTriangle,
} from 'lucide-react';
import { LocalAgentSummary, PairingTokenResponse } from '../../types';
import { createPairingToken, detectUserPlatform, fetchLocalAgents } from '../../api/localAgents';

type PairingRuntimeMode = 'installed-macos' | 'installed-windows' | 'installed-linux' | 'jar';

const RUNTIME_MODES: Array<{ id: PairingRuntimeMode; label: string; prefix: string; startCmd: string }> = [
  {
    id: 'installed-macos',
    label: 'macOS App',
    prefix: '"/Applications/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent"',
    startCmd: '"/Applications/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent" start',
  },
  {
    id: 'installed-windows',
    label: 'Windows App',
    prefix: '"%LOCALAPPDATA%\\OpenAutomate Local Agent\\OpenAutomate Local Agent.exe"',
    startCmd: '"%LOCALAPPDATA%\\OpenAutomate Local Agent\\OpenAutomate Local Agent.exe" start',
  },
  {
    id: 'installed-linux',
    label: 'Linux App',
    prefix: '/opt/openautomate-local-agent/bin/openautomate-local-agent',
    startCmd: '/opt/openautomate-local-agent/bin/openautomate-local-agent start',
  },
  {
    id: 'jar',
    label: 'Standalone JAR (Java 21+)',
    prefix: 'java -jar openautomate-local-agent-1.0.0.jar',
    startCmd: 'java -jar openautomate-local-agent-1.0.0.jar',
  },
];

interface AddLocalAgentModalProps {
  isOpen: boolean;
  existingWorkerIds: string[];
  onClose: () => void;
  onPaired: (agent: LocalAgentSummary) => void;
}

export const AddLocalAgentModal: React.FC<AddLocalAgentModalProps> = ({
  isOpen,
  existingWorkerIds,
  onClose,
  onPaired,
}) => {
  // Pairing token is stored ONLY in ephemeral React state (never localStorage or URLs)
  const [tokenData, setTokenData] = useState<PairingTokenResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copiedToken, setCopiedToken] = useState(false);
  const [copiedCommand, setCopiedCommand] = useState(false);
  const [remainingSeconds, setRemainingSeconds] = useState<number>(0);
  const [pairedAgent, setPairedAgent] = useState<LocalAgentSummary | null>(null);
  const detectedPlatform = detectUserPlatform();
  const [runtimeMode, setRuntimeMode] = useState<PairingRuntimeMode>(
    detectedPlatform.os === 'windows'
      ? 'installed-windows'
      : detectedPlatform.os === 'linux'
        ? 'installed-linux'
        : 'installed-macos'
  );

  const serverOrigin =
    typeof window !== 'undefined' && window.location?.origin
      ? window.location.origin
      : 'http://localhost:8080';

  const requestToken = async () => {
    setLoading(true);
    setError(null);
    setPairedAgent(null);
    try {
      const res = await createPairingToken();
      setTokenData(res);
      setRemainingSeconds(res.ttlSeconds || 300);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to generate pairing token');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (!isOpen) {
      // Clear token from frontend state when dialog closes
      setTokenData(null);
      setError(null);
      setPairedAgent(null);
      setCopiedToken(false);
      setCopiedCommand(false);
      setRemainingSeconds(0);
      return;
    }
    void requestToken();
  }, [isOpen]);

  // Expiry countdown
  useEffect(() => {
    if (!isOpen || !tokenData || pairedAgent) return;
    const timer = window.setInterval(() => {
      setRemainingSeconds((prev) => Math.max(0, prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [isOpen, tokenData, pairedAgent]);

  const hasTimeRemaining = remainingSeconds > 0;

  // Poll backend to detect newly registered Local Agent
  useEffect(() => {
    if (!isOpen || !tokenData || !hasTimeRemaining || pairedAgent) return;
    let cancelled = false;
    const pollOnce = async () => {
      try {
        const list = await fetchLocalAgents();
        if (cancelled) return;
        const newlyPaired = list.find((a) => !existingWorkerIds.includes(a.workerId));
        if (newlyPaired) {
          setPairedAgent(newlyPaired);
          setTokenData(null); // Clear token once pairing completes
          onPaired(newlyPaired);
        }
      } catch {
        // Ignore transient poll errors
      }
    };
    void pollOnce();
    const poll = window.setInterval(() => {
      void pollOnce();
    }, 2500);
    return () => {
      cancelled = true;
      window.clearInterval(poll);
    };
  }, [isOpen, tokenData, hasTimeRemaining, pairedAgent, existingWorkerIds, onPaired]);

  if (!isOpen) return null;

  const selectedRuntime = RUNTIME_MODES.find((m) => m.id === runtimeMode) ?? RUNTIME_MODES[0];
  const cliCommand = tokenData
    ? `${selectedRuntime.prefix} pair --token=${tokenData.pairingCode} --openautomate.local-agent.server-url=${serverOrigin}`
    : '';

  const copyText = async (value: string, kind: 'token' | 'cmd') => {
    try {
      await navigator.clipboard.writeText(value);
      if (kind === 'token') {
        setCopiedToken(true);
        window.setTimeout(() => setCopiedToken(false), 2000);
      } else {
        setCopiedCommand(true);
        window.setTimeout(() => setCopiedCommand(false), 2000);
      }
    } catch {
      // Clipboard API unavailable
    }
  };

  const formatCountdown = (secs: number) => {
    const m = Math.floor(secs / 60);
    const s = secs % 60;
    return `${m}:${s.toString().padStart(2, '0')}`;
  };

  return (
    <div
      className="fixed inset-0 !mt-0 z-[60] flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn"
      role="dialog"
      aria-modal="true"
      aria-labelledby="add-local-agent-title"
    >
      <div className="relative w-full max-w-lg bg-card border border-border rounded-2xl shadow-2xl overflow-hidden text-card-foreground oa-modal-enter">
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-surface/60">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-sky-500/10 border border-sky-500/20 text-sky-600 dark:text-sky-400">
              <Laptop className="w-5 h-5" />
            </div>
            <div>
              <h2 id="add-local-agent-title" className="text-base font-bold text-foreground">
                Add Local Agent
              </h2>
              <p className="text-xs text-muted-foreground">
                Pair a personal computer using a short-lived, single-use token
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            aria-label="Close Add Local Agent dialog"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-6 space-y-4">
          {loading && (
            <div className="py-6 text-center text-xs text-muted-foreground flex items-center justify-center gap-2">
              <RefreshCw className="w-4 h-4 animate-spin text-sky-600 dark:text-sky-400" />
              Generating single-use pairing token...
            </div>
          )}

          {error && (
            <div
              role="alert"
              className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/25 text-xs text-rose-700 dark:text-rose-200 flex items-start gap-2"
            >
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-rose-600 dark:text-rose-400" />
              <div className="space-y-1">
                <p>{error}</p>
                <button
                  type="button"
                  onClick={() => void requestToken()}
                  className="text-sky-700 dark:text-sky-300 underline hover:text-sky-600 dark:hover:text-sky-200"
                >
                  Try again
                </button>
              </div>
            </div>
          )}

          {pairedAgent && (
            <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/25 space-y-2">
              <div className="flex items-center gap-2 text-sm font-semibold text-emerald-700 dark:text-emerald-300">
                <CheckCircle2 className="w-5 h-5" />
                Computer Paired Successfully
              </div>
              <p className="text-xs text-foreground/80">
                <span className="font-semibold text-foreground">{pairedAgent.displayName}</span> is now connected to your account. Start the agent with{' '}
                <code className="px-1.5 py-0.5 rounded bg-surface border border-border text-sky-700 dark:text-sky-300 break-all">
                  {selectedRuntime.startCmd}
                </code>{' '}
                if it is not already running.
              </p>
            </div>
          )}

          {!loading && tokenData && !pairedAgent && (
            <>
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-foreground/85">One-Time Pairing Token</span>
                <span
                  className={`inline-flex items-center gap-1 font-mono px-2 py-0.5 rounded border ${
                    remainingSeconds > 30
                      ? 'bg-surface text-foreground/80 border-border'
                      : 'bg-amber-500/15 text-amber-800 dark:text-amber-300 border-amber-500/40'
                  }`}
                >
                  <Clock className="w-3 h-3" />
                  {remainingSeconds > 0 ? `Expires in ${formatCountdown(remainingSeconds)}` : 'Expired'}
                </span>
              </div>

              <div className="flex items-center justify-between gap-2 p-3 rounded-xl bg-surface border border-border">
                <code className="text-xs font-mono text-sky-700 dark:text-sky-300 break-all" data-testid="pairing-token-value">
                  {tokenData.pairingCode}
                </code>
                <button
                  type="button"
                  onClick={() => void copyText(tokenData.pairingCode, 'token')}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-surface-raised hover:bg-background border border-border text-xs text-foreground shrink-0 transition-colors"
                  aria-label="Copy pairing token"
                >
                  {copiedToken ? <Check className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                  {copiedToken ? 'Copied' : 'Copy'}
                </button>
              </div>

              {remainingSeconds === 0 && (
                <div className="flex items-center justify-between p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/30 text-xs text-amber-800 dark:text-amber-200">
                  <span>This pairing token has expired.</span>
                  <button
                    type="button"
                    onClick={() => void requestToken()}
                    className="px-2.5 py-1 rounded bg-amber-500/20 border border-amber-500/40 text-amber-800 dark:text-amber-200 hover:bg-amber-500/30"
                  >
                    Generate New Token
                  </button>
                </div>
              )}

              <div className="space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                  <span className="font-semibold text-foreground/85 flex items-center gap-1.5">
                    <Terminal className="w-3.5 h-3.5 text-sky-600 dark:text-sky-400" />
                    Run this command on your computer
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText(cliCommand, 'cmd')}
                    className="inline-flex items-center gap-1 text-[11px] text-sky-700 dark:text-sky-300 hover:text-sky-600 dark:hover:text-sky-200"
                  >
                    {copiedCommand ? <Check className="w-3 h-3" /> : <Copy className="w-3 h-3" />}
                    {copiedCommand ? 'Copied command' : 'Copy command'}
                  </button>
                </div>
                <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Select Local Agent runtime">
                  {RUNTIME_MODES.map((mode) => (
                    <button
                      key={mode.id}
                      type="button"
                      aria-pressed={runtimeMode === mode.id}
                      onClick={() => setRuntimeMode(mode.id)}
                      className={`px-2 py-1 rounded-lg text-[11px] font-medium border transition-colors ${
                        runtimeMode === mode.id
                          ? 'bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200 border-sky-500/50'
                          : 'bg-surface text-muted-foreground border-border hover:text-foreground'
                      }`}
                    >
                      {mode.label}
                    </button>
                  ))}
                </div>
                <pre className="p-3 rounded-xl bg-surface border border-border text-[11px] font-mono text-foreground/85 whitespace-pre-wrap break-all">
                  {cliCommand}
                </pre>
                {runtimeMode === 'jar' && (
                  <div className="flex flex-wrap items-center gap-3 text-[11px]">
                    <a
                      href="/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0.jar"
                      download="openautomate-local-agent-1.0.0.jar"
                      className="text-sky-700 dark:text-sky-400 hover:text-sky-600 dark:hover:text-sky-300 font-medium underline underline-offset-2"
                    >
                      Download openautomate-local-agent-1.0.0.jar
                    </a>
                    <a
                      href="/OpenAutomate-Local-Agent-CLI-Commands-Guide.pdf"
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-muted-foreground hover:text-foreground underline underline-offset-2"
                    >
                      CLI Commands Guide (PDF)
                    </a>
                  </div>
                )}
              </div>

              <div className="text-[11px] text-muted-foreground space-y-1 bg-surface rounded-xl p-3 border border-border">
                <p className="font-medium text-foreground/85">Waiting for your computer to register...</p>
                <p>
                  If your computer does not appear after running the command, verify outbound HTTPS/HTTP access to{' '}
                  <span className="font-mono text-foreground/85">{serverOrigin}</span> works, the token has not expired, and (if using the Standalone JAR) Java 21+ is active.
                </p>
              </div>
            </>
          )}
        </div>

        <div className="px-6 py-3.5 border-t border-border bg-surface/80 flex justify-end">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl text-xs font-semibold bg-surface-raised hover:bg-surface border border-border text-foreground transition-colors"
          >
            {pairedAgent ? 'Done' : 'Close'}
          </button>
        </div>
      </div>
    </div>
  );
};
