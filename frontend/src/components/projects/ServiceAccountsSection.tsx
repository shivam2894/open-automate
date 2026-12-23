import React, { useState, useEffect, useCallback } from 'react';
import {
  Key,
  Plus,
  RefreshCw,
  Trash2,
  AlertCircle,
  CheckCircle,
  Copy,
  Shield,
  UserCheck,
  UserX,
  Info,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  ServiceAccount,
  ApiTokenSummary,
  ProjectRole,
  CreateApiTokenResponse,
} from '../../types';
import { copyToClipboard as copyToClipboardUtil } from '../../utils/clipboard';

interface ServiceAccountsSectionProps {
  projectId: string;
}

export const ServiceAccountsSection: React.FC<ServiceAccountsSectionProps> = ({ projectId }) => {
  const [serviceAccounts, setServiceAccounts] = useState<ServiceAccount[]>([]);
  const [selectedSa, setSelectedSa] = useState<ServiceAccount | null>(null);
  const [tokens, setTokens] = useState<ApiTokenSummary[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [tokensLoading, setTokensLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Modals state
  const [showCreateSaModal, setShowCreateSaModal] = useState<boolean>(false);
  const [createSaName, setCreateSaName] = useState<string>('');
  const [createSaDesc, setCreateSaDesc] = useState<string>('');
  const [createSaRole, setCreateSaRole] = useState<ProjectRole>('MAINTAINER');
  const [submittingSa, setSubmittingSa] = useState<boolean>(false);

  const [showCreateTokenModal, setShowCreateTokenModal] = useState<boolean>(false);
  const [tokenName, setTokenName] = useState<string>('');
  const [tokenExpiryDays, setTokenExpiryDays] = useState<number>(90);
  const [tokenScopes, setTokenScopes] = useState<string>('TEST_EXECUTE,EXECUTION_READ');
  const [submittingToken, setSubmittingToken] = useState<boolean>(false);

  const isScopeSelected = (scopeName: string) => {
    return tokenScopes
      .split(',')
      .map((s) => s.trim())
      .includes(scopeName);
  };

  const toggleScope = (scopeName: string) => {
    const current = tokenScopes
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    if (current.includes(scopeName)) {
      setTokenScopes(current.filter((s) => s !== scopeName).join(', '));
    } else {
      setTokenScopes([...current, scopeName].join(', '));
    }
  };

  // One-time secret display modal
  const [newlyIssuedToken, setNewlyIssuedToken] = useState<CreateApiTokenResponse | null>(null);
  const [copied, setCopied] = useState<boolean>(false);
  const [copyError, setCopyError] = useState<string | null>(null);

  const loadServiceAccounts = useCallback(async () => {
    try {
      setLoading(true);
      setError(null);
      const data = await api.listServiceAccounts(projectId);
      setServiceAccounts(data);
      if (data.length > 0 && !selectedSa) {
        setSelectedSa(data[0]);
      }
    } catch (err) {
      setError(
        getUserFriendlyError(err, 'Unable to load service accounts. Please try again.', 'ServiceAccountsSection.loadServiceAccounts'),
      );
    } finally {
      setLoading(false);
    }
  }, [projectId, selectedSa]);

  const loadTokens = useCallback(async (saId: string) => {
    try {
      setTokensLoading(true);
      const data = await api.listServiceAccountTokens(projectId, saId);
      setTokens(data);
    } catch (err) {
      logError(err, 'Failed to load API tokens');
    } finally {
      setTokensLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadServiceAccounts();
  }, [loadServiceAccounts]);

  useEffect(() => {
    if (selectedSa) {
      loadTokens(selectedSa.id);
    } else {
      setTokens([]);
    }
  }, [selectedSa, loadTokens]);

  const logError = (err: unknown, defaultMsg: string) => {
    setError(getUserFriendlyError(err, defaultMsg, 'ServiceAccountsSection'));
  };

  const handleCreateServiceAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!createSaName.trim()) return;

    try {
      setSubmittingSa(true);
      setError(null);
      const created = await api.createServiceAccount(projectId, {
        name: createSaName.trim(),
        description: createSaDesc.trim() || undefined,
        role: createSaRole,
      });
      setSuccessMessage(`Service account '${created.name}' created successfully`);
      setShowCreateSaModal(false);
      setCreateSaName('');
      setCreateSaDesc('');
      setCreateSaRole('MAINTAINER');
      await loadServiceAccounts();
      setSelectedSa(created);
    } catch (err) {
      logError(err, 'Failed to create service account');
    } finally {
      setSubmittingSa(false);
    }
  };

  const handleToggleSaStatus = async (sa: ServiceAccount) => {
    const newStatus = sa.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    try {
      setError(null);
      await api.updateServiceAccount(projectId, sa.id, { status: newStatus });
      setSuccessMessage(`Service account '${sa.name}' is now ${newStatus}`);
      await loadServiceAccounts();
      if (selectedSa?.id === sa.id) {
        setSelectedSa({ ...sa, status: newStatus });
      }
    } catch (err) {
      logError(err, `Failed to update status for service account '${sa.name}'`);
    }
  };

  const handleDeleteServiceAccount = async (sa: ServiceAccount) => {
    if (!window.confirm(`Are you sure you want to permanently delete service account '${sa.name}' and all its tokens?`)) {
      return;
    }
    try {
      setError(null);
      await api.deleteServiceAccount(projectId, sa.id);
      setSuccessMessage(`Service account '${sa.name}' deleted`);
      if (selectedSa?.id === sa.id) {
        setSelectedSa(null);
      }
      await loadServiceAccounts();
    } catch (err) {
      logError(err, 'Failed to delete service account');
    }
  };

  const handleCreateToken = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedSa || !tokenName.trim()) return;

    try {
      setSubmittingToken(true);
      setError(null);
      const resp = await api.createServiceAccountToken(projectId, selectedSa.id, {
        name: tokenName.trim(),
        expiresInDays: tokenExpiryDays,
        scopes: tokenScopes.trim() || undefined,
      });
      setShowCreateTokenModal(false);
      setTokenName('');
      setNewlyIssuedToken(resp);
      await loadTokens(selectedSa.id);
    } catch (err) {
      logError(err, 'Failed to issue API token');
    } finally {
      setSubmittingToken(false);
    }
  };

  const handleRotateToken = async (tokenId: string) => {
    if (!selectedSa) return;
    if (!window.confirm('Rotating this token will issue a new token and give a 7-day grace period to the old token. Continue?')) {
      return;
    }

    try {
      setError(null);
      const resp = await api.rotateServiceAccountToken(projectId, selectedSa.id, tokenId, {
        expiresInDays: 90,
      });
      setNewlyIssuedToken(resp);
      await loadTokens(selectedSa.id);
    } catch (err) {
      logError(err, 'Failed to rotate token');
    }
  };

  const handleRevokeToken = async (tokenId: string) => {
    if (!selectedSa) return;
    if (!window.confirm('Are you sure you want to immediately revoke this API token? Any running jobs with this token will fail.')) {
      return;
    }

    try {
      setError(null);
      await api.revokeServiceAccountToken(projectId, selectedSa.id, tokenId);
      setSuccessMessage('Token revoked successfully');
      await loadTokens(selectedSa.id);
    } catch (err) {
      logError(err, 'Failed to revoke token');
    }
  };

  const copyToClipboard = async (text: string) => {
    setCopyError(null);
    const res = await copyToClipboardUtil(text);
    if (res.success) {
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } else {
      setCopyError('Failed to copy token. Please select and copy manually.');
      setTimeout(() => setCopyError(null), 5000);
    }
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 bg-surface-raised/70 p-4 rounded-xl border border-border">
        <div>
          <h2 className="text-lg font-semibold text-foreground flex items-center gap-2">
            <Key className="w-5 h-5 text-indigo-400" />
            Service Accounts & Machine Identities
          </h2>
          <p className="text-xs text-muted-foreground mt-1">
            Manage project-scoped service accounts and API tokens for automated CI/CD pipelines (Jenkins, GitHub Actions, GitLab CI).
          </p>
        </div>
        <button
          onClick={() => setShowCreateSaModal(true)}
          className="inline-flex items-center gap-2 px-3.5 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-sm font-medium transition-colors shadow-sm"
        >
          <Plus className="w-4 h-4" />
          Create Service Account
        </button>
      </div>

      {error && (
        <div className="p-3 bg-rose-500/10 border border-rose-500/20 rounded-lg flex items-center justify-between text-rose-400 text-sm">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0" />
            <span>{error}</span>
          </div>
          <button onClick={() => setError(null)} className="text-xs hover:underline">Dismiss</button>
        </div>
      )}

      {successMessage && (
        <div className="p-3 bg-emerald-500/10 border border-emerald-500/20 rounded-lg flex items-center justify-between text-emerald-400 text-sm">
          <div className="flex items-center gap-2">
            <CheckCircle className="w-4 h-4 shrink-0" />
            <span>{successMessage}</span>
          </div>
          <button onClick={() => setSuccessMessage(null)} className="text-xs hover:underline">Dismiss</button>
        </div>
      )}

      {/* Main Grid: SA List on Left, Token Details on Right */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Left Column: Service Accounts List */}
        <div className="bg-[var(--surface-card)] border border-border rounded-xl overflow-hidden shadow-sm flex flex-col">
          <div className="p-3.5 border-b border-border bg-surface-raised/70 flex justify-between items-center">
            <span className="text-xs font-semibold text-foreground uppercase tracking-wider">Identities ({serviceAccounts.length})</span>
            <button onClick={loadServiceAccounts} title="Refresh" className="text-muted-foreground hover:text-foreground p-1">
              <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            </button>
          </div>

          <div className="divide-y divide-border max-h-[500px] overflow-y-auto">
            {loading && serviceAccounts.length === 0 ? (
              <div className="p-6 text-center text-sm text-muted-foreground">Loading service accounts...</div>
            ) : serviceAccounts.length === 0 ? (
              <div className="p-6 text-center text-sm text-muted-foreground">
                No service accounts found. Create one to enable automated pipeline access.
              </div>
            ) : (
              serviceAccounts.map((sa) => {
                const isSelected = selectedSa?.id === sa.id;
                return (
                  <div
                    key={sa.id}
                    onClick={() => setSelectedSa(sa)}
                    className={`p-3.5 cursor-pointer transition-colors ${
                      isSelected ? 'bg-indigo-500/10 dark:bg-indigo-950/40 border-l-4 border-indigo-500' : 'hover:bg-surface-raised/70'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-medium text-sm text-foreground">{sa.name}</span>
                      <span
                        className={`text-[10px] font-semibold px-2 py-0.5 rounded-full ${
                          sa.status === 'ACTIVE'
                            ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                            : 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
                        }`}
                      >
                        {sa.status}
                      </span>
                    </div>
                    {sa.description && (
                      <p className="text-xs text-muted-foreground mt-1 line-clamp-1">{sa.description}</p>
                    )}
                    <div className="flex items-center gap-2 mt-2 text-xs text-muted-foreground">
                      <Shield className="w-3 h-3 text-muted-foreground" />
                      <span>Role: {sa.role}</span>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>

        {/* Right Column: Tokens & Actions for Selected SA */}
        <div className="lg:col-span-2 bg-[var(--surface-card)] border border-border rounded-xl p-5 shadow-sm space-y-5">
          {selectedSa ? (
            <>
              {/* SA Detail Card */}
              <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 pb-4 border-b border-border">
                <div>
                  <div className="flex items-center gap-3">
                    <h3 className="text-base font-semibold text-foreground">{selectedSa.name}</h3>
                    <span
                      className={`text-xs px-2 py-0.5 rounded-full font-medium ${
                        selectedSa.status === 'ACTIVE'
                          ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                          : 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
                      }`}
                    >
                      {selectedSa.status}
                    </span>
                  </div>
                  {selectedSa.description && (
                    <p className="text-xs text-muted-foreground mt-1">{selectedSa.description}</p>
                  )}
                  <p className="text-[11px] text-muted-foreground mt-1">
                    Project Role: <strong className="text-foreground">{selectedSa.role}</strong> • Created:{' '}
                    {new Date(selectedSa.createdAt).toLocaleDateString()}
                  </p>
                </div>

                <div className="flex items-center gap-2">
                  <button
                    onClick={() => handleToggleSaStatus(selectedSa)}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1.5 text-xs font-medium rounded-lg border border-border bg-surface-raised hover:bg-surface-raised text-foreground transition-colors"
                  >
                    {selectedSa.status === 'ACTIVE' ? (
                      <>
                        <UserX className="w-3.5 h-3.5 text-amber-400" /> Suspend
                      </>
                    ) : (
                      <>
                        <UserCheck className="w-3.5 h-3.5 text-emerald-400" /> Reactivate
                      </>
                    )}
                  </button>
                  <button
                    onClick={() => handleDeleteServiceAccount(selectedSa)}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1.5 text-xs font-medium rounded-lg border border-rose-900/40 bg-rose-500/10 dark:bg-rose-950/20 hover:bg-rose-500/10 dark:bg-rose-900/40 text-rose-400 transition-colors"
                  >
                    <Trash2 className="w-3.5 h-3.5" /> Delete
                  </button>
                </div>
              </div>

              {/* Tokens Header */}
              <div className="flex justify-between items-center">
                <h4 className="text-sm font-semibold text-foreground flex items-center gap-2">
                  <Key className="w-4 h-4 text-indigo-400" />
                  API Tokens ({tokens.length})
                </h4>
                <button
                  onClick={() => setShowCreateTokenModal(true)}
                  disabled={selectedSa.status !== 'ACTIVE'}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 text-white rounded-lg text-xs font-medium transition-colors shadow-sm"
                >
                  <Plus className="w-3.5 h-3.5" /> Issue Token
                </button>
              </div>

              {/* Tokens Table */}
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs border-collapse">
                  <thead>
                    <tr className="border-b border-border text-muted-foreground">
                      <th className="py-2 px-3 font-semibold">Name / Key ID</th>
                      <th className="py-2 px-3 font-semibold">Scopes</th>
                      <th className="py-2 px-3 font-semibold">Status</th>
                      <th className="py-2 px-3 font-semibold">Expires</th>
                      <th className="py-2 px-3 font-semibold text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border text-foreground">
                    {tokensLoading ? (
                      <tr>
                        <td colSpan={5} className="py-4 text-center text-muted-foreground">Loading tokens...</td>
                      </tr>
                    ) : tokens.length === 0 ? (
                      <tr>
                        <td colSpan={5} className="py-4 text-center text-muted-foreground">
                          No active tokens for this service account. Click "Issue Token" to generate a credential.
                        </td>
                      </tr>
                    ) : (
                      tokens.map((tok) => {
                        const isRevoked = tok.revoked;
                        const isExpired = tok.expired;
                        const isLive = !isRevoked && !isExpired;

                        return (
                          <tr key={tok.id} className="hover:bg-surface-raised/20">
                            <td className="py-2.5 px-3">
                              <div className="font-medium text-foreground">{tok.name}</div>
                              <div className="text-[10px] font-mono text-muted-foreground">Key: {tok.keyId}</div>
                            </td>
                            <td className="py-2.5 px-3 max-w-[150px] truncate" title={tok.scopes || 'None'}>
                              {tok.scopes || <span className="text-muted-foreground">None</span>}
                            </td>
                            <td className="py-2.5 px-3">
                              {isRevoked ? (
                                <span className="text-[10px] px-1.5 py-0.5 rounded bg-rose-500/10 text-rose-400 border border-rose-500/20">Revoked</span>
                              ) : isExpired ? (
                                <span className="text-[10px] px-1.5 py-0.5 rounded bg-amber-500/10 text-amber-400 border border-amber-500/20">Expired</span>
                              ) : (
                                <span className="text-[10px] px-1.5 py-0.5 rounded bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">Active</span>
                              )}
                            </td>
                            <td className="py-2.5 px-3 text-[11px] text-muted-foreground">
                              {new Date(tok.expiresAt).toLocaleDateString()}
                            </td>
                            <td className="py-2.5 px-3 text-right space-x-2">
                              {isLive && (
                                <>
                                  <button
                                    onClick={() => handleRotateToken(tok.id)}
                                    title="Rotate token"
                                    className="p-1 text-muted-foreground hover:text-indigo-400 transition-colors"
                                  >
                                    <RefreshCw className="w-3.5 h-3.5" />
                                  </button>
                                  <button
                                    onClick={() => handleRevokeToken(tok.id)}
                                    title="Revoke token"
                                    className="p-1 text-muted-foreground hover:text-rose-400 transition-colors"
                                  >
                                    <Trash2 className="w-3.5 h-3.5" />
                                  </button>
                                </>
                              )}
                            </td>
                          </tr>
                        );
                      })
                    )}
                  </tbody>
                </table>
              </div>
            </>
          ) : (
            <div className="py-12 text-center text-muted-foreground text-sm">
              Select or create a service account to view credentials and integration details.
            </div>
          )}
        </div>
      </div>

      {/* Modal: Create Service Account */}
      {showCreateSaModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4">
          <div className="bg-[var(--surface-card)] border border-border rounded-xl max-w-md w-full p-5 space-y-4 shadow-xl">
            <h3 className="text-base font-semibold text-foreground">Create Service Account</h3>
            <form onSubmit={handleCreateServiceAccount} className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">Name</label>
                <input
                  type="text"
                  required
                  placeholder="e.g. jenkins-ci-runner"
                  value={createSaName}
                  onChange={(e) => setCreateSaName(e.target.value)}
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-sm text-foreground focus:outline-none focus:border-indigo-500"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">Description (optional)</label>
                <input
                  type="text"
                  placeholder="e.g. Automation agent for main branch testing"
                  value={createSaDesc}
                  onChange={(e) => setCreateSaDesc(e.target.value)}
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-sm text-foreground focus:outline-none focus:border-indigo-500"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">Project Role</label>
                <select
                  value={createSaRole}
                  onChange={(e) => setCreateSaRole(e.target.value as ProjectRole)}
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-sm text-foreground focus:outline-none focus:border-indigo-500"
                >
                  <option value="MAINTAINER">MAINTAINER (Execute test suites & read artifacts)</option>
                  <option value="VIEWER">VIEWER (Read execution logs only)</option>
                </select>
              </div>

              <div className="flex justify-end gap-2 pt-2 border-t border-border">
                <button
                  type="button"
                  onClick={() => setShowCreateSaModal(false)}
                  className="px-3 py-1.5 text-xs text-muted-foreground hover:text-foreground"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submittingSa || !createSaName.trim()}
                  className="px-4 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-medium disabled:opacity-50"
                >
                  {submittingSa ? 'Creating...' : 'Create'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: Issue API Token */}
      {showCreateTokenModal && selectedSa && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4">
          <div className="bg-[var(--surface-card)] border border-border rounded-xl max-w-xl w-full p-5 space-y-4 shadow-xl max-h-[90vh] overflow-y-auto">
            <h3 className="text-base font-semibold text-foreground">Issue API Token for {selectedSa.name}</h3>
            <form onSubmit={handleCreateToken} className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">Token Name / Label</label>
                <input
                  type="text"
                  required
                  placeholder="e.g. production-jenkins-token"
                  value={tokenName}
                  onChange={(e) => setTokenName(e.target.value)}
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-sm text-foreground focus:outline-none focus:border-indigo-500"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">Expiration Period</label>
                <select
                  value={tokenExpiryDays}
                  onChange={(e) => setTokenExpiryDays(Number(e.target.value))}
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-sm text-foreground focus:outline-none focus:border-indigo-500"
                >
                  <option value={30}>30 Days</option>
                  <option value={60}>60 Days</option>
                  <option value={90}>90 Days (Recommended)</option>
                  <option value={180}>180 Days</option>
                  <option value={365}>365 Days</option>
                </select>
              </div>
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">Scopes (Comma separated)</label>
                <input
                  type="text"
                  value={tokenScopes}
                  onChange={(e) => setTokenScopes(e.target.value)}
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-sm text-foreground focus:outline-none focus:border-indigo-500"
                />
                <span className="text-[11px] text-muted-foreground">e.g. TEST_EXECUTE, EXECUTION_READ, PROJECT_READ</span>
              </div>

              {/* Note: Explanation of Scopes */}
              <div className="p-3.5 rounded-xl bg-[var(--surface-card-muted)] border border-border text-[11px] text-foreground space-y-2.5">
                <div className="flex items-center gap-1.5 font-semibold text-indigo-400">
                  <Info className="w-3.5 h-3.5 shrink-0" />
                  <span>Available Token Scopes &amp; Explanations</span>
                </div>
                <p className="text-muted-foreground text-[11px] leading-relaxed">
                  Scopes restrict the capabilities this token can execute within the service account&apos;s assigned role (<strong className="text-foreground">{selectedSa.role}</strong>). Click any scope badge to toggle it in the list above:
                </p>

                <div className="space-y-2 text-[11px] max-h-52 overflow-y-auto pr-1 divide-y divide-border">
                  {/* Execution & CI/CD */}
                  <div className="pt-1 first:pt-0">
                    <span className="text-[10px] font-bold uppercase tracking-wider text-muted-foreground block mb-1">
                      Execution &amp; CI/CD
                    </span>
                    <div className="space-y-1">
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('TEST_EXECUTE')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('TEST_EXECUTE')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          TEST_EXECUTE
                        </button>
                        <span className="text-muted-foreground">Trigger test suite and test case executions (required for Jenkins/CI runners).</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('EXECUTION_READ')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('EXECUTION_READ')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          EXECUTION_READ
                        </button>
                        <span className="text-muted-foreground">Poll execution status, live progress, and step result summaries.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('ARTIFACT_READ')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('ARTIFACT_READ')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          ARTIFACT_READ
                        </button>
                        <span className="text-muted-foreground">Download execution artifacts (Playwright traces, failure screenshots, HTML/JSON reports).</span>
                      </div>
                    </div>
                  </div>

                  {/* Project & Test Definitions */}
                  <div className="pt-2">
                    <span className="text-[10px] font-bold uppercase tracking-wider text-muted-foreground block mb-1">
                      Project &amp; Test Definitions
                    </span>
                    <div className="space-y-1">
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('PROJECT_READ')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('PROJECT_READ')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          PROJECT_READ
                        </button>
                        <span className="text-muted-foreground">View project details, workspace layout, and configuration.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('PROJECT_UPDATE')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('PROJECT_UPDATE')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          PROJECT_UPDATE
                        </button>
                        <span className="text-muted-foreground">Update project name and description.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('TEST_CASE_READ')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('TEST_CASE_READ')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          TEST_CASE_READ
                        </button>
                        <span className="text-muted-foreground">Read test case steps, keywords, and assertions.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('TEST_CASE_WRITE')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('TEST_CASE_WRITE')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          TEST_CASE_WRITE
                        </button>
                        <span className="text-muted-foreground">Create, modify, or delete test case definitions.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('TEST_SUITE_READ')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('TEST_SUITE_READ')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          TEST_SUITE_READ
                        </button>
                        <span className="text-muted-foreground">Read test suite YAML definitions and test case links.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('TEST_SUITE_WRITE')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('TEST_SUITE_WRITE')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          TEST_SUITE_WRITE
                        </button>
                        <span className="text-muted-foreground">Create, edit, and configure test suites.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('OBJECT_READ')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('OBJECT_READ')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          OBJECT_READ
                        </button>
                        <span className="text-muted-foreground">Read Object Repository test objects and multi-strategy locators.</span>
                      </div>
                      <div className="flex items-start gap-1.5">
                        <button
                          type="button"
                          onClick={() => toggleScope('OBJECT_WRITE')}
                          className={`font-mono font-semibold px-1.5 py-0.5 rounded text-[10px] shrink-0 transition-colors ${
                            isScopeSelected('OBJECT_WRITE')
                              ? 'bg-indigo-600/30 text-indigo-700 dark:text-indigo-300 border border-indigo-500/50'
                              : 'bg-surface-raised text-muted-foreground hover:text-foreground'
                          }`}
                        >
                          OBJECT_WRITE
                        </button>
                        <span className="text-muted-foreground">Create, modify, and manage test objects and locator strategies.</span>
                      </div>
                    </div>
                  </div>
                </div>

                <div className="pt-2 border-t border-border text-[10px] text-muted-foreground space-y-1">
                  <p>
                    <strong className="text-foreground">Wildcard grant:</strong> Enter <code className="text-indigo-700 dark:text-indigo-300 font-mono">*</code> or leave blank to inherit all permissions of role <strong className="text-foreground">{selectedSa.role}</strong>.
                  </p>
                  <p className="text-amber-400/90">
                    <strong className="text-amber-800 dark:text-amber-300">Safety Invariant:</strong> Machine tokens cannot exceed the service account&apos;s role and cannot perform project deletion, ownership transfer, or manage Git credentials.
                  </p>
                </div>
              </div>

              <div className="flex justify-end gap-2 pt-2 border-t border-border">
                <button
                  type="button"
                  onClick={() => setShowCreateTokenModal(false)}
                  className="px-3 py-1.5 text-xs text-muted-foreground hover:text-foreground"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submittingToken || !tokenName.trim()}
                  className="px-4 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-medium disabled:opacity-50"
                >
                  {submittingToken ? 'Generating...' : 'Generate Secret'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: One-Time Token Display */}
      {newlyIssuedToken && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4">
          <div className="bg-[var(--surface-card)] border border-amber-500/40 rounded-xl max-w-lg w-full p-6 space-y-4 shadow-2xl">
            <div className="flex items-start gap-3">
              <AlertCircle className="w-6 h-6 text-amber-400 shrink-0 mt-0.5" />
              <div>
                <h3 className="text-base font-bold text-foreground">Save Your API Token Secret</h3>
                <p className="text-xs text-amber-800 dark:text-amber-300/80 mt-1">
                  This token will <strong>never</strong> be shown again. If you lose it, you will need to rotate or generate a new token.
                </p>
              </div>
            </div>

            <div className="space-y-1.5">
              <label className="block text-xs font-medium text-muted-foreground">Token Credential</label>
              <div className="flex items-center gap-2">
                <input
                  type="text"
                  readOnly
                  value={newlyIssuedToken.rawToken}
                  className="w-full px-3 py-2 bg-surface border border-border rounded-lg font-mono text-xs text-emerald-400 select-all"
                />
                <button
                  onClick={() => copyToClipboard(newlyIssuedToken.rawToken)}
                  className="px-3 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg text-xs font-medium transition-colors flex items-center gap-1.5 shrink-0"
                >
                  {copied ? <CheckCircle className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                  {copied ? 'Copied' : 'Copy'}
                </button>
              </div>
              {copyError && (
                <p className="text-xs text-rose-400 mt-1 flex items-center gap-1">
                  <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                  <span>{copyError}</span>
                </p>
              )}
            </div>

            <div className="p-3 bg-[var(--surface-card-muted)] rounded-lg border border-border text-[11px] text-muted-foreground space-y-1 font-mono">
              <div>Key ID: {newlyIssuedToken.keyId}</div>
              <div>Type: {newlyIssuedToken.tokenType}</div>
              <div>Expires: {new Date(newlyIssuedToken.expiresAt).toUTCString()}</div>
            </div>

            <div className="flex justify-end pt-2 border-t border-border">
              <button
                onClick={() => {
                  setNewlyIssuedToken(null);
                  setCopied(false);
                }}
                className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-medium transition-colors"
              >
                I have saved this token
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
