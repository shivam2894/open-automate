import React, { useState } from 'react';
import { Maximize2, X } from 'lucide-react';
import { GuideAnnotation, VisualPreviewId } from '../types';
import { PreviewFrame } from './VisualAnnotationPrimitives';
import { SCREENSHOT_PREVIEW_MANIFEST, TargetHighlight } from './screenshotManifest';

interface RealScreenshotPreviewProps {
  previewId: VisualPreviewId;
  highlightTargetId: string;
  callouts: GuideAnnotation[];
  altText: string;
}

/**
 * Renders an authentic screenshot of the real OpenAutomate UI component with
 * a step-specific highlight outline and numbered callout badge overlaid on the target area.
 */
export const RealScreenshotPreview: React.FC<RealScreenshotPreviewProps> = ({
  previewId,
  highlightTargetId,
  callouts,
  altText,
}) => {
  const [expanded, setExpanded] = useState(false);
  const config = SCREENSHOT_PREVIEW_MANIFEST[previewId];
  const primaryTarget: TargetHighlight = config.targets[highlightTargetId] || config.defaultBox;
  const imageSrc = primaryTarget.imageSrc ?? config.imageSrc;

  const highlightItems = React.useMemo(() => {
    const items: { targetId: string; box: TargetHighlight; number: number }[] = [];
    const seen = new Set<string>();
    for (const c of callouts) {
      const box = config.targets[c.targetId];
      if (box && !seen.has(c.targetId)) {
        seen.add(c.targetId);
        items.push({ targetId: c.targetId, box, number: c.number });
      }
    }
    if (items.length === 0) {
      const fallbackNum = callouts.find((c) => c.targetId === highlightTargetId)?.number ?? 1;
      items.push({ targetId: highlightTargetId, box: primaryTarget, number: fallbackNum });
    }
    return items;
  }, [callouts, config.targets, highlightTargetId, primaryTarget]);

  const renderAnnotatedImage = (isModal: boolean) => (
    <div className="relative w-full overflow-hidden rounded-xl border border-slate-800 bg-slate-950">
      <img
        src={imageSrc}
        alt={altText}
        loading={isModal ? 'eager' : 'lazy'}
        className="w-full h-auto block select-none"
      />
      {highlightItems.map(({ targetId, box, number }) => (
        <div
          key={targetId}
          data-preview-target={isModal ? undefined : targetId}
          data-highlighted={isModal ? undefined : 'true'}
          style={{
            top: `${box.top}%`,
            left: `${box.left}%`,
            width: `${box.width}%`,
            height: `${box.height}%`,
          }}
          className="absolute pointer-events-none rounded-lg ring-[3px] ring-emerald-400 bg-emerald-400/10 shadow-[0_0_24px_-2px_rgba(16,185,129,0.65)] transition-all duration-200"
        >
          <span
            aria-hidden="true"
            className="absolute -top-3 -right-3 w-6 h-6 rounded-full bg-emerald-500 text-slate-950 text-[11px] font-bold flex items-center justify-center shadow-lg border-2 border-slate-950"
          >
            {number}
          </span>
        </div>
      ))}
    </div>
  );

  return (
    <>
      <div className="space-y-2">
        <div className="flex justify-end">
          <button
            type="button"
            onClick={() => setExpanded(true)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-border/80 bg-slate-900/70 px-2.5 py-1 text-[11px] font-medium text-slate-300 hover:text-white hover:border-emerald-500/50 transition-colors cursor-pointer"
          >
            <Maximize2 className="w-3.5 h-3.5 text-emerald-400" />
            <span>Expand Screenshot</span>
          </button>
        </div>

        <PreviewFrame title={config.title} altText={altText} callouts={callouts}>
          {renderAnnotatedImage(false)}
        </PreviewFrame>
      </div>

      {expanded && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={`Expanded preview: ${config.title}`}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 backdrop-blur-sm p-4 sm:p-8"
          onClick={() => setExpanded(false)}
        >
          <div
            className="relative w-full max-w-6xl max-h-[92vh] overflow-auto rounded-2xl border border-slate-700 bg-slate-950 p-4 shadow-2xl space-y-3"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between gap-3 border-b border-slate-800 pb-2.5">
              <span className="text-sm font-semibold text-slate-100">{config.title}</span>
              <button
                type="button"
                onClick={() => setExpanded(false)}
                aria-label="Close expanded screenshot"
                className="inline-flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-900 px-2.5 py-1 text-xs text-slate-300 hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
                <span>Close</span>
              </button>
            </div>
            {renderAnnotatedImage(true)}
          </div>
        </div>
      )}
    </>
  );
};
