/**
 * OpenAutomate Browser Extension — Floating Object Spy HUD (Phase E4)
 *
 * Implements an isolated, draggable, Shadow DOM-encapsulated HUD overlay
 * rendering inspection status, inspected element preview, pause/resume,
 * clear selection, and close lifecycle controls.
 */

import type { SpyStatus } from '../common/types';

export interface SpyHudCallbacks {
  onPause: () => void;
  onResume: () => void;
  onClearSelection: () => void;
  onClose: () => void;
}

export class SpyHud {
  private host: HTMLElement | null = null;
  private shadow: ShadowRoot | null = null;
  private callbacks: SpyHudCallbacks;
  private status: SpyStatus = 'INSPECTING';
  private elementSummary: string = '';
  private suggestedName: string = '';
  private archetype: string = '';
  private capabilities: string[] = [];
  private isDragging = false;
  private dragStartX = 0;
  private dragStartY = 0;
  private posX = 20;
  private posY = 20;

  constructor(callbacks: SpyHudCallbacks) {
    this.callbacks = callbacks;
  }

  public mount(): void {
    if (document.getElementById('openautomate-spy-hud-host')) {
      return;
    }

    this.host = document.createElement('div');
    this.host.id = 'openautomate-spy-hud-host';
    this.host.setAttribute('data-openautomate-hud', 'true');
    this.host.setAttribute('data-openautomate-spy', 'true');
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

    (document.body || document.documentElement).appendChild(this.host);
  }

  public unmount(): void {
    if (this.host && this.host.parentNode) {
      this.host.parentNode.removeChild(this.host);
    }
    this.host = null;
    this.shadow = null;
  }

  public updateState(
    status: SpyStatus,
    summary?: string,
    suggestedName?: string,
    toastMessage?: string,
    archetype?: string,
    capabilities?: string[]
  ): void {
    this.status = status;
    if (summary !== undefined) this.elementSummary = summary;
    if (suggestedName !== undefined) this.suggestedName = suggestedName;
    if (archetype !== undefined) this.archetype = archetype;
    if (capabilities !== undefined) this.capabilities = capabilities;
    this.render();
    if (toastMessage) {
      this.showToast(toastMessage);
    }
  }

