import React, { useState } from 'react';
import { UserPlus, X, AlertCircle, Shield, Mail, User } from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { CreateUserResponse } from '../../types';

interface CreateUserModalProps {
  isOpen: boolean;
  onClose: () => void;
  onUserCreated: (res: CreateUserResponse) => void;
}

export const CreateUserModal: React.FC<CreateUserModalProps> = ({
  isOpen,
  onClose,
  onUserCreated,
}) => {
  const [email, setEmail] = useState('');
  const [fullName, setFullName] = useState('');
  const [isAdmin, setIsAdmin] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!isOpen) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanEmail = email.trim();
    const cleanName = fullName.trim();

    if (!cleanEmail) {
      setError('Email address is required');
      return;
    }
    if (!cleanName) {
      setError('Full name is required');
      return;
    }

    setIsSubmitting(true);
    setError(null);

    try {
      const response = await api.adminCreateUser({
        email: cleanEmail,
        fullName: cleanName,
        admin: isAdmin,
      });
      // Clear form inputs
      setEmail('');
      setFullName('');
      setIsAdmin(false);
      onUserCreated(response);
    } catch (err: unknown) {
      setError(getUserFriendlyError(err, 'Unable to create user account. Please check the fields and try again.', 'CreateUserModal.createUser'));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-md bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-600 dark:text-brand-400 flex items-center justify-center">
              <UserPlus className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-semibold text-foreground tracking-tight">Provision Platform User</h2>
              <p className="text-xs text-muted-foreground">Generate an active account with temporary credentials</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Form Body */}
        <form onSubmit={handleSubmit} className="p-6 space-y-4">
          {error && (
            <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/25 text-rose-700 dark:text-rose-400 text-xs flex items-start gap-2 animate-shake">
              <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
              <span>{error}</span>
            </div>
          )}

          <div className="space-y-1.5">
            <label className="text-xs font-medium text-foreground flex items-center gap-1.5">
              <Mail className="w-3.5 h-3.5 text-muted-foreground" />
              Email Address
            </label>
            <input
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="e.g. engineer@company.com"
              required
              className="w-full px-3.5 py-2.5 bg-surface border border-border rounded-xl text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500/50 focus:ring-1 focus:ring-brand-500/50 transition-colors"
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-medium text-foreground flex items-center gap-1.5">
              <User className="w-3.5 h-3.5 text-muted-foreground" />
              Full Name
            </label>
            <input
              type="text"
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              placeholder="e.g. Jane Doe"
              required
              className="w-full px-3.5 py-2.5 bg-surface border border-border rounded-xl text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500/50 focus:ring-1 focus:ring-brand-500/50 transition-colors"
            />
          </div>

          <div className="pt-2">
            <label className="flex items-start gap-3 p-3 rounded-xl bg-[var(--surface-card-muted)] border border-border cursor-pointer hover:border-border/80 transition-colors">
              <input
                type="checkbox"
                checked={isAdmin}
                onChange={(e) => setIsAdmin(e.target.checked)}
                className="mt-1 rounded bg-surface border-border text-brand-500 focus:ring-brand-500/20"
              />
              <div className="text-xs">
                <span className="font-semibold text-foreground flex items-center gap-1.5">
                  <Shield className="w-3.5 h-3.5 text-brand-600 dark:text-brand-400" />
                  Grant Platform Administrator Role (ROLE_ADMIN)
                </span>
                <p className="text-muted-foreground mt-0.5">
                  Permits user to manage platform users and system settings. Does not grant implicit project access.
                </p>
              </div>
            </label>
          </div>

          <div className="p-3 rounded-xl bg-brand-500/10 border border-brand-500/20 text-[11px] text-muted-foreground space-y-1">
            <div className="font-semibold text-brand-700 dark:text-brand-400">Security Invariant Note</div>
            <p>
              A cryptographically secure 16-character temporary password will be generated and shown once. The user must establish a permanent password upon first login.
            </p>
          </div>

          <div className="flex items-center justify-end gap-3 pt-4 border-t border-border">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-4 py-2 text-xs font-semibold text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-xl transition-colors"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-4 py-2 text-xs font-semibold text-slate-950 bg-gradient-to-r from-brand-400 to-brand-500 hover:from-brand-300 hover:to-brand-400 rounded-xl transition-all shadow-md shadow-brand-500/20 disabled:opacity-50"
            >
              {isSubmitting ? 'Provisioning...' : 'Provision User'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
