import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useExecutionStream, BUFFER_CAPACITY, INACTIVITY_WATCHDOG_MS } from '../hooks/useExecutionStream';
import { api } from '../api/client';
import { ExecutionResult } from '../types';

class MockWebSocket {
  url: string;
  onopen: (() => void) | null = null;
  onmessage: ((event: { data: string }) => void) | null = null;
  onerror: ((error: any) => void) | null = null;
  onclose: (() => void) | null = null;
  sentMessages: string[] = [];
  readyState: number = 0;

  constructor(url: string) {
    this.url = url;
    queueMicrotask(() => {
      this.readyState = 1;
      if (this.onopen) this.onopen();
    });
  }

  send(data: string) {
    this.sentMessages.push(data);
    if (data.startsWith('CONNECT')) {
      queueMicrotask(() => {
        if (this.readyState === 1 && this.onmessage) {
          this.onmessage({ data: 'CONNECTED\nversion:1.2\n\n\0' });
        }
      });
    }
  }

  close() {
    this.readyState = 3;
    if (this.onclose) this.onclose();
  }

  simulateMessage(body: any) {
    if (this.onmessage) {
      const payload =
        typeof body === 'string'
          ? body
          : `MESSAGE\ndestination:/topic/executions/exec_test\n\n${JSON.stringify(body)}\0`;
      this.onmessage({ data: payload });
    }
  }

  simulateReceipt(receiptId: string) {
    if (this.onmessage) {
      this.onmessage({ data: `RECEIPT\nreceipt-id:${receiptId}\n\n\0` });
    }
  }
}

