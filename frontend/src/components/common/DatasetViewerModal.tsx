import React, { useState, useMemo, useEffect } from 'react';
import { Database, X, Copy, Check, Search, ShieldCheck } from 'lucide-react';
import { copyToClipboard } from '../../utils/clipboard';

export interface DatasetViewerModalProps {
  isOpen: boolean;
  onClose: () => void;
  iterationIndex?: number | null;
  totalIterations?: number | null;
  testCaseName?: string | null;
  datasetSummary?: string | null;
}

interface ParsedEntry {
  key: string;
  value: string;
  isSensitive?: boolean;
}

/**
 * Masks sensitive variable keys or values if not already masked.
 */
function maskValue(val: string, key?: string): string {
  if (!val) return '';
  if (val === '[MASKED]' || val === '[PROTECTED]') return val;
  const sensitiveKeyRegex = /(password|passwd|pwd|secret|token|api_?key|auth)/i;
  if (key && sensitiveKeyRegex.test(key.trim())) {
    return '[PROTECTED]';
  }
  return val
    .replace(/(password['"]?\s*[:=]\s*['"])([^'"]+)(['"])/gi, '$1[PROTECTED]$3')
    .replace(/(token['"]?\s*[:=]\s*['"])([^'"]+)(['"])/gi, '$1[PROTECTED]$3');
}

/**
 * Parses datasetSummary into structured key-value entries.
 * Supports:
 * 1. JSON objects or arrays
 * 2. Comma-delimited key=value or key:value strings
 * 3. Plain text fallback
 */
function parseDatasetSummary(summary: string | null | undefined): ParsedEntry[] {
  if (!summary || !summary.trim()) return [];
  const raw = summary.trim();

  // Try parsing JSON
  try {
    const parsed = JSON.parse(raw);
    if (parsed && typeof parsed === 'object') {
      if (Array.isArray(parsed)) {
        return parsed.map((item, idx) => ({
          key: `[${idx}]`,
          value: typeof item === 'object' ? JSON.stringify(item, null, 2) : maskValue(String(item)),
          isSensitive: false,
        }));
      }

      return Object.entries(parsed).map(([key, val]) => {
        const isSecret = /(password|passwd|pwd|secret|token|api_?key|auth)/i.test(key.trim());
        const strVal = String(val);
        const displayVal = isSecret
          ? (strVal === '[MASKED]' || strVal === '[PROTECTED]' ? strVal : '[PROTECTED]')
          : typeof val === 'object'
          ? JSON.stringify(val, null, 2)
          : maskValue(strVal, key);
        return {
          key,
          value: displayVal,
          isSensitive: isSecret || displayVal.includes('[PROTECTED]') || displayVal.includes('[MASKED]'),
        };
      });
    }
  } catch {
    // Not valid JSON, try key=value parser
  }

  // Parse comma-delimited key=value or key:value pairs
  if (raw.includes('=') || raw.includes(':')) {
    // Regex split by comma not inside quotes
    const parts = raw.split(/,(?=(?:[^"']*["'][^"']*["'])*[^"']*$)/);
    const entries: ParsedEntry[] = [];

    for (const part of parts) {
      const trimmed = part.trim();
      if (!trimmed) continue;
      const eqIdx = trimmed.indexOf('=') !== -1 ? trimmed.indexOf('=') : trimmed.indexOf(':');
      if (eqIdx !== -1) {
        const k = trimmed.substring(0, eqIdx).trim().replace(/^['"]|['"]$/g, '');
        let v = trimmed.substring(eqIdx + 1).trim().replace(/^['"]|['"]$/g, '');
        const isSecret = /(password|passwd|pwd|secret|token|api_?key|auth)/i.test(k);
        if (isSecret && v !== '[MASKED]' && v !== '[PROTECTED]') {
          v = '[PROTECTED]';
        }
        entries.push({
          key: k,
          value: maskValue(v, k),
          isSensitive: isSecret || v.includes('[PROTECTED]') || v.includes('[MASKED]'),
        });
      } else {
        entries.push({
          key: '-',
          value: maskValue(trimmed),
          isSensitive: false,
        });
      }
    }

    if (entries.length > 0) {
      return entries;
    }
  }

  // Fallback single entry
  return [{ key: 'data', value: maskValue(raw), isSensitive: false }];
}

export const DatasetViewerModal: React.FC<DatasetViewerModalProps> = ({
  isOpen,
  onClose,
  iterationIndex,
  totalIterations,
  testCaseName,
  datasetSummary,
}) => {
  const [filterQuery, setFilterQuery] = useState('');
  const [copied, setCopied] = useState(false);

  // Close on Escape key
  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  const parsedEntries = useMemo(() => {
    return parseDatasetSummary(datasetSummary);
  }, [datasetSummary]);

  const filteredEntries = useMemo(() => {
    if (!filterQuery.trim()) return parsedEntries;
    const q = filterQuery.toLowerCase();
    return parsedEntries.filter(
      (e) => e.key.toLowerCase().includes(q) || e.value.toLowerCase().includes(q)
    );
  }, [parsedEntries, filterQuery]);

  const handleCopyJson = async () => {
    if (!parsedEntries.length) return;
    const jsonObj = parsedEntries.reduce<Record<string, string>>((acc, curr) => {
      acc[curr.key] = curr.value;
      return acc;
    }, {});
    const res = await copyToClipboard(JSON.stringify(jsonObj, null, 2));
    if (res.success) {
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    }
  };

  if (!isOpen) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Dataset Variables Viewer"
      className="fixed inset-0 z-[90] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="relative w-full max-w-2xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col text-foreground max-h-[85vh]">
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 border-b border-border bg-[var(--surface-card)] shrink-0">
          <div className="flex items-center gap-3 min-w-0">
            <div className="p-2 bg-purple-500/15 text-purple-400 rounded-xl border border-purple-500/25 shrink-0">
              <Database className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h3 className="text-base font-bold text-foreground truncate">
                  {testCaseName ? `${testCaseName} — ` : ''}Iteration #{iterationIndex ?? 1}
                  {totalIterations ? ` / ${totalIterations}` : ''} Dataset
                </h3>
              </div>
              <p className="text-xs text-muted-foreground flex items-center gap-1.5 mt-0.5">
                <ShieldCheck className="w-3.5 h-3.5 text-emerald-400 shrink-0" />
                <span>Masked dataset variables applied to this execution snapshot</span>
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg transition-colors shrink-0"
            aria-label="Close dialog"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Search Bar if entries > 3 */}
        {parsedEntries.length > 3 && (
          <div className="px-5 py-2.5 border-b border-border bg-[var(--surface-card-muted)] shrink-0">
            <div className="relative">
              <Search className="w-4 h-4 text-muted-foreground absolute left-3 top-2.5 pointer-events-none" />
              <input
                type="text"
                placeholder="Filter variables by name or value..."
                value={filterQuery}
                onChange={(e) => setFilterQuery(e.target.value)}
                className="w-full pl-9 pr-3 py-1.5 text-xs bg-[var(--surface-card)] border border-border rounded-lg text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-purple-500 transition-colors"
              />
            </div>
          </div>
        )}

        {/* Content Body */}
        <div className="p-5 overflow-y-auto max-h-[55vh] space-y-4">
          {parsedEntries.length === 0 ? (
            <div className="text-center py-10 text-muted-foreground text-sm italic">
              No dataset variables recorded for this iteration.
            </div>
          ) : filteredEntries.length === 0 ? (
            <div className="text-center py-10 text-muted-foreground text-sm">
              No variables match &ldquo;{filterQuery}&rdquo;.
            </div>
          ) : (
            <div className="border border-border rounded-xl overflow-hidden bg-[var(--surface-card-muted)] shadow-sm">
              <table className="w-full border-collapse text-left text-xs">
                <thead>
                  <tr className="border-b border-border bg-[var(--surface-card)] text-muted-foreground uppercase tracking-wider text-[11px] font-semibold">
                    <th className="py-2.5 px-4 w-2/5">Variable / Field</th>
                    <th className="py-2.5 px-4">Applied Value</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border font-mono">
                  {filteredEntries.map((entry, idx) => (
                    <tr
                      key={`${entry.key}-${idx}`}
                      className="hover:bg-[var(--surface-card-muted)] transition-colors"
                    >
                      <td className="py-2.5 px-4 font-semibold text-purple-700 dark:text-purple-300 align-top break-all">
                        {entry.key}
                      </td>
                      <td className="py-2.5 px-4 align-top break-all">
                        {entry.isSensitive ? (
                          <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-bold bg-amber-500/10 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border border-amber-800/50">
                            <ShieldCheck className="w-3 h-3 text-amber-400" />
                            {entry.value}
                          </span>
                        ) : entry.value.includes('\n') ? (
                          <pre className="text-[11px] text-foreground whitespace-pre-wrap font-mono leading-relaxed bg-[var(--surface-card)] p-2 rounded border border-border">
                            {entry.value}
                          </pre>
                        ) : (
                          <span className="text-foreground">{entry.value}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-between px-5 py-3.5 border-t border-border bg-[var(--surface-card)] shrink-0">
          <div className="text-xs text-muted-foreground">
            {parsedEntries.length > 0 && (
              <span>
                Showing {filteredEntries.length} of {parsedEntries.length} field
                {parsedEntries.length === 1 ? '' : 's'}
              </span>
            )}
          </div>
          <div className="flex items-center gap-2.5">
            {parsedEntries.length > 0 && (
              <button
                type="button"
                onClick={handleCopyJson}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold text-foreground bg-surface-raised hover:bg-surface-raised rounded-lg border border-border transition-colors"
                title="Copy dataset as JSON to clipboard"
              >
                {copied ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-emerald-400" />
                    <span className="text-emerald-400">Copied!</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5 text-muted-foreground" />
                    <span>Copy JSON</span>
                  </>
                )}
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-1.5 text-xs font-semibold text-white bg-brand-600 hover:bg-brand-500 rounded-lg transition-colors shadow-sm"
            >
              Close
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
