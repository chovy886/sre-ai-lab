import http from 'k6/http';

export const DEFAULT_DURATION = '10m';
export const MAX_VUS = 2;

export class FlowError extends Error {
  constructor(stage, status, code) {
    super(`${stage}: status=${status} code=${code}`);
    this.name = 'FlowError';
    this.stage = stage;
    this.status = status;
    this.code = code;
  }
}

export function runtimeConfig() {
  const baseUrl = (__ENV.BASE_URL || 'http://127.0.0.1:8088').replace(/\/+$/, '');
  if (!/^https?:\/\//.test(baseUrl)) {
    throw new Error('BASE_URL must start with http:// or https://');
  }
  return {
    baseUrl,
    duration: __ENV.DURATION || DEFAULT_DURATION,
    timeout: `${clampInt(__ENV.REQUEST_TIMEOUT_MS, 5000, 500, 30000)}ms`,
    readRetries: clampInt(__ENV.READ_RETRIES, 1, 0, 2),
  };
}

export function createRunId() {
  const supplied = (__ENV.RUN_ID || '').replace(/[^A-Za-z0-9]/g, '');
  if (supplied) {
    return supplied.slice(0, 16);
  }
  const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 8)}`;
  return suffix.replace(/[^A-Za-z0-9]/g, '').slice(0, 16);
}

export function syntheticUsername(runId, quantityMarker) {
  return `sim${runId}${quantityMarker}`.slice(0, 40);
}

export function request(method, path, body, options = {}) {
  const headers = {
    Accept: 'application/json',
    'X-Shop-Traffic-Source': 'simulator',
    ...(options.headers || {}),
  };
  const params = {
    headers,
    timeout: options.timeout || runtimeConfig().timeout,
    tags: {
      name: options.name || `${method} ${path}`,
      ...(options.runId ? { run_id: options.runId } : {}),
    },
  };
  // k6 v2.4.0 returns an empty response.cookies map when a GET uses the
  // retries option. CSRF fetches opt out because the caller must read the
  // Set-Cookie value from this exact response.
  if (method === 'GET' && options.retry !== false) {
    params.retries = runtimeConfig().readRetries;
  } else {
    params.retries = 0;
  }
  let payload = null;
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  return http.request(method, `${runtimeConfig().baseUrl}${path}`, payload, params);
}

export function expectStatus(response, expected, stage) {
  if (response.status === expected) {
    return response;
  }
  let code = 'HTTP_ERROR';
  try {
    const parsed = response.json();
    if (parsed && parsed.error && typeof parsed.error.code === 'string') {
      code = parsed.error.code;
    }
  } catch (_) {
    // Never copy arbitrary response bodies into test output.
  }
  throw new FlowError(stage, response.status, code);
}

export function responseJson(response, stage) {
  try {
    const body = response.json();
    if (body && typeof body === 'object') {
      return body;
    }
  } catch (_) {
    // Report a bounded error below.
  }
  throw new FlowError(stage, response.status, 'INVALID_JSON');
}

export function csrfToken(response, stage) {
  expectStatus(response, 200, stage);
  const cookie = response.cookies && response.cookies['XSRF-TOKEN'];
  let raw = cookie && cookie.length ? cookie[0].value : null;
  if (!raw) {
    // Spring can reuse an XSRF-TOKEN cookie set by an earlier response and
    // therefore omit Set-Cookie from the dedicated CSRF fetch. Read the VU's
    // cookie jar as the authoritative value in that case.
    const jarCookies = http.cookieJar().cookiesForURL(
      `${runtimeConfig().baseUrl}/api/admin/auth/csrf`,
    );
    const fromJar = jarCookies && jarCookies['XSRF-TOKEN'];
    raw = Array.isArray(fromJar) ? fromJar[0] : fromJar;
  }
  if (!raw) {
    throw new FlowError(stage, response.status, 'MISSING_XSRF_COOKIE');
  }
  try {
    return decodeURIComponent(raw);
  } catch (_) {
    return raw;
  }
}

export function mutationHeaders(csrf, idempotencyKey) {
  const headers = { 'X-XSRF-TOKEN': csrf };
  if (idempotencyKey) {
    headers['Idempotency-Key'] = idempotencyKey;
  }
  return headers;
}

export function safeFailure(runId, mode, error) {
  console.warn(JSON.stringify({
    event: 'simulation_flow_failed',
    runId,
    mode,
    stage: error && error.stage ? error.stage : 'unexpected',
    status: error && Number.isInteger(error.status) ? error.status : 0,
    code: error && error.code ? error.code : 'SIMULATION_ERROR',
  }));
}

export function positiveInt(value, fallback, max) {
  const parsed = Number.parseInt(value || '', 10);
  if (!Number.isFinite(parsed) || parsed < 1) {
    return fallback;
  }
  return Math.min(parsed, max);
}

export function positiveNumber(value, fallback, max) {
  const parsed = Number.parseFloat(value || '');
  if (!Number.isFinite(parsed) || parsed <= 0) {
    return fallback;
  }
  return Math.min(parsed, max);
}

function clampInt(value, fallback, min, max) {
  const parsed = Number.parseInt(value || '', 10);
  if (!Number.isFinite(parsed)) {
    return fallback;
  }
  return Math.min(max, Math.max(min, parsed));
}
