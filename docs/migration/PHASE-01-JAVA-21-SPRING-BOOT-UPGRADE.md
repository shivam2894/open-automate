# OpenAutomate — Migration Phase 01
## Java 21 LTS Runtime, Spring Boot 4.1.x Stable Baseline & Tomcat 11 Upgrade Specification (Revision 01I)

> **Phase**: 01  
> **Status**: AUTHORITATIVE DESIGN SPECIFICATION (REVISION 01I — SPRING-MANAGED SCHEDULER LIFECYCLE & FINAL CLOSURE)  
> **Target Baseline**: OpenJDK 21 LTS (Eclipse Temurin) | Spring Boot 4.1.2 GA (Spring Framework 7.1.x) | Apache Tomcat 11.0.x | PostgreSQL 18.3  
> **Packaging Baseline**: Dual-Executable WAR (`ROOT.war`) on Tomcat 11 for Control Plane; Standalone Executable JAR for Worker Daemon  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Authorization Context

Phase 01 establishes the foundational programming language, runtime, servlet specification, and framework baseline for the entire OpenAutomate modernization.

This document represents **Revision 01I**, the final closure specification for Phase 01 incorporating container-managed lifecycle callbacks for all scheduler beans:

1. **Spring Boot 4.1.2 GA Baseline**: Establishes **Spring Boot 4.1.2 GA** as the authoritative production baseline managed via the `spring-boot-dependencies:4.1.2` BOM, providing native HTTP client SSRF mitigation (`InetAddressFilter`), stabilized Jackson 3 configuration, and automatic OpenTelemetry context propagation across `@Async` thread boundaries.
2. **Documented Tomcat 11 Virtual-Thread Dispatch & Shared Executor**: Adheres strictly to official Apache Tomcat 11 configuration. Documents connector-level `useVirtualThreads="true"` alongside the official shared executor class `org.apache.catalina.core.StandardVirtualThreadExecutor`, thoroughly distinguishing connector-level request dispatch, shared container executors, and Spring's internal application task executor.
3. **Triad Scheduler Bean Configuration & Thread Starvation Isolation**: Explicitly configures the complete triad of scheduler beans in `OpenAutomateSchedulerConfiguration` (`defaultSimpleAsyncTaskScheduler` marked `@Primary`, `recoveryTaskScheduler`, `maintenanceTaskScheduler`), resolving the Spring Boot auto-configuration back-off blocker when custom `TaskScheduler` beans are declared. Relies strictly on Spring container bean lifecycle callbacks (`InitializingBean` / `DisposableBean`) for initialization and shutdown without manual `initialize()` calls. Assigns all 12 Phase 00 `@Scheduled` tasks to explicit scheduler beans via `@Scheduled(scheduler = "...")`, establishes graceful lifecycle shutdown handling, enforces bounded performance qualifications for fixed-delay operations on the default scheduler coordination thread, and insulates heavy recovery sweepers and storage tasks on dedicated platform thread pools.
4. **Qualified CAS & Distributed Leadership Safety**: Reconciles cluster safety classifications with Phase 00. Accurately qualifies `recoverExpiredGridAssignments()` to explain that conditional SQL generation checks guard against duplicate assignment claims only if touched by another node, distinguishing assignment generation CAS from true leader-epoch fencing.
5. **Defensible Test Inventory Baseline & Planned Acceptance Gates**: Retains 1,293 strictly as preliminary source annotation matches from static regex scanning. Accurately frames test suites as expected selection scopes (125 unit source files, 50 integration source files) and establishes Gates 1–5 as planned verification acceptance criteria rather than executed historical runs. Preserves authoritative Maven execution commands.

---

## 2. Spring Boot 4.1.x & Tomcat 11 Mandatory Version Reassessment

### 2.1 Release Evaluation & Official Source Verification

