import type {
  AdminProduct,
  AdminSession,
  Category,
  CategoryPayload,
  ProductPayload,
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

async function request<T>(method: string, url: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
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
}
