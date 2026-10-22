# Katalon Studio — Installed Application Inventory & Technical Audit

## 1. Executive Summary

- **Reference Target**: Katalon Studio
- **Installation Path**: `/Applications/Katalon Studio.app`
- **Application Bundle ID**: `com.kms.katalon.product.product`
- **Installed Version**: `11.6.0` (Build Number: `239`)
- **Underlying Platform**: Eclipse RCP 4.41 (`Eclipse 4.41 for Mac OS X`, OSGi Equinox Framework)
- **Runtime Environment**: Bundled Eclipse Adoptium Temurin OpenJDK 21 LTS (`Temurin-21.0.12+8`)
- **Native Binary Architecture**: Mach-O 64-bit `x86_64` thin executable
- **Primary Automation Engines**: Selenium WebDriver 4.46.0/4.49.0, Appium Java Client 10.0.0, Cucumber 7.33.0/7.34.6, Groovy 3.0.25
- **Diagnostic / Extensibility Interface**: Embedded Model Context Protocol (MCP) server on port `33699` (`com.katalon.automation.mcp`) and BrowserMob Proxy 2.1.5

---

## 2. Application Bundle Structure & Metadata

### 2.1 File Hierarchy Overview

```text
/Applications/Katalon Studio.app/
└── Contents/
    ├── Info.plist                     # macOS application properties and bundle identity
    ├── MacOS/
    │   ├── katalon                    # Mach-O 64-bit x86_64 bootstrap executable (50,960 bytes)
    │   └── config/                    # Default runtime configuration directory
    ├── Eclipse/
    │   ├── artifacts.xml              # Eclipse p2 bundle artifact repository catalog
    │   ├── configuration/             # OSGi configuration, Equinox bundle cache, runtime resources
    │   │   ├── config.ini             # OSGi framework startup properties and bundle start levels
    │   │   └── resources/             # Shipped drivers, source JARs, extensions, templates
    │   ├── features/                  # Eclipse feature group manifests
    │   ├── jre/                       # Adoptium Temurin OpenJDK 21.0.12+8 runtime environment
    │   ├── katalon.ini                # Eclipse launcher JVM arguments and startup directives
    │   ├── p2/                        # Equinox p2 provisioning engine store
    │   └── plugins/                   # 626 OSGi bundle JARs (Katalon Core, Eclipse JDT/SWT, third-party)
    ├── Resources/
    │   └── icon.icns                  # macOS application icon asset
    └── _CodeSignature/
        └── CodeResources              # Code signature directory seals
```

### 2.2 Info.plist Properties

| Property | Value | Rationale / Verification |
| :--- | :--- | :--- |
| `CFBundleDisplayName` | `Katalon Studio` | User-visible display name |
| `CFBundleExecutable` | `katalon` | Entry-point binary in `Contents/MacOS/` |
| `CFBundleIdentifier` | `com.kms.katalon.product.product` | Application domain identity |
| `CFBundleShortVersionString` | `11.6.0` | Semantic version string |
| `CFBundleVersion` | `11.6.0` | Internal build version string |
| `CFBundleGetInfoString` | `Eclipse 4.41 for Mac OS X...` | Verifies Eclipse 4.41 base platform |
| `CFBundleURLTypes` | `katalonstudio://` | Registered URL scheme for external deep linking |
| `Eclipse` | `["-keyring", "~/.eclipse_keyring"]` | Default user keyring location |
| `NSHighResolutionCapable` | `true` | Retina display support |
| `NSRequiresAquaSystemAppearance` | `true` | Aqua system appearance compatibility |

### 2.3 Code Signing & Entitlements

