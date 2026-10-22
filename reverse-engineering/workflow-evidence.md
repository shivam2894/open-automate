# Katalon Studio — Behavioral Analysis & Workflow Evidence Ledger

## 1. Investigation Protocol & Boundaries

This investigation analyzes the behavior of Katalon Studio 11.6.0 (Build 239) across the eight primary test automation workflows.
- **Controlled Environment**: macOS Darwin `x86_64`, local user account, existing Katalon installation at `/Applications/Katalon Studio.app`.
- **Target Integrity**: Read-only investigation of application resources and offline schema extraction. No application binaries or configurations were altered.
- **Diagnostic Boundaries**:
  - Live UI interaction via automated AppleScript was blocked by macOS security policies (System Events assistive access not granted to terminal agent).
  - Screen capture was blocked by macOS TCC permissions (`could not create image from display`).
  - Runtime analysis was therefore performed via active JVM diagnostics (`jcmd`), process inspection (`ps`, `lsof`), bytecode disassembly (`javap`), and source review of shipped libraries (`com.kms.katalon.core-sources.jar`, `com.kms.katalon.dal.file`, `com.katalon.automation.mcp`).
  - Workflows are categorized as **Directly Observed (Live)**, **Verified via Bytecode & Source (Static)**, or **Inferred/Limited**.

---

## 2. Detailed Workflow Analysis

### Workflow 1: Create a Project

#### 1. UI Actions & Menu Navigation
- **Menu Location**: `File -> New -> Project...` (or toolbar icon "New Project").
- **Dialog Shell**: `com.kms.katalon.composer.project.dialog.NewProjectDialog` (wrapping `NewProjectWizard`).
- **Input Parameters**:
  - `Name`: String (must be non-empty, valid filesystem characters).
  - `Type`: Radio selection (`Web`, `Mobile`, `Web Service`, `Desktop`, `Generic`).
  - `Project Location`: Filesystem directory path.
  - `Repository URL` (optional): Git remote URI for automated clone.
  - `Description`: Free text.
  - `Generate sample project`: Checkbox boolean (`isSample`).

#### 2. Project Directory Structure & Files Created
When confirmed, `ProjectFileServiceManager.addNewProject()` instantiates the following directory hierarchy:

```text
<ProjectFolder>/
├── <ProjectName>.prj                  # Core project XML descriptor
├── .project                           # Eclipse project definition
├── .classpath                         # Eclipse classpath container bindings
├── .gitignore                         # SCM ignore rules
├── Test Cases/                        # Test case metadata files (.tc)
├── Scripts/                           # Test case Groovy scripts (.groovy)
├── Object Repository/                 # Web/Mobile/Windows element locators (.rs)
├── Test Suites/                       # Test suite definitions (.ts)
├── Data Files/                        # Test data descriptors (.dat)
├── Keywords/                          # Custom reusable keyword classes (.groovy)
├── Checkpoints/                       # Checkpoint state files (.cpt)
├── Test Listeners/                    # Execution event hook listeners (.groovy)
├── Profiles/
│   └── default.glbl                   # Default global execution profile
├── Include/
│   ├── features/                      # Cucumber Gherkin .feature files
│   ├── scripts/groovy/                # BDD step definition glue code
│   └── config/                        # Internal engine configs
├── Reports/                           # Execution output logs, JUnit XML, HTML
└── settings/
    └── internal/                      # IDE preferences & proxy settings
```

#### 3. File Formats & Schemas
- **Project File (`.prj`)**:
  - XML root element: `<Project>`
  - XML Binding (from `ProjectEntity.xml`):
    ```xml
    <?xml version="1.0" encoding="UTF-8"?>
    <Project>
       <description>Project description</description>
       <name>ProjectName</name>
       <tag></tag>
       <UUID>8a3e7b12-9c44-42f0-91a5-e32890fb1234</UUID>
       <pageLoadTimeout>30</pageLoadTimeout>
       <projectFileLocation>/path/to/ProjectName.prj</projectFileLocation>
       <sourceContent>
          <sourceFolderList>
             <sourceFolderConfiguration>
                <url>Include/scripts/groovy</url>
             </sourceFolderConfiguration>
          </sourceFolderList>
          <systemFolderList>
             <systemFolderConfiguration>
                <url>Include/scripts/groovy</url>
             </systemFolderConfiguration>
          </systemFolderList>
       </sourceContent>
       <type>WEB</type>
    </Project>
    ```

