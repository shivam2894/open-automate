# Katalon Studio — Component Architecture & Subsystem Map

## 1. Architectural Architecture Overview

Katalon Studio is structured as an **Eclipse Rich Client Platform (RCP)** application built on top of the **Eclipse Equinox OSGi** runtime. It embeds a complete OpenJDK 21 Java Virtual Machine, uses **Eclipse SWT** for native macOS Cocoa UI rendering, and compiles test scripts written in **Groovy 3.0.x** to execute against standardized test automation libraries (**Selenium WebDriver 4.x**, **Appium 10.x**, and **Cucumber JVM**).

```mermaid
graph TB
    subgraph Host["Host Operating System (macOS Darwin x86_64)"]
        Launcher["Native Bootstrap Launcher<br/>(Contents/MacOS/katalon)"]
        JVM["Bundled OpenJDK 21 LTS<br/>(Contents/Eclipse/jre)"]
        BrowserProcess["Browser Instances<br/>(Chrome, Firefox, Safari, Edge)"]
        Drivers["Native WebDrivers<br/>(chromedriver, geckodriver, msedgedriver)"]
    end

    subgraph OSGi["Eclipse Equinox OSGi Runtime Platform"]
        Equinox["Equinox OSGi Framework<br/>(org.eclipse.osgi)"]
        SWT["Native UI Toolkit<br/>(Eclipse SWT Cocoa)"]
        JDT["Groovy / Java Tooling<br/>(org.eclipse.jdt + Groovy-Eclipse)"]
    end

    subgraph KatalonApp["Katalon Studio Core Subsystems"]
        UIComposers["UI Composers & Editors<br/>(com.kms.katalon.composer.*)"]
        DAL["Data Access Layer<br/>(com.kms.katalon.dal.file)"]
        CoreModel["Core Test Engine<br/>(com.kms.katalon.core)"]
        ScriptEngine["Groovy Script Engine<br/>(TestCaseExecutor, MetaClass)"]
        WebUIModule["WebUI Engine<br/>(com.kms.katalon.core.webui)"]
        MobileModule["Mobile Engine<br/>(com.kms.katalon.core.mobile)"]
        ApiModule["API Engine<br/>(com.kms.katalon.core.webservice)"]
        SelfHealing["Smart Locator & Self-Healing<br/>(com.katalon.selfhealing.execution)"]
        MCP["Studio Assist MCP Server<br/>(com.katalon.automation.mcp:33699)"]
        LoggerReport["Logging & Reporting Engine<br/>(KeywordLogger, JUnit, HTML)"]
    end

    subgraph FileSystem["Workspace Project Artifacts"]
        PrjFile["Project Descriptor<br/>(.prj / XML)"]
        TCFiles["Test Cases<br/>(.tc metadata + .groovy script)"]
        RSFiles["Object Repository<br/>(.rs XML WebElements)"]
        TSFiles["Test Suites<br/>(.ts XML + Binding JSON)"]
        DataFiles["Data Files<br/>(CSV, Excel, DB, Internal)"]
        CustomKW["Custom Keywords<br/>(Keywords/*.groovy)"]
        Reports["Execution Reports<br/>(Reports/*/.log, .html, .xml)"]
    end

    Launcher -->|Reads katalon.ini & boots| JVM
    JVM -->|Initializes libjli.dylib| Equinox
    Equinox -->|Hosts plugins| KatalonApp
    Equinox -->|Renders UI via JNI| SWT

    UIComposers -->|Parses / writes project XML| DAL
    DAL -->|Persists| FileSystem

    UIComposers -->|Triggers execution| CoreModel
    CoreModel -->|Loads definitions| FileSystem
    CoreModel -->|Compiles & binds variables| ScriptEngine
    ScriptEngine -->|Invokes built-in keywords| WebUIModule
    ScriptEngine -->|Invokes custom keywords| CustomKW
    WebUIModule -->|Resolves locators| RSFiles
    WebUIModule -.->|Fallback on failure (Inferred)| SelfHealing
    WebUIModule -->|W3C WebDriver commands| Drivers
    Drivers -->|Controls via CDP / DevTools| BrowserProcess

    CoreModel -->|Streams events| LoggerReport
    LoggerReport -->|Writes results| Reports
    MCP -->|Automates SWT widgets| SWT
```

---

## 2. Component Directory & Responsibility Ledger

