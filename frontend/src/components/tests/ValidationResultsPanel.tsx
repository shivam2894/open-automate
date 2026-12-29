import React from 'react';
import {
  CheckCircle2,
  AlertCircle,
  AlertTriangle,
  X,
  Target,
} from 'lucide-react';
import { TestCaseValidationResult, ValidationIssue } from '../../types';

interface ValidationResultsPanelProps {
  result: TestCaseValidationResult;
  onClose?: () => void;
  onSelectStep?: (stepIndex: number) => void;
  onSelectIssue?: (issue: ValidationIssue) => void;
}

export const ValidationResultsPanel: React.FC<ValidationResultsPanelProps> = ({
  result,
  onClose,
  onSelectStep,
  onSelectIssue,
}) => {
  return (
    <div
      className={`p-4 rounded-xl border animate-fadeIn ${
        result.valid
          ? 'bg-emerald-950/30 border-emerald-800/50 text-emerald-200'
          : 'bg-red-950/30 border-red-800/50 text-red-200'
      }`}
    >
      <div className="flex items-center justify-between pb-3 border-b border-white/10">
        <div className="flex items-center gap-2.5">
          {result.valid ? (
            <CheckCircle2 className="w-5 h-5 text-emerald-400 flex-shrink-0" />
          ) : (
            <AlertCircle className="w-5 h-5 text-red-400 flex-shrink-0" />
          )}
          <div>
            <h4 className="text-sm font-bold text-foreground">
              {result.valid ? 'Validation Passed' : 'Validation Issues Detected'}
            </h4>
            <p className="text-xs text-foreground/85">
              {result.valid
                ? 'All action parameters, step structures, and Object Repository references are valid.'
                : `${result.errorCount} error${result.errorCount === 1 ? '' : 's'} and ${
                    result.warningCount
                  } warning${result.warningCount === 1 ? '' : 's'} found.`}
            </p>
          </div>
        </div>

        {onClose && (
          <button
            onClick={onClose}
            className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-white/10 transition-colors"
            title="Dismiss validation report"
          >
            <X className="w-4 h-4" />
          </button>
        )}
      </div>

      {result.issues && result.issues.length > 0 && (
        <div className="mt-3 space-y-2 max-h-56 overflow-y-auto pr-1">
          {result.issues.map((issue: ValidationIssue, idx: number) => {
            const isError = issue.severity === 'ERROR';
            const isNavigable = Boolean(issue.authoredNodeId || issue.nodePath || issue.stepIndex);
            return (
              <div
                key={idx}
                onClick={() => {
                  if (onSelectIssue && isNavigable) {
                    onSelectIssue(issue);
                  } else if (issue.stepIndex && onSelectStep) {
                    onSelectStep(issue.stepIndex);
                  }
                }}
                className={`p-2.5 rounded-lg border text-xs flex items-start gap-2.5 transition-colors ${
                  isError
                    ? 'bg-red-900/30 border-red-700/50 text-red-100 hover:bg-red-900/50'
                    : 'bg-amber-900/30 border-amber-700/50 text-amber-100 hover:bg-amber-900/50'
                } ${isNavigable ? 'cursor-pointer' : ''}`}
                title={isNavigable ? 'Click to jump to this node' : undefined}
              >
                {isError ? (
                  <AlertCircle className="w-4 h-4 text-red-400 flex-shrink-0 mt-0.5" />
                ) : (
                  <AlertTriangle className="w-4 h-4 text-amber-400 flex-shrink-0 mt-0.5" />
                )}

                <div className="flex-1">
                  <div className="flex items-center gap-2 font-mono text-[11px] mb-0.5 flex-wrap">
                    {issue.stepIndex && (
                      <span className="px-1.5 py-0.5 rounded bg-black/40 font-bold">
                        Step #{issue.stepIndex}
                      </span>
                    )}
                    {issue.nodePath && (
                      <span className="px-1.5 py-0.5 rounded bg-card/85 text-foreground/85 border border-white/10">
                        {issue.nodePath}
                      </span>
                    )}
                    {issue.field && (
                      <span className="text-foreground/85 font-semibold">{issue.field}:</span>
                    )}
                  </div>
                  <p className="text-xs text-foreground/90">{issue.message}</p>
                </div>

                {isNavigable && (
                  <span className="text-[10px] text-muted-foreground flex items-center gap-1 self-center bg-black/30 px-2 py-0.5 rounded">
                    <Target className="w-3 h-3 text-muted-foreground" />
                    <span>Focus</span>
                  </span>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
