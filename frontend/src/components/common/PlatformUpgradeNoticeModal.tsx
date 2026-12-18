import React, { useEffect, useState } from 'react';
import { Info, Sparkles, X } from 'lucide-react';

const NOTICE_STORAGE_PREFIX = 'oa_upgrade_notice_ack_locator_self_healing_v1_';

interface PlatformUpgradeNoticeModalProps {
  userId?: string | null;
}

export const PlatformUpgradeNoticeModal: React.FC<PlatformUpgradeNoticeModalProps> = ({
  userId,
}) => {
  const [isOpen, setIsOpen] = useState(false);

  useEffect(() => {
    if (!userId) {
      setIsOpen(false);
      return;
    }
    try {
      const ack = localStorage.getItem(`${NOTICE_STORAGE_PREFIX}${userId}`);
      setIsOpen(ack !== '1');
    } catch {
      setIsOpen(true);
    }
  }, [userId]);

  const handleAcknowledge = () => {
    if (userId) {
      try {
        localStorage.setItem(`${NOTICE_STORAGE_PREFIX}${userId}`, '1');
      } catch {
        // Ignore storage quota / privacy-mode errors
      }
    }
    setIsOpen(false);
  };

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') handleAcknowledge();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, userId]);

  if (!isOpen) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/55 backdrop-blur-[2px] p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="platform-upgrade-notice-title"
    >
      <div className="w-full max-w-lg rounded-xl border border-border bg-card text-card-foreground shadow-2xl overflow-hidden animate-in fade-in-0 zoom-in-95 duration-200 ease-[cubic-bezier(0.23,1,0.32,1)] motion-reduce:animate-none">
        <div className="flex items-center justify-between px-5 py-4 border-b border-border bg-muted/20">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-primary/15 text-primary flex items-center justify-center shrink-0">
              <Sparkles className="w-4 h-4" aria-hidden="true" />
            </div>
            <h2 id="platform-upgrade-notice-title" className="text-base font-semibold">
              Platform Upgrade Notice
            </h2>
          </div>
          <button
            type="button"
            onClick={handleAcknowledge}
            aria-label="Close upgrade notice"
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition-[background-color,color,transform] duration-150 active:scale-[0.97]"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-3.5 text-sm leading-relaxed text-foreground">
          <p>
            Welcome back! We have upgraded OpenAutomate&apos;s{' '}
            <strong>element detection engine</strong> and introduced{' '}
            <strong>Self-Healing locators</strong> so your automated tests stay reliable even when
            application pages change.
          </p>

          <div className="rounded-lg border border-amber-500/35 bg-amber-500/10 px-3.5 py-3 text-xs text-amber-800 dark:text-amber-200 flex items-start gap-2.5">
            <Info className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
            <span>
              Because the upgraded element format is not compatible with earlier workspaces,{' '}
              <strong>
                all previous projects, saved objects, and execution history have been cleared
              </strong>
              . Your user account and permissions remain intact.
            </span>
          </div>

          <p className="text-xs text-muted-foreground">
            We sincerely regret any inconvenience this may cause and appreciate your understanding as
            you create fresh projects on the upgraded platform.
          </p>
        </div>

        <div className="flex items-center justify-end px-5 py-3.5 border-t border-border bg-muted/20">
          <button
            type="button"
            onClick={handleAcknowledge}
            className="px-4 py-2 rounded-lg bg-primary hover:bg-primary/90 text-primary-foreground text-xs font-medium transition-[background-color,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)] active:scale-[0.97]"
          >
            I Understand, Continue
          </button>
        </div>
      </div>
    </div>
  );
};
