import { Rate } from 'k6/metrics';
import {
  MAX_VUS,
  createRunId,
  expectStatus,
  positiveInt,
  request,
  runtimeConfig,
  safeFailure,
} from './lib.js';

const config = runtimeConfig();
const ratePerSecond = positiveInt(__ENV.SHOP_TRAFFIC_RATE_PER_SECOND, 1, 5);
const productSlug = __ENV.SHOP_BROWSE_PRODUCT_SLUG || 'nebula-studio-headphones';
const flowFailed = new Rate('simulation_flow_failed');

export const options = {
  scenarios: {
    browse: {
      executor: 'constant-arrival-rate',
      rate: ratePerSecond,
      timeUnit: '1s',
      duration: config.duration,
      preAllocatedVUs: MAX_VUS,
      maxVUs: MAX_VUS,
      gracefulStop: '30s',
    },
  },
  thresholds: {
    http_req_failed: [{
      threshold: 'rate<=0.05',
      abortOnFail: true,
      delayAbortEval: '1m',
    }],
    simulation_flow_failed: [{
      threshold: 'rate<=0.05',
      abortOnFail: true,
      delayAbortEval: '1m',
    }],
  },
};

export function setup() {
  const runId = createRunId();
  console.log(JSON.stringify({
    event: 'simulation_start',
    mode: 'browse',
    runId,
    ratePerSecond,
    duration: config.duration,
  }));
  return { runId };
}

export default function browse(data) {
  // Exactly one HTTP request is made per iteration, so the configured
  // constant arrival rate is also the nominal total HTTP request rate.
  const routes = [
    { name: 'GET /api/store/categories', path: '/api/store/categories', label: 'categories' },
    { name: 'GET /api/store/products', path: '/api/store/products', label: 'products' },
    {
      name: 'GET /api/store/products/{slug}',
      path: `/api/store/products/${encodeURIComponent(productSlug)}`,
      label: 'detail',
    },
  ];
  const route = routes[(__VU + __ITER) % routes.length];
  try {
    const response = request('GET', route.path, undefined, {
      name: route.name,
      runId: data.runId,
    });
    expectStatus(response, 200, route.label);
    flowFailed.add(false, { stage: route.label });
  } catch (error) {
    flowFailed.add(true, { stage: route.label });
    safeFailure(data.runId, 'browse', error);
  }
}