describe('Phase 05 Domain 3: Browser Recovery & Bounded Delivery (useExecutionStream)', () => {
  let mockWsInstance: MockWebSocket | null = null;

  const initialExecution: ExecutionResult = {
    executionId: 'exec_test',
    projectId: 'proj_test',
    testCaseId: 'tc_1',
    testCaseName: 'Sample Test',
    status: 'RUNNING',
    durationMs: 1200,
    stepResults: [
      {
        stepId: 's1',
        stepIndex: 1,
        stepName: 'Open URL',
        action: 'OPEN_URL' as any,
        status: 'PASSED' as any,
        durationMs: 400,
      },
    ],
  };

  beforeEach(() => {
    vi.useFakeTimers();
    mockWsInstance = null;
    vi.spyOn(api, 'getExecution').mockResolvedValue(initialExecution);
    vi.spyOn(api, 'syncExecutionSteps').mockResolvedValue({
      steps: [
        {
          stepId: 's2',
          stepIndex: 2,
          stepName: 'Click Button',
          action: 'CLICK' as any,
          status: 'PASSED' as any,
          durationMs: 250,
        },
      ],
      from_sequence: 1,
      to_sequence: 2,
      has_more: false,
      latest_committed_sequence: 2,
    });
  });

  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  const customWsFactory = (url: string) => {
    mockWsInstance = new MockWebSocket(url);
    return mockWsInstance as unknown as WebSocket;
  };

  it('1. Connects with STOMP SUBSCRIBE and receipt barrier header', async () => {
    const { result } = renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    // Flush microtasks and WebSocket connect
    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    expect(result.current.execution).toBeDefined();
    expect(result.current.execution?.executionId).toBe('exec_test');
    expect(mockWsInstance).not.toBeNull();
    expect(
      mockWsInstance?.sentMessages.some(
        (m) => m.includes('SUBSCRIBE') && m.includes('receipt:sub-ready-exec_test')
      )
    ).toBe(true);
  });

  it('2. Sequence-gap detection: triggers backfill query when gap occurs', async () => {
    renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    // Simulate incoming step with stepIndex 5 (gap: lastProcessed was 1)
    await act(async () => {
      mockWsInstance?.simulateMessage({
        stepId: 's5',
        stepIndex: 5,
        stepName: 'Step 5',
        action: 'CLICK',
        status: 'PASSED',
        durationMs: 100,
      });
      await Promise.resolve();
    });

    expect(api.syncExecutionSteps).toHaveBeenCalledWith('proj_test', 'exec_test', 1, 100);
  });

  it('3. Missed final event: terminal status in heartbeat triggers sync and completion', async () => {
    let completedStatus: string | null = null;
    const { result } = renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
        onTerminalStatusReached: (st) => {
          completedStatus = st;
        },
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    // Heartbeat reports PASSED with latest_seq 10
    await act(async () => {
      mockWsInstance?.simulateMessage({
        type: 'HEARTBEAT',
        executionId: 'exec_test',
        latest_seq: 10,
        status: 'PASSED',
        updated_at: Date.now(),
      });
      for (let i = 0; i < 5; i++) {
        await Promise.resolve();
      }
    });

    expect(completedStatus).toBe('PASSED');
    expect(api.syncExecutionSteps).toHaveBeenCalled();
    expect(result.current.execution?.status).toBe('PASSED');
  });

  it('4. Background-tab resume: visibilitychange triggers instant state revalidation', async () => {
    renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    // Simulate tab hidden then visible
    Object.defineProperty(document, 'visibilityState', {
      value: 'visible',
      configurable: true,
    });

    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
      await Promise.resolve();
    });

    expect(api.syncExecutionSteps).toHaveBeenCalled();
  });

  it('5. Inactivity Watchdog: 10 seconds of silence triggers synchronization probe', async () => {
    renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    (api.syncExecutionSteps as any).mockClear();

    // Advance by 10s watchdog timeout
    await act(async () => {
      vi.advanceTimersByTime(INACTIVITY_WATCHDOG_MS + 100);
      await Promise.resolve();
    });

    expect(api.syncExecutionSteps).toHaveBeenCalled();
  });

  it('6. Buffer overflow: >= 500 events discards buffer and triggers full resync', async () => {
    const { result } = renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    (api.syncExecutionSteps as any).mockClear();

    // Send 501 events (exceeds BUFFER_CAPACITY of 500)
    await act(async () => {
      for (let i = 0; i <= BUFFER_CAPACITY; i++) {
        mockWsInstance?.simulateMessage({
          stepId: `step_${i}`,
          stepIndex: 1,
          action: 'CLICK',
          status: 'PASSED',
          durationMs: 10,
        });
      }
      await Promise.resolve();
    });

    expect(result.current.bufferOverflow).toBe(true);
    expect(api.syncExecutionSteps).toHaveBeenCalled();
  });

  it('7. Degraded transport: WebSocket close triggers fallback to polling', async () => {
    const { result } = renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    // Simulate WebSocket abruptly closing
    await act(async () => {
      mockWsInstance?.close();
      await Promise.resolve();
    });

    expect(result.current.isReconnecting).toBe(true);

    // Advance timer by degraded poll interval (3s)
    await act(async () => {
      vi.advanceTimersByTime(3500);
      await Promise.resolve();
    });

    expect((api.getExecution as any).mock.calls.length).toBeGreaterThanOrEqual(2);
  });

  it('8. Step-level PASSED/FAILED progress frames do NOT prematurely terminate overall execution', async () => {
    let completedStatus: string | null = null;
    const { result } = renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
        onTerminalStatusReached: (st) => {
          completedStatus = st;
        },
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    // Step 2 arrives as RUNNING (rev 1), then PASSED (rev 2)
    await act(async () => {
      mockWsInstance?.simulateMessage({
        type: 'STEP_PROGRESS',
        invocationId: 'inv-2',
        invocationRevision: 1,
        executionSeq: 2,
        stepIndex: 2,
        stepId: 's2',
        stepName: 'Step 2',
        action: 'CLICK',
        status: 'RUNNING',
        durationMs: 0,
      });
      mockWsInstance?.simulateMessage({
        type: 'STEP_PROGRESS',
        invocationId: 'inv-2',
        invocationRevision: 2,
        executionSeq: 2,
        stepIndex: 2,
        stepId: 's2',
        stepName: 'Step 2',
        action: 'CLICK',
        status: 'PASSED',
        durationMs: 42,
      });
      await Promise.resolve();
    });

    // Overall execution MUST still be RUNNING and callback MUST NOT have fired
    expect(completedStatus).toBeNull();
    expect(result.current.execution?.status).toBe('RUNNING');
    expect(result.current.execution?.stepResults.find((s) => s.invocationId === 'inv-2')?.status).toBe('PASSED');

    // Only explicit EXECUTION_COMPLETED frame finishes execution
    await act(async () => {
      mockWsInstance?.simulateMessage({
        type: 'EXECUTION_COMPLETED',
        executionId: 'exec_test',
        status: 'PASSED',
        durationMs: 142,
      });
      await Promise.resolve();
    });

    expect(completedStatus).toBe('PASSED');
    expect(result.current.execution?.status).toBe('PASSED');
  });

  it('9. Out-of-order stale invocation revision does not regress terminal status', async () => {
    const { result } = renderHook(() =>
      useExecutionStream({
        projectId: 'proj_test',
        executionId: 'exec_test',
        isOpen: true,
        webSocketFactory: customWsFactory,
      })
    );

    await act(async () => {
      await Promise.resolve();
      vi.advanceTimersByTime(50);
      await Promise.resolve();
    });

    await act(async () => {
      mockWsInstance?.simulateMessage({
        type: 'STEP_PROGRESS',
        invocationId: 'inv-2',
        invocationRevision: 2,
        executionSeq: 2,
        stepIndex: 2,
        stepId: 's2',
        stepName: 'Step 2',
        action: 'CLICK',
        status: 'PASSED',
        durationMs: 45,
      });
      // Late/stale rev 1 RUNNING frame arrives after rev 2 PASSED
      mockWsInstance?.simulateMessage({
        type: 'STEP_PROGRESS',
        invocationId: 'inv-2',
        invocationRevision: 1,
        executionSeq: 2,
        stepIndex: 2,
        stepId: 's2',
        stepName: 'Step 2',
        action: 'CLICK',
        status: 'RUNNING',
        durationMs: 0,
      });
      await Promise.resolve();
    });

    const step2 = result.current.execution?.stepResults.find((s) => s.invocationId === 'inv-2');
    expect(step2?.status).toBe('PASSED');
    expect(step2?.invocationRevision).toBe(2);
  });
});
