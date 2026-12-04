import React, { useState } from 'react';
import { Check, Code2, Copy, ExternalLink, FileCode2 } from 'lucide-react';
import {
  buildDevVsCodeUrl,
  buildGitHubSourceUrl,
  formatSourceLocation,
  type SourceReference,
} from '../../../data/architecture-guide';

interface SourceRefListProps {
  refs: readonly SourceReference[];
  emptyMessage?: string;
}

export const SourceRefList: React.FC<SourceRefListProps> = ({
  refs,
  emptyMessage = 'No source references recorded.',
}) => {
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  if (refs.length === 0) {
    return <p className="text-xs text-muted-foreground">{emptyMessage}</p>;
  }

  const copyValue = async (key: string, value: string) => {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedKey(key);
      window.setTimeout(() => setCopiedKey(null), 1600);
    } catch {
      // Clipboard unavailable in restricted browser context
    }
  };

  return (
    <ul className="space-y-2">
      {refs.map((ref, idx) => {
        const githubUrl = buildGitHubSourceUrl(ref);
        const vscodeUrl = buildDevVsCodeUrl(ref);
        const locationLabel = formatSourceLocation(ref);
        const pathKey = `path-${idx}-${ref.path}`;
        const symbolKey = `sym-${idx}-${ref.symbol ?? ''}`;

        return (
          <li
            key={`${ref.path}-${ref.symbol ?? idx}`}
            className="rounded-lg border border-border/70 bg-background/70 p-2.5 space-y-1.5"
          >
            <div className="flex items-start justify-between gap-2">
              <div className="flex items-center gap-1.5 min-w-0">
                <FileCode2 className="w-3.5 h-3.5 text-cyan shrink-0" aria-hidden="true" />
                <span className="font-mono text-[11.5px] text-foreground break-all">
                  {locationLabel}
                </span>
              </div>
              <span className="shrink-0 rounded border border-border/70 bg-surface px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground uppercase">
                {ref.referenceType}
              </span>
            </div>

            {ref.symbol && (
              <div className="flex items-center gap-1.5 text-[11px] font-mono text-primary">
                <Code2 className="w-3 h-3 shrink-0" aria-hidden="true" />
                <span className="truncate">{ref.symbol}</span>
              </div>
            )}

            <div className="flex flex-wrap items-center gap-1.5 pt-1">
              <button
                type="button"
                onClick={() => copyValue(pathKey, ref.path)}
                className="inline-flex items-center gap-1 rounded border border-border/70 bg-surface/80 px-2 py-0.5 font-mono text-[10.5px] text-muted-foreground hover:text-foreground hover:border-input-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
                aria-label={`Copy path ${ref.path}`}
              >
                {copiedKey === pathKey ? (
                  <Check className="w-3 h-3 text-emerald-400" aria-hidden="true" />
                ) : (
                  <Copy className="w-3 h-3" aria-hidden="true" />
                )}
                <span>{copiedKey === pathKey ? 'Copied path' : 'Copy Path'}</span>
              </button>

              {ref.symbol && (
                <button
                  type="button"
                  onClick={() => copyValue(symbolKey, ref.symbol || '')}
                  className="inline-flex items-center gap-1 rounded border border-border/70 bg-surface/80 px-2 py-0.5 font-mono text-[10.5px] text-muted-foreground hover:text-foreground hover:border-input-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
                  aria-label={`Copy symbol ${ref.symbol}`}
                >
                  {copiedKey === symbolKey ? (
                    <Check className="w-3 h-3 text-emerald-400" aria-hidden="true" />
                  ) : (
                    <Copy className="w-3 h-3" aria-hidden="true" />
                  )}
                  <span>{copiedKey === symbolKey ? 'Copied symbol' : 'Copy Symbol'}</span>
                </button>
              )}

              {githubUrl && (
                <a
                  href={githubUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 rounded border border-cyan/30 bg-cyan/10 px-2 py-0.5 font-mono text-[10.5px] text-cyan hover:bg-cyan/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                >
                  <span>GitHub</span>
                  <ExternalLink className="w-3 h-3" aria-hidden="true" />
                </a>
              )}

              {vscodeUrl && (
                <a
                  href={vscodeUrl}
                  className="inline-flex items-center gap-1 rounded border border-primary/30 bg-primary/10 px-2 py-0.5 font-mono text-[10.5px] text-primary hover:bg-primary/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                >
                  <span>VS Code</span>
                </a>
              )}
            </div>
          </li>
        );
      })}
    </ul>
  );
};
