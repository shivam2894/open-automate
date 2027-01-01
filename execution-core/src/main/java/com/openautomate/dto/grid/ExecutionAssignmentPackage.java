package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Self-contained assignment payload dispatched to a remote Grid Worker.
 * Contains all step definitions, resolved locators, parameters, and credentials required
 * for autonomous Playwright execution without direct Control Plane database access.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionAssignmentPackage {

    private String assignmentId;
    private String executionId;
    private String suiteExecutionId;
    private String projectId;
    private long claimGeneration;
    private Instant leaseExpiresAt;
    private String artifactUploadToken;
    private String cancelAckToken;
    private int dataIterationIndex = 1;
    private String traceparent;

    private ExecutionConfigurationDto executionConfiguration;
    private TestCasePayloadDto testCase;
    private Map<String, TestObjectPayloadDto> testObjects;
    private Map<String, FlowComponentPayloadDto> components;
    private Map<String, String> iterationVariables;
    private Map<String, com.openautomate.model.healing.ElementFingerprint> referenceFingerprints;
    private Map<String, java.util.UUID> referenceFingerprintIds;
    private String objectRevision;

    public ExecutionAssignmentPackage() {
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public void setLeaseExpiresAt(Instant leaseExpiresAt) {
        this.leaseExpiresAt = leaseExpiresAt;
    }

    public String getArtifactUploadToken() {
        return artifactUploadToken;
    }

    public void setArtifactUploadToken(String artifactUploadToken) {
        this.artifactUploadToken = artifactUploadToken;
    }

    public String getCancelAckToken() {
        return cancelAckToken;
    }

    public void setCancelAckToken(String cancelAckToken) {
        this.cancelAckToken = cancelAckToken;
    }

    public String getTraceparent() {
        return traceparent;
    }

    public void setTraceparent(String traceparent) {
        this.traceparent = traceparent;
    }

    public int getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(int dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }

    public ExecutionConfigurationDto getExecutionConfiguration() {
        return executionConfiguration;
    }

    public void setExecutionConfiguration(ExecutionConfigurationDto executionConfiguration) {
        this.executionConfiguration = executionConfiguration;
    }

    public TestCasePayloadDto getTestCase() {
        return testCase;
    }

    public void setTestCase(TestCasePayloadDto testCase) {
        this.testCase = testCase;
    }

    public Map<String, TestObjectPayloadDto> getTestObjects() {
        return testObjects != null ? testObjects : Collections.emptyMap();
    }

    public void setTestObjects(Map<String, TestObjectPayloadDto> testObjects) {
        this.testObjects = testObjects;
    }

    public Map<String, String> getIterationVariables() {
        return iterationVariables != null ? iterationVariables : Collections.emptyMap();
    }

    public void setIterationVariables(Map<String, String> iterationVariables) {
        this.iterationVariables = iterationVariables;
    }

    public Map<String, FlowComponentPayloadDto> getComponents() {
        return components != null ? components : Collections.emptyMap();
    }

    public void setComponents(Map<String, FlowComponentPayloadDto> components) {
        this.components = components;
    }

    public static class FlowComponentPayloadDto {
        private String id;
        private String name;
        private String description;
        private String schemaVersion = "2.0";
        private List<com.openautomate.model.flow.ComponentParameterDefinition> inputParameters;
        private List<com.openautomate.model.flow.ComponentParameterDefinition> outputParameters;
        private List<com.openautomate.model.flow.TestNode> nodes;

        public FlowComponentPayloadDto() {
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }

        public String getSchemaVersion() { return schemaVersion; }
        public void setSchemaVersion(String schemaVersion) { this.schemaVersion = schemaVersion != null ? schemaVersion : "2.0"; }

        public List<com.openautomate.model.flow.ComponentParameterDefinition> getInputParameters() {
            return inputParameters != null ? inputParameters : Collections.emptyList();
        }
        public void setInputParameters(List<com.openautomate.model.flow.ComponentParameterDefinition> inputParameters) {
            this.inputParameters = inputParameters;
        }

        public List<com.openautomate.model.flow.ComponentParameterDefinition> getOutputParameters() {
            return outputParameters != null ? outputParameters : Collections.emptyList();
        }
        public void setOutputParameters(List<com.openautomate.model.flow.ComponentParameterDefinition> outputParameters) {
            this.outputParameters = outputParameters;
        }

        public List<com.openautomate.model.flow.TestNode> getNodes() {
            return nodes != null ? nodes : Collections.emptyList();
        }
        public void setNodes(List<com.openautomate.model.flow.TestNode> nodes) { this.nodes = nodes; }
    }

    public static class ExecutionConfigurationDto {
        private String browserEngine = "CHROMIUM";
        private String browserChannel = "chromium";
        private boolean headless = true;
        private int timeoutMs = 30000;
        private Integer executionTimeoutMs;
        private int slowMoMs = 0;
        private String traceMode = "ON_FAILURE";
        private boolean screenshotOnFailure = true;
        private boolean screenshotBeforeStep = false;
        private boolean screenshotAfterStep = false;
        private boolean fullPageScreenshot = true;
        private boolean recordVideo = false;
        private boolean captureConsoleLogs = false;

        public ExecutionConfigurationDto() {
        }

        public String getBrowserEngine() { return browserEngine; }
        public void setBrowserEngine(String browserEngine) { this.browserEngine = browserEngine; }

        public String getBrowserChannel() { return browserChannel; }
        public void setBrowserChannel(String browserChannel) { this.browserChannel = browserChannel; }

        public boolean isHeadless() { return headless; }
        public void setHeadless(boolean headless) { this.headless = headless; }

        public int getTimeoutMs() { return timeoutMs; }
        public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }

        public Integer getExecutionTimeoutMs() { return executionTimeoutMs; }
        public void setExecutionTimeoutMs(Integer executionTimeoutMs) { this.executionTimeoutMs = executionTimeoutMs; }

        public int getSlowMoMs() { return slowMoMs; }
        public void setSlowMoMs(int slowMoMs) { this.slowMoMs = slowMoMs; }

        public String getTraceMode() { return traceMode; }
        public void setTraceMode(String traceMode) { this.traceMode = traceMode; }

        public boolean isScreenshotOnFailure() { return screenshotOnFailure; }
        public void setScreenshotOnFailure(boolean screenshotOnFailure) { this.screenshotOnFailure = screenshotOnFailure; }

        public boolean isScreenshotBeforeStep() { return screenshotBeforeStep; }
        public void setScreenshotBeforeStep(boolean screenshotBeforeStep) { this.screenshotBeforeStep = screenshotBeforeStep; }

        public boolean isScreenshotAfterStep() { return screenshotAfterStep; }
        public void setScreenshotAfterStep(boolean screenshotAfterStep) { this.screenshotAfterStep = screenshotAfterStep; }

        public boolean isFullPageScreenshot() { return fullPageScreenshot; }
        public void setFullPageScreenshot(boolean fullPageScreenshot) { this.fullPageScreenshot = fullPageScreenshot; }

        public boolean isRecordVideo() { return recordVideo; }
        public void setRecordVideo(boolean recordVideo) { this.recordVideo = recordVideo; }

        public boolean isCaptureConsoleLogs() { return captureConsoleLogs; }
        public void setCaptureConsoleLogs(boolean captureConsoleLogs) { this.captureConsoleLogs = captureConsoleLogs; }
    }

    public static class TestCasePayloadDto {
        private String id;
        private String name;
        private String schemaVersion = "2.0";
        private List<com.openautomate.model.flow.TestNode> nodes;

        public TestCasePayloadDto() {
        }

        public TestCasePayloadDto(String id, String name, List<com.openautomate.model.flow.TestNode> nodes) {
            this.id = id;
            this.name = name;
            this.nodes = nodes;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getSchemaVersion() { return schemaVersion; }
        public void setSchemaVersion(String schemaVersion) { this.schemaVersion = schemaVersion != null ? schemaVersion : "2.0"; }

        public List<com.openautomate.model.flow.TestNode> getNodes() {
            return nodes != null ? nodes : Collections.emptyList();
        }
        public void setNodes(List<com.openautomate.model.flow.TestNode> nodes) { this.nodes = nodes; }
    }

    public static class TestObjectPayloadDto {
        private String id;
        private String name;
        private String schemaVersion = "2.0";
        private String targetScope = "ROOT_DOCUMENT";
        private boolean isIframeContainer = false;
        private List<FrameAncestryPayloadDto> frameAncestry = new java.util.ArrayList<>();
        private List<LocatorPayloadDto> locators;

        public TestObjectPayloadDto() {
        }

        public TestObjectPayloadDto(String id, String name, List<LocatorPayloadDto> locators) {
            this(id, name, "2.0", "ROOT_DOCUMENT", false, java.util.Collections.emptyList(), locators);
        }

        public TestObjectPayloadDto(String id, String name, String schemaVersion, String targetScope,
                                   boolean isIframeContainer, List<FrameAncestryPayloadDto> frameAncestry,
                                   List<LocatorPayloadDto> locators) {
            this.id = id;
            this.name = name;
            this.schemaVersion = schemaVersion != null ? schemaVersion : "2.0";
            this.targetScope = targetScope != null ? targetScope : "ROOT_DOCUMENT";
            this.isIframeContainer = isIframeContainer;
            this.frameAncestry = frameAncestry != null ? frameAncestry : new java.util.ArrayList<>();
            this.locators = locators;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getSchemaVersion() { return schemaVersion; }
        public void setSchemaVersion(String schemaVersion) { this.schemaVersion = schemaVersion; }

        public String getTargetScope() { return targetScope; }
        public void setTargetScope(String targetScope) { this.targetScope = targetScope; }

        public boolean isIframeContainer() { return isIframeContainer; }
        public void setIframeContainer(boolean iframeContainer) { isIframeContainer = iframeContainer; }

        public List<FrameAncestryPayloadDto> getFrameAncestry() {
            return frameAncestry != null ? frameAncestry : Collections.emptyList();
        }
        public void setFrameAncestry(List<FrameAncestryPayloadDto> frameAncestry) {
            this.frameAncestry = frameAncestry != null ? frameAncestry : new java.util.ArrayList<>();
        }

        public List<LocatorPayloadDto> getLocators() { return locators != null ? locators : Collections.emptyList(); }
        public void setLocators(List<LocatorPayloadDto> locators) { this.locators = locators; }
    }

    public static class FrameAncestryPayloadDto {
        private int level;
        private String frameName;
        private String expectedUrlPattern;
        private List<LocatorPayloadDto> locators = new java.util.ArrayList<>();

        public FrameAncestryPayloadDto() {
        }

        public FrameAncestryPayloadDto(int level, String frameName, String expectedUrlPattern, List<LocatorPayloadDto> locators) {
            this.level = level;
            this.frameName = frameName;
            this.expectedUrlPattern = expectedUrlPattern;
            this.locators = locators != null ? locators : new java.util.ArrayList<>();
        }

        public int getLevel() { return level; }
        public void setLevel(int level) { this.level = level; }

        public String getFrameName() { return frameName; }
        public void setFrameName(String frameName) { this.frameName = frameName; }

        public String getExpectedUrlPattern() { return expectedUrlPattern; }
        public void setExpectedUrlPattern(String expectedUrlPattern) { this.expectedUrlPattern = expectedUrlPattern; }

        public List<LocatorPayloadDto> getLocators() { return locators != null ? locators : Collections.emptyList(); }
        public void setLocators(List<LocatorPayloadDto> locators) { this.locators = locators; }
    }

    public static class LocatorPayloadDto {
        private String strategy;
        private String value;
        private int priority;
        private boolean enabled = true;
        private Boolean exact;

        public LocatorPayloadDto() {
        }

        public LocatorPayloadDto(String strategy, String value, int priority) {
            this(strategy, value, priority, true, null);
        }

        public LocatorPayloadDto(String strategy, String value, int priority, boolean enabled, Boolean exact) {
            this.strategy = strategy;
            this.value = value;
            this.priority = priority;
            this.enabled = enabled;
            this.exact = exact;
        }

        public String getStrategy() { return strategy; }
        public void setStrategy(String strategy) { this.strategy = strategy; }

        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }

        public int getPriority() { return priority; }
        public void setPriority(int priority) { this.priority = priority; }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public Boolean getExact() { return exact; }
        public void setExact(Boolean exact) { this.exact = exact; }
    }

    public Map<String, com.openautomate.model.healing.ElementFingerprint> getReferenceFingerprints() {
        return referenceFingerprints;
    }

    public void setReferenceFingerprints(
            Map<String, com.openautomate.model.healing.ElementFingerprint> referenceFingerprints) {
        this.referenceFingerprints = referenceFingerprints;
    }

    public Map<String, java.util.UUID> getReferenceFingerprintIds() {
        return referenceFingerprintIds;
    }

    public void setReferenceFingerprintIds(Map<String, java.util.UUID> referenceFingerprintIds) {
        this.referenceFingerprintIds = referenceFingerprintIds;
    }

    public String getObjectRevision() {
        return objectRevision;
    }

    public void setObjectRevision(String objectRevision) {
        this.objectRevision = objectRevision;
    }
}

