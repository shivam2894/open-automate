import React from 'react';
import { ds } from '../../../styles/design-system';
import type { GuideSection, LearningLevel } from '../../../data/architecture-guide';
import { GuideSectionCard } from './GuideSectionCard';

interface GuideSectionGridProps {
  sections: readonly GuideSection[];
  selectedLevel: LearningLevel | 'all';
  onOpenSection?: (sectionId: string) => void;
}

export const GuideSectionGrid: React.FC<GuideSectionGridProps> = ({
  sections,
  selectedLevel,
  onOpenSection,
}) => {
  const filteredSections =
    selectedLevel === 'all'
      ? sections
      : sections.filter((section) => section.learningLevel === selectedLevel);

  return (
    <section aria-labelledby="guide-sections-heading" className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className={ds.typography.categoryPreHeader}>Guide Architecture</p>
          <h2 id="guide-sections-heading" className={`${ds.typography.h3} mt-0.5`}>
            Knowledge Sections
          </h2>
        </div>
        <span className={ds.badge.tech}>
          Showing {filteredSections.length} of {sections.length} sections · Stage 2 Active
        </span>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
        {filteredSections.map((section) => (
          <GuideSectionCard
            key={section.id}
            section={section}
            onOpenSection={onOpenSection}
          />
        ))}
      </div>
    </section>
  );
};
