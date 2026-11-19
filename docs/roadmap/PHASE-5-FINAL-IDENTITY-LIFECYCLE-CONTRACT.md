# OpenAutomate — Final Frame Identity & Lifecycle Contract
## Separation of Persisted Locator Identity, Live DOM Identity, and Runtime In-Flight Verification

**Document ID:** `OA-CONTRACT-2026-FRAME-IDENTITY-LIFECYCLE`  
**Authoritative References:** 
- [TestObject.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/model/TestObject.java)
- [BrowserFrameManager.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/BrowserFrameManager.java)
- [PlaywrightLocatorResolver.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java)
- [StepExecutor.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java)
- [PlaywrightFrameResolutionTest.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/test/java/com/openautomate/service/execution/PlaywrightFrameResolutionTest.java)  
**Version:** 1.0.0 (Authoritative Final Release)  
**Date:** November 19, 2026  

---

## 1. Executive Summary & Policy Compliance

Under OpenAutomate's non-negotiable policy of **STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK**, the Phase 5 frame subsystem establishes a rigorous architectural separation between two fundamentally distinct identities:

1. **Persisted Locator Identity**: The durable, repository-persisted locator contract capable of resolving cleanly across brand-new execution sessions, browser restarts, process termination, and page reloads without relying on transient browser DOM expando properties.
2. **Live DOM Identity**: Transient DOM tokens attached dynamically to in-memory DOM nodes during active, in-flight step execution solely to detect element replacement or swapping within the scope of a single step.

Transient tokens must **never** pollute persisted entity fields such as `TestObject.description` or database schemas.

---

## 2. Persisted Locator Identity vs Live DOM Identity

```
+--------------------------------------------------------------------------------------------------+
|                                    OPENAUTOMATE FRAME IDENTITY                                   |
+--------------------------------------------------------------------------------------------------+
|                                                                                                  |
|   1. PERSISTED LOCATOR IDENTITY (DURABLE)                2. LIVE DOM IDENTITY (TRANSIENT)        |
|   ---------------------------------------                --------------------------------        |
|   - Scope: Repository, YAML, DB, Cross-Session           - Scope: In-Flight Step Execution Only   |
|   - Model: TestObject (Schema 2.0)                       - Model: FrameScopeEntry / Runtime JVM  |
|   - Fields: locators (CSS, XPATH, ID, NAME)              - Fields: liveDomToken (UUID expando)   |
|   - TargetScope: ROOT_DOC / EXPLICIT_FRAME_ANCESTRY      - Storage: el.__oa_frame_token in heap  |
|   - description: Human-readable documentation            - Excluded: Excluded from JSON/DB (@JsonIgnore)
|   - Durability: Permanent across browser runs            - Durability: Discarded after step/nav  |
|                                                                                                  |
+--------------------------------------------------------------------------------------------------+
```

### 2.1 The Architectural Defect of Transient Expando Persistence
In early prototypes, when `resolveByFrameIndex` dynamically resolved an iframe container at runtime, a random UUID (`oa-frame-<UUID>`) was stamped onto the iframe element via JavaScript expando (`el.__oa_frame_token = token`), and this transient string was assigned to `TestObject.description`.

This violated the core contract of persistence:
- An expando attached to a DOM node in the browser heap lives only for the lifetime of that specific DOM node in that specific browser process.
- If a TestObject containing an expando token in `description` was persisted to the object repository or database and subsequently executed in a fresh browser session, post-reload, or across worker runs, the browser DOM had never received that expando.
- If locator verification required the expando token to match, every persisted TestObject would falsely fail with `[FRAME_ELEMENT_REPLACED]` upon replay in a fresh browser session.

### 2.2 Canonical Resolution Contract
To resolve this permanently and cleanly:
1. `TestObject.description` is strictly reserved for human-readable notes (e.g. `"Derived container for frame 0"` or `"Main Checkout Iframe"`).
2. `TestObject` defines a `@JsonIgnore private transient String transientDomToken;` field. This field exists purely in JVM memory for the duration of locator derivation and is never serialized to JSON or stored in the database.
3. `BrowserFrameManager.FrameScopeEntry` stores an optional `liveDomToken` parameter:
   ```java
   public FrameScopeEntry(int level, String frameName, String selector, 
                          String expectedUrlPattern, List<TestObjectLocator> locators, 
                          String liveDomToken)
   ```
