import { beforeEach, describe, expect, it } from 'vitest';
import {
  handleServiceWorkerMessage,
  recordTabOrWindowSwitch,
} from '../background/service-worker';
import {
  _resetMemoryStore,
  getSessionBuffer,
  initSessionBuffer,
  saveSessionBuffer,
} from '../common/storage';

describe('Native Dialog Interception & Multi-Tab/Window Recording Tests', () => {
  beforeEach(async () => {
    _resetMemoryStore();
  });

  function dispatchMessage(
    message: unknown,
    sender?: Partial<chrome.runtime.MessageSender>
  ): Promise<any> {
    return new Promise((resolve) => {
      handleServiceWorkerMessage(
        message,
        sender as chrome.runtime.MessageSender,
        (res) => resolve(res)
      );
    });
  }

  it('coalesces preceding CLICK + HANDLE_DIALOG into an Atomic HANDLE_DIALOG step', async () => {
    await initSessionBuffer('rec_dialog_1', 101, 'https://example.com/form');

    const clickRes = await dispatchMessage(
      {
        type: 'RECORDER_EVENT',
        payload: {
          action: 'CLICK',
          targetDescription: 'button: "Delete"',
          suggestedObjectName: 'btn_delete',
          locators: [{ strategy: 'ROLE', value: 'button[name="Delete"]', score: 90 }],
          timestamp: 1000,
        },
      },
      { tab: { id: 101 } as any }
    );
    expect(clickRes.success).toBe(true);

    const dialogRes = await dispatchMessage(
      {
        type: 'RECORDER_EVENT',
        payload: {
          action: 'HANDLE_DIALOG',
          operation: 'ACCEPT',
          targetDescription: 'Handle confirm (ACCEPT)',
          parameters: {
            operation: 'ACCEPT',
            dialogType: 'CONFIRM',
            expectedMessage: 'Are you sure?',
            messageMatchMode: 'EQUALS',
          },
          timestamp: 2500,
        },
      },
      { tab: { id: 101 } as any }
    );
    expect(dialogRes.success).toBe(true);
    expect(dialogRes.isUpdate).toBe(true);

    const buffer = await getSessionBuffer();
    expect(buffer?.steps.length).toBe(1);
    expect(buffer?.steps[0].action).toBe('HANDLE_DIALOG');
    expect(buffer?.steps[0].locators?.[0]?.value).toBe('button[name="Delete"]');
    expect(buffer?.steps[0].parameters?.operation).toBe('ACCEPT');
    expect(buffer?.steps[0].parameters?.dialogType).toBe('CONFIRM');
    expect(buffer?.steps[0].parameters?.expectedMessage).toBe('Are you sure?');
  });

  it('pre-arms HANDLE_DIALOG before a non-CLICK trigger step', async () => {
    await initSessionBuffer('rec_dialog_2', 101, 'https://example.com/form');

    await dispatchMessage(
      {
        type: 'RECORDER_EVENT',
        payload: {
          action: 'SET_TEXT',
          textValue: 'invalid',
          targetDescription: 'input [code]',
          locators: [{ strategy: 'CSS', value: '#code', score: 85 }],
          timestamp: 1000,
        },
      },
      { tab: { id: 101 } as any }
    );

    await dispatchMessage(
      {
        type: 'RECORDER_EVENT',
        payload: {
          action: 'HANDLE_DIALOG',
          operation: 'ACCEPT',
          targetDescription: 'Handle alert (ACCEPT)',
          parameters: {
            operation: 'ACCEPT',
            dialogType: 'ALERT',
            expectedMessage: 'Invalid code',
            messageMatchMode: 'EQUALS',
          },
          timestamp: 1800,
        },
      },
      { tab: { id: 101 } as any }
    );

    const buffer = await getSessionBuffer();
    expect(buffer?.steps.length).toBe(2);
    expect(buffer?.steps[0].action).toBe('HANDLE_DIALOG');
    expect(buffer?.steps[1].action).toBe('SET_TEXT');
  });

  it('tracks child tab/window switches, accepts events from tracked tabs, and switches back to main tab', async () => {
    const buf = await initSessionBuffer('rec_tabs_1', 101, 'https://example.com/main');
    buf.trackedTabIds = [101, 202];
    await saveSessionBuffer(buf);

    // Switch to child tab/window 202
    await recordTabOrWindowSwitch(202, { id: 202, title: 'Popup Window', url: 'https://example.com/popup' } as chrome.tabs.Tab);

    // Record a click inside child tab/window 202
    const childClick = await dispatchMessage(
      {
        type: 'RECORDER_EVENT',
        payload: {
          action: 'CLICK',
          targetDescription: 'button: "Confirm"',
          locators: [{ strategy: 'ROLE', value: 'button[name="Confirm"]', score: 90 }],
          timestamp: Date.now(),
        },
      },
      { tab: { id: 202 } as any }
    );
    expect(childClick.success).toBe(true);

    // Unrelated tab 999 must still be rejected
    const rogueClick = await dispatchMessage(
      {
        type: 'RECORDER_EVENT',
        payload: {
          action: 'CLICK',
          targetDescription: 'button: "Evil"',
          locators: [{ strategy: 'CSS', value: '#evil', score: 60 }],
          timestamp: Date.now(),
        },
      },
      { tab: { id: 999 } as any }
    );
    expect(rogueClick.success).toBe(false);

    // Switch back to main tab 101
    await recordTabOrWindowSwitch(101, { id: 101, title: 'Main Page', url: 'https://example.com/main' } as chrome.tabs.Tab);

    const updated = await getSessionBuffer();
    expect(updated?.steps.map((s) => s.action)).toEqual([
      'SWITCH_TAB',
      'CLICK',
      'SWITCH_TO_MAIN_TAB',
    ]);
    expect(updated?.steps[0].parameters?.tabIndex).toBe(1);
    expect(updated?.steps[0].parameters?.title).toBe('Popup Window');
  });
});
