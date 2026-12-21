export interface AdminSession {
  id: string
  username: string
  domain: 'ADMIN'
  authenticated: boolean
}

export interface CustomerSession {
  id: string
  username: string
  domain: 'CUSTOMER'
  authenticated: boolean
}

export interface Category {
  id: number
  name: string
  slug: string
  sortOrder?: number
}

export interface StoreCategory {
  id: number
  name: string
  slug: string
}

export interface AdminSku {
  id: number
  skuCode: string
  specLabel: string
  priceCents: number
  enabled: boolean
}

export interface AdminProduct {
  id: number
  name: string
  slug: string
  description: string | null
  imageUrl: string | null
  status: 'DRAFT' | 'PUBLISHED'
  categoryId: number
  categoryName: string
  categorySlug: string
  publishedAt: string | null
  createdAt: string
  updatedAt: string
  skus: AdminSku[]
}

export interface StoreProductCard {
  id: number
  name: string
  slug: string
  description: string | null
  imageUrl: string | null
  categoryName: string
  categorySlug: string
  minPriceCents: number
  maxPriceCents: number
  skuCount: number
  publishedAt: string
}

export interface StoreSku {
  id: number
  specLabel: string
  priceCents: number
  availableStock: number
}

export interface StoreProductDetail {
  id: number
  name: string
  slug: string
  description: string | null
  imageUrl: string | null
  categoryName: string
  categorySlug: string
  publishedAt: string
  skus: StoreSku[]
}

export interface SkuPayload {
  id?: number
  skuCode: string
  specLabel: string
  priceCents: number
  enabled?: boolean
}

export interface ProductPayload {
  categoryId: number
  name: string
  slug: string
  description: string | null
  imageUrl: string | null
  skus: SkuPayload[]
}

export interface CategoryPayload {
  name: string
  slug: string
}

export interface CustomerAddress {
  id: number
  recipientName: string
  phone: string
  province: string
  city: string
  district: string
  detailAddress: string
  version: number
  createdAt: string
  updatedAt: string
}

export interface CustomerAddressPayload {
  recipientName: string
  phone: string
  province: string
  city: string
  district: string
  detailAddress: string
  version?: number
}

export interface CartItem {
  itemId: number
  skuId: number
  productId: number
  productName: string
  productSlug: string
  imageUrl: string | null
  skuCode: string
  specLabel: string
  unitPriceCents: number
  quantity: number
  lineTotalCents: number
  availableStock: number
  reservedStock: number
  purchasable: boolean
  stockEnough: boolean
}

export interface CustomerCart {
  items: CartItem[]
  totalQuantity: number
  totalPriceCents: number
}

export interface InventoryRow {
  skuId: number
  productId: number
  productName: string
  skuCode: string
  specLabel: string
  priceCents: number
  skuEnabled: boolean
  productStatus: 'DRAFT' | 'PUBLISHED'
  available: number
  reserved: number
  updatedAt: string | null
}

export interface InventoryAdjustment {
  skuId: number
  availableBefore: number
  availableDelta: number
  availableAfter: number
  reservedAfter: number
  requestNo: string
  operatorId: string
  reason: string
  createdAt: string
}

export type OrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'CANCELLED'
  | 'SHIPPED'
  | 'COMPLETED'
  | 'REFUNDED'

export interface CheckoutItemPayload {
  skuId: number
  quantity: number
}

export interface CheckoutLine {
  skuId: number
  productId: number
  productName: string
  productSlug: string
  imageUrl: string | null
  skuCode: string
  specLabel: string
  unitPriceCents: number
  quantity: number
  lineTotalCents: number
  availableStock: number
  purchasable: boolean
}

export interface CheckoutPreview {
  addressId: number
  addressVersion: number
  lines: CheckoutLine[]
  totalAmountCents: number
  currency: string
  quoteFingerprint: string
}

export interface OrderItem {
  skuId: number
  productId: number
  productName: string
  productSlug: string
  imageUrl: string | null
  skuCode: string
  specLabel: string
  unitPriceCents: number
  quantity: number
  lineTotalCents: number
}

export interface ShopOrder {
  id: number
  customerId: number
  customerUsername: string
  orderNo: string
  status: OrderStatus
  totalAmountCents: number
  currency: string
  addressId: number
  addressVersion: number
  recipientName: string
  phone: string
  province: string
  city: string
  district: string
  detailAddress: string
  expiresAt: string
  paidAt: string | null
  cancelledAt: string | null
  cancelReason: 'BUYER' | 'EXPIRED' | null
  createdAt: string
  items: OrderItem[]
}

export interface OrderPage {
  items: ShopOrder[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface PaymentResult {
  order: ShopOrder
  attemptNo: string
  result: 'SUCCESS' | 'FAILED'
  amountCents: number
  createdAt: string
}
