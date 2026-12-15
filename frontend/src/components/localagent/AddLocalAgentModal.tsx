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
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-labelledby="add-local-agent-title"
    >
      <div className="relative w-full max-w-lg bg-slate-900 border border-slate-700/80 rounded-2xl shadow-2xl overflow-hidden text-slate-100">
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-sky-500/10 border border-sky-500/20 text-sky-400">
              <Laptop className="w-5 h-5" />
            </div>
            <div>
              <h2 id="add-local-agent-title" className="text-base font-bold text-white">
                Add Local Agent
              </h2>
              <p className="text-xs text-slate-400">
                Pair a personal computer using a short-lived, single-use token
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
            aria-label="Close Add Local Agent dialog"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-6 space-y-4">
          {loading && (
            <div className="py-6 text-center text-xs text-slate-400 flex items-center justify-center gap-2">
              <RefreshCw className="w-4 h-4 animate-spin text-sky-400" />
              Generating single-use pairing token...
            </div>
          )}

          {error && (
            <div
              role="alert"
              className="p-3 rounded-xl bg-rose-950/50 border border-rose-800/60 text-xs text-rose-200 flex items-start gap-2"
            >
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-rose-400" />
              <div className="space-y-1">
                <p>{error}</p>
                <button
                  type="button"
                  onClick={() => void requestToken()}
                  className="text-sky-300 underline hover:text-sky-200"
                >
                  Try again
                </button>
              </div>
            </div>
          )}

          {pairedAgent && (
            <div className="p-4 rounded-xl bg-emerald-950/40 border border-emerald-700/50 space-y-2">
              <div className="flex items-center gap-2 text-sm font-semibold text-emerald-300">
                <CheckCircle2 className="w-5 h-5" />
                Computer Paired Successfully
              </div>
              <p className="text-xs text-slate-300">
                <span className="font-semibold text-white">{pairedAgent.displayName}</span> is now connected to your account. Start the agent with{' '}
                <code className="px-1.5 py-0.5 rounded bg-slate-950 text-sky-300 break-all">
                  {selectedRuntime.startCmd}
                </code>{' '}
                if it is not already running.
              </p>
            </div>
          )}

          {!loading && tokenData && !pairedAgent && (
            <>
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-slate-300">One-Time Pairing Token</span>
                <span
                  className={`inline-flex items-center gap-1 font-mono px-2 py-0.5 rounded border ${
                    remainingSeconds > 30
                      ? 'bg-slate-800 text-slate-300 border-slate-700'
                      : 'bg-amber-950/60 text-amber-300 border-amber-700/50'
                  }`}
                >
                  <Clock className="w-3 h-3" />
                  {remainingSeconds > 0 ? `Expires in ${formatCountdown(remainingSeconds)}` : 'Expired'}
                </span>
              </div>

              <div className="flex items-center justify-between gap-2 p-3 rounded-xl bg-slate-950 border border-slate-800">
                <code className="text-xs font-mono text-sky-300 break-all" data-testid="pairing-token-value">
                  {tokenData.pairingCode}
                </code>
                <button
                  type="button"
                  onClick={() => void copyText(tokenData.pairingCode, 'token')}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs text-white shrink-0 transition-colors"
                  aria-label="Copy pairing token"
                >
                  {copiedToken ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                  {copiedToken ? 'Copied' : 'Copy'}
                </button>
              </div>

              {remainingSeconds === 0 && (
                <div className="flex items-center justify-between p-2.5 rounded-lg bg-amber-950/40 border border-amber-800/60 text-xs text-amber-200">
                  <span>This pairing token has expired.</span>
                  <button
                    type="button"
                    onClick={() => void requestToken()}
                    className="px-2.5 py-1 rounded bg-amber-600/20 border border-amber-500/40 text-amber-200 hover:bg-amber-600/30"
                  >
                    Generate New Token
                  </button>
                </div>
              )}

              <div className="space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                  <span className="font-semibold text-slate-300 flex items-center gap-1.5">
                    <Terminal className="w-3.5 h-3.5 text-sky-400" />
                    Run this command on your computer
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText(cliCommand, 'cmd')}
                    className="inline-flex items-center gap-1 text-[11px] text-sky-300 hover:text-sky-200"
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
                          ? 'bg-sky-500/20 text-sky-200 border-sky-500/50'
                          : 'bg-slate-950 text-slate-400 border-slate-800 hover:text-slate-200'
                      }`}
                    >
                      {mode.label}
                    </button>
                  ))}
                </div>
                <pre className="p-3 rounded-xl bg-slate-950 border border-slate-800 text-[11px] font-mono text-slate-300 whitespace-pre-wrap break-all">
                  {cliCommand}
                </pre>
                {runtimeMode === 'jar' && (
                  <div className="flex flex-wrap items-center gap-3 text-[11px]">
                    <a
                      href="/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0.jar"
                      download="openautomate-local-agent-1.0.0.jar"
                      className="text-sky-400 hover:text-sky-300 font-medium underline underline-offset-2"
                    >
                      Download openautomate-local-agent-1.0.0.jar
                    </a>
                    <a
                      href="/OpenAutomate-Local-Agent-CLI-Commands-Guide.pdf"
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-slate-300 hover:text-white underline underline-offset-2"
                    >
                      CLI Commands Guide (PDF)
                    </a>
                  </div>
                )}
              </div>

              <div className="text-[11px] text-slate-400 space-y-1 bg-slate-800/40 rounded-xl p-3 border border-slate-800">
                <p className="font-medium text-slate-300">Waiting for your computer to register...</p>
                <p>
                  If your computer does not appear after running the command, verify outbound HTTPS/HTTP access to{' '}
                  <span className="font-mono text-slate-300">{serverOrigin}</span> works, the token has not expired, and (if using the Standalone JAR) Java 21+ is active.
                </p>
              </div>
            </>
          )}
        </div>

        <div className="px-6 py-3.5 border-t border-slate-800 bg-slate-900/90 flex justify-end">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl text-xs font-semibold bg-slate-800 hover:bg-slate-700 text-white transition-colors"
          >
            {pairedAgent ? 'Done' : 'Close'}
          </button>
        </div>
      </div>
    </div>
  );
};