### 2.1 Native Bootstrap & JVM Layer
- **Component**: `Contents/MacOS/katalon`
- **Responsibility**: Inspects execution directory, parses `katalon.ini`, applies JVM flags (`-Xmx2048m`, `-XX:+UseG1GC`), loads `libjli.dylib`, and transfers execution to `org.eclipse.equinox.launcher.Main`.
- **Interfaces**: C runtime (`dlopen`, `dlsym`), CoreFoundation / Cocoa application bridge.
- **Verification Status**: **Verified** via REA Hopper decompilation of `_readIniFile` and `inspect_macho`.

### 2.2 Equinox OSGi & UI Platform
- **Component**: `org.eclipse.osgi`, `org.eclipse.swt.cocoa.macosx.x86_64`, `org.eclipse.jdt.core`.
- **Responsibility**: Manages the modular lifecycle of 626 OSGi bundles, provides extension point registration, handles native macOS Cocoa windows/menus/events, and provides Java/Groovy compilation services.
- **Interfaces**: OSGi BundleContext, SWT Display event loop on main thread (`-XstartOnFirstThread`).
- **Verification Status**: **Verified** via `jcmd VM.system_properties` and OSGi runtime thread inspection.

### 2.3 Data Access Layer (`com.kms.katalon.dal.file`)
- **Component**: `com.kms.katalon.dal.fileservice.EntityService`, `ProjectFileServiceManager`
- **Responsibility**: Handles serialization, deserialization, and caching of all test entities (`ProjectEntity`, `TestCaseEntity`, `WebElementEntity`, `TestSuiteEntity`, `DataFileEntity`) between in-memory models and disk XML files using EclipseLink OXM bindings.
- **Interfaces**: EclipseLink OXM (`org.eclipse.persistence.oxm`), DOM4J `SAXReader`.
- **Verification Status**: **Verified** via extraction and inspection of `res/mapping/*.xml` schemas in `com.kms.katalon.dal.file_1.0.0.202610060756.jar`.

### 2.4 Katalon Core Engine (`com.kms.katalon.core`)
- **Component**: `TestCaseExecutor`, `TestSuiteExecutor`, `ObjectRepository`, `TestCaseFactory`
- **Responsibility**: Orchestrates end-to-end test execution. Parses test suites, resolves data bindings, coordinates setup/teardown lifecycle events, manages error escalation (`FailureHandling`), and logs step results.
- **Interfaces**: Java / Groovy API exposed to scripts (`findTestCase`, `findTestObject`, `findTestData`).
- **Verification Status**: **Verified** via shipped sources in `com.kms.katalon.core-sources.jar`.

### 2.5 Scripting & Keyword Engine (`com.kms.katalon.core.main`)
- **Component**: `ScriptEngine`, `CustomKeywordDelegatingMetaClass`, `TestCaseMethodNodeCollector`
- **Responsibility**: Dynamically executes Groovy test scripts. Injects runtime bindings (`GlobalVariable`, `findTestObject`), intercepts keyword invocations via Groovy MetaClass delegation, measures execution duration, and catches step failures.
- **Interfaces**: Groovy 3.0 MetaClass registry, GroovyClassLoader.
- **Verification Status**: **Verified** via decompilation of `CustomKeywordDelegatingMetaClass.class` and `TestCaseExecutor.class`.

### 2.6 Automation Drivers & Execution Modules
- **WebUI Module (`com.kms.katalon.core.webui`)**:
  - Implements 150+ keywords (`click`, `setText`, `openBrowser`, `verifyElementPresent`).
  - Manages WebDriver lifecycle via bundled `chromedriver`, `geckodriver`, or system Safari.
  - Controls browser windows, alerts, iframes, cookies, and network conditions.
- **Mobile Module (`com.kms.katalon.core.mobile`)**:
  - Bridges test steps to Appium Java Client 10.0.0 for iOS (XCUITest) and Android (UiAutomator2).
- **API Module (`com.kms.katalon.core.webservice`)**:
  - Constructs HTTP requests (REST/SOAP), handles OAuth 1.0/2.0, NTLM, and AWS SigV4 authorization, and asserts against JSON/XML response bodies.
- **Verification Status**: **Verified** via `com.kms.katalon.core.webui-sources.jar` keyword catalog.

### 2.7 Object Repository & Self-Healing Engine
- **Component**: `ObjectRepository`, `com.katalon.katalon-studio-smart-xpath`, `com.katalon.selfhealing.execution`
- **Responsibility**: Maintains multi-strategy locators for web and mobile elements. Stores XPath, CSS, tag/attribute pairs, image locators, and relative XPaths. When the primary locator fails at runtime, the self-healing subsystem iterates secondary locators to prevent test flakiness.
- **Verification Status**: **Verified** via `WebElementEntity.xml` mapping and `ObjectRepository.java` parsing logic.

