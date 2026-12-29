import React, { useEffect, useState } from 'react';
import {
  Mail,
  Save,
  Send,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  ShieldCheck,
  KeyRound,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import type { EmailSettingsResponse } from '../../types/auth';

export const AdminEmailSettingsPage: React.FC = () => {
  const [isLoading, setIsLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);
  const [isTesting, setIsTesting] = useState(false);

  const [enabled, setEnabled] = useState(true);
  const [host, setHost] = useState('');
  const [port, setPort] = useState<number>(587);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [clearPassword, setClearPassword] = useState(false);
  const [hasPassword, setHasPassword] = useState(false);
  const [smtpAuth, setSmtpAuth] = useState(true);
  const [starttlsEnabled, setStarttlsEnabled] = useState(true);
  const [fromAddress, setFromAddress] = useState('noreply@openautomate.local');
  const [appBaseUrl, setAppBaseUrl] = useState('https://egov-oam.pune.cdac.in');
  const [source, setSource] = useState<string>('UNCONFIGURED');
  const [updatedAt, setUpdatedAt] = useState<string | undefined>(undefined);
  const [updatedBy, setUpdatedBy] = useState<string | undefined>(undefined);

  const [testRecipient, setTestRecipient] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [testResult, setTestResult] = useState<{ success: boolean; message: string } | null>(null);

  const applyResponse = (data: EmailSettingsResponse) => {
    setEnabled(data.enabled);
    setHost(data.host || '');
    setPort(data.port || 587);
    setUsername(data.username || '');
    setHasPassword(Boolean(data.hasPassword));
    setPassword('');
    setClearPassword(false);
    setSmtpAuth(Boolean(data.smtpAuth));
    setStarttlsEnabled(Boolean(data.starttlsEnabled));
    setFromAddress(data.fromAddress || 'noreply@openautomate.local');
    setAppBaseUrl(data.appBaseUrl || 'https://egov-oam.pune.cdac.in');
    setSource(data.source || 'UNCONFIGURED');
    setUpdatedAt(data.updatedAt);
    setUpdatedBy(data.updatedBy);
  };

  const loadSettings = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.getEmailSettings();
      applyResponse(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load SMTP email settings.', 'AdminEmailSettingsPage.loadSettings'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    loadSettings();
  }, []);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    setSuccessMessage(null);

    if (!host.trim()) {
      setErrorMessage('SMTP host is required.');
      return;
    }
    if (!fromAddress.trim()) {
      setErrorMessage('From email address is required.');
      return;
    }
    if (port < 1 || port > 65535) {
      setErrorMessage('SMTP port must be between 1 and 65535.');
      return;
    }

    setIsSaving(true);
    try {
      const saved = await api.updateEmailSettings({
        enabled,
        host: host.trim(),
        port,
        username: username.trim() || undefined,
        password: password.trim() ? password : undefined,
        clearPassword,
        smtpAuth,
        starttlsEnabled,
        fromAddress: fromAddress.trim(),
        appBaseUrl: appBaseUrl.trim() || 'https://egov-oam.pune.cdac.in',
      });
      applyResponse(saved);
      setSuccessMessage('SMTP email settings saved and activated immediately.');
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Failed to save SMTP email settings.', 'AdminEmailSettingsPage.handleSave'),
      );
    } finally {
      setIsSaving(false);
    }
  };

  const handleSendTest = async () => {
    setTestResult(null);
    setErrorMessage(null);
    const trimmed = testRecipient.trim();
    if (!trimmed) {
      setTestResult({ success: false, message: 'Please enter a recipient email address to test.' });
      return;
    }

    setIsTesting(true);
    try {
      const res = await api.sendTestEmail({
        recipientEmail: trimmed,
        host: host.trim() || undefined,
        port,
        username: username.trim(),
        password: password.trim() ? password : undefined,
        smtpAuth,
        starttlsEnabled,
        fromAddress: fromAddress.trim() || undefined,
      });
      setTestResult(res);
    } catch (err: unknown) {
      setTestResult({
        success: false,
        message: getUserFriendlyError(err, 'Failed to send test email.', 'AdminEmailSettingsPage.handleSendTest'),
      });
    } finally {
      setIsTesting(false);
    }
  };

  return (
    <div className="max-w-4xl mx-auto p-6 space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-purple-500/15 border border-purple-500/30 text-purple-300 flex items-center justify-center">
            <Mail className="w-5 h-5" />
          </div>
          <div>
            <h1 className="text-xl font-bold text-white tracking-tight">Email &amp; SMTP Settings</h1>
            <p className="text-xs text-slate-400">
              Configure outbound SMTP used for user onboarding, password resets, and test suite reports.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <span
            className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-[11px] font-semibold border ${source === 'DATABASE'
              ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30'
              : source === 'PROPERTIES'
                ? 'bg-sky-500/15 text-sky-300 border-sky-500/30'
                : 'bg-amber-500/15 text-amber-300 border-amber-500/30'
              }`}
          >
            <ShieldCheck className="w-3.5 h-3.5" />
            Source: {source}
          </span>
          <button
            type="button"
            onClick={loadSettings}
            disabled={isLoading}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-medium text-slate-200 border border-slate-700 cursor-pointer disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin' : ''}`} />
            Refresh
          </button>
        </div>
      </div>

      {errorMessage && (
        <div className="flex items-start gap-2.5 p-3.5 rounded-xl bg-rose-950/50 border border-rose-800/70 text-rose-200 text-xs">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5 text-rose-400" />
          <span>{errorMessage}</span>
        </div>
      )}

      {successMessage && (
        <div className="flex items-start gap-2.5 p-3.5 rounded-xl bg-emerald-950/50 border border-emerald-800/70 text-emerald-200 text-xs">
          <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5 text-emerald-400" />
          <span>{successMessage}</span>
        </div>
      )}

      {isLoading ? (
        <div className="p-8 rounded-2xl bg-slate-900/70 border border-slate-800 text-center text-sm text-slate-400">
          Loading email configuration...
        </div>
      ) : (
        <form onSubmit={handleSave} className="space-y-6">
          <div className="p-6 rounded-2xl bg-slate-900/80 border border-slate-800 space-y-5">
            {/* Enable Toggle */}
            <div className="flex items-center justify-between pb-4 border-b border-slate-800">
              <div>
                <h2 className="text-sm font-semibold text-white">Enable Outbound Email Delivery</h2>
                <p className="text-xs text-slate-400">
                  When disabled, new user &amp; reset passwords fall back to the one-time modal.
                </p>
              </div>
              <label className="inline-flex items-center gap-2 cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={enabled}
                  onChange={(e) => setEnabled(e.target.checked)}
                  className="w-4 h-4 rounded border-slate-700 bg-slate-950 text-purple-500 focus:ring-purple-500"
                />
                <span className="text-xs font-semibold text-slate-200">
                  {enabled ? 'Enabled' : 'Disabled'}
                </span>
              </label>
            </div>

            {/* Host & Port */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <div className="sm:col-span-2 space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                  SMTP Host <span className="text-rose-400">*</span>
                </label>
                <input
                  type="text"
                  value={host}
                  onChange={(e) => setHost(e.target.value)}
                  placeholder="smtp.gmail.com or smtp.cdac.in"
                  className="w-full bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-purple-500"
                />
              </div>
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                  SMTP Port <span className="text-rose-400">*</span>
                </label>
                <input
                  type="number"
                  min={1}
                  max={65535}
                  value={port}
                  onChange={(e) => setPort(parseInt(e.target.value || '587', 10))}
                  className="w-full bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white focus:outline-none focus:border-purple-500"
                />
              </div>
            </div>

            {/* Username & Password */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                  SMTP Username
                </label>
                <input
                  type="text"
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  placeholder="user@example.com"
                  className="w-full bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-purple-500"
                />
              </div>
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                    SMTP Password
                  </label>
                  {hasPassword && !clearPassword && (
                    <span className="inline-flex items-center gap-1 text-[10px] text-emerald-400 font-medium">
                      <KeyRound className="w-3 h-3" />
                      Saved (encrypted)
                    </span>
                  )}
                </div>
                <input
                  type="password"
                  value={password}
                  disabled={clearPassword}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder={hasPassword ? 'Leave blank to keep existing password' : 'Enter SMTP / App password'}
                  className="w-full bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-purple-500 disabled:opacity-50"
                />
                {hasPassword && (
                  <label className="inline-flex items-center gap-1.5 text-[11px] text-slate-400 cursor-pointer pt-1">
                    <input
                      type="checkbox"
                      checked={clearPassword}
                      onChange={(e) => {
                        setClearPassword(e.target.checked);
                        if (e.target.checked) setPassword('');
                      }}
                      className="rounded border-slate-700 bg-slate-950 text-rose-500"
                    />
                    <span>Clear stored password</span>
                  </label>
                )}
              </div>
            </div>

            {/* Auth & STARTTLS toggles */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-1">
              <label className="flex items-center gap-3 p-3 rounded-xl bg-slate-950/60 border border-slate-800 cursor-pointer">
                <input
                  type="checkbox"
                  checked={smtpAuth}
                  onChange={(e) => setSmtpAuth(e.target.checked)}
                  className="w-4 h-4 rounded border-slate-700 bg-slate-950 text-purple-500"
                />
                <div>
                  <div className="text-xs font-semibold text-slate-200">Require SMTP Authentication</div>
                  <div className="text-[11px] text-slate-400">Enable for Gmail/Outlook; disable for open internal relays</div>
                </div>
              </label>

              <label className="flex items-center gap-3 p-3 rounded-xl bg-slate-950/60 border border-slate-800 cursor-pointer">
                <input
                  type="checkbox"
                  checked={starttlsEnabled}
                  onChange={(e) => setStarttlsEnabled(e.target.checked)}
                  className="w-4 h-4 rounded border-slate-700 bg-slate-950 text-purple-500"
                />
                <div>
                  <div className="text-xs font-semibold text-slate-200">Enable STARTTLS</div>
                  <div className="text-[11px] text-slate-400">Recommended on port 587; disable for plain port 25</div>
                </div>
              </label>
            </div>

            {/* From Address & App Base URL */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                  From Email Address <span className="text-rose-400">*</span>
                </label>
                <input
                  type="email"
                  value={fromAddress}
                  onChange={(e) => setFromAddress(e.target.value)}
                  placeholder="noreply@openautomate.local"
                  className="w-full bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-purple-500"
                />
              </div>
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                  App Base URL (for email links)
                </label>
                <input
                  type="url"
                  value={appBaseUrl}
                  onChange={(e) => setAppBaseUrl(e.target.value)}
                  placeholder="https://egov-oam.pune.cdac.in"
                  className="w-full bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-purple-500"
                />
              </div>
            </div>

            {/* Footer Save + Metadata */}
            <div className="flex flex-wrap items-center justify-between gap-3 pt-3 border-t border-slate-800">
              <div className="text-[11px] text-slate-500">
                {updatedAt && (
                  <span>
                    Last updated {new Date(updatedAt).toLocaleString()}
                    {updatedBy ? ` by ${updatedBy}` : ''}
                  </span>
                )}
              </div>
              <button
                type="submit"
                disabled={isSaving}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-purple-600 hover:bg-purple-500 text-white text-xs font-semibold transition-colors cursor-pointer disabled:opacity-50"
              >
                <Save className="w-3.5 h-3.5" />
                {isSaving ? 'Saving...' : 'Save Settings'}
              </button>
            </div>
          </div>

          {/* Send Test Email Card */}
          <div className="p-6 rounded-2xl bg-slate-900/80 border border-slate-800 space-y-3">
            <div>
              <h2 className="text-sm font-semibold text-white">Send Test Email</h2>
              <p className="text-xs text-slate-400">
                Verify the SMTP settings above before saving or immediately after saving.
              </p>
            </div>
            <div className="flex flex-col sm:flex-row gap-2.5">
              <input
                type="email"
                value={testRecipient}
                onChange={(e) => setTestRecipient(e.target.value)}
                placeholder="recipient@example.com"
                className="flex-1 bg-slate-950 border border-slate-800 rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-sky-500"
              />
              <button
                type="button"
                onClick={handleSendTest}
                disabled={isTesting}
                className="inline-flex items-center justify-center gap-2 px-4 py-2 rounded-xl bg-sky-600 hover:bg-sky-500 text-white text-xs font-semibold transition-colors cursor-pointer disabled:opacity-50"
              >
                <Send className="w-3.5 h-3.5" />
                {isTesting ? 'Sending...' : 'Send Test Email'}
              </button>
            </div>
            {testResult && (
              <div
                className={`flex items-start gap-2 p-3 rounded-xl border text-xs ${testResult.success
                  ? 'bg-emerald-950/40 border-emerald-800/60 text-emerald-200'
                  : 'bg-rose-950/40 border-rose-800/60 text-rose-200'
                  }`}
              >
                {testResult.success ? (
                  <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5 text-emerald-400" />
                ) : (
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5 text-rose-400" />
                )}
                <span>{testResult.message}</span>
              </div>
            )}
          </div>
        </form>
      )}
    </div>
  );
};