The Mach-O binary was inspected via REA's `inspect_signature` tool (Evidence ID: `ev_0dd9a9530f1be8b8750e2fdd52b94dee50dd0ebda8e5fe3b5e1f73c3d4ae3483`):
- **Signer Identity**: `Developer ID Application: Henry Rosenblath III (W5MH2XPH84)`
- **Team Identifier**: `W5MH2XPH84`
- **Hardened Runtime**: Enabled
- **Active Entitlements**:
  - `com.apple.security.cs.allow-jit`: Enables Dynamic JVM bytecode JIT compilation.
  - `com.apple.security.cs.allow-unsigned-executable-memory`: Required by HotSpot JVM for execution of dynamic machine code.
  - `com.apple.security.cs.disable-executable-page-protection`: Permits JIT memory write/execute flipping.
  - `com.apple.security.cs.disable-library-validation`: Permits dynamic loading of third-party dylibs and JNI libraries (`libjli.dylib`, `libswt-cocoa-*.jnilib`).
  - `com.apple.security.cs.allow-dyld-environment-variables`: Permits passing environment flags to the dynamic linker.

---

## 3. Main Executable & Launcher Configuration

### 3.1 Native Launcher (`Contents/MacOS/katalon`)
- **Format**: Mach-O 64-bit thin binary (`x86_64`), little-endian.
- **SHA-256**: `16313c0a32cc6b886979662b50c437fa0e0092c81f1b5940d4fa4e2c8071a6f4`
- **Dynamic Libraries Loaded**:
  - `/System/Library/Frameworks/Cocoa.framework`
  - `/System/Library/Frameworks/AppKit.framework`
  - `/System/Library/Frameworks/CoreFoundation.framework`
  - `/System/Library/Frameworks/Foundation.framework`
  - `/usr/lib/libobjc.A.dylib`
  - `/usr/lib/libSystem.B.dylib`
- **Hopper Disassembly Findings**:
  - Exported functions: `_main`, `_original_main`, `_readIniFile`, `_getIniFile`, `_readConfigFile`, `_parseArgs`, `_findFile`, `_checkPath`, `_loadLibrary`, `_unloadLibrary`, `_findSymbol`, `_resolveSymlinks`.
  - Function `_readIniFile` decompiled to a configuration parser that resolves `katalon.ini` relative to the bundle and parses JVM arguments before dynamically loading the Java Virtual Machine via `libjli.dylib`.

### 3.2 Launcher INI Configuration (`Contents/Eclipse/katalon.ini`)

```ini
-startup
../Eclipse/plugins/org.eclipse.equinox.launcher_1.8.0.v20260804-1928.jar
--launcher.library
../Eclipse/plugins/org.eclipse.equinox.launcher.cocoa.macosx.x86_64_1.2.1600.v20260804-1928
-data
@noDefault
-eclipse.keyring
@user.home/.katalon/secure_storage/katalon.keyring
-vm
../../Contents/Eclipse/jre/lib/libjli.dylib
-vmargs
-XX:CompileCommand=quiet
-XX:CompileCommand=exclude org.eclipse.jdt.internal.core.dom.rewrite.ASTRewriteAnalyzer::getExtendedRange
-XX:+UseG1GC
-XX:+UseStringDeduplication
-Xms256m
-Dfile.encoding=utf-8
--add-opens=java.base/java.lang=ALL-UNNAMED
--add-opens=java.base/java.util=ALL-UNNAMED
-Dchromium.args=--disable-features=SystemNotifications --disable-gpu --disable-software-rasterizer
-Dchromium.white_bg_color=true
-Dgroovy.antlr4=false
-Dorg.apache.lucene.store.MMapDirectory.enableMemorySegments=false
-Xmx2048m
-XstartOnFirstThread
-Dorg.eclipse.swt.internal.carbon.smallFonts
-Dsun.java2d.metal=false
```

**Key Parameters Analyzed**:
1. `-vm ../../Contents/Eclipse/jre/lib/libjli.dylib`: Explicitly targets the bundled OpenJDK 21 Java Launcher Interface library.
2. `-Xms256m -Xmx2048m`: Initial 256 MB heap expanding to 2 GB maximum.
3. `-XX:+UseG1GC -XX:+UseStringDeduplication`: Low-latency Garbage First collector with automatic JVM string memory deduplication.
4. `-Dgroovy.antlr4=false`: Forces Groovy 3 compiler to use the classic ANTLR2 grammar for backwards compatibility with legacy test scripts.
5. `-XstartOnFirstThread`: Mandatory macOS requirement for Eclipse SWT / Cocoa event loop processing.