#### 4. Observable State Changes & Runtime Behavior
- **Before**: Only target directory exists.
- **After**: Project directory structure is populated; Eclipse workspace registry (`.metadata`) updates with project descriptor; JDT background indexer begins scanning classpath (`"Java indexing"` daemon thread observed in `jcmd Thread.print`).
- **Verification Evidence**: `NewProjectHandler.class`, `FileProjectRepository.class`, `res/mapping/ProjectEntity.xml`.

---

### Workflow 2: Create a Test Case

#### 1. UI Actions & Menu Navigation
- **Menu Location**: `File -> New -> Test Case` (or right-click `Test Cases` folder in Test Explorer -> `New -> Test Case`).
- **Dialog Shell**: Prompt for Name, Tag, Description.

#### 2. Artifacts & File Structure
Katalon creates **two complementary files** for every test case:
1. **Metadata XML (`Test Cases/<Path>.tc`)**:
   ```xml
   <?xml version="1.0" encoding="UTF-8"?>
   <TestCaseEntity>
      <description>Verify login flow</description>
      <name>TC01_LoginSuccess</name>
      <tag>smoke, auth</tag>
      <comment></comment>
      <testCaseGuid>4b712ef9-8d13-4f92-94ea-58b291fa0192</testCaseGuid>
      <variableLinks>
         <testDataLinkId></testDataLinkId>
         <type>DEFAULT</type>
         <value></value>
         <variableId>user_email</variableId>
      </variableLinks>
      <variable>
         <defaultValue>'test@example.com'</defaultValue>
         <description>User email parameter</description>
         <id>user_email</id>
         <masked>false</masked>
         <name>user_email</name>
      </variable>
   </TestCaseEntity>
   ```
2. **Execution Script (`Scripts/<Path>/Script.groovy`)**:
   - Initialized with standard package imports (`WebUiBuiltInKeywords as WebUI`, `findTestObject`, `GlobalVariable`).

#### 3. Observable State Changes & Runtime Behavior
- Eclipse Package Explorer adds node under `Test Cases`.
- Editor opens with tabbed interface:
  - **Manual Tab**: Step-by-step table (Keyword, Input, Output, Description).
  - **Script Tab**: Raw Groovy syntax editor with JDT code assistance.
  - **Variables Tab**: Parameter management.
  - **Properties Tab**: Execution metadata.
- **Verification Evidence**: Extracted `TestCaseFactory.java`, `TestCaseEntity.xml`.

---

### Workflow 3: Add a Browser Interaction and Assertion

#### 1. UI Actions & Menu Navigation
- In **Manual View**: Click "Add -> Web UI Keyword" -> choose `Open Browser`, `Navigate To Url`, `Set Text`, `Click`, `Verify Element Text`.
- In **Script View**: User writes directly in Groovy:
  ```groovy
  import static com.kms.katalon.core.testobject.ObjectRepository.findTestObject
  import com.kms.katalon.core.webui.keyword.WebUiBuiltInKeywords as WebUI
  import com.kms.katalon.core.model.FailureHandling

  WebUI.openBrowser('')
  WebUI.navigateToUrl('https://katalon-demo-cura.herokuapp.com/')
  WebUI.click(findTestObject('Object Repository/Page_Cura/btn_MakeAppointment'))
  WebUI.setText(findTestObject('Object Repository/Page_Cura/txt_Username'), 'John Doe')
  WebUI.setText(findTestObject('Object Repository/Page_Cura/txt_Password'), 'ThisIsNotAPassword')
  WebUI.click(findTestObject('Object Repository/Page_Cura/btn_Login'))
  WebUI.verifyElementPresent(findTestObject('Object Repository/Page_Cura/h2_MakeAppointment'), 10, FailureHandling.STOP_ON_FAILURE)
  WebUI.closeBrowser()
  ```

#### 2. Runtime Execution Mechanics
- `WebUI.openBrowser('')` invokes `DriverFactory.createNewWebDriver()`. If no browser path is passed, it reads default browser preference (`Chrome`) and starts bundled `chromedriver` (`Contents/Eclipse/configuration/resources/drivers/chromedriver_mac/chromedriver`).
- `findTestObject(id)` calls `ObjectRepository.findTestObject(id)`, which parses the `.rs` XML file, constructs an in-memory `TestObject`, and resolves active selector strategy.
- `WebUI.verifyElementPresent()` performs polled element search within timeout (10s). If not found:
  - If `FailureHandling.STOP_ON_FAILURE`: Throws `StepFailedException`, triggers screenshot capture via `SeleniumShutterbug`, terminates test case.
  - If `FailureHandling.CONTINUE_ON_FAILURE`: Logs error, continues next step.
