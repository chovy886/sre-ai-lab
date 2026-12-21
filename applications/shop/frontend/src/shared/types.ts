export interface AdminSession {
  username: string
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
