import React, { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { FEATURE_GUIDES } from '../features/feature-explorer/catalog/guides';
import { FeatureExplorerDashboard } from '../features/feature-explorer/components/FeatureExplorerDashboard';
import { GuideReaderView } from '../features/feature-explorer/components/GuideReaderView';
import { FeatureCategoryId, GuideLearningMode } from '../features/feature-explorer/types';

export const FeatureExplorerPage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const [searchQuery, setSearchQuery] = useState('');

  const activeGuideId = searchParams.get('guide');
  const rawCategory = searchParams.get('category') as FeatureCategoryId | null;
  const selectedCategory: FeatureCategoryId | 'ALL' = rawCategory || 'ALL';
  const modeParam = searchParams.get('mode');
  const mode: GuideLearningMode = modeParam === 'quick' ? 'quick' : 'learn';
  const rawStep = Number.parseInt(searchParams.get('step') || '1', 10);
  const stepIndex = Number.isFinite(rawStep) && rawStep >= 1 ? rawStep - 1 : 0;

  const activeGuide = activeGuideId
    ? FEATURE_GUIDES.find((g) => g.id === activeGuideId) || null
    : null;

  const updateParams = (updates: Record<string, string | null>) => {
    const next = new URLSearchParams(searchParams);
    for (const [key, val] of Object.entries(updates)) {
      if (val === null || val === '') {
        next.delete(key);
      } else {
        next.set(key, val);
      }
    }
    setSearchParams(next);
  };

  const handleOpenGuide = (guideId: string) => {
    updateParams({ guide: guideId, step: '1' });
  };

  const handleBackToDashboard = () => {
    updateParams({ guide: null, step: null, mode: null });
  };

  const handleStepChange = (idx: number) => {
    updateParams({ step: String(idx + 1) });
  };

  const handleModeChange = (nextMode: GuideLearningMode) => {
    updateParams({ mode: nextMode });
  };

  const handleCategoryChange = (cat: FeatureCategoryId | 'ALL') => {
    updateParams({ category: cat === 'ALL' ? null : cat });
  };

  useEffect(() => {
    if (!activeGuide || mode !== 'learn') return;
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT')) {
        return;
      }
      if (e.key === 'ArrowRight' && stepIndex < activeGuide.steps.length - 1) {
        e.preventDefault();
        handleStepChange(stepIndex + 1);
      } else if (e.key === 'ArrowLeft' && stepIndex > 0) {
        e.preventDefault();
        handleStepChange(stepIndex - 1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [activeGuide, mode, stepIndex]);

  return (
    <div className="max-w-[1440px] mx-auto px-4 sm:px-6 lg:px-8 py-6">
      {activeGuide ? (
        <GuideReaderView
          guide={activeGuide}
          allGuides={FEATURE_GUIDES}
          stepIndex={stepIndex}
          mode={mode}
          onBack={handleBackToDashboard}
          onStepChange={handleStepChange}
          onModeChange={handleModeChange}
          onOpenGuide={handleOpenGuide}
        />
      ) : (
        <FeatureExplorerDashboard
          guides={FEATURE_GUIDES}
          searchQuery={searchQuery}
          selectedCategory={selectedCategory}
          onSearchChange={setSearchQuery}
          onCategoryChange={handleCategoryChange}
          onOpenGuide={handleOpenGuide}
        />
      )}
    </div>
  );
};

export default FeatureExplorerPage;
