<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { adminApi, ApiError } from '../shared/api'
import { errorMessage } from '../shared/format'
import type { AdminProduct, AdminSession, Category, ProductPayload } from '../shared/types'

interface SkuDraft {
  key: number
  id?: number
  skuCode: string
  specLabel: string
  priceYuan: string
  enabled: boolean
}

let draftKey = 0

function newSku(): SkuDraft {
  draftKey += 1
  return { key: draftKey, skuCode: '', specLabel: '', priceYuan: '', enabled: true }
}

const checking = ref(true)
const session = ref<AdminSession | null>(null)
const loginForm = reactive({ username: 'admin', password: '' })
const loggingIn = ref(false)
const authError = ref('')

const categories = ref<Category[]>([])
const products = ref<AdminProduct[]>([])
const listLoading = ref(false)
const listError = ref('')
const notice = ref('')
const noticeKind = ref<'success' | 'error'>('success')

const editingId = ref<number | null>(null)
const saving = ref(false)
const formError = ref('')
const busyProductId = ref<number | null>(null)

const form = reactive({
  categoryId: '' as number | '',
  name: '',
  slug: '',
  description: '',
  imageUrl: '',
  skus: [newSku()] as SkuDraft[],
})

const categoryDraft = reactive({ name: '', slug: '' })
const categorySaving = ref(false)
const categoryError = ref('')

function notify(kind: 'success' | 'error', text: string) {
  noticeKind.value = kind
  notice.value = text
}

function handleAuthError(error: unknown): boolean {
  if (error instanceof ApiError && error.status === 401) {
    session.value = null
    return true
  }
  return false
}

async function loadWorkspace() {
  listLoading.value = true
  listError.value = ''
  try {
    const [categoryList, productList] = await Promise.all([
      adminApi.listCategories(),
      adminApi.listProducts(),
    ])
    categories.value = categoryList
    products.value = productList
    if (form.categoryId === '' || !categoryList.some((item) => item.id === form.categoryId)) {
      form.categoryId = categoryList[0]?.id ?? ''
    }
  } catch (error) {
    if (!handleAuthError(error)) {
      listError.value = errorMessage(error)
    }
  } finally {
    listLoading.value = false
  }
}

async function login() {
  authError.value = ''
  loggingIn.value = true
  try {
    session.value = await adminApi.login(loginForm.username.trim(), loginForm.password)
    loginForm.password = ''
    await loadWorkspace()
  } catch (error) {
    authError.value = errorMessage(error)
  } finally {
    loggingIn.value = false
  }
}

async function logout() {
  try {
    await adminApi.logout()
  } catch {
    // The session is cleared on the client even if the server call fails.
  }
  session.value = null
  categories.value = []
  products.value = []
  editingId.value = null
  notice.value = ''
  listError.value = ''
}

function resetForm() {
  editingId.value = null
  form.name = ''
  form.slug = ''
  form.description = ''
  form.imageUrl = ''
  form.categoryId = categories.value[0]?.id ?? ''
  form.skus = [newSku()]
  formError.value = ''
}

function addSkuRow() {
  form.skus.push(newSku())
}

function removeSkuRow(index: number) {
  if (form.skus.length > 1) {
    form.skus.splice(index, 1)
  }
}

function buildPayload(): ProductPayload | null {
  formError.value = ''
  if (form.categoryId === '') {
    formError.value = '请选择商品分类'
    return null
  }
  const skus: ProductPayload['skus'] = []
  for (let index = 0; index < form.skus.length; index += 1) {
    const row = form.skus[index]
    const price = Number(row.priceYuan)
    if (row.priceYuan.trim() === '' || !Number.isFinite(price) || price < 0) {
      formError.value = `第 ${index + 1} 个规格的价格格式不正确`
      return null
    }
    skus.push({
      ...(row.id !== undefined ? { id: row.id } : {}),
      skuCode: row.skuCode.trim(),
      specLabel: row.specLabel.trim(),
      priceCents: Math.round(price * 100),
      enabled: row.enabled,
    })
  }
  return {
    categoryId: Number(form.categoryId),
    name: form.name.trim(),
    slug: form.slug.trim(),
    description: form.description.trim() || null,
    imageUrl: form.imageUrl.trim() || null,
    skus,
  }
}

