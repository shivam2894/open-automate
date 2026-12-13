# OpenAutomate Chrome Web Store Submission Kit

## 1. Visual Assets (Exact Chrome Web Store Dimensions)
- **Store Icon (`128×128` PNG):** `extension/store-assets/store-icon-128x128.png`
- **Small Promo Tile (`440×280` PNG):** `extension/store-assets/small-promo-440x280.png`
- **Marquee Promo Tile (`1400×560` PNG):** `extension/store-assets/marquee-1400x560.png`
- **Extension Package ZIP:** `extension/dist/openautomate-extension.zip`
- **Screenshots (`1280×800` or `640×400` PNG/JPEG — add 2–5 from your browser):**
  1. Extension popup paired with OpenAutomate
  2. Web Recorder floating HUD recording steps on a target web app
  3. Object Spy highlighting an element & showing generated locators in OpenAutomate
  4. Importing recorded steps into a Test Case

---

## 2. Store Listing Copy

- **Extension Name:** `OpenAutomate Test Recorder & Object Spy`
- **Summary (≤ 132 chars):**
  `Interactive Web Recorder and Object Spy for the OpenAutomate Test Automation Platform.`
- **Category:** `Developer Tools`
- **Language:** `English`

### Detailed Description
```text
OpenAutomate Test Recorder & Object Spy connects your Chrome browser directly to the OpenAutomate Test Automation Platform so QA engineers and developers can inspect web elements and record end-to-end browser tests without writing boilerplate code.

KEY FEATURES
• Web Recorder: Capture clicks, typing, dropdown selections, checkboxes, radio buttons, hovers, navigation, and form submissions as structured test steps in real time.
• Object Spy: Hover and click any element on a target web page to inspect its attributes and generate prioritized, resilient locators (TEST_ID, ROLE, LABEL, PLACEHOLDER, TEXT, CSS, XPath).
• Privacy-First Recording: Sensitive fields (passwords, OTPs, tokens) are automatically masked locally in the browser extension before steps are buffered or sent to OpenAutomate.
• Explicit Origin Pairing: The extension only communicates with the OpenAutomate instance you explicitly pair and approve from the extension popup.
• Non-Intrusive Floating HUD: Pause, resume, stop, or discard recordings directly from the active target tab.

HOW TO USE
1. Open your OpenAutomate workspace and click "Pair Extension" in Web Spy or Web Recorder.
2. Approve the pairing request in the OpenAutomate extension popup.
3. Navigate to the web application you want to test and launch Web Recorder or Object Spy.
4. Export recorded steps or captured objects straight into your OpenAutomate Test Cases and Object Repository.
```

---

## 3. Permission Justifications (Privacy Practices Tab)

- **Single Purpose Description:**
  `Allows QA engineers and developers to record browser interactions and inspect DOM elements (generating Playwright-compatible locators) for the OpenAutomate Test Automation Platform.`

- **`host_permissions` (`http://*/*`, `https://*/*`):**
  `QA testers use Web Recorder and Object Spy to test arbitrary web applications (including staging, internal, and localhost apps). Scripts are only injected into a user-selected target tab after the user explicitly starts a recording or spy session.`

- **`activeTab`:**
  `Allows inspecting or recording on the user's active browser tab when explicitly initiated by the user.`

- **`scripting`:**
  `Dynamically injects the recorder (recorder-agent.js) or object spy (spy-agent.js) content script only into the target tab while an active recording/spy session is running.`

- **`tabs`:**
  `Tracks the active recording/spy target tab across page navigations and redirects so recording continues seamlessly without capturing unrelated tabs.`

- **`storage`:**
  `Persists the user-approved OpenAutomate pairing origin and temporary local step buffer inside chrome.storage.local.`

- **Remote Code:** `No, I am not using Remote Code` (all JS is bundled inside `extension/dist/`).

---

## 4. Reviewer Notes (Crucial for Manual Review)
```text
This extension is a companion tool for the OpenAutomate Test Automation Platform (https://egov-oam.pune.cdac.in).
1. Install the extension and sign in to OpenAutomate using the provided test credentials:
   - URL: https://egov-oam.pune.cdac.in
   - Username: <provide a non-admin demo account>
   - Password: <provide demo password>
2. Open any project -> Web Spy or Web Recorder -> click "Pair Extension" -> approve in the extension popup.
3. Open any test website (e.g. https://example.com or https://www.saucedemo.com) and click "Launch Object Spy" or "Start Recording" to verify element inspection and step capture.
```
