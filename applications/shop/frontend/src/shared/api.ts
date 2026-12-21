import type {
  AdminProduct,
  AdminSession,
  CustomerAddress,
  CustomerAddressPayload,
  CustomerCart,
  CustomerSession,
  Category,
  CategoryPayload,
  InventoryAdjustment,
  InventoryRow,
  CheckoutItemPayload,
  CheckoutPreview,
  OrderPage,
  PaymentResult,
  ProductPayload,
  ShopOrder,
  StoreCategory,
  StoreProductCard,
  StoreProductDetail,
} from './types'

interface ApiErrorBody {
  error?: {
    code?: string
    message?: string
    fields?: Record<string, string>
  }
}

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields?: Record<string, string>

  constructor(status: number, code: string, message: string, fields?: Record<string, string>) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fields = fields
  }
}

function readCookie(name: string): string | null {
  const prefix = `${encodeURIComponent(name)}=`
  for (const part of document.cookie.split('; ')) {
    if (part.startsWith(prefix)) {
      return decodeURIComponent(part.slice(prefix.length))
    }
  }
  return null
}

let csrfPending: Promise<void> | null = null

async function ensureCsrfCookie(): Promise<void> {
  if (readCookie('XSRF-TOKEN')) return
  if (!csrfPending) {
    csrfPending = fetch('/api/admin/auth/csrf', { credentials: 'same-origin' })
      .then((response) => {
        if (!response.ok) throw new Error('无法初始化请求令牌')
      })
      .finally(() => {
        csrfPending = null
      })
  }
  await csrfPending
}

interface RequestOptions {
  headers?: Record<string, string>
}

async function request<T>(
  method: string,
  url: string,
  body?: unknown,
  options: RequestOptions = {},
): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  Object.assign(headers, options.headers)
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (method !== 'GET' && method !== 'HEAD') {
    await ensureCsrfCookie()
    const token = readCookie('XSRF-TOKEN')
    if (token) headers['X-XSRF-TOKEN'] = token
  }
  const response = await fetch(url, {
    method,
    headers,
    credentials: 'same-origin',
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const contentType = response.headers.get('content-type') ?? ''
  const data = contentType.includes('application/json') ? await response.json() : null
  if (!response.ok) {
    const error = (data as ApiErrorBody | null)?.error
    throw new ApiError(
      response.status,
      error?.code ?? 'REQUEST_FAILED',
      error?.message ?? `请求失败（HTTP ${response.status}）`,
      error?.fields,
    )
  }
  return data as T
}

export const storeApi = {
  listCategories: () => request<StoreCategory[]>('GET', '/api/store/categories'),
  listProducts: (category?: string) =>
    request<StoreProductCard[]>(
      'GET',
      category ? `/api/store/products?category=${encodeURIComponent(category)}` : '/api/store/products',
    ),
  getProduct: (slug: string) => request<StoreProductDetail>('GET', `/api/store/products/${encodeURIComponent(slug)}`),
}

export const adminApi = {
  me: () => request<AdminSession>('GET', '/api/admin/auth/me'),
  login: (username: string, password: string) =>
    request<AdminSession>('POST', '/api/admin/auth/login', { username, password }),
  logout: () => request<{ authenticated: boolean }>('POST', '/api/admin/auth/logout'),
  listCategories: () => request<Category[]>('GET', '/api/admin/categories'),
  createCategory: (payload: CategoryPayload) => request<Category>('POST', '/api/admin/categories', payload),
  listProducts: () => request<AdminProduct[]>('GET', '/api/admin/products'),
  createProduct: (payload: ProductPayload) => request<AdminProduct>('POST', '/api/admin/products', payload),
  updateProduct: (id: number, payload: ProductPayload) =>
    request<AdminProduct>('PUT', `/api/admin/products/${id}`, payload),
  publishProduct: (id: number) => request<AdminProduct>('POST', `/api/admin/products/${id}/publish`),
  unpublishProduct: (id: number) => request<AdminProduct>('POST', `/api/admin/products/${id}/unpublish`),
  listInventory: () => request<InventoryRow[]>('GET', '/api/admin/inventory'),
  adjustInventory: (skuId: number, payload: { requestNo: string; quantityDelta: number; reason: string }) =>
    request<InventoryAdjustment>('POST', `/api/admin/inventory/${skuId}/adjustments`, payload),
  listOrders: (page = 0, size = 50) =>
    request<OrderPage>('GET', `/api/admin/orders?page=${page}&size=${size}`),
  getOrder: (id: number) => request<ShopOrder>('GET', `/api/admin/orders/${id}`),
}

export const customerApi = {
  me: () => request<CustomerSession>('GET', '/api/customer/auth/me'),
  register: (username: string, password: string) =>
    request<CustomerSession>('POST', '/api/customer/auth/register', { username, password }),
  login: (username: string, password: string) =>
    request<CustomerSession>('POST', '/api/customer/auth/login', { username, password }),
  logout: () => request<{ authenticated: boolean }>('POST', '/api/customer/auth/logout'),
  listAddresses: () => request<CustomerAddress[]>('GET', '/api/customer/addresses'),
  createAddress: (payload: CustomerAddressPayload) =>
    request<CustomerAddress>('POST', '/api/customer/addresses', payload),
  updateAddress: (id: number, payload: CustomerAddressPayload) =>
    request<CustomerAddress>('PUT', `/api/customer/addresses/${id}`, payload),
  deleteAddress: (id: number) => request<void>('DELETE', `/api/customer/addresses/${id}`),
  getCart: () => request<CustomerCart>('GET', '/api/customer/cart'),
  addCartItem: (skuId: number, quantity: number) =>
    request<CustomerCart>('POST', '/api/customer/cart/items', { skuId, quantity }),
  updateCartItem: (skuId: number, quantity: number) =>
    request<CustomerCart>('PUT', `/api/customer/cart/items/${skuId}`, { quantity }),
  removeCartItem: (skuId: number) => request<CustomerCart>('DELETE', `/api/customer/cart/items/${skuId}`),
  previewCheckout: (addressId: number, items: CheckoutItemPayload[]) =>
    request<CheckoutPreview>('POST', '/api/customer/checkout/preview', { addressId, items }),
  createOrder: (
    payload: {
      addressId: number
      items: CheckoutItemPayload[]
      expectedTotalCents: number
      quoteFingerprint: string
    },
    idempotencyKey: string,
  ) =>
    request<ShopOrder>('POST', '/api/customer/orders', payload, {
      headers: { 'Idempotency-Key': idempotencyKey, 'X-Shop-Traffic-Source': 'browser' },
    }),
  listOrders: (page = 0, size = 50) =>
    request<OrderPage>('GET', `/api/customer/orders?page=${page}&size=${size}`),
  getOrder: (id: number) => request<ShopOrder>('GET', `/api/customer/orders/${id}`),
  cancelOrder: (id: number) => request<ShopOrder>('POST', `/api/customer/orders/${id}/cancel`),
  payOrder: (
    id: number,
    outcome: 'SUCCESS' | 'FAILED',
    providerReference: string,
    idempotencyKey: string,
  ) =>
    request<PaymentResult>('POST', `/api/customer/orders/${id}/payments`, { outcome, providerReference }, {
      headers: { 'Idempotency-Key': idempotencyKey },
    }),
}
