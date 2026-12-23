import React, { useState } from 'react';
import { FileCode, Columns, AlignJustify } from 'lucide-react';
import { GitDiffEntry } from '../../types';

interface DiffViewerProps {
  diffEntry: GitDiffEntry;
}

export const DiffViewer: React.FC<DiffViewerProps> = ({ diffEntry }) => {
  const [viewStyle, setViewStyle] = useState<'UNIFIED' | 'SPLIT'>('UNIFIED');
  const patchLines = (diffEntry.patchDiff || '').split('\n');

  const getChangeBadge = (type: GitDiffEntry['changeType']) => {
    switch (type) {
      case 'ADD':
        return <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30">ADDED</span>;
      case 'DELETE':
        return <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30">DELETED</span>;
      case 'RENAME':
        return <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/30">RENAMED</span>;
      default:
        return <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-blue-500/20 text-blue-700 dark:text-blue-300 border border-blue-500/30">MODIFIED</span>;
    }
  };

  const oldLines = (diffEntry.oldContent || '').split('\n');
  const newLines = (diffEntry.newContent || '').split('\n');
  const hasContentForSplit = diffEntry.oldContent !== undefined || diffEntry.newContent !== undefined;

  return (
    <div className="border border-border rounded-xl overflow-hidden bg-[var(--surface-card)] text-xs shadow-md">
      {/* File Diff Header */}
      <div className="px-4 py-2 bg-[var(--surface-card)] border-b border-border flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <FileCode className="w-4 h-4 text-brand-400 shrink-0" />
          <span className="font-mono text-foreground font-semibold truncate">
            {diffEntry.relativePath}
          </span>
          {diffEntry.oldPath && diffEntry.oldPath !== diffEntry.relativePath && (
            <span className="text-muted-foreground text-[11px] font-mono">
              (from {diffEntry.oldPath})
            </span>
          )}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {hasContentForSplit && (
            <div className="flex items-center p-0.5 bg-[var(--surface-card)] rounded-lg border border-border text-[11px]">
              <button
                type="button"
                onClick={() => setViewStyle('UNIFIED')}
                className={`px-2 py-0.5 rounded flex items-center gap-1 transition-colors ${
                  viewStyle === 'UNIFIED' ? 'bg-brand-600 text-white' : 'text-muted-foreground hover:text-foreground'
                }`}
                title="Unified Diff View"
              >
                <AlignJustify className="w-3 h-3" />
                <span>Unified</span>
              </button>
              <button
                type="button"
                onClick={() => setViewStyle('SPLIT')}
                className={`px-2 py-0.5 rounded flex items-center gap-1 transition-colors ${
                  viewStyle === 'SPLIT' ? 'bg-brand-600 text-white' : 'text-muted-foreground hover:text-foreground'
                }`}
                title="Side-by-Side Split View"
              >
                <Columns className="w-3 h-3" />
                <span>Split</span>
              </button>
            </div>
          )}
          {getChangeBadge(diffEntry.changeType)}
        </div>
      </div>

      {/* Side-by-Side (Split) View */}
      {viewStyle === 'SPLIT' && hasContentForSplit ? (
        <div className="grid grid-cols-2 divide-x divide-border font-mono text-[11px] leading-5 bg-surface/70 select-text overflow-x-auto">
          {/* Left: Original / Old */}
          <div className="p-2 space-y-0.5">
            <div className="text-[10px] text-muted-foreground uppercase tracking-wider font-sans font-semibold pb-1 border-b border-border mb-1">
              Base / Original
            </div>
            {oldLines.length === 0 || (oldLines.length === 1 && oldLines[0] === '') ? (
              <div className="text-muted-foreground italic py-2">Empty file</div>
            ) : (
              oldLines.map((line, idx) => (
                <div key={idx} className="flex items-start text-muted-foreground hover:bg-[var(--surface-card-muted)] px-1 rounded">
                  <span className="w-7 text-right pr-2 text-muted-foreground select-none text-[10px]">{idx + 1}</span>
                  <span className="whitespace-pre overflow-x-hidden text-ellipsis">{line}</span>
                </div>
              ))
            )}
          </div>

          {/* Right: Modified / New */}
          <div className="p-2 space-y-0.5">
            <div className="text-[10px] text-muted-foreground uppercase tracking-wider font-sans font-semibold pb-1 border-b border-border mb-1">
              Modified / Current
            </div>
            {newLines.length === 0 || (newLines.length === 1 && newLines[0] === '') ? (
              <div className="text-muted-foreground italic py-2">Empty file</div>
            ) : (
              newLines.map((line, idx) => (
                <div key={idx} className="flex items-start text-foreground hover:bg-[var(--surface-card-muted)] px-1 rounded">
                  <span className="w-7 text-right pr-2 text-muted-foreground select-none text-[10px]">{idx + 1}</span>
                  <span className="whitespace-pre overflow-x-hidden text-ellipsis">{line}</span>
                </div>
              ))
            )}
          </div>
        </div>
      ) : (
        /* Unified Diff Content */
        <div className="font-mono text-[11px] leading-5 overflow-x-auto p-2 bg-surface/70 select-text">
          {patchLines.length === 0 || (patchLines.length === 1 && patchLines[0] === '') ? (
            <div className="py-6 text-center text-muted-foreground italic">
              No line changes recorded for this file
            </div>
          ) : (
            patchLines.map((line, idx) => {
              const isAdd = line.startsWith('+') && !line.startsWith('+++');
              const isDel = line.startsWith('-') && !line.startsWith('---');
              const isHeader = line.startsWith('@@') || line.startsWith('diff --git') || line.startsWith('index ');

              let lineStyle = 'text-foreground';
              let bgStyle = 'hover:bg-surface-raised/70';

              if (isAdd) {
                lineStyle = 'text-emerald-700 dark:text-emerald-300';
                bgStyle = 'bg-emerald-500/10 dark:bg-emerald-950/30 hover:bg-emerald-500/10 dark:bg-emerald-900/40 text-emerald-700 dark:text-emerald-300 border-l-2 border-emerald-500 pl-1';
              } else if (isDel) {
                lineStyle = 'text-rose-700 dark:text-rose-300';
                bgStyle = 'bg-rose-500/10 dark:bg-rose-950/30 hover:bg-rose-500/10 dark:bg-rose-900/40 text-rose-700 dark:text-rose-300 border-l-2 border-rose-500 pl-1';
              } else if (isHeader) {
                lineStyle = 'text-indigo-400 font-bold';
                bgStyle = 'bg-indigo-500/10 dark:bg-indigo-950/20 text-indigo-700 dark:text-indigo-300 py-0.5';
              }

              return (
                <div
                  key={idx}
                  className={`flex items-start px-2 py-0.5 transition-colors whitespace-pre font-mono ${bgStyle}`}
                >
                  <span className="w-8 select-none text-muted-foreground text-right pr-3 shrink-0 font-mono text-[10px]">
                    {idx + 1}
                  </span>
                  <span className={`${lineStyle} flex-1 overflow-x-hidden text-ellipsis`}>
                    {line}
                  </span>
                </div>
              );
            })
          )}
        </div>
      )}
    </div>
  );
};
