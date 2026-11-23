import { beforeEach, describe, expect, it } from 'vitest';
import { JSDOM } from 'jsdom';
import {
  detectElementArchetype,
  extractMetadata,
  generateLocatorCandidates,
  suggestObjectName,
} from '../content/locator-engine';
import {
  handleServiceWorkerMessage,
} from '../background/service-worker';
import {
  _resetMemoryStore,
  getSessionBuffer,
  saveSessionBuffer,
} from '../common/storage';
import type { RecordedStepItem } from '../common/types';

describe('Phase 9 Stage B5: Advanced Element Archetypes & Semantic Recording', () => {
  let dom: JSDOM;
  let document: Document;
  let window: any;

  beforeEach(() => {
    _resetMemoryStore();
    dom = new JSDOM('<!DOCTYPE html><html><body></body></html>', {
      url: 'https://app.example.com/workspace',
    });
    document = dom.window.document;
    window = dom.window;

    // Attach globals for locator-engine evaluation
    (global as any).document = document;
    (global as any).window = window;
    (global as any).HTMLElement = dom.window.HTMLElement;
    (global as any).HTMLInputElement = dom.window.HTMLInputElement;
    (global as any).Node = dom.window.Node;
    (global as any).XPathResult = dom.window.XPathResult;
    (global as any).CSS = {
      escape: (val: string) => val.replace(/([!"#$%&'()*+,.\/:;<=>?@[\\\]^`{|}~])/g, '\\$1'),
    };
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

  describe('1. Archetype Detection', () => {
    it('should detect COMBOBOX archetype on W3C ARIA combobox', () => {
      document.body.innerHTML = `
        <div id="cbo-container" role="combobox" aria-expanded="false" aria-haspopup="listbox" aria-autocomplete="list">
          <input type="text" id="cbo-input" aria-label="Country Selector" />
        </div>
      `;
      const el = document.getElementById('cbo-container') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('COMBOBOX');
      expect(result.capabilities).toContain('SELECT_COMBOBOX_OPTION');
      expect(result.capabilities).toContain('OPEN');
    });

    it('should detect RICH_TEXT archetype on contenteditable and ProseMirror editors', () => {
      document.body.innerHTML = `
        <div id="editor" contenteditable="true" class="ProseMirror" role="textbox" aria-multiline="true">
          <p>Initial rich text content</p>
        </div>
      `;
      const el = document.getElementById('editor') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('RICH_TEXT');
      expect(result.capabilities).toContain('SET_CONTENTEDITABLE_TEXT');
      expect(result.capabilities).toContain('FORMAT_RICH_TEXT');
      expect(result.context.editorType).toBe('prosemirror');
    });

    it('should detect CALENDAR archetype on date cells', () => {
      document.body.innerHTML = `
        <div class="ant-picker-panel">
          <table>
            <tbody>
              <tr>
                <td id="date-cell" class="ant-picker-cell" data-date="2026-11-21" title="2026-11-21">
                  <div class="ant-picker-cell-inner">21</div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      `;
      const el = document.getElementById('date-cell') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('CALENDAR');
      expect(result.capabilities).toContain('SELECT_CALENDAR_DATE');
      expect(result.context.date).toBe('2026-11-21');
    });

    it('should detect SLIDER archetype on native range inputs and ARIA sliders', () => {
      document.body.innerHTML = `
        <input type="range" id="price-slider" min="10" max="500" value="150" aria-label="Price Filter" />
      `;
      const el = document.getElementById('price-slider') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('SLIDER');
      expect(result.capabilities).toContain('SET_SLIDER_VALUE');
      expect(result.context.min).toBe(10);
      expect(result.context.max).toBe(500);
      expect(result.context.currentValue).toBe(150);
    });

    it('should detect TABLE_CELL archetype and extract row/column indices and headers', () => {
      document.body.innerHTML = `
        <table id="test-grid">
          <thead>
            <tr>
              <th>ID</th>
              <th>Username</th>
              <th>Status</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>101</td>
              <td id="target-cell">john_doe</td>
              <td>Active</td>
            </tr>
          </tbody>
        </table>
      `;
      const el = document.getElementById('target-cell') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('TABLE_CELL');
      expect(result.capabilities).toContain('INTERACT_TABLE_CELL');
      expect(result.context.rowIndex).toBe(1); // Row 1 in table query
      expect(result.context.columnIndex).toBe(1); // Column 1 (0-indexed: Username)
      expect(result.context.columnHeader).toBe('Username');
    });

    it('should detect TREE_NODE archetype and compute hierarchical nodePath', () => {
      document.body.innerHTML = `
        <ul role="tree" aria-label="Document Tree">
          <li role="treeitem" aria-label="Workspace" aria-expanded="true">
            <span>Workspace</span>
            <ul role="group">
              <li role="treeitem" aria-label="Projects" aria-expanded="true">
                <span>Projects</span>
                <ul role="group">
                  <li id="leaf-node" role="treeitem" aria-label="OpenAutomate.ts">
                    <span>OpenAutomate.ts</span>
                  </li>
                </ul>
              </li>
            </ul>
          </li>
        </ul>
      `;
      const el = document.getElementById('leaf-node') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('TREE_NODE');
      expect(result.capabilities).toContain('SELECT_TREE_NODE');
      expect(result.capabilities).toContain('EXPAND_TREE_NODE');
      expect(result.context.nodePath).toEqual(['Workspace', 'Projects', 'OpenAutomate.ts']);
    });

    it('should detect VIRTUAL_LIST archetype on feeds or virtualized containers', () => {
      document.body.innerHTML = `
        <div id="vlist" role="feed" data-virtual-list="true" class="react-window virtualized-list">
          <div class="virtual-row">Row 1</div>
          <div class="virtual-row">Row 2</div>
        </div>
      `;
      const el = document.getElementById('vlist') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('VIRTUAL_LIST');
      expect(result.capabilities).toContain('SCROLL_TO_VIRTUAL_ITEM');
    });

    it('should classify normal buttons as STANDARD', () => {
      document.body.innerHTML = `
        <button id="submit-btn" type="submit">Submit Order</button>
      `;
      const el = document.getElementById('submit-btn') as HTMLElement;
      const result = detectElementArchetype(el);

      expect(result.archetype).toBe('STANDARD');
      expect(result.capabilities).toContain('CLICK');
    });
  });

  describe('2. Suggested Object Names by Archetype', () => {
    it('should assign archetype prefixes to suggested object names', () => {
      // Combobox -> cbo_
      const cboMeta = { tagName: 'div', role: 'combobox', accessibleName: 'Country', archetype: 'COMBOBOX' } as any;
      expect(suggestObjectName(cboMeta)).toBe('cbo_country');

      // Rich text -> editor_
      const editorMeta = { tagName: 'div', role: 'textbox', accessibleName: 'Bio Content', archetype: 'RICH_TEXT' } as any;
      expect(suggestObjectName(editorMeta)).toBe('editor_bio_content');

      // Calendar -> cal_
      const calMeta = { tagName: 'td', accessibleName: '21', archetype: 'CALENDAR', compositeContext: { date: '2026-11-21' } } as any;
      expect(suggestObjectName(calMeta)).toBe('cal_date_2026-11-21');

      // Slider -> sld_
      const sldMeta = { tagName: 'input', type: 'range', accessibleName: 'Volume', archetype: 'SLIDER' } as any;
      expect(suggestObjectName(sldMeta)).toBe('sld_volume');

      // Table cell -> cell_
      const cellMeta = {
        tagName: 'td',
        archetype: 'TABLE_CELL',
        compositeContext: { rowIndex: 2, columnIndex: 3, columnHeader: 'Price' },
      } as any;
      expect(suggestObjectName(cellMeta)).toBe('cell_price_r2');

      // Tree node -> node_
      const nodeMeta = {
        tagName: 'li',
        role: 'treeitem',
        archetype: 'TREE_NODE',
        compositeContext: { nodePath: ['Root', 'Docs', 'Setup.md'] },
      } as any;
      expect(suggestObjectName(nodeMeta)).toBe('node_docs_setup_md');

      // Virtual list -> vlist_
      const vlistMeta = { tagName: 'div', role: 'feed', accessibleName: 'Activity Log', archetype: 'VIRTUAL_LIST' } as any;
      expect(suggestObjectName(vlistMeta)).toBe('vlist_activity_log');
    });
  });

  describe('3. Multi-Strategy Locator Generation for Composite Elements', () => {
    it('should generate table cell coordinates and semantic locators', () => {
      document.body.innerHTML = `
        <table>
          <tbody>
            <tr>
              <td>A</td><td>B</td>
            </tr>
            <tr>
              <td>C</td><td id="target">Target Value</td>
            </tr>
          </tbody>
        </table>
      `;
      const el = document.getElementById('target') as HTMLElement;
      const meta = extractMetadata(el);
      const candidates = generateLocatorCandidates(el, meta);

      expect(candidates.length).toBeGreaterThan(0);
      const cellCandidate = candidates.find((c) => c.value.includes('nth-of-type'));
      expect(cellCandidate).toBeDefined();
      expect(cellCandidate?.strategy).toBe('CSS');
      expect(cellCandidate?.value).toBe('tr:nth-of-type(2) > td:nth-of-type(2)');
    });

    it('should generate calendar date attribute locators', () => {
      document.body.innerHTML = `
        <div class="calendar">
          <button data-date="2026-11-21" id="date-btn">21</button>
        </div>
      `;
      const el = document.getElementById('date-btn') as HTMLElement;
      const meta = extractMetadata(el);
      const candidates = generateLocatorCandidates(el, meta);

      const dateCandidate = candidates.find((c) => c.value.includes('data-date'));
      expect(dateCandidate).toBeDefined();
      expect(dateCandidate?.value).toBe('[data-date="2026-11-21"]');
    });
  });

  describe('4. Service Worker Event Coalescing & Phase 9 Action Handling', () => {
    beforeEach(async () => {
      await saveSessionBuffer({
        sessionId: 'test_session_b5',
        tabId: 101,
        targetUrl: 'https://app.example.com',
        status: 'RECORDING',
        steps: [],
        sequenceCounter: 0,
        recordingStartTime: Date.now(),
      });
    });

    it('should coalesce consecutive SET_CONTENTEDITABLE_TEXT inputs in-place', async () => {
      const step1: Partial<RecordedStepItem> = {
        action: 'SET_CONTENTEDITABLE_TEXT',
        elementSignature: 'div:editor:rich:textbox:',
        textValue: 'Hello',
        targetDescription: 'Rich Editor',
        parameters: { text: 'Hello', clearFirst: true },
      };

      const res1 = await dispatchMessage(
        { type: 'RECORDER_EVENT', payload: step1 },
        { tab: { id: 101 } as any }
      );
      expect(res1.success).toBe(true);
      expect(res1.stepCount).toBe(1);

      // Typing more in the same editor
      const step2: Partial<RecordedStepItem> = {
        action: 'SET_CONTENTEDITABLE_TEXT',
        elementSignature: 'div:editor:rich:textbox:',
        textValue: 'Hello World',
        targetDescription: 'Rich Editor',
        parameters: { text: 'Hello World', clearFirst: true },
      };

      const res2 = await dispatchMessage(
        { type: 'RECORDER_EVENT', payload: step2 },
        { tab: { id: 101 } as any }
      );
      expect(res2.success).toBe(true);
      expect(res2.stepCount).toBe(1); // Coalesced in place!
      expect(res2.isUpdate).toBe(true);

      const buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(1);
      expect(buffer?.steps[0].textValue).toBe('Hello World');
    });

    it('should coalesce consecutive SET_SLIDER_VALUE events in-place', async () => {
      const step1: Partial<RecordedStepItem> = {
        action: 'SET_SLIDER_VALUE',
        elementSignature: 'input:volume:slider:range:',
        targetValue: 20,
        value: 20,
        targetDescription: 'Volume Slider',
        parameters: { targetValue: 20 },
      };

      const res1 = await dispatchMessage(
        { type: 'RECORDER_EVENT', payload: step1 },
        { tab: { id: 101 } as any }
      );
      expect(res1.success).toBe(true);
      expect(res1.stepCount).toBe(1);

      // Rapidly sliding to 75
      const step2: Partial<RecordedStepItem> = {
        action: 'SET_SLIDER_VALUE',
        elementSignature: 'input:volume:slider:range:',
        targetValue: 75,
        value: 75,
        targetDescription: 'Volume Slider',
        parameters: { targetValue: 75 },
      };

      const res2 = await dispatchMessage(
        { type: 'RECORDER_EVENT', payload: step2 },
        { tab: { id: 101 } as any }
      );
      expect(res2.success).toBe(true);
      expect(res2.stepCount).toBe(1); // Coalesced in place!
      expect(res2.isUpdate).toBe(true);

      const buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(1);
      expect(buffer?.steps[0].targetValue).toBe(75);
    });

    it('should prune preceding generic CLICK when followed by semantic SELECT_COMBOBOX_OPTION', async () => {
      const clickStep: Partial<RecordedStepItem> = {
        action: 'CLICK',
        elementSignature: 'div:country-select:cbo:',
        targetDescription: 'Country Combobox',
      };

      await dispatchMessage(
        { type: 'RECORDER_EVENT', payload: clickStep },
        { tab: { id: 101 } as any }
      );

      const bufferBefore = await getSessionBuffer();
      expect(bufferBefore?.steps.length).toBe(1);

      // Now dispatch semantic SELECT_COMBOBOX_OPTION on same target
      const cboStep: Partial<RecordedStepItem> = {
        action: 'SELECT_COMBOBOX_OPTION',
        elementSignature: 'div:country-select:cbo:',
        targetDescription: 'Country Combobox',
        searchQuery: 'Canada',
        exactMatch: true,
        closeAfterSelect: true,
        parameters: { searchQuery: 'Canada', exactMatch: true, closeAfterSelect: true },
      };

      await dispatchMessage(
        { type: 'RECORDER_EVENT', payload: cboStep },
        { tab: { id: 101 } as any }
      );

      const bufferAfter = await getSessionBuffer();
      // Preceding CLICK pruned; replaced by single semantic SELECT_COMBOBOX_OPTION!
      expect(bufferAfter?.steps.length).toBe(1);
      expect(bufferAfter?.steps[0].action).toBe('SELECT_COMBOBOX_OPTION');
      expect(bufferAfter?.steps[0].searchQuery).toBe('Canada');
    });

    it('should accurately preserve all Phase 9 parameters in session buffer', async () => {
      const steps: Partial<RecordedStepItem>[] = [
        {
          action: 'FORMAT_RICH_TEXT',
          command: 'bold',
          targetDescription: 'Editor',
          parameters: { command: 'bold' },
        },
        {
          action: 'SELECT_CALENDAR_DATE',
          date: '2026-11-21',
          targetDescription: 'Calendar Cell',
          parameters: { date: '2026-11-21' },
        },
        {
          action: 'INTERACT_TABLE_CELL',
          rowIndex: 2,
          columnIndex: 4,
          columnHeader: 'Total',
          operation: 'CLICK',
          targetDescription: 'Table Cell [2, 4]',
          parameters: { rowIndex: 2, columnIndex: 4, operation: 'CLICK' },
        },
        {
          action: 'EXPAND_TREE_NODE',
          nodePath: ['Root', 'Child'],
          desiredState: 'EXPANDED',
          targetDescription: 'Tree Node',
          parameters: { nodePath: ['Root', 'Child'], desiredState: 'EXPANDED' },
        },
        {
          action: 'SELECT_TREE_NODE',
          nodePath: ['Root', 'Child', 'Item'],
          selectionMode: 'SINGLE',
          targetDescription: 'Tree Item',
          parameters: { nodePath: ['Root', 'Child', 'Item'] },
        },
        {
          action: 'SCROLL_TO_VIRTUAL_ITEM',
          maxScrollIterations: 10,
          targetDescription: 'Virtual List',
          parameters: { maxScrollIterations: 10 },
        },
      ];

      for (const step of steps) {
        const res = await dispatchMessage(
          { type: 'RECORDER_EVENT', payload: step },
          { tab: { id: 101 } as any }
        );
        expect(res.success).toBe(true);
      }

      const buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(6);

      expect(buffer?.steps[0].action).toBe('FORMAT_RICH_TEXT');
      expect(buffer?.steps[0].command).toBe('bold');

      expect(buffer?.steps[1].action).toBe('SELECT_CALENDAR_DATE');
      expect(buffer?.steps[1].date).toBe('2026-11-21');

      expect(buffer?.steps[2].action).toBe('INTERACT_TABLE_CELL');
      expect(buffer?.steps[2].rowIndex).toBe(2);
      expect(buffer?.steps[2].columnIndex).toBe(4);
      expect(buffer?.steps[2].columnHeader).toBe('Total');

      expect(buffer?.steps[3].action).toBe('EXPAND_TREE_NODE');
      expect(buffer?.steps[3].nodePath).toEqual(['Root', 'Child']);
      expect(buffer?.steps[3].desiredState).toBe('EXPANDED');

      expect(buffer?.steps[4].action).toBe('SELECT_TREE_NODE');
      expect(buffer?.steps[4].nodePath).toEqual(['Root', 'Child', 'Item']);

      expect(buffer?.steps[5].action).toBe('SCROLL_TO_VIRTUAL_ITEM');
      expect(buffer?.steps[5].maxScrollIterations).toBe(10);
    });
  });
});