---

## 4. Bundled Java Runtime Environment (JRE)

- **Location**: `/Applications/Katalon Studio.app/Contents/Eclipse/jre`
- **Vendor / Build**: Eclipse Adoptium Temurin OpenJDK 21 LTS (`Temurin-21.0.12+8`)
- **Java Version**: `21.0.12` (Build date: `2026-07-21`)
- **Architecture**: Darwin `x86_64`
- **JVM Variant**: Hotspot 64-Bit Server VM (mixed mode)
- **Completeness**: Full JDK image. Shipped binaries include `bin/java`, `bin/javac`, `bin/javap`, `bin/jcmd`, `bin/jconsole`, `bin/jfr`, `bin/jshell`.

---

## 5. Plugin Ecosystem & Internal Subsystems

The application bundles **626 OSGi plugin JARs** in `Contents/Eclipse/plugins/`. Key subsystems were identified and categorized:

### 5.1 Katalon Core Subsystems (`com.kms.katalon.*` / `com.katalon.*`)

| Bundle Name | Version | Responsibility |
| :--- | :--- | :--- |
| `com.kms.katalon.core` | `1.0.0.202610060756` | Central runtime engine: TestObject model, TestCaseFactory, KeywordLogger, Exception hierarchy. |
| `com.kms.katalon.core.webui` | `1.0.0.202610060756` | Web automation implementation: Built-in Groovy keywords, Selenium WebDriver factory, CDP bindings. |
| `com.kms.katalon.core.mobile` | `1.0.0.202610060756` | Mobile automation implementation: Appium driver management and mobile keywords. |
| `com.kms.katalon.core.webservice` | `1.0.0.202610060756` | REST/SOAP API execution engine: Request builders, response assertions, OpenAPI parser. |
| `com.kms.katalon.core.cucumber` | `1.0.0.202610060756` | Gherkin feature runner and Cucumber JVM bridge. |
| `com.kms.katalon.composer.*` | `1.0.0.202610060756` | Eclipse SWT UI editors: Test Case editor, Object Repository tree, Test Suite builder, Spy/Recorder dialogs. |
| `com.kms.katalon.dal.file` | `1.0.0.202610060756` | Data Access Layer: EclipseLink OXM / XML bindings for `.prj`, `.tc`, `.rs`, `.ts`, and `.dat` files. |
| `com.katalon.automation.mcp` | `1.0.0.202610060756` | Embedded Model Context Protocol server (`io.modelcontextprotocol.sdk.mcp-core_1.1.4`) on port `33699`. |
| `com.katalon.selfhealing.execution` | `1.0.0.202610060756` | Broken locator self-healing execution pipeline. |
| `com.katalon.katalon-studio-smart-xpath` | `1.0.0.202610060756` | Multi-strategy XPath scoring and generation. |

### 5.2 Shipped Source Libraries (`Contents/Eclipse/configuration/resources/source/`)
Katalon packages complete Java and Groovy source JARs for user projects:
- `com.kms.katalon.core-sources.jar`: Contains source definitions for `TestObject.java`, `TestCase.java`, `TestCaseExecutor.java`, `TestSuiteExecutor.java`, `KeywordLogger.java`.
- `com.kms.katalon.core.webui-sources.jar`: Contains all built-in Groovy keyword implementations (`ClickKeyword.groovy`, `GetTextKeyword.groovy`, `VerifyElementPresentKeyword.groovy`, `OpenBrowserKeyword.groovy`).
- `com.kms.katalon.core.mobile-sources.jar`, `com.kms.katalon.core.webservice-sources.jar`, `com.kms.katalon.core.cucumber-sources.jar`.

### 5.3 Embedded Third-Party Frameworks & Utilities