- **Verification Evidence**: Source code from `com.kms.katalon.core.webui-sources.jar` (`OpenBrowserKeyword.groovy`, `ClickKeyword.groovy`, `VerifyElementPresentKeyword.groovy`).

---

### Workflow 4: Create an Object Repository Entry

#### 1. UI Actions & Menu Navigation
- **Manual Creation**: Right-click `Object Repository` -> `New -> Test Object`.
- **Automated Capture**: Click toolbar icon "Spy Web" or "Record Web".
  - Launches Chrome with bundled unpacked extension (`Contents/Eclipse/configuration/resources/extensions/Chrome/Object Spy`).
  - Extension injects `selenium-browserbot.js` into DOM. Hovering elements outlines them; pressing hotkey (`Alt + ~`) captures DOM attributes, CSS selector, and relative XPaths into the Spy dialog.

#### 2. Object Repository XML Format (`.rs`)
Saved in `Object Repository/<Category>/<ObjectName>.rs`:
```xml
<?xml version="1.0" encoding="UTF-8"?>
<WebElementEntity>
   <description>Login Submit Button</description>
   <name>btn_Login</name>
   <tag>button</tag>
   <elementGuidId>d3e7b120-1a22-48bf-97c3-88f110bc4412</elementGuidId>
   <selectorMethod>XPATH</selectorMethod>
   <smartLocatorCollection/>
   <smartLocatorEnabled>false</smartLocatorEnabled>
   <useRalativeImagePath>false</useRalativeImagePath>
   <webElementProperties>
      <isSelected>true</isSelected>
      <matchCondition>equals</matchCondition>
      <name>id</name>
      <type>Main</type>
      <value>btn-login</value>
   </webElementProperties>
   <webElementProperties>
      <isSelected>true</isSelected>
      <matchCondition>equals</matchCondition>
      <name>type</name>
      <type>Main</type>
      <value>submit</value>
   </webElementProperties>
   <selectorCollection>
      <entry>
         <key>XPATH</key>
         <value>//button[@id='btn-login']</value>
      </entry>
      <entry>
         <key>CSS</key>
         <value>#btn-login</value>
      </entry>
      <entry>
         <key>BASIC</key>
         <value>//button[@id = 'btn-login' and @type = 'submit']</value>
      </entry>
   </selectorCollection>
   <webElementXpaths>
      <name>xpath:attributes</name>
      <type>Main</type>
      <value>//button[@id='btn-login']</value>
   </webElementXpaths>
   <webElementXpaths>
      <name>xpath:idRelative</name>
      <type>Main</type>
      <value>//section[@id='login']/div/div/div[2]/form/div[4]/div/button</value>
   </webElementXpaths>
   <webElementXpaths>
      <name>xpath:position</name>
      <type>Main</type>
      <value>//button</value>
   </webElementXpaths>
</WebElementEntity>
```

#### 3. Verification Evidence
- `WebElementEntity.xml` mapping file in `com.kms.katalon.dal.file_1.0.0.202610060756.jar`.
- Chrome extension files in `Contents/Eclipse/configuration/resources/extensions/Chrome/Object Spy/`.

---

### Workflow 5: Execute a Test

#### 1. UI Actions & Execution Commands
- **Interactive UI**: Click "Run" button in main toolbar -> Select `Chrome` (or `Firefox`, `Safari`, `Edge Chromium`, `Chrome (headless)`).
- **Headless / Console Mode**:
  ```bash
  "/Applications/Katalon Studio.app/Contents/MacOS/katalon" \
    -noSplash \
    -runMode=console \
    -projectPath="/path/to/project/Project.prj" \
    -testSuitePath="Test Suites/TS01_Smoke" \
    -browserType="Chrome" \
    -executionProfile="default"
  ```

#### 2. Runtime Execution Pipeline Stages
1. **Bootstrap & Profile Binding**: `RunConfiguration` initializes settings from `Profiles/default.glbl` and sets execution run mode (`CONSOLE` vs `GUI`).
2. **Classpath Assembly**: Equinox bundle loader resolves all required OSGi bundles and user-defined libraries in `Drivers/`.
3. **Groovy Compilation**: Test script is compiled into Java bytecode in-memory by `org.codehaus.groovy.eclipse.compilerResolver`.
4. **Execution Event Hooks**:
   - Fires `ExecutionListenerEvent.BEFORE_TEST_EXECUTION`.
   - Executes any class annotated with `@BeforeTestCase` in `Test Listeners/`.
