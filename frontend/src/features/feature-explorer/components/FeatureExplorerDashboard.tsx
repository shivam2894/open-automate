import React, { useState } from 'react';
import {
  ArrowRight,
  BarChart2,
  BookOpen,
  Boxes,
  CalendarClock,
  CheckCircle2,
  Clock,
  Compass,
  Crosshair,
  FileSpreadsheet,
  FolderKanban,
  FolderPlus,
  FolderUp,
  GitBranch,
  GitMerge,
  KeyRound,
  Layers,
  LifeBuoy,
  MousePointerClick,
  PlayCircle,
  Radio,
  Repeat,
  Search,
  Settings,
  ShieldCheck,
  Sliders,
  Sparkles,
  Target,
  Users,
  Variable,
  Workflow,
  X,
} from 'lucide-react';
import {
  BlurText,
  CountUp,
  DotGrid,
  SpotlightCard,
} from '../../../components/reactbits';
import { ds } from '../../../styles/design-system';
import { FEATURE_CATEGORIES, GLOSSARY_TERMS } from '../catalog/categories';
import { filterAndSearchGuides } from '../search/searchGuides';
import { FeatureCategoryId, FeatureGuide, GlossaryTerm } from '../types';

interface FeatureExplorerDashboardProps {
  guides: FeatureGuide[];
  searchQuery: string;
  selectedCategory: FeatureCategoryId | 'ALL';
  onSearchChange: (q: string) => void;
  onCategoryChange: (cat: FeatureCategoryId | 'ALL') => void;
  onOpenGuide: (guideId: string) => void;
}

const SUGGESTED_QUESTIONS = [
  'How do I inspect a button?',
  'How do I record a test?',
  'How do I add an IF condition?',
  'Where can I see failed tests?',
];

const renderCategoryIcon = (name: string, className = 'w-4 h-4') => {
  switch (name) {
    case 'Compass':
      return <Compass className={className} />;
    case 'FolderKanban':
      return <FolderKanban className={className} />;
    case 'Crosshair':
      return <Crosshair className={className} />;
    case 'Workflow':
      return <Workflow className={className} />;
    case 'Layers':
      return <Layers className={className} />;
    case 'PlayCircle':
      return <PlayCircle className={className} />;
    default:
      return <BookOpen className={className} />;
  }
};

const renderGuideIcon = (name: FeatureGuide['iconName'], className = 'w-5 h-5') => {
  switch (name) {
    case 'Compass':
      return <Compass className={className} />;
    case 'FolderPlus':
      return <FolderPlus className={className} />;
    case 'Crosshair':
      return <Crosshair className={className} />;
    case 'Radio':
      return <Radio className={className} />;
    case 'Sliders':
      return <Sliders className={className} />;
    case 'GitBranch':
      return <GitBranch className={className} />;
    case 'BarChart2':
      return <BarChart2 className={className} />;
    case 'Target':
      return <Target className={className} />;
    case 'Settings':
      return <Settings className={className} />;
    case 'LifeBuoy':
      return <LifeBuoy className={className} />;
    case 'MousePointerClick':
      return <MousePointerClick className={className} />;
    case 'ShieldCheck':
      return <ShieldCheck className={className} />;
    case 'Variable':
      return <Variable className={className} />;
    case 'Repeat':
      return <Repeat className={className} />;
    case 'Boxes':
      return <Boxes className={className} />;
    case 'CheckCircle2':
      return <CheckCircle2 className={className} />;
    case 'CalendarClock':
      return <CalendarClock className={className} />;
    case 'FileSpreadsheet':
      return <FileSpreadsheet className={className} />;
    case 'FolderUp':
      return <FolderUp className={className} />;
    case 'GitMerge':
      return <GitMerge className={className} />;
    case 'KeyRound':
      return <KeyRound className={className} />;
    case 'Layers':
      return <Layers className={className} />;
    case 'Users':
      return <Users className={className} />;
    default:
      return <BookOpen className={className} />;
  }
};