  public showToast(message: string): void {
    if (!this.shadow) return;
    const toast = this.shadow.getElementById('oa-spy-hud-toast');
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

    const isInspecting = this.status === 'INSPECTING';
    const isPaused = this.status === 'PAUSED';
    const isSelected = this.status === 'ELEMENT_SELECTED';
    const isStopped = this.status === 'STOPPED';

    const statusLabel = isInspecting
      ? 'SPYING'
      : isPaused
      ? 'PAUSED'
      : isSelected
      ? 'CAPTURED'
      : isStopped
      ? 'STOPPED'
      : 'INACTIVE';

    const statusDotClass = isInspecting
      ? 'dot-cyan pulse'
      : isPaused
      ? 'dot-amber'
      : isSelected
      ? 'dot-emerald'
      : 'dot-slate';

    this.shadow.innerHTML = `
      <style>
        :host {
          all: initial;
          font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
          font-size: 12px;
          line-height: 1.4;
          box-sizing: border-box;
          color: #f1f5f9;
        }

        *, *::before, *::after {
          box-sizing: inherit;
        }

        .hud-container {
          position: fixed;
          top: ${this.posY}px;
          left: ${this.posX}px;
          pointer-events: auto;
          display: flex;
          flex-direction: column;
          gap: 6px;
          padding: 8px 12px;
          background: rgba(15, 23, 42, 0.94);
          backdrop-filter: blur(12px);
          -webkit-backdrop-filter: blur(12px);
          border: 1px solid rgba(20, 184, 166, 0.35);
          border-radius: 12px;
          box-shadow: 0 10px 25px -5px rgba(0, 0, 0, 0.6), 0 0 15px rgba(20, 184, 166, 0.2);
          user-select: none;
          min-width: 260px;
          max-width: 380px;
          z-index: 2147483647;
          transition: border-color 0.2s ease, box-shadow 0.2s ease;
        }

        .hud-container:hover {
          border-color: rgba(20, 184, 166, 0.6);
        }

        .hud-header {
          display: flex;
          align-items: center;
          justify-content: space-between;
          cursor: grab;
          gap: 8px;
          padding-bottom: 4px;
          border-bottom: 1px solid rgba(51, 65, 85, 0.5);
        }

        .hud-header:active {
          cursor: grabbing;
        }

        .brand-group {
          display: flex;
          align-items: center;
          gap: 6px;
          font-weight: 700;
          color: #5eead4;
          font-size: 11px;
          letter-spacing: 0.05em;
          text-transform: uppercase;
        }

        .status-badge {
          display: inline-flex;
          align-items: center;
          gap: 5px;
          padding: 2px 7px;
          border-radius: 9999px;
          font-size: 10px;
          font-weight: 700;
          background: rgba(30, 41, 59, 0.8);
          border: 1px solid rgba(71, 85, 105, 0.6);
          color: #e2e8f0;
        }

        .status-dot {
          width: 7px;
          height: 7px;
          border-radius: 50%;
        }

        .dot-cyan { background-color: #06b6d4; box-shadow: 0 0 8px #06b6d4; }
        .dot-amber { background-color: #f59e0b; box-shadow: 0 0 6px #f59e0b; }
        .dot-emerald { background-color: #10b981; box-shadow: 0 0 8px #10b981; }
        .dot-slate { background-color: #64748b; }

        .pulse {
          animation: pulse-glow 1.5s infinite;
        }

        @keyframes pulse-glow {
          0% { opacity: 1; transform: scale(1); }
          50% { opacity: 0.4; transform: scale(0.9); }
          100% { opacity: 1; transform: scale(1); }
        }

        .summary-body {
          display: flex;
          flex-direction: column;
          gap: 2px;
          padding: 2px 0;
        }

        .target-tag {
          font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
          font-size: 11px;
          font-weight: 600;
          color: #38bdf8;
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
        }

        .hint-text {
          font-size: 10px;
          color: #94a3b8;
          line-height: 1.3;
        }

        .suggested-badge {
          display: inline-block;
          font-size: 10px;
          font-weight: 600;
          color: #10b981;
          background: rgba(16, 185, 129, 0.15);
          border: 1px solid rgba(16, 185, 129, 0.3);
          border-radius: 4px;
          padding: 1px 5px;
          margin-top: 2px;
          max-width: 100%;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }

        .archetype-badge {
          display: inline-block;
          font-size: 9px;
          font-weight: 700;
          text-transform: uppercase;
          letter-spacing: 0.05em;
          color: #f59e0b;
          background: rgba(245, 158, 11, 0.15);
          border: 1px solid rgba(245, 158, 11, 0.35);
          border-radius: 4px;
          padding: 1px 4px;
          margin-right: 4px;
        }

        .caps-badge {
          display: inline-block;
          font-size: 9px;
          font-weight: 500;
          color: #94a3b8;
          font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
          margin-top: 1px;
        }

        .controls-row {
          display: flex;
          align-items: center;
          gap: 6px;
          margin-top: 2px;
        }

        .btn {
          appearance: none;
          background: #1e293b;
          border: 1px solid #334155;
          color: #f1f5f9;
          padding: 4px 8px;
          border-radius: 6px;
          font-size: 11px;
          font-weight: 600;
          cursor: pointer;
          display: inline-flex;
          align-items: center;
          justify-content: center;
          gap: 4px;
          transition: all 0.15s ease;
          flex: 1;
        }

        .btn:hover {
          background: #334155;
          border-color: #475569;
        }

        .btn:active {
          transform: translateY(1px);
        }

        .btn-cyan {
          background: rgba(6, 182, 212, 0.2);
          border-color: rgba(6, 182, 212, 0.4);
          color: #67e8f9;
        }

        .btn-cyan:hover {
          background: rgba(6, 182, 212, 0.3);
          border-color: #06b6d4;
        }

        .btn-emerald {
          background: rgba(16, 185, 129, 0.2);
          border-color: rgba(16, 185, 129, 0.4);
          color: #6ee7b7;
        }

        .btn-emerald:hover {
          background: rgba(16, 185, 129, 0.3);
          border-color: #10b981;
        }

        .btn-close {
          flex: 0 0 24px;
          padding: 4px 0;
          color: #94a3b8;
        }

        .btn-close:hover {
          color: #f87171;
          background: rgba(239, 68, 68, 0.15);
          border-color: rgba(239, 68, 68, 0.3);
        }

        .toast-banner {
          display: none;
          background: rgba(20, 184, 166, 0.25);
          border: 1px solid rgba(20, 184, 166, 0.5);
          color: #5eead4;
          padding: 4px 8px;
          border-radius: 6px;
          font-size: 10px;
          font-weight: 500;
          text-align: center;
        }

        .toast-banner.visible {
          display: block;
        }
      </style>

      <div class="hud-container" id="oa-spy-hud-container">
        <div class="hud-header" id="oa-spy-hud-header">
          <div class="brand-group">
            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5">
              <circle cx="12" cy="12" r="10"></circle>
              <polygon points="16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76"></polygon>
            </svg>
            <span>Object Spy</span>
          </div>

          <div class="status-badge">
            <span class="status-dot ${statusDotClass}"></span>
            <span>${statusLabel}</span>
          </div>
        </div>

        <div class="summary-body">
          ${
            this.elementSummary
              ? `<div class="target-tag" title="${this.elementSummary}">
                  ${this.archetype && this.archetype !== 'STANDARD' ? `<span class="archetype-badge">[${this.archetype}]</span>` : ''}${this.elementSummary}
                 </div>`
              : `<div class="hint-text">Hover over any element & click to inspect</div>`
          }
          ${
            this.suggestedName
              ? `<div class="suggested-badge" title="Proposed Object Name">✓ ${this.suggestedName}</div>`
              : ''
          }
          ${
            this.capabilities && this.capabilities.length > 0
              ? `<div class="caps-badge" title="Capabilities">${this.capabilities.slice(0, 3).join(' • ')}</div>`
              : ''
          }
        </div>

        <div class="toast-banner" id="oa-spy-hud-toast"></div>

        <div class="controls-row">
          ${
            isInspecting
              ? `<button type="button" class="btn" id="oa-spy-pause-btn" title="Pause element inspection">⏸ Pause</button>`
              : isPaused
              ? `<button type="button" class="btn btn-cyan" id="oa-spy-resume-btn" title="Resume inspection">▶ Resume</button>`
              : isSelected
              ? `<button type="button" class="btn btn-emerald" id="oa-spy-reinspect-btn" title="Inspect another element">↺ Re-inspect</button>`
              : ''
          }
          <button type="button" class="btn btn-close" id="oa-spy-close-btn" title="Close Object Spy">✕</button>
        </div>
      </div>
    `;

    this.bindEvents();
  }

