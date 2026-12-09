import { useState, useEffect, useRef, useCallback } from 'react';
import { api } from '../api/client';
import { getUserFriendlyError } from '../utils/errorHandler';
import { ExecutionResult, StepExecutionResult, ExecutionStepSyncResponse } from '../types';

export const BUFFER_CAPACITY = 500;
export const INACTIVITY_WATCHDOG_MS = 10_000;
export const DEGRADED_POLL_INTERVAL_MS = 800;

export interface ExecutionStreamOptions {
  projectId: string;
  executionId: string | null;
  isOpen: boolean;
  onTerminalStatusReached?: (status: string) => void;
  // Custom WebSocket factory for testing and custom transports
  webSocketFactory?: (url: string) => WebSocket;
}

export interface ExecutionStreamState {
  execution: ExecutionResult | null;
  setExecution: React.Dispatch<React.SetStateAction<ExecutionResult | null>>;
  isLoading: boolean;
  error: string | null;
  isReconnecting: boolean;
  bufferOverflow: boolean;
  syncCount: number;
  triggerSync: () => Promise<void>;
}

export function isTerminalStatus(status?: string): boolean {
  if (!status) return false;
  const s = status.toUpperCase();
  return s === 'PASSED' || s === 'FAILED' || s === 'ERROR' || s === 'CANCELLED';
}

export function getInvocationLifecycleRank(status?: string): number {
  if (!status) return 0;
  const s = status.toUpperCase();
  if (s === 'QUEUED' || s === 'PENDING') return 1;
  if (s === 'STARTED' || s === 'RUNNING') return 2;
  if (s === 'PASSED' || s === 'FAILED' || s === 'SKIPPED' || s === 'CANCELLED' || s === 'ERROR') return 3;
  return 0;
}

function getInvocationKey(s: Partial<StepExecutionResult>): string {
  if (s.invocationId) return s.invocationId;
  const seq = s.executionSeq ?? s.stepIndex ?? 0;
  const iter = s.dataIterationIndex ?? 1;
  return `${iter}:${seq}`;
}

function getInvocationSeq(s: Partial<StepExecutionResult>): number {
  return s.executionSeq ?? s.stepIndex ?? 0;
}

function shouldAdvanceInvocation(
  existing: StepExecutionResult | undefined,
  incoming: StepExecutionResult
): boolean {
  if (!existing) return true;
  const existingRev = existing.invocationRevision ?? 1;
  const incomingRev = incoming.invocationRevision ?? 1;
  if (incomingRev < existingRev) return false;
  const existingRank = getInvocationLifecycleRank(existing.status);
  const incomingRank = getInvocationLifecycleRank(incoming.status);
  if (incomingRank < existingRank) return false;
  if (incomingRev === existingRev && existingRank === 3 && incomingRank === 3) {
    return false;
  }
  return true;
}

