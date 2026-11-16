import http from 'k6/http';
import { check, sleep, group } from 'k6';
import { CONFIG } from './common/config.js';
import { authenticate } from './common/auth.js';

export const options = {
  stages: [
    { duration: '2m', target: 25 },   // Warm-up to 25 VUs
    { duration: '3m', target: 100 },  // Ramp-up to 100 VUs
    { duration: '10m', target: 100 }, // Sustained plateau at 100 VUs
    { duration: '1m', target: 0 },    // Cool-down
  ],
  thresholds: {
    'http_req_failed': ['rate<0.001'], // < 0.1% error rate (target: >= 99.9% success)
    'http_req_duration': ['p(95)<150', 'p(99)<400'], // 95% of requests < 150ms
  },
  insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
};

export function setup() {
  // Authenticate during setup phase to acquire reusable session credentials
  const session = authenticate();
  return { session };
}

export default function (data) {
  const authHeaders = data.session.headers;
  const baseUrl = CONFIG.baseUrl;

  group('Public Endpoints', () => {
    // 1. Ingress health check
    const healthzRes = http.get(`${baseUrl}/healthz`, {
      insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
      tags: { name: 'Healthz' },
    });
    check(healthzRes, {
      'healthz status is 200': (r) => r.status === 200,
    });

    // 2. Actuator health bridge
    const actuatorRes = http.get(`${baseUrl}/actuator/health`, {
      insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
      tags: { name: 'ActuatorHealth' },
    });
    check(actuatorRes, {
      'actuator status is 200': (r) => r.status === 200,
      'actuator is UP': (r) => r.body.includes('UP'),
    });
  });

  group('Authenticated API Endpoints', () => {
    // 3. Project catalog query
    const projectsRes = http.get(`${baseUrl}/api/v1/projects`, {
      headers: authHeaders,
      insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
      tags: { name: 'ListProjects' },
    });
    check(projectsRes, {
      'projects query status is 200': (r) => r.status === 200,
    });

    // 4. Admin workers fleet query
    const workersRes = http.get(`${baseUrl}/api/v1/admin/workers`, {
      headers: authHeaders,
      insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
      tags: { name: 'ListWorkers' },
    });
    check(workersRes, {
      'workers query status is 200': (r) => r.status === 200,
    });
  });

  sleep(0.5); // 500ms pacing between iterations per VU
}
