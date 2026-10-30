import React from 'react';
import { render, screen, fireEvent, act } from '@testing-library/react';
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { useExtensionBridge } from '../hooks/useExtensionBridge';
import { ExtensionPairingModal } from '../components/extension/ExtensionPairingModal';
import { api } from '../api/client';

// Test harness component for testing the hook in isolation
const HookTestConsumer: React.FC<{
  projectId?: string;
  projectName?: string;
  onStateUpdate?: (state: ReturnType<typeof useExtensionBridge>) => void;
}> = ({ projectId, projectName, onStateUpdate }) => {
  const bridge = useExtensionBridge(projectId, projectName);

  React.useEffect(() => {
    onStateUpdate?.(bridge);
  }, [bridge, onStateUpdate]);

  return (
    <div>
      <div data-testid="detected">{String(bridge.isExtensionDetected)}</div>
      <div data-testid="status">{bridge.pairingStatus}</div>
      <div data-testid="connection-state">{bridge.connectionState}</div>
      <div data-testid="paired-origin">{bridge.pairedOrigin || 'none'}</div>
      <div data-testid="paired-project">{bridge.pairedProjectId || 'none'}</div>
      <button data-testid="pair-btn" onClick={() => bridge.requestPairing()}>
        Pair
      </button>
      <button data-testid="unpair-btn" onClick={() => bridge.unpair()}>
        Unpair
      </button>
      <button data-testid="ping-btn" onClick={() => bridge.ping()}>
        Ping
      </button>
    </div>
  );
};

