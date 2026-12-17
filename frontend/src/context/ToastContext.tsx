import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import { AlertCircle, AlertTriangle, CheckCircle2, Info, X } from 'lucide-react';

export type ToastSeverity = 'success' | 'error' | 'warning' | 'info';

export interface ToastOptions {
  id?: string;
  severity?: ToastSeverity;
  title?: string;
  message: string;
  durationMs?: number | null;
}

export interface ToastItem {
  id: string;
  severity: ToastSeverity;
  title?: string;
  message: string;
  durationMs: number | null;
  createdAt: number;
}

export interface ToastContextValue {
  toasts: readonly ToastItem[];
  showToast: (options: ToastOptions) => string;
  dismissToast: (id: string) => void;
  clearToasts: () => void;
  success: (message: string, title?: string, durationMs?: number | null) => string;
  error: (message: string, title?: string, durationMs?: number | null) => string;
  warning: (message: string, title?: string, durationMs?: number | null) => string;
  info: (message: string, title?: string, durationMs?: number | null) => string;
}

const MAX_VISIBLE_TOASTS = 4;
const DEFAULT_DURATIONS: Record<ToastSeverity, number> = {
  success: 5000,
  info: 5000,
  warning: 7000,
  error: 7000,
};

const ToastContext = createContext<ToastContextValue | undefined>(undefined);
const ToastProviderMountedContext = createContext<boolean>(false);

let toastSequence = 0;

function sanitizeToastText(raw: string, maxLength = 280): string {
  const firstLine = raw.split(/\r?\n/)[0]?.trim() ?? '';
  if (!firstLine) return 'Notification';
  return firstLine.length > maxLength ? `${firstLine.slice(0, maxLength - 3)}...` : firstLine;
}

const SEVERITY_STYLES: Record<
  ToastSeverity,
  {
    container: string;
    iconClass: string;
    label: string;
    Icon: React.ComponentType<{ className?: string }>;
  }
> = {
  success: {
    container: 'border-emerald-500/40 bg-card/95 text-card-foreground',
    iconClass: 'text-emerald-600 dark:text-emerald-400',
    label: 'Success',
    Icon: CheckCircle2,
  },
  error: {
    container: 'border-rose-500/45 bg-card/95 text-card-foreground',
    iconClass: 'text-rose-600 dark:text-rose-400',
    label: 'Error',
    Icon: AlertCircle,
  },
  warning: {
    container: 'border-amber-500/45 bg-card/95 text-card-foreground',
    iconClass: 'text-amber-600 dark:text-amber-400',
    label: 'Warning',
    Icon: AlertTriangle,
  },
  info: {
    container: 'border-cyan-500/40 bg-card/95 text-card-foreground',
    iconClass: 'text-cyan-600 dark:text-cyan-400',
    label: 'Info',
    Icon: Info,
  },
};

