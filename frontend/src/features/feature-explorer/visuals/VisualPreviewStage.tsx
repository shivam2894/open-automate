import React from 'react';
import { GuideAnnotation, VisualPreviewId } from '../types';
import { RealScreenshotPreview } from './RealScreenshotPreview';

interface VisualPreviewStageProps {
  previewId: VisualPreviewId;
  highlightTargetId: string;
  callouts: GuideAnnotation[];
  altText: string;
}

export const VisualPreviewStage: React.FC<VisualPreviewStageProps> = ({
  previewId,
  highlightTargetId,
  callouts,
  altText,
}) => (
  <RealScreenshotPreview
    previewId={previewId}
    highlightTargetId={highlightTargetId}
    callouts={callouts}
    altText={altText}
  />
);
