export const CONFIG = {
  baseUrl: __ENV.OPENAUTOMATE_BASE_URL || 'https://egov-oam.pune.cdac.in',
  devAdminEmail: __ENV.OPENAUTOMATE_DEVADMIN_EMAIL || 'openautomate_devadmin@cdac.in',
  devAdminPassword: __ENV.OPENAUTOMATE_DEVADMIN_PASSWORD || '',
  apiToken: __ENV.OPENAUTOMATE_API_TOKEN || '',
  // Deployed Phase 11 Verified Project & Test Case UUIDs
  projectId: __ENV.OPENAUTOMATE_PROJECT_ID || '74c0978c-12ab-403f-85f1-e30978540212',
  testCaseId: __ENV.OPENAUTOMATE_TEST_CASE_ID || '95426224-cd93-48f3-8132-0a767f578682',
  suiteId: __ENV.OPENAUTOMATE_SUITE_ID || 'suite-6c763fa5-b93',
  // Active execution ID for STOMP live progress streaming (/topic/executions/{executionId})
  executionId: __ENV.OPENAUTOMATE_EXECUTION_ID || 'canary-execution-id',
  // Strict TLS verification: false if explicitly requested via OPENAUTOMATE_INSECURE_TLS=true
  insecureSkipTLSVerify: __ENV.OPENAUTOMATE_INSECURE_TLS === 'true' ? true : false,
};
