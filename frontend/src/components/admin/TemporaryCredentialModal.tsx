import React, { useState } from 'react';
import { KeyRound, Copy, Check, AlertTriangle, X } from 'lucide-react';
import { copyToClipboard } from '../../utils/clipboard';

interface TemporaryCredentialModalProps {
  isOpen: boolean;
  email: string;
  temporaryPassword: string;
  isPasswordReset?: boolean;
  onClose: () => void;
}

export const TemporaryCredentialModal: React.FC<TemporaryCredentialModalProps> = ({
  isOpen,
  email,
  temporaryPassword,
  isPasswordReset = false,
  onClose,
}) => {
  const [copied, setCopied] = useState(false);
  const [copyError, setCopyError] = useState<string | null>(null);

  if (!isOpen) return null;

  const handleCopy = async () => {
    setCopyError(null);
    const result = await copyToClipboard(temporaryPassword);
    if (result.success) {
      setCopied(true);
      setTimeout(() => setCopied(false), 2500);
    } else {
      setCopyError(result.error || 'Failed to copy to clipboard. Please select and copy manually.');
      setTimeout(() => setCopyError(null), 5000);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-md bg-slate-900 border border-slate-800 rounded-2xl shadow-2xl overflow-hidden">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400 flex items-center justify-center">
              <KeyRound className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-semibold text-white tracking-tight">
                {isPasswordReset ? 'Temporary Password Reset' : 'Temporary Credentials Generated'}
              </h2>
              <p className="text-xs text-slate-400">Single disclosure warning</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Content */}
        <div className="p-6 space-y-4">
          <div className="p-3.5 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex items-start gap-2.5">
            <AlertTriangle className="w-5 h-5 shrink-0 text-amber-400 mt-0.5" />
            <div className="space-y-1">
              <span className="font-semibold text-amber-200">Copy this temporary password immediately.</span>
              <p className="text-amber-300/90 leading-relaxed">
                For security reasons, OpenAutomate hashes passwords and never stores plaintext credentials. This password will <strong className="text-white">never be displayed again</strong>.
              </p>
            </div>
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-medium text-slate-400">Account Email</label>
            <div className="px-3.5 py-2.5 bg-slate-950 border border-slate-800 rounded-xl text-sm font-mono text-slate-200">
              {email}
            </div>
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-medium text-slate-400">Temporary Password</label>
            <div className="flex items-center gap-2">
              <div className="flex-1 px-3.5 py-2.5 bg-slate-950 border border-slate-800 rounded-xl text-sm font-mono text-brand-300 select-all tracking-wider font-semibold">
                {temporaryPassword}
              </div>
              <button
                type="button"
                onClick={handleCopy}
                className="px-3 py-2.5 bg-slate-800 hover:bg-slate-700 text-slate-200 hover:text-white rounded-xl text-xs font-semibold flex items-center gap-1.5 transition-colors border border-slate-700"
                title="Copy to Clipboard"
              >
                {copied ? (
                  <>
                    <Check className="w-4 h-4 text-emerald-400" />
                    <span className="text-emerald-400">Copied</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-4 h-4" />
                    <span>Copy</span>
                  </>
                )}
              </button>
            </div>
            {copyError && (
              <p className="text-xs text-rose-400 mt-1 flex items-center gap-1">
                <AlertTriangle className="w-3.5 h-3.5 shrink-0" />
                <span>{copyError}</span>
              </p>
            )}
          </div>

          <div className="text-[11px] text-slate-400 leading-normal pt-1">
            Upon first login, the user will be automatically prompted to establish their permanent password before accessing any system resources.
          </div>

          <div className="pt-4 border-t border-slate-800 flex justify-end">
            <button
              type="button"
              onClick={onClose}
              className="px-5 py-2 text-xs font-semibold text-slate-950 bg-slate-100 hover:bg-white rounded-xl transition-colors shadow-md"
            >
              I Have Saved This Password
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
