import React, { useState, useEffect, useCallback } from 'react';
import {
  Key,
  Plus,
  Copy,
  Check,
  Trash2,
  RefreshCw,
  Clock,
  ShieldAlert,
  AlertCircle,
  CheckCircle2,
  XCircle,
  Eye,
  EyeOff,
  Calendar,
  AlertTriangle,
  Info,
} from 'lucide-react';
import { api, ApiClientError } from '../api/client';
import { ApiTokenSummary, CreateApiTokenResponse } from '../types';

export const PersonalAccessTokensPage: React.FC = () => {
  const [tokens, setTokens] = useState<ApiTokenSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Creation Modal State
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [tokenName, setTokenName] = useState('');
  const [expiresInDays, setExpiresInDays] = useState<number>(90);
  const [isCreating, setIsCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);

  // One-Time Token Secret Disclosure Modal State
  const [newlyCreatedToken, setNewlyCreatedToken] = useState<CreateApiTokenResponse | null>(null);
  const [isSecretVisible, setIsSecretVisible] = useState(true);
  const [hasCopiedSecret, setHasCopiedSecret] = useState(false);
  const [copyFeedback, setCopyFeedback] = useState<string | null>(null);

  // Revocation Modal State
  const [tokenToRevoke, setTokenToRevoke] = useState<ApiTokenSummary | null>(null);
  const [isRevoking, setIsRevoking] = useState(false);
  const [revokeError, setRevokeError] = useState<string | null>(null);

  // Key ID copy feedback map
  const [copiedKeyId, setCopiedKeyId] = useState<string | null>(null);

  const fetchTokens = useCallback(async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listPersonalTokens();
      // Sort: Active tokens first, then by createdAt desc
      const sorted = [...data].sort((a, b) => {
        const aActive = !a.revoked && !a.expired;
        const bActive = !b.revoked && !b.expired;
        if (aActive !== bActive) return aActive ? -1 : 1;
        return new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime();
      });
      setTokens(sorted);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message || 'Failed to load personal access tokens');
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to connect to backend server');
      }
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchTokens();
  }, [fetchTokens]);

  const handleOpenCreateModal = () => {
    setTokenName('');
    setExpiresInDays(90);
    setCreateError(null);
    setIsCreateModalOpen(true);
  };

  const handleCloseCreateModal = () => {
    if (isCreating) return;
    setIsCreateModalOpen(false);
    setTokenName('');
    setCreateError(null);
  };

  const handleCreateToken = async (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = tokenName.trim();
    if (!trimmed) {
      setCreateError('Token name is required');
      return;
    }
    if (trimmed.length < 2) {
      setCreateError('Token name must be at least 2 characters');
      return;
    }
    if (trimmed.length > 128) {
      setCreateError('Token name cannot exceed 128 characters');
      return;
    }

    setIsCreating(true);
    setCreateError(null);

    try {
      const response = await api.createPersonalToken({
        name: trimmed,
        expiresInDays,
      });

      setIsCreateModalOpen(false);
      setNewlyCreatedToken(response);
      setIsSecretVisible(true);
      setHasCopiedSecret(false);
      setCopyFeedback(null);
      await fetchTokens();
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setCreateError(err.message || 'Failed to generate personal access token');
      } else if (err instanceof Error) {
        setCreateError(err.message);
      } else {
        setCreateError('An unexpected error occurred while creating the token');
      }
    } finally {
      setIsCreating(false);
    }
  };

  const handleCloseSecretModal = () => {
    // Completely clear raw token from component state
    setNewlyCreatedToken(null);
    setHasCopiedSecret(false);
    setCopyFeedback(null);
    setSuccessMessage('Personal access token generated successfully.');
    setTimeout(() => setSuccessMessage(null), 5000);
  };

  const copyToClipboard = async (text: string, isSecret = false) => {
    try {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        await navigator.clipboard.writeText(text);
      } else {
        // Fallback for non-secure contexts or older browsers
        const textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.style.position = 'fixed';
        textarea.style.opacity = '0';
        document.body.appendChild(textarea);
        textarea.select();
        document.execCommand('copy');
        document.body.removeChild(textarea);
      }

      if (isSecret) {
        setHasCopiedSecret(true);
        setCopyFeedback('Token copied to clipboard!');
        setTimeout(() => setCopyFeedback(null), 3000);
      } else {
        setCopiedKeyId(text);
        setTimeout(() => setCopiedKeyId(null), 2000);
      }
    } catch (err) {
      if (isSecret) {
        setCopyFeedback('Failed to copy automatically. Please select and copy manually.');
      }
    }
  };

  const handleOpenRevokeModal = (token: ApiTokenSummary) => {
    setTokenToRevoke(token);
    setRevokeError(null);
  };

  const handleCloseRevokeModal = () => {
    if (isRevoking) return;
    setTokenToRevoke(null);
    setRevokeError(null);
  };

  const handleConfirmRevoke = async () => {
    if (!tokenToRevoke) return;

    setIsRevoking(true);
    setRevokeError(null);

    try {
      await api.revokePersonalToken(tokenToRevoke.id);
      const revokedName = tokenToRevoke.name;
      setTokenToRevoke(null);
      setSuccessMessage(`Token "${revokedName}" has been permanently revoked.`);
      setTimeout(() => setSuccessMessage(null), 5000);
      await fetchTokens();
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setRevokeError(err.message || 'Failed to revoke token');
      } else if (err instanceof Error) {
        setRevokeError(err.message);
      } else {
        setRevokeError('Failed to revoke token');
      }
    } finally {
      setIsRevoking(false);
    }
  };

  const formatExpiryDescription = (expiresAtStr: string, isExpired: boolean, isRevoked: boolean) => {
    if (isRevoked) return 'Revoked';
    const expiresDate = new Date(expiresAtStr);
    const now = new Date();
    const diffMs = expiresDate.getTime() - now.getTime();
    const diffDays = Math.ceil(diffMs / (1000 * 60 * 60 * 24));

    if (diffDays <= 0 || isExpired) {
      return 'Expired';
    }
    if (diffDays === 1) {
      return 'Expires tomorrow';
    }
    return `Expires in ${diffDays} days`;
  };

  const formatDateTime = (isoString?: string | null) => {
    if (!isoString) return 'Never used';
    try {
      const date = new Date(isoString);
      return date.toLocaleDateString(undefined, {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
      });
    } catch {
      return isoString;
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn max-w-6xl mx-auto pb-12">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-slate-800">
        <div>
          <h1 className="text-2xl font-bold text-white tracking-tight flex items-center gap-2.5">
            <Key className="w-7 h-7 text-brand-400" />
            <span>Personal Access Tokens</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Generate and manage access tokens to authenticate with the OpenAutomate REST API for CI/CD runners, CLI scripts, and developer tools.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={fetchTokens}
            disabled={isLoading}
            className="p-2.5 rounded-xl bg-slate-800/80 hover:bg-slate-700 text-slate-300 hover:text-white border border-slate-700 transition-colors disabled:opacity-50"
            title="Refresh Token List"
            aria-label="Refresh Token List"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
          </button>

          <button
            type="button"
            onClick={handleOpenCreateModal}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-gradient-to-r from-brand-500 to-teal-600 hover:from-brand-400 hover:to-teal-500 text-white font-semibold text-xs tracking-wide shadow-lg shadow-brand-500/20 transition-all cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>Generate New Token</span>
          </button>
        </div>
      </div>

      {/* Security Guidance Banner */}
      <div className="p-4 rounded-xl bg-slate-900/90 border border-slate-800/80 text-xs text-slate-300 flex items-start gap-3.5 shadow-sm">
        <ShieldAlert className="w-5 h-5 text-brand-400 shrink-0 mt-0.5" />
        <div className="space-y-1">
          <p className="font-semibold text-slate-200">Security Architecture &amp; Usage Guidance</p>
          <ul className="list-disc list-inside space-y-0.5 text-slate-400 text-[11px] leading-relaxed">
            <li>Tokens function like passwords and inherit your active project memberships and roles.</li>
            <li>For tenant safety, personal access tokens are strictly prohibited from performing platform administration (<code className="text-brand-300">/api/v1/admin/**</code>).</li>
            <li>Never commit tokens to version control or expose them in client-side scripts. Store them in secure environment variables.</li>
          </ul>
        </div>
      </div>

      {/* Success Notification */}
      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-xs text-emerald-300 flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
            <span>{successMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => setSuccessMessage(null)}
            className="text-emerald-400 hover:text-emerald-200 text-xs font-semibold"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Error Banner */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/20 text-xs text-rose-300 flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2.5">
            <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            type="button"
            onClick={fetchTokens}
            className="px-2.5 py-1 rounded bg-rose-500/20 hover:bg-rose-500/30 text-rose-200 text-xs font-medium transition-colors"
          >
            Retry
          </button>
        </div>
      )}

      {/* Tokens List / Table Card */}
      <div className="rounded-2xl bg-slate-900 border border-slate-800 shadow-xl overflow-hidden">
        {isLoading ? (
          <div className="p-12 text-center text-slate-500 space-y-3">
            <RefreshCw className="w-6 h-6 animate-spin mx-auto text-brand-400" />
            <p className="text-xs">Loading personal access tokens...</p>
          </div>
        ) : tokens.length === 0 ? (
          <div className="p-12 text-center space-y-4">
            <div className="w-12 h-12 rounded-2xl bg-slate-800/80 border border-slate-700 flex items-center justify-center mx-auto text-slate-400">
              <Key className="w-6 h-6 text-brand-400" />
            </div>
            <div>
              <h3 className="text-sm font-bold text-white">No Personal Access Tokens</h3>
              <p className="text-xs text-slate-400 max-w-sm mx-auto mt-1">
                You haven&apos;t generated any personal access tokens yet. Create one to authenticate with OpenAutomate via CLI or automated scripts.
              </p>
            </div>
            <button
              type="button"
              onClick={handleOpenCreateModal}
              className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-white font-medium text-xs border border-slate-700 transition-colors"
            >
              <Plus className="w-3.5 h-3.5 text-brand-400" />
              <span>Generate Your First Token</span>
            </button>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="border-b border-slate-800 bg-slate-950/40 text-slate-400 text-[11px] uppercase tracking-wider font-semibold">
                  <th className="py-3 px-4">Token Name &amp; Key ID</th>
                  <th className="py-3 px-4">Status</th>
                  <th className="py-3 px-4">Created</th>
                  <th className="py-3 px-4">Expiration</th>
                  <th className="py-3 px-4">Last Used</th>
                  <th className="py-3 px-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/60 text-slate-300">
                {tokens.map((tok) => {
                  const isRevoked = tok.revoked || Boolean(tok.revokedAt);
                  const isExpired = tok.expired || (tok.expiresAt ? new Date(tok.expiresAt).getTime() <= Date.now() : false);
                  const isLive = !isRevoked && !isExpired;

                  return (
                    <tr
                      key={tok.id}
                      className={`hover:bg-slate-800/30 transition-colors ${
                        !isLive ? 'opacity-70 bg-slate-950/20' : ''
                      }`}
                    >
                      {/* Name & Key ID */}
                      <td className="py-3.5 px-4 min-w-[200px]">
                        <div className="font-semibold text-white flex items-center gap-2">
                          <span>{tok.name}</span>
                        </div>
                        <div className="flex items-center gap-1.5 mt-0.5">
                          <span className="font-mono text-[10px] text-slate-500">
                            Key ID: oat_p_{tok.keyId}
                          </span>
                          <button
                            type="button"
                            onClick={() => copyToClipboard(`oat_p_${tok.keyId}`)}
                            title="Copy Key ID"
                            className="text-slate-500 hover:text-slate-300 p-0.5 rounded transition-colors"
                          >
                            {copiedKeyId === `oat_p_${tok.keyId}` ? (
                              <Check className="w-3 h-3 text-emerald-400" />
                            ) : (
                              <Copy className="w-3 h-3" />
                            )}
                          </button>
                        </div>
                      </td>

                      {/* Status Badge */}
                      <td className="py-3.5 px-4 whitespace-nowrap">
                        {isRevoked ? (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[10px] font-medium bg-rose-500/10 text-rose-400 border border-rose-500/20">
                            <XCircle className="w-3 h-3" />
                            <span>Revoked</span>
                          </span>
                        ) : isExpired ? (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[10px] font-medium bg-amber-500/10 text-amber-400 border border-amber-500/20">
                            <Clock className="w-3 h-3" />
                            <span>Expired</span>
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[10px] font-medium bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
                            <span>Active</span>
                          </span>
                        )}
                      </td>

                      {/* Created */}
                      <td className="py-3.5 px-4 whitespace-nowrap text-slate-400 text-[11px]">
                        <div className="flex items-center gap-1.5">
                          <Calendar className="w-3 h-3 text-slate-500" />
                          <span>{formatDateTime(tok.createdAt)}</span>
                        </div>
                      </td>

                      {/* Expiration */}
                      <td className="py-3.5 px-4 whitespace-nowrap text-[11px]">
                        <div className={isExpired ? 'text-amber-400 font-medium' : 'text-slate-300'}>
                          {formatExpiryDescription(tok.expiresAt, isExpired, isRevoked)}
                        </div>
                        <div className="text-[10px] text-slate-500">
                          {formatDateTime(tok.expiresAt)}
                        </div>
                      </td>

                      {/* Last Used */}
                      <td className="py-3.5 px-4 whitespace-nowrap text-slate-400 text-[11px]">
                        {tok.lastUsedAt ? (
                          <span className="text-slate-300 font-mono text-[10px]">
                            {formatDateTime(tok.lastUsedAt)}
                          </span>
                        ) : (
                          <span className="text-slate-600 italic">Never used</span>
                        )}
                      </td>

                      {/* Action */}
                      <td className="py-3.5 px-4 text-right whitespace-nowrap">
                        {isLive ? (
                          <button
                            type="button"
                            onClick={() => handleOpenRevokeModal(tok)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 hover:text-rose-300 border border-rose-500/20 transition-colors text-xs font-medium cursor-pointer"
                            title="Revoke Token"
                          >
                            <Trash2 className="w-3 h-3" />
                            <span>Revoke</span>
                          </button>
                        ) : (
                          <span className="text-slate-600 text-[11px]">—</span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Modal: Generate Personal Access Token */}
      {isCreateModalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 animate-fadeIn"
          role="dialog"
          aria-modal="true"
          aria-labelledby="create-token-title"
        >
          <div className="bg-slate-900 border border-slate-800 rounded-2xl max-w-md w-full p-6 space-y-5 shadow-2xl">
            <div className="flex items-start justify-between">
              <div>
                <h3 id="create-token-title" className="text-base font-bold text-white flex items-center gap-2">
                  <Key className="w-4 h-4 text-brand-400" />
                  <span>Generate Personal Access Token</span>
                </h3>
                <p className="text-xs text-slate-400 mt-1">
                  Create a developer token to authenticate automated requests.
                </p>
              </div>
            </div>

            {createError && (
              <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-xs text-rose-300 flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0 text-rose-400" />
                <span>{createError}</span>
              </div>
            )}

            <form onSubmit={handleCreateToken} className="space-y-4">
              <div>
                <label htmlFor="token-name-input" className="block text-xs font-semibold text-slate-300 mb-1.5">
                  Token Name <span className="text-rose-400">*</span>
                </label>
                <input
                  id="token-name-input"
                  type="text"
                  required
                  autoFocus
                  placeholder="e.g. CLI Automation Token, Jenkins Runner"
                  value={tokenName}
                  onChange={(e) => setTokenName(e.target.value)}
                  maxLength={128}
                  disabled={isCreating}
                  className="w-full px-3.5 py-2 bg-slate-950 border border-slate-700 rounded-xl text-xs text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500 transition-colors disabled:opacity-50"
                />
                <div className="flex justify-between items-center mt-1 text-[10px] text-slate-500">
                  <span>What is this token for? (2–128 characters)</span>
                  <span>{tokenName.length}/128</span>
                </div>
              </div>

              <div>
                <label htmlFor="token-expiry-select" className="block text-xs font-semibold text-slate-300 mb-1.5">
                  Expiration Period
                </label>
                <select
                  id="token-expiry-select"
                  value={expiresInDays}
                  onChange={(e) => setExpiresInDays(Number(e.target.value))}
                  disabled={isCreating}
                  className="w-full px-3.5 py-2 bg-slate-950 border border-slate-700 rounded-xl text-xs text-white focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500 transition-colors disabled:opacity-50 cursor-pointer"
                >
                  <option value={7}>7 Days</option>
                  <option value={30}>30 Days</option>
                  <option value={60}>60 Days</option>
                  <option value={90}>90 Days (Recommended)</option>
                  <option value={365}>365 Days (1 Year)</option>
                </select>
                <p className="mt-1 text-[10px] text-slate-500">
                  The token will automatically expire and stop working after this duration.
                </p>
              </div>

              <div className="p-3 bg-slate-950/70 border border-slate-800/80 rounded-xl text-[11px] text-slate-400 flex items-start gap-2.5">
                <Info className="w-4 h-4 text-brand-400 shrink-0 mt-0.5" />
                <span>
                  The secret will be shown <strong>once</strong> upon creation. You must copy and securely store it immediately.
                </span>
              </div>

              <div className="flex items-center justify-end gap-3 pt-3 border-t border-slate-800">
                <button
                  type="button"
                  onClick={handleCloseCreateModal}
                  disabled={isCreating}
                  className="px-4 py-2 rounded-xl text-xs font-semibold text-slate-400 hover:text-white bg-slate-800/60 hover:bg-slate-800 border border-slate-700/80 transition-colors disabled:opacity-50"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isCreating || !tokenName.trim()}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-semibold text-white bg-gradient-to-r from-brand-500 to-teal-600 hover:from-brand-400 hover:to-teal-500 shadow-md shadow-brand-500/20 transition-all disabled:opacity-50 cursor-pointer"
                >
                  {isCreating ? (
                    <>
                      <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                      <span>Generating...</span>
                    </>
                  ) : (
                    <span>Generate Token</span>
                  )}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: One-Time Token Secret Disclosure */}
      {newlyCreatedToken && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 backdrop-blur-md p-4 animate-fadeIn"
          role="dialog"
          aria-modal="true"
          aria-labelledby="token-secret-title"
        >
          <div className="bg-slate-900 border border-amber-500/40 rounded-2xl max-w-lg w-full p-6 space-y-5 shadow-2xl">
            <div className="flex items-start gap-3">
              <div className="p-2 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400 shrink-0">
                <AlertTriangle className="w-6 h-6" />
              </div>
              <div>
                <h3 id="token-secret-title" className="text-base font-bold text-white">
                  Save Your Personal Access Token
                </h3>
                <p className="text-xs text-amber-300/90 mt-1">
                  Make sure to copy your personal access token now. You will <strong>never</strong> be able to see it again after closing this window!
                </p>
              </div>
            </div>

            {/* Secret Field */}
            <div className="space-y-1.5">
              <div className="flex items-center justify-between text-xs text-slate-400">
                <span className="font-semibold text-slate-300">Raw Token Secret</span>
                <button
                  type="button"
                  onClick={() => setIsSecretVisible(!isSecretVisible)}
                  className="text-[11px] text-brand-400 hover:text-brand-300 flex items-center gap-1 transition-colors"
                >
                  {isSecretVisible ? <EyeOff className="w-3 h-3" /> : <Eye className="w-3 h-3" />}
                  <span>{isSecretVisible ? 'Hide' : 'Reveal'}</span>
                </button>
              </div>

              <div className="flex items-center gap-2">
                <input
                  type={isSecretVisible ? 'text' : 'password'}
                  readOnly
                  value={newlyCreatedToken.rawToken}
                  onClick={(e) => (e.target as HTMLInputElement).select()}
                  className="w-full px-3.5 py-2.5 bg-slate-950 border border-slate-800 rounded-xl font-mono text-xs text-emerald-400 select-all focus:outline-none focus:border-brand-500"
                />
                <button
                  type="button"
                  onClick={() => copyToClipboard(newlyCreatedToken.rawToken, true)}
                  className={`px-3.5 py-2.5 rounded-xl text-xs font-semibold transition-all flex items-center gap-1.5 shrink-0 ${
                    hasCopiedSecret
                      ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
                      : 'bg-brand-500 hover:bg-brand-400 text-white shadow-md shadow-brand-500/20'
                  }`}
                >
                  {hasCopiedSecret ? <Check className="w-4 h-4 text-emerald-400" /> : <Copy className="w-4 h-4" />}
                  <span>{hasCopiedSecret ? 'Copied!' : 'Copy'}</span>
                </button>
              </div>

              {copyFeedback && (
                <p className="text-[11px] text-emerald-400 font-medium animate-fadeIn">
                  {copyFeedback}
                </p>
              )}
            </div>

            {/* Token Metadata Summary */}
            <div className="p-3.5 bg-slate-950/70 rounded-xl border border-slate-800/80 text-[11px] text-slate-400 space-y-1.5 font-mono">
              <div className="flex justify-between">
                <span className="text-slate-500">Token Name:</span>
                <span className="text-white font-sans font-medium">{newlyCreatedToken.name}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Key Identifier:</span>
                <span className="text-slate-300">oat_p_{newlyCreatedToken.keyId}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Expires:</span>
                <span className="text-slate-300">{formatDateTime(newlyCreatedToken.expiresAt)}</span>
              </div>
            </div>

            <div className="flex justify-end pt-3 border-t border-slate-800">
              <button
                type="button"
                onClick={handleCloseSecretModal}
                className="px-5 py-2.5 bg-brand-500 hover:bg-brand-400 text-white rounded-xl text-xs font-semibold transition-colors cursor-pointer"
              >
                I Have Saved My Token
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Modal: Revocation Confirmation */}
      {tokenToRevoke && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 animate-fadeIn"
          role="dialog"
          aria-modal="true"
          aria-labelledby="revoke-token-title"
        >
          <div className="bg-slate-900 border border-rose-500/40 rounded-2xl max-w-md w-full p-6 space-y-4 shadow-2xl">
            <div className="flex items-start gap-3">
              <div className="p-2 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-400 shrink-0">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div>
                <h3 id="revoke-token-title" className="text-base font-bold text-white">
                  Revoke Personal Access Token
                </h3>
                <p className="text-xs text-rose-300/90 mt-1">
                  Are you sure you want to revoke <strong className="text-white">&quot;{tokenToRevoke.name}&quot;</strong>?
                </p>
              </div>
            </div>

            <p className="text-xs text-slate-400 leading-relaxed">
              Any CLI tools, automated test runners, or CI/CD pipelines currently using key{' '}
              <code className="text-brand-300 font-mono">oat_p_{tokenToRevoke.keyId}</code> will immediately fail authentication with HTTP 401 Unauthorized. This action is permanent and cannot be undone.
            </p>

            {revokeError && (
              <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-xs text-rose-300 flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0 text-rose-400" />
                <span>{revokeError}</span>
              </div>
            )}

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-slate-800">
              <button
                type="button"
                onClick={handleCloseRevokeModal}
                disabled={isRevoking}
                className="px-4 py-2 rounded-xl text-xs font-semibold text-slate-400 hover:text-white bg-slate-800/60 hover:bg-slate-800 border border-slate-700/80 transition-colors disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmRevoke}
                disabled={isRevoking}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-semibold text-white bg-rose-600 hover:bg-rose-500 transition-colors disabled:opacity-50 cursor-pointer"
              >
                {isRevoking ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Revoking...</span>
                  </>
                ) : (
                  <>
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Revoke Token</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