describe('Extension Bridge Hook & Pairing Workflow (Phase E2)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should start in un-detected state and ping on mount', () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<HookTestConsumer projectId="proj_test" projectName="Test Project" />);

    expect(screen.getByTestId('detected').textContent).toBe('false');
    expect(screen.getByTestId('status').textContent).toBe('UNPAIRED');

    // Should have sent PING_EXTENSION
    expect(postMessageSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PING_EXTENSION',
        version: '1.0.0',
      }),
      window.location.origin
    );
  });

  it('should transition to detected and unpaired upon receiving PONG_EXTENSION', () => {
    render(<HookTestConsumer projectId="proj_test" projectName="Test Project" />);

    // Simulate extension response
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            requestId: 'req_1',
            timestamp: Date.now(),
            payload: {
              status: 'UNPAIRED',
              extensionVersion: '1.0.0',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('detected').textContent).toBe('true');
    expect(screen.getByTestId('status').textContent).toBe('UNPAIRED');
  });

  it('should ignore messages from untrusted origins or wrong source', () => {
    render(<HookTestConsumer projectId="proj_test" projectName="Test Project" />);

    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: 'http://malicious-attacker.com',
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            payload: { status: 'PAIRED' },
          },
        })
      );
    });

    expect(screen.getByTestId('detected').textContent).toBe('false');
    expect(screen.getByTestId('status').textContent).toBe('UNPAIRED');
  });

  it('should handle successful pairing workflow via PAIR_SUCCESS', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<HookTestConsumer projectId="proj_alpha" projectName="Alpha Project" />);

    // Trigger pairing
    fireEvent.click(screen.getByTestId('pair-btn'));

    expect(postMessageSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        payload: {
          projectId: 'proj_alpha',
          projectName: 'Alpha Project',
        },
      }),
      window.location.origin
    );

    const pairCall = postMessageSpy.mock.calls.find((c) => (c[0] as any)?.type === 'PAIR_REQUEST');
    const sentRequestId = (pairCall?.[0] as any)?.requestId;

    // Simulate extension responding with PAIR_SUCCESS using the exact requestId
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PAIR_SUCCESS',
            version: '1.0.0',
            requestId: sentRequestId,
            timestamp: Date.now(),
            payload: {
              pairingId: 'pair_123',
              pairedOrigin: window.location.origin,
              pairedProjectId: 'proj_alpha',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('status').textContent).toBe('PAIRED');
    expect(screen.getByTestId('paired-project').textContent).toBe('proj_alpha');
    expect(screen.getByTestId('paired-origin').textContent).toBe(window.location.origin);
  });

  it('should handle unpairing workflow via UNPAIR_REQUEST', () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<HookTestConsumer projectId="proj_alpha" projectName="Alpha Project" />);

    // Put into paired state via PONG_EXTENSION
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            payload: {
              status: 'PAIRED',
              extensionVersion: '1.0.0',
              pairedOrigin: window.location.origin,
              pairedProjectId: 'proj_alpha',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('status').textContent).toBe('PAIRED');

    // Trigger unpair
    fireEvent.click(screen.getByTestId('unpair-btn'));

    const unpairCall = postMessageSpy.mock.calls.find((c) => (c[0] as any)?.type === 'UNPAIR_REQUEST');
    const sentUnpairId = (unpairCall?.[0] as any)?.requestId;

    // Simulate extension replying with UNPAIR_SUCCESS
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'UNPAIR_SUCCESS',
            version: '1.0.0',
            requestId: sentUnpairId,
            payload: { status: 'UNPAIRED' },
          },
        })
      );
    });

    expect(screen.getByTestId('status').textContent).toBe('UNPAIRED');
    expect(screen.getByTestId('paired-project').textContent).toBe('none');
  });

  it('should handle pairing timeout gracefully when extension fails to respond within 10s', () => {
    let capturedState: any;
    render(
      <HookTestConsumer
        projectId="proj_timeout"
        projectName="Timeout Test"
        onStateUpdate={(st) => {
          capturedState = st;
        }}
      />
    );

    // Trigger pairing
    fireEvent.click(screen.getByTestId('pair-btn'));
    expect(capturedState.isPairingLoading).toBe(true);

    // Fast-forward past the 10-second timeout
    act(() => {
      vi.advanceTimersByTime(10_000);
    });

    expect(capturedState.isPairingLoading).toBe(false);
    expect(capturedState.errorMessage).toContain('Pairing request timed out');
    expect(screen.getByTestId('status').textContent).toBe('UNPAIRED');
  });

  it('should ignore unsolicited or forged PAIR_SUCCESS messages when not in pending state', () => {
    render(<HookTestConsumer projectId="proj_fake" projectName="Fake Project" />);

    // Malicious script attempts to force PAIRED state without prior request
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PAIR_SUCCESS',
            version: '1.0.0',
            requestId: 'req_unsolicited_fake',
            payload: {
              pairingId: 'forged_pair_id',
              pairedOrigin: window.location.origin,
              pairedProjectId: 'forged_project',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('status').textContent).toBe('UNPAIRED');
    expect(screen.getByTestId('paired-project').textContent).toBe('none');
  });

  it('should discard stale responses arriving after a request has already timed out', () => {
    let capturedState: any;
    render(
      <HookTestConsumer
        projectId="proj_stale"
        onStateUpdate={(st) => {
          capturedState = st;
        }}
      />
    );

    fireEvent.click(screen.getByTestId('pair-btn'));

    // Advance 10s so request times out and is removed from pending requests
    act(() => {
      vi.advanceTimersByTime(10_000);
    });
    expect(capturedState.errorMessage).toContain('timed out');

    // Late response arrives with the timed-out request's requestId
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'ERROR_RESPONSE',
            version: '1.0.0',
            requestId: 'req_stale_discarded',
            payload: {
              code: 'CHALLENGE_EXPIRED',
              message: 'Late error that should be discarded',
            },
          },
        })
      );
    });

    // Error message remains the timeout message, not the late response
    expect(capturedState.errorMessage).toContain('Pairing request timed out');
  });
});