export function useExecutionStream({
  projectId,
  executionId,
  isOpen,
  onTerminalStatusReached,
  webSocketFactory,
}: ExecutionStreamOptions): ExecutionStreamState {
  const [execution, setExecution] = useState<ExecutionResult | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [isReconnecting, setIsReconnecting] = useState(false);
  const [bufferOverflow, setBufferOverflow] = useState(false);
  const [syncCount, setSyncCount] = useState(0);

  // Internal mutable tracking refs
  const onTerminalStatusReachedRef = useRef(onTerminalStatusReached);
  onTerminalStatusReachedRef.current = onTerminalStatusReached;

  const lastProcessedSeqRef = useRef<number>(0);
  const arrivalBufferRef = useRef<any[]>([]);
  const isMountedRef = useRef(true);
  const watchdogTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const pollTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const wsRef = useRef<WebSocket | null>(null);
  const executionRef = useRef<ExecutionResult | null>(null);
  executionRef.current = execution;

  // Helper to merge invocation telemetry deduplicating by invocationId/sequence and advancing monotonically
  const mergeStepsIntoExecution = useCallback((newSteps: StepExecutionResult[], newStatus?: string) => {
    setExecution((prev) => {
      if (!prev) return prev;
      const existingSteps = prev.stepResults || [];
      const stepMap = new Map<string, StepExecutionResult>();
      existingSteps.forEach((s) => stepMap.set(getInvocationKey(s), s));
      newSteps.forEach((s) => {
        const key = getInvocationKey(s);
        const existing = stepMap.get(key);
        if (shouldAdvanceInvocation(existing, s)) {
          stepMap.set(key, existing ? { ...existing, ...s } : s);
        }
      });

      const mergedSteps = Array.from(stepMap.values()).sort(
        (a, b) => getInvocationSeq(a) - getInvocationSeq(b)
      );
      const maxSeq = mergedSteps.length > 0 ? Math.max(...mergedSteps.map((s) => getInvocationSeq(s))) : 0;
      lastProcessedSeqRef.current = Math.max(lastProcessedSeqRef.current, maxSeq);

      return {
        ...prev,
        status: (newStatus as any) || prev.status,
        stepResults: mergedSteps,
      };
    });
  }, []);

  // Authoritative step reconciliation query with bounded pagination
  const syncMissingSteps = useCallback(
    async (sinceSeq: number, terminalStatus?: string): Promise<void> => {
      if (!projectId || !executionId || !isMountedRef.current) return;
      try {
        let currentSince = sinceSeq;
        let hasMore = true;

        while (hasMore && isMountedRef.current) {
          const syncRes: ExecutionStepSyncResponse = await api.syncExecutionSteps(
            projectId,
            executionId,
            currentSince,
            100
          );

          if (syncRes.steps && syncRes.steps.length > 0) {
            mergeStepsIntoExecution(syncRes.steps, terminalStatus);
          }

          hasMore = syncRes.has_more;
          currentSince = syncRes.to_sequence;
          setSyncCount((c) => c + 1);

          if (syncRes.latest_committed_sequence > lastProcessedSeqRef.current) {
            lastProcessedSeqRef.current = syncRes.latest_committed_sequence;
          }
        }
        if (terminalStatus) {
          setExecution((prev) => (prev ? { ...prev, status: terminalStatus as any } : prev));
        }
      } catch (err: any) {
        console.warn('Sync failed:', err);
      }
    },
    [projectId, executionId, mergeStepsIntoExecution]
  );

  // Reset watchdog timer
  const resetWatchdog = useCallback(() => {
    if (watchdogTimerRef.current) {
      clearTimeout(watchdogTimerRef.current);
    }
    watchdogTimerRef.current = setTimeout(() => {
      if (executionRef.current && !isTerminalStatus(executionRef.current.status) && isMountedRef.current) {
        console.info('Inactivity watchdog triggered sync probe after 10s silence');
        syncMissingSteps(lastProcessedSeqRef.current);
        resetWatchdog();
      }
    }, INACTIVITY_WATCHDOG_MS);
  }, [syncMissingSteps]);

  // Process incoming live progress or step event
  const processIncomingEvent = useCallback(
    (event: any) => {
      resetWatchdog();

      // 1. Arrival buffer overflow check (Capacity 500)
      if (arrivalBufferRef.current.length >= BUFFER_CAPACITY) {
        console.warn('Arrival buffer exceeded capacity 500! Discarding buffer and resyncing');
        arrivalBufferRef.current = [];
        setBufferOverflow(true);
        syncMissingSteps(lastProcessedSeqRef.current);
        return;
      }

      arrivalBufferRef.current.push(event);

      // 2. Handle Heartbeat
      if (event.type === 'HEARTBEAT') {
        const latestSeq = event.latest_seq ?? 0;
        const status = event.status;

        if (status && isTerminalStatus(status)) {
          setExecution((prev) => (prev ? { ...prev, status: status as any } : prev));
          if (latestSeq > lastProcessedSeqRef.current) {
            syncMissingSteps(lastProcessedSeqRef.current, status);
          }
          if (onTerminalStatusReachedRef.current) {
            onTerminalStatusReachedRef.current(status);
          }
          return;
        }

        if (latestSeq > lastProcessedSeqRef.current) {
          syncMissingSteps(lastProcessedSeqRef.current);
        }
        return;
      }

      // 3. Handle Step/Invocation Progress Event
      // Must NOT terminate execution when an individual step/invocation transitions to PASSED/FAILED/ERROR!
      const isStepOrInvocationEvent =
        event.type === 'STEP_PROGRESS' ||
        event.invocationId !== undefined ||
        event.authoredNodeId !== undefined ||
        event.executionSeq !== undefined ||
        event.stepIndex !== undefined;

      if (isStepOrInvocationEvent) {
        const eventSeq = event.executionSeq ?? event.stepIndex ?? 0;
        if (eventSeq > lastProcessedSeqRef.current + 1) {
          console.info(`Sequence gap detected: eventSeq=${eventSeq}, lastProcessed=${lastProcessedSeqRef.current}`);
          syncMissingSteps(lastProcessedSeqRef.current);
        } else {
          mergeStepsIntoExecution([event]);
          lastProcessedSeqRef.current = Math.max(lastProcessedSeqRef.current, eventSeq);
        }
        return;
      }

      // 4. Handle Explicit Terminal Execution Completion Frame
      const isExplicitExecutionCompletion =
        event.type === 'EXECUTION_COMPLETED' ||
        (event.status !== undefined && isTerminalStatus(event.status));

      if (isExplicitExecutionCompletion && event.status && isTerminalStatus(event.status)) {
        setExecution((prev) =>
          prev
            ? {
                ...prev,
                status: event.status as any,
                durationMs: event.durationMs ?? prev.durationMs,
                errorMessage: event.errorMessage ?? prev.errorMessage,
                failedStepIndex: event.failedStepIndex ?? prev.failedStepIndex,
                failedInvocationId: event.failedInvocationId ?? prev.failedInvocationId,
              }
            : prev
        );
        syncMissingSteps(lastProcessedSeqRef.current, event.status);
        if (onTerminalStatusReachedRef.current) {
          onTerminalStatusReachedRef.current(event.status);
        }
      }
    },
    [mergeStepsIntoExecution, resetWatchdog, syncMissingSteps]
  );

  const processIncomingEventRef = useRef(processIncomingEvent);
  processIncomingEventRef.current = processIncomingEvent;

  const resetWatchdogRef = useRef(resetWatchdog);
  resetWatchdogRef.current = resetWatchdog;

  // Initial Fetch & Live Execution streaming/polling loop
  useEffect(() => {
    isMountedRef.current = true;
    if (!isOpen || !executionId) {
      setExecution(null);
      setError(null);
      setIsLoading(false);
      lastProcessedSeqRef.current = 0;
      arrivalBufferRef.current = [];
      return;
    }

    let isDisposed = false;
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null;
    let reconnectAttempts = 0;
    const MAX_WS_RECONNECT_ATTEMPTS = 3;

    const schedulePoll = (delayMs: number = DEGRADED_POLL_INTERVAL_MS) => {
      if (!isMountedRef.current || isDisposed) return;
      if (pollTimerRef.current) clearTimeout(pollTimerRef.current);

      pollTimerRef.current = setTimeout(async () => {
        if (!isMountedRef.current || isDisposed) return;
        try {
          const res = await api.getExecution(projectId, executionId);
          if (!isMountedRef.current || isDisposed) return;

          setExecution((prev) => {
            if (!prev) return res;
            const existingSteps = prev.stepResults || [];
            const newSteps = res.stepResults || [];
            const stepMap = new Map<string, StepExecutionResult>();
            existingSteps.forEach((s) => stepMap.set(getInvocationKey(s), s));
            newSteps.forEach((s) => {
              const key = getInvocationKey(s);
              const existing = stepMap.get(key);
              if (shouldAdvanceInvocation(existing, s)) {
                stepMap.set(key, existing ? { ...existing, ...s } : s);
              }
            });

            const mergedSteps = Array.from(stepMap.values()).sort(
              (a, b) => getInvocationSeq(a) - getInvocationSeq(b)
            );
            const maxSeq = mergedSteps.length > 0 ? Math.max(...mergedSteps.map((s) => getInvocationSeq(s))) : 0;
            lastProcessedSeqRef.current = Math.max(lastProcessedSeqRef.current, maxSeq);

            return {
              ...res,
              stepResults: mergedSteps,
            };
          });

          if (isTerminalStatus(res.status)) {
            setIsReconnecting(false);
            if (onTerminalStatusReachedRef.current) {
              onTerminalStatusReachedRef.current(res.status);
            }
            if (wsRef.current) {
              try {
                wsRef.current.close();
              } catch (e) {}
            }
            return;
          }

          // Continue polling while non-terminal
          schedulePoll(DEGRADED_POLL_INTERVAL_MS);
        } catch (err) {
          if (isMountedRef.current && !isDisposed) {
            schedulePoll(DEGRADED_POLL_INTERVAL_MS);
          }
        }
      }, delayMs);
    };

    const startStreaming = () => {
      try {
        const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
        const wsUrl = `${protocol}//${window.location.host}/ws/executions`;

        const ws = webSocketFactory ? webSocketFactory(wsUrl) : new WebSocket(wsUrl);
        wsRef.current = ws;

        ws.onopen = () => {
          if (!isMountedRef.current || isDisposed) return;
          // Send STOMP CONNECT first; wait for CONNECTED before sending SUBSCRIBE
          ws.send('CONNECT\naccept-version:1.1,1.2\nheart-beat:10000,10000\n\n\0');
          resetWatchdogRef.current();
        };

        ws.onmessage = (messageEvent) => {
          if (!isMountedRef.current || isDisposed) return;
          const data = messageEvent.data;
          if (typeof data === 'string') {
            if (data.startsWith('CONNECTED')) {
              reconnectAttempts = 0;
              setIsReconnecting(false);
              const receiptId = `sub-ready-${executionId}`;
              ws.send(
                `SUBSCRIBE\nid:sub-0\ndestination:/topic/executions/${executionId}\nreceipt:${receiptId}\n\n\0`
              );
              resetWatchdogRef.current();
              return;
            }
            if (data.startsWith('RECEIPT')) {
              return;
            }
            if (data.startsWith('ERROR')) {
              console.warn('STOMP subscription barrier error frame received:', data);
              return;
            }
            const bodyIdx = data.indexOf('\n\n');
            if (bodyIdx !== -1) {
              const body = data.substring(bodyIdx + 2).replace(/\0$/, '');
              try {
                const parsed = JSON.parse(body);
                processIncomingEventRef.current(parsed);
              } catch (e) {
                // not JSON body
              }
            }
          }
        };

        ws.onerror = () => {
          // WebSocket error - polling loop is already running
        };

        ws.onclose = () => {
          // WebSocket closed - activate degraded reconnection indicator & fallback polling continues
          if (!isDisposed && isMountedRef.current && (!executionRef.current || !isTerminalStatus(executionRef.current.status))) {
            setIsReconnecting(true);
            if (reconnectAttempts < MAX_WS_RECONNECT_ATTEMPTS) {
              const delay = 2000 * Math.pow(2, reconnectAttempts);
              reconnectAttempts += 1;
              if (reconnectTimer) clearTimeout(reconnectTimer);
              reconnectTimer = setTimeout(() => {
                if (!isDisposed && isMountedRef.current && (!executionRef.current || !isTerminalStatus(executionRef.current.status))) {
                  startStreaming();
                }
              }, delay);
            }
          }
        };
      } catch (e) {
        // WebSocket creation failed - polling loop is already running
      }
    };

    const initialFetch = async () => {
      setIsLoading(true);
      setError(null);
      try {
        const initialRes = await api.getExecution(projectId, executionId);
        if (isDisposed) return;
        setExecution(initialRes);
        const steps = initialRes.stepResults || [];
        const maxSeq = steps.length > 0 ? Math.max(...steps.map((s) => getInvocationSeq(s))) : 0;
        lastProcessedSeqRef.current = maxSeq;
        setIsLoading(false);

        // If execution already completed, stop
        if (isTerminalStatus(initialRes.status)) {
          if (onTerminalStatusReachedRef.current) {
            onTerminalStatusReachedRef.current(initialRes.status);
          }
          return;
        }

        // Start WebSocket streaming concurrently with polling
        startStreaming();
        schedulePoll(DEGRADED_POLL_INTERVAL_MS);
      } catch (err: any) {
        if (!isDisposed) {
          setError(getUserFriendlyError(err, 'Unable to load execution status. Retrying...', 'useExecutionStream.initialFetch'));
          setIsLoading(false);
          // Even on initial fetch error, attempt to poll in case the execution is being committed
          schedulePoll(DEGRADED_POLL_INTERVAL_MS);
        }
      }
    };

    initialFetch();

    return () => {
      isDisposed = true;
      isMountedRef.current = false;
      if (wsRef.current) {
        try {
          wsRef.current.close();
        } catch (e) {}
      }
      if (watchdogTimerRef.current) {
        clearTimeout(watchdogTimerRef.current);
      }
      if (pollTimerRef.current) {
        clearTimeout(pollTimerRef.current);
      }
      if (reconnectTimer) {
        clearTimeout(reconnectTimer);
      }
    };
  }, [isOpen, executionId, projectId, webSocketFactory]);

  // Page Visibility API listener: instant revalidation upon tab foreground
  useEffect(() => {
    const handleVisibilityChange = () => {
      if (document.visibilityState === 'visible' && isOpen && executionId && execution && !isTerminalStatus(execution.status)) {
        console.info('Tab returned to foreground: executing instant visibility revalidation sync');
        syncMissingSteps(lastProcessedSeqRef.current);
      }
    };

    document.addEventListener('visibilitychange', handleVisibilityChange);
    return () => {
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [isOpen, executionId, execution, syncMissingSteps]);

  const triggerSync = useCallback(async () => {
    await syncMissingSteps(lastProcessedSeqRef.current);
  }, [syncMissingSteps]);

  return {
    execution,
    setExecution,
    isLoading,
    error,
    isReconnecting,
    bufferOverflow,
    syncCount,
    triggerSync,
  };
}
