package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.WorkerDeregisterResponseDto;
import com.openautomate.dto.grid.WorkerHeartbeatRequestDto;
import com.openautomate.dto.grid.WorkerHeartbeatResponseDto;
import com.openautomate.dto.grid.WorkerRegistrationRequestDto;
import com.openautomate.dto.grid.WorkerRegistrationResponseDto;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.grid.WorkerRegistryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridWorkerControllerTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @MockitoBean
        private WorkerRegistryService workerRegistryService;

        @Test
        @DisplayName("POST /api/v1/grid/workers/register returns 201 Created with valid payload and worker principal")
        void testRegisterWorkerEndpoint() throws Exception {
                WorkerRegistrationRequestDto request = new WorkerRegistrationRequestDto();
                request.setWorkerId("worker-controller-1");
                request.setWorkerIncarnationId("inc-1234");
                request.setHostname("node-1");
                request.setOs("LINUX");
                request.setArchitecture("x86_64");

                WorkerRegistrationResponseDto response = new WorkerRegistrationResponseDto(
                                "worker-controller-1",
                                "inc-1234",
                                "owk_sess_mock_token_123",
                                Instant.now().plusSeconds(30),
                                5,
                                "REGISTERED",
                                Instant.now());

                when(workerRegistryService.registerWorker(any(WorkerRegistrationRequestDto.class), any()))
                                .thenReturn(response);

                GridWorkerPrincipal principal = new GridWorkerPrincipal("worker-controller-1", "BOOTSTRAP");
                com.openautomate.security.GridWorkerAuthenticationToken auth = new com.openautomate.security.GridWorkerAuthenticationToken(
                                principal);

                mockMvc.perform(post("/api/v1/grid/workers/register")
                                .with(csrf())
                                .with(authentication(auth))
                                .header("Authorization", "Bearer owk_boot_test")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.workerId").value("worker-controller-1"))
                                .andExpect(jsonPath("$.sessionToken").value("owk_sess_mock_token_123"))
                                .andExpect(jsonPath("$.status").value("REGISTERED"));
        }

        @Test
        @DisplayName("POST /api/v1/grid/workers/{workerId}/heartbeat returns 200 OK when authenticated")
        void testHeartbeatEndpoint() throws Exception {
                WorkerHeartbeatRequestDto request = new WorkerHeartbeatRequestDto("inc-1234", 1, null);
                WorkerHeartbeatResponseDto response = new WorkerHeartbeatResponseDto(
                                "worker-controller-1",
                                "inc-1234",
                                "ONLINE",
                                Instant.now(),
                                Instant.now().plusSeconds(30),
                                false);

                when(workerRegistryService.recordHeartbeat(eq("worker-controller-1"), eq("inc-1234"), any()))
                                .thenReturn(response);

                GridWorkerPrincipal principal = new GridWorkerPrincipal("worker-controller-1", "inc-1234", "SESSION");
                com.openautomate.security.GridWorkerAuthenticationToken auth = new com.openautomate.security.GridWorkerAuthenticationToken(
                                principal);

                mockMvc.perform(post("/api/v1/grid/workers/worker-controller-1/heartbeat")
                                .with(csrf())
                                .with(authentication(auth))
                                .header("Authorization", "Bearer owk_sess_test")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.workerId").value("worker-controller-1"))
                                .andExpect(jsonPath("$.status").value("ONLINE"))
                                .andExpect(jsonPath("$.drainRequested").value(false));
        }

        @Test
        @DisplayName("POST /api/v1/grid/workers/{workerId}/heartbeat returns 403 Forbidden on workerId mismatch")
        void testHeartbeatWorkerIdMismatchReturnsForbidden() throws Exception {
                WorkerHeartbeatRequestDto request = new WorkerHeartbeatRequestDto("inc-1234", 1, null);

                GridWorkerPrincipal principal = new GridWorkerPrincipal("worker-other", "inc-1234", "SESSION");
                com.openautomate.security.GridWorkerAuthenticationToken auth = new com.openautomate.security.GridWorkerAuthenticationToken(
                                principal);

                mockMvc.perform(post("/api/v1/grid/workers/worker-controller-1/heartbeat")
                                .with(csrf())
                                .with(authentication(auth))
                                .header("Authorization", "Bearer owk_sess_test")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("POST /api/v1/grid/workers/{workerId}/deregister returns 200 OK")
        void testDeregisterEndpoint() throws Exception {
                WorkerDeregisterResponseDto response = new WorkerDeregisterResponseDto(
                                "worker-controller-1",
                                "inc-1234",
                                "TERMINATED",
                                Instant.now());

                when(workerRegistryService.deregisterWorker("worker-controller-1", "inc-1234"))
                                .thenReturn(response);

                GridWorkerPrincipal principal = new GridWorkerPrincipal("worker-controller-1", "inc-1234", "SESSION");
                com.openautomate.security.GridWorkerAuthenticationToken auth = new com.openautomate.security.GridWorkerAuthenticationToken(
                                principal);

                mockMvc.perform(post("/api/v1/grid/workers/worker-controller-1/deregister")
                                .with(csrf())
                                .with(authentication(auth))
                                .header("Authorization", "Bearer owk_sess_test"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.workerId").value("worker-controller-1"))
                                .andExpect(jsonPath("$.status").value("TERMINATED"));
        }

        @Test
        @DisplayName("POST /api/v1/grid/workers/register returns 401 when unauthenticated")
        void testUnauthenticatedReturnsUnauthorized() throws Exception {
                WorkerRegistrationRequestDto request = new WorkerRegistrationRequestDto();
                request.setWorkerId("worker-unauth");
                request.setWorkerIncarnationId("inc-1");
                request.setHostname("node");
                request.setOs("LINUX");
                request.setArchitecture("x86_64");

                mockMvc.perform(post("/api/v1/grid/workers/register")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isUnauthorized());
        }
}