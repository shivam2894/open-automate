import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type { ActionCategoryId, ActionParameter, BrowserAction } from './executionEngineTypes';

const REF_ACTION_TYPE = {
  path: 'execution-core/src/main/java/com/openautomate/model/ActionType.java',
  symbol: 'ActionType',
  lineRange: { start: 7, end: 101 },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType: 'entity' as const,
};

const REF_STEP_EXECUTOR = {
  path: 'execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java',
  symbol: 'StepExecutor.executeStep',
  lineRange: { start: 373, end: 554 },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType: 'service' as const,
};

function makeAction(
  actionType: string,
  category: ActionCategoryId,
  purpose: string,
  requiresLocator: boolean,
  implementationHandler: string,
  parameters: readonly ActionParameter[] = [],
  errorConditions: readonly string[] = ['LocatorResolutionException', 'PlaywrightException']
): BrowserAction {
  return {
    id: `act-${actionType.toLowerCase()}`,
    actionType,
    category,
    purpose,
    requiresLocator,
    parameters,
    implementationHandler,
    outputResult: 'StepExecutionResult (PASSED | FAILED | ERROR)',
    errorConditions,
    sourceRefs: [REF_ACTION_TYPE, REF_STEP_EXECUTOR],
    testRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java',
        suiteName: 'StepExecutorTest',
        scope: 'execution-core',
        verifies: 'Action dispatch and result status',
      },
    ],
    evidenceStatus: 'verified',
  };
}

