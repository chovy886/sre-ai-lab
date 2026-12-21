<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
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

const activeCategoryName = computed(
  () => categories.value.find((category) => category.slug === activeCategory.value)?.name ?? '本周人气精选',
)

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

function priceSuffix(product: StoreProductCard): string {
  return product.minPriceCents === product.maxPriceCents ? '' : ' 起'
}

function productCode(id: number): string {
  return `SPU ${id.toString().padStart(6, '0')}`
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
        <a class="brand brand--store" href="/" @click.prevent="chooseCategory('')">
          <span class="brand__mark">S</span>
          <div>
            <strong>SRE 生活选物</strong>
            <span>认真挑选每一件日常好物</span>
          </div>
        </a>
        <nav class="site-nav" aria-label="主导航">
          <button type="button" class="nav-link" @click="chooseCategory('')">全部商品</button>
          <span class="nav-divider" aria-hidden="true"></span>
          <a class="btn btn-ghost" href="/admin.html">运营后台</a>
        </nav>
      </div>
    </header>

    <main class="page-shell store-shell">
      <section class="store-hero">
        <div class="store-hero__copy">
          <p class="eyebrow">WINTER EDIT · 2026</p>
          <h1>把日常，过成<br />喜欢的样子</h1>
          <p class="store-hero__lead">
            从专注工作的桌面，到松弛舒适的客厅，再到周末出发的行囊。我们按真实生活场景挑选了数码、家居、穿搭与风味好物，每一件都提供清晰规格与实在价格。
          </p>
          <div class="store-hero__facts" aria-label="店铺概览">
            <div>
              <strong>{{ categories.length || '—' }}</strong>
              <span>生活品类</span>
            </div>
            <div>
              <strong>{{ products.length }}</strong>
              <span>{{ activeCategory ? '分类好物' : '件精选商品' }}</span>
            </div>
            <div>
              <strong>多规格</strong>
              <span>清楚选择</span>
            </div>
          </div>
        </div>
        <div class="store-hero__visual">
          <img src="/images/products/nebula-studio-headphones.webp" alt="星云 Studio 头戴式降噪耳机" />
          <div class="store-hero__caption">
            <span>本周编辑精选</span>
            <strong>把世界调成静音，把自己还给自己</strong>
          </div>
        </div>
      </section>

      <section class="service-strip" aria-label="店铺服务">
        <div><span class="service-strip__icon">✓</span><strong>精选好物</strong><span>每件都有真实规格</span></div>
        <div><span class="service-strip__icon">◇</span><strong>多色可选</strong><span>找到适合自己的款式</span></div>
        <div><span class="service-strip__icon">↗</span><strong>满 ¥199 包邮</strong><span>演示店铺配送权益</span></div>
        <div><span class="service-strip__icon">↺</span><strong>7 天无忧退换</strong><span>演示店铺售后权益</span></div>
      </section>

      <section class="catalog-heading">
        <div>
          <p class="eyebrow">CURATED COLLECTION</p>
          <h2>{{ activeCategoryName }}</h2>
        </div>
        <p>{{ loading ? '正在整理货架…' : `共 ${products.length} 件好物` }}</p>
      </section>

      <section class="toolbar category-bar" aria-label="商品分类">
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
          {{ loading ? '加载中…' : '刷新货架' }}
        </button>
      </section>

      <p v-if="error" class="alert alert--error">
        {{ error }}
        <button type="button" class="btn btn-link" @click="loadProducts">重试</button>
      </p>

      <div v-if="loading && products.length === 0" class="empty-state">正在加载商品…</div>

      <div v-else-if="!error && products.length === 0" class="empty-state">
        <h2>这个分类正在补货</h2>
        <p>先看看其他分类，或者前往 <a href="/admin.html">运营后台</a> 上架一件新商品。</p>
      </div>

      <section v-else-if="products.length > 0" class="product-grid store-grid">
        <article v-for="product in products" :key="product.id" class="product-card store-card">
          <button type="button" class="product-card__media" :aria-label="`查看 ${product.name}`" @click="openDetail(product)">
            <img
              v-if="product.imageUrl"
              :src="product.imageUrl"
              :alt="product.name"
              loading="lazy"
              decoding="async"
            />
            <span v-else class="product-card__placeholder">{{ product.name.slice(0, 1) }}</span>
            <span class="product-card__flag">{{ product.skuCount > 1 ? '多规格可选' : '本期精选' }}</span>
          </button>
          <div class="product-card__body">
            <div class="product-card__top">
              <span class="badge badge--category">{{ product.categoryName }}</span>
              <span class="product-card__sku">{{ product.skuCount }} 个规格</span>
            </div>
            <h2 class="product-card__name">{{ product.name }}</h2>
            <p class="product-card__desc">{{ product.description || '精挑细选的日常好物，点击查看可选规格。' }}</p>
            <div class="product-card__footer">
              <div class="product-card__price">
                <span class="price">{{ formatPrice(product.minPriceCents) }}</span>
                <span>{{ priceSuffix(product) }}</span>
              </div>
              <button type="button" class="btn btn-primary btn-card" @click="openDetail(product)">查看详情</button>
            </div>
          </div>
        </article>
      </section>
    </main>

    <div v-if="detailSlug" class="modal-backdrop" @click.self="closeDetail">
      <section class="modal product-modal" role="dialog" aria-modal="true" aria-label="商品详情">
        <button type="button" class="modal__close" aria-label="关闭" @click="closeDetail">×</button>
        <p v-if="detailLoading" class="modal__state">正在加载商品详情…</p>
        <p v-else-if="detailError" class="alert alert--error modal__state">{{ detailError }}</p>
        <template v-else-if="detail">
          <div class="product-modal__media">
            <img v-if="detail.imageUrl" :src="detail.imageUrl" :alt="detail.name" />
            <span v-else class="product-card__placeholder">{{ detail.name.slice(0, 1) }}</span>
          </div>
          <div class="product-modal__body">
            <span class="badge badge--category">{{ detail.categoryName }}</span>
            <p class="eyebrow product-modal__eyebrow">SELECTED ITEM</p>
            <h2>{{ detail.name }}</h2>
            <p class="product-modal__meta">{{ productCode(detail.id) }} · {{ detail.skus.length }} 个规格可选</p>
            <p v-if="detail.description" class="modal__desc">{{ detail.description }}</p>
            <div class="spec-heading">
              <h3>可选规格</h3>
              <span>价格以所选规格为准</span>
            </div>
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
            <p class="product-modal__notice">
              本页为电商演示店铺，商品、价格和规格均为演示数据；购物车、库存与下单能力将在交易阶段接入。
            </p>
          </div>
        </template>
      </section>
    </div>

    <footer class="site-footer store-footer">
      <strong>SRE 生活选物</strong>
      <span>Java 电商演示店铺 · 商品数据持久化于 MySQL · 图片来自 Unsplash，仅作展示，不代表图片中品牌与本店存在合作或背书关系</span>
    </footer>
  </div>
</template>
