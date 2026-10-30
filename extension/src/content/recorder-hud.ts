/**
 * OpenAutomate Browser Extension — Floating Recorder HUD (Phase E3)
 *
 * Implements an isolated, draggable, Shadow DOM-encapsulated HUD overlay
 * rendering recording status, live step counter, pause/resume, stop,
 * and discard lifecycle controls.
 */

import type { RecordingStatus } from '../common/types';

export interface HudCallbacks {
  onPause: () => void;
  onResume: () => void;
  onStop: () => void;
  onDiscard: () => void;
}

export class RecorderHud {
  private host: HTMLElement | null = null;
  private shadow: ShadowRoot | null = null;
  private callbacks: HudCallbacks;
  private status: RecordingStatus = 'RECORDING';
  private stepCount: number = 0;
  private isDragging = false;
  private dragStartX = 0;
  private dragStartY = 0;
  private posX = 20;
  private posY = 20;

  constructor(callbacks: HudCallbacks) {
    this.callbacks = callbacks;
  }

  public mount(): void {
    if (this.status === 'IDLE') {
      return;
    }
    if (document.getElementById('openautomate-recorder-hud-host')) {
      return;
    }

    this.host = document.createElement('div');
    this.host.id = 'openautomate-recorder-hud-host';
    this.host.setAttribute('data-openautomate-hud', 'true');
    this.host.style.cssText = `
      position: fixed;
      top: 0;
      left: 0;
      width: 0;
      height: 0;
      z-index: 2147483647;
      overflow: visible;
      pointer-events: none;
    `;

    this.shadow = this.host.attachShadow({ mode: 'open' });
    this.render();

    // Attach to body or documentElement
    (document.body || document.documentElement).appendChild(this.host);
  }

  public unmount(): void {
    if (this.host && this.host.parentNode) {
      this.host.parentNode.removeChild(this.host);
    }
    this.host = null;
    this.shadow = null;
  }

  public updateState(status: RecordingStatus, stepCount: number, toastMessage?: string): void {
    this.status = status;
    this.stepCount = stepCount;
    if (status === 'IDLE') {
      this.unmount();
      return;
    }
    this.render();
    if (toastMessage) {
      this.showToast(toastMessage);
    }
  }

  public showToast(message: string): void {
    if (!this.shadow) return;
    const toast = this.shadow.getElementById('oa-hud-toast');
    if (toast) {
      toast.textContent = message;
      toast.classList.add('visible');
      setTimeout(() => {
        toast.classList.remove('visible');
      }, 3000);
    }
  }

