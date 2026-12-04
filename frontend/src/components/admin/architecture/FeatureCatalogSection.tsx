import React, { useMemo, useState } from 'react';
import {
  ArrowRight,
  CheckCircle2,
  FileCode2,
  FilterX,
  Layers,
  Search,
} from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import {
  ARCHITECTURE_COMPONENTS,
  ARCHITECTURE_RELATIONSHIPS,
  validateFeatureCatalogMetadata,
  type FeatureCatalogEntry,
  type FeatureCategory,
  type ProductArea,
  type Stage4SubSectionId,
} from '../../../data/architecture-guide';
import { FEATURE_CATALOG } from '../../../data/architecture-guide/featureCatalog';
import { FeatureDetailView } from './FeatureDetailView';

interface FeatureCatalogSectionProps {
  selectedFeatureId?: string | null;
  onSelectFeature?: (featureId: string | null) => void;
  onOpenArchitectureComponent: (componentId: string) => void;
  onOpenStage4?: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

function countFeatureSourceRefs(feature: FeatureCatalogEntry): number {
  const uniquePaths = new Set<string>();
  for (const node of feature.implementationTrace) {
    for (const r of node.sourceRefs) uniquePaths.add(`${r.path}:${r.symbol ?? ''}`);
  }
  const groups = [
    feature.frontendRefs?.pages,
    feature.frontendRefs?.components,
    feature.frontendRefs?.hooksAndClients,
    feature.backendRefs?.controllers,
    feature.backendRefs?.services,
    feature.backendRefs?.repositories,
    feature.executionLayerRefs?.coreClasses,
    feature.executionLayerRefs?.workerClasses,
    feature.extensionRefs?.modules,
    feature.configAndObservability?.sourceRefs,
  ];
  for (const g of groups) {
    if (!g) continue;
    for (const r of g) uniquePaths.add(`${r.path}:${r.symbol ?? ''}`);
  }
  return uniquePaths.size;
}

export const FeatureCatalogSection: React.FC<FeatureCatalogSectionProps> = ({
  selectedFeatureId: controlledFeatureId,
  onSelectFeature,
  onOpenArchitectureComponent,
  onOpenStage4,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<FeatureCategory | 'ALL'>('ALL');
  const [selectedArea, setSelectedArea] = useState<ProductArea | 'ALL'>('ALL');
  const [localFeatureId, setLocalFeatureId] = useState<string | null>(null);

  const isControlled = onSelectFeature !== undefined;
  const activeFeatureId = isControlled ? (controlledFeatureId ?? null) : localFeatureId;
  const selectFeature = (id: string | null) => {
    if (isControlled) {
      onSelectFeature(id);
    } else {
      setLocalFeatureId(id);
    }
  };

  const validation = useMemo(
    () =>
      validateFeatureCatalogMetadata(
        FEATURE_CATALOG,
        ARCHITECTURE_COMPONENTS,
        ARCHITECTURE_RELATIONSHIPS
      ),
    []
  );

  const availableCategories = useMemo(
    () => Array.from(new Set(FEATURE_CATALOG.map((f) => f.category))),
    []
  );

  const availableAreas = useMemo(
    () => Array.from(new Set(FEATURE_CATALOG.flatMap((f) => f.productAreas))),
    []
  );

  const componentNameMap = useMemo(
    () => new Map(ARCHITECTURE_COMPONENTS.map((c) => [c.id, c.displayName])),
    []
  );

  const filteredFeatures = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return FEATURE_CATALOG.filter((feature) => {
      if (selectedCategory !== 'ALL' && feature.category !== selectedCategory) return false;
      if (selectedArea !== 'ALL' && !feature.productAreas.includes(selectedArea)) return false;
      if (!q) return true;
      const traceText = feature.implementationTrace
        .map((n) => `${n.title} ${n.description}`)
        .join(' ')
        .toLowerCase();
      return (
        feature.name.toLowerCase().includes(q) ||
        feature.summary.toLowerCase().includes(q) ||
        feature.category.toLowerCase().includes(q) ||
        traceText.includes(q)
      );
    });
  }, [searchQuery, selectedCategory, selectedArea]);

