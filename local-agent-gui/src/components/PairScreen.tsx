import React, { useState } from 'react';
import { Link2, CheckCircle2, AlertTriangle, Unlink } from 'lucide-react';
import type { AgentStatusSnapshot, PairRequest } from '../types';

interface PairScreenProps {
  status: AgentStatusSnapshot;
  busyAction: string | null;
  onPair: (req: PairRequest) => Promise<void>;
  onUnpair: () => Promise<void>;
}

export const PairScreen: React.FC<PairScreenProps> = ({
  status,
  busyAction,
  onPair,
  onUnpair,
}) => {
  const [serverUrl, setServerUrl] = useState(status.serverUrl || 'http://localhost:8080');
  const [agentName, setAgentName] = useState(status.agentName || '');
  const [pairingToken, setPairingToken] = useState('');
  const [allowSelfSignedTls, setAllowSelfSignedTls] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [successMsg, setSuccessMsg] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccessMsg(null);
    const trimmedToken = pairingToken.trim();
    const trimmedUrl = serverUrl.trim();
    if (!/^https?:\/\/.+/i.test(trimmedUrl)) {
      setError('Enter a valid OpenAutomate server URL starting with http:// or https://');
      return;
    }
    if (!trimmedToken) {
      setError('Paste the one-time pairing token from OpenAutomate → Developer Settings → Local Agents.');
      return;
    }
    try {
      await onPair({
        serverUrl: trimmedUrl,
        pairingToken: trimmedToken,
        agentName: agentName.trim() || undefined,
        allowSelfSignedTls: allowSelfSignedTls || undefined,
      });
      // Immediately clear ephemeral token from React state after submission
      setPairingToken('');
      setSuccessMsg('Computer paired and registered with OpenAutomate.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Pairing failed.');
    }
  };

  const handleUnpairClick = async () => {
    setError(null);
    setSuccessMsg(null);
    try {
      await onUnpair();
      setSuccessMsg('Computer unpaired and local credentials cleared.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unpair failed.');
    }
  };

  return (
    <div className="space-y-5 max-w-2xl">
      <div>
        <h2 className="text-lg font-semibold text-foreground">Connect / Pair Computer</h2>
        <p className="text-xs text-muted-foreground mt-1">
          In OpenAutomate web app, open <strong>Developer Settings → Local Agents → Add Local Agent</strong>, copy the one-time pairing token, and paste it below.
        </p>
      </div>

      {error && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {successMsg && (
        <div role="status" className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-xs text-emerald-300 flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>{successMsg}</span>
        </div>
      )}

      {status.paired ? (
        <div className="p-5 rounded-2xl bg-surface border border-border space-y-4">
          <div className="flex items-center gap-2 text-sm font-semibold text-emerald-400">
            <CheckCircle2 className="w-4 h-4" />
            <span>This computer is paired</span>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
            <div>
              <div className="text-muted-foreground">Display Name</div>
              <div className="font-semibold text-foreground">{status.agentName || 'Unnamed Computer'}</div>
            </div>
            <div>
              <div className="text-muted-foreground">Worker ID</div>
              <div className="font-mono text-foreground">{status.workerId}</div>
            </div>
            <div>
              <div className="text-muted-foreground">OpenAutomate Server</div>
              <div className="font-mono text-foreground truncate">{status.serverUrl}</div>
            </div>
            <div>
              <div className="text-muted-foreground">Credential Storage</div>
              <div className="text-foreground">{status.credentialStoreType}</div>
            </div>
          </div>
          <div className="pt-2 border-t border-border flex items-center justify-between gap-3">
            <span className="text-[11px] text-muted-foreground">
              Need to connect to a different account or server? Unpair first.
            </span>
            <button
              type="button"
              disabled={busyAction !== null}
              onClick={() => void handleUnpairClick()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-rose-500/15 text-rose-300 border border-rose-500/30 hover:bg-rose-500/25 disabled:opacity-50 transition-colors"
            >
              <Unlink className="w-3.5 h-3.5" />
              {busyAction === 'unpair' ? 'Unpairing...' : 'Unpair Computer'}
            </button>
          </div>
        </div>
      ) : (
        <form onSubmit={(e) => void handleSubmit(e)} className="p-5 rounded-2xl bg-surface border border-border space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="pair-server-url" className="block text-xs font-medium text-foreground">
              OpenAutomate Server URL
            </label>
            <input
              id="pair-server-url"
              type="url"
              required
              value={serverUrl}
              onChange={(e) => setServerUrl(e.target.value)}
              placeholder="https://openautomate.example.com"
              className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="pair-agent-name" className="block text-xs font-medium text-foreground">
              Computer Display Name (optional)
            </label>
            <input
              id="pair-agent-name"
              type="text"
              maxLength={80}
              value={agentName}
              onChange={(e) => setAgentName(e.target.value)}
              placeholder="Work Laptop"
              className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="pair-token" className="block text-xs font-medium text-foreground">
              One-Time Pairing Token
            </label>
            <input
              id="pair-token"
              type="password"
              required
              autoComplete="off"
              value={pairingToken}
              onChange={(e) => setPairingToken(e.target.value)}
              placeholder="oap_..."
              className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs font-mono text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
            />
            <p className="text-[11px] text-muted-foreground">
              Used once to register this computer and cleared from memory immediately. Never saved in plain text.
            </p>
          </div>

          <label className="flex items-start gap-2.5 text-xs text-foreground cursor-pointer pt-1">
            <input
              type="checkbox"
              checked={allowSelfSignedTls}
              onChange={(e) => setAllowSelfSignedTls(e.target.checked)}
              className="mt-0.5 rounded border-input text-primary focus:ring-ring"
            />
            <span className="leading-relaxed">
              Trust self-signed TLS certificates (only for internal/self-hosted servers whose certificate is not in your OS trust store)
            </span>
          </label>

          <button
            type="submit"
            disabled={busyAction !== null}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-50 transition-all duration-150 active:scale-[0.98]"
          >
            <Link2 className="w-3.5 h-3.5" />
            {busyAction === 'pair' ? 'Pairing...' : 'Connect Computer'}
          </button>
        </form>
      )}
    </div>
  );
};
