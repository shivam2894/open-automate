import http from 'k6/http';
import { check, sleep } from 'k6';
import { CONFIG } from './common/config.js';
import { authenticate } from './common/auth.js';

export const options = {
  scenarios: {
    dispatch_burst: {
      executor: 'shared-iterations',
      vus: 10,
      iterations: 50, // 50 total dispatches across 10 VUs
      maxDuration: '5m',
    },
  },
  thresholds: {
    'http_req_failed': ['rate<0.02'], // < 2% dispatch errors
    'http_req_duration': ['p(95)<500'],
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
  const testCaseId = CONFIG.testCaseId;

  // Dispatch asynchronous test case execution to the worker grid
  const dispatchUrl = `${baseUrl}/api/v1/projects/${projectId}/test-cases/${testCaseId}/executions?sync=false`;
  const dispatchPayload = JSON.stringify({
    browser: 'CHROMIUM',
    headless: true,
  });

  const dispatchRes = http.post(dispatchUrl, dispatchPayload, {
    headers: authHeaders,
    insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
    tags: { name: 'DispatchExecution' },
  });

  const dispatchOk = check(dispatchRes, {
    'dispatch accepted (200 or 201)': (r) => r.status === 200 || r.status === 201,
    'execution record created': (r) => r.body.includes('executionId') || r.body.includes('id'),
  });

  if (dispatchOk) {
    let executionId = null;
    try {
      const respJson = dispatchRes.json();
      executionId = respJson.executionId || respJson.id;
    } catch (e) {
      // Ignored if non-json
    }

    if (executionId) {
      // Poll execution status until terminal (up to 30s)
      let terminal = false;
      let attempts = 0;
      while (!terminal && attempts < 15) {
        sleep(2);
        attempts++;
        const pollUrl = `${baseUrl}/api/v1/projects/${projectId}/executions/${executionId}`;
        const pollRes = http.get(pollUrl, {
          headers: authHeaders,
          insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
          tags: { name: 'PollExecution' },
        });

        if (pollRes.status === 200) {
          try {
            const body = pollRes.json();
            const status = body.status;
            if (status === 'PASSED' || status === 'FAILED' || status === 'ERROR' || status === 'CANCELLED') {
              terminal = true;
              check(pollRes, {
                'execution reaches terminal state': () => true,
              });
            }
          } catch (e) {}
        }
      }
    }
  }

  sleep(1);
}
