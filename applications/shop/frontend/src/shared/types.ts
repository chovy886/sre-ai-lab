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
  shipment: Shipment | null
  refund: OrderRefund | null
  items: OrderItem[]
}

export interface Shipment {
  id: number
  carrier: string
  trackingNo: string
  note: string | null
  shippedBy: string
  shippedAt: string
  receivedAt: string | null
}

export type RefundStatus = 'REQUESTED' | 'WAITING_RETURN' | 'SUCCEEDED' | 'REJECTED'

export interface OrderRefund {
  id: number
  orderId: number
  status: RefundStatus
  amountCents: number
  reason: string
  requestedAt: string
  reviewedAt: string | null
  reviewedBy: string | null
  reviewNote: string | null
  returnCarrier: string | null
  returnTrackingNo: string | null
  returnNote: string | null
  returnSubmittedAt: string | null
  succeededAt: string | null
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

export interface RefundAction {
  order: ShopOrder
  refund: OrderRefund
}

export interface RefundPage {
  items: OrderRefund[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AuditEvent {
  id: number
  actorRole: 'ADMIN' | 'CUSTOMER' | 'SYSTEM' | string
  actorId: string
  action: string
  targetType: string
  targetId: number
  requestId: string | null
  changeSummary: string
  createdAt: string
}

export interface AuditEventPage {
  items: AuditEvent[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}