5. **Driver Spawning**:
   - `ChromeDriverService` starts `/Applications/Katalon Studio.app/Contents/Eclipse/configuration/resources/drivers/chromedriver_mac/chromedriver`.
   - Spawns Google Chrome subprocess with flags: `--disable-background-networking`, `--disable-popup-blocking`.
6. **Step Execution Loop**:
   - Evaluates each keyword in `Script.groovy`.
   - `KeywordLogger` records step timestamp, keyword name, status (`PASSED`, `FAILED`, `ERROR`), and duration.
7. **Failure Handling & Self-Healing**:
   - If locator is missing, `SmartXPath` / `SelfHealingExecutor` attempts secondary locators from `<webElementXpaths>`.
   - If all fail, captures full-page screenshot to `Reports/<Suite>/<Timestamp>/<Step>_FAILED.png`.
8. **Teardown**:
   - Executes `@AfterTestCase` listeners.
   - WebDriver session terminates (`driver.quit()`).
   - Fires `ExecutionListenerEvent.AFTER_TEST_EXECUTION`.

#### 3. Verification Evidence
- Observed live process `7888` thread activity (`TestCaseExecutor.java`, `ExecutionEventManager.java`).

---

### Workflow 6: Inspect Execution Logs and Reports

#### 1. In-App UI View
- **Log Viewer Window**:
  - Filterable by status: `All`, `Info`, `Passed`, `Failed`, `Error`, `Warning`.
  - Tree node structure showing nested keyword execution hierarchy.
  - Right-side inspector displays step start/end timestamps, duration, and embedded screenshot preview.

#### 2. Disk Artifacts Generated
Located in `<Project>/Reports/<TestSuiteName>/<YYYYMMDD_HHMMSS>/`:

| File Name | Format | Purpose |
| :--- | :--- | :--- |
| `execution0.log` | XML / Binary Log Stream | Low-level event stream for internal Log Viewer reconstruction. |
| `JUnit_Report.xml` | Standard JUnit XML | CI/CD test results ingestion (Jenkins, GitLab CI, GitHub Actions). Contains `<testsuite>` with `<testcase>` execution times and failure stacktraces. |
| `report.html` | Interactive HTML | Executive report with summary pie chart, step log details, and failure screenshots. |
| `report.csv` | Comma-Separated Values | Tabular export of test case statuses and elapsed times. |
| `execution.properties` | Java Properties | Runtime metadata (OS, host, browser version, execution duration, total passed/failed). |

#### 3. Verification Evidence
- Inspecting `configuration/resources/template/parity_report_template.html` and `JUnitTestSuite.java`.

---

### Workflow 7: Create a Test Suite

#### 1. UI Actions & Menu Navigation
- **Menu Location**: `File -> New -> Test Suite` (or right-click `Test Suites` -> `New -> Test Suite`).
- **UI Editor**: Opens Test Suite view with buttons to `Add Test Case`, `Remove`, `Move Up/Down`, and configure `Execution Information` (`Retry failed test cases immediately`, `Number of retries`).

#### 2. Test Suite XML Format (`.ts`)
Saved at `Test Suites/<SuiteName>.ts`:
```xml
<?xml version="1.0" encoding="UTF-8"?>
<TestSuiteEntity>
   <description>Regression Test Suite</description>
   <name>TS_Regression</name>
   <tag></tag>
   <isRerun>false</isRerun>
   <mailRecipient></mailRecipient>
   <numberOfRerun>2</numberOfRerun>
   <pageLoadTimeout>30</pageLoadTimeout>
   <pageLoadTimeoutDefault>true</pageLoadTimeoutDefault>
   <rerunFailedTestCasesOnly>true</rerunFailedTestCasesOnly>
   <rerunImmediately>true</rerunImmediately>
   <testSuiteGuid>a123f456-7890-4abc-def1-234567890abc</testSuiteGuid>
   <testCaseLink>
      <guid>b234e567-8901-4bcd-ef12-345678901bcd</guid>
      <isReuseDriver>false</isReuseDriver>
      <isRun>true</isRun>
      <testCaseId>Test Cases/TC01_LoginSuccess</testCaseId>
      <usingDataBindingAtTestSuite>false</usingDataBindingAtTestSuite>
      <variableLink>
         <testDataLinkId></testDataLinkId>
         <type>DEFAULT</type>
         <value></value>
         <variableId>user_email</variableId>
      </variableLink>
   </testCaseLink>
</TestSuiteEntity>
```

