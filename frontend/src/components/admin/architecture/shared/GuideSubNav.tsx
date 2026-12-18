import React from 'react';
import { Layers } from 'lucide-react';

export interface GuideSubNavItem {
  id: string;
  label: string;
  count?: number;
  Icon?: React.ComponentType<{ className?: string }>;
}

interface GuideSubNavProps {
  ariaLabel: string;
  items: readonly GuideSubNavItem[];
  activeId: string;
  onSelect: (id: string) => void;
}

/**
 * Unified subsection navigation bar visually distinct from top-level section navigation.
 * Uses a recessed card surface, subtle cyan active indicator, and clear topic label.
 */
export const GuideSubNav: React.FC<GuideSubNavProps> = ({
  ariaLabel,
  items,
  activeId,
  onSelect,
}) => {
  return (
    <div className="rounded-xl border border-border/60 bg-card/55 px-3.5 py-2.5">
      <div className="flex flex-wrap items-center gap-2">
        <span className="inline-flex items-center gap-1.5 pr-2 mr-1 border-r border-border/60 text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
          <Layers className="h-3.5 w-3.5 text-cyan-400" aria-hidden="true" />
          <span>Topics</span>
        </span>
        <nav aria-label={ariaLabel} className="flex flex-wrap gap-1.5">
          {items.map((item) => {
            const isActive = item.id === activeId;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelect(item.id)}
                aria-current={isActive ? 'page' : undefined}
                className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-400 cursor-pointer ${
                  isActive
                    ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-800 dark:text-cyan-200 font-semibold shadow-xs'
                    : 'border-transparent bg-transparent text-muted-foreground hover:border-border/80 hover:bg-muted/40 hover:text-foreground'
                }`}
              >
                <span>
                  {item.Icon ? <item.Icon className="inline h-3.5 w-3.5 mr-1 -mt-0.5" aria-hidden="true" /> : null}
                  {item.label}
                </span>
                {item.count !== undefined ? (
                  <span className="rounded-full bg-background/60 px-1.5 py-0.2 font-mono text-[10px] text-muted-foreground">
                    {item.count}
                  </span>
                ) : null}
              </button>
            );
          })}
        </nav>
      </div>
    </div>
  );
};