4. `PlaywrightLocatorResolver.verifyFrameElementIdentity(Page page, String selector, String expectedToken)` enforces dual-mode verification:
   - **When `expectedToken` is `null` or blank** (persisted TestObject loaded from repository): It validates that the element exists in DOM (`handle != null`), is connected (`el.isConnected === true`), and possesses a valid frame tag (`<iframe>` or `<frame>`). It **does not** require an expando token.
   - **When `expectedToken` is provided** (dynamic derivation within active step): It validates physical existence, connectivity, frame tag, **and** evaluates `el.__oa_frame_token === expectedToken` to detect in-flight element replacement.

---

## 3. FrameScopeEntry Runtime Lifecycle & Invalidation

### 3.1 Monotonic Frame Stack Architecture
Each active tab possesses an isolated `TabFrameContext` in `BrowserFrameManager`. The context maintains:
- `ReentrantLock lock`: Coordinates thread safety across switches and queries.
- `AtomicLong navigationEpoch`: Incremented whenever the top-level main frame navigates.
- `AtomicLong stackRevision`: Monotonically incremented on every stack push, pop, truncation, or navigation.
- `Deque<FrameScopeEntry> frameStack`: The active hierarchy of procedural frame entries.

### 3.2 Main Frame vs Child Frame Navigation Semantics
- **Main Frame Navigation (`frame.parentFrame() == null`)**:
  When the top-level document navigates, all existing frames and DOM contexts in the tab are destroyed. The frame stack is cleared entirely (`frameStack.clear()`), `navigationEpoch` is incremented, and `stackRevision` is incremented.
- **Child Frame Navigation (`frame.parentFrame() != null`)**:
  When an iframe within the document navigates internally:
  - The parent iframe node in the host document **remains physically attached and connected**.
  - Descendant frame contexts inside that navigated child frame are invalidated.
  - `BrowserFrameManager.onChildFrameNavigated` finds the navigated frame entry in the stack and truncates the stack down through that frame, incrementing `stackRevision` while **preserving all ancestor entries** (e.g., Level 1 remains valid if Level 2 navigated).

### 3.3 Internal Navigation vs Element Replacement
A critical distinction in web applications:
- **Internal Frame Navigation**: The application sets `iframe.src = '/new-page'` or code inside the iframe executes `window.location.href = ...`. The container `<iframe>` element in the host DOM is **not** replaced. Its node identity, attributes, and connected state remain identical. `verifyFrameElementIdentity` succeeds.
- **Element Replacement**: The application executes `oldIframe.replaceWith(newIframe)` with identical `id`, `name`, and `src`. The original DOM node is detached and a new node is created. In-flight verification detects that `el.__oa_frame_token !== expectedToken`, correctly throwing `LocatorResolutionException` with category `FRAME_DETACHED` and diagnostic `[FRAME_ELEMENT_REPLACED]`.

---

## 4. Cross-Session Durability & Verification Evidence