  private bindEvents(): void {
    if (!this.shadow) return;

    // Draggable header
    const header = this.shadow.getElementById('oa-spy-hud-header');
    if (header) {
      header.addEventListener('mousedown', (e: MouseEvent) => {
        if (e.button !== 0) return;
        this.isDragging = true;
        this.dragStartX = e.clientX - this.posX;
        this.dragStartY = e.clientY - this.posY;

        const onMouseMove = (moveEvent: MouseEvent) => {
          if (!this.isDragging) return;
          const container = this.shadow?.getElementById('oa-spy-hud-container');
          const width = container?.offsetWidth || 280;
          const height = container?.offsetHeight || 100;

          const maxLeft = Math.max(10, window.innerWidth - width - 10);
          const maxTop = Math.max(10, window.innerHeight - height - 10);

          this.posX = Math.max(10, Math.min(maxLeft, moveEvent.clientX - this.dragStartX));
          this.posY = Math.max(10, Math.min(maxTop, moveEvent.clientY - this.dragStartY));

          if (container) {
            container.style.left = `${this.posX}px`;
            container.style.top = `${this.posY}px`;
          }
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

    // Buttons
    this.shadow.getElementById('oa-spy-pause-btn')?.addEventListener('click', (e) => {
      e.stopPropagation();
      this.callbacks.onPause();
    });

    this.shadow.getElementById('oa-spy-resume-btn')?.addEventListener('click', (e) => {
      e.stopPropagation();
      this.callbacks.onResume();
    });

    this.shadow.getElementById('oa-spy-reinspect-btn')?.addEventListener('click', (e) => {
      e.stopPropagation();
      this.callbacks.onClearSelection();
    });

    this.shadow.getElementById('oa-spy-close-btn')?.addEventListener('click', (e) => {
      e.stopPropagation();
      this.callbacks.onClose();
    });
  }
}