### 2.8 Diagnostic, Inspection & AI Layer
- **Component**: `com.katalon.automation.mcp` (Studio Assist MCP Server)
- **Responsibility**: Embeds a Jetty 12 HTTP/SSE server on port `33699` hosting Model Context Protocol tools (`getStudioPageSourceTool`, `getStudioClickTool`, `getStudioSetTextTool`, `getStudioExecuteCommandTool`). Allows AI coding assistants to inspect and drive the Katalon IDE itself.
- **Verification Status**: **Verified** via runtime port inspection (`lsof -p 7888`), `mcp-server.properties`, and `javap` disassembly of `StudioAutomationServer.class`.

---

## 3. Data Flow Sequences

### 3.1 Test Case Execution Sequence

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant IDE as Katalon Eclipse UI
    participant Core as TestCaseExecutor
    participant Script as Groovy ScriptEngine
    participant WebUI as WebUiBuiltInKeywords
    participant Driver as ChromeDriver / Selenium
    participant Browser as Google Chrome
    participant Logger as KeywordLogger

    User->>IDE: Click "Run" (Browser: Chrome)
    IDE->>Core: Initialize ExecutionContext (testCaseId, profile, reportDir)
    Core->>Script: Compile and run test script (Script.groovy)
    Script->>WebUI: WebUI.openBrowser('')
    WebUI->>Driver: Start ChromeDriver process & create session
    Driver->>Browser: Launch Chrome instance
    Script->>WebUI: WebUI.navigateToUrl('https://example.com')
    WebUI->>Driver: driver.get(url)
    Driver->>Browser: Load webpage
    Script->>WebUI: WebUI.click(findTestObject('Object Repository/btn_Submit'))
    WebUI->>WebUI: Resolve selector (XPath / CSS from .rs file)
    WebUI->>Driver: driver.findElement(By.xpath(...)).click()
    Driver->>Browser: Dispatch DOM click event
    WebUI->>Logger: logPassed("Click on object 'btn_Submit' successful")
    Script->>WebUI: WebUI.verifyElementText(object, 'Welcome')
    WebUI->>Driver: driver.findElement(...).getText()
    WebUI->>WebUI: Assert text matches expected
    WebUI->>Logger: logPassed("Verify element text PASSED")
    Script->>WebUI: WebUI.closeBrowser()
    WebUI->>Driver: driver.quit()
    Driver->>Browser: Terminate process
    Core->>Logger: Flush logs -> Generate JUnit_Report.xml & report.html
    Logger->>IDE: Display results in Log Viewer
```

### 3.2 Data-Driven Iteration Resolution Sequence

```mermaid
sequenceDiagram
    autonumber
    participant Suite as TestSuiteExecutor
    participant Resolver as BindingResolutionHelper
    participant DAL as FileProjectRepository
    participant Case as TestCaseExecutor

    Suite->>DAL: Load TestSuiteEntity (.ts)
    Suite->>DAL: Load DataFileEntity (.dat / CSV / Excel)
    Suite->>Resolver: resolveBinding(plannedBinding)
    loop For each row in DataFile
        Resolver->>Resolver: Extract row values & map to TestCase variables
        Resolver->>Suite: Return resolved TestCaseBinding (Iteration N)
        Suite->>Case: Execute TestCase with iteration variables
        Case->>Case: Run script using row-specific parameters
    end
```

---

## 4. Inferred vs. Verified Architecture Boundaries

| Subsystem / Interface | Verification Status | Basis / Evidence |
| :--- | :--- | :--- |
| **Mach-O to JVM invocation** | **Verified** | Hopper pseudocode of `_readIniFile`, `libjli.dylib` dynamic link, and `jcmd` flags. |
| **OSGi bundle architecture** | **Verified** | Enumerated 626 bundles, verified `META-INF/MANIFEST.MF` and active Equinox container UUID. |
| **XML serialization formats** | **Verified** | Shipped EclipseLink OXM mappings in `com.kms.katalon.dal.file`. |
| **Groovy MetaClass delegation** | **Verified** | Decompiled `CustomKeywordDelegatingMetaClass` and `KeywordClassDelegatingMetaClass`. |
| **MCP controlling API** | **Verified** | Disassembled `StudioControllingTools.class` and confirmed active port `33699`. |
| **Self-healing fallback mechanism** | *Partially Inferred* | Self-healing execution classes (`com.katalon.selfhealing.execution`) and broken object tracking observed; exact heuristic weight scoring is encapsulated in bytecode. |
| **TestOps cloud sync protocol** | *Partially Inferred* | Verified presence of `com.kms.katalon.composer.testops` and JWT libraries (`nimbus-jose-jwt`); live cloud network synchronization was not triggered to avoid credential exposure. |
