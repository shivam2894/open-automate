import React from 'react';

export interface RetryableLazyHandle<P> {
  Component: React.FC<P>;
  reset: () => void;
}

/**
 * Wraps React.lazy so ChunkErrorBoundary can genuinely retry a rejected
 * dynamic import by replacing the cached LazyExoticComponent with a fresh one.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function createRetryableLazy<T extends React.ComponentType<any>>(
  loader: () => Promise<{ default: T }>
): RetryableLazyHandle<React.ComponentProps<T>> {
  let LazyComponent = React.lazy(loader);

  const RetryableWrapper: React.FC<React.ComponentProps<T>> = (props) => {
    return React.createElement(LazyComponent, props);
  };

  return {
    Component: RetryableWrapper,
    reset: () => {
      LazyComponent = React.lazy(loader);
    },
  };
}
