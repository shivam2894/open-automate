import http from 'k6/http';
import { check } from 'k6';
import { CONFIG } from './config.js';

/**
 * Perform CSRF extraction and Session Login on OpenAutomate Control Plane.
 * Returns an object with request headers (containing X-XSRF-TOKEN and Cookie)
 * suitable for subsequent authenticated requests.
 */
export function authenticate() {
  const params = {
    insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
    headers: {
      'Accept': 'application/json',
      'User-Agent': 'OpenAutomate-k6-LoadGenerator/1.0',
    },
  };

  // 1. Fetch CSRF token
  const csrfRes = http.get(`${CONFIG.baseUrl}/api/v1/auth/csrf`, params);
  const csrfOk = check(csrfRes, {
    'CSRF endpoint returns 200': (r) => r.status === 200,
  });

  if (!csrfOk) {
    throw new Error(`Failed to fetch CSRF token: status ${csrfRes.status} body: ${csrfRes.body}`);
  }

  const csrfData = csrfRes.json();
  const csrfToken = csrfData.token;
  const xsrfCookie = csrfRes.cookies['XSRF-TOKEN'] ? csrfRes.cookies['XSRF-TOKEN'][0].value : csrfToken;

  // 2. Perform DevAdmin Login
  if (!CONFIG.devAdminPassword && !CONFIG.apiToken) {
    throw new Error('OPENAUTOMATE_DEVADMIN_PASSWORD or OPENAUTOMATE_API_TOKEN must be provided in environment.');
  }

  const loginPayload = JSON.stringify({
    email: CONFIG.devAdminEmail,
    password: CONFIG.devAdminPassword,
  });

  const loginParams = {
    insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
    headers: {
      'Content-Type': 'application/json',
      'Accept': 'application/json',
      'X-XSRF-TOKEN': xsrfCookie,
      'User-Agent': 'OpenAutomate-k6-LoadGenerator/1.0',
    },
    cookies: {
      'XSRF-TOKEN': xsrfCookie,
    },
  };

  const loginRes = http.post(`${CONFIG.baseUrl}/api/v1/auth/login`, loginPayload, loginParams);
  const loginOk = check(loginRes, {
    'Login returns 200': (r) => r.status === 200,
  });

  if (!loginOk) {
    throw new Error(`Failed to authenticate DevAdmin: status ${loginRes.status} body: ${loginRes.body}`);
  }

  const jsessionId = loginRes.cookies['JSESSIONID'] ? loginRes.cookies['JSESSIONID'][0].value : '';

  return {
    csrfToken: xsrfCookie,
    jsessionId: jsessionId,
    headers: {
      'Accept': 'application/json',
      'Content-Type': 'application/json',
      'X-XSRF-TOKEN': xsrfCookie,
      'Cookie': `XSRF-TOKEN=${xsrfCookie}; JSESSIONID=${jsessionId}`,
      'User-Agent': 'OpenAutomate-k6-LoadGenerator/1.0',
    },
  };
}
