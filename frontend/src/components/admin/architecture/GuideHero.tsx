import React, { useState } from 'react';
import { BookOpenCheck, Check, Copy, ExternalLink, GitCommitHorizontal } from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import { getRepoBlobBaseUrl, STAGE_0_BASELINE_SHA } from '../../../data/architecture-guide';

export const GuideHero: React.FC = () => {
  const [copiedSha, setCopiedSha] = useState(false);
  const shortSha = STAGE_0_BASELINE_SHA.slice(0, 7);
  const repoTreeUrl = `${getRepoBlobBaseUrl()}/${STAGE_0_BASELINE_SHA}/docs/architecture-guide/stage-0/STAGE-0-EXIT-REPORT.md`;

  const handleCopySha = async () => {
    try {
      await navigator.clipboard.writeText(STAGE_0_BASELINE_SHA);
      setCopiedSha(true);
      window.setTimeout(() => setCopiedSha(false), 1800);
    } catch {
      // Clipboard unavailable in restricted browser context
    }
  };

  return (
    <section
      aria-labelledby="architecture-guide-title"
      className={`${ds.card.base} p-6 sm:p-8 overflow-hidden`}
    >
      <TopCardHighlight />
      <div className="flex flex-col lg:flex-row lg:items-start lg:justify-between gap-6">
        <div className="space-y-3 max-w-3xl">
          <div className="flex flex-wrap items-center gap-2">
            <span className={ds.badge.primary}>
              <BookOpenCheck className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Stage 3 · Feature-to-Code Catalog</span>
            </span>
            <span className={ds.badge.cyan}>Dev Admin Engineering Reference</span>
          </div>

          <h1
            id="architecture-guide-title"
            className="text-2xl sm:text-3xl font-bold tracking-tight text-foreground"
          >
            OpenAutomate Architecture &amp; Engineering Guide
          </h1>

          <p className={ds.typography.bodyMuted}>
            An embedded technical knowledge base connecting OpenAutomate&apos;s system design,
            five product areas, Local and Grid execution lifecycles, 40-table database schema,
            security boundaries, and observability pipelines directly to verified repository source code.
          </p>
        </div>

        <aside
          aria-label="Stage 0 Baseline Metadata"
          className={`${ds.card.flat} p-4 lg:w-80 shrink-0 space-y-2.5`}
        >
          <div className="flex items-center justify-between gap-2">
            <span className={ds.typography.categoryPreHeader}>Pinned Baseline</span>
            <span className={ds.badge.success}>Stage 0 Verified</span>
          </div>

          <div className="flex items-center justify-between gap-2 rounded-lg border border-border/70 bg-background/70 px-3 py-2">
            <div className="flex items-center gap-2 min-w-0">
              <GitCommitHorizontal className="w-4 h-4 text-primary shrink-0" aria-hidden="true" />
              <span className="font-mono text-xs text-foreground truncate" title={STAGE_0_BASELINE_SHA}>
                {shortSha}
              </span>
            </div>
            <button
              type="button"
              onClick={handleCopySha}
              className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-[11px] font-mono text-muted-foreground hover:text-foreground hover:bg-surface-raised focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              aria-label="Copy Stage 0 baseline commit SHA"
            >
              {copiedSha ? (
                <>
                  <Check className="w-3 h-3 text-emerald-400" aria-hidden="true" />
                  <span>Copied</span>
                </>
              ) : (
                <>
                  <Copy className="w-3 h-3" aria-hidden="true" />
                  <span>Copy SHA</span>
                </>
              )}
            </button>
          </div>

          <a
            href={repoTreeUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 text-xs font-mono text-cyan hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary rounded"
          >
            <span>View Stage 0 Exit Report on GitHub</span>
            <ExternalLink className="w-3 h-3" aria-hidden="true" />
          </a>
        </aside>
      </div>
    </section>
  );
};
