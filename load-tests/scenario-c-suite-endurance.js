import http from 'k6/http';
import { check, sleep } from 'k6';
import { CONFIG } from './common/config.js';
import { authenticate } from './common/auth.js';

export const options = {
  scenarios: {
    suite_endurance: {
      executor: 'constant-vus',
      vus: 2, // 2 concurrent suite runs (matching available 6 browser worker slots)
      duration: '10m',
    },
  },
  thresholds: {
    'http_req_failed': ['rate<0.05'], // < 5% failure threshold
    'http_req_duration': ['p(95)<1000'],
  },
  insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
};

export function setup() {
  const session = authenticate();
  return { session };
}

export default function (data) {
  const authHeaders = data.session.headers;
  const baseUrl = CONFIG.baseUrl;
  const projectId = CONFIG.projectId;
  const suiteId = CONFIG.suiteId;

  // Trigger test suite execution
  const suiteUrl = `${baseUrl}/api/v1/projects/${projectId}/suites/${suiteId}/execute`;
  const suitePayload = JSON.stringify({
    headless: true,
    parallelWorkers: 2,
    browser: 'CHROMIUM',
    timeoutMs: 30000,
  });

  const suiteRes = http.post(suiteUrl, suitePayload, {
    headers: authHeaders,
    insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
    tags: { name: 'ExecuteTestSuite' },
  });

  check(suiteRes, {
    'suite execution accepted (200 OK)': (r) => r.status === 200,
    'suite execution ID returned': (r) => r.body.includes('executionId') || r.body.includes('id'),
  });

  // Pacing interval between suite triggers
  sleep(15);
}