export const BROWSER_ACTIONS: readonly BrowserAction[] = [
  // 1. Navigation
  makeAction('OPEN_URL', 'Navigation', 'Navigates the active page to a target URL.', false, 'StepExecutor.executeOpenUrl', [
    { name: 'url', required: true, description: 'Destination HTTP/HTTPS URL' },
  ]),

  // 2. Click & Interaction
  makeAction('CLICK', 'Click & Interaction', 'Clicks a resolved target element.', true, 'StepExecutor.executeClick'),
  makeAction('DOUBLE_CLICK', 'Click & Interaction', 'Double-clicks a resolved target element.', true, 'StepExecutor.executeDoubleClick'),
  makeAction('RIGHT_CLICK', 'Click & Interaction', 'Context-clicks (right-clicks) a resolved target element.', true, 'StepExecutor.executeRightClick'),
  makeAction('HOVER', 'Click & Interaction', 'Moves pointer over a resolved target element.', true, 'StepExecutor.executeHover'),
  makeAction('DRAG_TO', 'Click & Interaction', 'Drags source element to a target element.', true, 'StepExecutor.executeDragTo', [
    { name: 'targetElementId', required: true, description: 'Destination TestObject ID' },
  ]),
  makeAction('SCROLL_PAGE', 'Click & Interaction', 'Scrolls the page or element into view.', false, 'StepExecutor.executeScrollPage', [
    { name: 'direction', required: false, description: 'Scroll direction or coordinates' },
  ]),
  makeAction('PRESS_KEY', 'Click & Interaction', 'Presses a keyboard key or shortcut (validated by KeyboardKeyValidator).', false, 'StepExecutor.executePressKey', [
    { name: 'key', required: true, description: 'Playwright key name (e.g., Enter, Tab, Control+A)' },
  ]),

  // 3. Text & Forms
  makeAction('SET_TEXT', 'Text & Forms', 'Fills text into an input/textarea.', true, 'StepExecutor.executeSetText', [
    { name: 'text', required: true, description: 'Text value to fill' },
  ]),
  makeAction('CLEAR_TEXT', 'Text & Forms', 'Clears the value of an input/textarea.', true, 'StepExecutor.executeClearText'),
  makeAction('SELECT_OPTION', 'Text & Forms', 'Selects an option in a native <select> element.', true, 'StepExecutor.executeSelectOption', [
    { name: 'option', required: true, description: 'Option value or label' },
  ]),
  makeAction('SELECT_CUSTOM_OPTION', 'Text & Forms', 'Selects an option in a custom non-native dropdown.', true, 'StepExecutor.executeSelectCustomOption', [
    { name: 'option', required: true, description: 'Visible option text/value' },
  ]),

  // 4. Checkbox & Radio
  makeAction('CHECK', 'Checkbox & Radio', 'Checks a checkbox element.', true, 'StepExecutor.executeCheck'),
  makeAction('UNCHECK', 'Checkbox & Radio', 'Unchecks a checkbox element.', true, 'StepExecutor.executeUncheck'),
  makeAction('SET_CHECKED', 'Checkbox & Radio', 'Sets checkbox checked state explicitly.', true, 'StepExecutor.executeSetChecked', [
    { name: 'checked', required: true, description: 'Boolean target state' },
  ]),
  makeAction('SELECT_RADIO', 'Checkbox & Radio', 'Selects a radio button option.', true, 'StepExecutor.executeSelectRadio'),

  // 5. HTML5 Controls
  makeAction('SET_RANGE_VALUE', 'HTML5 Controls', 'Sets an <input type="range"> value.', true, 'StepExecutor.executeSetRangeValue', [
    { name: 'value', required: true, description: 'Numeric range value' },
  ]),
  makeAction('SET_COLOR', 'HTML5 Controls', 'Sets an <input type="color"> hex value.', true, 'StepExecutor.executeSetColor', [
    { name: 'color', required: true, description: 'Hex color string' },
  ]),
  makeAction('SET_DATE_TIME', 'HTML5 Controls', 'Sets a date/time/datetime-local input value.', true, 'StepExecutor.executeSetDateTime', [
    { name: 'value', required: true, description: 'ISO date/time string' },
  ]),

  // 6. File Upload & Download
  makeAction('UPLOAD_FILE', 'File Upload & Download', 'Sets file(s) on an <input type="file">.', true, 'StepExecutor.executeUploadFile', [
    { name: 'filePath', required: true, description: 'Validated project resource relative path' },
  ]),
  makeAction('SELECT_FILE_CHOOSER', 'File Upload & Download', 'Handles Playwright FileChooser dialog triggered by click.', true, 'StepExecutor.executeSelectFileChooser', [
    { name: 'filePath', required: true, description: 'Validated project resource relative path' },
  ]),
  makeAction('DOWNLOAD_FILE', 'File Upload & Download', 'Triggers and captures download via DownloadArtifactSink.', true, 'StepExecutor.executeDownloadFile', [
    { name: 'expectedFileName', required: false, description: 'Optional expected filename validation' },
  ]),

  // 7. Dialogs, Tabs & Frames
  makeAction('HANDLE_DIALOG', 'Dialogs, Tabs & Frames', 'Arms BrowserDialogManager expectation (accept/dismiss) for alert/confirm/prompt.', false, 'StepExecutor.executeHandleDialog', [
    { name: 'dialogAction', required: true, description: 'accept or dismiss' },
  ]),
  makeAction('SWITCH_TAB', 'Dialogs, Tabs & Frames', 'Switches active page via BrowserTabManager (50ms polling).', false, 'StepExecutor.executeSwitchTab', [
    { name: 'title', required: false, description: 'Exact case-insensitive tab title or urlPattern' },
  ]),
  makeAction('CLOSE_TAB', 'Dialogs, Tabs & Frames', 'Closes a tab and applies deterministic active-tab reversion.', false, 'StepExecutor.executeCloseTab'),
  makeAction('SWITCH_TO_MAIN_TAB', 'Dialogs, Tabs & Frames', 'Switches active page back to "main".', false, 'StepExecutor.executeSwitchToMainTab'),
  makeAction('SWITCH_FRAME', 'Dialogs, Tabs & Frames', 'Pushes an iframe onto BrowserFrameManager per-tab frame stack.', true, 'StepExecutor.executeSwitchFrame'),
  makeAction('SWITCH_TO_PARENT_FRAME', 'Dialogs, Tabs & Frames', 'Pops one level from BrowserFrameManager frame stack.', false, 'StepExecutor.executeSwitchToParentFrame'),

  // 8. Waits (13)
  makeAction('WAIT_FOR_ELEMENT_VISIBLE', 'Waits', 'Waits until target element is visible.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ELEMENT_HIDDEN', 'Waits', 'Waits until target element is hidden.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ELEMENT_PRESENT', 'Waits', 'Waits until target element is attached in DOM.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ELEMENT_ABSENT', 'Waits', 'Waits until target element is detached/absent.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ELEMENT_ENABLED', 'Waits', 'Waits until target element is enabled.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ELEMENT_DISABLED', 'Waits', 'Waits until target element is disabled.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ELEMENT_STABLE', 'Waits', 'Waits until target element bounding box stabilizes.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_TEXT', 'Waits', 'Waits until element text matches expected condition.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_ATTRIBUTE', 'Waits', 'Waits until element attribute matches expected value.', true, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_URL', 'Waits', 'Waits until page URL matches expected string/regex.', false, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_PAGE_READINESS', 'Waits', 'Waits for document readiness / load state.', false, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_FUNCTION', 'Waits', 'Polls a browser JS predicate until truthy.', false, 'WaitActionHandler.executeWaitStep'),
  makeAction('WAIT_FOR_NETWORK_RESPONSE', 'Waits', 'Waits for a matching HTTP response.', false, 'WaitActionHandler.executeWaitStep'),

  // 9. Assertions (17)
  makeAction('VERIFY_ELEMENT_PRESENT', 'Assertions', 'Asserts element is present in DOM.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ELEMENT_NOT_PRESENT', 'Assertions', 'Asserts element is absent from DOM.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ELEMENT_VISIBLE', 'Assertions', 'Asserts element is visible.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ELEMENT_NOT_VISIBLE', 'Assertions', 'Asserts element is not visible.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ELEMENT_ENABLED', 'Assertions', 'Asserts element is enabled.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ELEMENT_DISABLED', 'Assertions', 'Asserts element is disabled.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_CHECKED', 'Assertions', 'Asserts checkbox is checked.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_NOT_CHECKED', 'Assertions', 'Asserts checkbox is unchecked.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_RADIO_SELECTED', 'Assertions', 'Asserts radio button is selected.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_RADIO_NOT_SELECTED', 'Assertions', 'Asserts radio button is not selected.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_SELECTED_OPTION', 'Assertions', 'Asserts selected option in dropdown.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_TEXT', 'Assertions', 'Asserts element text matches expected text.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ATTRIBUTE', 'Assertions', 'Asserts element attribute matches expected value.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_INPUT_VALUE', 'Assertions', 'Asserts input field value matches expected value.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_ELEMENT_COUNT', 'Assertions', 'Asserts matched element count.', true, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_PAGE_TITLE', 'Assertions', 'Asserts page title.', false, 'AssertionActionHandler.executeAssertionStep'),
  makeAction('VERIFY_URL', 'Assertions', 'Asserts current page URL.', false, 'AssertionActionHandler.executeAssertionStep'),

  // 10. Advanced Elements (9)
  makeAction('SET_CONTENTEDITABLE_TEXT', 'Advanced Elements', 'Edits rich-text contenteditable element.', true, 'ContenteditableStrategyHandler'),
  makeAction('FORMAT_RICH_TEXT', 'Advanced Elements', 'Applies formatting command to rich-text editor.', true, 'RichTextFormattingHandler'),
  makeAction('SELECT_COMBOBOX_OPTION', 'Advanced Elements', 'Selects option in ARIA/custom combobox.', true, 'ComboboxStrategyHandler'),
  makeAction('SELECT_CALENDAR_DATE', 'Advanced Elements', 'Selects date in calendar widget.', true, 'CalendarStrategyHandler'),
  makeAction('SET_SLIDER_VALUE', 'Advanced Elements', 'Adjusts ARIA/custom slider value.', true, 'SliderStrategyHandler'),
  makeAction('INTERACT_TABLE_CELL', 'Advanced Elements', 'Interacts with structured table/grid cell.', true, 'TableGridStrategyHandler'),
  makeAction('EXPAND_TREE_NODE', 'Advanced Elements', 'Expands an ARIA/DOM tree node.', true, 'TreeExpandStrategyHandler'),
  makeAction('SELECT_TREE_NODE', 'Advanced Elements', 'Selects an ARIA/DOM tree node.', true, 'TreeSelectStrategyHandler'),
  makeAction('SCROLL_TO_VIRTUAL_ITEM', 'Advanced Elements', 'Scrolls virtualized list to reveal target item.', true, 'VirtualizedListStrategyHandler'),

  // 11. Browser Permissions & Network (4)
  makeAction('MOCK_NETWORK_RESPONSE', 'Browser Permissions & Network', 'Intercepts matching routes with mocked status/body.', false, 'NetworkRouteStrategyHandler.handle'),
  makeAction('CLEAR_NETWORK_MOCKS', 'Browser Permissions & Network', 'Clears registered Playwright route mocks.', false, 'NetworkRouteStrategyHandler.handle'),
  makeAction('GRANT_PERMISSIONS', 'Browser Permissions & Network', 'Grants browser permissions on BrowserContext.', false, 'BrowserPermissionStrategyHandler.handle'),
  makeAction('CLEAR_PERMISSIONS', 'Browser Permissions & Network', 'Clears granted permissions on BrowserContext.', false, 'BrowserPermissionStrategyHandler.handle'),

  // 12. Human-in-the-Loop Interactive Checkpoint (1)
  makeAction('PAUSE_FOR_USER', 'Waits', 'Pauses Grid execution in WAITING_FOR_USER state until user resumes (with optional file upload bound to outputVariable).', false, 'StepExecutor.executePauseForUser'),
];