### 4.1 Verification in Fresh Sessions Without DOM Expando Tokens
The contract has been verified through exhaustive integration testing in [PlaywrightFrameResolutionTest.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/test/java/com/openautomate/service/execution/PlaywrightFrameResolutionTest.java#L614-L682):

```java
@Test
void testPersistedLocatorIdentity_resolvesInFreshSessionWithoutDomToken() {
    // 1. Session 1: Inspect frame and create canonical Schema 2.0 persisted TestObject
    // Durable CSS locator #outer-iframe, human-readable description, null transientDomToken
    TestObject persistedContainer = new TestObject();
    persistedContainer.setSchemaVersion("2.0");
    persistedContainer.setId("persisted-outer-container");
    persistedContainer.setName("Outer Frame Container");
    persistedContainer.setDescription("Durable container for outer iframe");
    persistedContainer.setTargetScope(TargetScope.ROOT_DOCUMENT);
    persistedContainer.setIframeContainer(true);
    persistedContainer.setLocators(List.of(new TestObjectLocator("loc1", LocatorStrategy.CSS, "#outer-iframe", 1, true, false)));

    TestObject childElement = new TestObject();
    childElement.setSchemaVersion("2.0");
    childElement.setId("child-btn-in-frame");
    childElement.setName("Outer Title In Frame");
    childElement.setTargetScope(TargetScope.ACTIVE_FRAME_SCOPE);
    childElement.setLocators(List.of(new TestObjectLocator("loc2", LocatorStrategy.CSS, "#outer-title", 1, true, false)));

    // Session 1 opens, closes completely
    Page session1Page = chromiumBrowser.newPage();
    session1Page.navigate(getBaseUrl() + "/main");
    session1Page.close();

    // Session 2: Fresh browser context & page representing a brand-new execution run
    Page session2Page = chromiumBrowser.newPage();
    BrowserSessionContext session2Context = new BrowserSessionContext(session2Page);
    try {
        session2Page.navigate(getBaseUrl() + "/main");

        // 1. Verify persisted container object identity verification succeeds in fresh session without any DOM token
        String containerSelector = PlaywrightLocatorResolver.toSelectorString(persistedContainer.getLocators().get(0));
        PlaywrightLocatorResolver.verifyFrameElementIdentity(session2Page, containerSelector, persistedContainer.getTransientDomToken());

        // 2. Switch to frame using the persisted container object
        TestStep switchStep = new TestStep();
        switchStep.setAction(ActionType.SWITCH_FRAME);
        switchStep.setObjectId("persisted-outer-container");

        Map<String, TestObject> repo = Map.of(
                "persisted-outer-container", persistedContainer,
                "child-btn-in-frame", childElement
        );

        StepExecutionResult switchResult = stepExecutor.executeStep(session2Context, "proj-1", switchStep, 1, 5000, repo::get, null);
        assertThat(switchResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(switchResult.getFrameLevel()).isEqualTo(1);

        // 3. Resolve and click child element inside the frame in this fresh session
        TestStep clickStep = new TestStep();
        clickStep.setAction(ActionType.CLICK);
        clickStep.setObjectId("child-btn-in-frame");

        StepExecutionResult clickResult = stepExecutor.executeStep(session2Context, "proj-1", clickStep, 2, 5000, repo::get, null);
        assertThat(clickResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    } finally {
        session2Context.close();
        session2Page.close();
    }
}
```

### 4.2 In-Flight Replacement Detection
Verified in `testResolveByFrameIndex_frameReplacementWithIdenticalAttributes_detectedAndFails`:
- Frame at index 0 resolved dynamically during active step, attaching `oa-frame-<UUID>`.
- DOM replaced in-flight with an identical `<iframe>` tag matching the same `id` and `name`.
- `verifyFrameElementIdentity` executes before driver commit, catches missing expando token, and throws `LocatorResolutionException` with `[FRAME_ELEMENT_REPLACED]`.

### 4.3 Internal Frame Navigation Stability
Verified in `testResolveByFrameIndex_frameNavigationWithoutElementReplacement_succeeds`:
- Frame at index 0 resolved dynamically with active token.
- Frame internal URL changed via `frame.src = '/inner'`.
- Verification re-evaluated: parent `<iframe>` node was preserved, identity check succeeds without false positives.

---

## 5. Frame Container & Ancestry Locator Uniqueness Contract

### 5.1 Enforcing Candidate Locator Priority Order
When resolving frame containers (during `SWITCH_FRAME`) or traversing declarative frame ancestry chains (during `TargetScope.EXPLICIT_FRAME_ANCESTRY` resolution), OpenAutomate enforces strict locator uniqueness without guessing or silently picking `.first()`.

1. **Procedural Frame Switch (`SWITCH_FRAME`)**:
   - `PlaywrightLocatorResolver.resolveUniqueFrameContainerLocator(page, containerObject, timeoutMs, stepResultId)`:
     - Sorts enabled candidate locators in `containerObject.getLocators()` by priority.
     - Iterates candidates sequentially. For each candidate, queries `page.locator(selector).count()`.
     - **Unique Match (`count == 1`)**: Validates DOM connectivity (`isConnected === true`), verifies that the matched element is an `<iframe>` or `<frame>` tag, and (if present) checks `__oa_frame_token`. Returns this candidate as the unique container selector.
     - **Ambiguous Match (`count > 1`)**: Rejects the candidate, logs ambiguity, and continues to the next priority candidate.
     - **Failure Modes**: If all candidates are evaluated and none matched uniquely:
       - If any candidate had multiple matches (`count > 1`), fails deterministically with `Category.FRAME_LOCATOR_NOT_REPRODUCIBLE` and structured diagnostic `[FRAME_LOCATOR_AMBIGUOUS]`.
       - If all candidates had zero matches (`count == 0`), fails with `Category.FRAME_DETACHED` and structured diagnostic `[FRAME_ELEMENT_NOT_FOUND]`.
       - If no enabled locators exist, fails with `Category.INVALID_CONTAINER_OBJECT` and `[MISSING_FRAME_LOCATOR]`.

2. **Declarative Ancestry Traversal (`EXPLICIT_FRAME_ANCESTRY`)**:
   - In `PlaywrightLocatorResolver.resolveExplicitAncestry`:
     - For each ancestry level, iterates enabled candidate locators from `entry.getLocators()` sorted by priority.
     - Checks candidate uniqueness within the parent frame scope (`page.locator(sel).count()` for root child, or `currentFrameLocator.locator(sel).count()` for nested levels).
     - If the primary candidate matches multiple frames (`count > 1`) but a secondary candidate matches uniquely (`count == 1`), the unique fallback candidate is selected.
     - If all candidates are ambiguous, throws `LocatorResolutionException` with `Category.FRAME_LOCATOR_NOT_REPRODUCIBLE` and diagnostic `[FRAME_ANCESTRY_AMBIGUOUS]`.

3. **Strict DOM Identity Verification (`verifyFrameElementIdentity`)**:
   - `verifyFrameElementIdentity` explicitly verifies `loc.count() == 1`.
   - If `count > 1`: Throws `LocatorResolutionException` (`Category.FRAME_LOCATOR_NOT_REPRODUCIBLE`, `[FRAME_ELEMENT_AMBIGUOUS]`).
   - If `count == 0`: Throws `LocatorResolutionException` (`Category.FRAME_DETACHED`, `[FRAME_ELEMENT_NOT_FOUND]`).

### 5.2 Verification Evidence
All five uniqueness and ambiguity scenarios are automated in [PlaywrightFrameResolutionTest.java](file:///Users/shivam/Desktop/open-automate/execution-core/src/test/java/com/openautomate/service/execution/PlaywrightFrameResolutionTest.java):
- `testSwitchFrame_multipleIdenticalIframes_primaryAmbiguous_secondaryUnique_succeeds`: Validates fallback to unique Priority 2 locator when Priority 1 matches 2 iframes.
- `testSwitchFrame_allLocatorsAmbiguous_failsWithFrameLocatorAmbiguous`: Validates deterministic failure with `[FRAME_LOCATOR_AMBIGUOUS]` when all candidates are ambiguous.
- `testVerifyFrameElementIdentity_ambiguousSelector_throwsFrameElementAmbiguous`: Validates direct identity check rejection on ambiguous selectors.
- `testExplicitFrameAncestry_ambiguousLevel_resolvesViaUniqueFallbackCandidate`: Validates nested ancestry resolution via secondary candidate when primary is ambiguous.
- `testExplicitFrameAncestry_allCandidatesAmbiguous_throwsFrameAncestryAmbiguous`: Validates deterministic failure with `[FRAME_ANCESTRY_AMBIGUOUS]` when all ancestry candidates are ambiguous.