export const ToastProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const alreadyMounted = useContext(ToastProviderMountedContext);
  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const timersRef = useRef<Map<string, ReturnType<typeof setTimeout>>>(new Map());
  const remainingRef = useRef<Map<string, number>>(new Map());
  const startedAtRef = useRef<Map<string, number>>(new Map());

  const clearTimer = useCallback((id: string) => {
    const existing = timersRef.current.get(id);
    if (existing !== undefined) {
      clearTimeout(existing);
      timersRef.current.delete(id);
    }
  }, []);

  const dismissToast = useCallback(
    (id: string) => {
      clearTimer(id);
      remainingRef.current.delete(id);
      startedAtRef.current.delete(id);
      setToasts((prev) => prev.filter((item) => item.id !== id));
    },
    [clearTimer]
  );

  const scheduleTimer = useCallback(
    (id: string, durationMs: number | null) => {
      clearTimer(id);
      if (durationMs === null || durationMs <= 0) {
        remainingRef.current.delete(id);
        startedAtRef.current.delete(id);
        return;
      }
      remainingRef.current.set(id, durationMs);
      startedAtRef.current.set(id, Date.now());
      const timer = setTimeout(() => {
        timersRef.current.delete(id);
        remainingRef.current.delete(id);
        startedAtRef.current.delete(id);
        setToasts((prev) => prev.filter((item) => item.id !== id));
      }, durationMs);
      timersRef.current.set(id, timer);
    },
    [clearTimer]
  );

  const pauseTimer = useCallback(
    (id: string) => {
      const remaining = remainingRef.current.get(id);
      const startedAt = startedAtRef.current.get(id);
      if (remaining === undefined || startedAt === undefined) return;
      clearTimer(id);
      const elapsed = Date.now() - startedAt;
      remainingRef.current.set(id, Math.max(0, remaining - elapsed));
      startedAtRef.current.delete(id);
    },
    [clearTimer]
  );

  const resumeTimer = useCallback(
    (id: string) => {
      const remaining = remainingRef.current.get(id);
      if (remaining === undefined || timersRef.current.has(id)) return;
      if (remaining <= 0) {
        dismissToast(id);
        return;
      }
      scheduleTimer(id, remaining);
    },
    [dismissToast, scheduleTimer]
  );

  const clearToasts = useCallback(() => {
    timersRef.current.forEach((timer) => clearTimeout(timer));
    timersRef.current.clear();
    remainingRef.current.clear();
    startedAtRef.current.clear();
    setToasts([]);
  }, []);

  useEffect(() => {
    return () => {
      timersRef.current.forEach((timer) => clearTimeout(timer));
      timersRef.current.clear();
      remainingRef.current.clear();
      startedAtRef.current.clear();
    };
  }, []);

  const showToast = useCallback(
    (options: ToastOptions): string => {
      const severity: ToastSeverity = options.severity ?? 'info';
      const title = options.title ? sanitizeToastText(options.title, 100) : undefined;
      const message = sanitizeToastText(options.message);
      const durationMs =
        options.durationMs === undefined
          ? DEFAULT_DURATIONS[severity]
          : options.durationMs === 0
            ? null
            : options.durationMs;

      const generatedId = options.id ?? `toast-${++toastSequence}`;
      let activeId = generatedId;

      setToasts((prev) => {
        const duplicate = prev.find(
          (t) => t.severity === severity && t.title === title && t.message === message
        );
        if (duplicate) {
          activeId = duplicate.id;
          return prev.map((t) =>
            t.id === duplicate.id ? { ...t, durationMs, createdAt: Date.now() } : t
          );
        }

        const nextItem: ToastItem = {
          id: generatedId,
          severity,
          title,
          message,
          durationMs,
          createdAt: Date.now(),
        };

        const combined = [...prev.filter((t) => t.id !== generatedId), nextItem];
        if (combined.length > MAX_VISIBLE_TOASTS) {
          const overflowCount = combined.length - MAX_VISIBLE_TOASTS;
          const evicted = combined.slice(0, overflowCount);
          evicted.forEach((item) => {
            clearTimer(item.id);
            remainingRef.current.delete(item.id);
            startedAtRef.current.delete(item.id);
          });
          return combined.slice(overflowCount);
        }
        return combined;
      });

      scheduleTimer(activeId, durationMs);
      return activeId;
    },
    [clearTimer, scheduleTimer]
  );

  const value = useMemo<ToastContextValue>(
    () => ({
      toasts,
      showToast,
      dismissToast,
      clearToasts,
      success: (message, title, durationMs) =>
        showToast({ severity: 'success', title, message, durationMs }),
      error: (message, title, durationMs) =>
        showToast({ severity: 'error', title, message, durationMs }),
      warning: (message, title, durationMs) =>
        showToast({ severity: 'warning', title, message, durationMs }),
      info: (message, title, durationMs) =>
        showToast({ severity: 'info', title, message, durationMs }),
    }),
    [toasts, showToast, dismissToast, clearToasts]
  );

  if (alreadyMounted) {
    return <>{children}</>;
  }

  return (
    <ToastProviderMountedContext.Provider value={true}>
      <ToastContext.Provider value={value}>
        {children}
        {toasts.length > 0 && (
          <div
            data-testid="global-toast-region"
            className="fixed z-[60] bottom-4 right-4 left-4 sm:left-auto sm:w-full sm:max-w-sm flex flex-col gap-2.5 pointer-events-none"
          >
            {toasts.map((toast) => {
              const style = SEVERITY_STYLES[toast.severity];
              const Icon = style.Icon;
              const isUrgent = toast.severity === 'error' || toast.severity === 'warning';

              return (
                <div
                  key={toast.id}
                  role={isUrgent ? 'alert' : 'status'}
                  aria-live={isUrgent ? 'assertive' : 'polite'}
                  aria-atomic="true"
                  onMouseEnter={() => pauseTimer(toast.id)}
                  onMouseLeave={() => resumeTimer(toast.id)}
                  onFocus={() => pauseTimer(toast.id)}
                  onBlur={() => resumeTimer(toast.id)}
                  className={`pointer-events-auto flex items-start gap-3 rounded-xl border p-3.5 shadow-2xl backdrop-blur-md oa-toast-enter transition-[transform,opacity,background-color,border-color] duration-200 ease-[var(--ease-out)] motion-reduce:transition-none ${style.container}`}
                >
                  <Icon className={`w-4 h-4 shrink-0 mt-0.5 ${style.iconClass}`} aria-hidden="true" />
                  <div className="flex-1 min-w-0 text-left">
                    <div className="flex items-center gap-1.5">
                      <span className="sr-only">{style.label}: </span>
                      {toast.title && (
                        <p className="text-xs font-semibold text-foreground break-words">
                          {toast.title}
                        </p>
                      )}
                    </div>
                    <p className="text-xs text-muted-foreground leading-relaxed break-words">
                      {toast.message}
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => dismissToast(toast.id)}
                    aria-label="Dismiss notification"
                    className="shrink-0 min-h-[32px] min-w-[32px] -mt-1 -mr-1 inline-flex items-center justify-center rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors active:scale-[0.97] focus:outline-none focus:ring-2 focus:ring-primary/40 cursor-pointer"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              );
            })}
          </div>
        )}
      </ToastContext.Provider>
    </ToastProviderMountedContext.Provider>
  );
};

const NOOP_TOAST_VALUE: ToastContextValue = {
  toasts: [],
  showToast: () => '',
  dismissToast: () => {},
  clearToasts: () => {},
  success: () => '',
  error: () => '',
  warning: () => '',
  info: () => '',
};

export function useToast(): ToastContextValue {
  const context = useContext(ToastContext);
  return context ?? NOOP_TOAST_VALUE;
}
