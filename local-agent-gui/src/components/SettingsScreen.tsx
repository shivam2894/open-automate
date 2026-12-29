import React, { useEffect, useState } from 'react';
import { Save, CheckCircle2, AlertTriangle } from 'lucide-react';
import type { AgentSettings } from '../types';

interface SettingsScreenProps {
  settings: AgentSettings;
  onSave: (partial: Partial<AgentSettings>) => Promise<AgentSettings>;
}

export const SettingsScreen: React.FC<SettingsScreenProps> = ({ settings, onSave }) => {
  const [form, setForm] = useState<AgentSettings>(settings);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedMsg, setSavedMsg] = useState<string | null>(null);

  useEffect(() => {
    setForm(settings);
  }, [settings]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSavedMsg(null);
    if (!/^https?:\/\/.+/i.test(form.serverUrl.trim())) {
      setError('Control Plane URL must start with http:// or https://');
      return;
    }
    setSaving(true);
    try {
      await onSave(form);
      setSavedMsg('Settings saved.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save settings.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-5 max-w-2xl">
      <div>
        <h2 className="text-lg font-semibold text-foreground">Settings</h2>
        <p className="text-xs text-muted-foreground mt-1">
          Configure supported Local Agent preferences. Authentication credentials are stored separately in OS-protected storage and never shown here.
        </p>
      </div>

      {error && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {savedMsg && (
        <div role="status" className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-xs text-emerald-300 flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>{savedMsg}</span>
        </div>
      )}

      <form onSubmit={(e) => void handleSubmit(e)} className="p-5 rounded-2xl bg-surface border border-border space-y-4">
        <div className="space-y-1.5">
          <label htmlFor="settings-server-url" className="block text-xs font-medium text-foreground">
            Control Plane URL
          </label>
          <input
            id="settings-server-url"
            type="url"
            required
            value={form.serverUrl}
            onChange={(e) => setForm({ ...form, serverUrl: e.target.value })}
            className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
          />
        </div>

        <div className="space-y-1.5">
          <label htmlFor="settings-agent-name" className="block text-xs font-medium text-foreground">
            Computer Display Name
          </label>
          <input
            id="settings-agent-name"
            type="text"
            maxLength={80}
            value={form.agentName}
            onChange={(e) => setForm({ ...form, agentName: e.target.value })}
            placeholder="Default hostname"
            className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div className="space-y-1.5">
            <label htmlFor="settings-theme" className="block text-xs font-medium text-foreground">
              Theme
            </label>
            <select
              id="settings-theme"
              value={form.theme}
              onChange={(e) => setForm({ ...form, theme: e.target.value as AgentSettings['theme'] })}
              className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
            >
              <option value="dark">Dark</option>
              <option value="light">Light</option>
              <option value="system">System</option>
            </select>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="settings-logging" className="block text-xs font-medium text-foreground">
              Diagnostic Logging Level
            </label>
            <select
              id="settings-logging"
              value={form.diagnosticLogging}
              onChange={(e) =>
                setForm({ ...form, diagnosticLogging: e.target.value as AgentSettings['diagnosticLogging'] })
              }
              className="w-full px-3 py-2 rounded-xl bg-background border border-input text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
            >
              <option value="INFO">INFO (Recommended)</option>
              <option value="WARN">WARN (Quiet)</option>
              <option value="DEBUG">DEBUG (Verbose)</option>
            </select>
          </div>
        </div>

        <div className="space-y-2.5 pt-1">
          <label className="flex items-center gap-2.5 text-xs text-foreground cursor-pointer">
            <input
              type="checkbox"
              checked={form.startAtLogin}
              onChange={(e) => setForm({ ...form, startAtLogin: e.target.checked })}
              className="rounded border-input text-primary focus:ring-ring"
            />
            <span>Start OpenAutomate Local Agent at OS login (macOS / Windows)</span>
          </label>

          <label className="flex items-center gap-2.5 text-xs text-foreground cursor-pointer">
            <input
              type="checkbox"
              checked={form.autoStartDaemon}
              onChange={(e) => setForm({ ...form, autoStartDaemon: e.target.checked })}
              className="rounded border-input text-primary focus:ring-ring"
            />
            <span>Automatically start paired agent daemon when desktop app opens</span>
          </label>

          <label className="flex items-center gap-2.5 text-xs text-foreground cursor-pointer">
            <input
              type="checkbox"
              checked={Boolean(form.allowSelfSignedTls)}
              onChange={(e) => setForm({ ...form, allowSelfSignedTls: e.target.checked })}
              className="rounded border-input text-primary focus:ring-ring"
            />
            <span>Trust self-signed TLS certificates (for internal / self-hosted servers)</span>
          </label>
        </div>

        <button
          type="submit"
          disabled={saving}
          className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-50 transition-all duration-150 active:scale-[0.98]"
        >
          <Save className="w-3.5 h-3.5" />
          {saving ? 'Saving...' : 'Save Settings'}
        </button>
      </form>
    </div>
  );
};
