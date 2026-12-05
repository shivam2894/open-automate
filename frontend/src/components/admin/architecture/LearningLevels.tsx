import React from 'react';
import { Compass, GitBranch, Code2 } from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import { SpotlightCard } from '../../reactbits';
import { GUIDE_SECTIONS, LEARNING_LEVELS, type LearningLevel } from '../../../data/architecture-guide';

interface LearningLevelsProps {
  selectedLevel: LearningLevel | 'all';
  onSelectLevel: (level: LearningLevel | 'all') => void;
}

const LEVEL_ICONS: Record<LearningLevel, React.ComponentType<{ className?: string }>> = {
  understand: Compass,
  explore: GitBranch,
  engineer: Code2,
};

const LEVEL_SPOTLIGHT: Record<LearningLevel, string> = {
  understand: 'rgba(16, 185, 129, 0.14)',
  explore: 'rgba(34, 211, 238, 0.14)',
  engineer: 'rgba(16, 185, 129, 0.12)',
};

export const LearningLevels: React.FC<LearningLevelsProps> = ({
  selectedLevel,
  onSelectLevel,
}) => {
  return (
    <section aria-labelledby="learning-levels-heading" className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className={ds.typography.categoryPreHeader}>Learning Progression</p>
          <h2 id="learning-levels-heading" className={`${ds.typography.h3} mt-0.5`}>
            Three Ways to Navigate the Platform
          </h2>
        </div>

        {selectedLevel !== 'all' && (
          <button
            type="button"
            onClick={() => onSelectLevel('all')}
            className={`${ds.button.ghost} focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary`}
          >
            Show all {GUIDE_SECTIONS.length} sections
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        {LEARNING_LEVELS.map((level) => {
          const Icon = LEVEL_ICONS[level.id];
          const isSelected = selectedLevel === level.id;

          return (
            <SpotlightCard
              key={level.id}
              spotlightColor={LEVEL_SPOTLIGHT[level.id]}
              className={`${ds.card.base} transition-colors ${
                isSelected ? 'border-primary/70 ring-1 ring-primary/30' : ''
              }`}
            >
              <TopCardHighlight />
              <button
                type="button"
                onClick={() => onSelectLevel(isSelected ? 'all' : level.id)}
                aria-pressed={isSelected}
                className="w-full h-full text-left p-5 flex flex-col justify-between gap-3 rounded-2xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                <div className="space-y-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <div className="p-2 rounded-xl bg-primary/10 border border-primary/25 text-primary">
                      <Icon className="w-4 h-4" aria-hidden="true" />
                    </div>
                    <span className={isSelected ? ds.badge.primary : ds.badge.tech}>
                      {isSelected ? 'Filtered' : level.subtitle}
                    </span>
                  </div>

                  <h3 className="text-base font-semibold text-foreground">{level.title}</h3>
                  <p className="text-xs text-muted-foreground leading-relaxed">
                    {level.description}
                  </p>
                </div>

                <div className="pt-2 border-t border-border/60 font-mono text-[11px] text-muted-foreground">
                  Audience: <span className="text-foreground/85">{level.audience}</span>
                </div>
              </button>
            </SpotlightCard>
          );
        })}
      </div>
    </section>
  );
};
