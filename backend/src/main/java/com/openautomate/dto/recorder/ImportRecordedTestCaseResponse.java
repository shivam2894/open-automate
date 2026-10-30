package com.openautomate.dto.recorder;

import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectSummaryResponse;
import com.openautomate.model.ImportReceipt;

import java.util.ArrayList;
import java.util.List;

public class ImportRecordedTestCaseResponse {

    private TestCaseResponse testCase;
    private List<TestObjectSummaryResponse> createdObjects = new ArrayList<>();
    private List<TestObjectSummaryResponse> reusedObjects = new ArrayList<>();
    private int importedStepCount;
    private int omittedStepCount;
    private List<String> warnings = new ArrayList<>();
    private ImportReceipt receipt;

    public ImportRecordedTestCaseResponse() {}

    public ImportRecordedTestCaseResponse(TestCaseResponse testCase,
                                          List<TestObjectSummaryResponse> createdObjects,
                                          List<TestObjectSummaryResponse> reusedObjects,
                                          int importedStepCount,
                                          int omittedStepCount,
                                          List<String> warnings,
                                          ImportReceipt receipt) {
        this.testCase = testCase;
        this.createdObjects = createdObjects != null ? createdObjects : new ArrayList<>();
        this.reusedObjects = reusedObjects != null ? reusedObjects : new ArrayList<>();
        this.importedStepCount = importedStepCount;
        this.omittedStepCount = omittedStepCount;
        this.warnings = warnings != null ? warnings : new ArrayList<>();
        this.receipt = receipt;
    }

    public TestCaseResponse getTestCase() {
        return testCase;
    }

    public void setTestCase(TestCaseResponse testCase) {
        this.testCase = testCase;
    }

    public List<TestObjectSummaryResponse> getCreatedObjects() {
        return createdObjects;
    }

    public void setCreatedObjects(List<TestObjectSummaryResponse> createdObjects) {
        this.createdObjects = createdObjects != null ? createdObjects : new ArrayList<>();
    }

    public List<TestObjectSummaryResponse> getReusedObjects() {
        return reusedObjects;
    }

    public void setReusedObjects(List<TestObjectSummaryResponse> reusedObjects) {
        this.reusedObjects = reusedObjects != null ? reusedObjects : new ArrayList<>();
    }

    public int getImportedStepCount() {
        return importedStepCount;
    }

    public void setImportedStepCount(int importedStepCount) {
        this.importedStepCount = importedStepCount;
    }

    public int getOmittedStepCount() {
        return omittedStepCount;
    }

    public void setOmittedStepCount(int omittedStepCount) {
        this.omittedStepCount = omittedStepCount;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings != null ? warnings : new ArrayList<>();
    }

    public ImportReceipt getReceipt() {
        return receipt;
    }

    public void setReceipt(ImportReceipt receipt) {
        this.receipt = receipt;
    }
}