async function submitForm() {
  const payload = buildPayload()
  if (!payload) return
  saving.value = true
  try {
    if (editingId.value === null) {
      const created = await adminApi.createProduct(payload)
      notify('success', `已创建商品「${created.name}」（草稿）。点击「上架」后商城可见。`)
    } else {
      const updated = await adminApi.updateProduct(editingId.value, payload)
      notify('success', `已保存商品「${updated.name}」`)
    }
    products.value = await adminApi.listProducts()
    resetForm()
  } catch (error) {
    if (!handleAuthError(error)) {
      formError.value = errorMessage(error)
    }
  } finally {
    saving.value = false
  }
}

function startEdit(product: AdminProduct) {
  editingId.value = product.id
  form.categoryId = product.categoryId
  form.name = product.name
  form.slug = product.slug
  form.description = product.description ?? ''
  form.imageUrl = product.imageUrl ?? ''
  form.skus = product.skus.map((sku) => {
    draftKey += 1
    return {
      key: draftKey,
      id: sku.id,
      skuCode: sku.skuCode,
      specLabel: sku.specLabel,
      priceYuan: (sku.priceCents / 100).toFixed(2),
      enabled: sku.enabled,
    }
  })
  formError.value = ''
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

async function togglePublish(product: AdminProduct) {
  busyProductId.value = product.id
  notice.value = ''
  try {
    const updated =
      product.status === 'PUBLISHED'
        ? await adminApi.unpublishProduct(product.id)
        : await adminApi.publishProduct(product.id)
    products.value = products.value.map((item) => (item.id === updated.id ? updated : item))
    notify(
      'success',
      updated.status === 'PUBLISHED' ? `「${updated.name}」已上架，商城可见` : `「${updated.name}」已下架`,
    )
  } catch (error) {
    if (handleAuthError(error)) return
    notify('error', errorMessage(error))
  } finally {
    busyProductId.value = null
  }
}

async function createCategory() {
  categoryError.value = ''
  if (!categoryDraft.name.trim() || !categoryDraft.slug.trim()) {
    categoryError.value = '请填写分类名称和分类标识'
    return
  }
  categorySaving.value = true
  try {
    const created = await adminApi.createCategory({
      name: categoryDraft.name.trim(),
      slug: categoryDraft.slug.trim(),
    })
    categories.value = await adminApi.listCategories()
    categoryDraft.name = ''
    categoryDraft.slug = ''
    if (form.categoryId === '') {
      form.categoryId = created.id
    }
    notify('success', `已新增分类「${created.name}」`)
  } catch (error) {
    if (!handleAuthError(error)) {
      categoryError.value = errorMessage(error)
    }
  } finally {
    categorySaving.value = false
  }
}

function skuSummary(product: AdminProduct): string {
  if (product.skus.length === 0) return '暂无规格'
  const labels = product.skus.slice(0, 2).map((sku) => sku.specLabel).join('、')
  const more = product.skus.length > 2 ? ' 等' : ''
  const enabled = product.skus.filter((sku) => sku.enabled).length
  return `${labels}${more} · ${enabled}/${product.skus.length} 个规格启用`
}

onMounted(async () => {
  try {
    session.value = await adminApi.me()
    await loadWorkspace()
  } catch (error) {
    if (!handleAuthError(error)) {
      authError.value = errorMessage(error)
    }
  } finally {
    checking.value = false
  }
})
</script>

<template>
  <div v-if="checking" class="auth-screen">
    <p class="muted">正在检查登录状态…</p>
  </div>

  <div v-else-if="!session" class="auth-screen">
    <form class="auth-card" @submit.prevent="login">
      <div class="brand">
        <span class="brand__mark">S</span>
        <div>
          <strong>SRE 商城 · 运营后台</strong>
          <span>商品与规格管理</span>
        </div>
      </div>
      <h1>登录</h1>
      <p class="muted">使用部署时配置的运营管理员账号登录。</p>
      <label class="field">
        <span>用户名</span>
        <input v-model="loginForm.username" autocomplete="username" maxlength="80" required />
      </label>
      <label class="field">
        <span>密码</span>
        <input v-model="loginForm.password" type="password" autocomplete="current-password" maxlength="200" required />
      </label>
      <p v-if="authError" class="alert alert--error">{{ authError }}</p>
      <button class="btn btn-primary btn-block" type="submit" :disabled="loggingIn">
        {{ loggingIn ? '登录中…' : '登录' }}
      </button>
      <p class="muted auth-card__foot"><a href="/">返回商城</a></p>
    </form>
  </div>

  <div v-else class="admin-page">
    <header class="site-header">
      <div class="site-header__inner">
        <div class="brand">
          <span class="brand__mark">S</span>
          <div>
            <strong>SRE 商城 · 运营后台</strong>
            <span>商品与规格管理</span>
          </div>
        </div>
        <nav class="site-nav">
          <span class="muted">当前账号：{{ session.username }}</span>
          <a class="btn btn-ghost" href="/" target="_blank" rel="noreferrer">查看商城</a>
          <button class="btn btn-ghost" type="button" @click="logout">退出</button>
        </nav>
      </div>
    </header>

    <main class="page-shell admin-shell">
      <p v-if="notice" class="alert" :class="noticeKind === 'success' ? 'alert--success' : 'alert--error'">
        {{ notice }}
      </p>
      <p v-if="listError" class="alert alert--error">
        {{ listError }}
        <button class="btn btn-link" type="button" @click="loadWorkspace">重试</button>
      </p>

      <div class="admin-grid">
        <section class="panel">
          <div class="panel__head">
            <div>
              <p class="eyebrow">CATALOG</p>
              <h1>{{ editingId === null ? '新建商品' : '编辑商品' }}</h1>
            </div>
            <button v-if="editingId !== null" class="btn btn-ghost" type="button" @click="resetForm">
              取消编辑
            </button>
          </div>

          <p v-if="formError" class="alert alert--error">{{ formError }}</p>

          <form class="stack" @submit.prevent="submitForm">
            <div class="field-row">
              <label class="field">
                <span>商品名称</span>
                <input v-model="form.name" maxlength="120" placeholder="例如：极光手机 X1" required />
              </label>
              <label class="field">
                <span>商品标识（slug）</span>
                <input v-model="form.slug" maxlength="140" placeholder="例如：aurora-x1" required />
              </label>
            </div>

            <label class="field">
              <span>分类</span>
              <select v-model="form.categoryId" required>
                <option v-if="form.categoryId === ''" value="" disabled>请选择分类</option>
                <option v-for="category in categories" :key="category.id" :value="category.id">
                  {{ category.name }}
                </option>
              </select>
            </label>

            <label class="field">
              <span>商品描述</span>
              <textarea v-model="form.description" rows="3" maxlength="5000" placeholder="展示在商城详情中的说明"></textarea>
            </label>

            <label class="field">
              <span>商品图片地址（可选）</span>
              <input
                v-model="form.imageUrl"
                maxlength="500"
                placeholder="/images/products/example.webp 或 https://..."
              />
              <small class="field-hint">支持站内 /images/ 路径或 HTTPS 图片地址；留空时商城显示图形占位。</small>
            </label>
            <img v-if="form.imageUrl" class="form-image-preview" :src="form.imageUrl" alt="商品图片预览" />

            <div class="sku-editor">
              <div class="sku-editor__head">
                <h2>商品规格</h2>
                <button class="btn btn-ghost" type="button" @click="addSkuRow">+ 添加规格</button>
              </div>
              <div v-for="(row, index) in form.skus" :key="row.key" class="sku-row">
                <label class="field field--grow">
                  <span>规格名称</span>
                  <input v-model="row.specLabel" maxlength="120" placeholder="例如：曜石黑 / 256GB" required />
                </label>
                <label class="field">
                  <span>SKU 编码</span>
                  <input
                    v-model="row.skuCode"
                    maxlength="64"
                    placeholder="例如：AURORA-X1-256"
                    :disabled="row.id !== undefined"
                    required
                  />
                </label>
                <label class="field field--price">
                  <span>价格（元）</span>
                  <input v-model="row.priceYuan" inputmode="decimal" placeholder="3999.00" required />
                </label>
                <label class="checkbox">
                  <input v-model="row.enabled" type="checkbox" />
                  <span>启用</span>
                </label>
                <button
                  class="btn btn-ghost btn--danger-text"
                  type="button"
                  :disabled="form.skus.length === 1"
                  @click="removeSkuRow(index)"
                >
                  移除
                </button>
              </div>
              <p class="muted">草稿可任意编辑；上架状态下至少保留一个启用的规格。已有规格的 SKU 编码不可修改。</p>
            </div>

            <button class="btn btn-primary" type="submit" :disabled="saving">
              {{ saving ? '保存中…' : editingId === null ? '创建商品' : '保存修改' }}
            </button>
          </form>
        </section>

        <div class="admin-side">
          <section class="panel">
            <div class="panel__head">
              <div>
                <p class="eyebrow">CATEGORY</p>
                <h2>新增分类</h2>
              </div>
            </div>
            <form class="inline-form" @submit.prevent="createCategory">
              <input v-model="categoryDraft.name" maxlength="80" placeholder="分类名称" aria-label="分类名称" />
              <input v-model="categoryDraft.slug" maxlength="80" placeholder="分类标识，如 books" aria-label="分类标识" />
              <button class="btn btn-ghost" type="submit" :disabled="categorySaving">
                {{ categorySaving ? '保存中…' : '添加' }}
              </button>
            </form>
            <p v-if="categoryError" class="field-error">{{ categoryError }}</p>
          </section>

          <section class="panel">
            <div class="panel__head">
              <div>
                <p class="eyebrow">PRODUCTS</p>
                <h2>商品列表（{{ products.length }}）</h2>
              </div>
              <button class="btn btn-ghost" type="button" :disabled="listLoading" @click="loadWorkspace">
                {{ listLoading ? '刷新中…' : '刷新' }}
              </button>
            </div>

            <p v-if="!listLoading && products.length === 0" class="empty-inline">
              还没有商品，使用左侧表单创建第一个商品。
            </p>

            <ul v-else class="product-list">
              <li v-for="product in products" :key="product.id" class="product-row">
                <img
                  v-if="product.imageUrl"
                  class="product-row__thumb"
                  :src="product.imageUrl"
                  :alt="`${product.name} 缩略图`"
                  loading="lazy"
                />
                <div class="product-row__main">
                  <div class="product-row__title">
                    <strong>{{ product.name }}</strong>
                    <span class="badge" :class="product.status === 'PUBLISHED' ? 'badge--ok' : 'badge--draft'">
                      {{ product.status === 'PUBLISHED' ? '已上架' : '草稿' }}
                    </span>
                  </div>
                  <p class="muted">{{ product.categoryName }} · /{{ product.slug }}</p>
                  <p class="muted">{{ skuSummary(product) }}</p>
                </div>
                <div class="product-row__actions">
                  <button
                    v-if="product.status === 'PUBLISHED'"
                    class="btn btn-ghost"
                    type="button"
                    :disabled="busyProductId === product.id"
                    @click="togglePublish(product)"
                  >
                    {{ busyProductId === product.id ? '处理中…' : '下架' }}
                  </button>
                  <button
                    v-else
                    class="btn btn-primary"
                    type="button"
                    :disabled="busyProductId === product.id"
                    @click="togglePublish(product)"
                  >
                    {{ busyProductId === product.id ? '处理中…' : '上架' }}
                  </button>
                  <button class="btn btn-ghost" type="button" @click="startEdit(product)">编辑</button>
                </div>
              </li>
            </ul>
          </section>
        </div>
      </div>
    </main>
  </div>
</template>