| Dependency | Version | Purpose in Katalon |
| :--- | :--- | :--- |
| **Selenium WebDriver** | `4.46.0` / `4.49.0` | Browser driver automation (`selenium-chrome-driver`, `selenium-firefox-driver`, `selenium-safari-driver`, `selenium-manager`). |
| **Appium Java Client** | `10.0.0` | Mobile automation on iOS/Android (`io.appium.java-client`). |
| **Cucumber JVM** | `7.33.0` / `7.34.6` | BDD scenario execution (`cucumber-core`, `cucumber-java`, `cucumber-junit`). |
| **Groovy Runtime** | `3.0.25` / `3.0.17` | Test script dynamic execution and custom keyword compilation. |
| **BrowserMob Proxy** | `2.1.5` | Embedded HTTP/HTTPS proxy for network request interception, HAR capture, and mock responses. |
| **Katalon Image Recognition** | `1.0.0` | OpenCV / visual-based element locator matcher. |
| **Selenium Shutterbug** | `1.1` | Full-page and element-level screenshot capture. |
| **Swagger Parser** | `1.0.67-fat` | OpenAPI specification ingestion for web service testing. |
| **Model Context Protocol** | `1.1.4` | Standardized agent interface (`io.modelcontextprotocol.sdk.mcp-core`). |

---

## 6. Bundled Drivers & Browser Extensions

### 6.1 WebDrivers (`Contents/Eclipse/configuration/resources/drivers/`)
- **ChromeDriver**: `chromedriver_mac/chromedriver` (Version: `154.0.8037.92`)
- **GeckoDriver**: `firefox_mac/geckodriver` (Version: `0.35.0`)
- **EdgeChromium Driver**: `edgechromium_mac/msedgedriver`

### 6.2 Browser Extensions (`Contents/Eclipse/configuration/resources/extensions/`)
Unpacked browser extensions used for the interactive Web Recorder and Object Spy:
- Locations: `Chrome/Object Spy/`, `Chrome/Recorder/`, `Edge Chromium/Object Spy/`, `Edge Chromium/Recorder/`
- Architecture: JavaScript extensions leveraging Selenium IDE BrowserBot (`selenium-api.js`, `selenium-browserbot.js`, `selenium-commandhandlers.js`, `webdriver.js`). They inject DOM listeners into the active browser page and broadcast element locator candidates back to Katalon Studio.

---

## 7. Diagnostic Artifacts & Live Process State

### 7.1 Active Process Profile
- **Process ID**: `7888` (`/Applications/Katalon Studio.app/Contents/MacOS/katalon`)
- **Listening Ports**:
  - `127.0.0.1:33699`: HTTP/SSE Streamable Model Context Protocol (MCP) server.
  - `*:50513` and `*:50521`: Eclipse OSGi / Jetty internal RPC communication endpoints.
- **Runtime Lock**: `~/.katalon/.gui_running.lock`
- **User Settings**: `~/.katalon/application.properties` (contains build `239`, version `11.6.0`, SSO/API_KEY auth status).
- **Studio Assist Configuration**: `~/.katalon/studioassist/mcp-server.properties` (`port=33699`, `auth.enabled=false`, `status=RUNNING`).

---

## 8. Verification & Certainty Ledger

| Item | Status | Verification Method |
| :--- | :--- | :--- |
| Application bundle & version | **Verified** | Inspected `Info.plist`, `release`, and `application.properties`. |
| Code signature & entitlements | **Verified** | REA `inspect_signature` and `codesign -d`. |
| Native launcher internals | **Verified** | REA + Hopper decompilation of `_readIniFile`. |
| Bundled JDK distribution | **Verified** | `bin/java -version` and `release` manifest. |
| OSGi plugins & frameworks | **Verified** | Directory enumeration (626 JARs), `MANIFEST.MF`, and `javap`. |
| Built-in keyword implementations | **Verified** | Shipped Groovy source extraction from `com.kms.katalon.core.webui-sources.jar`. |
| Project & entity XML schemas | **Verified** | Extracted EclipseLink OXM mappings from `com.kms.katalon.dal.file_1.0.0.202610060756.jar`. |
| Active MCP server & port | **Verified** | Checked `mcp-server.properties`, `lsof -p 7888`, and HTTP probes. |