  const selectedFeature = useMemo(
    () => FEATURE_CATALOG.find((f) => f.id === activeFeatureId) ?? null,
    [activeFeatureId]
  );

  const hasActiveFilters =
    searchQuery.trim().length > 0 || selectedCategory !== 'ALL' || selectedArea !== 'ALL';

  const handleClearFilters = () => {
    setSearchQuery('');
    setSelectedCategory('ALL');
    setSelectedArea('ALL');
  };

  if (selectedFeature) {
    return (
      <FeatureDetailView
        feature={selectedFeature}
        onBack={() => selectFeature(null)}
        onOpenArchitectureComponent={onOpenArchitectureComponent}
        onOpenStage4={onOpenStage4}
      />
    );
  }

  return (
    <section aria-labelledby="feature-catalog-heading" className="space-y-5">
      {/* Search & Filter Header */}
      <div className={`${ds.card.base} p-6 space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1.5 max-w-2xl">
            <p className={ds.typography.categoryPreHeader}>Section 03 · Feature-to-Code Catalog</p>
            <h2 id="feature-catalog-heading" className={ds.typography.h2}>
              Traceable Platform Features
            </h2>
            <p className={ds.typography.bodyMuted}>
              Explore verified OpenAutomate capabilities from user-facing UI entry points down to
              backend controllers, services, execution-core, workers, PostgreSQL tables, and tests.
            </p>
          </div>

          <div
            data-testid="feature-catalog-count"
            aria-live="polite"
            className="font-mono text-xs px-3 py-1.5 rounded-lg bg-surface-raised border border-border/70 text-foreground"
          >
            Showing <span className="text-primary font-semibold">{filteredFeatures.length}</span> of{' '}
            {FEATURE_CATALOG.length} features
          </div>
        </div>

        {/* Search Input */}
        <div className="flex flex-col sm:flex-row gap-3 pt-1">
          <div className="relative flex-1">
            <label htmlFor="feature-catalog-search" className="sr-only">
              Search features by name, description, or symbol
            </label>
            <Search
              className="w-4 h-4 text-muted-foreground absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none"
              aria-hidden="true"
            />
            <input
              id="feature-catalog-search"
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search features by name, description, or class..."
              className="w-full min-h-[44px] pl-10 pr-4 py-2 rounded-xl border border-border/80 bg-background/70 text-base sm:text-sm text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            />
          </div>

          {hasActiveFilters && (
            <button
              type="button"
              onClick={handleClearFilters}
              className={`${ds.button.secondary} min-h-[44px] shrink-0 active:scale-[0.98] transition-transform duration-150`}
            >
              <FilterX className="w-4 h-4" aria-hidden="true" />
              <span>Clear filters</span>
            </button>
          )}
        </div>

        {/* Category & Product Area Filters */}
        <div className="space-y-2.5 pt-2 border-t border-border/60">
          <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Filter by category">
            <span className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground mr-1">
              Category:
            </span>
            <button
              type="button"
              onClick={() => setSelectedCategory('ALL')}
              aria-pressed={selectedCategory === 'ALL'}
              className={`px-2.5 py-1 rounded-lg text-xs border transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                selectedCategory === 'ALL'
                  ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                  : 'border-border/70 bg-surface/60 text-muted-foreground hover:text-foreground'
              }`}
            >
              All
            </button>
            {availableCategories.map((cat) => (
              <button
                key={cat}
                type="button"
                onClick={() => setSelectedCategory(cat)}
                aria-pressed={selectedCategory === cat}
                className={`px-2.5 py-1 rounded-lg text-xs border transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  selectedCategory === cat
                    ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-surface/60 text-muted-foreground hover:text-foreground'
                }`}
              >
                {cat}
              </button>
            ))}
          </div>

          <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Filter by product area">
            <span className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground mr-1">
              Area:
            </span>
            <button
              type="button"
              onClick={() => setSelectedArea('ALL')}
              aria-pressed={selectedArea === 'ALL'}
              className={`px-2.5 py-1 rounded-lg text-xs font-mono border transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                selectedArea === 'ALL'
                  ? 'border-cyan/60 bg-cyan/15 text-cyan font-semibold'
                  : 'border-border/70 bg-surface/60 text-muted-foreground hover:text-foreground'
              }`}
            >
              all
            </button>
            {availableAreas.map((area) => (
              <button
                key={area}
                type="button"
                onClick={() => setSelectedArea(area)}
                aria-pressed={selectedArea === area}
                className={`px-2.5 py-1 rounded-lg text-xs font-mono border transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  selectedArea === area
                    ? 'border-cyan/60 bg-cyan/15 text-cyan font-semibold'
                    : 'border-border/70 bg-surface/60 text-muted-foreground hover:text-foreground'
                }`}
              >
                {area}
              </button>
            ))}
          </div>
        </div>
      </div>

      {!validation.valid && (
        <div
          role="alert"
          className="rounded-xl border border-destructive/40 bg-destructive/10 p-4 text-xs text-destructive"
        >
          Feature catalog validation failed: {validation.errors.join('; ')}
        </div>
      )}

      {/* Catalog Grid or Empty State */}
      {filteredFeatures.length === 0 ? (
        <div className={`${ds.card.flat} p-10 text-center space-y-3`}>
          <Layers className="w-8 h-8 text-muted-foreground mx-auto" aria-hidden="true" />
          <h3 className={ds.typography.h3}>No matching features found</h3>
          <p className={ds.typography.bodyMuted}>
            Try clearing your search query or switching category and product-area filters.
          </p>
          <button
            type="button"
            onClick={handleClearFilters}
            className={`${ds.button.primary} min-h-[40px] mx-auto`}
          >
            <FilterX className="w-4 h-4" aria-hidden="true" />
            <span>Clear filters</span>
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {filteredFeatures.map((feature) => {
            const refCount = countFeatureSourceRefs(feature);
            return (
              <article
                key={feature.id}
                className={`${ds.card.base} p-5 flex flex-col justify-between gap-4 hover:border-primary/40 transition-colors duration-150`}
              >
                <div className="space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className={ds.badge.cyan}>{feature.category}</span>
                    <span className={ds.badge.success}>
                      <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                      <span>{feature.evidenceStatus}</span>
                    </span>
                  </div>

                  <div>
                    <h3 className="text-base font-semibold text-foreground">{feature.name}</h3>
                    <p className="text-xs text-muted-foreground mt-1 leading-relaxed">
                      {feature.summary}
                    </p>
                  </div>

                  <div className="flex flex-wrap gap-1.5">
                    {feature.productAreas.map((area) => (
                      <span key={area} className={ds.badge.tech}>
                        {area}
                      </span>
                    ))}
                  </div>

                  <div className="flex flex-wrap items-center gap-3 text-[11px] font-mono text-muted-foreground pt-1">
                    <span>{feature.implementationTrace.length} trace layers</span>
                    <span>·</span>
                    <span>{feature.apis.length} APIs</span>
                    <span>·</span>
                    <span>{feature.testRefs.length} test suites</span>
                    <span>·</span>
                    <span className="inline-flex items-center gap-1 text-primary">
                      <FileCode2 className="w-3 h-3" aria-hidden="true" />
                      <span>{refCount} source refs</span>
                    </span>
                  </div>

                  {feature.relatedComponentIds.length > 0 && (
                    <p className="text-[11px] text-muted-foreground truncate">
                      Components:{' '}
                      {feature.relatedComponentIds
                        .map((id) => componentNameMap.get(id) ?? id)
                        .join(', ')}
                    </p>
                  )}
                </div>

                <div className="pt-2 border-t border-border/60 flex justify-end">
                  <button
                    type="button"
                    onClick={() => selectFeature(feature.id)}
                    className={`${ds.button.primary} min-h-[40px] active:scale-[0.98] transition-transform duration-150`}
                  >
                    <span>Explore Implementation</span>
                    <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
                  </button>
                </div>
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
};

export default FeatureCatalogSection;
