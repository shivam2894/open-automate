import React from 'react';
import { AlertTriangle, RefreshCw, RotateCcw } from 'lucide-react';
import { ds } from '../../../styles/design-system';

interface ChunkErrorBoundaryProps {
  sectionLabel: string;
  children: React.ReactNode;
  onRetry?: () => void;
  onReloadPage?: () => void;
}

interface ChunkErrorBoundaryState {
  hasError: boolean;
  retryCount: number;
  errorMessage: string;
}

export class ChunkErrorBoundary extends React.Component<
  ChunkErrorBoundaryProps,
  ChunkErrorBoundaryState
> {
  constructor(props: ChunkErrorBoundaryProps) {
    super(props);
    this.state = {
      hasError: false,
      retryCount: 0,
      errorMessage: '',
    };
  }

  static getDerivedStateFromError(error: Error): Partial<ChunkErrorBoundaryState> {
    return {
      hasError: true,
      errorMessage: error?.message || 'Failed to load module chunk.',
    };
  }

  private handleRetry = () => {
    this.props.onRetry?.();
    this.setState((prev) => ({
      hasError: false,
      retryCount: prev.retryCount + 1,
      errorMessage: '',
    }));
  };

  private handleReload = () => {
    if (this.props.onReloadPage) {
      this.props.onReloadPage();
    } else {
      window.location.reload();
    }
  };

  render(): React.ReactNode {
    if (this.state.hasError) {
      return (
        <div
          role="alert"
          className={`${ds.card.flat} p-6 space-y-3 border-destructive/40 bg-destructive/5`}
        >
          <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
            <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" aria-hidden="true" />
            <span>Unable to load {this.props.sectionLabel}</span>
          </div>
          <p className="text-xs text-muted-foreground leading-relaxed">
            {this.state.errorMessage || 'A lazy-loaded chunk failed to load. Retry or reload the page to fetch the latest assets.'}
          </p>
          <div className="flex flex-wrap items-center gap-2 pt-1">
            <button
              type="button"
              onClick={this.handleRetry}
              className={`${ds.button.secondary} min-h-[38px] active:scale-[0.98] transition-transform duration-150`}
            >
              <RotateCcw className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Retry</span>
            </button>
            <button
              type="button"
              onClick={this.handleReload}
              className={`${ds.button.primary} min-h-[38px] active:scale-[0.98] transition-transform duration-150`}
            >
              <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Reload Page</span>
            </button>
          </div>
        </div>
      );
    }

    return <React.Fragment key={this.state.retryCount}>{this.props.children}</React.Fragment>;
  }
}