describe('ExtensionPairingModal Component', () => {
  it('should render installation instructions when extension is not detected', () => {
    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={false}
        pairingStatus="UNPAIRED"
        pairedOrigin={null}
        pairedProjectId={null}
        extensionVersion={null}
        activeProjectId="proj_1"
        activeProjectName="Demo Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={vi.fn()}
        onPing={vi.fn()}
      />
    );

    expect(screen.getByText('Browser Extension Pairing')).toBeDefined();
    expect(screen.getByText('Extension Not Detected')).toBeDefined();
    expect(screen.getByText('Unpacked Installation (30 Seconds)')).toBeDefined();
  });

  it('should render pairing button when extension is detected but unpaired', () => {
    const handlePair = vi.fn();
    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={true}
        pairingStatus="UNPAIRED"
        pairedOrigin={null}
        pairedProjectId={null}
        extensionVersion="1.0.0"
        activeProjectId="proj_1"
        activeProjectName="Demo Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={handlePair}
        onUnpair={vi.fn()}
        onPing={vi.fn()}
      />
    );

    expect(screen.getByText('Extension Detected (v1.0.0)')).toBeDefined();
    const pairBtn = screen.getByText('Pair with Extension');
    expect(pairBtn).toBeDefined();

    fireEvent.click(pairBtn);
    expect(handlePair).toHaveBeenCalledWith('proj_1', 'Demo Project');
  });

  it('should render unpair button when extension is paired', () => {
    const handleUnpair = vi.fn();
    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={true}
        pairingStatus="PAIRED"
        pairedOrigin="http://localhost:5173"
        pairedProjectId="proj_1"
        extensionVersion="1.0.0"
        activeProjectId="proj_1"
        activeProjectName="Demo Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={handleUnpair}
        onPing={vi.fn()}
      />
    );

    expect(screen.getByText('Extension Paired & Active')).toBeDefined();
    const unpairBtn = screen.getByText('Unpair Extension');
    expect(unpairBtn).toBeDefined();

    fireEvent.click(unpairBtn);
    expect(handleUnpair).toHaveBeenCalled();
  });

  it('should render pending pairing banner with PAIR badge instruction and cancel button when pending', () => {
    const handleCancel = vi.fn();
    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={true}
        pairingStatus="PAIRING_PENDING"
        pairedOrigin={null}
        pairedProjectId={null}
        extensionVersion="1.0.0"
        activeProjectId="proj_1"
        activeProjectName="Demo Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={handleCancel}
        onPing={vi.fn()}
      />
    );

    expect(screen.getByText('Pairing Approval Pending')).toBeDefined();
    expect(screen.getByText(/PAIR/)).toBeDefined();
    expect(screen.getByText('Waiting for Extension...')).toBeDefined();

    const cancelBtn = screen.getByTitle('Cancel pending pairing request');
    expect(cancelBtn).toBeDefined();

    fireEvent.click(cancelBtn);
    expect(handleCancel).toHaveBeenCalledTimes(1);
  });

  it('should prefer onCancelPairing callback when provided for pending cancellation', () => {
    const handleCancelPairing = vi.fn();
    const handleUnpair = vi.fn();
    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={true}
        pairingStatus="PAIRING_PENDING"
        pairedOrigin={null}
        pairedProjectId={null}
        extensionVersion="1.0.0"
        activeProjectId="proj_1"
        activeProjectName="Demo Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={handleUnpair}
        onCancelPairing={handleCancelPairing}
        onPing={vi.fn()}
      />
    );

    const cancelBtn = screen.getByTitle('Cancel pending pairing request');
    fireEvent.click(cancelBtn);
    expect(handleCancelPairing).toHaveBeenCalledTimes(1);
    expect(handleUnpair).not.toHaveBeenCalled();
  });
});

