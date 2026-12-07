let activeAbortSignal: AbortSignal | undefined;

export function isAbortError(error: unknown): boolean {
  if (!error || typeof error !== 'object') return false;
  const err = error as { name?: string; code?: string };
  return err.name === 'AbortError' || err.code === 'ABORT_ERR';
}

export function getActiveAbortSignal(): AbortSignal | undefined {
  return activeAbortSignal;
}

export function withAbortSignal<T>(signal: AbortSignal, fn: () => T): T {
  const previous = activeAbortSignal;
  activeAbortSignal = signal;
  try {
    return fn();
  } finally {
    activeAbortSignal = previous;
  }
}
