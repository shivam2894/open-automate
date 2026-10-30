/**
 * OpenAutomate Browser Extension — Popup Controller (Phase E2)
 *
 * Manages:
 * - Server URL configuration
 * - Active pairing context display & unpairing trigger
 * - Ephemeral pending pairing challenge approval & rejection workflow
 * - Decision 2 recording buffer status inspection
 */

import { DEFAULT_SERVER_URL, EXTENSION_VERSION } from '../common/constants';
import {
  clearSessionBuffer,
  getActivePairing,
  getExtensionConfig,
  getPendingChallenge,
  getSessionBuffer,
  getSpySession,
  saveExtensionConfig,
} from '../common/storage';

document.addEventListener('DOMContentLoaded', async () => {
  const versionBadge = document.getElementById('versionBadge');
  const serverUrlInput = document.getElementById('serverUrlInput') as HTMLInputElement | null;
  const saveServerBtn = document.getElementById('saveServerBtn');
  const resetServerBtn = document.getElementById('resetServerBtn');
  const serverHint = document.getElementById('serverHint');
  const bufferCount = document.getElementById('bufferCount');
  const clearBufferBtn = document.getElementById('clearBufferBtn');
  const openWebAppBtn = document.getElementById('openWebAppBtn');
  const connectionStatus = document.getElementById('connectionStatus');
  const statusDot = document.getElementById('statusDot');
  const statusDetail = document.getElementById('statusDetail');

  // E2 Pairing UI Elements
  const pendingPairingCard = document.getElementById('pendingPairingCard');
  const challengeTimer = document.getElementById('challengeTimer');
  const pendingOrigin = document.getElementById('pendingOrigin');
  const pendingProject = document.getElementById('pendingProject');
  const approvePairingBtn = document.getElementById('approvePairingBtn');
  const rejectPairingBtn = document.getElementById('rejectPairingBtn');

  const pairedBadge = document.getElementById('pairedBadge');
  const pairedHost = document.getElementById('pairedHost');
  const pairedProject = document.getElementById('pairedProject');
  const unpairBtnContainer = document.getElementById('unpairBtnContainer');
  const unpairBtn = document.getElementById('unpairBtn');

  // E3 Recorder UI Elements
  const recorderStatusPill = document.getElementById('recorderStatusPill');
  const recorderTargetPage = document.getElementById('recorderTargetPage');
  const recorderStepCount = document.getElementById('recorderStepCount');
  const startRecordBtn = document.getElementById('startRecordBtn');
  const pauseRecordBtn = document.getElementById('pauseRecordBtn');
  const resumeRecordBtn = document.getElementById('resumeRecordBtn');
  const stopRecordBtn = document.getElementById('stopRecordBtn');
  const discardRecordBtn = document.getElementById('discardRecordBtn');
  const recorderHint = document.getElementById('recorderHint');

  // E4 Object Spy UI Elements
  const spyStatusPill = document.getElementById('spyStatusPill');
  const spyTargetPage = document.getElementById('spyTargetPage');
  const spyInspectedElement = document.getElementById('spyInspectedElement');
  const startSpyBtn = document.getElementById('startSpyBtn');
  const pauseSpyBtn = document.getElementById('pauseSpyBtn');
  const resumeSpyBtn = document.getElementById('resumeSpyBtn');
  const stopSpyBtn = document.getElementById('stopSpyBtn');
  const spyHint = document.getElementById('spyHint');

  if (versionBadge) {
    versionBadge.textContent = `v${EXTENSION_VERSION}`;
  }

  let timerInterval: number | null = null;

  // 1. Refresh pairing status and pending challenge
  async function refreshPairingUI(): Promise<void> {
    const active = await getActivePairing();
    const pending = await getPendingChallenge();

    // Check pending challenge first
    if (pending && pendingPairingCard) {
      pendingPairingCard.style.display = 'block';
      if (pendingOrigin) pendingOrigin.textContent = pending.origin;
      if (pendingProject) pendingProject.textContent = pending.projectName || pending.projectId || 'General Workspace';

      // Start countdown timer
      if (timerInterval) clearInterval(timerInterval);
      const updateTimer = () => {
        const remainingMs = pending.expiresAt - Date.now();
        if (remainingMs <= 0) {
          if (challengeTimer) challengeTimer.textContent = 'Expired';
          if (timerInterval) clearInterval(timerInterval);
          pendingPairingCard.style.display = 'none';
        } else {
          const sec = Math.ceil(remainingMs / 1000);
          if (challengeTimer) challengeTimer.textContent = `${sec}s`;
        }
      };
      updateTimer();
      timerInterval = window.setInterval(updateTimer, 1000);
    } else if (pendingPairingCard) {
      pendingPairingCard.style.display = 'none';
      if (timerInterval) clearInterval(timerInterval);
    }

    // Active Pairing State
    if (active) {
      if (connectionStatus) connectionStatus.textContent = 'Paired with OpenAutomate';
      if (statusDot) {
        statusDot.className = 'status-dot';
      }
      if (statusDetail) statusDetail.textContent = `Host: ${active.origin}`;
      if (pairedBadge) {
        pairedBadge.textContent = 'Paired';
        pairedBadge.className = 'paired-pill active';
      }
      if (pairedHost) pairedHost.textContent = active.origin;
      if (pairedProject) pairedProject.textContent = active.projectName || active.projectId || 'None';
      if (unpairBtnContainer) unpairBtnContainer.style.display = 'block';
    } else {
      if (connectionStatus) connectionStatus.textContent = 'Phase E2 Ready (Unpaired)';
      if (statusDot) {
        statusDot.className = 'status-dot unpaired';
      }
      if (statusDetail) statusDetail.textContent = 'No active application paired';
      if (pairedBadge) {
        pairedBadge.textContent = 'Unpaired';
        pairedBadge.className = 'paired-pill';
      }
      if (pairedHost) pairedHost.textContent = 'None';
      if (pairedProject) pairedProject.textContent = 'None';
      if (unpairBtnContainer) unpairBtnContainer.style.display = 'none';
    }
  }

  // 2. Load configuration
  async function refreshConfig(): Promise<void> {
    const config = await getExtensionConfig();
    if (serverUrlInput) {
      serverUrlInput.value = config.serverUrl || DEFAULT_SERVER_URL;
    }
  }

  // 3. Load Decision 2 buffer status
  async function refreshBuffer(): Promise<void> {
    const buffer = await getSessionBuffer();
    if (bufferCount) {
      const count = buffer?.steps?.length || 0;
      bufferCount.textContent = `${count} step${count === 1 ? '' : 's'} buffered`;
    }
  }

  // 4. Phase E3: Load Recorder UI State
  async function refreshRecorderUI(): Promise<void> {
    const buffer = await getSessionBuffer();
    const status = buffer?.status || 'IDLE';
    const steps = buffer?.steps?.length || 0;

    if (recorderStatusPill) {
      recorderStatusPill.textContent = status;
      recorderStatusPill.className =
        status === 'RECORDING'
          ? 'paired-pill active'
          : status === 'PAUSED'
          ? 'paired-pill text-amber'
          : 'paired-pill';
    }

    if (recorderStepCount) {
      recorderStepCount.textContent = `${steps} step${steps === 1 ? '' : 's'}`;
    }

    if (recorderTargetPage) {
      recorderTargetPage.textContent = buffer?.targetUrl || 'Active Tab';
      recorderTargetPage.title = buffer?.targetUrl || '';
    }

    // Toggle button visibility based on lifecycle state
    if (startRecordBtn) startRecordBtn.style.display = status === 'IDLE' ? 'block' : 'none';
    if (pauseRecordBtn) pauseRecordBtn.style.display = status === 'RECORDING' ? 'inline-block' : 'none';
    if (resumeRecordBtn) resumeRecordBtn.style.display = status === 'PAUSED' ? 'inline-block' : 'none';
    if (stopRecordBtn) stopRecordBtn.style.display = status === 'RECORDING' || status === 'PAUSED' ? 'inline-block' : 'none';
    if (discardRecordBtn) discardRecordBtn.style.display = status !== 'IDLE' ? 'inline-block' : 'none';

    if (recorderHint) {
      if (status === 'IDLE') {
        recorderHint.textContent = 'Click Start to record browser interactions on the active tab.';
        recorderHint.style.color = '';
      } else if (status === 'RECORDING') {
        recorderHint.textContent = 'Recording in progress. Actions are buffered in session storage.';
        recorderHint.style.color = '#38bdf8';
      } else if (status === 'PAUSED') {
        recorderHint.textContent = 'Recording paused. Resume when ready or Stop to finalize.';
        recorderHint.style.color = '#f59e0b';
      } else if (status === 'STOPPED') {
        recorderHint.textContent = 'Recording stopped. Steps ready in OpenAutomate web app. After importing, click Discard to close HUD.';
        recorderHint.style.color = '#38bdf8';
      } else if (status === 'INTERRUPTED') {
        recorderHint.textContent = `Interrupted: ${buffer?.interruptedReason || 'Tab closed or refreshed.'}`;
        recorderHint.style.color = '#f43f5e';
      }
    }
  }

  // 5. Phase E4: Load Object Spy UI State
  async function refreshSpyUI(): Promise<void> {
    const session = await getSpySession();
    const status = session?.status || 'IDLE';

    if (spyStatusPill) {
      spyStatusPill.textContent = status;
      spyStatusPill.className =
        status === 'INSPECTING'
          ? 'paired-pill active'
          : status === 'ELEMENT_SELECTED'
          ? 'paired-pill text-emerald'
          : status === 'PAUSED'
          ? 'paired-pill text-amber'
          : 'paired-pill';
    }

    if (spyTargetPage) {
      spyTargetPage.textContent = session?.targetUrl || 'Active Tab';
      spyTargetPage.title = session?.targetUrl || '';
    }

    if (spyInspectedElement) {
      if (session?.selectedElement) {
        const name = session.suggestedName ? `[${session.suggestedName}] ` : '';
        const tag = session.selectedElement.tagName;
        const id = session.selectedElement.id ? `#${session.selectedElement.id}` : '';
        spyInspectedElement.textContent = `${name}${tag}${id}`;
      } else {
        spyInspectedElement.textContent = status === 'INSPECTING' ? 'Hovering...' : 'None';
      }
    }

    if (startSpyBtn) startSpyBtn.style.display = status === 'IDLE' || status === 'STOPPED' ? 'block' : 'none';
    if (pauseSpyBtn) pauseSpyBtn.style.display = status === 'INSPECTING' ? 'inline-block' : 'none';
    if (resumeSpyBtn) resumeSpyBtn.style.display = status === 'PAUSED' ? 'inline-block' : 'none';
    if (stopSpyBtn) stopSpyBtn.style.display = status !== 'IDLE' && status !== 'STOPPED' ? 'inline-block' : 'none';

    if (spyHint) {
      if (status === 'IDLE') {
        spyHint.textContent = 'Click Launch to inspect elements & generate locators on the active tab.';
        spyHint.style.color = '';
      } else if (status === 'INSPECTING') {
        spyHint.textContent = 'Object Spy active. Hover over elements in the target tab and click to capture.';
        spyHint.style.color = '#06b6d4';
      } else if (status === 'ELEMENT_SELECTED') {
        spyHint.textContent = 'Element captured! Review attributes and candidate locators in OpenAutomate.';
        spyHint.style.color = '#10b981';
      } else if (status === 'PAUSED') {
        spyHint.textContent = 'Inspection paused. Click Resume to continue inspecting.';
        spyHint.style.color = '#f59e0b';
      } else if (status === 'INTERRUPTED') {
        spyHint.textContent = `Interrupted: ${session?.interruptedReason || 'Target tab closed or refreshed.'}`;
        spyHint.style.color = '#f43f5e';
      }
    }
  }

  await refreshConfig();
  await refreshPairingUI();
  await refreshBuffer();
  await refreshRecorderUI();
  await refreshSpyUI();

  // Object Spy Button Handlers (Phase E4)
  if (startSpyBtn) {
    startSpyBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'SPY_START' }, async (response) => {
        if (response && response.error && spyHint) {
          spyHint.textContent = response.error.message || 'Failed to start Object Spy';
          spyHint.style.color = '#f43f5e';
        }
        await refreshSpyUI();
      });
    });
  }

  if (pauseSpyBtn) {
    pauseSpyBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'SPY_PAUSE' }, async () => {
        await refreshSpyUI();
      });
    });
  }

  if (resumeSpyBtn) {
    resumeSpyBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'SPY_RESUME' }, async () => {
        await refreshSpyUI();
      });
    });
  }

  if (stopSpyBtn) {
    stopSpyBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'SPY_STOP' }, async () => {
        await refreshSpyUI();
      });
    });
  }

  // Recorder Lifecycle Button Handlers (Phase E3)
  if (startRecordBtn) {
    startRecordBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'RECORDER_START' }, async (response) => {
        if (response && response.error && recorderHint) {
          recorderHint.textContent = response.error.message || 'Failed to start recording';
          recorderHint.style.color = '#f43f5e';
        }
        await refreshRecorderUI();
        await refreshBuffer();
      });
    });
  }

  if (pauseRecordBtn) {
    pauseRecordBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'RECORDER_PAUSE' }, async () => {
        await refreshRecorderUI();
        await refreshBuffer();
      });
    });
  }

  if (resumeRecordBtn) {
    resumeRecordBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'RECORDER_RESUME' }, async () => {
        await refreshRecorderUI();
        await refreshBuffer();
      });
    });
  }

  if (stopRecordBtn) {
    stopRecordBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'RECORDER_STOP' }, async () => {
        await refreshRecorderUI();
        await refreshBuffer();
      });
    });
  }

  if (discardRecordBtn) {
    discardRecordBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'RECORDER_DISCARD' }, async () => {
        await refreshRecorderUI();
        await refreshBuffer();
      });
    });
  }

  // Handle Approve Pairing
  if (approvePairingBtn) {
    approvePairingBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'PAIR_APPROVE_INTERNAL' }, async () => {
        await refreshPairingUI();
        await refreshConfig();
      });
    });
  }

  // Handle Reject Pairing
  if (rejectPairingBtn) {
    rejectPairingBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'PAIR_REJECT_INTERNAL' }, async () => {
        await refreshPairingUI();
      });
    });
  }

  // Handle Unpair Button
  if (unpairBtn) {
    unpairBtn.addEventListener('click', () => {
      chrome.runtime.sendMessage({ type: 'UNPAIR_REQUEST', requestId: 'unpair_popup_' + Date.now() }, async () => {
        await refreshPairingUI();
        await refreshConfig();
      });
    });
  }

  // Save server URL handler
  if (saveServerBtn && serverUrlInput) {
    saveServerBtn.addEventListener('click', async () => {
      let raw = serverUrlInput.value.trim();
      if (!raw) {
        raw = DEFAULT_SERVER_URL;
      }
      try {
        const parsed = new URL(raw);
        const normalized = parsed.origin;
        await saveExtensionConfig({ serverUrl: normalized });
        serverUrlInput.value = normalized;
        if (serverHint) {
          serverHint.textContent = `Saved: ${normalized}`;
          serverHint.style.color = '#10b981';
          setTimeout(() => {
            if (serverHint) {
              serverHint.textContent = 'Pairs automatically when OpenAutomate web app is opened.';
              serverHint.style.color = '';
            }
          }, 2500);
        }
      } catch {
        if (serverHint) {
          serverHint.textContent = 'Invalid URL format (e.g., http://localhost:5173)';
          serverHint.style.color = '#f43f5e';
        }
      }
    });
  }

  // Reset server URL handler
  if (resetServerBtn && serverUrlInput) {
    resetServerBtn.addEventListener('click', async () => {
      await saveExtensionConfig({ serverUrl: DEFAULT_SERVER_URL });
      serverUrlInput.value = DEFAULT_SERVER_URL;
      if (serverHint) {
        serverHint.textContent = 'Reset to default local URL.';
      }
    });
  }

  // Clear session buffer handler (Decision 2)
  if (clearBufferBtn) {
    clearBufferBtn.addEventListener('click', async () => {
      await clearSessionBuffer();
      await refreshBuffer();
    });
  }

  // Open web app link
  if (openWebAppBtn) {
    openWebAppBtn.addEventListener('click', async (e) => {
      e.preventDefault();
      const config = await getExtensionConfig();
      const targetUrl = config.serverUrl || DEFAULT_SERVER_URL;
      if (typeof chrome !== 'undefined' && chrome.tabs?.create) {
        chrome.tabs.create({ url: targetUrl });
      } else {
        window.open(targetUrl, '_blank');
      }
    });
  }
});
