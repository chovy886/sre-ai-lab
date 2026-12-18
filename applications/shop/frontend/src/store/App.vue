<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { storeApi } from '../shared/api'
import { errorMessage, formatPrice } from '../shared/format'
import type { StoreCategory, StoreProductCard, StoreProductDetail } from '../shared/types'

const categories = ref<StoreCategory[]>([])
const products = ref<StoreProductCard[]>([])
const activeCategory = ref('')
const loading = ref(false)
const error = ref('')

const detail = ref<StoreProductDetail | null>(null)
const detailSlug = ref('')
const detailLoading = ref(false)
const detailError = ref('')

async function loadProducts() {
  loading.value = true
  error.value = ''
  try {
    products.value = await storeApi.listProducts(activeCategory.value || undefined)
  } catch (cause) {
    error.value = errorMessage(cause)
  } finally {
    loading.value = false
  }
}

async function chooseCategory(slug: string) {
  if (activeCategory.value === slug) return
  activeCategory.value = slug
  await loadProducts()
}

function priceLabel(product: StoreProductCard): string {
  if (product.minPriceCents === product.maxPriceCents) {
    return formatPrice(product.minPriceCents)
  }
  return `${formatPrice(product.minPriceCents)} 起`
}

async function openDetail(product: StoreProductCard) {
  detailSlug.value = product.slug
  detail.value = null
  detailError.value = ''
  detailLoading.value = true
  try {
    detail.value = await storeApi.getProduct(product.slug)
  } catch (cause) {
    detailError.value = errorMessage(cause)
  } finally {
    detailLoading.value = false
  }
}

function closeDetail() {
  detailSlug.value = ''
  detail.value = null
  detailError.value = ''
  detailLoading.value = false
}

onMounted(async () => {
  try {
    categories.value = await storeApi.listCategories()
  } catch {
    categories.value = []
  }
  await loadProducts()
})
</script>

<template>
  <div class="store-page">
    <header class="site-header">
      <div class="site-header__inner">
        <div class="brand">
          <span class="brand__mark">S</span>
          <div>
            <strong>SRE 商城</strong>
            <span>运营上架，商城实时可见</span>
          </div>
        </div>
        <nav class="site-nav">
          <a class="btn btn-ghost" href="/admin.html">运营后台</a>
        </nav>
      </div>
    </header>

    <main class="page-shell">
      <section class="hero">
        <p class="eyebrow">SHOP-001 · 商品展示</p>
        <h1>本期上架</h1>
        <p class="hero__lead">
          在运营后台上架商品与规格后，这里会立即展示可售商品。当前阶段覆盖商品、规格、价格与上下架，交易能力将在下一阶段接入。
        </p>
      </section>

      <section class="toolbar" aria-label="商品分类">
        <button
          type="button"
          class="chip"
          :class="{ 'chip--active': activeCategory === '' }"
          @click="chooseCategory('')"
        >
          全部
        </button>
        <button
          v-for="category in categories"
          :key="category.id"
          type="button"
          class="chip"
          :class="{ 'chip--active': activeCategory === category.slug }"
          @click="chooseCategory(category.slug)"
        >
          {{ category.name }}
        </button>
        <button type="button" class="btn btn-ghost toolbar__refresh" :disabled="loading" @click="loadProducts">
          {{ loading ? '加载中…' : '刷新' }}
        </button>
      </section>

      <p v-if="error" class="alert alert--error">
        {{ error }}
        <button type="button" class="btn btn-link" @click="loadProducts">重试</button>
      </p>

      <div v-if="loading && products.length === 0" class="empty-state">正在加载商品…</div>

      <div v-else-if="!error && products.length === 0" class="empty-state">
        <h2>还没有上架商品</h2>
        <p>前往 <a href="/admin.html">运营后台</a> 登录，创建商品并点击「上架」。</p>
      </div>

      <section v-else-if="products.length > 0" class="product-grid">
        <article v-for="product in products" :key="product.id" class="product-card">
          <div class="product-card__top">
            <span class="badge badge--category">{{ product.categoryName }}</span>
            <span class="product-card__sku">{{ product.skuCount }} 个规格</span>
          </div>
          <h2 class="product-card__name">{{ product.name }}</h2>
          <p class="product-card__slug">/{{ product.slug }}</p>
          <div class="product-card__footer">
            <span class="price">{{ priceLabel(product) }}</span>
            <button type="button" class="btn btn-primary" @click="openDetail(product)">查看规格</button>
          </div>
        </article>
      </section>
    </main>

    <div v-if="detailSlug" class="modal-backdrop" @click.self="closeDetail">
      <section class="modal" role="dialog" aria-modal="true" aria-label="商品详情">
        <button type="button" class="modal__close" aria-label="关闭" @click="closeDetail">×</button>
        <p v-if="detailLoading" class="muted">正在加载规格…</p>
        <p v-else-if="detailError" class="alert alert--error">{{ detailError }}</p>
        <template v-else-if="detail">
          <span class="badge badge--category">{{ detail.categoryName }}</span>
          <h2>{{ detail.name }}</h2>
          <p class="muted">/{{ detail.slug }}</p>
          <p v-if="detail.description" class="modal__desc">{{ detail.description }}</p>
          <table class="spec-table">
            <thead>
              <tr>
                <th>规格</th>
                <th>价格</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="sku in detail.skus" :key="sku.id">
                <td>{{ sku.specLabel }}</td>
                <td class="price">{{ formatPrice(sku.priceCents) }}</td>
              </tr>
            </tbody>
          </table>
          <p class="muted modal__hint">当前为商品展示阶段，购物车与下单将在交易阶段开放。</p>
        </template>
      </section>
    </div>

    <footer class="site-footer">SRE AI Lab · Java 电商 · 商品数据持久化于 MySQL</footer>
  </div>
</template>
