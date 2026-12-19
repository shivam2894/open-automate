import type { FrontendApiModuleSummary, RestControllerEntry, RestEndpointEntry } from './apiTypes';

export const REST_CONTROLLERS: readonly RestControllerEntry[] = [
  {
    "id": "ctrl-actuator-health-bridge-controller",
    "className": "ActuatorHealthBridgeController",
    "basePath": "/actuator/health",
    "domain": "infrastructure-health",
    "summary": "ActuatorHealthBridgeController (3 handler(s), 3 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 1,
        "end": 73
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 3,
    "uniqueMethodPathCount": 3,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-audit-controller",
    "className": "AdminAuditController",
    "basePath": "/api/v1/admin/audit-events",
    "domain": "admin-observability-grid",
    "summary": "AdminAuditController (2 handler(s), 2 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminAuditController.java", "lineRange": {
        "start": 1,
        "end": 68
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 2,
    "uniqueMethodPathCount": 2,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-dlq-controller",
    "className": "AdminDlqController",
    "basePath": "/api/v1/admin/dlq/records",
    "domain": "admin-observability-grid",
    "summary": "AdminDlqController (5 handler(s), 5 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 1,
        "end": 221
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 5,
    "uniqueMethodPathCount": 5,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-incident-controller",
    "className": "AdminIncidentController",
    "basePath": "/api/v1/admin/incidents",
    "domain": "admin-observability-grid",
    "summary": "AdminIncidentController (6 handler(s), 6 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 1,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 6,
    "uniqueMethodPathCount": 6,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-log-controller",
    "className": "AdminLogController",
    "basePath": "/api/v1/admin/logs",
    "domain": "admin-observability-grid",
    "summary": "AdminLogController (6 handler(s), 6 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 1,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 6,
    "uniqueMethodPathCount": 6,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-admin-maintenance-controller",
    "className": "AdminMaintenanceController",
    "basePath": "/api/v1/admin/maintenance",
    "domain": "admin-observability-grid",
    "summary": "AdminMaintenanceController (8 handler(s), 8 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 1,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 8,
    "uniqueMethodPathCount": 8,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-admin-metrics-controller",
    "className": "AdminMetricsController",
    "basePath": "/api/v1/admin/metrics",
    "domain": "admin-observability-grid",
    "summary": "AdminMetricsController (3 handler(s), 3 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 1,
        "end": 67
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 3,
    "uniqueMethodPathCount": 3,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/AdminMetricsControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-admin-portainer-controller",
    "className": "AdminPortainerController",
    "basePath": "/api/v1/admin/portainer",
    "domain": "admin-observability-grid",
    "summary": "AdminPortainerController (1 handler(s), 1 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminPortainerController.java", "lineRange": {
        "start": 1,
        "end": 146
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 1,
    "uniqueMethodPathCount": 1,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-project-controller",
    "className": "AdminProjectController",
    "basePath": "/api/v1/admin/projects",
    "domain": "admin-observability-grid",
    "summary": "AdminProjectController (4 handler(s), 4 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 1,
        "end": 57
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 4,
    "uniqueMethodPathCount": 4,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-queue-controller",
    "className": "AdminQueueController",
    "basePath": "/api/v1/admin/queues",
    "domain": "admin-observability-grid",
    "summary": "AdminQueueController (3 handler(s), 3 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 1,
        "end": 168
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 3,
    "uniqueMethodPathCount": 3,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/AdminQueueControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-admin-user-controller",
    "className": "AdminUserController",
    "basePath": "/api/v1/admin/users",
    "domain": "admin-observability-grid",
    "summary": "AdminUserController (11 handler(s), 11 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 1,
        "end": 106
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 11,
    "uniqueMethodPathCount": 11,
    "testRefs": []
  },
  {
    "id": "ctrl-admin-worker-controller",
    "className": "AdminWorkerController",
    "basePath": "/api/v1/admin/workers",
    "domain": "admin-observability-grid",
    "summary": "AdminWorkerController (4 handler(s), 4 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 1,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 4,
    "uniqueMethodPathCount": 4,
    "testRefs": []
  },
  {
    "id": "ctrl-alertmanager-webhook-controller",
    "className": "AlertmanagerWebhookController",
    "basePath": "/api/v1/incidents/webhook",
    "domain": "infrastructure-health",
    "summary": "AlertmanagerWebhookController (1 handler(s), 1 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AlertmanagerWebhookController.java", "lineRange": {
        "start": 1,
        "end": 146
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 1,
    "uniqueMethodPathCount": 1,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/AlertmanagerWebhookControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-api-token-controller",
    "className": "ApiTokenController",
    "basePath": "/api/v1/auth/tokens",
    "domain": "auth-tokens-workspace",
    "summary": "ApiTokenController (3 handler(s), 3 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 1,
        "end": 49
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 3,
    "uniqueMethodPathCount": 3,
    "testRefs": []
  },
  {
    "id": "ctrl-auth-controller",
    "className": "AuthController",
    "basePath": "/api/v1/auth",
    "domain": "auth-tokens-workspace",
    "summary": "AuthController (7 handler(s), 7 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 1,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 7,
    "uniqueMethodPathCount": 7,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-dataset-controller",
    "className": "DatasetController",
    "basePath": "/api/v1/projects/{projectId}/datasets",
    "domain": "test-authoring-datasets",
    "summary": "DatasetController (12 handler(s), 15 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 1,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 12,
    "uniqueMethodPathCount": 15,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-execution-analytics-controller",
    "className": "ExecutionAnalyticsController",
    "basePath": "/api/v1/projects/{projectId}/analytics",
    "domain": "suites-executions-artifacts",
    "summary": "ExecutionAnalyticsController (3 handler(s), 3 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 1,
        "end": 76
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 3,
    "uniqueMethodPathCount": 3,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ExecutionAnalyticsControllerSecurityTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-execution-artifact-query-controller",
    "className": "ExecutionArtifactQueryController",
    "basePath": "/api/v1/executions/{executionId}/artifacts",
    "domain": "suites-executions-artifacts",
    "summary": "ExecutionArtifactQueryController (2 handler(s), 2 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java", "lineRange": {
        "start": 1,
        "end": 147
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 2,
    "uniqueMethodPathCount": 2,
    "testRefs": []
  },
  {
    "id": "ctrl-execution-controller",
    "className": "ExecutionController",
    "basePath": "/api/v1/projects/{projectId}",
    "domain": "suites-executions-artifacts",
    "summary": "ExecutionController (12 handler(s), 22 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 1,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 12,
    "uniqueMethodPathCount": 22,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-extension-download-controller",
    "className": "ExtensionDownloadController",
    "basePath": "/api/v1/downloads",
    "domain": "auth-tokens-workspace",
    "summary": "ExtensionDownloadController (1 handler(s), 1 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExtensionDownloadController.java", "lineRange": {
        "start": 1,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 1,
    "uniqueMethodPathCount": 1,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ExtensionDownloadControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-flow-component-controller",
    "className": "FlowComponentController",
    "basePath": "/api/v1/projects/{projectId}/components",
    "domain": "test-authoring-datasets",
    "summary": "FlowComponentController (5 handler(s), 5 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 1,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 5,
    "uniqueMethodPathCount": 5,
    "testRefs": []
  },
  {
    "id": "ctrl-grid-queue-admin-controller",
    "className": "GridQueueAdminController",
    "basePath": "/api/v1/admin/grid/queue",
    "domain": "admin-observability-grid",
    "summary": "GridQueueAdminController (2 handler(s), 2 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridQueueAdminController.java", "lineRange": {
        "start": 1,
        "end": 44
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 2,
    "uniqueMethodPathCount": 2,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/GridQueueAdminControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-grid-worker-admin-controller",
    "className": "GridWorkerAdminController",
    "basePath": "/api/v1/admin/grid/workers",
    "domain": "admin-observability-grid",
    "summary": "GridWorkerAdminController (5 handler(s), 5 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 1,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 5,
    "uniqueMethodPathCount": 5,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/GridWorkerAdminControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-imported-trace-controller",
    "className": "ImportedTraceController",
    "basePath": "/api/v1/projects/{projectId}/traces/imported",
    "domain": "suites-executions-artifacts",
    "summary": "ImportedTraceController (6 handler(s), 6 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 1,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 6,
    "uniqueMethodPathCount": 6,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-object-repository-controller",
    "className": "ObjectRepositoryController",
    "basePath": "/api/v1/projects/{projectId}/objects",
    "domain": "test-authoring-datasets",
    "summary": "ObjectRepositoryController (5 handler(s), 5 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 1,
        "end": 116
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 5,
    "uniqueMethodPathCount": 5,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-project-controller",
    "className": "ProjectController",
    "basePath": "/api/v1/projects",
    "domain": "projects-git-resources",
    "summary": "ProjectController (9 handler(s), 9 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 1,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 9,
    "uniqueMethodPathCount": 9,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-project-git-controller",
    "className": "ProjectGitController",
    "basePath": "/api/v1/projects/{projectId}/git",
    "domain": "projects-git-resources",
    "summary": "ProjectGitController (24 handler(s), 24 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 1,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 24,
    "uniqueMethodPathCount": 24,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-project-log-controller",
    "className": "ProjectLogController",
    "basePath": "/api/v1/projects/{projectId}/logs",
    "domain": "projects-git-resources",
    "summary": "ProjectLogController (1 handler(s), 1 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectLogController.java", "lineRange": {
        "start": 1,
        "end": 59
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 1,
    "uniqueMethodPathCount": 1,
    "testRefs": []
  },
  {
    "id": "ctrl-project-membership-controller",
    "className": "ProjectMembershipController",
    "basePath": "/api/v1/projects/{projectId}",
    "domain": "projects-git-resources",
    "summary": "ProjectMembershipController (5 handler(s), 5 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 1,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 5,
    "uniqueMethodPathCount": 5,
    "testRefs": []
  },
  {
    "id": "ctrl-project-resource-controller",
    "className": "ProjectResourceController",
    "basePath": "/api/v1/projects/{projectId}/resources",
    "domain": "projects-git-resources",
    "summary": "ProjectResourceController (4 handler(s), 4 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 1,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 4,
    "uniqueMethodPathCount": 4,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ProjectResourceControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-schedule-controller",
    "className": "ScheduleController",
    "basePath": "/api/v1/projects/{projectId}/schedules",
    "domain": "suites-executions-artifacts",
    "summary": "ScheduleController (7 handler(s), 7 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 1,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 7,
    "uniqueMethodPathCount": 7,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-service-account-controller",
    "className": "ServiceAccountController",
    "basePath": "/api/v1/projects/{projectId}/service-accounts",
    "domain": "auth-tokens-workspace",
    "summary": "ServiceAccountController (9 handler(s), 9 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 1,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 9,
    "uniqueMethodPathCount": 9,
    "testRefs": []
  },
  {
    "id": "ctrl-test-case-controller",
    "className": "TestCaseController",
    "basePath": "/api/v1/projects/{projectId}/test-cases",
    "domain": "test-authoring-datasets",
    "summary": "TestCaseController (9 handler(s), 9 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 1,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 9,
    "uniqueMethodPathCount": 9,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-test-suite-controller",
    "className": "TestSuiteController",
    "basePath": "/api/v1/projects/{projectId}",
    "domain": "suites-executions-artifacts",
    "summary": "TestSuiteController (15 handler(s), 23 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 1,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 15,
    "uniqueMethodPathCount": 23,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-web-recorder-controller",
    "className": "WebRecorderController",
    "basePath": "/api/v1/projects/{projectId}/recorder",
    "domain": "test-authoring-datasets",
    "summary": "WebRecorderController (11 handler(s), 11 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 1,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 11,
    "uniqueMethodPathCount": 11,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-web-spy-controller",
    "className": "WebSpyController",
    "basePath": "/api/v1/projects/{projectId}/spy",
    "domain": "test-authoring-datasets",
    "summary": "WebSpyController (8 handler(s), 8 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 1,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 8,
    "uniqueMethodPathCount": 8,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
          "start": 1,
          "end": 60
        }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
    ]
  },
  {
    "id": "ctrl-workspace-controller",
    "className": "WorkspaceController",
    "basePath": "/api/v1/workspace",
    "domain": "auth-tokens-workspace",
    "summary": "WorkspaceController (1 handler(s), 1 unique method/path pair(s)).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WorkspaceController.java", "lineRange": {
        "start": 1,
        "end": 28
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerCount": 1,
    "uniqueMethodPathCount": 1,
    "testRefs": []
  },
  {
    "id": "ctrl-healing-persistence",
    "className": "HealingPersistenceController",
    "basePath": "/api/v1/projects/{projectId}/healing",
    "domain": "test-authoring-datasets",
    "summary": "HealingPersistenceController (7 handlers: fingerprints upsert/get, proposals list/summary/detail/create/approve/reject).",
    "sourceRef": { "path": "backend/src/main/java/com/openautomate/controller/HealingPersistenceController.java", "lineRange": {
        "start": 1,
        "end": 180
      }, "commitSha": "705f834a", "referenceType": "controller" },
    "handlerCount": 7,
    "uniqueMethodPathCount": 7,
    "testRefs": [
      { "path": "backend/src/test/java/com/openautomate/service/healing/BackendHealingProposalPublisherIntegrationTest.java", "symbol": "BackendHealingProposalPublisherIntegrationTest", "lineRange": { "start": 1, "end": 120 }, "commitSha": "705f834a", "referenceType": "test" }
    ]
  }
] as const;

export const REST_ENDPOINTS: readonly RestEndpointEntry[] = [
  {
    "id": "ep-actuatorhealthbridge-health",
    "name": "ActuatorHealthBridge.health",
    "method": "GET",
    "path": "/actuator/health",
    "domain": "infrastructure-health",
    "purpose": "ActuatorHealthBridgeController.health handler mapping.",
    "controllerId": "ctrl-actuator-health-bridge-controller",
    "controllerClass": "ActuatorHealthBridgeController",
    "handlerMethod": "health",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 22,
        "end": 73
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 30,
        "end": 31
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "public"
    ],
    "authorizationRule": "permitAll()",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-actuatorhealthbridge-readiness",
    "name": "ActuatorHealthBridge.readiness",
    "method": "GET",
    "path": "/actuator/health/readiness",
    "domain": "infrastructure-health",
    "purpose": "ActuatorHealthBridgeController.readiness handler mapping.",
    "controllerId": "ctrl-actuator-health-bridge-controller",
    "controllerClass": "ActuatorHealthBridgeController",
    "handlerMethod": "readiness",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 22,
        "end": 73
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 35,
        "end": 36
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "public"
    ],
    "authorizationRule": "permitAll()",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-actuatorhealthbridge-liveness",
    "name": "ActuatorHealthBridge.liveness",
    "method": "GET",
    "path": "/actuator/health/liveness",
    "domain": "infrastructure-health",
    "purpose": "ActuatorHealthBridgeController.liveness handler mapping.",
    "controllerId": "ctrl-actuator-health-bridge-controller",
    "controllerClass": "ActuatorHealthBridgeController",
    "handlerMethod": "liveness",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 22,
        "end": 73
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ActuatorHealthBridgeController.java", "lineRange": {
        "start": 40,
        "end": 41
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "public"
    ],
    "authorizationRule": "permitAll()",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminaudit-searc\\1-\\2udi\\1-\\2vents",
    "name": "AdminAudit.searchAuditEvents",
    "method": "GET",
    "path": "/api/v1/admin/audit-events",
    "domain": "admin-observability-grid",
    "purpose": "AdminAuditController.searchAuditEvents handler mapping.",
    "controllerId": "ctrl-admin-audit-controller",
    "controllerClass": "AdminAuditController",
    "handlerMethod": "searchAuditEvents",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminAuditController.java", "lineRange": {
        "start": 24,
        "end": 68
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminAuditController.java", "lineRange": {
        "start": 32,
        "end": 40
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<AuditPageResponse>",
      "location": "response-body"
    },
    "queryParams": [
      "actor",
      "eventType",
      "projectId",
      "page",
      "size"
    ]
  },
  {
    "id": "ep-adminaudit-expor\\1-\\2udi\\1-\\2vents",
    "name": "AdminAudit.exportAuditEvents",
    "method": "GET",
    "path": "/api/v1/admin/audit-events/export",
    "domain": "admin-observability-grid",
    "purpose": "AdminAuditController.exportAuditEvents handler mapping.",
    "controllerId": "ctrl-admin-audit-controller",
    "controllerClass": "AdminAuditController",
    "handlerMethod": "exportAuditEvents",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminAuditController.java", "lineRange": {
        "start": 24,
        "end": 68
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminAuditController.java", "lineRange": {
        "start": 46,
        "end": 52
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<StreamingResponseBody>",
      "location": "response-body"
    },
    "queryParams": [
      "actor",
      "eventType",
      "projectId"
    ]
  },
  {
    "id": "ep-admindlq-lis\\1-\\2ecords",
    "name": "AdminDlq.listRecords",
    "method": "GET",
    "path": "/api/v1/admin/dlq/records",
    "domain": "admin-observability-grid",
    "purpose": "AdminDlqController.listRecords handler mapping.",
    "controllerId": "ctrl-admin-dlq-controller",
    "controllerClass": "AdminDlqController",
    "handlerMethod": "listRecords",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 33,
        "end": 221
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 55,
        "end": 57
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<DlqArchiveRecordEntity>>",
      "location": "response-body"
    },
    "queryParams": [
      "status"
    ]
  },
  {
    "id": "ep-admindlq-ge\\1-\\2ecord",
    "name": "AdminDlq.getRecord",
    "method": "GET",
    "path": "/api/v1/admin/dlq/records/{id}",
    "domain": "admin-observability-grid",
    "purpose": "AdminDlqController.getRecord handler mapping.",
    "controllerId": "ctrl-admin-dlq-controller",
    "controllerClass": "AdminDlqController",
    "handlerMethod": "getRecord",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 33,
        "end": 221
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 70,
        "end": 71
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<DlqArchiveRecordEntity>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-admindlq-inspec\\1-\\2ecord",
    "name": "AdminDlq.inspectRecord",
    "method": "POST",
    "path": "/api/v1/admin/dlq/records/{id}/inspect",
    "domain": "admin-observability-grid",
    "purpose": "AdminDlqController.inspectRecord handler mapping.",
    "controllerId": "ctrl-admin-dlq-controller",
    "controllerClass": "AdminDlqController",
    "handlerMethod": "inspectRecord",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 33,
        "end": 221
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 80,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-admindlq-repla\\1-\\2ecord",
    "name": "AdminDlq.replayRecord",
    "method": "POST",
    "path": "/api/v1/admin/dlq/records/{id}/replay",
    "domain": "admin-observability-grid",
    "purpose": "AdminDlqController.replayRecord handler mapping.",
    "controllerId": "ctrl-admin-dlq-controller",
    "controllerClass": "AdminDlqController",
    "handlerMethod": "replayRecord",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 33,
        "end": 221
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 136,
        "end": 141
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-admindlq-discar\\1-\\2ecord",
    "name": "AdminDlq.discardRecord",
    "method": "POST",
    "path": "/api/v1/admin/dlq/records/{id}/discard",
    "domain": "admin-observability-grid",
    "purpose": "AdminDlqController.discardRecord handler mapping.",
    "controllerId": "ctrl-admin-dlq-controller",
    "controllerClass": "AdminDlqController",
    "handlerMethod": "discardRecord",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 33,
        "end": 221
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminDlqController.java", "lineRange": {
        "start": 172,
        "end": 177
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-adminincident-lis\\1-\\2ncidents",
    "name": "AdminIncident.listIncidents",
    "method": "GET",
    "path": "/api/v1/admin/incidents",
    "domain": "admin-observability-grid",
    "purpose": "AdminIncidentController.listIncidents handler mapping.",
    "controllerId": "ctrl-admin-incident-controller",
    "controllerClass": "AdminIncidentController",
    "handlerMethod": "listIncidents",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 33,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 50,
        "end": 55
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Page<InfrastructureIncidentEntity>>",
      "location": "response-body"
    },
    "queryParams": [
      "status",
      "severity",
      "page",
      "size"
    ]
  },
  {
    "id": "ep-adminincident-ge\\1-\\2ncident",
    "name": "AdminIncident.getIncident",
    "method": "GET",
    "path": "/api/v1/admin/incidents/{id}",
    "domain": "admin-observability-grid",
    "purpose": "AdminIncidentController.getIncident handler mapping.",
    "controllerId": "ctrl-admin-incident-controller",
    "controllerClass": "AdminIncidentController",
    "handlerMethod": "getIncident",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 33,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 75,
        "end": 76
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<InfrastructureIncidentEntity>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-adminincident-acknowledg\\1-\\2ncident",
    "name": "AdminIncident.acknowledgeIncident",
    "method": "POST",
    "path": "/api/v1/admin/incidents/{id}/acknowledge",
    "domain": "admin-observability-grid",
    "purpose": "AdminIncidentController.acknowledgeIncident handler mapping.",
    "controllerId": "ctrl-admin-incident-controller",
    "controllerClass": "AdminIncidentController",
    "handlerMethod": "acknowledgeIncident",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 33,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 85,
        "end": 90
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<InfrastructureIncidentEntity>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-adminincident-investigat\\1-\\2ncident",
    "name": "AdminIncident.investigateIncident",
    "method": "POST",
    "path": "/api/v1/admin/incidents/{id}/investigate",
    "domain": "admin-observability-grid",
    "purpose": "AdminIncidentController.investigateIncident handler mapping.",
    "controllerId": "ctrl-admin-incident-controller",
    "controllerClass": "AdminIncidentController",
    "handlerMethod": "investigateIncident",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 33,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 124,
        "end": 129
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<InfrastructureIncidentEntity>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-adminincident-resolv\\1-\\2ncident",
    "name": "AdminIncident.resolveIncident",
    "method": "POST",
    "path": "/api/v1/admin/incidents/{id}/resolve",
    "domain": "admin-observability-grid",
    "purpose": "AdminIncidentController.resolveIncident handler mapping.",
    "controllerId": "ctrl-admin-incident-controller",
    "controllerClass": "AdminIncidentController",
    "handlerMethod": "resolveIncident",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 33,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 159,
        "end": 165
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<InfrastructureIncidentEntity>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-adminincident-clos\\1-\\2ncident",
    "name": "AdminIncident.closeIncident",
    "method": "POST",
    "path": "/api/v1/admin/incidents/{id}/close",
    "domain": "admin-observability-grid",
    "purpose": "AdminIncidentController.closeIncident handler mapping.",
    "controllerId": "ctrl-admin-incident-controller",
    "controllerClass": "AdminIncidentController",
    "handlerMethod": "closeIncident",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 33,
        "end": 244
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminIncidentController.java", "lineRange": {
        "start": 203,
        "end": 209
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<InfrastructureIncidentEntity>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ]
  },
  {
    "id": "ep-adminlog-execut\\1-\\2latfor\\1-\\2o\\1-\\2\\1-\\2uery",
    "name": "AdminLog.executePlatformLogQlQuery",
    "method": "POST",
    "path": "/api/v1/admin/logs/query",
    "domain": "admin-observability-grid",
    "purpose": "AdminLogController.executePlatformLogQlQuery handler mapping.",
    "controllerId": "ctrl-admin-log-controller",
    "controllerClass": "AdminLogController",
    "handlerMethod": "executePlatformLogQlQuery",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 40,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 63,
        "end": 68
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "LogQlQueryRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<String>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminlog-lis\\1-\\2ources",
    "name": "AdminLog.listSources",
    "method": "GET",
    "path": "/api/v1/admin/logs/sources",
    "domain": "admin-observability-grid",
    "purpose": "AdminLogController.listSources handler mapping.",
    "controllerId": "ctrl-admin-log-controller",
    "controllerClass": "AdminLogController",
    "handlerMethod": "listSources",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 40,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 103,
        "end": 104
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<LogSourceDto>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminlog-quer\\1-\\2ogs",
    "name": "AdminLog.queryLogs",
    "method": "GET",
    "path": "/api/v1/admin/logs/query",
    "domain": "admin-observability-grid",
    "purpose": "AdminLogController.queryLogs handler mapping.",
    "controllerId": "ctrl-admin-log-controller",
    "controllerClass": "AdminLogController",
    "handlerMethod": "queryLogs",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 40,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 112,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<LogPageResponse>",
      "location": "response-body"
    },
    "queryParams": [
      "source",
      "levels",
      "search",
      "correlationId",
      "projectId",
      "testCaseId",
      "suiteId",
      "executionId",
      "logger",
      "nodeId",
      "page",
      "size",
      "sortOrder"
    ]
  },
  {
    "id": "ep-adminlog-ge\\1-\\2earb\\1-\\2ntries",
    "name": "AdminLog.getNearbyEntries",
    "method": "GET",
    "path": "/api/v1/admin/logs/context",
    "domain": "admin-observability-grid",
    "purpose": "AdminLogController.getNearbyEntries handler mapping.",
    "controllerId": "ctrl-admin-log-controller",
    "controllerClass": "AdminLogController",
    "handlerMethod": "getNearbyEntries",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 40,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 155,
        "end": 159
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<LogEntryDto>>",
      "location": "response-body"
    },
    "queryParams": [
      "source",
      "radius"
    ]
  },
  {
    "id": "ep-adminlog-strea\\1-\\2ogs",
    "name": "AdminLog.streamLogs",
    "method": "GET",
    "path": "/api/v1/admin/logs/stream",
    "domain": "admin-observability-grid",
    "purpose": "AdminLogController.streamLogs handler mapping.",
    "controllerId": "ctrl-admin-log-controller",
    "controllerClass": "AdminLogController",
    "handlerMethod": "streamLogs",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 40,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 168,
        "end": 174
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "SseEmitter",
      "location": "response-body"
    },
    "queryParams": [
      "source",
      "levels",
      "search",
      "correlationId",
      "executionId"
    ]
  },
  {
    "id": "ep-adminlog-expor\\1-\\2ogs",
    "name": "AdminLog.exportLogs",
    "method": "GET",
    "path": "/api/v1/admin/logs/export",
    "domain": "admin-observability-grid",
    "purpose": "AdminLogController.exportLogs handler mapping.",
    "controllerId": "ctrl-admin-log-controller",
    "controllerClass": "AdminLogController",
    "handlerMethod": "exportLogs",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 40,
        "end": 233
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminLogController.java", "lineRange": {
        "start": 183,
        "end": 198
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminLogControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<StreamingResponseBody>",
      "location": "response-body"
    },
    "queryParams": [
      "source",
      "levels",
      "search",
      "correlationId",
      "projectId",
      "testCaseId",
      "suiteId",
      "executionId",
      "logger",
      "nodeId",
      "sortOrder",
      "format"
    ]
  },
  {
    "id": "ep-adminmaintenance-lis\\1-\\2luste\\1-\\2odes",
    "name": "AdminMaintenance.listClusterNodes",
    "method": "GET",
    "path": "/api/v1/admin/maintenance/cluster-nodes",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.listClusterNodes handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "listClusterNodes",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 66,
        "end": 67
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ClusterNodeResponse>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminmaintenance-lis\\1-\\2rphane\\1-\\2irectories",
    "name": "AdminMaintenance.listOrphanedDirectories",
    "method": "GET",
    "path": "/api/v1/admin/maintenance/orphaned-directories",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.listOrphanedDirectories handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "listOrphanedDirectories",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 74,
        "end": 75
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<OrphanedDirectoryInfo>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminmaintenance-lis\\1-\\2rphane\\1-\\2orkspaces",
    "name": "AdminMaintenance.listOrphanedWorkspaces",
    "method": "GET",
    "path": "/api/v1/admin/maintenance/workspaces/orphans",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.listOrphanedWorkspaces handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "listOrphanedWorkspaces",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 83,
        "end": 85
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<OrphanedDirectoryInfo>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminmaintenance-quarantin\\1-\\2rphane\\1-\\2irectory",
    "name": "AdminMaintenance.quarantineOrphanedDirectory",
    "method": "POST",
    "path": "/api/v1/admin/maintenance/orphaned-directories/{dirName}/quarantine",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.quarantineOrphanedDirectory handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "quarantineOrphanedDirectory",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 89,
        "end": 90
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<QuarantineResult>",
      "location": "response-body"
    },
    "pathVariables": [
      "dirName"
    ]
  },
  {
    "id": "ep-adminmaintenance-quarantin\\1-\\2orkspace",
    "name": "AdminMaintenance.quarantineWorkspace",
    "method": "POST",
    "path": "/api/v1/admin/maintenance/workspaces/quarantine",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.quarantineWorkspace handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "quarantineWorkspace",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 99,
        "end": 104
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<QuarantineResult>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminmaintenance-updat\\1-\\2etentio\\1-\\2olicy",
    "name": "AdminMaintenance.updateRetentionPolicy",
    "method": "PUT",
    "path": "/api/v1/admin/maintenance/projects/{projectId}/retention-policy",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.updateRetentionPolicy handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "updateRetentionPolicy",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 131,
        "end": 137
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "RetentionPolicyRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<RetentionPolicyResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-adminmaintenance-lis\\1-\\2uarantine\\1-\\2irectories",
    "name": "AdminMaintenance.listQuarantinedDirectories",
    "method": "GET",
    "path": "/api/v1/admin/maintenance/quarantined-directories",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.listQuarantinedDirectories handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "listQuarantinedDirectories",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 174,
        "end": 177
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<QuarantinedPageResponse>",
      "location": "response-body"
    },
    "queryParams": [
      "page",
      "size"
    ]
  },
  {
    "id": "ep-adminmaintenance-purg\\1-\\2uarantine\\1-\\2irectory",
    "name": "AdminMaintenance.purgeQuarantinedDirectory",
    "method": "DELETE",
    "path": "/api/v1/admin/maintenance/quarantined-directories/{quarantineId}",
    "domain": "admin-observability-grid",
    "purpose": "AdminMaintenanceController.purgeQuarantinedDirectory handler mapping.",
    "controllerId": "ctrl-admin-maintenance-controller",
    "controllerClass": "AdminMaintenanceController",
    "handlerMethod": "purgeQuarantinedDirectory",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 33,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java", "lineRange": {
        "start": 182,
        "end": 185
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMaintenanceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "PurgeQuarantineRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "quarantineId"
    ]
  },
  {
    "id": "ep-adminmetrics-ge\\1-\\2ul\\1-\\2elemetry",
    "name": "AdminMetrics.getFullTelemetry",
    "method": "GET",
    "path": "/api/v1/admin/metrics",
    "domain": "admin-observability-grid",
    "purpose": "AdminMetricsController.getFullTelemetry handler mapping.",
    "controllerId": "ctrl-admin-metrics-controller",
    "controllerClass": "AdminMetricsController",
    "handlerMethod": "getFullTelemetry",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 21,
        "end": 67
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 35,
        "end": 36
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMetricsControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<SystemTelemetryResponse>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminmetrics-ge\\1-\\2ealt\\1-\\2ummary",
    "name": "AdminMetrics.getHealthSummary",
    "method": "GET",
    "path": "/api/v1/admin/metrics/health",
    "domain": "admin-observability-grid",
    "purpose": "AdminMetricsController.getHealthSummary handler mapping.",
    "controllerId": "ctrl-admin-metrics-controller",
    "controllerClass": "AdminMetricsController",
    "handlerMethod": "getHealthSummary",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 21,
        "end": 67
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 44,
        "end": 45
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMetricsControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminmetrics-trigge\\1-\\2anua\\1-\\2c",
    "name": "AdminMetrics.triggerManualGc",
    "method": "POST",
    "path": "/api/v1/admin/metrics/gc",
    "domain": "admin-observability-grid",
    "purpose": "AdminMetricsController.triggerManualGc handler mapping.",
    "controllerId": "ctrl-admin-metrics-controller",
    "controllerClass": "AdminMetricsController",
    "handlerMethod": "triggerManualGc",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 21,
        "end": 67
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminMetricsController.java", "lineRange": {
        "start": 60,
        "end": 61
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminMetricsControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminportainer-establis\\1-\\2ortaine\\1-\\2ession",
    "name": "AdminPortainer.establishPortainerSession",
    "method": "POST",
    "path": "/api/v1/admin/portainer/session",
    "domain": "admin-observability-grid",
    "purpose": "AdminPortainerController.establishPortainerSession handler mapping.",
    "controllerId": "ctrl-admin-portainer-controller",
    "controllerClass": "AdminPortainerController",
    "handlerMethod": "establishPortainerSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminPortainerController.java", "lineRange": {
        "start": 37,
        "end": 146
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminPortainerController.java", "lineRange": {
        "start": 66,
        "end": 67
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminproject-lis\\1-\\2rojects",
    "name": "AdminProject.listProjects",
    "method": "GET",
    "path": "/api/v1/admin/projects",
    "domain": "admin-observability-grid",
    "purpose": "AdminProjectController.listProjects handler mapping.",
    "controllerId": "ctrl-admin-project-controller",
    "controllerClass": "AdminProjectController",
    "handlerMethod": "listProjects",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 20,
        "end": 57
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 28,
        "end": 33
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<AdminProjectPageResponse>",
      "location": "response-body"
    },
    "queryParams": [
      "search",
      "ownerStatus",
      "page",
      "size"
    ]
  },
  {
    "id": "ep-adminproject-ge\\1-\\2rojec\\1-\\2overnance",
    "name": "AdminProject.getProjectGovernance",
    "method": "GET",
    "path": "/api/v1/admin/projects/{projectId}",
    "domain": "admin-observability-grid",
    "purpose": "AdminProjectController.getProjectGovernance handler mapping.",
    "controllerId": "ctrl-admin-project-controller",
    "controllerClass": "AdminProjectController",
    "handlerMethod": "getProjectGovernance",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 20,
        "end": 57
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 38,
        "end": 39
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<AdminProjectSummaryResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-adminproject-ge\\1-\\2rojec\\1-\\2embers",
    "name": "AdminProject.getProjectMembers",
    "method": "GET",
    "path": "/api/v1/admin/projects/{projectId}/members",
    "domain": "admin-observability-grid",
    "purpose": "AdminProjectController.getProjectMembers handler mapping.",
    "controllerId": "ctrl-admin-project-controller",
    "controllerClass": "AdminProjectController",
    "handlerMethod": "getProjectMembers",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 20,
        "end": 57
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 44,
        "end": 45
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<AdminProjectMemberResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-adminproject-transfe\\1-\\2wnership",
    "name": "AdminProject.transferOwnership",
    "method": "POST",
    "path": "/api/v1/admin/projects/{projectId}/transfer-ownership",
    "domain": "admin-observability-grid",
    "purpose": "AdminProjectController.transferOwnership handler mapping.",
    "controllerId": "ctrl-admin-project-controller",
    "controllerClass": "AdminProjectController",
    "handlerMethod": "transferOwnership",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 20,
        "end": 57
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminProjectController.java", "lineRange": {
        "start": 50,
        "end": 53
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "AdminTransferProjectOwnershipRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<AdminTransferProjectOwnershipResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-adminqueue-lis\\1-\\2ueues",
    "name": "AdminQueue.listQueues",
    "method": "GET",
    "path": "/api/v1/admin/queues",
    "domain": "admin-observability-grid",
    "purpose": "AdminQueueController.listQueues handler mapping.",
    "controllerId": "ctrl-admin-queue-controller",
    "controllerClass": "AdminQueueController",
    "handlerMethod": "listQueues",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 21,
        "end": 168
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 73,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminQueueControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<QueueSummaryDto>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminqueue-ge\\1-\\2ueu\\1-\\2etails",
    "name": "AdminQueue.getQueueDetails",
    "method": "GET",
    "path": "/api/v1/admin/queues/{queueName}",
    "domain": "admin-observability-grid",
    "purpose": "AdminQueueController.getQueueDetails handler mapping.",
    "controllerId": "ctrl-admin-queue-controller",
    "controllerClass": "AdminQueueController",
    "handlerMethod": "getQueueDetails",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 21,
        "end": 168
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 106,
        "end": 107
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminQueueControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<QueueDetailDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "queueName"
    ]
  },
  {
    "id": "ep-adminqueue-purg\\1-\\2ueue",
    "name": "AdminQueue.purgeQueue",
    "method": "DELETE",
    "path": "/api/v1/admin/queues/{queueName}/purge",
    "domain": "admin-observability-grid",
    "purpose": "AdminQueueController.purgeQueue handler mapping.",
    "controllerId": "ctrl-admin-queue-controller",
    "controllerClass": "AdminQueueController",
    "handlerMethod": "purgeQueue",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 21,
        "end": 168
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminQueueController.java", "lineRange": {
        "start": 163,
        "end": 164
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AdminQueueControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "queueName"
    ]
  },
  {
    "id": "ep-adminuser-creat\\1-\\2ser",
    "name": "AdminUser.createUser",
    "method": "POST",
    "path": "/api/v1/admin/users",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.createUser handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "createUser",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 25,
        "end": 26
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "CreateUserRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<CreateUserResponse>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-adminuser-lis\\1-\\2sers",
    "name": "AdminUser.listUsers",
    "method": "GET",
    "path": "/api/v1/admin/users",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.listUsers handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "listUsers",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 31,
        "end": 36
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<AdminUserPageResponse>",
      "location": "response-body"
    },
    "queryParams": [
      "search",
      "status",
      "page",
      "size"
    ]
  },
  {
    "id": "ep-adminuser-ge\\1-\\2ser",
    "name": "AdminUser.getUser",
    "method": "GET",
    "path": "/api/v1/admin/users/{userId}",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.getUser handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "getUser",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 41,
        "end": 42
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<AdminUserResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-updat\\1-\\2se\\1-\\2tatus",
    "name": "AdminUser.updateUserStatus",
    "method": "PATCH",
    "path": "/api/v1/admin/users/{userId}/status",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.updateUserStatus handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "updateUserStatus",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 47,
        "end": 50
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "UpdateUserStatusRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<AdminUserResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-updat\\1-\\2se\\1-\\2oles",
    "name": "AdminUser.updateUserRoles",
    "method": "PUT",
    "path": "/api/v1/admin/users/{userId}/roles",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.updateUserRoles handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "updateUserRoles",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 55,
        "end": 58
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "UpdateUserRolesRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<AdminUserResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-patc\\1-\\2se\\1-\\2oles",
    "name": "AdminUser.patchUserRoles",
    "method": "PATCH",
    "path": "/api/v1/admin/users/{userId}/roles",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.patchUserRoles handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "patchUserRoles",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 63,
        "end": 66
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "UpdateUserRolesRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<AdminUserResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-rese\\1-\\2assword",
    "name": "AdminUser.resetPassword",
    "method": "POST",
    "path": "/api/v1/admin/users/{userId}/reset-password",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.resetPassword handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "resetPassword",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 71,
        "end": 72
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<ResetPasswordResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-unloc\\1-\\2ccount",
    "name": "AdminUser.unlockAccount",
    "method": "POST",
    "path": "/api/v1/admin/users/{userId}/unlock",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.unlockAccount handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "unlockAccount",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 77,
        "end": 78
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<AdminUserResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-transfe\\1-\\2e\\1-\\2dmi\\1-\\2wnership",
    "name": "AdminUser.transferDevAdminOwnership",
    "method": "POST",
    "path": "/api/v1/admin/users/{userId}/transfer-dev-admin",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.transferDevAdminOwnership handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "transferDevAdminOwnership",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 83,
        "end": 88
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "TransferDevAdminRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TransferDevAdminResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-update-user-profile",
    "name": "AdminUser.updateUserProfile",
    "method": "PATCH",
    "path": "/api/v1/admin/users/{userId}",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.updateUserProfile handler mapping.",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "updateUserProfile",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 106
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 47,
        "end": 53
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      409,
      500
    ],
    "traceability": {
      "frontendMethods": [
        "api.adminUpdateUserProfile"
      ],
      "serviceRefs": [
        "AdminUserService.updateUserProfile"
      ],
      "repositoryRefs": [],
      "databaseTables": [
        "users",
        "security_audit_events"
      ],
      "testRefs": []
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateUserProfileRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<AdminUserResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminuser-delete-user",
    "name": "AdminUser.deleteUser",
    "method": "DELETE",
    "path": "/api/v1/admin/users/{userId}",
    "domain": "admin-observability-grid",
    "purpose": "AdminUserController.deleteUser handler mapping (permanently deletes DEACTIVATED user).",
    "controllerId": "ctrl-admin-user-controller",
    "controllerClass": "AdminUserController",
    "handlerMethod": "deleteUser",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 17,
        "end": 106
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminUserController.java", "lineRange": {
        "start": 55,
        "end": 59
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ROLE_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      409,
      500
    ],
    "traceability": {
      "frontendMethods": [
        "api.adminDeleteUser"
      ],
      "serviceRefs": [
        "AdminUserService.deleteDeactivatedUser"
      ],
      "repositoryRefs": [],
      "databaseTables": [
        "users",
        "security_audit_events"
      ],
      "testRefs": []
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "userId"
    ]
  },
  {
    "id": "ep-adminworker-ge\\1-\\2orkers",
    "name": "AdminWorker.getWorkers",
    "method": "GET",
    "path": "/api/v1/admin/workers",
    "domain": "admin-observability-grid",
    "purpose": "AdminWorkerController.getWorkers handler mapping.",
    "controllerId": "ctrl-admin-worker-controller",
    "controllerClass": "AdminWorkerController",
    "handlerMethod": "getWorkers",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 19,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 30,
        "end": 32
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<GridWorkerSummaryDto>>",
      "location": "response-body"
    },
    "queryParams": [
      "includeTerminated"
    ]
  },
  {
    "id": "ep-adminworker-ge\\1-\\2orker",
    "name": "AdminWorker.getWorker",
    "method": "GET",
    "path": "/api/v1/admin/workers/{workerId}",
    "domain": "admin-observability-grid",
    "purpose": "AdminWorkerController.getWorker handler mapping.",
    "controllerId": "ctrl-admin-worker-controller",
    "controllerClass": "AdminWorkerController",
    "handlerMethod": "getWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 19,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 41,
        "end": 42
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-adminworker-drai\\1-\\2orker",
    "name": "AdminWorker.drainWorker",
    "method": "POST",
    "path": "/api/v1/admin/workers/{workerId}/drain",
    "domain": "admin-observability-grid",
    "purpose": "AdminWorkerController.drainWorker handler mapping.",
    "controllerId": "ctrl-admin-worker-controller",
    "controllerClass": "AdminWorkerController",
    "handlerMethod": "drainWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 19,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 49,
        "end": 52
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-adminworker-resum\\1-\\2orker",
    "name": "AdminWorker.resumeWorker",
    "method": "POST",
    "path": "/api/v1/admin/workers/{workerId}/resume",
    "domain": "admin-observability-grid",
    "purpose": "AdminWorkerController.resumeWorker handler mapping.",
    "controllerId": "ctrl-admin-worker-controller",
    "controllerClass": "AdminWorkerController",
    "handlerMethod": "resumeWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 19,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AdminWorkerController.java", "lineRange": {
        "start": 63,
        "end": 66
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasAuthority('ROLE_DEV_ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-alertmanagerwebhook-handl\\1-\\2lertmanage\\1-\\2ebhook",
    "name": "AlertmanagerWebhook.handleAlertmanagerWebhook",
    "method": "POST",
    "path": "/api/v1/incidents/webhook",
    "domain": "infrastructure-health",
    "purpose": "AlertmanagerWebhookController.handleAlertmanagerWebhook handler mapping.",
    "controllerId": "ctrl-alertmanager-webhook-controller",
    "controllerClass": "AlertmanagerWebhookController",
    "handlerMethod": "handleAlertmanagerWebhook",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AlertmanagerWebhookController.java", "lineRange": {
        "start": 28,
        "end": 146
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AlertmanagerWebhookController.java", "lineRange": {
        "start": 61,
        "end": 66
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "webhook-secret"
    ],
    "authorizationRule": "permitAll() + trusted proxy IP/CIDR + shared webhook secret",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AlertmanagerWebhookControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "AlertmanagerWebhookPayload",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-apitoken-lis\\1-\\2ersona\\1-\\2okens",
    "name": "ApiToken.listPersonalTokens",
    "method": "GET",
    "path": "/api/v1/auth/tokens",
    "domain": "auth-tokens-workspace",
    "purpose": "ApiTokenController.listPersonalTokens handler mapping.",
    "controllerId": "ctrl-api-token-controller",
    "controllerClass": "ApiTokenController",
    "handlerMethod": "listPersonalTokens",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 24,
        "end": 49
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 32,
        "end": 33
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<ApiTokenSummaryResponse>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-apitoken-creat\\1-\\2ersona\\1-\\2oken",
    "name": "ApiToken.createPersonalToken",
    "method": "POST",
    "path": "/api/v1/auth/tokens",
    "domain": "auth-tokens-workspace",
    "purpose": "ApiTokenController.createPersonalToken handler mapping.",
    "controllerId": "ctrl-api-token-controller",
    "controllerClass": "ApiTokenController",
    "handlerMethod": "createPersonalToken",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 24,
        "end": 49
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 38,
        "end": 39
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "CreatePersonalTokenRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<CreateApiTokenResponse>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-apitoken-revok\\1-\\2ersona\\1-\\2oken",
    "name": "ApiToken.revokePersonalToken",
    "method": "DELETE",
    "path": "/api/v1/auth/tokens/{tokenId}",
    "domain": "auth-tokens-workspace",
    "purpose": "ApiTokenController.revokePersonalToken handler mapping.",
    "controllerId": "ctrl-api-token-controller",
    "controllerClass": "ApiTokenController",
    "handlerMethod": "revokePersonalToken",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 24,
        "end": 49
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ApiTokenController.java", "lineRange": {
        "start": 44,
        "end": 45
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "tokenId"
    ]
  },
  {
    "id": "ep-auth-ge\\1-\\2sr\\1-\\2oken",
    "name": "Auth.getCsrfToken",
    "method": "GET",
    "path": "/api/v1/auth/csrf",
    "domain": "auth-tokens-workspace",
    "purpose": "AuthController.getCsrfToken handler mapping.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "getCsrfToken",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 61,
        "end": 62
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "public"
    ],
    "authorizationRule": "permitAll()",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<CsrfTokenResponseDto>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-auth-login",
    "name": "Auth.login",
    "method": "POST",
    "path": "/api/v1/auth/login",
    "domain": "auth-tokens-workspace",
    "purpose": "Authenticates user credentials with BCrypt(12), rotates JSESSIONID (sessionFixation.changeSessionId), and returns UserResponseDto.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "login",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 80,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "public"
    ],
    "authorizationRule": "permitAll()",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [
        "api.login (frontend/src/api/client.ts)",
        "AuthContext.login (frontend/src/context/AuthContext.tsx)"
      ],
      "serviceRefs": [
        "AuthService.login"
      ],
      "repositoryRefs": [
        "UserJpaRepository"
      ],
      "databaseTables": [
        "users",
        "user_platform_roles"
      ],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 80
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "LoginRequestDto",
      "location": "request-body",
      "fields": [
        {
          "name": "usernameOrEmail",
          "type": "string",
          "required": true,
          "purpose": "User login identifier",
          "validationConstraint": "@NotBlank"
        },
        {
          "name": "password",
          "type": "string",
          "required": true,
          "purpose": "Raw password verified against BCrypt(12) hash",
          "validationConstraint": "@NotBlank"
        }
      ]
    },
    "responseDto": {
      "name": "ResponseEntity<UserResponseDto>",
      "location": "response-body"
    },
    "safeExample": {
      "title": "POST /api/v1/auth/login (Placeholder Credentials)",
      "requestSnippet": "curl -X POST https://<HOST>/api/v1/auth/login -H \"Content-Type: application/json\" -H \"X-XSRF-TOKEN: <XSRF_TOKEN>\" -d '{\"usernameOrEmail\":\"<USERNAME>\",\"password\":\"<PASSWORD>\"}'",
      "responseSnippet": "{\"id\":\"<USER_ID>\",\"username\":\"<USERNAME>\",\"roles\":[\"ROLE_USER\"],\"mustChangePassword\":false}"
    },
    "crossStageLinks": {
      "stage7SecurityIds": [
        "auth-session",
        "tb-ws-stomp",
        "auth-session"
      ],
      "stage12ScenarioIds": [
        "diag-sec-auth-csrf-401-403"
      ]
    }
  },
  {
    "id": "ep-auth-logout",
    "name": "Auth.logout",
    "method": "POST",
    "path": "/api/v1/auth/logout",
    "domain": "auth-tokens-workspace",
    "purpose": "AuthController.logout handler mapping.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "logout",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 91,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-auth-ge\\1-\\2urren\\1-\\2ser",
    "name": "Auth.getCurrentUser",
    "method": "GET",
    "path": "/api/v1/auth/me",
    "domain": "auth-tokens-workspace",
    "purpose": "AuthController.getCurrentUser handler mapping.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "getCurrentUser",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 100,
        "end": 101
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<UserResponseDto>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-auth-chang\\1-\\2assword",
    "name": "Auth.changePassword",
    "method": "POST",
    "path": "/api/v1/auth/change-password",
    "domain": "auth-tokens-workspace",
    "purpose": "AuthController.changePassword handler mapping.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "changePassword",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 109,
        "end": 112
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ChangePasswordRequestDto",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<UserResponseDto>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-auth-bootstra\\1-\\2nitia\\1-\\2e\\1-\\2dmin",
    "name": "Auth.bootstrapInitialDevAdmin",
    "method": "POST",
    "path": "/api/v1/auth/bootstrap-dev-admin",
    "domain": "auth-tokens-workspace",
    "purpose": "AuthController.bootstrapInitialDevAdmin handler mapping.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "bootstrapInitialDevAdmin",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 122,
        "end": 126
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "public"
    ],
    "authorizationRule": "permitAll()",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "BootstrapDevAdminRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<UserResponseDto>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-auth-verif\\1-\\2e\\1-\\2dmin",
    "name": "Auth.verifyDevAdmin",
    "method": "GET",
    "path": "/api/v1/auth/verify-dev-admin",
    "domain": "auth-tokens-workspace",
    "purpose": "AuthController.verifyDevAdmin handler mapping.",
    "controllerId": "ctrl-auth-controller",
    "controllerClass": "AuthController",
    "handlerMethod": "verifyDevAdmin",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 25,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/AuthController.java", "lineRange": {
        "start": 153,
        "end": 155
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/AuthControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-dataset-impor\\1-\\2ataset",
    "name": "Dataset.importDataset",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/datasets",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.importDataset handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "importDataset",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 44,
        "end": 49
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/datasets/import"
    ],
    "overloadedMappingNote": "Single Java handler exposes 2 method/path combinations.",
    "requestDto": {
      "name": "multipart/form-data",
      "location": "multipart"
    },
    "responseDto": {
      "name": "ResponseEntity<DatasetUploadResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "file",
      "format",
      "overwrite"
    ],
    "projectPermission": "DATASET_WRITE"
  },
  {
    "id": "ep-dataset-lis\\1-\\2atasets",
    "name": "Dataset.listDatasets",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/datasets",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.listDatasets handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "listDatasets",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 59,
        "end": 60
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<DatasetMetadataDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "DATASET_READ"
  },
  {
    "id": "ep-dataset-ge\\1-\\2ataset",
    "name": "Dataset.getDataset",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.getDataset handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "getDataset",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 69,
        "end": 72
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<DatasetMetadataDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_READ"
  },
  {
    "id": "ep-dataset-ge\\1-\\2atase\\1-\\2rid",
    "name": "Dataset.getDatasetGrid",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/grid",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.getDatasetGrid handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "getDatasetGrid",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 81,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<DatasetGridResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_READ"
  },
  {
    "id": "ep-dataset-sav\\1-\\2atase\\1-\\2dits",
    "name": "Dataset.saveDatasetEdits",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/save",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.saveDatasetEdits handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "saveDatasetEdits",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 94,
        "end": 98
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasMethods": [
      "POST"
    ],
    "overloadedMappingNote": "Single Java handler exposes 2 method/path combinations.",
    "requestDto": {
      "name": "SaveDatasetEditsRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<DatasetMetadataDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_WRITE"
  },
  {
    "id": "ep-dataset-downloa\\1-\\2ataset",
    "name": "Dataset.downloadDataset",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/download",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.downloadDataset handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "downloadDataset",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 108,
        "end": 111
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_READ"
  },
  {
    "id": "ep-dataset-delet\\1-\\2ataset",
    "name": "Dataset.deleteDataset",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.deleteDataset handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "deleteDataset",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 124,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "queryParams": [
      "force"
    ],
    "projectPermission": "DATASET_DELETE"
  },
  {
    "id": "ep-dataset-lis\\1-\\2appings",
    "name": "Dataset.listMappings",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/mappings",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.listMappings handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "listMappings",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 137,
        "end": 140
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<DatasetVariableMappingDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_READ"
  },
  {
    "id": "ep-dataset-creat\\1-\\2apping",
    "name": "Dataset.createMapping",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/mappings",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.createMapping handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "createMapping",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 149,
        "end": 153
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateDatasetMappingRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<DatasetVariableMappingDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_WRITE"
  },
  {
    "id": "ep-dataset-updat\\1-\\2apping",
    "name": "Dataset.updateMapping",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/{mappingId}",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.updateMapping handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "updateMapping",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 163,
        "end": 168
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateDatasetMappingRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<DatasetVariableMappingDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId",
      "mappingId"
    ],
    "projectPermission": "DATASET_WRITE"
  },
  {
    "id": "ep-dataset-delet\\1-\\2apping",
    "name": "Dataset.deleteMapping",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/{mappingId}",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.deleteMapping handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "deleteMapping",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 178,
        "end": 182
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId",
      "mappingId"
    ],
    "projectPermission": "DATASET_WRITE"
  },
  {
    "id": "ep-dataset-aut\\1-\\2atch",
    "name": "Dataset.autoMatch",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/auto-match",
    "domain": "test-authoring-datasets",
    "purpose": "DatasetController.autoMatch handler mapping.",
    "controllerId": "ctrl-dataset-controller",
    "controllerClass": "DatasetController",
    "handlerMethod": "autoMatch",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 24,
        "end": 200
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/DatasetController.java", "lineRange": {
        "start": 191,
        "end": 195
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/DatasetControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/datasets/{datasetId}/auto-match"
    ],
    "overloadedMappingNote": "Single Java handler exposes 2 method/path combinations.",
    "requestDto": {
      "name": "List<String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "datasetId"
    ],
    "projectPermission": "DATASET_READ"
  },
  {
    "id": "ep-executionanalytics-ge\\1-\\2rojec\\1-\\2nalytics",
    "name": "ExecutionAnalytics.getProjectAnalytics",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/analytics/executions",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionAnalyticsController.getProjectAnalytics handler mapping.",
    "controllerId": "ctrl-execution-analytics-controller",
    "controllerClass": "ExecutionAnalyticsController",
    "handlerMethod": "getProjectAnalytics",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 21,
        "end": 76
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 36,
        "end": 41
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionAnalyticsControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ProjectExecutionAnalyticsResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "timeRange"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-executionanalytics-ge\\1-\\2es\\1-\\2as\\1-\\2istory",
    "name": "ExecutionAnalytics.getTestCaseHistory",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/analytics/test-cases/{testCaseId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionAnalyticsController.getTestCaseHistory handler mapping.",
    "controllerId": "ctrl-execution-analytics-controller",
    "controllerClass": "ExecutionAnalyticsController",
    "handlerMethod": "getTestCaseHistory",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 21,
        "end": 76
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 50,
        "end": 56
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionAnalyticsControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<EntityHistoricalAnalyticsResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "queryParams": [
      "timeRange"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-executionanalytics-ge\\1-\\2uit\\1-\\2istory",
    "name": "ExecutionAnalytics.getSuiteHistory",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/analytics/suites/{suiteId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionAnalyticsController.getSuiteHistory handler mapping.",
    "controllerId": "ctrl-execution-analytics-controller",
    "controllerClass": "ExecutionAnalyticsController",
    "handlerMethod": "getSuiteHistory",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 21,
        "end": 76
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionAnalyticsController.java", "lineRange": {
        "start": 65,
        "end": 71
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionAnalyticsControllerSecurityTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<EntityHistoricalAnalyticsResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "queryParams": [
      "timeRange"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-executionartifactquery-lis\\1-\\2rtifacts",
    "name": "ExecutionArtifactQuery.listArtifacts",
    "method": "GET",
    "path": "/api/v1/executions/{executionId}/artifacts",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionArtifactQueryController.listArtifacts handler mapping.",
    "controllerId": "ctrl-execution-artifact-query-controller",
    "controllerClass": "ExecutionArtifactQueryController",
    "handlerMethod": "listArtifacts",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java", "lineRange": {
        "start": 36,
        "end": 147
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java", "lineRange": {
        "start": 58,
        "end": 59
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<ExecutionArtifactResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "executionId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-executionartifactquery-downloa\\1-\\2rtifact",
    "name": "ExecutionArtifactQuery.downloadArtifact",
    "method": "GET",
    "path": "/api/v1/executions/{executionId}/artifacts/{artifactId}/download",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionArtifactQueryController.downloadArtifact handler mapping.",
    "controllerId": "ctrl-execution-artifact-query-controller",
    "controllerClass": "ExecutionArtifactQueryController",
    "handlerMethod": "downloadArtifact",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java", "lineRange": {
        "start": 36,
        "end": 147
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionArtifactQueryController.java", "lineRange": {
        "start": 107,
        "end": 109
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "executionId",
      "artifactId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-execution-star\\1-\\2xecution",
    "name": "Execution.startExecution",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/test-cases/{testCaseId}/executions",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.startExecution handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "startExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 81,
        "end": 86
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ExecutionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ExecutionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "queryParams": [
      "sync"
    ],
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-execution-ge\\1-\\2xecution",
    "name": "Execution.getExecution",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.getExecution handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "getExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 95,
        "end": 98
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ExecutionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-execution-ge\\1-\\2xecutio\\1-\\2terations",
    "name": "Execution.getExecutionIterations",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/iterations",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.getExecutionIterations handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "getExecutionIterations",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 108,
        "end": 111
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ExecutionResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-execution-syn\\1-\\2xecutio\\1-\\2teps",
    "name": "Execution.syncExecutionSteps",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/sync",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.syncExecutionSteps handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "syncExecutionSteps",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 122,
        "end": 130
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/executions/{executionId}/steps"
    ],
    "overloadedMappingNote": "Single Java handler exposes 2 method/path combinations.",
    "responseDto": {
      "name": "ResponseEntity<com.openautomate.dto.execution.ExecutionStepSyncResponseDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "queryParams": [
      "sinceSequence",
      "pageSize"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-execution-resume-execution",
    "name": "Execution.resumeExecution",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/resume",
    "domain": "suites-executions-artifacts",
    "purpose": "Resumes a paused WAITING_FOR_USER execution with optional modified file upload.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "resumeExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 595
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 144,
        "end": 157
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "ProjectPermission.TEST_EXECUTE",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      409,
      500
    ],
    "traceability": {
      "frontendMethods": [
        "api.resumeExecution"
      ],
      "serviceRefs": [
        "ExecutionService.resumeExecution"
      ],
      "repositoryRefs": [
        "ExecutionJpaRepository",
        "ExecutionArtifactJpaRepository"
      ],
      "databaseTables": [
        "executions",
        "execution_artifacts"
      ],
      "testRefs": []
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ExecutionResponse>",
      "location": "response-body"
    },
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-execution-cance\\1-\\2xecution",
    "name": "Execution.cancelExecution",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/cancel",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.cancelExecution handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "cancelExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 143,
        "end": 147
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "com.openautomate.dto.execution.CancelExecutionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ExecutionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-execution-lis\\1-\\2xecutions",
    "name": "Execution.listExecutions",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.listExecutions handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "listExecutions",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 164,
        "end": 166
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ExecutionSummaryResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-execution-ge\\1-\\2xecutio\\1-\\2so\\1-\\2eport",
    "name": "Execution.getExecutionJsonReport",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/report.json",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.getExecutionJsonReport handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "getExecutionJsonReport",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 175,
        "end": 178
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-execution-ge\\1-\\2xecutio\\1-\\2tm\\1-\\2eport",
    "name": "Execution.getExecutionHtmlReport",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/report.html",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.getExecutionHtmlReport handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "getExecutionHtmlReport",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 207,
        "end": 210
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-execution-ge\\1-\\2creensho\\1-\\2rtifact",
    "name": "Execution.getScreenshotArtifact",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/screenshots/{filename:.+}",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.getScreenshotArtifact handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "getScreenshotArtifact",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 240,
        "end": 252
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/executions/{executionId}/screenshots/{filename:.+}",
      "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/videos/{filename:.+}",
      "/api/v1/projects/{projectId}/executions/{executionId}/videos/{filename:.+}",
      "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/logs/{filename:.+}",
      "/api/v1/projects/{projectId}/executions/{executionId}/logs/{filename:.+}",
      "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/{filename:.+}"
    ],
    "overloadedMappingNote": "Single Java handler exposes 7 method/path combinations.",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId",
      "filename"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-execution-ge\\1-\\2rac\\1-\\2rtifact",
    "name": "Execution.getTraceArtifact",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.getTraceArtifact handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "getTraceArtifact",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 344,
        "end": 353
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/executions/{executionId}/traces",
      "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/traces/{filename:.+}",
      "/api/v1/projects/{projectId}/executions/{executionId}/traces/{filename:.+}"
    ],
    "overloadedMappingNote": "Single Java handler exposes 4 method/path combinations.",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId",
      "filename"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-execution-lis\\1-\\2xecutio\\1-\\2rtifacts",
    "name": "Execution.listExecutionArtifacts",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/artifacts",
    "domain": "suites-executions-artifacts",
    "purpose": "ExecutionController.listExecutionArtifacts handler mapping.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "listExecutionArtifacts",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 460
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 390,
        "end": 393
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ExecutionArtifactResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-execution-delete-video",
    "name": "Execution.deleteExecutionVideo",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/videos/{filename:.+}",
    "domain": "suites-executions-artifacts",
    "purpose": "Deletes a recorded video file from server storage to conserve disk space while preserving the execution_artifacts metadata row and any saved localReferencePath (marks deletedAt and deletionReason=USER_DELETED).",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "deleteExecutionVideo",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 580
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 423,
        "end": 465
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user with TEST_EXECUTE permission",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [
        "api.deleteExecutionVideo"
      ],
      "serviceRefs": [
        "ArtifactStorageService.deleteExecutionArtifact"
      ],
      "repositoryRefs": [
        "ExecutionArtifactJpaRepository"
      ],
      "databaseTables": [
        "execution_artifacts"
      ],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ExecutionArtifactResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId",
      "filename"
    ],
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-execution-save-video-local-ref",
    "name": "Execution.saveExecutionVideoLocalReference",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/executions/{executionId}/artifacts/videos/{filename:.+}/local-reference",
    "domain": "suites-executions-artifacts",
    "purpose": "Saves or updates the user-provided local storage reference path (max 1024 chars) for a recorded execution video in PostgreSQL so it remains visible after manual deletion or 15-day retention purge.",
    "controllerId": "ctrl-execution-controller",
    "controllerClass": "ExecutionController",
    "handlerMethod": "saveExecutionVideoLocalReference",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 44,
        "end": 580
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExecutionController.java", "lineRange": {
        "start": 467,
        "end": 495
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user with TEST_EXECUTE permission",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [
        "api.saveExecutionVideoLocalReference"
      ],
      "serviceRefs": [],
      "repositoryRefs": [
        "ExecutionArtifactJpaRepository"
      ],
      "databaseTables": [
        "execution_artifacts"
      ],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "VideoLocalReferenceRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ExecutionArtifactResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "executionId",
      "filename"
    ],
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-extensiondownload-downloa\\1-\\2xtensio\\1-\\2ip",
    "name": "ExtensionDownload.downloadExtensionZip",
    "method": "GET",
    "path": "/api/v1/downloads/openautomate-extension.zip",
    "domain": "auth-tokens-workspace",
    "purpose": "ExtensionDownloadController.downloadExtensionZip handler mapping.",
    "controllerId": "ctrl-extension-download-controller",
    "controllerClass": "ExtensionDownloadController",
    "handlerMethod": "downloadExtensionZip",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExtensionDownloadController.java", "lineRange": {
        "start": 27,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ExtensionDownloadController.java", "lineRange": {
        "start": 45,
        "end": 46
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ExtensionDownloadControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-flowcomponent-lis\\1-\\2omponents",
    "name": "FlowComponent.listComponents",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/components",
    "domain": "test-authoring-datasets",
    "purpose": "FlowComponentController.listComponents handler mapping.",
    "controllerId": "ctrl-flow-component-controller",
    "controllerClass": "FlowComponentController",
    "handlerMethod": "listComponents",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 17,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 26,
        "end": 27
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<FlowComponent>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-flowcomponent-ge\\1-\\2omponent",
    "name": "FlowComponent.getComponent",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/components/{componentId}",
    "domain": "test-authoring-datasets",
    "purpose": "FlowComponentController.getComponent handler mapping.",
    "controllerId": "ctrl-flow-component-controller",
    "controllerClass": "FlowComponentController",
    "handlerMethod": "getComponent",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 17,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 31,
        "end": 35
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<FlowComponent>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "componentId"
    ]
  },
  {
    "id": "ep-flowcomponent-creat\\1-\\2omponent",
    "name": "FlowComponent.createComponent",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/components",
    "domain": "test-authoring-datasets",
    "purpose": "FlowComponentController.createComponent handler mapping.",
    "controllerId": "ctrl-flow-component-controller",
    "controllerClass": "FlowComponentController",
    "handlerMethod": "createComponent",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 17,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 39,
        "end": 43
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "FlowComponent",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<FlowComponent>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-flowcomponent-updat\\1-\\2omponent",
    "name": "FlowComponent.updateComponent",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/components/{componentId}",
    "domain": "test-authoring-datasets",
    "purpose": "FlowComponentController.updateComponent handler mapping.",
    "controllerId": "ctrl-flow-component-controller",
    "controllerClass": "FlowComponentController",
    "handlerMethod": "updateComponent",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 17,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 48,
        "end": 53
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "FlowComponent",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<FlowComponent>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "componentId"
    ]
  },
  {
    "id": "ep-flowcomponent-delet\\1-\\2omponent",
    "name": "FlowComponent.deleteComponent",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/components/{componentId}",
    "domain": "test-authoring-datasets",
    "purpose": "FlowComponentController.deleteComponent handler mapping.",
    "controllerId": "ctrl-flow-component-controller",
    "controllerClass": "FlowComponentController",
    "handlerMethod": "deleteComponent",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 17,
        "end": 65
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/FlowComponentController.java", "lineRange": {
        "start": 57,
        "end": 61
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "componentId"
    ]
  },
  {
    "id": "ep-gridqueueadmin-ge\\1-\\2ueu\\1-\\2tems",
    "name": "GridQueueAdmin.getQueueItems",
    "method": "GET",
    "path": "/api/v1/admin/grid/queue",
    "domain": "admin-observability-grid",
    "purpose": "GridQueueAdminController.getQueueItems handler mapping.",
    "controllerId": "ctrl-grid-queue-admin-controller",
    "controllerClass": "GridQueueAdminController",
    "handlerMethod": "getQueueItems",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridQueueAdminController.java", "lineRange": {
        "start": 17,
        "end": 44
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridQueueAdminController.java", "lineRange": {
        "start": 28,
        "end": 30
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridQueueAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GridQueueItemDto>>",
      "location": "response-body"
    }
  },
  {
    "id": "ep-gridqueueadmin-cance\\1-\\2ueue\\1-\\2xecution",
    "name": "GridQueueAdmin.cancelQueuedExecution",
    "method": "DELETE",
    "path": "/api/v1/admin/grid/queue/{executionId}",
    "domain": "admin-observability-grid",
    "purpose": "GridQueueAdminController.cancelQueuedExecution handler mapping.",
    "controllerId": "ctrl-grid-queue-admin-controller",
    "controllerClass": "GridQueueAdminController",
    "handlerMethod": "cancelQueuedExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridQueueAdminController.java", "lineRange": {
        "start": 17,
        "end": 44
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridQueueAdminController.java", "lineRange": {
        "start": 37,
        "end": 39
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridQueueAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "executionId"
    ]
  },
  {
    "id": "ep-gridworkeradmin-ge\\1-\\2orkers",
    "name": "GridWorkerAdmin.getWorkers",
    "method": "GET",
    "path": "/api/v1/admin/grid/workers",
    "domain": "admin-observability-grid",
    "purpose": "GridWorkerAdminController.getWorkers handler mapping.",
    "controllerId": "ctrl-grid-worker-admin-controller",
    "controllerClass": "GridWorkerAdminController",
    "handlerMethod": "getWorkers",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 24,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 36,
        "end": 39
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridWorkerAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GridWorkerSummaryDto>>",
      "location": "response-body"
    },
    "queryParams": [
      "includeTerminated"
    ]
  },
  {
    "id": "ep-gridworkeradmin-ge\\1-\\2orker",
    "name": "GridWorkerAdmin.getWorker",
    "method": "GET",
    "path": "/api/v1/admin/grid/workers/{workerId}",
    "domain": "admin-observability-grid",
    "purpose": "GridWorkerAdminController.getWorker handler mapping.",
    "controllerId": "ctrl-grid-worker-admin-controller",
    "controllerClass": "GridWorkerAdminController",
    "handlerMethod": "getWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 24,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 48,
        "end": 50
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridWorkerAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-gridworkeradmin-drai\\1-\\2orker",
    "name": "GridWorkerAdmin.drainWorker",
    "method": "POST",
    "path": "/api/v1/admin/grid/workers/{workerId}/drain",
    "domain": "admin-observability-grid",
    "purpose": "GridWorkerAdminController.drainWorker handler mapping.",
    "controllerId": "ctrl-grid-worker-admin-controller",
    "controllerClass": "GridWorkerAdminController",
    "handlerMethod": "drainWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 24,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 58,
        "end": 62
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridWorkerAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "java.util.Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-gridworkeradmin-resum\\1-\\2orker",
    "name": "GridWorkerAdmin.resumeWorker",
    "method": "POST",
    "path": "/api/v1/admin/grid/workers/{workerId}/resume",
    "domain": "admin-observability-grid",
    "purpose": "GridWorkerAdminController.resumeWorker handler mapping.",
    "controllerId": "ctrl-grid-worker-admin-controller",
    "controllerClass": "GridWorkerAdminController",
    "handlerMethod": "resumeWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 24,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 73,
        "end": 77
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridWorkerAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "java.util.Map<String, String>",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-gridworkeradmin-terminat\\1-\\2orker",
    "name": "GridWorkerAdmin.terminateWorker",
    "method": "POST",
    "path": "/api/v1/admin/grid/workers/{workerId}/terminate",
    "domain": "admin-observability-grid",
    "purpose": "GridWorkerAdminController.terminateWorker handler mapping.",
    "controllerId": "ctrl-grid-worker-admin-controller",
    "controllerClass": "GridWorkerAdminController",
    "handlerMethod": "terminateWorker",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 24,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/GridWorkerAdminController.java", "lineRange": {
        "start": 88,
        "end": 90
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf"
    ],
    "authorizationRule": "hasRole('ADMIN')",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/GridWorkerAdminControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<GridWorkerSummaryDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "workerId"
    ]
  },
  {
    "id": "ep-importedtrace-impor\\1-\\2race",
    "name": "ImportedTrace.importTrace",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/traces/imported",
    "domain": "suites-executions-artifacts",
    "purpose": "ImportedTraceController.importTrace handler mapping.",
    "controllerId": "ctrl-imported-trace-controller",
    "controllerClass": "ImportedTraceController",
    "handlerMethod": "importTrace",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 27,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 41,
        "end": 44
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "multipart/form-data",
      "location": "multipart"
    },
    "responseDto": {
      "name": "ResponseEntity<ImportedTraceDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "file"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-importedtrace-lis\\1-\\2races",
    "name": "ImportedTrace.listTraces",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/traces/imported",
    "domain": "suites-executions-artifacts",
    "purpose": "ImportedTraceController.listTraces handler mapping.",
    "controllerId": "ctrl-imported-trace-controller",
    "controllerClass": "ImportedTraceController",
    "handlerMethod": "listTraces",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 27,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 53,
        "end": 54
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ImportedTraceDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-importedtrace-ge\\1-\\2race",
    "name": "ImportedTrace.getTrace",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/traces/imported/{traceId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ImportedTraceController.getTrace handler mapping.",
    "controllerId": "ctrl-imported-trace-controller",
    "controllerClass": "ImportedTraceController",
    "handlerMethod": "getTrace",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 27,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 63,
        "end": 66
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ImportedTraceDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "traceId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-importedtrace-renam\\1-\\2race",
    "name": "ImportedTrace.renameTrace",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/traces/imported/{traceId}/rename",
    "domain": "suites-executions-artifacts",
    "purpose": "ImportedTraceController.renameTrace handler mapping.",
    "controllerId": "ctrl-imported-trace-controller",
    "controllerClass": "ImportedTraceController",
    "handlerMethod": "renameTrace",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 27,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 75,
        "end": 79
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "RenameTraceRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ImportedTraceDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "traceId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-importedtrace-ge\\1-\\2rac\\1-\\2ontent",
    "name": "ImportedTrace.getTraceContent",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/traces/imported/{traceId}/content",
    "domain": "suites-executions-artifacts",
    "purpose": "ImportedTraceController.getTraceContent handler mapping.",
    "controllerId": "ctrl-imported-trace-controller",
    "controllerClass": "ImportedTraceController",
    "handlerMethod": "getTraceContent",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 27,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 88,
        "end": 92
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "traceId"
    ],
    "queryParams": [
      "download"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-importedtrace-delet\\1-\\2race",
    "name": "ImportedTrace.deleteTrace",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/traces/imported/{traceId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ImportedTraceController.deleteTrace handler mapping.",
    "controllerId": "ctrl-imported-trace-controller",
    "controllerClass": "ImportedTraceController",
    "handlerMethod": "deleteTrace",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 27,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ImportedTraceController.java", "lineRange": {
        "start": 120,
        "end": 123
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ImportedTraceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "traceId"
    ],
    "projectPermission": "ARTIFACT_READ"
  },
  {
    "id": "ep-objectrepository-creat\\1-\\2bject",
    "name": "ObjectRepository.createObject",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/objects",
    "domain": "test-authoring-datasets",
    "purpose": "ObjectRepositoryController.createObject handler mapping.",
    "controllerId": "ctrl-object-repository-controller",
    "controllerClass": "ObjectRepositoryController",
    "handlerMethod": "createObject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 18,
        "end": 116
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 43,
        "end": 46
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateTestObjectRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestObjectResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "OBJECT_WRITE"
  },
  {
    "id": "ep-objectrepository-lis\\1-\\2bjects",
    "name": "ObjectRepository.listObjects",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/objects",
    "domain": "test-authoring-datasets",
    "purpose": "ObjectRepositoryController.listObjects handler mapping.",
    "controllerId": "ctrl-object-repository-controller",
    "controllerClass": "ObjectRepositoryController",
    "handlerMethod": "listObjects",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 18,
        "end": 116
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 57,
        "end": 60
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<TestObjectSummaryResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "category"
    ],
    "projectPermission": "OBJECT_READ"
  },
  {
    "id": "ep-objectrepository-ge\\1-\\2bject",
    "name": "ObjectRepository.getObject",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/objects/{objectId}",
    "domain": "test-authoring-datasets",
    "purpose": "ObjectRepositoryController.getObject handler mapping.",
    "controllerId": "ctrl-object-repository-controller",
    "controllerClass": "ObjectRepositoryController",
    "handlerMethod": "getObject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 18,
        "end": 116
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 71,
        "end": 74
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<TestObjectResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "objectId"
    ],
    "projectPermission": "OBJECT_READ"
  },
  {
    "id": "ep-objectrepository-updat\\1-\\2bject",
    "name": "ObjectRepository.updateObject",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/objects/{objectId}",
    "domain": "test-authoring-datasets",
    "purpose": "ObjectRepositoryController.updateObject handler mapping.",
    "controllerId": "ctrl-object-repository-controller",
    "controllerClass": "ObjectRepositoryController",
    "handlerMethod": "updateObject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 18,
        "end": 116
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 85,
        "end": 90
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateTestObjectRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestObjectResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "objectId"
    ],
    "projectPermission": "OBJECT_WRITE"
  },
  {
    "id": "ep-objectrepository-delet\\1-\\2bject",
    "name": "ObjectRepository.deleteObject",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/objects/{objectId}",
    "domain": "test-authoring-datasets",
    "purpose": "ObjectRepositoryController.deleteObject handler mapping.",
    "controllerId": "ctrl-object-repository-controller",
    "controllerClass": "ObjectRepositoryController",
    "handlerMethod": "deleteObject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 18,
        "end": 116
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ObjectRepositoryController.java", "lineRange": {
        "start": 103,
        "end": 107
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ObjectRepositoryControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "objectId"
    ],
    "projectPermission": "OBJECT_WRITE"
  },
  {
    "id": "ep-project-creat\\1-\\2roject",
    "name": "Project.createProject",
    "method": "POST",
    "path": "/api/v1/projects",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.createProject handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "createProject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 36,
        "end": 37
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateProjectRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectSummaryResponse>",
      "location": "response-body"
    },
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-impor\\1-\\2ro\\1-\\2it",
    "name": "Project.importFromGit",
    "method": "POST",
    "path": "/api/v1/projects/import/git",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.importFromGit handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "importFromGit",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 42,
        "end": 43
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "GitImportRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectSummaryResponse>",
      "location": "response-body"
    },
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-inspec\\1-\\2estination",
    "name": "Project.inspectDestination",
    "method": "POST",
    "path": "/api/v1/projects/import/inspect-destination",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.inspectDestination handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "inspectDestination",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 48,
        "end": 49
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "InspectDestinationRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<InspectDestinationResponse>",
      "location": "response-body"
    },
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-registe\\1-\\2xisting",
    "name": "Project.registerExisting",
    "method": "POST",
    "path": "/api/v1/projects/register-existing",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.registerExisting handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "registerExisting",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 54,
        "end": 55
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "RegisterExistingProjectRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectSummaryResponse>",
      "location": "response-body"
    },
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-impor\\1-\\2ro\\1-\\2ip",
    "name": "Project.importFromZip",
    "method": "POST",
    "path": "/api/v1/projects/import/zip",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.importFromZip handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "importFromZip",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 60,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "multipart/form-data",
      "location": "multipart"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectSummaryResponse>",
      "location": "response-body"
    },
    "queryParams": [
      "file",
      "name",
      "location"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-lis\\1-\\2rojects",
    "name": "Project.listProjects",
    "method": "GET",
    "path": "/api/v1/projects",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.listProjects handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "listProjects",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 69,
        "end": 70
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ProjectSummaryResponse>>",
      "location": "response-body"
    },
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-ge\\1-\\2roject",
    "name": "Project.getProject",
    "method": "GET",
    "path": "/api/v1/projects/{id}",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.getProject handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "getProject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 75,
        "end": 76
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ProjectDetailsResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-project-chec\\1-\\2eletion",
    "name": "Project.checkDeletion",
    "method": "GET",
    "path": "/api/v1/projects/{id}/deletion-check",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.checkDeletion handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "checkDeletion",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 82,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ProjectDeletionCheckResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ],
    "projectPermission": "PROJECT_DELETE"
  },
  {
    "id": "ep-project-delet\\1-\\2roject",
    "name": "Project.deleteProject",
    "method": "DELETE",
    "path": "/api/v1/projects/{id}",
    "domain": "projects-git-resources",
    "purpose": "ProjectController.deleteProject handler mapping.",
    "controllerId": "ctrl-project-controller",
    "controllerClass": "ProjectController",
    "handlerMethod": "deleteProject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 17,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectController.java", "lineRange": {
        "start": 89,
        "end": 93
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectControllerIntegrationTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "DeleteProjectRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "id"
    ],
    "queryParams": [
      "deleteFromDisk"
    ],
    "projectPermission": "PROJECT_DELETE"
  },
  {
    "id": "ep-projectgit-ini\\1-\\2it",
    "name": "ProjectGit.initGit",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/init",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.initGit handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "initGit",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 71,
        "end": 72
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<GitStatusResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2tatus",
    "name": "ProjectGit.getStatus",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/status",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getStatus handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getStatus",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 84,
        "end": 85
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<GitStatusResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2istory",
    "name": "ProjectGit.getHistory",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/history",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getHistory handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getHistory",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 95,
        "end": 98
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GitCommitSummaryResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "maxCount"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2evisions",
    "name": "ProjectGit.getRevisions",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/revisions",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getRevisions handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getRevisions",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 108,
        "end": 111
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<String>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "maxCount"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2ommi\\1-\\2etails",
    "name": "ProjectGit.getCommitDetails",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/commits/{sha}",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getCommitDetails handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getCommitDetails",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 124,
        "end": 127
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<GitCommitDetailResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sha"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-rever\\1-\\2ommit",
    "name": "ProjectGit.revertCommit",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/commits/{sha}/revert",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.revertCommit handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "revertCommit",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 137,
        "end": 141
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "GitRevertRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitCommitSummaryResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sha"
    ],
    "projectPermission": "GIT_DESTRUCTIVE"
  },
  {
    "id": "ep-projectgit-restor\\1-\\2\\1-\\2evision",
    "name": "ProjectGit.restoreToRevision",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/commits/{sha}/restore",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.restoreToRevision handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "restoreToRevision",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 152,
        "end": 156
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "GitRestoreRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitCommitSummaryResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sha"
    ],
    "projectPermission": "GIT_DESTRUCTIVE"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2iff",
    "name": "ProjectGit.getDiff",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/diff",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getDiff handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getDiff",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 167,
        "end": 171
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GitDiffEntryDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "oldSha",
      "newSha"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-lis\\1-\\2ranches",
    "name": "ProjectGit.listBranches",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/branches",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.listBranches handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "listBranches",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 187,
        "end": 188
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GitBranchDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-creat\\1-\\2ranch",
    "name": "ProjectGit.createBranch",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/branches",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.createBranch handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "createBranch",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 194,
        "end": 197
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateBranchRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitBranchDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-checkou\\1-\\2ranch",
    "name": "ProjectGit.checkoutBranch",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/branches/checkout",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.checkoutBranch handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "checkoutBranch",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 204,
        "end": 207
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CheckoutBranchRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitBranchDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-delet\\1-\\2ranch",
    "name": "ProjectGit.deleteBranch",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/git/branches/{branchName}",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.deleteBranch handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "deleteBranch",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 216,
        "end": 220
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "branchName"
    ],
    "queryParams": [
      "force"
    ],
    "projectPermission": "GIT_DESTRUCTIVE"
  },
  {
    "id": "ep-projectgit-lis\\1-\\2emotes",
    "name": "ProjectGit.listRemotes",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/remotes",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.listRemotes handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "listRemotes",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 231,
        "end": 232
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GitRemoteDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-ad\\1-\\2emote",
    "name": "ProjectGit.addRemote",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/remotes",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.addRemote handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "addRemote",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 238,
        "end": 241
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "AddRemoteRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitRemoteDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-remov\\1-\\2emote",
    "name": "ProjectGit.removeRemote",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/git/remotes/{name}",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.removeRemote handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "removeRemote",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 248,
        "end": 251
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "name"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2redentials",
    "name": "ProjectGit.getCredentials",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/credentials",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getCredentials handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getCredentials",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 262,
        "end": 263
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<GitCredentialsPreviewResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_CREDENTIAL_MANAGE"
  },
  {
    "id": "ep-projectgit-sav\\1-\\2redentials",
    "name": "ProjectGit.saveCredentials",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/credentials",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.saveCredentials handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "saveCredentials",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 269,
        "end": 272
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "SaveGitCredentialsRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitCredentialsPreviewResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_CREDENTIAL_MANAGE"
  },
  {
    "id": "ep-projectgit-delet\\1-\\2redentials",
    "name": "ProjectGit.deleteCredentials",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/git/credentials",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.deleteCredentials handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "deleteCredentials",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 278,
        "end": 279
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_CREDENTIAL_MANAGE"
  },
  {
    "id": "ep-projectgit-fetch",
    "name": "ProjectGit.fetch",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/fetch",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.fetch handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "fetch",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 290,
        "end": 293
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "GitSyncRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitPullResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-pull",
    "name": "ProjectGit.pull",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/pull",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.pull handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "pull",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 302,
        "end": 305
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "GitSyncRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitPullResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-push",
    "name": "ProjectGit.push",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/push",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.push handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "push",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 314,
        "end": 317
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "GitSyncRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<GitPushResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-ge\\1-\\2onflicts",
    "name": "ProjectGit.getConflicts",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/git/conflicts",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.getConflicts handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "getConflicts",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 330,
        "end": 331
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<GitConflictFileDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_READ"
  },
  {
    "id": "ep-projectgit-resolv\\1-\\2onflict",
    "name": "ProjectGit.resolveConflict",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/conflicts/resolve",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.resolveConflict handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "resolveConflict",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 337,
        "end": 340
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ResolveConflictRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectgit-abor\\1-\\2erge",
    "name": "ProjectGit.abortMerge",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/git/conflicts/abort",
    "domain": "projects-git-resources",
    "purpose": "ProjectGitController.abortMerge handler mapping.",
    "controllerId": "ctrl-project-git-controller",
    "controllerClass": "ProjectGitController",
    "handlerMethod": "abortMerge",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 26,
        "end": 354
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectGitController.java", "lineRange": {
        "start": 347,
        "end": 348
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "GIT_WRITE"
  },
  {
    "id": "ep-projectlog-execut\\1-\\2rojec\\1-\\2o\\1-\\2\\1-\\2uery",
    "name": "ProjectLog.executeProjectLogQlQuery",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/logs/query",
    "domain": "projects-git-resources",
    "purpose": "ProjectLogController.executeProjectLogQlQuery handler mapping.",
    "controllerId": "ctrl-project-log-controller",
    "controllerClass": "ProjectLogController",
    "handlerMethod": "executeProjectLogQlQuery",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectLogController.java", "lineRange": {
        "start": 20,
        "end": 59
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectLogController.java", "lineRange": {
        "start": 35,
        "end": 38
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "ProjectLogQlRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<String>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-projectmembership-lis\\1-\\2embers",
    "name": "ProjectMembership.listMembers",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/members",
    "domain": "projects-git-resources",
    "purpose": "ProjectMembershipController.listMembers handler mapping.",
    "controllerId": "ctrl-project-membership-controller",
    "controllerClass": "ProjectMembershipController",
    "handlerMethod": "listMembers",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 18,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 26,
        "end": 27
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<ProjectMemberResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-projectmembership-ad\\1-\\2ember",
    "name": "ProjectMembership.addMember",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/members",
    "domain": "projects-git-resources",
    "purpose": "ProjectMembershipController.addMember handler mapping.",
    "controllerId": "ctrl-project-membership-controller",
    "controllerClass": "ProjectMembershipController",
    "handlerMethod": "addMember",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 18,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 32,
        "end": 35
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "AddProjectMemberRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectMemberResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-projectmembership-updat\\1-\\2embe\\1-\\2ole",
    "name": "ProjectMembership.updateMemberRole",
    "method": "PATCH",
    "path": "/api/v1/projects/{projectId}/members/{membershipId}",
    "domain": "projects-git-resources",
    "purpose": "ProjectMembershipController.updateMemberRole handler mapping.",
    "controllerId": "ctrl-project-membership-controller",
    "controllerClass": "ProjectMembershipController",
    "handlerMethod": "updateMemberRole",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 18,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 40,
        "end": 44
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "UpdateProjectMemberRoleRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectMemberResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "membershipId"
    ]
  },
  {
    "id": "ep-projectmembership-remov\\1-\\2ember",
    "name": "ProjectMembership.removeMember",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/members/{membershipId}",
    "domain": "projects-git-resources",
    "purpose": "ProjectMembershipController.removeMember handler mapping.",
    "controllerId": "ctrl-project-membership-controller",
    "controllerClass": "ProjectMembershipController",
    "handlerMethod": "removeMember",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 18,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 49,
        "end": 52
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "membershipId"
    ]
  },
  {
    "id": "ep-projectmembership-transfe\\1-\\2wnership",
    "name": "ProjectMembership.transferOwnership",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/transfer-ownership",
    "domain": "projects-git-resources",
    "purpose": "ProjectMembershipController.transferOwnership handler mapping.",
    "controllerId": "ctrl-project-membership-controller",
    "controllerClass": "ProjectMembershipController",
    "handlerMethod": "transferOwnership",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 18,
        "end": 64
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectMembershipController.java", "lineRange": {
        "start": 57,
        "end": 60
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "TransferProjectOwnershipRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectMemberResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-projectresource-lis\\1-\\2esources",
    "name": "ProjectResource.listResources",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/resources",
    "domain": "projects-git-resources",
    "purpose": "ProjectResourceController.listResources handler mapping.",
    "controllerId": "ctrl-project-resource-controller",
    "controllerClass": "ProjectResourceController",
    "handlerMethod": "listResources",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 23,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 37,
        "end": 38
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectResourceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ProjectResourceDto>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-projectresource-uploa\\1-\\2esource",
    "name": "ProjectResource.uploadResource",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/resources",
    "domain": "projects-git-resources",
    "purpose": "ProjectResourceController.uploadResource handler mapping.",
    "controllerId": "ctrl-project-resource-controller",
    "controllerClass": "ProjectResourceController",
    "handlerMethod": "uploadResource",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 23,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 47,
        "end": 51
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectResourceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "multipart/form-data",
      "location": "multipart"
    },
    "responseDto": {
      "name": "ResponseEntity<ProjectResourceDto>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "file",
      "subpath"
    ],
    "projectPermission": "PROJECT_UPDATE"
  },
  {
    "id": "ep-projectresource-delet\\1-\\2esource",
    "name": "ProjectResource.deleteResource",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/resources",
    "domain": "projects-git-resources",
    "purpose": "ProjectResourceController.deleteResource handler mapping.",
    "controllerId": "ctrl-project-resource-controller",
    "controllerClass": "ProjectResourceController",
    "handlerMethod": "deleteResource",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 23,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 60,
        "end": 63
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectResourceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "path"
    ],
    "projectPermission": "PROJECT_UPDATE"
  },
  {
    "id": "ep-projectresource-downloa\\1-\\2esource",
    "name": "ProjectResource.downloadResource",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/resources/download",
    "domain": "projects-git-resources",
    "purpose": "ProjectResourceController.downloadResource handler mapping.",
    "controllerId": "ctrl-project-resource-controller",
    "controllerClass": "ProjectResourceController",
    "handlerMethod": "downloadResource",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 23,
        "end": 84
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ProjectResourceController.java", "lineRange": {
        "start": 72,
        "end": 75
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ProjectResourceControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "path"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-schedule-lis\\1-\\2chedules",
    "name": "Schedule.listSchedules",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/schedules",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.listSchedules handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "listSchedules",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 25,
        "end": 28
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<ScheduleResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "suiteId"
    ]
  },
  {
    "id": "ep-schedule-ge\\1-\\2chedule",
    "name": "Schedule.getSchedule",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/schedules/{scheduleId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.getSchedule handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "getSchedule",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 35,
        "end": 38
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ScheduleResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "scheduleId"
    ]
  },
  {
    "id": "ep-schedule-creat\\1-\\2chedule",
    "name": "Schedule.createSchedule",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/schedules",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.createSchedule handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "createSchedule",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 42,
        "end": 45
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateScheduleRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ScheduleResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-schedule-updat\\1-\\2chedule",
    "name": "Schedule.updateSchedule",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/schedules/{scheduleId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.updateSchedule handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "updateSchedule",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 50,
        "end": 54
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateScheduleRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ScheduleResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "scheduleId"
    ]
  },
  {
    "id": "ep-schedule-toggl\\1-\\2chedule",
    "name": "Schedule.toggleSchedule",
    "method": "PATCH",
    "path": "/api/v1/projects/{projectId}/schedules/{scheduleId}/toggle",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.toggleSchedule handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "toggleSchedule",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 58,
        "end": 62
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ScheduleResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "scheduleId"
    ],
    "queryParams": [
      "enabled"
    ]
  },
  {
    "id": "ep-schedule-delet\\1-\\2chedule",
    "name": "Schedule.deleteSchedule",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/schedules/{scheduleId}",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.deleteSchedule handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "deleteSchedule",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 66,
        "end": 69
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "scheduleId"
    ]
  },
  {
    "id": "ep-schedule-trigge\\1-\\2chedul\\1-\\2ow",
    "name": "Schedule.triggerScheduleNow",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/schedules/{scheduleId}/trigger",
    "domain": "suites-executions-artifacts",
    "purpose": "ScheduleController.triggerScheduleNow handler mapping.",
    "controllerId": "ctrl-schedule-controller",
    "controllerClass": "ScheduleController",
    "handlerMethod": "triggerScheduleNow",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 17,
        "end": 83
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ScheduleController.java", "lineRange": {
        "start": 74,
        "end": 77
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/ScheduleControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<ScheduleResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "scheduleId"
    ]
  },
  {
    "id": "ep-serviceaccount-lis\\1-\\2ervic\\1-\\2ccounts",
    "name": "ServiceAccount.listServiceAccounts",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/service-accounts",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.listServiceAccounts handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "listServiceAccounts",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 50,
        "end": 51
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<ServiceAccountResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-serviceaccount-creat\\1-\\2ervic\\1-\\2ccount",
    "name": "ServiceAccount.createServiceAccount",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/service-accounts",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.createServiceAccount handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "createServiceAccount",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 57,
        "end": 60
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "CreateServiceAccountRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ServiceAccountResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-serviceaccount-ge\\1-\\2ervic\\1-\\2ccount",
    "name": "ServiceAccount.getServiceAccount",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.getServiceAccount handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "getServiceAccount",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 66,
        "end": 69
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<ServiceAccountResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId"
    ],
    "projectPermission": "PROJECT_READ"
  },
  {
    "id": "ep-serviceaccount-updat\\1-\\2ervic\\1-\\2ccount",
    "name": "ServiceAccount.updateServiceAccount",
    "method": "PATCH",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.updateServiceAccount handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "updateServiceAccount",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 75,
        "end": 79
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "UpdateServiceAccountRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ServiceAccountResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId"
    ]
  },
  {
    "id": "ep-serviceaccount-delet\\1-\\2ervic\\1-\\2ccount",
    "name": "ServiceAccount.deleteServiceAccount",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.deleteServiceAccount handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "deleteServiceAccount",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 85,
        "end": 88
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId"
    ]
  },
  {
    "id": "ep-serviceaccount-lis\\1-\\2okens",
    "name": "ServiceAccount.listTokens",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}/tokens",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.listTokens handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "listTokens",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 94,
        "end": 97
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<List<ApiTokenSummaryResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId"
    ]
  },
  {
    "id": "ep-serviceaccount-creat\\1-\\2oken",
    "name": "ServiceAccount.createToken",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}/tokens",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.createToken handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "createToken",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 103,
        "end": 107
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "CreateApiTokenRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<CreateApiTokenResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId"
    ]
  },
  {
    "id": "ep-serviceaccount-rotat\\1-\\2oken",
    "name": "ServiceAccount.rotateToken",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}/tokens/{tokenId}/rotate",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.rotateToken handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "rotateToken",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 113,
        "end": 118
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "requestDto": {
      "name": "RotateApiTokenRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<CreateApiTokenResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId",
      "tokenId"
    ]
  },
  {
    "id": "ep-serviceaccount-revok\\1-\\2oken",
    "name": "ServiceAccount.revokeToken",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/service-accounts/{saId}/tokens/{tokenId}",
    "domain": "auth-tokens-workspace",
    "purpose": "ServiceAccountController.revokeToken handler mapping.",
    "controllerId": "ctrl-service-account-controller",
    "controllerClass": "ServiceAccountController",
    "handlerMethod": "revokeToken",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 26,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/ServiceAccountController.java", "lineRange": {
        "start": 124,
        "end": 128
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "saId",
      "tokenId"
    ]
  },
  {
    "id": "ep-testcase-creat\\1-\\2es\\1-\\2ase",
    "name": "TestCase.createTestCase",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/test-cases",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.createTestCase handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "createTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 56,
        "end": 59
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateTestCaseRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestCaseResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-testcase-lis\\1-\\2es\\1-\\2ases",
    "name": "TestCase.listTestCases",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/test-cases",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.listTestCases handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "listTestCases",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 73,
        "end": 77
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<TestCaseSummaryResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "queryParams": [
      "tag",
      "search"
    ],
    "projectPermission": "TEST_CASE_READ"
  },
  {
    "id": "ep-testcase-ge\\1-\\2es\\1-\\2ase",
    "name": "TestCase.getTestCase",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/test-cases/{testCaseId}",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.getTestCase handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "getTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 91,
        "end": 94
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<TestCaseResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "projectPermission": "TEST_CASE_READ"
  },
  {
    "id": "ep-testcase-updat\\1-\\2es\\1-\\2ase",
    "name": "TestCase.updateTestCase",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/test-cases/{testCaseId}",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.updateTestCase handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "updateTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 108,
        "end": 113
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateTestCaseRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestCaseResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-testcase-delet\\1-\\2es\\1-\\2ase",
    "name": "TestCase.deleteTestCase",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/test-cases/{testCaseId}",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.deleteTestCase handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "deleteTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 129,
        "end": 133
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-testcase-duplicat\\1-\\2es\\1-\\2ase",
    "name": "TestCase.duplicateTestCase",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/test-cases/{testCaseId}/duplicate",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.duplicateTestCase handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "duplicateTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 146,
        "end": 150
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "DuplicateTestCaseRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestCaseResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-testcase-validat\\1-\\2es\\1-\\2ase",
    "name": "TestCase.validateTestCase",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/test-cases/{testCaseId}/validate",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.validateTestCase handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "validateTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 164,
        "end": 167
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<TestCaseValidationResult>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "testCaseId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-testcase-validat\\1-\\2raft",
    "name": "TestCase.validateDraft",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/test-cases/validate-draft",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.validateDraft handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "validateDraft",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 176,
        "end": 179
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateTestCaseRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestCaseValidationResult>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-testcase-impor\\1-\\2ecording",
    "name": "TestCase.importRecording",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/test-cases/import-recording",
    "domain": "test-authoring-datasets",
    "purpose": "TestCaseController.importRecording handler mapping.",
    "controllerId": "ctrl-test-case-controller",
    "controllerClass": "TestCaseController",
    "handlerMethod": "importRecording",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 25,
        "end": 208
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestCaseController.java", "lineRange": {
        "start": 188,
        "end": 191
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestCaseControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ImportRecordedTestCaseRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ImportRecordedTestCaseResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ]
  },
  {
    "id": "ep-testsuite-creat\\1-\\2es\\1-\\2uite",
    "name": "TestSuite.createTestSuite",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/suites",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.createTestSuite handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "createTestSuite",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 76,
        "end": 79
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "CreateTestSuiteRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestSuiteResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "TEST_SUITE_WRITE"
  },
  {
    "id": "ep-testsuite-lis\\1-\\2es\\1-\\2uites",
    "name": "TestSuite.listTestSuites",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suites",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.listTestSuites handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "listTestSuites",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 93,
        "end": 95
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<TestSuiteResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "TEST_SUITE_READ"
  },
  {
    "id": "ep-testsuite-ge\\1-\\2es\\1-\\2uite",
    "name": "TestSuite.getTestSuite",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.getTestSuite handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "getTestSuite",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 109,
        "end": 112
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<TestSuiteResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_SUITE_READ"
  },
  {
    "id": "ep-testsuite-updat\\1-\\2es\\1-\\2uite",
    "name": "TestSuite.updateTestSuite",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.updateTestSuite handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "updateTestSuite",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 126,
        "end": 131
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateTestSuiteRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestSuiteResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_SUITE_WRITE"
  },
  {
    "id": "ep-testsuite-delet\\1-\\2es\\1-\\2uite",
    "name": "TestSuite.deleteTestSuite",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.deleteTestSuite handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "deleteTestSuite",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 147,
        "end": 151
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_SUITE_WRITE"
  },
  {
    "id": "ep-testsuite-duplicat\\1-\\2es\\1-\\2uite",
    "name": "TestSuite.duplicateTestSuite",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/duplicate",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.duplicateTestSuite handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "duplicateTestSuite",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 164,
        "end": 167
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<TestSuiteResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_SUITE_WRITE"
  },
  {
    "id": "ep-testsuite-reorde\\1-\\2es\\1-\\2ases",
    "name": "TestSuite.reorderTestCases",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/reorder",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.reorderTestCases handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "reorderTestCases",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 181,
        "end": 186
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ReorderTestCasesRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestSuiteResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_SUITE_WRITE"
  },
  {
    "id": "ep-testsuite-validat\\1-\\2uite",
    "name": "TestSuite.validateSuite",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/validate",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.validateSuite handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "validateSuite",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 203,
        "end": 206
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<SuiteValidationResult>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_SUITE_WRITE"
  },
  {
    "id": "ep-testsuite-star\\1-\\2uit\\1-\\2xecution",
    "name": "TestSuite.startSuiteExecution",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/execute",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.startSuiteExecution handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "startSuiteExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 215,
        "end": 219
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "StartSuiteExecutionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<SuiteExecutionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-testsuite-ge\\1-\\2uit\\1-\\2xecution",
    "name": "TestSuite.getSuiteExecution",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.getSuiteExecution handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "getSuiteExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 228,
        "end": 232
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/suite-executions/{executionId}"
    ],
    "overloadedMappingNote": "Single Java handler exposes 2 method/path combinations.",
    "responseDto": {
      "name": "ResponseEntity<SuiteExecutionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-testsuite-cance\\1-\\2uit\\1-\\2xecution",
    "name": "TestSuite.cancelSuiteExecution",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/cancel",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.cancelSuiteExecution handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "cancelSuiteExecution",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 242,
        "end": 247
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/suite-executions/{executionId}/cancel"
    ],
    "overloadedMappingNote": "Single Java handler exposes 2 method/path combinations.",
    "requestDto": {
      "name": "com.openautomate.dto.execution.CancelExecutionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<SuiteExecutionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId",
      "executionId"
    ],
    "projectPermission": "TEST_EXECUTE"
  },
  {
    "id": "ep-testsuite-lis\\1-\\2uit\\1-\\2xecutions",
    "name": "TestSuite.listSuiteExecutions",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/executions",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.listSuiteExecutions handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "listSuiteExecutions",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 263,
        "end": 266
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<SuiteExecutionResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-testsuite-lis\\1-\\2l\\1-\\2rojec\\1-\\2uit\\1-\\2xecutions",
    "name": "TestSuite.listAllProjectSuiteExecutions",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suite-executions",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.listAllProjectSuiteExecutions handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "listAllProjectSuiteExecutions",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 275,
        "end": 277
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<List<SuiteExecutionResponse>>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-testsuite-ge\\1-\\2uit\\1-\\2so\\1-\\2eport",
    "name": "TestSuite.getSuiteJsonReport",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.json",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.getSuiteJsonReport handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "getSuiteJsonReport",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 286,
        "end": 295
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/suite-executions/{executionId}/report.json",
      "/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report/json",
      "/api/v1/projects/{projectId}/suite-executions/{executionId}/report/json"
    ],
    "overloadedMappingNote": "Single Java handler exposes 4 method/path combinations.",
    "responseDto": {
      "name": "ResponseEntity<org.springframework.core.io.Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-testsuite-ge\\1-\\2uit\\1-\\2tm\\1-\\2eport",
    "name": "TestSuite.getSuiteHtmlReport",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report.html",
    "domain": "suites-executions-artifacts",
    "purpose": "TestSuiteController.getSuiteHtmlReport handler mapping.",
    "controllerId": "ctrl-test-suite-controller",
    "controllerClass": "TestSuiteController",
    "handlerMethod": "getSuiteHtmlReport",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 24,
        "end": 326
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/TestSuiteController.java", "lineRange": {
        "start": 308,
        "end": 317
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/TestSuiteControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "aliasPaths": [
      "/api/v1/projects/{projectId}/suite-executions/{executionId}/report.html",
      "/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/report/html",
      "/api/v1/projects/{projectId}/suite-executions/{executionId}/report/html"
    ],
    "overloadedMappingNote": "Single Java handler exposes 4 method/path combinations.",
    "responseDto": {
      "name": "ResponseEntity<org.springframework.core.io.Resource>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "suiteId",
      "executionId"
    ],
    "projectPermission": "EXECUTION_READ"
  },
  {
    "id": "ep-webrecorder-star\\1-\\2ession",
    "name": "WebRecorder.startSession",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.startSession handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "startSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 29,
        "end": 32
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "StartRecorderSessionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-ge\\1-\\2ession",
    "name": "WebRecorder.getSession",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.getSession handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "getSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 38,
        "end": 41
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-receiv\\1-\\2rowse\\1-\\2vent",
    "name": "WebRecorder.receiveBrowserEvent",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/events",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.receiveBrowserEvent handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "receiveBrowserEvent",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 47,
        "end": 51
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "String",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-navigate",
    "name": "WebRecorder.navigate",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/navigate",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.navigate handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "navigate",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 57,
        "end": 61
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "NavigateRecorderSessionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-paus\\1-\\2ecording",
    "name": "WebRecorder.pauseRecording",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/pause",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.pauseRecording handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "pauseRecording",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 67,
        "end": 70
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-resum\\1-\\2ecording",
    "name": "WebRecorder.resumeRecording",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/resume",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.resumeRecording handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "resumeRecording",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 76,
        "end": 79
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-sto\\1-\\2ecording",
    "name": "WebRecorder.stopRecording",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/stop",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.stopRecording handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "stopRecording",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 85,
        "end": 88
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-ad\\1-\\2ssertion",
    "name": "WebRecorder.addAssertion",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/assertions",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.addAssertion handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "addAssertion",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 94,
        "end": 98
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "AddRecorderAssertionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-updat\\1-\\2teps",
    "name": "WebRecorder.updateSteps",
    "method": "PUT",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/steps",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.updateSteps handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "updateSteps",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 104,
        "end": 108
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "UpdateRecordedStepsRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebRecorderSessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webrecorder-sav\\1-\\2\\1-\\2es\\1-\\2ase",
    "name": "WebRecorder.saveAsTestCase",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/save-test-case",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.saveAsTestCase handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "saveAsTestCase",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 114,
        "end": 118
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "SaveRecordedTestCaseRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestCaseResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "TEST_CASE_WRITE"
  },
  {
    "id": "ep-webrecorder-discar\\1-\\2ession",
    "name": "WebRecorder.discardSession",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/recorder/sessions/{sessionId}",
    "domain": "test-authoring-datasets",
    "purpose": "WebRecorderController.discardSession handler mapping.",
    "controllerId": "ctrl-web-recorder-controller",
    "controllerClass": "WebRecorderController",
    "handlerMethod": "discardSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 17,
        "end": 132
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebRecorderController.java", "lineRange": {
        "start": 124,
        "end": 127
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebRecorderControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<Void>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "RECORDER_USE"
  },
  {
    "id": "ep-webspy-star\\1-\\2ession",
    "name": "WebSpy.startSession",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/spy/sessions",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.startSession handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "startSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 29,
        "end": 32
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "StartWebSpySessionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebSpySessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-webspy-ge\\1-\\2ession",
    "name": "WebSpy.getSession",
    "method": "GET",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.getSession handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "getSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 38,
        "end": 41
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "ResponseEntity<WebSpySessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-webspy-navigate",
    "name": "WebSpy.navigate",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}/navigate",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.navigate handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "navigate",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 47,
        "end": 51
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "NavigateSessionRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebSpySessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-webspy-toggl\\1-\\2nspec\\1-\\2ode",
    "name": "WebSpy.toggleInspectMode",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}/inspect-mode",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.toggleInspectMode handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "toggleInspectMode",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 57,
        "end": 61
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ToggleInspectModeRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebSpySessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-webspy-selec\\1-\\2lement",
    "name": "WebSpy.selectElement",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}/select-element",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.selectElement handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "selectElement",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 67,
        "end": 71
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "SelectElementRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<WebSpySessionResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-webspy-validat\\1-\\2ocator",
    "name": "WebSpy.validateLocator",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}/validate-locator",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.validateLocator handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "validateLocator",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 77,
        "end": 81
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "ValidateLocatorRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<ValidateLocatorResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-webspy-sav\\1-\\2bject",
    "name": "WebSpy.saveObject",
    "method": "POST",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}/save-object",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.saveObject handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "saveObject",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 87,
        "end": 91
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "requestDto": {
      "name": "SaveInspectedObjectRequest",
      "location": "request-body"
    },
    "responseDto": {
      "name": "ResponseEntity<TestObjectResponse>",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "OBJECT_WRITE"
  },
  {
    "id": "ep-webspy-clos\\1-\\2ession",
    "name": "WebSpy.closeSession",
    "method": "DELETE",
    "path": "/api/v1/projects/{projectId}/spy/sessions/{sessionId}",
    "domain": "test-authoring-datasets",
    "purpose": "WebSpyController.closeSession handler mapping.",
    "controllerId": "ctrl-web-spy-controller",
    "controllerClass": "WebSpyController",
    "handlerMethod": "closeSession",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 17,
        "end": 105
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WebSpyController.java", "lineRange": {
        "start": 97,
        "end": 101
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": [
        { "path": "backend/src/test/java/com/openautomate/controller/WebSpyControllerTest.java", "lineRange": {
            "start": 1,
            "end": 60
          }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "test" }
      ]
    },
    "verificationStatus": "verified",
    "responseDto": {
      "name": "void",
      "location": "response-body"
    },
    "pathVariables": [
      "projectId",
      "sessionId"
    ],
    "projectPermission": "SPY_USE"
  },
  {
    "id": "ep-workspace-ge\\1-\\2efaul\\1-\\2ocation",
    "name": "Workspace.getDefaultLocation",
    "method": "GET",
    "path": "/api/v1/workspace/default-location",
    "domain": "auth-tokens-workspace",
    "purpose": "WorkspaceController.getDefaultLocation handler mapping.",
    "controllerId": "ctrl-workspace-controller",
    "controllerClass": "WorkspaceController",
    "handlerMethod": "getDefaultLocation",
    "controllerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WorkspaceController.java", "lineRange": {
        "start": 12,
        "end": 28
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "handlerSourceRef": { "path": "backend/src/main/java/com/openautomate/controller/WorkspaceController.java", "lineRange": {
        "start": 20,
        "end": 21
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "controller" },
    "authMechanisms": [
      "session-csrf",
      "pat-token",
      "service-account-token"
    ],
    "authorizationRule": "Authenticated user",
    "errorStatuses": [
      400,
      401,
      403,
      404,
      500
    ],
    "traceability": {
      "frontendMethods": [],
      "serviceRefs": [],
      "repositoryRefs": [],
      "databaseTables": [],
      "testRefs": []
    },
    "verificationStatus": "partially-verified",
    "responseDto": {
      "name": "ResponseEntity<WorkspaceConfigResponse>",
      "location": "response-body"
    }
  }
] as const;

export const FRONTEND_API_MODULES: readonly FrontendApiModuleSummary[] = [
  {
    "id": "fe-api-client",
    "filePath": "frontend/src/api/client.ts",
    "functionCount": 179,
    "asyncCount": 168,
    "syncUrlBuilderCount": 11,
    "transport": "REST (fetch)",
    "csrfHeaderInjection": true,
    "sourceRef": { "path": "frontend/src/api/client.ts", "lineRange": {
        "start": 113,
        "end": 2168
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "component" }
  },
  {
    "id": "fe-api-admin-dlq",
    "filePath": "frontend/src/api/adminDlq.ts",
    "functionCount": 4,
    "transport": "REST (fetch)",
    "csrfHeaderInjection": true,
    "sourceRef": { "path": "frontend/src/api/adminDlq.ts", "lineRange": {
        "start": 1,
        "end": 73
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "component" }
  },
  {
    "id": "fe-api-admin-incidents",
    "filePath": "frontend/src/api/adminIncidents.ts",
    "functionCount": 5,
    "transport": "REST (fetch)",
    "csrfHeaderInjection": true,
    "sourceRef": { "path": "frontend/src/api/adminIncidents.ts", "lineRange": {
        "start": 1,
        "end": 85
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "component" }
  },
  {
    "id": "fe-api-admin-logs",
    "filePath": "frontend/src/api/adminLogs.ts",
    "functionCount": 5,
    "transport": "SSE (EventSource)",
    "csrfHeaderInjection": true,
    "sourceRef": { "path": "frontend/src/api/adminLogs.ts", "lineRange": {
        "start": 1,
        "end": 89
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "component" }
  },
  {
    "id": "fe-api-grid-admin",
    "filePath": "frontend/src/api/gridAdmin.ts",
    "functionCount": 7,
    "transport": "REST (fetch)",
    "csrfHeaderInjection": true,
    "sourceRef": { "path": "frontend/src/api/gridAdmin.ts", "lineRange": {
        "start": 1,
        "end": 111
      }, "commitSha": "f2065a6e2a4119fdc85e46c37deca0b03d5ef075", "referenceType": "component" }
  },
  {
    "id": "fe-api-healing",
    "filePath": "frontend/src/api/healing.ts",
    "functionCount": 6,
    "transport": "REST (fetch)",
    "csrfHeaderInjection": true,
    "sourceRef": { "path": "frontend/src/api/healing.ts", "lineRange": {
        "start": 1,
        "end": 120
      }, "commitSha": "705f834a", "referenceType": "component" }
  }
] as const;
