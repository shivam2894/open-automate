package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.suite.*;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.SuiteValidationResult;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@WebMvcTest(TestSuiteController.class)
@AutoConfigureMockMvc(addFilters = false)
class TestSuiteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TestSuiteService testSuiteService;

    @MockitoBean
    private SuiteExecutionService suiteExecutionService;

    @MockitoBean
    private com.openautomate.service.ProjectRegistryService projectRegistryService;

    @MockitoBean
    private com.openautomate.service.git.GitRepositoryService gitRepositoryService;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @Test
    void shouldCreateTestSuite() throws Exception {
        CreateTestSuiteRequest req = new CreateTestSuiteRequest("Regression Suite", "Regression suite desc", List.of("regression"), FailurePolicy.STOP_ON_FAILURE, List.of("tc-1"));
        TestSuiteResponse resp = new TestSuiteResponse();
        resp.setId("suite-1");
        resp.setName("Regression Suite");
        resp.setFailurePolicy(FailurePolicy.STOP_ON_FAILURE);

        when(testSuiteService.createTestSuite(eq("proj-1"), any(CreateTestSuiteRequest.class))).thenReturn(resp);

        mockMvc.perform(post("/api/v1/projects/proj-1/suites")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("suite-1"))
                .andExpect(jsonPath("$.name").value("Regression Suite"))
                .andExpect(jsonPath("$.failurePolicy").value("STOP_ON_FAILURE"));
    }

    @Test
    void shouldListTestSuites() throws Exception {
        TestSuiteResponse resp = new TestSuiteResponse();
        resp.setId("suite-1");
        resp.setName("Suite 1");

        when(testSuiteService.listTestSuites("proj-1")).thenReturn(List.of(resp));

        mockMvc.perform(get("/api/v1/projects/proj-1/suites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("suite-1"))
                .andExpect(jsonPath("$[0].name").value("Suite 1"));
    }

    @Test
    void shouldGetTestSuite() throws Exception {
        TestSuiteResponse resp = new TestSuiteResponse();
        resp.setId("suite-1");
        resp.setName("Suite 1");

        when(testSuiteService.getTestSuite("proj-1", "suite-1")).thenReturn(resp);

        mockMvc.perform(get("/api/v1/projects/proj-1/suites/suite-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("suite-1"));
    }

    @Test
    void shouldUpdateTestSuite() throws Exception {
        UpdateTestSuiteRequest req = new UpdateTestSuiteRequest("Updated Suite", "new desc", List.of(), FailurePolicy.CONTINUE_ON_FAILURE, List.of());
        TestSuiteResponse resp = new TestSuiteResponse();
        resp.setId("suite-1");
        resp.setName("Updated Suite");

        when(testSuiteService.updateTestSuite(eq("proj-1"), eq("suite-1"), any())).thenReturn(resp);

        mockMvc.perform(put("/api/v1/projects/proj-1/suites/suite-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Suite"));
    }

    @Test
    void shouldDeleteTestSuite() throws Exception {
        doNothing().when(testSuiteService).deleteTestSuite("proj-1", "suite-1");

        mockMvc.perform(delete("/api/v1/projects/proj-1/suites/suite-1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldDuplicateTestSuite() throws Exception {
        TestSuiteResponse dup = new TestSuiteResponse();
        dup.setId("suite-2");
        dup.setName("Suite 1 (Copy)");

        when(testSuiteService.duplicateTestSuite("proj-1", "suite-1")).thenReturn(dup);

        mockMvc.perform(post("/api/v1/projects/proj-1/suites/suite-1/duplicate"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("suite-2"))
                .andExpect(jsonPath("$.name").value("Suite 1 (Copy)"));
    }

    @Test
    void shouldReorderTestCases() throws Exception {
        ReorderTestCasesRequest req = new ReorderTestCasesRequest(List.of("l2", "l1"));
        TestSuiteResponse resp = new TestSuiteResponse();
        resp.setId("suite-1");

        when(testSuiteService.reorderTestCases(eq("proj-1"), eq("suite-1"), any())).thenReturn(resp);

        mockMvc.perform(put("/api/v1/projects/proj-1/suites/suite-1/reorder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("suite-1"));
    }

    @Test
    void shouldValidateSuite() throws Exception {
        SuiteValidationResult val = new SuiteValidationResult();
        val.setValid(true);

        when(testSuiteService.validateSuite("proj-1", "suite-1")).thenReturn(val);

        mockMvc.perform(post("/api/v1/projects/proj-1/suites/suite-1/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));
    }

    @Test
    void shouldExecuteSuite() throws Exception {
        SuiteExecutionResponse resp = new SuiteExecutionResponse();
        resp.setSuiteExecutionId("sexec-1");
        resp.setStatus(SuiteExecutionStatus.RUNNING);

        when(suiteExecutionService.startSuiteExecution(eq("proj-1"), eq("suite-1"), any())).thenReturn(resp);

        mockMvc.perform(post("/api/v1/projects/proj-1/suites/suite-1/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.suiteExecutionId").value("sexec-1"))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    void shouldGetSuiteExecution() throws Exception {
        SuiteExecutionResponse resp = new SuiteExecutionResponse();
        resp.setSuiteExecutionId("sexec-1");
        resp.setStatus(SuiteExecutionStatus.PASSED);

        when(suiteExecutionService.getExecution("proj-1", "sexec-1")).thenReturn(resp);

        mockMvc.perform(get("/api/v1/projects/proj-1/suites/suite-1/executions/sexec-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suiteExecutionId").value("sexec-1"))
                .andExpect(jsonPath("$.status").value("PASSED"));
    }

    @Test
    void shouldReturnDataDrivenExecutionWithTestCaseGroups() throws Exception {
        SuiteExecutionResponse resp = new SuiteExecutionResponse();
        resp.setSuiteExecutionId("sexec-dd-1");
        resp.setStatus(SuiteExecutionStatus.RUNNING);
        resp.setDataDriven(true);

        var group1 = new com.openautomate.dto.suite.SuiteTestCaseGroupResponse();
        group1.setTestCaseId("tc-1");
        group1.setTestCaseName("Login Test");
        group1.setDataDriven(true);
        group1.setTotalIterations(2);
        group1.setCompletedIterations(1);
        group1.setPassedCount(1);
        group1.setStatus(com.openautomate.model.suite.TestCaseExecutionSummaryStatus.RUNNING);

        resp.setTestCaseGroups(List.of(group1));

        when(suiteExecutionService.getExecution("proj-1", "sexec-dd-1")).thenReturn(resp);

        mockMvc.perform(get("/api/v1/projects/proj-1/suites/suite-1/executions/sexec-dd-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suiteExecutionId").value("sexec-dd-1"))
                .andExpect(jsonPath("$.dataDriven").value(true))
                .andExpect(jsonPath("$.testCaseGroups[0].testCaseId").value("tc-1"))
                .andExpect(jsonPath("$.testCaseGroups[0].totalIterations").value(2))
                .andExpect(jsonPath("$.testCaseGroups[0].completedIterations").value(1));
    }
}