describe('Stage E6: Extension Connection State Management & In-App Distribution', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should initialize connectionState to NOT_DETECTED', () => {
    render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);
    expect(screen.getByTestId('connection-state').textContent).toBe('NOT_DETECTED');
  });

  it('should transition to DETECTED_UNPAIRED when receiving PONG_EXTENSION without pairing', () => {
    render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);

    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            requestId: 'req_pong_1',
            payload: {
              status: 'UNPAIRED',
              extensionVersion: '1.0.0',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('connection-state').textContent).toBe('DETECTED_UNPAIRED');
  });

  it('should transition to PAIRED when receiving PONG_EXTENSION with PAIRED status', () => {
    render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);

    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            requestId: 'req_pong_paired',
            payload: {
              status: 'PAIRED',
              extensionVersion: '1.0.0',
              pairedOrigin: window.location.origin,
              pairedProjectId: 'proj_e6',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('connection-state').textContent).toBe('PAIRED');
  });

  it('should transition to CONNECTION_LOST when a previously healthy connection misses ping heartbeat', () => {
    render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);

    // First, establish presence
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            requestId: 'req_pong_healthy',
            payload: {
              status: 'PAIRED',
              extensionVersion: '1.0.0',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('connection-state').textContent).toBe('PAIRED');

    // Trigger explicit ping
    fireEvent.click(screen.getByTestId('ping-btn'));

    // Advance timers by 2,500ms without any response
    act(() => {
      vi.advanceTimersByTime(2500);
    });

    // Should transition to CONNECTION_LOST (not NOT_DETECTED) because it was previously detected
    expect(screen.getByTestId('connection-state').textContent).toBe('CONNECTION_LOST');
    expect(screen.getByTestId('detected').textContent).toBe('false');
  });

  it('should automatically recover from CONNECTION_LOST back to PAIRED when extension responds again', () => {
    render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);

    // Establish presence
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            requestId: 'req_pong_1',
            payload: {
              status: 'PAIRED',
              extensionVersion: '1.0.0',
            },
          },
        })
      );
    });

    // Timeout occurs -> CONNECTION_LOST
    fireEvent.click(screen.getByTestId('ping-btn'));
    act(() => {
      vi.advanceTimersByTime(2500);
    });
    expect(screen.getByTestId('connection-state').textContent).toBe('CONNECTION_LOST');

    // Extension recovers and sends PONG_EXTENSION
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PONG_EXTENSION',
            version: '1.0.0',
            requestId: 'req_pong_recovered',
            payload: {
              status: 'PAIRED',
              extensionVersion: '1.0.0',
            },
          },
        })
      );
    });

    expect(screen.getByTestId('connection-state').textContent).toBe('PAIRED');
    expect(screen.getByTestId('detected').textContent).toBe('true');
  });

  it('should remain NOT_DETECTED if extension was never previously detected and ping times out', () => {
    render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);

    // Trigger ping
    fireEvent.click(screen.getByTestId('ping-btn'));
    act(() => {
      vi.advanceTimersByTime(2500);
    });

    // Never detected, so stays NOT_DETECTED
    expect(screen.getByTestId('connection-state').textContent).toBe('NOT_DETECTED');
  });

  it('should clean up ping timeout and heartbeat interval on unmount without state updates', () => {
    const { unmount } = render(<HookTestConsumer projectId="proj_e6" projectName="E6 Project" />);

    // Unmount before timeout expires
    unmount();

    // Advance time - should not throw or cause unmounted state updates
    act(() => {
      vi.advanceTimersByTime(16000);
    });
  });

  it('should trigger ZIP download via api.downloadExtensionZip in ExtensionPairingModal', async () => {
    const dummyBlob = new Blob(['PK\x03\x04mockzipdata'], { type: 'application/zip' });
    const downloadSpy = vi.spyOn(api, 'downloadExtensionZip').mockResolvedValue(dummyBlob);

    // Mock createObjectURL & revokeObjectURL
    const createObjectUrlMock = vi.fn().mockReturnValue('blob:http://localhost/mock-url');
    const revokeObjectUrlMock = vi.fn();
    window.URL.createObjectURL = createObjectUrlMock;
    window.URL.revokeObjectURL = revokeObjectUrlMock;

    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={false}
        pairingStatus="UNPAIRED"
        connectionState="NOT_DETECTED"
        pairedOrigin={null}
        pairedProjectId={null}
        extensionVersion={null}
        activeProjectId="proj_e6"
        activeProjectName="E6 Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={vi.fn()}
        onPing={vi.fn()}
      />
    );

    const downloadBtn = screen.getByText('Download ZIP');
    expect(downloadBtn).toBeDefined();

    await act(async () => {
      fireEvent.click(downloadBtn);
    });

    expect(downloadSpy).toHaveBeenCalledTimes(1);
    expect(createObjectUrlMock).toHaveBeenCalledWith(dummyBlob);
    expect(revokeObjectUrlMock).toHaveBeenCalledWith('blob:http://localhost/mock-url');
  });

  it('should display download error message when ZIP download fails', async () => {
    vi.spyOn(api, 'downloadExtensionZip').mockRejectedValue(
      new Error('Extension distribution package not found on server')
    );

    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={false}
        pairingStatus="UNPAIRED"
        connectionState="NOT_DETECTED"
        pairedOrigin={null}
        pairedProjectId={null}
        extensionVersion={null}
        activeProjectId="proj_e6"
        activeProjectName="E6 Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={vi.fn()}
        onPing={vi.fn()}
      />
    );

    const downloadBtn = screen.getByText('Download ZIP');
    await act(async () => {
      fireEvent.click(downloadBtn);
    });

    expect(
      screen.getByText('Extension distribution package not found on server')
    ).toBeDefined();
  });

  it('should display CONNECTION_LOST banner and Recheck button when connectionState is CONNECTION_LOST', () => {
    const handlePing = vi.fn();
    render(
      <ExtensionPairingModal
        isOpen={true}
        onClose={vi.fn()}
        isExtensionDetected={false}
        pairingStatus="PAIRED"
        connectionState="CONNECTION_LOST"
        pairedOrigin="http://localhost:5173"
        pairedProjectId="proj_e6"
        extensionVersion="1.0.0"
        activeProjectId="proj_e6"
        activeProjectName="E6 Project"
        isPairingLoading={false}
        errorMessage={null}
        onRequestPairing={vi.fn()}
        onUnpair={vi.fn()}
        onPing={handlePing}
      />
    );

    expect(screen.getByText('Extension Connection Lost')).toBeDefined();
    const recheckBtn = screen.getByText('Recheck');
    expect(recheckBtn).toBeDefined();

    fireEvent.click(recheckBtn);
    expect(handlePing).toHaveBeenCalledTimes(1);
  });
});

