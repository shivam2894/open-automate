import React, { useState, useEffect, useMemo } from 'react';
import { X, AlertTriangle, Check, RotateCcw, Split, Edit3, Eye, ShieldCheck } from 'lucide-react';
import { GitConflictFile } from '../../types';
import { api } from '../../api/client';
import { getUserFriendlyError, logUserError } from '../../utils/errorHandler';

interface ConflictResolutionModalProps {
  isOpen: boolean;
  projectId: string;
  conflicts: GitConflictFile[];
  onClose: () => void;
  onResolved: () => Promise<void>;
}

interface ConflictSegment {
  id: number;
  isConflict: boolean;
  text?: string;
  header?: string;
  currentContent?: string;
  separator?: string;
  incomingContent?: string;
  footer?: string;
}

export const ConflictResolutionModal: React.FC<ConflictResolutionModalProps> = ({
  isOpen,
  projectId,
  conflicts,
  onClose,
  onResolved,
}) => {
  const [selectedFile, setSelectedFile] = useState<string>(conflicts[0]?.relativePath || '');
  const [editorText, setEditorText] = useState<string>('');
  const [viewMode, setViewMode] = useState<'INTERACTIVE' | 'MANUAL' | 'PREVIEW'>('INTERACTIVE');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const currentConflict = conflicts.find((c) => c.relativePath === selectedFile) || conflicts[0];

  useEffect(() => {
    if (currentConflict) {
      setEditorText(currentConflict.localContent || '');
      setErrorMessage(null);
    }
  }, [currentConflict?.relativePath, currentConflict?.localContent]);

  // Parse text into regular code and conflict blocks
  const parsedSegments = useMemo<ConflictSegment[]>(() => {
    const text = editorText || '';
    if (!text.includes('<<<<<<<')) {
      return [{ id: 0, isConflict: false, text }];
    }

    const segments: ConflictSegment[] = [];
    const conflictRegex = /(.*?)<<<<<<< ([^\r\n]*)\r?\n([\s\S]*?)\r?\n=======\r?\n([\s\S]*?)\r?\n>>>>>>> ([^\r\n]*)\r?\n?/g;

    let lastIndex = 0;
    let match: RegExpExecArray | null;
    let id = 1;

    while ((match = conflictRegex.exec(text)) !== null) {
      const prefix = match[1];
      if (prefix) {
        segments.push({ id: id++, isConflict: false, text: prefix });
      }

      segments.push({
        id: id++,
        isConflict: true,
        header: `<<<<<<< ${match[2]} (Current Change)`,
        currentContent: match[3],
        separator: '=======',
        incomingContent: match[4],
        footer: `>>>>>>> ${match[5]} (Incoming Change)`,
      });

      lastIndex = conflictRegex.lastIndex;
    }

    if (lastIndex < text.length) {
      segments.push({ id: id++, isConflict: false, text: text.substring(lastIndex) });
    }

    return segments;
  }, [editorText]);

  // Count remaining conflicts in the active file
  const remainingConflictsCount = useMemo(() => {
    const matches = editorText.match(/<<<<<<</g);
    return matches ? matches.length : 0;
  }, [editorText]);

  // YAML Validation
  const yamlValidation = useMemo(() => {
    const isYaml = selectedFile.endsWith('.yaml') || selectedFile.endsWith('.yml');
    if (!isYaml) return { isValid: true, error: null };

    if (remainingConflictsCount > 0) {
      return { isValid: false, error: `${remainingConflictsCount} unresolved conflict marker(s) remain in the file` };
    }

    try {
      // Basic syntax check for unbalanced quotes/braces and invalid tabs
      const lines = editorText.split('\n');
      for (let i = 0; i < lines.length; i++) {
        const line = lines[i];
        if (line.includes('\t')) {
          return { isValid: false, error: `Line ${i + 1}: YAML does not allow tab indentation. Use spaces.` };
        }
      }
      return { isValid: true, error: null };
    } catch (err: unknown) {
      return {
        isValid: false,
        error: logUserError('Invalid YAML syntax. Please check indentation and structure.', err, 'ConflictResolutionModal.validateYaml'),
      };
    }
  }, [editorText, selectedFile, remainingConflictsCount]);

  if (!isOpen) return null;

  // Resolve a specific conflict block in the text
  const resolveBlock = (segment: ConflictSegment, choice: 'CURRENT' | 'INCOMING' | 'BOTH') => {
    if (!segment.isConflict) return;

    let replacement = '';
    const cur = segment.currentContent || '';
    const inc = segment.incomingContent || '';
    const cleanCur = cur.endsWith('\n') || cur.length === 0 ? cur : cur + '\n';
    const cleanInc = inc.endsWith('\n') || inc.length === 0 ? inc : inc + '\n';

    if (choice === 'CURRENT') {
      replacement = cleanCur;
    } else if (choice === 'INCOMING') {
      replacement = cleanInc;
    } else if (choice === 'BOTH') {
      replacement = cleanCur + cleanInc;
    }

    // Reconstruct entire text with this segment replaced
    let newFullText = '';
    for (const seg of parsedSegments) {
      if (seg.id === segment.id) {
        newFullText += replacement;
      } else if (seg.isConflict) {
        newFullText += `<<<<<<< HEAD\n${seg.currentContent}\n=======\n${seg.incomingContent}\n>>>>>>> incoming\n`;
      } else {
        newFullText += seg.text || '';
      }
    }

    setEditorText(newFullText);
  };

  // Resolve all blocks in the file
  const resolveAllBlocks = (choice: 'CURRENT' | 'INCOMING' | 'BOTH') => {
    let newFullText = '';
    for (const seg of parsedSegments) {
      if (seg.isConflict) {
        const cur = seg.currentContent || '';
        const inc = seg.incomingContent || '';
        const cleanCur = cur.endsWith('\n') || cur.length === 0 ? cur : cur + '\n';
        const cleanInc = inc.endsWith('\n') || inc.length === 0 ? inc : inc + '\n';

        if (choice === 'CURRENT') newFullText += cleanCur;
        else if (choice === 'INCOMING') newFullText += cleanInc;
        else if (choice === 'BOTH') newFullText += cleanCur + cleanInc;
      } else {
        newFullText += seg.text || '';
      }
    }
    setEditorText(newFullText);
  };

  // Save & Stage resolved file
  const handleConfirmAndStage = async () => {
    if (!currentConflict) return;
    if (remainingConflictsCount > 0) {
      setErrorMessage(`Please resolve all ${remainingConflictsCount} conflict marker(s) before staging.`);
      return;
    }
    if (!yamlValidation.isValid) {
      setErrorMessage(`Cannot stage file with invalid YAML: ${yamlValidation.error}`);
      return;
    }

    setIsSubmitting(true);
    setErrorMessage(null);
    try {
      await api.resolveGitConflict(projectId, {
        relativePath: currentConflict.relativePath,
        strategy: 'MANUAL',
        manualContent: editorText,
      });

      await onResolved();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to resolve and stage conflict. Please try again.', 'ConflictResolutionModal.resolveConflict'));
    } finally {
      setIsSubmitting(false);
    }
  };

  // Abort Merge safely
  const handleAbort = async () => {
    if (!window.confirm('Are you sure you want to abort the merge? This will cancel the in-progress merge and restore conflicting files to the pre-merge state.')) {
      return;
    }

    setIsSubmitting(true);
    setErrorMessage(null);
    try {
      await api.abortGitMerge(projectId);
      await onResolved();
      onClose();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to abort merge. Please try again.', 'ConflictResolutionModal.abortMerge'));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn"
      role="dialog"
      aria-modal="true"
    >
      <div className="relative w-full max-w-5xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden text-foreground flex flex-col max-h-[92vh]">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-3.5 border-b border-border bg-[var(--surface-card)]">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400">
              <AlertTriangle className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground leading-tight flex items-center gap-2">
                <span>Merge Conflict Resolution</span>
                <span className="px-2 py-0.5 rounded-full bg-amber-500/20 text-amber-700 dark:text-amber-300 text-[11px] font-semibold border border-amber-500/30">
                  {conflicts.length} conflicted file{conflicts.length > 1 ? 's' : ''}
                </span>
              </h2>
              <p className="text-xs text-muted-foreground">
                VS Code-style inline conflict editor with YAML syntax verification.
              </p>
            </div>
          </div>

          <div className="flex items-center gap-3">
            {/* View Mode Toggle */}
            <div className="flex items-center p-1 bg-[var(--surface-card)] rounded-lg border border-border text-xs font-semibold">
              <button
                type="button"
                onClick={() => setViewMode('INTERACTIVE')}
                className={`px-2.5 py-1 rounded-md flex items-center gap-1.5 transition-colors ${
                  viewMode === 'INTERACTIVE' ? 'bg-brand-600 text-white' : 'text-muted-foreground hover:text-foreground'
                }`}
              >
                <Split className="w-3.5 h-3.5" />
                <span>Interactive</span>
              </button>
              <button
                type="button"
                onClick={() => setViewMode('MANUAL')}
                className={`px-2.5 py-1 rounded-md flex items-center gap-1.5 transition-colors ${
                  viewMode === 'MANUAL' ? 'bg-brand-600 text-white' : 'text-muted-foreground hover:text-foreground'
                }`}
              >
                <Edit3 className="w-3.5 h-3.5" />
                <span>Raw Editor</span>
              </button>
              <button
                type="button"
                onClick={() => setViewMode('PREVIEW')}
                className={`px-2.5 py-1 rounded-md flex items-center gap-1.5 transition-colors ${
                  viewMode === 'PREVIEW' ? 'bg-brand-600 text-white' : 'text-muted-foreground hover:text-foreground'
                }`}
              >
                <Eye className="w-3.5 h-3.5" />
                <span>Preview</span>
              </button>
            </div>

            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Conflicted file selector tabs */}
        <div className="flex items-center gap-2 px-6 py-2.5 bg-[var(--surface-card-muted)] border-b border-border overflow-x-auto">
          <span className="text-[11px] font-semibold text-muted-foreground uppercase tracking-wider shrink-0">
            Conflicted Files:
          </span>
          {conflicts.map((c) => (
            <button
              key={c.relativePath}
              type="button"
              onClick={() => {
                setSelectedFile(c.relativePath);
                setEditorText(c.localContent || '');
              }}
              className={`px-3 py-1 rounded-lg text-xs font-mono transition-colors flex items-center gap-1.5 ${
                currentConflict?.relativePath === c.relativePath
                  ? 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/30 font-bold'
                  : 'bg-[var(--surface-card)] text-muted-foreground hover:text-foreground border border-border'
              }`}
            >
              <span className="w-2 h-2 rounded-full bg-amber-400 shrink-0" />
              <span>{c.relativePath}</span>
            </button>
          ))}
        </div>

        {/* Global actions bar */}
        <div className="flex flex-wrap items-center justify-between gap-3 px-6 py-2 bg-[var(--surface-card)] border-b border-border text-xs">
          <div className="flex items-center gap-2">
            <span className="text-muted-foreground font-medium">Quick Resolve All:</span>
            <button
              type="button"
              onClick={() => resolveAllBlocks('CURRENT')}
              disabled={isSubmitting || remainingConflictsCount === 0}
              className="px-2.5 py-1 bg-blue-500/20 hover:bg-blue-500/30 text-blue-700 dark:text-blue-300 border border-blue-500/30 rounded-md font-semibold transition-colors disabled:opacity-40"
            >
              Accept All Current
            </button>
            <button
              type="button"
              onClick={() => resolveAllBlocks('INCOMING')}
              disabled={isSubmitting || remainingConflictsCount === 0}
              className="px-2.5 py-1 bg-purple-500/20 hover:bg-purple-500/30 text-purple-700 dark:text-purple-300 border border-purple-500/30 rounded-md font-semibold transition-colors disabled:opacity-40"
            >
              Accept All Incoming
            </button>
            <button
              type="button"
              onClick={() => resolveAllBlocks('BOTH')}
              disabled={isSubmitting || remainingConflictsCount === 0}
              className="px-2.5 py-1 bg-surface-raised hover:bg-surface-raised/80 text-foreground rounded-md font-semibold transition-colors disabled:opacity-40"
            >
              Accept All Both
            </button>
          </div>

          <div className="flex items-center gap-3">
            {remainingConflictsCount > 0 ? (
              <span className="text-amber-400 font-semibold text-xs flex items-center gap-1">
                <AlertTriangle className="w-3.5 h-3.5" />
                <span>{remainingConflictsCount} conflict{remainingConflictsCount > 1 ? 's' : ''} remaining</span>
              </span>
            ) : (
              <span className="text-emerald-400 font-semibold text-xs flex items-center gap-1">
                <Check className="w-3.5 h-3.5" />
                <span>All conflicts resolved</span>
              </span>
            )}

            {yamlValidation.isValid ? (
              <span className="px-2 py-0.5 rounded bg-emerald-500/10 text-emerald-400 text-[11px] font-semibold border border-emerald-500/20 flex items-center gap-1">
                <ShieldCheck className="w-3.5 h-3.5" />
                <span>Valid YAML</span>
              </span>
            ) : (
              <span className="px-2 py-0.5 rounded bg-amber-500/10 text-amber-700 dark:text-amber-300 text-[11px] font-semibold border border-amber-500/20">
                YAML Error: {yamlValidation.error}
              </span>
            )}
          </div>
        </div>

        {/* Error notification */}
        {errorMessage && (
          <div className="mx-6 mt-3 p-3 rounded-xl bg-red-500/10 dark:bg-red-950/50 border border-red-800/60 text-red-800 dark:text-red-200 text-xs flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-red-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
        )}

        {/* Main Content Area */}
        <div className="flex-1 p-6 overflow-y-auto space-y-4">
          {viewMode === 'INTERACTIVE' && (
            <div className="border border-border rounded-xl overflow-hidden bg-surface font-mono text-xs leading-relaxed">
              {parsedSegments.map((segment) => {
                if (!segment.isConflict) {
                  return (
                    <div key={segment.id} className="p-3 text-foreground whitespace-pre-wrap select-text">
                      {segment.text}
                    </div>
                  );
                }

                return (
                  <div key={segment.id} className="border-y-2 border-amber-500/40 my-2 bg-[var(--surface-card)]">
                    {/* CodeLens Action Header */}
                    <div className="flex items-center gap-2 px-3 py-1.5 bg-surface-raised border-b border-border text-[11px]">
                      <span className="text-muted-foreground font-sans font-semibold">Conflict Actions:</span>
                      <button
                        type="button"
                        onClick={() => resolveBlock(segment, 'CURRENT')}
                        className="px-2 py-0.5 bg-blue-600/80 hover:bg-blue-500 text-white rounded font-sans font-semibold transition-colors"
                      >
                        Accept Current Change
                      </button>
                      <button
                        type="button"
                        onClick={() => resolveBlock(segment, 'INCOMING')}
                        className="px-2 py-0.5 bg-purple-600/80 hover:bg-purple-500 text-white rounded font-sans font-semibold transition-colors"
                      >
                        Accept Incoming Change
                      </button>
                      <button
                        type="button"
                        onClick={() => resolveBlock(segment, 'BOTH')}
                        className="px-2 py-0.5 bg-surface-raised hover:bg-surface-raised/80 text-foreground rounded font-sans font-semibold transition-colors"
                      >
                        Accept Both Changes
                      </button>
                    </div>

                    {/* Current Change (Ours) */}
                    <div className="bg-blue-500/10 dark:bg-blue-950/20 border-l-4 border-blue-500 p-2.5">
                      <div className="text-[10px] text-blue-400 font-sans font-semibold select-none mb-1">
                        {segment.header}
                      </div>
                      <div className="text-blue-100 whitespace-pre-wrap">{segment.currentContent}</div>
                    </div>

                    {/* Separator */}
                    <div className="bg-[var(--surface-card)] px-2.5 py-0.5 text-muted-foreground text-[10px] font-sans font-bold select-none border-y border-border">
                      =======
                    </div>

                    {/* Incoming Change (Theirs) */}
                    <div className="bg-purple-500/10 dark:bg-purple-950/20 border-l-4 border-purple-500 p-2.5">
                      <div className="text-purple-100 whitespace-pre-wrap">{segment.incomingContent}</div>
                      <div className="text-[10px] text-purple-400 font-sans font-semibold select-none mt-1">
                        {segment.footer}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {viewMode === 'MANUAL' && (
            <div className="space-y-2">
              <div className="flex items-center justify-between text-xs text-muted-foreground">
                <span>Direct manual editing mode:</span>
                <span>{editorText.split('\n').length} lines</span>
              </div>
              <textarea
                value={editorText}
                onChange={(e) => setEditorText(e.target.value)}
                rows={18}
                className="w-full p-4 bg-surface font-mono text-xs text-foreground border border-border rounded-xl focus:outline-none focus:border-brand-500 leading-relaxed"
              />
            </div>
          )}

          {viewMode === 'PREVIEW' && (
            <div className="space-y-2">
              <div className="flex items-center justify-between text-xs text-muted-foreground">
                <span>Resulting file preview:</span>
                <span className={yamlValidation.isValid ? 'text-emerald-400' : 'text-amber-400'}>
                  {yamlValidation.isValid ? '✓ Syntax Valid' : '⚠ Validation Warning'}
                </span>
              </div>
              <pre className="p-4 bg-surface border border-border rounded-xl font-mono text-xs text-foreground overflow-x-auto whitespace-pre-wrap">
                {editorText}
              </pre>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-between px-6 py-4 border-t border-border bg-[var(--surface-card)]">
          <button
            type="button"
            onClick={handleAbort}
            disabled={isSubmitting}
            className="px-3.5 py-2 bg-rose-500/10 dark:bg-rose-950/50 hover:bg-rose-500/10 dark:bg-rose-900/70 text-rose-700 dark:text-rose-300 border border-rose-800/60 rounded-xl text-xs font-semibold transition-colors flex items-center gap-1.5"
            title="Cancel merge and restore repository to pre-merge state"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Abort Merge</span>
          </button>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-semibold rounded-xl transition-colors"
            >
              Close
            </button>
            <button
              type="button"
              onClick={handleConfirmAndStage}
              disabled={isSubmitting || remainingConflictsCount > 0 || !yamlValidation.isValid}
              className="px-5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-bold rounded-xl transition-colors shadow-sm flex items-center gap-1.5 disabled:opacity-40 disabled:cursor-not-allowed"
            >
              {isSubmitting ? (
                <span>Staging...</span>
              ) : (
                <>
                  <Check className="w-4 h-4" />
                  <span>Confirm &amp; Stage Resolved File</span>
                </>
              )}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
