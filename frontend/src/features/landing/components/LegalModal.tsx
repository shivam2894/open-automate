import { useEffect } from 'react';
import { X } from 'lucide-react';

export type LegalDocType = 'terms' | 'privacy' | null;

interface LegalModalProps {
  doc: LegalDocType;
  onClose: () => void;
}

export function LegalModal({ doc, onClose }: LegalModalProps) {
  useEffect(() => {
    if (!doc) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [doc, onClose]);

  if (!doc) return null;

  const isTerms = doc === 'terms';

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-[#060A0C]/80 px-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="legal-modal-title"
      onClick={onClose}
    >
      <div
        className="w-full max-w-lg rounded-2xl border border-[#1F2D33] bg-[#131C20] p-6 sm:p-8 text-[#F3F7F6] shadow-2xl"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-4 border-b border-[#1F2D33] pb-4">
          <div>
            <p className="font-mono text-[11px] tracking-[0.14em] text-[#00D4B5] uppercase">
              OpenAutomate
            </p>
            <h2 id="legal-modal-title" className="mt-1 text-xl font-semibold tracking-tight">
              {isTerms ? 'Terms of Service' : 'Privacy Policy'}
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close dialog"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-[#1F2D33] text-[#8B9DA3] transition-colors hover:border-[#2C4048] hover:text-[#F3F7F6] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#10D67E]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="mt-5 space-y-4 text-sm leading-relaxed text-[#8B9DA3]">
          {isTerms ? (
            <>
              <p>
                OpenAutomate workspaces are provisioned exclusively for invited members managed by
                an organization administrator. Account sharing and unauthorized automated access are
                not permitted.
              </p>
              <p>
                Your team retains ownership of all recorded test journeys, reusable element
                libraries, datasets, and run evidence created within your workspace.
              </p>
              <p>
                Please ensure your team has permission to test any web applications targeted by
                Local Workspace, Team Grid, or Personal Agent runs.
              </p>
            </>
          ) : (
            <>
              <p>
                OpenAutomate is built to protect sensitive information during recording and test
                runs. Password fields are masked and never stored in plain text during playback
                capture.
              </p>
              <p>
                Screenshots, timelines, and diagnostic logs stay scoped to your organization&apos;s
                workspace and are visible only to authenticated workspace members with the right
                access level.
              </p>
              <p>
                When running through a Personal Agent, traffic stays on your local network or VPN
                and only summarized run evidence returns to the workspace.
              </p>
            </>
          )}
        </div>

        <div className="mt-6 flex justify-end border-t border-[#1F2D33] pt-4">
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg bg-[#10D67E] px-5 py-2 text-sm font-semibold text-[#071610] transition-colors hover:bg-[#14C878] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#10D67E] focus-visible:ring-offset-2 focus-visible:ring-offset-[#131C20]"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
}
