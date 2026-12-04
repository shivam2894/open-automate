import React from 'react';
import {
  Activity,
  ArrowRight,
  BookOpen,
  CheckCircle2,
  Clock,
  Compass,
  Container,
  Cpu,
  Database,
  GitCompare,
  Layers,
  Network,
  Shield,
  Sliders,
  Sparkles,
  Stethoscope,
  Wrench,
} from 'lucide-react';
import { ds } from '../../../styles/design-system';
import type {
  ContentStatus,
  GuideSection,
  GuideSectionIconId,
  LearningLevel,
} from '../../../data/architecture-guide';

interface GuideSectionCardProps {
  section: GuideSection;
  onOpenSection?: (sectionId: string) => void;
}

const SECTION_ICONS: Record<GuideSectionIconId, React.ComponentType<{ className?: string }>> = {
  compass: Compass,
  network: Network,
  layers: Layers,
  'git-compare': GitCompare,
  cpu: Cpu,
  database: Database,
  shield: Shield,
  sliders: Sliders,
  activity: Activity,
  container: Container,
  stethoscope: Stethoscope,
  'book-open': BookOpen,
  wrench: Wrench,
};

const LEVEL_LABELS: Record<LearningLevel, string> = {
  understand: 'Understand',
  explore: 'Explore',
  engineer: 'Engineer',
};

const STATUS_CONFIG: Record<
  ContentStatus,
  { label: string; badgeClass: string; Icon: React.ComponentType<{ className?: string }> }
> = {
  planned: {
    label: 'Planned',
    badgeClass: ds.badge.tech,
    Icon: Clock,
  },
  in_progress: {
    label: 'In Progress',
    badgeClass: ds.badge.warning,
    Icon: Sparkles,
  },
  available: {
    label: 'Available',
    badgeClass: ds.badge.success,
    Icon: CheckCircle2,
  },
};

export const GuideSectionCard: React.FC<GuideSectionCardProps> = ({
  section,
  onOpenSection,
}) => {
  const SectionIcon = SECTION_ICONS[section.icon];
  const statusInfo = STATUS_CONFIG[section.status];
  const StatusIcon = statusInfo.Icon;
  const isAvailable = section.status === 'available';

  return (
    <article
      aria-labelledby={`section-title-${section.id}`}
      className={`${ds.card.flat} p-5 flex flex-col justify-between gap-4 ${
        isAvailable ? 'border-primary/40' : ''
      }`}
    >
      <div className="space-y-3">
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="p-2 rounded-xl bg-surface-raised border border-border/80 text-cyan shrink-0">
              <SectionIcon className="w-4 h-4" aria-hidden="true" />
            </div>
            <span className="font-mono text-[11px] text-muted-foreground">
              {String(section.sortOrder).padStart(2, '0')}
            </span>
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
            <span className={ds.badge.cyan}>{LEVEL_LABELS[section.learningLevel]}</span>
            <span className={statusInfo.badgeClass}>
              <StatusIcon className="w-3 h-3" aria-hidden="true" />
              <span>{statusInfo.label}</span>
            </span>
          </div>
        </div>

        <div>
          <h3
            id={`section-title-${section.id}`}
            className="text-sm font-semibold text-foreground leading-snug"
          >
            {section.title}
          </h3>
          <p className="mt-1.5 text-xs text-muted-foreground leading-relaxed">
            {section.description}
          </p>
        </div>
      </div>

      <div className="space-y-3">
        {section.plannedCapabilities && section.plannedCapabilities.length > 0 && (
          <div className="pt-3 border-t border-border/60 flex flex-wrap gap-1.5">
            {section.plannedCapabilities.map((cap) => (
              <span
                key={cap}
                className="inline-flex items-center rounded-md border border-border/70 bg-background/70 px-2 py-0.5 font-mono text-[10.5px] text-muted-foreground"
              >
                {cap}
              </span>
            ))}
          </div>
        )}

        {isAvailable && onOpenSection && (
          <button
            type="button"
            onClick={() => onOpenSection(section.id)}
            className={`w-full ${ds.button.secondary}`}
          >
            <span>Open {section.title}</span>
            <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
          </button>
        )}
      </div>
    </article>
  );
};