export const FeatureExplorerDashboard: React.FC<FeatureExplorerDashboardProps> = ({
  guides,
  searchQuery,
  selectedCategory,
  onSearchChange,
  onCategoryChange,
  onOpenGuide,
}) => {
  const [selectedGlossary, setSelectedGlossary] = useState<GlossaryTerm | null>(null);
  const results = filterAndSearchGuides(guides, searchQuery, selectedCategory);
  const totalSteps = guides.reduce((sum, g) => sum + g.steps.length, 0);

  return (
    <div className="space-y-8 pb-10">
      {/* Welcome Hero */}
      <section
        aria-labelledby="feature-explorer-heading"
        className="relative overflow-hidden rounded-2xl border border-border/80 bg-[var(--surface-card)] p-6 sm:p-8 shadow-[0_24px_60px_-30px_var(--shadow-ink)]"
      >
        <DotGrid
          dotColor="rgba(148, 163, 184, 0.16)"
          glowColor="rgba(16, 185, 129, 0.14)"
          gap={26}
        />

        <div className="relative z-10 max-w-3xl space-y-5">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className={ds.badge.primary}>
              <Sparkles className="w-3.5 h-3.5" />
              <span>Interactive Learning Center</span>
            </span>
            <span className={ds.badge.tech}>
              <CountUp to={guides.length} /> guides · <CountUp to={totalSteps} /> visual steps
            </span>
          </div>

          <div className="space-y-2">
            <h1
              id="feature-explorer-heading"
              aria-label="Learn how to use OpenAutomate, one step at a time."
              className="text-2xl sm:text-3xl md:text-4xl font-bold tracking-tight text-foreground"
            >
              <BlurText text="Learn how to use OpenAutomate, one step at a time." />
            </h1>
            <p className="text-sm sm:text-base text-muted-foreground leading-relaxed max-w-2xl">
              Pick any feature below to see clear, plain-language instructions with highlighted previews of the real buttons and fields.
            </p>
          </div>

          {/* Search Bar */}
          <div className="space-y-2.5">
            <label htmlFor="feature-explorer-search" className="sr-only">
              What do you want to learn?
            </label>
            <div className="relative flex items-center">
              <Search className="w-4 h-4 text-muted-foreground absolute left-3.5 pointer-events-none" />
              <input
                id="feature-explorer-search"
                type="search"
                value={searchQuery}
                onChange={(e) => onSearchChange(e.target.value)}
                placeholder="What do you want to learn?"
                className={`${ds.input.search} pr-10 h-11 text-sm`}
              />
              {searchQuery && (
                <button
                  type="button"
                  onClick={() => onSearchChange('')}
                  aria-label="Clear search"
                  className="absolute right-2.5 p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-surface-raised focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
            </div>

            {/* Quick question chips & Browse All CTA */}
            <div className="flex flex-wrap items-center gap-2 pt-1">
              <button
                type="button"
                onClick={() => onOpenGuide('getting-started')}
                className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg bg-emerald-700 hover:bg-emerald-600 text-white text-xs font-semibold shadow-sm shadow-emerald-950/40 border border-emerald-500/40 transition-colors duration-150 active:scale-[0.98] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-400 focus-visible:ring-offset-2 focus-visible:ring-offset-surface"
              >
                <Compass className="w-3.5 h-3.5 text-emerald-100" />
                <span>Start First Guide</span>
                <ArrowRight className="w-3.5 h-3.5 text-emerald-100" />
              </button>

              <button
                type="button"
                onClick={() => {
                  onCategoryChange('ALL');
                  onSearchChange('');
                }}
                className={`${ds.button.secondary} !py-1.5 !px-3 !text-xs`}
              >
                Browse All Features
              </button>

              {SUGGESTED_QUESTIONS.map((q) => (
                <button
                  key={q}
                  type="button"
                  onClick={() => onSearchChange(q)}
                  className="px-2.5 py-1.5 rounded-full border border-border/70 bg-surface/60 hover:bg-surface-raised text-[11px] text-muted-foreground hover:text-foreground transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
                >
                  {q}
                </button>
              ))}
            </div>
          </div>
        </div>
      </section>

      {/* Categories */}
      <section aria-labelledby="categories-heading" className="space-y-3">
        <div className="flex items-center justify-between gap-2">
          <h2 id="categories-heading" className={ds.typography.h3}>
            Browse by Topic
          </h2>
          {selectedCategory !== 'ALL' && (
            <button
              type="button"
              onClick={() => onCategoryChange('ALL')}
              className="text-xs text-primary hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary rounded px-1"
            >
              Show all topics
            </button>
          )}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
          {FEATURE_CATEGORIES.map((cat) => {
            const count = guides.filter((g) => g.categoryId === cat.id).length;
            const isSelected = selectedCategory === cat.id;
            return (
              <button
                key={cat.id}
                type="button"
                aria-pressed={isSelected}
                onClick={() => onCategoryChange(isSelected ? 'ALL' : cat.id)}
                className={`text-left p-4 rounded-xl border transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary active:scale-[0.99] ${
                  isSelected
                    ? 'border-primary bg-primary/10 shadow-sm'
                    : 'border-border/70 bg-[var(--surface-card-muted)] hover:bg-[var(--surface-card)] hover:border-input-strong'
                }`}
              >
                <div className="flex items-center justify-between gap-2 mb-1.5">
                  <span className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg border text-xs font-semibold ${cat.accentClass}`}>
                    {renderCategoryIcon(cat.iconName)}
                    <span>{cat.name}</span>
                  </span>
                  <span className="text-[11px] font-mono text-muted-foreground">
                    {count} {count === 1 ? 'guide' : 'guides'}
                  </span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">
                  {cat.shortDescription}
                </p>
              </button>
            );
          })}
        </div>
      </section>

      {/* Feature Guides Grid */}
      <section aria-labelledby="guides-heading" className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 id="guides-heading" className={ds.typography.h3}>
            {selectedCategory === 'ALL'
              ? 'Available Guides'
              : FEATURE_CATEGORIES.find((c) => c.id === selectedCategory)?.name || 'Guides'}
          </h2>
          <span className="text-xs text-muted-foreground font-mono">
            Showing {results.length} of {guides.length} guides
          </span>
        </div>

        {results.length === 0 ? (
          <div className="p-8 rounded-2xl border border-dashed border-border text-center space-y-3 bg-[var(--surface-card-muted)]">
            <Search className="w-8 h-8 text-muted-foreground mx-auto" />
            <div className="space-y-1">
              <p className="text-sm font-semibold text-foreground">
                No guides matched &ldquo;{searchQuery}&rdquo;
              </p>
              <p className="text-xs text-muted-foreground">
                Try a simpler word like &ldquo;button&rdquo;, &ldquo;record&rdquo;, &ldquo;IF&rdquo;, or &ldquo;video&rdquo;, or browse all guides.
              </p>
            </div>
            <button
              type="button"
              onClick={() => {
                onSearchChange('');
                onCategoryChange('ALL');
              }}
              className={ds.button.primary}
            >
              Show All Guides
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {results.map(({ guide, matchedQuestion }) => {
              const cat = FEATURE_CATEGORIES.find((c) => c.id === guide.categoryId);
              return (
                <SpotlightCard
                  key={guide.id}
                  spotlightColor="rgba(16, 185, 129, 0.11)"
                  className="rounded-2xl border border-border/80 bg-[var(--surface-card)] hover:border-primary/50 transition-colors flex flex-col justify-between p-5 shadow-sm"
                >
                  <div className="space-y-3">
                    <div className="flex items-start justify-between gap-2">
                      <div className="w-10 h-10 rounded-xl bg-primary/10 border border-primary/25 text-primary flex items-center justify-center shrink-0">
                        {renderGuideIcon(guide.iconName)}
                      </div>
                      {cat && (
                        <span className={`px-2 py-0.5 rounded-full border text-[10px] font-medium ${cat.accentClass}`}>
                          {cat.name}
                        </span>
                      )}
                    </div>

                    <div className="space-y-1.5">
                      <h3 className="text-base font-bold text-foreground leading-snug">
                        {guide.title}
                      </h3>
                      <p className="text-xs text-muted-foreground leading-relaxed">
                        {guide.plainSummary}
                      </p>
                    </div>

                    {matchedQuestion && searchQuery.trim() && (
                      <div className="p-2 rounded-lg bg-primary/5 border border-primary/20 text-[11px] text-primary">
                        Answers: &ldquo;{matchedQuestion}&rdquo;
                      </div>
                    )}
                  </div>

                  <div className="pt-4 mt-4 border-t border-border/60 flex items-center justify-between gap-2">
                    <div className="flex items-center gap-3 text-[11px] text-muted-foreground font-mono">
                      <span className="inline-flex items-center gap-1">
                        <Clock className="w-3.5 h-3.5" />
                        {guide.estimatedMinutes} min
                      </span>
                      <span>{guide.steps.length} steps</span>
                    </div>

                    <button
                      type="button"
                      onClick={() => onOpenGuide(guide.id)}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 min-h-[36px] rounded-lg bg-primary-strong hover:bg-primary text-primary-foreground text-xs font-semibold transition-colors active:scale-[0.98] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                    >
                      <span>Learn how</span>
                      <ArrowRight className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </SpotlightCard>
              );
            })}
          </div>
        )}
      </section>

      {/* Plain-Language Glossary */}
      <section aria-labelledby="glossary-heading" className="p-5 rounded-2xl border border-border/80 bg-[var(--surface-card-muted)] space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 id="glossary-heading" className="text-sm font-bold text-foreground">
              Everyday Meanings of UI Terms
            </h2>
            <p className="text-xs text-muted-foreground">
              Click any term below for a plain-English explanation.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap gap-2">
          {GLOSSARY_TERMS.map((item) => {
            const active = selectedGlossary?.id === item.id;
            return (
              <button
                key={item.id}
                type="button"
                aria-expanded={active}
                onClick={() => setSelectedGlossary(active ? null : item)}
                className={`px-3 py-1.5 rounded-full border text-xs font-medium transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  active
                    ? 'border-primary bg-primary/15 text-primary'
                    : 'border-border bg-surface/80 text-foreground hover:border-input-strong'
                }`}
              >
                {item.term}
              </button>
            );
          })}
        </div>

        {selectedGlossary && (
          <div className="p-3.5 rounded-xl bg-[var(--surface-card)] border border-primary/30 text-xs space-y-2">
            <div className="flex items-center justify-between gap-2">
              <span className="font-bold text-foreground">{selectedGlossary.term}</span>
              {selectedGlossary.relatedGuideId && (
                <button
                  type="button"
                  onClick={() => onOpenGuide(selectedGlossary.relatedGuideId!)}
                  className="text-primary font-semibold hover:underline cursor-pointer"
                >
                  Open related guide →
                </button>
              )}
            </div>
            <p className="text-muted-foreground leading-relaxed">{selectedGlossary.plainExplanation}</p>
          </div>
        )}
      </section>
    </div>
  );
};