  private render(): void {
    if (!this.shadow) return;

    const isRecording = this.status === 'RECORDING';
    const isPaused = this.status === 'PAUSED';
    const isStopped = this.status === 'STOPPED';
    const isInterrupted = this.status === 'INTERRUPTED';

    const statusLabel = isRecording
      ? 'RECORDING'
      : isPaused
      ? 'PAUSED'
      : isStopped
      ? 'STOPPED'
      : this.status === 'IDLE'
      ? 'IDLE'
      : 'INTERRUPTED';

    const dotClass = isRecording ? 'dot-recording' : isPaused ? 'dot-paused' : 'dot-stopped';

    this.shadow.innerHTML = `
      <style>
        :host {
          all: initial;
          font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
          font-size: 12px;
          line-height: 1.4;
          box-sizing: border-box;
          user-select: none;
        }

        .hud-container {
          position: fixed;
          top: ${this.posY}px;
          right: ${this.posX}px;
          pointer-events: auto;
          display: flex;
          flex-direction: ${isStopped ? 'column' : 'row'};
          align-items: ${isStopped ? 'stretch' : 'center'};
          gap: ${isStopped ? '6px' : '8px'};
          background: rgba(15, 23, 42, 0.94);
          border: 1px solid ${isRecording ? 'rgba(239, 68, 68, 0.5)' : isPaused ? 'rgba(245, 158, 11, 0.5)' : isStopped ? 'rgba(56, 189, 248, 0.45)' : 'rgba(100, 116, 139, 0.4)'};
          border-radius: ${isStopped ? '14px' : '9999px'};
          padding: ${isStopped ? '8px 12px' : '6px 12px 6px 14px'};
          box-shadow: 0 10px 25px -5px rgba(0, 0, 0, 0.5), 0 8px 10px -6px rgba(0, 0, 0, 0.5);
          backdrop-filter: blur(12px);
          color: #f8fafc;
          transition: border-color 0.2s ease, box-shadow 0.2s ease;
          max-width: ${isStopped ? '360px' : 'none'};
        }

        .hud-controls-row {
          display: flex;
          align-items: center;
          justify-content: ${isStopped ? 'space-between' : 'flex-start'};
          gap: 8px;
        }

        .hud-stopped-notice {
          display: flex;
          align-items: flex-start;
          gap: 6px;
          padding: 6px 10px;
          background: rgba(30, 41, 59, 0.75);
          border: 1px solid rgba(56, 189, 248, 0.25);
          border-radius: 8px;
          font-size: 11px;
          line-height: 1.4;
          color: #cbd5e1;
        }

        .hud-notice-icon {
          color: #38bdf8;
          font-size: 12px;
          line-height: 1.2;
          flex-shrink: 0;
        }

        .notice-strong {
          color: #f87171;
          font-weight: 600;
        }

        .drag-handle {
          cursor: grab;
          display: flex;
          align-items: center;
          gap: 6px;
        }
        .drag-handle:active {
          cursor: grabbing;
        }

        .status-dot {
          width: 8px;
          height: 8px;
          border-radius: 50%;
          display: inline-block;
        }
        .dot-recording {
          background-color: #ef4444;
          box-shadow: 0 0 10px #ef4444;
          animation: pulse 1.5s infinite;
        }
        .dot-paused {
          background-color: #f59e0b;
          box-shadow: 0 0 6px #f59e0b;
        }
        .dot-stopped {
          background-color: #64748b;
        }

        @keyframes pulse {
          0%, 100% { opacity: 1; transform: scale(1); }
          50% { opacity: 0.4; transform: scale(0.85); }
        }

        .brand-title {
          font-weight: 700;
          font-size: 11px;
          letter-spacing: 0.05em;
          color: ${isRecording ? '#fca5a5' : isPaused ? '#fcd34d' : '#cbd5e1'};
        }

        .step-badge {
          background: rgba(30, 41, 59, 0.9);
          border: 1px solid rgba(51, 65, 85, 0.8);
          border-radius: 9999px;
          padding: 2px 8px;
          font-size: 11px;
          font-weight: 600;
          color: #38bdf8;
        }

        .btn-group {
          display: flex;
          align-items: center;
          gap: 4px;
          margin-left: 4px;
          border-left: 1px solid rgba(51, 65, 85, 0.8);
          padding-left: 6px;
        }

        .hud-btn {
          background: rgba(30, 41, 59, 0.8);
          border: 1px solid rgba(51, 65, 85, 0.6);
          border-radius: 6px;
          padding: 4px 8px;
          font-size: 11px;
          font-weight: 500;
          color: #f1f5f9;
          cursor: pointer;
          display: inline-flex;
          align-items: center;
          gap: 4px;
          transition: background 0.15s ease, border-color 0.15s ease, transform 0.05s ease;
        }
        .hud-btn:hover {
          background: rgba(51, 65, 85, 0.9);
          border-color: rgba(100, 116, 139, 0.8);
        }
        .hud-btn:active {
          transform: scale(0.96);
        }

        .btn-pause {
          color: #fcd34d;
        }
        .btn-resume {
          color: #34d399;
        }
        .btn-stop {
          color: #38bdf8;
        }
        .btn-discard {
          color: #f87171;
        }

        .toast-msg {
          position: absolute;
          bottom: -32px;
          left: 50%;
          transform: translateX(-50%);
          background: rgba(15, 23, 42, 0.95);
          border: 1px solid rgba(56, 189, 248, 0.4);
          color: #e2e8f0;
          padding: 3px 10px;
          border-radius: 6px;
          font-size: 10px;
          white-space: nowrap;
          opacity: 0;
          pointer-events: none;
          transition: opacity 0.2s ease;
          box-shadow: 0 4px 10px rgba(0, 0, 0, 0.3);
        }
        .toast-msg.visible {
          opacity: 1;
        }
      </style>

      <div class="hud-container" id="oa-hud-container">
        <div class="hud-controls-row">
          <div class="drag-handle" id="oa-drag-handle" title="Drag to move">
            <span class="status-dot ${dotClass}"></span>
            <span class="brand-title">${statusLabel}</span>
            <span class="step-badge">${this.stepCount} ${this.stepCount === 1 ? 'step' : 'steps'}</span>
          </div>

          <div class="btn-group">
            ${
              isRecording
                ? `<button class="hud-btn btn-pause" id="btn-pause" title="Pause recording">⏸ Pause</button>`
                : isPaused
                ? `<button class="hud-btn btn-resume" id="btn-resume" title="Resume recording">▶ Resume</button>`
                : ''
            }
            ${
              !isStopped
                ? `<button class="hud-btn btn-stop" id="btn-stop" title="Stop & save in memory">⏹ Stop</button>`
                : ''
            }
            <button class="hud-btn btn-discard" id="btn-discard" title="${isStopped ? 'Clear buffer and close HUD' : 'Discard recording'}">🗑 Discard</button>
          </div>
        </div>

        ${
          isStopped
            ? `
          <div class="hud-stopped-notice">
            <span class="hud-notice-icon">ℹ️</span>
            <span>Recording stopped. Steps ready in OpenAutomate web app. After importing the test case, click <strong class="notice-strong">Discard</strong> to close this HUD.</span>
          </div>
        `
            : ''
        }

        <div class="toast-msg" id="oa-hud-toast"></div>
      </div>
    `;

    this.attachEventListeners();
  }