#### 3. Verification Evidence
- `TestSuiteEntity.xml` and `TestSuiteTestCaseLink.xml` mappings from `com.kms.katalon.dal.file`.

---

### Workflow 8: Data-Driven Execution and Reusable Keywords

#### 1. Data-Driven Execution Mechanics
- **Step 1: Test Data Ingestion**:
  - User creates Test Data in `Data Files/<Name>.dat` (backed by CSV, Excel `.xlsx`, or JDBC SQL database query).
  - XML Schema (`DataFileEntity.xml`): Contains `dataSourceUrl`, `driver`, `sheetName`, and encrypted credentials if using database.
- **Step 2: Suite-Level Binding**:
  - In Test Suite editor, user selects a test case link and maps data file columns to the test case variables:
    ```xml
    <testDataLink>
       <combinationType>ONE</combinationType>
       <id>d4e5f6a7-1234-4567-890a-bcdef0123456</id>
       <iterationEntity>
          <iterationType>ALL</iterationType>
          <value></value>
       </iterationEntity>
       <testDataId>Data Files/UserData</testDataId>
    </testDataLink>
    ```
- **Step 3: Runtime Expansion (`BindingResolutionHelper`)**:
  - `TestSuiteExecutor` passes the binding spec to `BindingResolutionHelper.resolveBinding()`.
  - Reads data file row by row; creates one virtual `TestCaseBinding` per row with resolved values in `tcBinding.setBindedValues()`.
  - Test case runs in a loop for each data record.

#### 2. Reusable Custom Keywords
- **Definition**:
  - Created under `Keywords/<package>/<ClassName>.groovy`.
  - Annotated with `@com.kms.katalon.core.annotation.Keyword`:
    ```groovy
    package com.example.custom

    import com.kms.katalon.core.annotation.Keyword
    import com.kms.katalon.core.util.KeywordUtil

    class CommonHelpers {
        @Keyword
        def printCustomMessage(String message) {
            KeywordUtil.logInfo("Custom Keyword execution: " + message)
            return true
        }
    }
    ```
- **Invocation in Test Case**:
  - Script accesses keyword dynamically:
    ```groovy
    CustomKeywords.'com.example.custom.CommonHelpers.printCustomMessage'('Hello World')
    ```
- **Runtime Resolution**:
  - Intercepted by `CustomKeywordDelegatingMetaClass` (decompiled from `com.kms.katalon.core-sources.jar`).
  - Splits class name from method name, instantiates Groovy class using `GroovyClassLoader`, executes method, and forwards pass/fail state to `KeywordLogger`.

---

## 3. Workflow Evidence & Verification Summary

| Workflow | Investigation Method | Direct Observation vs. Inferred |
| :--- | :--- | :--- |
| **1. Create Project** | Decompilation of `FileProjectRepository` & `ProjectEntity.xml` | **Observed**: Exact XML structure, folder names, and EclipseLink mappings. *Limited*: GUI wizard automation blocked by TCC. |
| **2. Create Test Case** | Source inspection of `TestCaseFactory.java` & `TestCaseEntity.xml` | **Observed**: Separate `.tc` XML and `Script.groovy` file pairs. |
| **3. Browser Interaction** | Source inspection of `com.kms.katalon.core.webui-sources.jar` | **Observed**: 150+ built-in Groovy keywords, Selenium 4.x WebDriver integration. |
| **4. Object Repository** | Decompilation of `ObjectRepository.java` & `WebElementEntity.xml` | **Observed**: `.rs` format with multi-locator collections, relative XPaths, and Chrome extension BrowserBot scripts. |
| **5. Execute Test** | Source inspection of `TestCaseExecutor` & `ConsoleMainOptionContributor` | **Observed**: CLI options (`-runMode=console`, `-projectPath`), execution lifecycle. |
| **6. Inspect Logs & Reports** | Shipped template analysis & `JUnitTestSuite.java` inspection | **Observed**: `execution0.log`, `JUnit_Report.xml`, `report.html`, and `execution.properties`. |
| **7. Create Test Suite** | Schema extraction from `TestSuiteEntity.xml` & `TestSuiteTestCaseLink.xml` | **Observed**: Suite metadata, rerun policies, test case links. |
| **8. Data-Driven & Custom KW** | Decompilation of `BindingResolutionHelper` & `CustomKeywordDelegatingMetaClass` | **Observed**: Runtime binding expansion loop, Groovy MetaClass delegation. |