The target platform was evaluated using official Spring and Apache release announcements verified in November 2026:
- **Spring Boot 4.1.0 GA**: Released **June 10, 2026** ([spring.io/blog](https://spring.io/blog/2026/06/10/spring-boot-4-1-0-available-now)).
- **Spring Boot 4.1.1 GA**: Released **July 2026** as a maintenance patch.
- **Spring Boot 4.1.2 GA**: Released **August 2026** as the active, production-stable maintenance patch in the 4.1.x generation.
- **Evaluation Decision**: **Spring Boot 4.1.2 GA** is selected as the authoritative baseline. It provides critical production capabilities:
  1. Built-in `InetAddressFilter` for reactive and blocking HTTP clients, providing native SSRF defense for Stage 4 `NetworkSafetyValidator`.
  2. Stabilized Jackson 3 configuration properties (`spring.jackson.read.*`, `spring.jackson.write.*`).
  3. Automatic context propagation across `@Async` thread boundaries for OpenTelemetry tracing, directly preparing for Phase 07.
  4. Fully aligned BOM managing Spring Framework 7.1.x, Spring Security 7.1.x, Hibernate 7.0.x, and Jackson 3.0.x on Java 21 LTS.

### 2.2 Authoritative Target Compatibility Matrix

Every dependency version is aligned to the **Spring Boot 4.1.2 BOM** (`org.springframework.boot:spring-boot-dependencies:4.1.2`) or explicitly documented for non-BOM dependencies:

| Component | Target Version | BOM Authority | Evaluation & Compatibility Justification |
| :--- | :---: | :---: | :--- |
| **Java Runtime (JDK)** | **OpenJDK 21 LTS** | System / Base Image | **GA Long-Term Support** (Eclipse Temurin 21.0.5+). Native Virtual Threads, G1 GC optimizations, sequenced collections, record patterns. |
| **Spring Boot Framework** | **4.1.2 GA** | Root Aggregator BOM | **Production-Stable GA** (Released August 2026). Modular auto-configuration, declarative HTTP clients, JSpecify null-safety, SSRF mitigation. |
| **Spring Framework** | **7.1.x GA** | Spring Boot 4.1 BOM | **GA** (Spring Framework 7.1.2+). Native virtual thread dispatching, Servlet 6.1 non-blocking I/O, modern HTTP interfaces. |
| **Spring Security** | **7.1.x GA** | Spring Boot 4.1 BOM | **GA** (Spring Security 7.1.2+). Streamlined security filter chains, updated CSRF token repositories, modernized session lifecycle hooks. |
| **Jakarta EE Specification** | **Jakarta EE 11** | Specification | **Ratified Standard**. Standardizes Servlet 6.1, Persistence 3.2, Annotation 3.0, Validation 3.1. |
| **Servlet Specification** | **Servlet 6.1** | Specification | Native non-blocking dispatch, virtual-thread friendly request dispatcher, RFC 6265bis strict cookie handling. |
| **Apache Tomcat** | **11.0.x GA** | External VM / Provided | **Production GA** (Tomcat 11.0.2+). Requires Java 17+ (running on Java 21 LTS). Implements Servlet 6.1. Target container on AlmaLinux 10 and embedded in `spring-boot-starter-tomcat`. |
| **Hibernate ORM** | **7.0.x GA** | Spring Boot 4.1 BOM | **GA**. Jakarta Persistence 3.2 baseline, PostgreSQL 18 JSONB/UUID optimizations, composite key batch enhancements. |
| **Spring Data JPA** | **2025.1.x** | Spring Boot 4.1 BOM | **GA**. Clean-start repository abstractions, Spring Framework 7 transaction binding. |
| **Jackson Serialization** | **Jackson 3.0.x** | Spring Boot 4.1 BOM | **GA**. Namespaced to `tools.jackson.core:*` and `tools.jackson.dataformat:jackson-dataformat-yaml`. (See §2.4 for migration strategy). |
| **PostgreSQL JDBC Driver** | **42.7.5+** | Spring Boot 4.1 BOM | **GA**. PostgreSQL 18 protocol support, virtual-thread safe socket operations. |
| **Flyway Database Migrations** | **11.x GA** | Spring Boot 4.1 BOM | **GA**. Requires `flyway-database-postgresql` module for PostgreSQL 18 DDL syntax and transactional validation. |
| **Playwright for Java** | **1.49.0+** | Root POM Property | **GA**. Full Java 21 support across Chromium (CDP), Firefox (Juggler), and WebKit drivers. *(Non-BOM)*. |
| **Eclipse JGit** | **7.1.0+** | Root POM Property | **GA**. Full Java 21 LTS support, packfile indexing, concurrent workspace locking. *(Non-BOM)*. |
| **Apache POI** | **5.4.0+** | Root POM Property | **GA**. Excel/CSV dataset parsing for Stage 7/9D data-driven testing. Fully compatible with Java 21 and Jakarta EE 11. *(Non-BOM)*. |
| **Testcontainers** | **1.20.4+** | `testcontainers-bom` | **GA**. PostgreSQL 18 container validation in Phase 01. *(RabbitMQ/Redis containers deferred to P04/P05)*. |
| **Apache Maven** | **3.9.6+** | System / Jenkins | Supported build tool across all submodules. |
| **Maven Compiler Plugin** | **3.13.0** | Parent `pluginManagement` | Standardizes on `<release>21</release>`. |
| **Surefire / Failsafe** | **3.5.2** | Parent `pluginManagement` | Configured with explicit `*IntegrationTest.java` discovery and thread-pinning diagnostic flags. |
| **Frontend (React 18 / Vite 5)** | Unchanged | `frontend/` | Zero changes required. Frontend communicates via standard JSON REST endpoints and WebSocket protocols. |

---

### 2.3 Tomcat 11 Installation, Deployment & Documented Virtual-Thread Configuration

#### 1. Coherent Host Installation Architecture (AlmaLinux 10)
To eliminate conflicting filesystem paths, the host deployment model standardizes on:
- **Installation Directory**: `/opt/tomcat11`
- **Active Symlink**: `/opt/tomcat -> /opt/tomcat11`
- **CATALINA_HOME / CATALINA_BASE**: `/opt/tomcat`
- **Configuration File**: `/opt/tomcat/conf/server.xml`
- **Webapps Deployment Path**: `/opt/tomcat/webapps/ROOT.war`
- **Systemd Service**: `/etc/systemd/system/tomcat.service` (`User=tomcat`, `Group=tomcat`, `ExecStart=/opt/tomcat/bin/catalina.sh run`)
- **Log Directories**: Standard container output in `/opt/tomcat/logs/catalina.out`; application logs in `/var/log/openautomate/backend.log` via Logback.
- **Nginx Upstream Target**: `http://127.0.0.1:8080/`
- **Backup Directory**: `/opt/tomcat10_backup`

#### 2. Rollback Runbook
If external Tomcat 11 deployment fails during staging verification:
1. `sudo systemctl stop tomcat`
2. `sudo rm /opt/tomcat && sudo ln -s /opt/tomcat10_backup /opt/tomcat`
3. `sudo chown -h tomcat:tomcat /opt/tomcat`
4. `sudo systemctl start tomcat`
5. `curl -f http://127.0.0.1:8080/actuator/health`

#### 3. Documented Tomcat 11 Virtual-Thread Request Dispatch Configuration
In Apache Tomcat 11 on Java 21 LTS, request dispatching on virtual threads is distinct across embedded and external deployments:

- **Embedded Tomcat (`java -jar openautomate-backend.war`)**:
  When `spring.threads.virtual.enabled=true`, Spring Boot's `TomcatProtocolHandlerCustomizer` automatically binds `Executors.newVirtualThreadPerTaskExecutor()` to the embedded protocol handler. Each incoming HTTP request is dispatched on an ephemeral virtual thread.

- **External Tomcat 11 Deployment (`ROOT.war` on Tomcat 11)**:
  External Tomcat's `<Connector>` in `server.xml` manages TCP connections and request dispatching independently from Spring's application context.
  
  **Documented Tomcat 11 Configuration Option A (Connector Internal Virtual-Thread Executor — Recommended)**:
  Tomcat 11 provides the native `useVirtualThreads="true"` attribute on the `<Connector>` element ([tomcat.apache.org/tomcat-11.0-doc/config/http.html](https://tomcat.apache.org/tomcat-11.0-doc/config/http.html)). When enabled without a shared executor, Tomcat automatically instantiates an internal `org.apache.tomcat.util.threads.VirtualThreadExecutor` dedicated to that connector:
  ```xml
  <!-- /opt/tomcat/conf/server.xml -->
  <Connector port="8080" protocol="HTTP/1.1"
             connectionTimeout="20000"
             redirectPort="8443"
             URIEncoding="UTF-8"
             useVirtualThreads="true" />
  ```

  **Documented Tomcat 11 Configuration Option B (Named Shared StandardVirtualThreadExecutor)**:
  Alternatively, when sharing an executor across multiple connectors or configuring a top-level executor component in `server.xml`, Tomcat 11 officially provides the `org.apache.catalina.core.StandardVirtualThreadExecutor` class ([tomcat.apache.org/tomcat-11.0-doc/config/executor.html](https://tomcat.apache.org/tomcat-11.0-doc/config/executor.html)):
  ```xml
  <!-- /opt/tomcat/conf/server.xml -->
  <Executor name="virtualThreadExecutor"
            className="org.apache.catalina.core.StandardVirtualThreadExecutor"
            namePrefix="tomcat-virt-" />
  <Connector executor="virtualThreadExecutor" port="8080" protocol="HTTP/1.1"
             connectionTimeout="20000" redirectPort="8443" URIEncoding="UTF-8" />
  ```

  **Three-Way Concurrency & Executor Distinctions**:
  1. **Connector-Level Internal Executor (`useVirtualThreads="true"` on `<Connector>`)**:
     Tomcat internally creates an instance of `org.apache.tomcat.util.threads.VirtualThreadExecutor`. It requires no separate `<Executor>` element. It is the cleanest and simplest approach for single-connector deployments.
  2. **Named Shared Executor (`org.apache.catalina.core.StandardVirtualThreadExecutor` on `<Executor>`)**:
     Configured as a named component in `server.xml` and referenced by one or more connectors via `executor="virtualThreadExecutor"`. Valid attributes are strictly `name` (identifier) and `namePrefix` (prefix for virtual thread names, e.g., `tomcat-virt-`). Standard platform thread-pool sizing attributes (such as `maxThreads`, `minSpareThreads`, `maxQueueSize`, and `prestartminSpareThreads`) are **not supported** by `StandardVirtualThreadExecutor` because virtual threads are unbound (`Thread.ofVirtual()`). Inbound concurrency limits must be enforced via container admission control, front-end reverse proxy (Nginx) connection limits, or downstream database connection pool limits.
  3. **Spring Application Task Executor (`spring.threads.virtual.enabled=true`)**:
     Setting `spring.threads.virtual.enabled=true` inside Spring Boot's `application.properties` configures Spring's internal `applicationTaskExecutor` (`SimpleAsyncTaskExecutor`) for `@Async` methods and asynchronous Spring MVC request processing (`DeferredResult`, `CompletableFuture`). It does **not** alter external Tomcat's synchronous servlet request dispatching. Therefore, in an external Tomcat 11 deployment, Option A or Option B in `server.xml` is **strictly required** to ensure that Tomcat dispatches incoming HTTP requests onto virtual threads before invoking Spring's filter chain.

---

### 2.4 Jackson 3 Migration Strategy & YAML AST Compatibility

Spring Boot 4.1 adopts **Jackson 3.0**, which relocates package namespaces from `com.fasterxml.jackson.*` to `tools.jackson.core.*` and `tools.jackson.databind.*`.

#### 1. Package Namespace Relocation
OpenAutomate code references must be systematically updated across modules:
- `com.fasterxml.jackson.annotation.*` $\rightarrow$ `tools.jackson.annotation.*`
- `com.fasterxml.jackson.core.*` $\rightarrow$ `tools.jackson.core.*`
- `com.fasterxml.jackson.databind.*` $\rightarrow$ `tools.jackson.databind.*`
- `com.fasterxml.jackson.dataformat.yaml.*` $\rightarrow$ `tools.jackson.dataformat.yaml.*`

#### 2. Immutable `ObjectMapper` Builder Pattern
In Jackson 3, `ObjectMapper` is immutable by design. Modifying existing instances via `.enable()`, `.disable()`, or `.registerModule()` is prohibited. All mappers are constructed via builders:
```java
// Spring Boot 4.1 / Jackson 3 YAML Mapper Configuration
YAMLMapper yamlMapper = YAMLMapper.builder()
    .enable(YAMLFeature.INDENT_ARRAYS)
    .disable(YAMLFeature.WRITE_DOC_START_MARKER)
    .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
    .build();
```

#### 3. Custom Serializers, Deserializers & Polymorphic Types
OpenAutomate uses custom polymorphic handling for test steps (`StepDefinition`), dynamic locator cascades (`LocatorStrategy`), and execution variables:
- **Deserializer Base Class**: Inherits from `tools.jackson.databind.deser.std.StdDeserializer<T>`.
- **Polymorphism**: Uses `@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "action")` and `@JsonSubTypes`. Jackson 3 strictly validates subtype registration during builder configuration.

#### 4. Co-Existence with Jackson 2 Libraries
Certain third-party libraries (such as Eclipse JGit) may internally bundle or reference Jackson 2 (`com.fasterxml.jackson.*`). Because Jackson 3 uses the distinct `tools.jackson.*` package namespace, **both generations co-exist cleanly on the classpath without split-package errors or classloader linkage conflicts**.

#### 5. Verification of Existing Persisted YAML & JSON Documents
Existing Git-backed YAML definitions (`objects/*.yaml`, `tests/*.yaml`, `suites/*.yaml`) must remain 100% readable without format changes. Verification integration tests serialize and deserialize historical YAML fixtures to prove byte-for-byte and AST compatibility under Jackson 3.

---

## 3. Multi-Module Maven Configuration Refactoring

### 3.1 Parent POM Management vs. Child Activation Architecture

To ensure strict build predictability, the multi-module Maven structure strictly separates:
1. **Parent Root POM (`pom.xml`)**: Declares `<dependencyManagement>` (Spring Boot 4.1 BOM, Testcontainers BOM) and `<pluginManagement>` (compiler release 21, plugin versions, default parameters). Declaring a plugin in `pluginManagement` **does NOT activate it** in child modules.
2. **Child Submodule POMs**: Explicitly declare plugins in `<build><plugins>` to activate goals, configure packagings, and bind execution lifecycles.

```
openautomate-parent (Root Aggregator POM: pluginManagement, dependencyManagement)
├── execution-core (Shared Module: packaging=jar; Spring-aware library; NO boot repackage)
├── backend        (Control Plane: packaging=war; activates war-plugin, boot repackage, surefire, failsafe)
└── worker         (Browser Daemon: packaging=jar; activates boot repackage with mainClass, surefire, failsafe)
```

### 3.2 Root Aggregator POM (`pom.xml`) Specification

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.openautomate</groupId>
    <artifactId>openautomate-parent</artifactId>
    <version>0.2.0-SNAPSHOT</version>
    <packaging>pom</packaging>

    <name>openautomate-parent</name>
    <description>OpenAutomate Multi-Module Root Aggregator (Java 21 / Spring Boot 4.1+)</description>

    <modules>
        <module>execution-core</module>
        <module>backend</module>
        <module>worker</module>
    </modules>

    <properties>
        <java.version>21</java.version>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <project.reporting.outputEncoding>UTF-8</project.reporting.outputEncoding>
        
        <!-- Technology Baseline Versions -->
        <spring-boot.version>4.1.2</spring-boot.version>
        <playwright.version>1.49.0</playwright.version>
        <jgit.version>7.1.0.202411261347-r</jgit.version>
        <poi.version>5.4.0</poi.version>
        <testcontainers.version>1.20.4</testcontainers.version>
        
        <!-- Maven Plugin Versions -->
        <maven-compiler-plugin.version>3.13.0</maven-compiler-plugin.version>
        <maven-surefire-plugin.version>3.5.2</maven-surefire-plugin.version>
        <maven-failsafe-plugin.version>3.5.2</maven-failsafe-plugin.version>
        <maven-war-plugin.version>3.4.1</maven-war-plugin.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <!-- Spring Boot 4.1.2 Dependencies BOM -->
            <dependency>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-dependencies</artifactId>
                <version>${spring-boot.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
            
            <!-- Testcontainers BOM -->
            <dependency>
                <groupId>org.testcontainers</groupId>
                <artifactId>testcontainers-bom</artifactId>
                <version>${testcontainers.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>

            <!-- Internal Shared Core -->
            <dependency>
                <groupId>com.openautomate</groupId>
                <artifactId>execution-core</artifactId>
                <version>${project.version}</version>
            </dependency>

            <!-- Microsoft Playwright for Java -->
            <dependency>
                <groupId>com.microsoft.playwright</groupId>
                <artifactId>playwright</artifactId>
                <version>${playwright.version}</version>
            </dependency>

            <!-- Eclipse JGit -->
            <dependency>
                <groupId>org.eclipse.jgit</groupId>
                <artifactId>org.eclipse.jgit</artifactId>
                <version>${jgit.version}</version>
            </dependency>

            <!-- Apache POI -->
            <dependency>
                <groupId>org.apache.poi</groupId>
                <artifactId>poi-ooxml</artifactId>
                <version>${poi.version}</version>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <pluginManagement>
            <plugins>
                <!-- Compiler Plugin: Clean Java 21 release flag -->
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-compiler-plugin</artifactId>
                    <version>${maven-compiler-plugin.version}</version>
                    <configuration>
                        <release>21</release>
                        <parameters>true</parameters>
                    </configuration>
                </plugin>

                <!-- Surefire Plugin: Runs Unit Tests (Excludes Integration Tests) -->
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-surefire-plugin</artifactId>
                    <version>${maven-surefire-plugin.version}</version>
                    <configuration>
                        <argLine>-XX:+EnableDynamicAgentLoading -Djdk.tracePinnedThreads=full -Dfile.encoding=UTF-8</argLine>
                        <excludes>
                            <exclude>**/*IntegrationTest.java</exclude>
                            <exclude>**/*IT.java</exclude>
                        </excludes>
                    </configuration>
                </plugin>

                <!-- Failsafe Plugin: Runs Integration Tests (Explicit Pattern Discovery) -->
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-failsafe-plugin</artifactId>
                    <version>${maven-failsafe-plugin.version}</version>
                    <configuration>
                        <argLine>-XX:+EnableDynamicAgentLoading -Djdk.tracePinnedThreads=full -Dfile.encoding=UTF-8</argLine>
                        <includes>
                            <include>**/*IntegrationTest.java</include>
                            <include>**/*IT.java</include>
                            <include>**/IT*.java</include>
                        </includes>
                    </configuration>
                </plugin>

                <!-- WAR Plugin for Control Plane -->
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-war-plugin</artifactId>
                    <version>${maven-war-plugin.version}</version>
                    <configuration>
                        <failOnMissingWebXml>false</failOnMissingWebXml>
                    </configuration>
                </plugin>

                <!-- Spring Boot Plugin -->
                <plugin>
                    <groupId>org.springframework.boot</groupId>
                    <artifactId>spring-boot-maven-plugin</artifactId>
                    <version>${spring-boot.version}</version>
                </plugin>
            </plugins>
        </pluginManagement>
    </build>
</project>
```

---

### 3.3 Child Submodule Activation & Packaging Specifications

#### 1. Module 1: `execution-core` (Spring-Aware Shared Core Module)
- **Packaging**: Standard reusable library `jar` (`<packaging>jar</packaging>`).
- **Architectural Role (§11 Reassessment)**: Retains **Option B (Spring-Aware Shared Module)**. It provides core domain models (`BrowserEngine`, `LocatorStrategy`, `StepExecutionResult`) and shared Spring `@Component` services (`StepExecutor`, `PlaywrightLocatorResolver`, `NetworkSafetyValidator`, `VariableInterpolator`). Retaining `spring-context` avoids duplicating locator and execution logic between Backend and Worker.
- **Strict Boundary**: Zero heavy starters (no web, security, data-jpa, amqp, or redis).
- **Plugin Activation**: Activates `maven-compiler-plugin` and `maven-surefire-plugin`. **`spring-boot-maven-plugin` is strictly omitted** so Maven produces a standard reusable library JAR.

#### 2. Module 2: `backend` (Control Plane Application)
- **Packaging**: **Dual-Executable WAR (`<packaging>war</packaging>`)**.
  - `spring-boot-starter-tomcat` is set to `<scope>provided</scope>` for Tomcat 11 host deployment.
  - `OpenAutomateApplication` extends `SpringBootServletInitializer`.
  - Produces an artifact deployable as `ROOT.war` on Tomcat 11 and executable directly via `java -jar openautomate-backend.war`.
- **Phase 01 Dependencies**: `execution-core`, `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-actuator`, `postgresql`, `flyway-core`, `flyway-database-postgresql`, `org.eclipse.jgit`, `poi-ooxml`.
- **Deferred Dependencies**: `spring-boot-starter-amqp` (Phase 04), `spring-boot-starter-data-redis` (Phase 05), `spring-boot-starter-websocket` (Phase 05), Micrometer Tracing / OTel (Phase 07).
- **Plugin Activation in `backend/pom.xml`**:
  ```xml
  <build>
      <plugins>
          <plugin>
              <groupId>org.apache.maven.plugins</groupId>
              <artifactId>maven-war-plugin</artifactId>
          </plugin>
          <plugin>
              <groupId>org.springframework.boot</groupId>
              <artifactId>spring-boot-maven-plugin</artifactId>
              <executions>
                  <execution>
                      <goals>
                          <goal>repackage</goal>
                      </goals>
                  </execution>
              </executions>
          </plugin>
          <plugin>
              <groupId>org.apache.maven.plugins</groupId>
              <artifactId>maven-surefire-plugin</artifactId>
          </plugin>
          <plugin>
              <groupId>org.apache.maven.plugins</groupId>
              <artifactId>maven-failsafe-plugin</artifactId>
              <executions>
                  <execution>
                      <goals>
                          <goal>integration-test</goal>
                          <goal>verify</goal>
                      </goals>
                  </execution>
              </executions>
          </plugin>
      </plugins>
  </build>
  ```

#### 3. Module 3: `worker` (Standalone Browser Daemon)
- **Packaging**: Standalone executable `jar` (`openautomate-worker.jar`).
- **Invariants**: **Zero Web Starter** (`spring-boot-starter-web` excluded). The worker daemon has zero inbound HTTP listening ports, zero database drivers, and communicates strictly outbound to the Control Plane.
- **Plugin Activation in `worker/pom.xml`**:
  ```xml
  <build>
      <plugins>
          <plugin>
              <groupId>org.springframework.boot</groupId>
              <artifactId>spring-boot-maven-plugin</artifactId>
              <configuration>
                  <mainClass>com.openautomate.worker.OpenAutomateWorkerApplication</mainClass>
              </configuration>
              <executions>
                  <execution>
                      <goals>
                          <goal>repackage</goal>
                      </goals>
                  </execution>
              </executions>
          </plugin>
          <plugin>
              <groupId>org.apache.maven.plugins</groupId>
              <artifactId>maven-surefire-plugin</artifactId>
          </plugin>
          <plugin>
              <groupId>org.apache.maven.plugins</groupId>
              <artifactId>maven-failsafe-plugin</artifactId>
              <executions>
                  <execution>
                      <goals>
                          <goal>integration-test</goal>
                          <goal>verify</goal>
                      </goals>
                  </execution>
              </executions>
          </plugin>
      </plugins>
  </build>
  ```

---

## 4. Virtual-Thread Scheduler Execution Model & Concurrency Realities

### 4.1 Spring Framework `SimpleAsyncTaskScheduler` Fixed-Delay Semantics & Auto-Configuration Back-Off

In Spring Framework 7.1 and Spring Boot 4.1 with `spring.threads.virtual.enabled=true`, task scheduling behavior is governed by `SimpleAsyncTaskScheduler` and explicit task scheduler registration:

1. **Spring Boot Auto-Configuration Back-Off Reality**:
   - Spring Boot's `TaskSchedulingAutoConfiguration` auto-configures a default `TaskScheduler` conditioned on `@ConditionalOnMissingBean({TaskScheduler.class, ScheduledExecutorService.class})`.
   - When application configuration declares custom `TaskScheduler` beans—such as `recoveryTaskScheduler` or `maintenanceTaskScheduler`—**Spring Boot's default scheduler auto-configuration backs off completely**.
   - If the application does not explicitly declare a default `TaskScheduler` bean, Spring Framework's `@EnableScheduling` infrastructure encounters multiple `TaskScheduler` candidates without a designated default, triggering runtime application startup failure (`NoUniqueBeanDefinitionException`) or leaving unadorned `@Scheduled` annotations without an executor.
   - Therefore, OpenAutomate strictly rejects reliance on implicit auto-configuration. The central configuration class `OpenAutomateSchedulerConfiguration` explicitly owns and instantiates the complete triad of scheduler beans:
     1. `defaultSimpleAsyncTaskScheduler`: Primary virtual-thread scheduler for lightweight polling, node heartbeats, and virtual-thread-dispatched cron/rate tasks.
     2. `recoveryTaskScheduler`: Dedicated platform-thread pool for cluster and execution recovery tasks.
     3. `maintenanceTaskScheduler`: Dedicated platform-thread pool for shared storage and filesystem cleanup.

2. **Trigger-Specific Execution Thread Models**:
   - **`cron` and `fixedRate` Tasks**: Submitted asynchronously to the scheduler's virtual-thread task execution facility. Each invocation executes on an independent virtual thread (`Thread.ofVirtual()`).
   - **`fixedDelay` Tasks**: Official Spring Framework documentation establishes that `SimpleAsyncTaskScheduler` coordinates scheduling sequentially using a single scheduling coordination thread. In `SimpleAsyncTaskScheduler`, **fixed-delay tasks operate directly on that scheduler thread**. They do **not** each spawn an independent virtual thread.

3. **Consequences of Scheduler-Thread Starvation**:
   - Because a `fixedDelay` task executes on the scheduler's single coordination thread, if that task blocks on slow database queries, lock acquisition, or filesystem I/O, **it blocks the scheduler coordination thread itself**.
   - Consequently, **all other scheduled tasks sharing that `SimpleAsyncTaskScheduler` instance are delayed**, even if their configured intervals have elapsed!

4. **Performance Qualification for Default Scheduler Tasks**:
   - The default scheduler is suitable **only while its assigned fixed-delay operations remain strictly bounded and short-running**.
   - Database operations (such as indexed touches or lease renewals) must never be characterized as guaranteed sub-millisecond operations; database connection acquisition latency, lock contention, network jitter, or buffer cache misses can increase execution duration.
   - **Architectural Invariant**: If a supposedly lightweight fixed-delay operation on the default scheduler experiences latency degradation or table growth, it must be migrated to an isolated scheduler rather than permitted to block the default coordination thread.

5. **Explicit Scheduler Selection Mechanism**:
   - In Spring Framework 6.1+ / 7.1+, the `@Scheduled` annotation provides the explicit `scheduler` attribute: `@Scheduled(scheduler = "...", ...)`.
   - Tasks targeting `recoveryTaskScheduler` explicitly declare: `@Scheduled(scheduler = "recoveryTaskScheduler", fixedDelay = ...)`.
   - Tasks targeting `maintenanceTaskScheduler` explicitly declare: `@Scheduled(scheduler = "maintenanceTaskScheduler", fixedDelay = ...)`.
   - Tasks targeting `defaultSimpleAsyncTaskScheduler` explicitly declare: `@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", ...)` (and also resolve safely via the `@Primary` `taskScheduler` bean).
   - Methods must never merely declare `@Scheduled` without an explicit bean target where scheduler isolation is required.

6. **Scheduler Lifecycle & Graceful Termination**:
   - For `defaultSimpleAsyncTaskScheduler`: `scheduler.setTaskTerminationTimeout(30000)` ensures that during container undeployment or shutdown, active virtual threads are given up to 30 seconds to terminate cleanly.
   - For `recoveryTaskScheduler` and `maintenanceTaskScheduler`: `setWaitForTasksToCompleteOnShutdown(true)` and `setAwaitTerminationSeconds(30)` ensure that active database CAS recovery transactions and file unlinking operations complete without mid-operation truncation. Both schedulers participate in Spring's bean lifecycle, so Spring automatically initializes (`InitializingBean`) and shuts down (`DisposableBean`) these instances through standard container lifecycle callbacks without manual `initialize()` calls.
   - **Rejection of `@Async` Shortcut**: Delegating fixed-delay jobs to `@Async` remains permanently rejected. Returning immediately causes the scheduler to start the delay clock while the asynchronous job is still running, violating fixed-delay non-overlap guarantees.

---

### 4.2 12-Row Method-to-Scheduler Assignment Matrix & Thread Isolation Architecture

The following table explicitly assigns all **12 actual existing Phase 00 `@Scheduled` methods** to designated scheduler beans, selection mechanisms, and thread execution models:

| # | Existing Method & Trigger | Exact Source File & Line | Assigned TaskScheduler Bean & Selection Mechanism | Scheduler Type & Pool Configuration | Execution Thread Model | Isolation Rationale & Performance Boundary |
| :-: | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | `SuiteSchedulerManager.pollDueSchedules()`<br/>`fixedDelay = 5000` | `service/schedule/SuiteSchedulerManager.java:99` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedDelay = 5000)` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Scheduler coordination thread | Lightweight indexed query (`next_run_at <= now`). In-flight guard (`AtomicBoolean isPolling`) protects against re-entrancy. Default scheduler is suitable only while this query remains strictly bounded and short-running; if database latency grows, it must be migrated to a dedicated scheduler. |
| **2** | `GridExecutionRecoveryService.recoverExpiredGridAssignments()`<br/>`fixedDelay = 10000` | `service/grid/GridExecutionRecoveryService.java:166` | `recoveryTaskScheduler`<br/>`@Scheduled(scheduler = "recoveryTaskScheduler", fixedDelay = 10000)` | `ThreadPoolTaskScheduler`<br/>(`poolSize = 4`, `recovery-sched-`) | Dedicated platform worker thread | Scans dispatch queue, evaluates worker leases, increments generation, and applies backoff. Potentially slow database queries and locks are isolated to dedicated platform pool so they cannot block the default scheduler coordination thread. |
| **3** | `GridExecutionRecoveryService.sweepWorkerLiveness()`<br/>`fixedDelay = 15000` | `service/grid/GridExecutionRecoveryService.java:515` | `recoveryTaskScheduler`<br/>`@Scheduled(scheduler = "recoveryTaskScheduler", fixedDelay = 15000)` | `ThreadPoolTaskScheduler`<br/>(`poolSize = 4`, `recovery-sched-`) | Dedicated platform worker thread | Queries workers missing heartbeats and updates `OFFLINE` status with audit logging. Platform worker thread isolates database transaction latency from schedule polling. |
| **4** | `GridExecutionRecoveryService.sweepIncompleteArtifacts()`<br/>`fixedDelay = 60000` | `service/grid/GridExecutionRecoveryService.java:585` | `maintenanceTaskScheduler`<br/>`@Scheduled(scheduler = "maintenanceTaskScheduler", fixedDelay = 60000)` | `ThreadPoolTaskScheduler`<br/>(`poolSize = 2`, `maint-sched-`) | Dedicated platform worker thread | Shared disk traversal and unlinking of orphaned upload files (`.tmp-*`). Isolating to `maintenanceTaskScheduler` prevents storage latency or blocking disk I/O from impacting database recovery or schedule dispatch. |
| **5** | `ExecutionRecoveryService.recoverExpiredExecutions()`<br/>`fixedDelay = 30000` | `service/execution/ExecutionRecoveryService.java:212` | `recoveryTaskScheduler`<br/>`@Scheduled(scheduler = "recoveryTaskScheduler", fixedDelay = 30000)` | `ThreadPoolTaskScheduler`<br/>(`poolSize = 4`, `recovery-sched-`) | Dedicated platform worker thread | Scans stalled test executions and executes atomic conditional SQL CAS queries. Running on `recoveryTaskScheduler` insulates the default scheduler from recovery lock contention. |
| **6** | `ExecutionRecoveryService.recoverExpiredSuiteExecutions()`<br/>`fixedDelay = 30000` | `service/execution/ExecutionRecoveryService.java:288` | `recoveryTaskScheduler`<br/>`@Scheduled(scheduler = "recoveryTaskScheduler", fixedDelay = 30000)` | `ThreadPoolTaskScheduler`<br/>(`poolSize = 4`, `recovery-sched-`) | Dedicated platform worker thread | Hierarchical parent/child suite recovery scan with multi-table transactional updates. Dedicated platform thread ensures recovery queries do not delay time-critical schedule polling. |
| **7** | `ClusterNodeRegistryService.publishHeartbeat()`<br/>`fixedDelay = 10000` | `service/cluster/ClusterNodeRegistryService.java:121` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedDelay = 10000)` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Scheduler coordination thread | Single-row indexed touch on `cluster_nodes` (`(nodeId, incarnationId)`). Suitable for default scheduler only while bounded and short-running; if registry contention causes latency, must be moved to an isolated scheduler. |
| **8** | `ClusterNodeRegistryService.purgeExpiredNodes()`<br/>`cron = "0 0 2 * * ?"` | `service/cluster/ClusterNodeRegistryService.java:181` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", cron = "0 0 2 * * ?")` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Virtual thread (`cron` dispatches to independent `Thread.ofVirtual()`) | Nightly cron cleanup query. Because `cron` tasks are dispatched asynchronously to independent virtual threads under `SimpleAsyncTaskScheduler`, execution does not block the scheduler coordination thread. |
| **9** | `ExecutionHeartbeatService.renewAllHeartbeats()`<br/>`fixedDelay = 20000` | `service/execution/ExecutionHeartbeatService.java:307` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedDelay = 20000)` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Scheduler coordination thread | Iterates node-local in-memory map `activeRegistrations` to extend leases for locally executing tasks. Suitable for default scheduler only while local execution counts and batch lease updates remain bounded and short-running. |
| **10** | `WebSpySessionService.cleanupAbandonedSessions()`<br/>`fixedRate = 60000` | `service/spy/WebSpySessionService.java:405` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedRate = 60000)` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Virtual thread (`fixedRate` dispatches to independent `Thread.ofVirtual()`) | In-memory map inspection and closing of idle Playwright browser processes. `fixedRate` triggers execute on independent virtual threads, preserving the coordination thread. |
| **11** | `WebRecorderSessionService.cleanExpiredSessions()`<br/>`fixedRate = 60000` | `service/recorder/WebRecorderSessionService.java:860` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedRate = 60000)` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Virtual thread (`fixedRate` dispatches to independent `Thread.ofVirtual()`) | In-memory map inspection and discarding of idle recorder processes. Executes asynchronously on virtual thread. |
| **12** | `SystemTelemetryService.captureTelemetrySnapshot()`<br/>`fixedRate = 5000` | `service/admin/SystemTelemetryService.java:84` | `defaultSimpleAsyncTaskScheduler`<br/>`@Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedRate = 5000)` | `SimpleAsyncTaskScheduler`<br/>(`virtualThreads = true`) | Virtual thread (`fixedRate` dispatches to independent `Thread.ofVirtual()`) | Fast in-memory circular buffer sampling. Dispatches on virtual thread. (Excised and replaced in Phase 07 by Prometheus / Grafana Alloy OTLP). |

#### Complete Spring TaskScheduler Configuration Architecture:
```java
package com.openautomate.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.SimpleAsyncTaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Authoritative OpenAutomate TaskScheduler Configuration.
 *
 * Explicitly defines all three scheduler beans to eliminate unsafe assumptions
 * regarding Spring Boot TaskSchedulingAutoConfiguration back-off when custom
 * TaskScheduler beans are registered.
 */
@Configuration
@EnableScheduling
public class OpenAutomateSchedulerConfiguration {

    /**
     * Primary Default TaskScheduler (Virtual Threads).
     *
     * Explicitly registered as @Primary under both "defaultSimpleAsyncTaskScheduler"
     * and "taskScheduler" aliases. Handles lightweight polling loops, cluster heartbeats,
     * and virtual-thread-dispatched cron/fixedRate tasks.
     *
     * Invariant: Fixed-delay operations on this scheduler run directly on the single
     * coordination thread and must remain strictly bounded and short-running.
     */
    @Bean(name = {"defaultSimpleAsyncTaskScheduler", "taskScheduler"})
    @Primary
    public SimpleAsyncTaskScheduler defaultSimpleAsyncTaskScheduler() {
        SimpleAsyncTaskScheduler scheduler = new SimpleAsyncTaskScheduler();
        scheduler.setVirtualThreads(true);
        scheduler.setThreadNamePrefix("default-sched-virt-");
        scheduler.setTaskTerminationTimeout(30000); // 30s graceful shutdown window
        return scheduler;
    }

    /**
     * Dedicated Recovery Task Scheduler (Platform Threads).
     *
     * Bounded thread pool dedicated exclusively to cluster and execution recovery tasks.
     * Insulates the default scheduler from database query latency, row lock contention,
     * and multi-table transactional recovery sweeps.
     */
    @Bean(name = "recoveryTaskScheduler")
    public ThreadPoolTaskScheduler recoveryTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("recovery-sched-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        return scheduler;
    }

    /**
     * Dedicated Maintenance Task Scheduler (Platform Threads).
     *
     * Bounded thread pool dedicated exclusively to shared storage and filesystem cleanup.
     * Insulates database recovery and schedule polling from disk I/O and directory scanning latency.
     */
    @Bean(name = "maintenanceTaskScheduler")
    public ThreadPoolTaskScheduler maintenanceTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("maint-sched-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        return scheduler;
    }
}
```

---

## 5. Scheduler Reconciliation & Truthful Leadership-Loss Safety Audit

The following table performs a deep side-effect audit on all **12 actual existing Phase 00 `@Scheduled` methods**, documenting exact behavior upon mid-task leadership loss, assigned scheduler beans, explicit selection qualifiers, and required fencing mechanisms:

| # | Existing Method & Trigger | Assigned Scheduler Bean & Qualifier | Side-Effect Category | Coordination Tier | Behavior upon Mid-Task Leadership Loss | True Safety Classification | Target Phase |
| :-: | :--- | :--- | :--- | :--- | :--- | :--- | :---: |
| **1** | `SuiteSchedulerManager.pollDueSchedules()`<br/>`fixedDelay = 5000` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | Database update + in-process suite launch | Leader-Only (`isLeader()`) | If leadership lost, the transaction fails on commit if the new leader updated `next_run_at`. However, if the old leader launched local threads before commit, duplicate runs could occur. | **Known Limitation**: True fencing requires **Phase 04 Transactional Outbox** (suite trigger published to AMQP rather than launched directly in-process). | **Phase 04 / Phase 06** |
| **2** | `GridExecutionRecoveryService.recoverExpiredGridAssignments()`<br/>`fixedDelay = 10000` | `recoveryTaskScheduler`<br/>`scheduler = "recoveryTaskScheduler"` | Database update (`execution_assignments`) | Leader-Only (`isLeader()`) | If leadership lost mid-task, conditional SQL `WHERE id = :id AND generation = :currentGen` safely matches 0 rows ONLY IF another node has already incremented the assignment's generation. If no other node has touched the assignment, the demoted leader's update will still succeed because assignment generation is not leader-epoch fencing. | **Conditional CAS (Assignment Generation, Not Leader-Epoch Fenced)**: Guards against duplicate assignment claims only once touched by another node, but does not prevent writes by a demoted leader if no new node intervened. Full leader-epoch fencing deferred to Phase 04 / Phase 06. | **Phase 04 / Phase 06** |
| **3** | `GridExecutionRecoveryService.sweepWorkerLiveness()`<br/>`fixedDelay = 15000` | `recoveryTaskScheduler`<br/>`scheduler = "recoveryTaskScheduler"` | Database update (`execution_workers.status`) | Leader-Only (`isLeader()`) | If leadership lost, a stale leader with clock skew could transition a newly heartbeating worker to `OFFLINE`. | **Merely Idempotent (Known Limitation)**: Setting status to `OFFLINE` is idempotent, but not fenced against stale leader writes caused by clock skew or network lag. Full generation fencing deferred to Phase 05/06. | **Phase 05 / Phase 06** |
| **4** | `GridExecutionRecoveryService.sweepIncompleteArtifacts()`<br/>`fixedDelay = 60000` | `maintenanceTaskScheduler`<br/>`scheduler = "maintenanceTaskScheduler"` | Shared filesystem deletion (`.tmp-*`) | Leader-Only (`isLeader()`) | If leadership lost, both nodes may attempt to delete the same old `.tmp-*` file. | **Retention Heuristic (Not Fenced)**: File deletion older than 24h is idempotent (`deleteIfExists`), but a 24h threshold is a retention heuristic, not proof that no active process owns the file. Clustered lock deferred to Phase 08. | **Phase 04 / Phase 08** |
| **5** | `ExecutionRecoveryService.recoverExpiredExecutions()`<br/>`fixedDelay = 30000` | `recoveryTaskScheduler`<br/>`scheduler = "recoveryTaskScheduler"` | Database update (`executions`) | Distributed CAS (All nodes) | Independent of leadership. Every node runs conditional CAS query. | **Guaranteed Fenced via SQL CAS**: `UPDATE ... WHERE claim_expires_at < :now`. Only the winning node receives `rows == 1`; all others receive 0. | **Phase 03 / Phase 06** |
| **6** | `ExecutionRecoveryService.recoverExpiredSuiteExecutions()`<br/>`fixedDelay = 30000` | `recoveryTaskScheduler`<br/>`scheduler = "recoveryTaskScheduler"` | Database update (`suite_executions`) | Distributed CAS (All nodes) | Independent of leadership. Parent-first hierarchical update. | **Guaranteed Fenced via Hierarchical CAS**: Atomic conditional SQL with hierarchical lock ordering prevents deadlocks and double recovery. | **Phase 03 / Phase 06** |
| **7** | `ClusterNodeRegistryService.publishHeartbeat()`<br/>`fixedDelay = 10000` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | Database update (`cluster_nodes`) | Node-Local Row | Safe on all nodes. Touches only its own unique `(nodeId, incarnationId)`. | **Guaranteed Safe**: Strict row partitioning; zero cross-node conflict. | **Phase 05** |
| **8** | `ClusterNodeRegistryService.purgeExpiredNodes()`<br/>`cron = "0 0 2 * * ?"` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | Database delete (`cluster_nodes`) | Safe on All Nodes | Nightly bulk delete query: `DELETE WHERE last_heartbeat_at < :cutoff`. | **Merely Idempotent**: Bulk delete by timestamp is idempotent across nodes, not fenced. Even if executed concurrently by multiple nodes, identical criteria produce zero conflict. | **Phase 03 / Phase 08** |
| **9** | `ExecutionHeartbeatService.renewAllHeartbeats()`<br/>`fixedDelay = 20000` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | Database update (`executions`) | Node-Local Scope | Renews leases exclusively for test runs actively running on this node's JVM. | **Guaranteed Safe**: Node only extends leases for its own active tasks. | **Phase 04 / Phase 06** |
| **10** | `WebSpySessionService.cleanupAbandonedSessions()`<br/>`fixedRate = 60000` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | In-memory map + local browser process | Node-Local Scope | Closes idle Playwright browsers running in this Tomcat instance. | **Node-Local Scope**: Operates strictly on host-local OS processes. | **Phase 06** |
| **11** | `WebRecorderSessionService.cleanExpiredSessions()`<br/>`fixedRate = 60000` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | In-memory map + local browser process | Node-Local Scope | Closes idle recorder browser processes running in this instance. | **Node-Local Scope**: Operates strictly on host-local OS processes. | **Phase 06** |
| **12** | `SystemTelemetryService.captureTelemetrySnapshot()`<br/>`fixedRate = 5000` | `defaultSimpleAsyncTaskScheduler`<br/>`scheduler = "defaultSimpleAsyncTaskScheduler"` | In-memory deque (`historyBuffer`) | Node-Local Scope | Samples local JVM heap and CPU into an in-memory circular buffer. | **REPLACED IN PHASE 07**: Excised in Phase 07 and replaced by Prometheus and Grafana Alloy OTLP streaming. | **Phase 07** |

---

## 6. Comprehensive Test Strategy & Reproducible Verification

### 6.1 Preliminary Source Annotation Scan & Evidence Limitations

The repository test inventory was evaluated using a tokenized regular expression scanning script across test source roots:
- `backend/src/test/java`
- `worker/src/test/java`
- `execution-core/src/test/java`

#### Preliminary Source Scanning Script (Python):
```python
import os, re

def scan_module_annotations(base_path):
    test_dir = os.path.join(base_path, 'src', 'test', 'java')
    all_files = []
    classes_with_annotations = 0
    fixture_files = 0
    counts = {'@Test': 0, '@ParameterizedTest': 0, '@RepeatedTest': 0, '@TestFactory': 0}
    
    for root, _, files in os.walk(test_dir):
        for f in files:
            if f.endswith('.java'):
                path = os.path.join(root, f)
                all_files.append(path)
                with open(path, 'r', encoding='utf-8', errors='ignore') as fp:
                    content = fp.read()
                    # Word-boundary regex excluding @TestConfiguration, @TestPropertySource, etc.
                    t_count = len(re.findall(r'@Test\b(?!\w)', content))
                    p_count = len(re.findall(r'@ParameterizedTest\b(?!\w)', content))
                    r_count = len(re.findall(r'@RepeatedTest\b(?!\w)', content))
                    f_count = len(re.findall(r'@TestFactory\b(?!\w)', content))
                    
                    counts['@Test'] += t_count
                    counts['@ParameterizedTest'] += p_count
                    counts['@RepeatedTest'] += r_count
                    counts['@TestFactory'] += f_count
                    
                    if (t_count + p_count + r_count + f_count) > 0:
                        classes_with_annotations += 1
                    else:
                        fixture_files += 1
    return len(all_files), classes_with_annotations, fixture_files, counts
```

#### Methodological Limitations & Evidence Status:
- **Scan Technique**: Word-boundary regex string matching. It does **not** parse Java AST grammar, resolve inherited test methods from superclasses, inspect nested `@Nested` classes, or guarantee JUnit Jupiter runtime discovery.
- **Reported Source Baseline**:
  - Total scanned `.java` test files: **177 files** (165 in `backend`, 10 in `worker`, 2 in `execution-core`).
  - Source files containing matching test annotations: **175 files** (163 in `backend`, 10 in `worker`, 2 in `execution-core`).
  - Files without matching test annotations (shared fixtures/base classes): **2 files** (`BaseIntegrationTest.java` and utility fixture).
  - Preliminary source annotation matches: **1,292 `@Test` matches** + **1 `@ParameterizedTest` match** = **1,293 preliminary source annotation matches**.
  - Naive grep artifact: Naive `grep -rn "@Test"` matches 1,308 lines due to 15 non-test annotations (`@TestConfiguration`, `@TestPropertySource`, `@Testcontainers`, `@TestInstance`).
- **Distinction from Runtime Invocations & Dynamic Discovery**:
  - The 1,293 count represents **preliminary source annotation matches** from static regex scanning. It does **not** represent dynamic JUnit runtime discovery counts or executed test numbers.
  - Parameterized tests expand to multiple invocations at runtime. The true count of executed tests and passed results will be definitively established when Maven Surefire and Failsafe execute during Phase 01 implementation.

---

### 6.2 Test Plugin Separation & Maven Verification Matrix

The build architecture separates unit tests and integration tests between Maven Surefire and Maven Failsafe:

| Test Category | Target Scope | Executing Plugin | Expected selection scope (Source files with matching annotations) | Preliminary Source Annotation Matches | Discovery Pattern | Maven Execution Command |
| :--- | :--- | :--- | :---: | :---: | :--- | :--- |
| **Unit & Slice Tests** | Fast, in-memory unit tests, mocks, repository slices | **`maven-surefire-plugin`** | **125 source files (expected)** | **926 matches** | Default test pattern (excluding `*IntegrationTest.java`) | `mvn test` |
| **Integration Tests (All)** | Live Playwright browsers, Testcontainers PG 18, security flows | **`maven-failsafe-plugin`** | **50 source files (expected)** | **367 matches** | Explicit pattern: `**/*IntegrationTest.java`, `**/*IT.java` | `mvn test-compile failsafe:integration-test failsafe:verify` |
| **Total Reported Baseline** | Complete test suite | Both plugins combined | **175 source files (expected)** | **1,293 matches** | Comprehensive suite | `mvn verify` |

#### Planned Maven Verification Commands:

1. **Unit Tests Only**:
   ```bash
   mvn test
   ```
   *Planned Verification Scope*: Configured to target the expected selection scope of 125 unit/slice source files (926 preliminary annotation matches) with `-XX:+EnableDynamicAgentLoading` and `-Djdk.tracePinnedThreads=full`. Failsafe is not invoked.
2. **Integration Tests Only**:
   ```bash
   mvn test-compile failsafe:integration-test failsafe:verify
   ```
   *Planned Verification Scope*: Direct invocation of `test-compile` compiles test sources without invoking Surefire's `test` phase. Failsafe is configured to target the expected selection scope of 50 integration test source files (367 preliminary annotation matches) and verify results.
3. **Playwright Integration Tests Only**:
   ```bash
   mvn test-compile failsafe:integration-test failsafe:verify -Dit.test=*Playwright*
   ```
   *Planned Verification Scope*: Uses `-Dit.test` (the correct Failsafe property) to execute only Playwright browser integration tests (`PlaywrightBrowserExecutionIntegrationTest`, `PlaywrightWebSpyIntegrationTest`, `PlaywrightWebRecorderIntegrationTest`).
4. **Full Verification Lifecycle**:
   ```bash
   mvn verify
   ```
   *Planned Verification Scope*: Authoritative full pipeline execution. Surefire executes during `test`, artifacts package, and Failsafe executes and verifies all integration tests.
5. **Compilation & Packaging Without Tests**:
   ```bash
   mvn clean package -DskipTests
   ```
   *Planned Verification Scope*: Compiles on Java 21 and generates WAR/JAR packages without running test suites.

---

### 6.3 Decoupled Virtual-Thread & Workload Planned Acceptance Gates

```
┌─────────────────────────────────┐
│ Gate 1: Java 21 Compilation     │  Planned Gate: mvn clean test-compile -DskipTests (All 3 modules)
└───────────────┬─────────────────┘
                ▼
┌─────────────────────────────────┐
│ Gate 2: Surefire Unit Suite     │  Planned Acceptance Gate: mvn test (125 expected unit source files / 926 matches)
└───────────────┬─────────────────┘
                ▼
┌─────────────────────────────────┐
│ Gate 3: Playwright Integration  │  Planned Acceptance Gate: mvn ... failsafe:verify -Dit.test=*Playwright*
└───────────────┬─────────────────┘
                ▼
┌─────────────────────────────────┐
│ Gate 4: Testcontainers (PG 18)  │  Planned Acceptance Gate: PostgreSQLContainer (PG 18) integration suite
└───────────────┬─────────────────┘
                ▼
┌─────────────────────────────────┐
│ Gate 5: Virtual Threads Suite   │  Planned Acceptance Gate: 5 decoupled functional & boundary categories
└─────────────────────────────────┘
```

#### Detailed Planned Gate Specifications:

1. **Gate 1: Planned Java 21 Compilation Acceptance Gate**:
   - `mvn clean test-compile -DskipTests`: Compiles all 3 modules on OpenJDK 21 with `<release>21</release>` and zero compiler warnings.
2. **Gate 2: Planned Surefire Unit Suite Acceptance Gate**:
   - Acceptance criteria: Execution of `mvn test` targeting the expected selection scope of 125 unit/slice test source files (926 preliminary annotation matches) with `-XX:+EnableDynamicAgentLoading` and `-Djdk.tracePinnedThreads=full`. Zero failures permitted.
3. **Gate 3: Planned Multi-Engine Playwright Integration Suite Acceptance Gate**:
   - Acceptance criteria: Execution of integration tests via `mvn test-compile failsafe:integration-test failsafe:verify -Dit.test=*Playwright*`.
   - **Protocol Clarification**:
     - **Chromium**: Automated via Playwright's Chromium driver and Chrome DevTools Protocol (CDP).
     - **Firefox**: Automated via Playwright's Firefox-specific internal automation protocol (Juggler).
     - **WebKit**: Automated via Playwright's WebKit-specific internal automation protocol.
     - *(Firefox and WebKit are NOT controlled via Chromium CDP)*.
4. **Gate 4: Planned Testcontainers PostgreSQL 18 Validation Acceptance Gate**:
   - Acceptance criteria: Integration test execution against real PostgreSQL 18 instances via `PostgreSQLContainer("postgres:18-alpine")`.
   - Validates Flyway 11 migrations, JPA entity mappings, and atomic SQL CAS updates under Java 21.
5. **Gate 5: Planned Decoupled Virtual Threads Verification Suite Acceptance Gate**:
   Testing virtual threads is separated into 5 independent functional and boundary categories:

   - **Category A: Virtual-Thread Execution Verification**:
     - Assert that Spring-managed web requests and `@Async` tasks execute on virtual threads: `Thread.currentThread().isVirtual() == true`.
     - Negative check: Assert that manually instantiated executors (`ExecutionService:89`, `SuiteExecutionService:100`, `GatekeeperConcurrencyManager:57`) remain on platform threads (`Thread.currentThread().isVirtual() == false`) until deliberately refactored.
   - **Category B: Scheduler Concurrency & Delay Independence**:
     - Independently verify `fixedRate`, `cron`, and `fixedDelay` scheduling behavior under the triad configuration (`defaultSimpleAsyncTaskScheduler`, `recoveryTaskScheduler`, `maintenanceTaskScheduler`).
     - Verify that `defaultSimpleAsyncTaskScheduler` (`@Primary`) resolves cleanly without Spring Boot auto-configuration back-off failures when custom `TaskScheduler` beans are present.
     - Verify that a `fixedDelay` task on the default scheduler runs synchronously on the coordination thread, and that dedicated platform-thread schedulers isolate recovery sweepers and storage maintenance from lightweight polling triggers.
   - **Category C: JDBC Connection Pool Saturation & Boundary Testing**:
     - Launch concurrent virtual threads executing database operations against a HikariCP pool capped at 20 connections.
     - Verify that HikariCP enforces bounded connection acquisition timeouts without throwing `OutOfMemoryError` or leaking connections.
     - *(Decoupling Note: Scoped strictly to HikariCP pool boundaries. Phase 01 does NOT assume the future `concurrency_reservations` schema exists; durable quota reservation testing belongs to Phase 03)*.
   - **Category D: Evidence-Based Thread Pinning Diagnostics**:
     - Retain `-Djdk.tracePinnedThreads=full` as a diagnostic log aid.
     - Execute a JDK Flight Recorder (JFR) profiling recording capturing `jdk.VirtualThreadPinned` events during concurrent test runs to verify that zero pinning occurs on standard repository, service, and controller code paths under the tested workload.
     - *(Acknowledge that finite JFR recordings verify the tested workload, not universal guarantees for all future paths)*.
   - **Category E: Load & Resource Sizing Boundary**:
     - Functional verification under simulated concurrent load.
     - Formal capacity sizing, throughput limits, and latency SLA verification are explicitly deferred to **Phase 11 (Cutover & Load Testing)** under realistic multi-node containerized environments.

---

## 7. Carry-Forward Ledger & Deferred Responsibilities

To preserve strict phase boundaries, the following architectural items are explicitly deferred to later phases:

| Deferred Capability | Responsible Phase | Required Implementation & Acceptance Criteria |
| :--- | :---: | :--- |
| **RabbitMQ Starter & Listener Threading** | **Phase 04** | Add `spring-boot-starter-amqp`, configure Quorum Queues, publisher confirms, select SMLC vs DMLC, configure virtual-thread task executor (`setTaskExecutor`), and RabbitMQ Testcontainers. |
| **Transactional Outbox Suite Launching** | **Phase 04** | Migrate `SuiteSchedulerManager` from direct in-process thread launch to transactional outbox publishing, eliminating multi-node duplicate suite dispatch upon leadership loss. |
| **Redis Starter & Dual Connections** | **Phase 05** | Add `spring-boot-starter-data-redis` (Lettuce), dual-instance connection factories, session revocation cache, and Redis Testcontainers. |
| **STOMP WebSocket Fan-Out** | **Phase 05** | Add `spring-boot-starter-websocket`, configure STOMP broker relay over Redis, and replace 800ms frontend polling. |
| **Worker Grid AMQP Daemon** | **Phase 06** | Decouple Web Spy / Recorder from Tomcat, enforce 6-stage cancellation, and implement native browser process tree escalation kill (`SIGTERM` -> `SIGKILL`). |
| **Micrometer & OTel Tracing** | **Phase 07** | Add `micrometer-registry-prometheus` and `micrometer-tracing-bridge-otel`, configure OTLP export, and replace ad-hoc ring buffers. |
| **Pure Executable JAR Conversion** | **Phase 09** | Convert `backend` packaging from dual-executable WAR to pure standalone executable JAR (`<packaging>jar</packaging>`) when container deployment permanently retires external Tomcat 11. |
| **Production Memory Sizing & Cgroup Quotas** | **Phase 11** | Measure real RSS, native memory, and browser subprocess consumption under 50-worker concurrent load to establish authoritative production JVM heap caps and container memory limits. |
| **Generational ZGC Benchmarking** | **Phase 11** | Benchmark Generational ZGC vs G1 GC under 50-worker concurrent load during staging cutover. |

---

## 8. Phase 01 Completion & Readiness for Phase 02

Upon successful verification of the Java 21 LTS runtime, Spring Boot 4.1.2 GA baseline, Tomcat 11 upgrade strategy, Jackson 3 migration ledger, and passing test suites via `mvn verify`, the platform is ready for **Phase 02: Target Architecture, Security & Platform Governance**.