  private attachEventListeners(): void {
    if (!this.shadow) return;

    // Button actions
    const btnPause = this.shadow.getElementById('btn-pause');
    if (btnPause) {
      btnPause.addEventListener('click', (e) => {
        e.stopPropagation();
        this.callbacks.onPause();
      });
    }

    const btnResume = this.shadow.getElementById('btn-resume');
    if (btnResume) {
      btnResume.addEventListener('click', (e) => {
        e.stopPropagation();
        this.callbacks.onResume();
      });
    }

    const btnStop = this.shadow.getElementById('btn-stop');
    if (btnStop) {
      btnStop.addEventListener('click', (e) => {
        e.stopPropagation();
        this.callbacks.onStop();
      });
    }

    const btnDiscard = this.shadow.getElementById('btn-discard');
    if (btnDiscard) {
      btnDiscard.addEventListener('click', (e) => {
        e.stopPropagation();
        this.callbacks.onDiscard();
      });
    }

    // Drag handle logic
    const handle = this.shadow.getElementById('oa-drag-handle');
    const container = this.shadow.getElementById('oa-hud-container');

    if (handle && container) {
      handle.addEventListener('mousedown', (e: MouseEvent) => {
        this.isDragging = true;
        this.dragStartX = e.clientX;
        this.dragStartY = e.clientY;

        const onMouseMove = (moveEvent: MouseEvent) => {
          if (!this.isDragging) return;
          const deltaX = moveEvent.clientX - this.dragStartX;
          const deltaY = moveEvent.clientY - this.dragStartY;
          this.posX = Math.max(10, this.posX - deltaX);
          this.posY = Math.max(10, this.posY + deltaY);
          this.dragStartX = moveEvent.clientX;
          this.dragStartY = moveEvent.clientY;

          container.style.right = `${this.posX}px`;
          container.style.top = `${this.posY}px`;
        };

        const onMouseUp = () => {
          this.isDragging = false;
          window.removeEventListener('mousemove', onMouseMove);
          window.removeEventListener('mouseup', onMouseUp);
        };

        window.addEventListener('mousemove', onMouseMove);
        window.addEventListener('mouseup', onMouseUp);
      });
    }
  }
}

