import { Rate } from 'k6/metrics';
import {
  FlowError,
  MAX_VUS,
  createRunId,
  csrfToken,
  expectStatus,
  mutationHeaders,
  positiveInt,
  request,
  responseJson,
  runtimeConfig,
  safeFailure,
  syntheticUsername,
} from './lib.js';
import { validatePurchasePayment } from './purchase-contract.js';

const config = runtimeConfig();
const targetRequestsPerSecond = positiveInt(__ENV.SHOP_TRAFFIC_RATE_PER_SECOND, 1, 5);
const flowRequests = 9;
const flowIntervalSeconds = flowRequests / targetRequestsPerSecond;
const duration = config.duration;
const productSlug = (__ENV.SHOP_PRODUCT_SLUG || '').trim();
const skuId = positiveInt(__ENV.SHOP_SKU_ID, 0, Number.MAX_SAFE_INTEGER);
const quantity = positiveInt(__ENV.SHOP_QUANTITY, 1, 3);
const password = __ENV.SHOP_SIMULATION_PASSWORD || 'SimPass2026!';
const flowFailed = new Rate('simulation_flow_failed');

if (!productSlug || skuId < 1) {
  throw new Error('Set SHOP_PRODUCT_SLUG and SHOP_SKU_ID to a published, dedicated simulation SKU');
}

export const options = {
  scenarios: {
    purchase: {
      executor: 'constant-arrival-rate',
      rate: 1,
      // A normal purchase makes nine requests. One flow every 9 seconds at
      // the default target is approximately one total HTTP request/second.
      timeUnit: `${flowIntervalSeconds}s`,
      duration,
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
    mode: 'purchase',
    runId,
    targetRequestsPerSecond,
    duration,
    productSlug,
    skuId,
    quantity,
  }));
  return { runId };
}

export default function purchase(data) {
  const marker = `${__VU}${__ITER}`;
  try {
    const productResponse = request(
      'GET',
      `/api/store/products/${encodeURIComponent(productSlug)}`,
      undefined,
      { name: 'GET /api/store/products/{slug}', runId: data.runId },
    );
    expectStatus(productResponse, 200, 'product');
    const product = responseJson(productResponse, 'product');
    const sku = Array.isArray(product.skus)
      ? product.skus.find((candidate) => candidate.id === skuId)
      : null;
    if (!sku) {
      throw new FlowError('product_sku', 200, 'DEDICATED_SKU_NOT_FOUND');
    }
    if (Number(sku.availableStock) < quantity) {
      throw new FlowError('product_sku', 200, 'LOW_STOCK_STOP_AND_REPLENISH');
    }

    const initialCsrfResponse = request('GET', '/api/admin/auth/csrf', undefined, {
      name: 'GET /api/admin/auth/csrf',
      runId: data.runId,
      retry: false,
    });
    const initialCsrf = csrfToken(initialCsrfResponse, 'csrf_before_register');
    const username = syntheticUsername(data.runId, marker);
    const registerResponse = request(
      'POST',
      '/api/customer/auth/register',
      { username, password },
      {
        name: 'POST /api/customer/auth/register',
        headers: mutationHeaders(initialCsrf),
        runId: data.runId,
      },
    );
    expectStatus(registerResponse, 200, 'register');

    // Refresh after authentication so every later mutation uses the current
    // session's CSRF cookie even if Spring rotates it on login.
    const csrfResponse = request('GET', '/api/admin/auth/csrf', undefined, {
      name: 'GET /api/admin/auth/csrf',
      runId: data.runId,
      retry: false,
    });
    const csrf = csrfToken(csrfResponse, 'csrf_after_register');

    const addressResponse = request(
      'POST',
      '/api/customer/addresses',
      {
        recipientName: `模拟买家${marker}`,
        phone: '13800000000',
        province: '上海市',
        city: '上海市',
        district: '浦东新区',
        detailAddress: '性能实验室模拟收货点，请勿真实发货',
        version: null,
      },
      {
        name: 'POST /api/customer/addresses',
        headers: mutationHeaders(csrf),
        runId: data.runId,
      },
    );
    expectStatus(addressResponse, 201, 'address');
    const address = responseJson(addressResponse, 'address');

    const cartResponse = request(
      'POST',
      '/api/customer/cart/items',
      { skuId, quantity },
      {
        name: 'POST /api/customer/cart/items',
        headers: mutationHeaders(csrf),
        runId: data.runId,
      },
    );
    expectStatus(cartResponse, 200, 'cart');

    const items = [{ skuId, quantity }];
    const previewResponse = request(
      'POST',
      '/api/customer/checkout/preview',
      { addressId: address.id, items },
      {
        name: 'POST /api/customer/checkout/preview',
        headers: mutationHeaders(csrf),
        runId: data.runId,
      },
    );
    expectStatus(previewResponse, 200, 'preview');
    const preview = responseJson(previewResponse, 'preview');

    const orderResponse = request(
      'POST',
      '/api/customer/orders',
      {
        addressId: address.id,
        items,
        expectedTotalCents: preview.totalAmountCents,
        quoteFingerprint: preview.quoteFingerprint,
      },
      {
        name: 'POST /api/customer/orders',
        headers: mutationHeaders(csrf, `${data.runId}-o-${marker}`),
        runId: data.runId,
      },
    );
    expectStatus(orderResponse, 201, 'order');
    const order = responseJson(orderResponse, 'order');

    const paymentResponse = request(
      'POST',
      `/api/customer/orders/${order.id}/payments`,
      {
        outcome: 'SUCCESS',
        providerReference: `sim:${data.runId}:${marker}`,
      },
      {
        name: 'POST /api/customer/orders/{orderId}/payments',
        headers: mutationHeaders(csrf, `${data.runId}-p-${marker}`),
        runId: data.runId,
      },
    );
    expectStatus(paymentResponse, 200, 'payment');
    const payment = responseJson(paymentResponse, 'payment_contract');
    validatePurchasePayment(payment, order, preview);
    flowFailed.add(false, { stage: 'complete' });
  } catch (error) {
    flowFailed.add(true, { stage: error && error.stage ? error.stage : 'unexpected' });
    safeFailure(data.runId, 'purchase', error);
  }
}
