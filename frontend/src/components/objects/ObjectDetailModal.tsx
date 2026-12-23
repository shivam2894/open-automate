import React, { useState } from 'react';
import {
  X,
  Target,
  Edit2,
  Trash2,
  Copy,
  Check,
  CheckCircle2,
  XCircle,
  Calendar,
  Layers,
} from 'lucide-react';
import { TestObject } from '../../types';
import { copyToClipboard } from '../../utils/clipboard';

interface ObjectDetailModalProps {
  isOpen: boolean;
  object: TestObject | null;
  onClose: () => void;
  onEdit: (object: TestObject) => void;
  onDelete: (object: TestObject) => void;
}

export const ObjectDetailModal: React.FC<ObjectDetailModalProps> = ({
  isOpen,
  object,
  onClose,
  onEdit,
  onDelete,
}) => {
  const [copiedId, setCopiedId] = useState<string | null>(null);

  if (!isOpen || !object) return null;

  const handleCopy = async (value: string, id: string) => {
    const res = await copyToClipboard(value);
    if (res.success) {
      setCopiedId(id);
      setTimeout(() => setCopiedId(null), 2000);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-2xl bg-surface-raised border border-border rounded-xl shadow-2xl p-6 text-foreground max-h-[90vh] flex flex-col">
        <button
          onClick={onClose}
          className="absolute top-4 right-4 p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised/50 transition-colors"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </button>

        {/* Header */}
        <div className="flex items-start gap-3.5 mb-5 pb-4 border-b border-border">
          <div className="p-3 rounded-xl bg-brand-500/10 text-brand-400 border border-brand-500/20">
            <Target className="w-6 h-6" />
          </div>
          <div className="flex-1">
            <div className="flex items-center gap-2.5">
              <h2 className="text-xl font-bold text-foreground tracking-tight">{object.name}</h2>
              {object.category && (
                <span className="text-xs px-2.5 py-0.5 rounded-full bg-surface-raised text-foreground font-medium border border-border">
                  {object.category}
                </span>
              )}
            </div>
            <p className="mt-1 text-xs text-foreground leading-relaxed">
              {object.description || 'No description provided.'}
            </p>
          </div>
        </div>

        {/* Locators Table */}
        <div className="flex-1 overflow-y-auto space-y-4 pr-1">
          <div>
            <h3 className="text-xs font-bold uppercase tracking-wider text-foreground mb-2 flex items-center gap-2">
              <Layers className="w-4 h-4 text-brand-400" />
              <span>Prioritized Locators Cascade ({object.locators.length})</span>
            </h3>

            <div className="space-y-2">
              {object.locators.map((loc, idx) => (
                <div
                  key={loc.id || idx}
                  className={`p-3 rounded-xl border flex flex-col sm:flex-row sm:items-center justify-between gap-3 ${
                    loc.enabled
                      ? 'bg-[var(--surface-card)] border-border'
                      : 'bg-[var(--surface-card-muted)] border-border opacity-60'
                  }`}
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <span className="w-6 h-6 rounded-full bg-surface-raised border border-border flex items-center justify-center text-xs font-bold text-foreground flex-shrink-0">
                      {loc.priority}
                    </span>

                    <span className="text-xs font-mono font-semibold px-2 py-0.5 rounded bg-brand-500/10 text-brand-700 dark:text-brand-300 border border-brand-500/20 flex-shrink-0">
                      {loc.strategy}
                    </span>

                    <code className="text-xs font-mono text-foreground truncate bg-surface px-2.5 py-1 rounded border border-border">
                      {loc.value}
                    </code>
                  </div>

                  <div className="flex items-center gap-2.5 self-end sm:self-auto flex-shrink-0">
                    {loc.exact && (
                      <span className="text-[10px] uppercase font-bold px-2 py-0.5 rounded bg-surface-raised text-foreground border border-border">
                        Exact
                      </span>
                    )}

                    {loc.enabled ? (
                      <span className="inline-flex items-center gap-1 text-[11px] font-medium text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded border border-emerald-500/20">
                        <CheckCircle2 className="w-3 h-3" />
                        <span>Active</span>
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-[11px] font-medium text-muted-foreground bg-surface-raised px-2 py-0.5 rounded border border-border">
                        <XCircle className="w-3 h-3" />
                        <span>Disabled</span>
                      </span>
                    )}

                    <button
                      type="button"
                      onClick={() => handleCopy(loc.value, loc.id || `${idx}`)}
                      className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                      title="Copy locator expression"
                    >
                      {copiedId === (loc.id || `${idx}`) ? (
                        <Check className="w-3.5 h-3.5 text-emerald-400" />
                      ) : (
                        <Copy className="w-3.5 h-3.5" />
                      )}
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>

          {/* Metadata Footer */}
          <div className="grid grid-cols-2 gap-4 pt-3 border-t border-border text-[11px] text-muted-foreground">
            <div className="flex items-center gap-2">
              <Calendar className="w-3.5 h-3.5 text-muted-foreground" />
              <span>
                Created:{' '}
                {object.createdAt && !Number.isNaN(new Date(object.createdAt).getTime())
                  ? new Date(object.createdAt).toLocaleString()
                  : '—'}
              </span>
            </div>
            <div className="flex items-center gap-2">
              <Calendar className="w-3.5 h-3.5 text-muted-foreground" />
              <span>
                Updated:{' '}
                {object.updatedAt && !Number.isNaN(new Date(object.updatedAt).getTime())
                  ? new Date(object.updatedAt).toLocaleString()
                  : '—'}
              </span>
            </div>
          </div>
        </div>

        {/* Action Buttons */}
        <div className="flex items-center justify-between gap-3 pt-4 border-t border-border mt-4">
          <button
            type="button"
            onClick={() => {
              onClose();
              onDelete(object);
            }}
            className="flex items-center gap-1.5 px-3 py-2 text-xs font-semibold text-red-700 dark:text-red-300 hover:text-foreground bg-red-500/10 hover:bg-red-600 rounded-lg transition-colors border border-red-500/20"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span>Delete Object</span>
          </button>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 text-xs font-medium text-foreground bg-surface-raised/40 hover:bg-surface-raised rounded-lg transition-colors border border-border"
            >
              Close
            </button>
            <button
              type="button"
              onClick={() => {
                onClose();
                onEdit(object);
              }}
              className="flex items-center gap-1.5 px-4 py-2 text-xs font-semibold text-white bg-brand-600 hover:bg-brand-500 rounded-lg transition-colors shadow-sm"
            >
              <Edit2 className="w-3.5 h-3.5" />
              <span>Edit Object</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
