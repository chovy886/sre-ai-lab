<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { adminApi, ApiError } from '../shared/api'
import { errorMessage } from '../shared/format'
import type {
  AdminProduct,
  AdminSession,
  AuditEvent,
  Category,
  InventoryRow,
  OrderRefund,
  ProductPayload,
  ShopOrder,
} from '../shared/types'

interface SkuDraft {
  key: number
  id?: number
  skuCode: string
  specLabel: string
  priceYuan: string
  enabled: boolean
}

interface StockDraft {
  requestNo: string
  quantityDelta: string
  reason: string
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
const PRODUCT_PAGE_SIZE = 6
const currentProductPage = ref(1)
const listLoading = ref(false)
const listError = ref('')
const notice = ref('')
const noticeKind = ref<'success' | 'error'>('success')

type ProductPageItem = number | 'ellipsis-left' | 'ellipsis-right'

const productTotalPages = computed(() =>
  Math.max(1, Math.ceil(products.value.length / PRODUCT_PAGE_SIZE)),
)
const paginatedProducts = computed(() => {
  const start = (currentProductPage.value - 1) * PRODUCT_PAGE_SIZE
  return products.value.slice(start, start + PRODUCT_PAGE_SIZE)
})
const visibleProductPages = computed<ProductPageItem[]>(() => {
  const total = productTotalPages.value
  const current = currentProductPage.value
  if (total <= 7) {
    return Array.from({ length: total }, (_, index) => index + 1)
  }
  if (current <= 4) {
    return [1, 2, 3, 4, 5, 'ellipsis-right', total]
  }
  if (current >= total - 3) {
    return [1, 'ellipsis-left', total - 4, total - 3, total - 2, total - 1, total]
  }
  return [1, 'ellipsis-left', current - 1, current, current + 1, 'ellipsis-right', total]
})

watch(productTotalPages, (total) => {
  if (currentProductPage.value > total) {
    currentProductPage.value = total
  }
})

function goToProductPage(page: number) {
  currentProductPage.value = Math.min(Math.max(1, page), productTotalPages.value)
}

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

const inventory = ref<InventoryRow[]>([])
const inventorySearch = ref('')
const inventoryBusySku = ref<number | null>(null)
const stockDrafts = reactive<Record<number, StockDraft>>({})
const orders = ref<ShopOrder[]>([])
const selectedOrder = ref<ShopOrder | null>(null)
const ordersLoading = ref(false)
const ordersError = ref('')
const orderActionBusy = ref(false)
const shipCarrier = ref('')
const shipTrackingNo = ref('')
const shipNote = ref('')
const refundReviewNote = ref('')
const returnReceiveNote = ref('')
const auditEvents = ref<AuditEvent[]>([])
const auditLoading = ref(false)
const auditError = ref('')
const auditActionFilter = ref('')
const filteredInventory = computed(() => {
  const keyword = inventorySearch.value.trim().toLowerCase()
  if (!keyword) return inventory.value
  return inventory.value.filter((row) =>
    [row.productName, row.skuCode, row.specLabel].some((value) => value.toLowerCase().includes(keyword)),
  )
})

function notify(kind: 'success' | 'error', text: string) {
  noticeKind.value = kind
  notice.value = text
}

function handleAuthError(error: unknown): boolean {
  if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
    if (error.status === 403 || session.value) {
      authError.value = '当前会话不是运营管理员，请在这里使用 ADMIN 账号重新登录。'
    }
    session.value = null
    return true
  }
  return false
}

async function loadWorkspace() {
  listLoading.value = true
  listError.value = ''
  try {
    const [categoryList, productList, inventoryList, orderPage, auditPage] = await Promise.all([
      adminApi.listCategories(),
      adminApi.listProducts(),
      adminApi.listInventory(),
      adminApi.listOrders(0, 50),
      adminApi.listAuditEvents(0, 50),
    ])
    categories.value = categoryList
    products.value = productList
    currentProductPage.value = 1
    applyInventory(inventoryList)
    orders.value = orderPage.items
    auditEvents.value = auditPage.items
    if (selectedOrder.value) {
      selectedOrder.value = orderPage.items.find((order) => order.id === selectedOrder.value?.id) ?? null
    }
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

async function loadOrders() {
  ordersLoading.value = true
  ordersError.value = ''
  try {
    const page = await adminApi.listOrders(0, 50)
    orders.value = page.items
    if (selectedOrder.value) {
      selectedOrder.value = page.items.find((order) => order.id === selectedOrder.value?.id) ?? null
    }
  } catch (error) {
    if (!handleAuthError(error)) ordersError.value = errorMessage(error)
  } finally {
    ordersLoading.value = false
  }
}

async function viewOrder(order: ShopOrder) {
  if (selectedOrder.value?.id !== order.id) resetOrderActionDrafts()
  ordersError.value = ''
  try {
    selectedOrder.value = await adminApi.getOrder(order.id)
  } catch (error) {
    if (!handleAuthError(error)) ordersError.value = errorMessage(error)
  }
}

function resetOrderActionDrafts() {
  shipCarrier.value = ''
  shipTrackingNo.value = ''
  shipNote.value = ''
  refundReviewNote.value = ''
  returnReceiveNote.value = ''
}

function replaceOrder(updated: ShopOrder) {
  orders.value = orders.value.map((order) => (order.id === updated.id ? updated : order))
  if (selectedOrder.value?.id === updated.id) selectedOrder.value = updated
}

function isActiveRefund(refund: OrderRefund | null): boolean {
  return refund?.status === 'REQUESTED' || refund?.status === 'WAITING_RETURN'
}

function refundStatusLabel(status: OrderRefund['status']): string {
  return {
    REQUESTED: '待审核',
    WAITING_RETURN: '待退货',
    SUCCEEDED: '已退款',
    REJECTED: '已驳回',
  }[status]
}

function auditActionLabel(action: string): string {
  return {
    ORDER_CREATED: '订单创建',
    PAYMENT_SUCCEEDED: '支付成功',
    PAYMENT_FAILED: '支付失败',
    ORDER_CANCELLED: '买家取消',
    ORDER_EXPIRED: '超时关闭',
    INVENTORY_ADJUSTED: '库存调整',
    SHIPMENT_CREATED: '订单发货',
    ORDER_RECEIVED: '确认收货',
    REFUND_REQUESTED: '申请退款',
    REFUND_APPROVED: '退款审核通过',
    REFUND_REJECTED: '退款驳回',
    REFUND_RETURN_SUBMITTED: '提交退货物流',
    REFUND_RETURN_RECEIVED: '退货确认入库',
    REFUND_COMPLETED: '退款完成',
  }[action] ?? action
}

function newRequestKey(prefix: string): string {
  const randomPart =
    typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(36).slice(2, 12)}`
  return `${prefix}-${randomPart}`
}

async function loadAuditEvents() {
  auditLoading.value = true
  auditError.value = ''
  try {
    const page = await adminApi.listAuditEvents(0, 50, {
      action: auditActionFilter.value || undefined,
    })
    auditEvents.value = page.items
  } catch (error) {
    if (!handleAuthError(error)) auditError.value = errorMessage(error)
  } finally {
    auditLoading.value = false
  }
}

async function shipSelectedOrder(order: ShopOrder) {
  const carrier = shipCarrier.value.trim()
  const trackingNo = shipTrackingNo.value.trim()
  if (!carrier || !trackingNo) {
    ordersError.value = '请填写物流公司和物流单号'
    return
  }
  orderActionBusy.value = true
  ordersError.value = ''
  try {
    const updated = await adminApi.shipOrder(
      order.id,
      { carrier, trackingNo, note: shipNote.value.trim() },
      newRequestKey('ship'),
    )
    replaceOrder(updated)
    resetOrderActionDrafts()
    notify('success', `订单 ${updated.orderNo} 已发货，物流 ${carrier} / ${trackingNo}`)
    await loadAuditEvents()
  } catch (error) {
    if (!handleAuthError(error)) ordersError.value = errorMessage(error)
  } finally {
    orderActionBusy.value = false
  }
}

async function approveSelectedRefund(refund: OrderRefund | null) {
  if (!refund) return
  orderActionBusy.value = true
  ordersError.value = ''
  try {
    const result = await adminApi.approveRefund(
      refund.id,
      refundReviewNote.value.trim(),
      newRequestKey('refund-approve'),
    )
    replaceOrder(result.order)
    refundReviewNote.value = ''
    notify(
      'success',
      result.refund.status === 'SUCCEEDED'
        ? '未发货订单已全额退款并回补库存'
        : '退款审核通过，等待买家提交退货物流',
    )
    await loadAuditEvents()
  } catch (error) {
    if (!handleAuthError(error)) ordersError.value = errorMessage(error)
  } finally {
    orderActionBusy.value = false
  }
}

async function rejectSelectedRefund(refund: OrderRefund | null) {
  if (!refund) return
  const note = refundReviewNote.value.trim()
  if (!note) {
    ordersError.value = '请填写驳回原因'
    return
  }
  orderActionBusy.value = true
  ordersError.value = ''
  try {
    const result = await adminApi.rejectRefund(
      refund.id,
      note,
      newRequestKey('refund-reject'),
    )
    replaceOrder(result.order)
    refundReviewNote.value = ''
    notify('success', '退款申请已驳回，买家可补充原因后重新申请')
    await loadAuditEvents()
  } catch (error) {
    if (!handleAuthError(error)) ordersError.value = errorMessage(error)
  } finally {
    orderActionBusy.value = false
  }
}

async function receiveSelectedReturn(refund: OrderRefund | null) {
  if (!refund) return
  orderActionBusy.value = true
  ordersError.value = ''
  try {
    const result = await adminApi.receiveReturn(
      refund.id,
      returnReceiveNote.value.trim(),
      newRequestKey('return-receive'),
    )
    replaceOrder(result.order)
    returnReceiveNote.value = ''
    notify('success', '退货已确认入库，全额退款完成并回补库存')
    await loadAuditEvents()
  } catch (error) {
    if (!handleAuthError(error)) ordersError.value = errorMessage(error)
  } finally {
    orderActionBusy.value = false
  }
}

function statusLabel(status: ShopOrder['status']): string {
  return {
    PENDING_PAYMENT: '待支付',
    PAID: '已支付',
    CANCELLED: '已取消',
    SHIPPED: '已发货',
    COMPLETED: '已完成',
    REFUNDED: '已退款',
  }[status]
}

function newStockRequestNo(): string {
  const randomPart =
    typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(36).slice(2, 12)}`
  return `stock-${randomPart}`
}

function newStockDraft(): StockDraft {
  return { requestNo: newStockRequestNo(), quantityDelta: '', reason: '' }
}

function applyInventory(rows: InventoryRow[]) {
  inventory.value = rows
  for (const row of rows) {
    if (!stockDrafts[row.skuId]) {
      stockDrafts[row.skuId] = newStockDraft()
    }
  }
}

function resetStockDraft(skuId: number) {
  stockDrafts[skuId] = newStockDraft()
}

async function adjustStock(row: InventoryRow) {
  const draft = stockDrafts[row.skuId]
  const delta = Number(draft.quantityDelta)
  if (
    draft.quantityDelta.trim() === '' ||
    !Number.isInteger(delta) ||
    delta === 0 ||
    delta < -1_000_000 ||
    delta > 1_000_000
  ) {
    notify('error', '库存增量必须是非零整数，单次范围 -1000000～1000000')
    return
  }
  if (!draft.reason.trim()) {
    notify('error', '请填写库存调整原因')
    return
  }
  inventoryBusySku.value = row.skuId
  notice.value = ''
  try {
    const result = await adminApi.adjustInventory(row.skuId, {
      requestNo: draft.requestNo.trim(),
      quantityDelta: delta,
      reason: draft.reason.trim(),
    })
    const freshRows = await adminApi.listInventory()
    delete stockDrafts[row.skuId]
    applyInventory(freshRows)
    notify(
      'success',
      `「${row.productName} · ${row.specLabel}」库存 ${result.availableBefore} → ${result.availableAfter}，请求号 ${result.requestNo} 只入账一次。`,
    )
  } catch (error) {
    if (!handleAuthError(error)) {
      notify('error', `${errorMessage(error)}。请求号和历史内容已保留，可直接重试或生成新请求号。`)
    }
  } finally {
    inventoryBusySku.value = null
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
  currentProductPage.value = 1
  inventory.value = []
  orders.value = []
  selectedOrder.value = null
  auditEvents.value = []
  auditActionFilter.value = ''
  resetOrderActionDrafts()
  Object.keys(stockDrafts).forEach((key) => delete stockDrafts[Number(key)])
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
    currentProductPage.value = 1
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
          <span>商品 · 订单 · 审计</span>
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
            <span>商品 · 订单 · 审计</span>
          </div>
        </div>
        <nav class="site-nav">
          <span class="muted">当前身份：ADMIN · {{ session.username }}</span>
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

      <nav class="admin-quick-nav" aria-label="运营后台快捷导航">
        <span class="admin-quick-nav__label">快速定位</span>
        <div class="admin-quick-links">
          <a class="btn btn-ghost btn--compact" href="#products-panel">
            商品列表
            <span class="admin-quick-count">{{ products.length }}</span>
          </a>
          <a class="btn btn-ghost btn--compact" href="#inventory-panel">
            库存调整
            <span class="admin-quick-count">{{ inventory.length }}</span>
          </a>
          <a class="btn btn-ghost btn--compact" href="#orders-panel">
            订单与售后
            <span class="admin-quick-count">{{ orders.length }}</span>
          </a>
          <a class="btn btn-ghost btn--compact" href="#audit-panel">
            运营审计
            <span class="admin-quick-count">{{ auditEvents.length }}</span>
          </a>
        </div>
      </nav>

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
              <p class="muted">
                草稿可任意编辑；上架状态下至少保留一个启用的规格。已有规格的 SKU 编码不可修改。移除规格会停用并保留原 ID、库存与交易历史，勾选“启用”可恢复销售。
              </p>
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

          <section id="products-panel" class="panel admin-section-anchor">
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
              <li v-for="product in paginatedProducts" :key="product.id" class="product-row">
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

            <nav v-if="products.length > 0" class="product-pagination" aria-label="商品列表分页">
              <span class="product-pagination__summary muted">
                第 {{ currentProductPage }} / {{ productTotalPages }} 页，共 {{ products.length }} 件
              </span>

              <div v-if="productTotalPages > 1" class="product-pagination__controls">
                <button
                  class="btn btn-ghost btn--compact"
                  type="button"
                  :disabled="currentProductPage === 1"
                  @click="goToProductPage(currentProductPage - 1)"
                >
                  上一页
                </button>

                <template v-for="item in visibleProductPages" :key="item">
                  <button
                    v-if="typeof item === 'number'"
                    class="btn btn--compact"
                    :class="item === currentProductPage ? 'btn-primary' : 'btn-ghost'"
                    type="button"
                    :aria-current="item === currentProductPage ? 'page' : undefined"
                    :aria-label="`第 ${item} 页`"
                    @click="goToProductPage(item)"
                  >
                    {{ item }}
                  </button>
                  <span v-else class="product-pagination__ellipsis" aria-hidden="true">…</span>
                </template>

                <button
                  class="btn btn-ghost btn--compact"
                  type="button"
                  :disabled="currentProductPage === productTotalPages"
                  @click="goToProductPage(currentProductPage + 1)"
                >
                  下一页
                </button>
              </div>
            </nav>
          </section>
        </div>
      </div>

      <section id="inventory-panel" class="panel inventory-panel admin-section-anchor">
        <div class="panel__head inventory-head">
          <div>
            <p class="eyebrow">INVENTORY</p>
            <h2>库存调整（{{ inventory.length }} 个规格）</h2>
            <p class="muted">
              增量写入库存流水；同一请求号重试只生效一次，同号改内容会被拒绝。库存初始为零，补货后才可购买。
            </p>
          </div>
          <div class="inventory-tools">
            <input
              v-model="inventorySearch"
              type="search"
              maxlength="100"
              placeholder="搜索商品、SKU 或规格"
              aria-label="搜索库存"
            />
            <button class="btn btn-ghost" type="button" :disabled="listLoading" @click="loadWorkspace">
              {{ listLoading ? '刷新中…' : '刷新库存' }}
            </button>
          </div>
        </div>

        <p v-if="!listLoading && filteredInventory.length === 0" class="empty-inline">没有匹配的库存规格。</p>

        <div v-else class="inventory-table-wrap">
          <table class="inventory-table">
            <thead>
              <tr>
                <th>商品与规格</th>
                <th>状态</th>
                <th class="inventory-number">可用</th>
                <th class="inventory-number">预留</th>
                <th>调整请求号（重试时复用）</th>
                <th>增量</th>
                <th>原因</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in filteredInventory" :key="row.skuId" class="inventory-row">
                <td>
                  <strong>{{ row.productName }}</strong>
                  <span>{{ row.specLabel }} · {{ row.skuCode }}</span>
                  <small>SKU #{{ row.skuId }}</small>
                </td>
                <td>
                  <div class="inventory-flags">
                    <span class="badge" :class="row.productStatus === 'PUBLISHED' ? 'badge--ok' : 'badge--draft'">
                      {{ row.productStatus === 'PUBLISHED' ? '已上架' : '草稿' }}
                    </span>
                    <span v-if="!row.skuEnabled" class="badge badge--draft">规格已停用</span>
                  </div>
                </td>
                <td class="inventory-number inventory-stock">{{ row.available }}</td>
                <td class="inventory-number">{{ row.reserved }}</td>
                <td>
                  <input
                    v-model="stockDrafts[row.skuId].requestNo"
                    class="inventory-input inventory-input--request"
                    maxlength="80"
                    aria-label="库存调整请求号"
                  />
                </td>
                <td>
                  <input
                    v-model="stockDrafts[row.skuId].quantityDelta"
                    class="inventory-input inventory-input--delta"
                    inputmode="numeric"
                    placeholder="+10 / -2"
                    aria-label="库存增量"
                  />
                </td>
                <td>
                  <input
                    v-model="stockDrafts[row.skuId].reason"
                    class="inventory-input"
                    maxlength="240"
                    placeholder="首次入库 / 盘点纠错"
                    aria-label="调整原因"
                  />
                </td>
                <td>
                  <div class="inventory-actions">
                    <button
                      class="btn btn-primary"
                      type="button"
                      :disabled="inventoryBusySku === row.skuId"
                      @click="adjustStock(row)"
                    >
                      {{ inventoryBusySku === row.skuId ? '提交中…' : '调整' }}
                    </button>
                    <button
                      class="btn btn-link"
                      type="button"
                      :disabled="inventoryBusySku === row.skuId"
                      title="服务端已受理但页面未收到结果时，可先复用原请求号重试；确认内容需要改变时再生成新号"
                      @click="resetStockDraft(row.skuId)"
                    >
                      新请求号
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section id="orders-panel" class="panel inventory-panel admin-section-anchor">
        <div class="panel__head inventory-head">
          <div>
            <p class="eyebrow">ORDERS · FULFILLMENT · AFTER-SALES</p>
            <h2>订单与售后（{{ orders.length }} 笔）</h2>
            <p class="muted">
              查看订单与地址快照，办理整单发货、退款审核、退货入库；处理中的退款会阻止发货和确认收货。
            </p>
          </div>
          <button class="btn btn-ghost" type="button" :disabled="ordersLoading" @click="loadOrders">
            {{ ordersLoading ? '刷新中…' : '刷新订单' }}
          </button>
        </div>
        <p v-if="ordersError" class="alert alert--error">{{ ordersError }}</p>
        <p v-if="!ordersLoading && orders.length === 0" class="empty-inline">尚无买家订单。</p>
        <div v-else class="order-list">
          <button
            v-for="order in orders"
            :key="order.id"
            type="button"
            class="order-row"
            :class="{ 'order-row--active': selectedOrder?.id === order.id }"
            @click="viewOrder(order)"
          >
            <span>
              <strong>{{ order.orderNo }}</strong>
              <small>买家 {{ order.customerUsername }} · 订单 #{{ order.id }}</small>
            </span>
            <span class="order-status" :class="`order-status--${order.status.toLowerCase()}`">
              {{ statusLabel(order.status) }}
            </span>
            <strong>¥ {{ (order.totalAmountCents / 100).toFixed(2) }}</strong>
          </button>
        </div>
        <article v-if="selectedOrder" class="order-detail">
          <div class="order-detail__head">
            <div>
              <p class="eyebrow">ORDER SNAPSHOT</p>
              <h3>{{ selectedOrder.orderNo }}</h3>
              <span class="order-status" :class="`order-status--${selectedOrder.status.toLowerCase()}`">
                {{ statusLabel(selectedOrder.status) }}
              </span>
            </div>
            <div class="muted">买家 {{ selectedOrder.customerUsername }} · ID {{ selectedOrder.customerId }}</div>
          </div>
          <div class="order-address">
            <strong>{{ selectedOrder.recipientName }} · {{ selectedOrder.phone }}</strong>
            <span>
              {{ selectedOrder.province }} {{ selectedOrder.city }} {{ selectedOrder.district }}
              {{ selectedOrder.detailAddress }} · 地址快照 v{{ selectedOrder.addressVersion }}
            </span>
          </div>

          <form
            v-if="selectedOrder.status === 'PAID' && !isActiveRefund(selectedOrder.refund)"
            class="after-sales-form after-sales-form--admin"
            @submit.prevent="shipSelectedOrder(selectedOrder)"
          >
            <label class="field">
              <span>物流公司</span>
              <input v-model="shipCarrier" maxlength="60" placeholder="例如：顺丰模拟" required />
            </label>
            <label class="field">
              <span>物流单号</span>
              <input v-model="shipTrackingNo" maxlength="100" placeholder="填写本次发货物流单号" required />
            </label>
            <label class="field field--grow">
              <span>发货备注</span>
              <input v-model="shipNote" maxlength="240" placeholder="选填" />
            </label>
            <button class="btn btn-primary" type="submit" :disabled="orderActionBusy">
              {{ orderActionBusy ? '处理中…' : '确认发货' }}
            </button>
          </form>

          <section v-if="selectedOrder.shipment" class="after-sales-card">
            <div class="after-sales-card__head">
              <div>
                <p class="eyebrow">SHIPMENT SNAPSHOT</p>
                <h4>物流履约</h4>
              </div>
              <span class="badge" :class="selectedOrder.shipment.receivedAt ? 'badge--ok' : 'badge--draft'">
                {{ selectedOrder.shipment.receivedAt ? '买家已收货' : '运输中' }}
              </span>
            </div>
            <dl class="order-facts">
              <div><dt>物流公司</dt><dd>{{ selectedOrder.shipment.carrier }}</dd></div>
              <div><dt>物流单号</dt><dd>{{ selectedOrder.shipment.trackingNo }}</dd></div>
              <div>
                <dt>发货时间</dt>
                <dd>{{ new Date(selectedOrder.shipment.shippedAt).toLocaleString('zh-CN', { hour12: false }) }}</dd>
              </div>
              <div v-if="selectedOrder.shipment.receivedAt">
                <dt>确认收货</dt>
                <dd>{{ new Date(selectedOrder.shipment.receivedAt).toLocaleString('zh-CN', { hour12: false }) }}</dd>
              </div>
            </dl>
            <p v-if="selectedOrder.shipment.note" class="muted">{{ selectedOrder.shipment.note }}</p>
          </section>

          <section class="after-sales-card">
            <div class="after-sales-card__head">
              <div>
                <p class="eyebrow">REFUND & RETURN</p>
                <h4>整单退款</h4>
              </div>
              <span
                v-if="selectedOrder.refund"
                class="badge"
                :class="selectedOrder.refund.status === 'SUCCEEDED' ? 'badge--ok' : 'badge--draft'"
              >
                {{ refundStatusLabel(selectedOrder.refund.status) }}
              </span>
            </div>
            <p v-if="!selectedOrder.refund" class="muted">买家尚未提交退款申请。</p>
            <template v-if="selectedOrder.refund">
              <div class="refund-summary">
                <strong>退款金额 ¥ {{ (selectedOrder.refund.amountCents / 100).toFixed(2) }}</strong>
                <span>买家原因：{{ selectedOrder.refund.reason }}</span>
                <small v-if="selectedOrder.refund.reviewNote">
                  审核记录：{{ selectedOrder.refund.reviewNote }}
                </small>
              </div>

              <form
                v-if="selectedOrder.refund.status === 'REQUESTED'"
                class="after-sales-form after-sales-form--review"
                @submit.prevent
              >
                <label class="field field--grow">
                  <span>审核/驳回说明</span>
                  <input
                    v-model="refundReviewNote"
                    maxlength="500"
                    placeholder="同意退货时可选填；驳回时必须填写原因"
                  />
                </label>
                <button
                  class="btn btn-primary"
                  type="button"
                  :disabled="orderActionBusy"
                  @click="approveSelectedRefund(selectedOrder.refund)"
                >
                  同意退款
                </button>
                <button
                  class="btn btn-ghost btn--danger-text"
                  type="button"
                  :disabled="orderActionBusy"
                  @click="rejectSelectedRefund(selectedOrder.refund)"
                >
                  驳回申请
                </button>
              </form>

              <div
                v-if="selectedOrder.refund.status === 'WAITING_RETURN' && selectedOrder.refund.returnSubmittedAt"
                class="return-summary"
              >
                <strong>买家退货物流已提交</strong>
                <span>
                  {{ selectedOrder.refund.returnCarrier }} · {{ selectedOrder.refund.returnTrackingNo }}
                </span>
                <small>
                  提交时间：
                  {{ new Date(selectedOrder.refund.returnSubmittedAt).toLocaleString('zh-CN', { hour12: false }) }}
                </small>
                <p v-if="selectedOrder.refund.returnNote" class="muted">
                  {{ selectedOrder.refund.returnNote }}
                </p>
                <form class="after-sales-form after-sales-form--review" @submit.prevent="receiveSelectedReturn(selectedOrder.refund)">
                  <label class="field field--grow">
                    <span>入库验收备注</span>
                    <input v-model="returnReceiveNote" maxlength="500" placeholder="选填，例如：原包装完整" />
                  </label>
                  <button class="btn btn-primary" type="submit" :disabled="orderActionBusy">
                    {{ orderActionBusy ? '处理中…' : '确认退货入库并退款' }}
                  </button>
                </form>
              </div>
              <p
                v-else-if="selectedOrder.refund.status === 'WAITING_RETURN'"
                class="refund-hint"
              >
                已同意退款，等待买家提交退货物流；买家提交前不会回补库存。
              </p>
              <p v-if="selectedOrder.refund.status === 'REJECTED'" class="refund-hint">
                已驳回；买家补充原因后可重新提交，原申请与本次审核均保留审计记录。
              </p>
              <p v-if="selectedOrder.refund.status === 'SUCCEEDED'" class="alert alert--success">
                全额退款已完成，库存只回补一次。
              </p>
            </template>
          </section>

          <div class="order-item-list">
            <div v-for="item in selectedOrder.items" :key="item.skuId" class="order-item">
              <span class="cart-row__placeholder">{{ item.productName.slice(0, 1) }}</span>
              <div class="order-item__main">
                <strong>{{ item.productName }}</strong>
                <span>{{ item.specLabel }} · {{ item.skuCode }} · SKU #{{ item.skuId }}</span>
              </div>
              <span>¥ {{ (item.unitPriceCents / 100).toFixed(2) }} × {{ item.quantity }}</span>
              <strong>¥ {{ (item.lineTotalCents / 100).toFixed(2) }}</strong>
            </div>
          </div>
          <div class="order-detail__total">
            <span>订单总额 · 截止 {{ new Date(selectedOrder.expiresAt).toLocaleString('zh-CN', { hour12: false }) }}</span>
            <strong>¥ {{ (selectedOrder.totalAmountCents / 100).toFixed(2) }}</strong>
          </div>
        </article>
      </section>

      <section id="audit-panel" class="panel inventory-panel admin-section-anchor">
        <div class="panel__head inventory-head">
          <div>
            <p class="eyebrow">AUDIT TRAIL</p>
            <h2>运营审计（最近 {{ auditEvents.length }} 条）</h2>
            <p class="muted">
              记录订单、支付、库存、发货与退款状态变化；变更摘要不包含地址、联系方式、密码或令牌。
            </p>
          </div>
          <div class="inventory-tools">
            <select v-model="auditActionFilter" aria-label="筛选审计动作" @change="loadAuditEvents">
              <option value="">全部动作</option>
              <option value="ORDER_CREATED">订单创建</option>
              <option value="PAYMENT_SUCCEEDED">支付成功</option>
              <option value="PAYMENT_FAILED">支付失败</option>
              <option value="ORDER_CANCELLED">买家取消</option>
              <option value="ORDER_EXPIRED">超时关闭</option>
              <option value="INVENTORY_ADJUSTED">库存调整</option>
              <option value="SHIPMENT_CREATED">订单发货</option>
              <option value="ORDER_RECEIVED">确认收货</option>
              <option value="REFUND_REQUESTED">申请退款</option>
              <option value="REFUND_APPROVED">退款审核通过</option>
              <option value="REFUND_REJECTED">退款驳回</option>
              <option value="REFUND_RETURN_SUBMITTED">提交退货物流</option>
              <option value="REFUND_RETURN_RECEIVED">退货确认入库</option>
              <option value="REFUND_COMPLETED">退款完成</option>
            </select>
            <button class="btn btn-ghost" type="button" :disabled="auditLoading" @click="loadAuditEvents">
              {{ auditLoading ? '刷新中…' : '刷新审计' }}
            </button>
          </div>
        </div>
        <p v-if="auditError" class="alert alert--error">{{ auditError }}</p>
        <p v-if="!auditLoading && auditEvents.length === 0" class="empty-inline">暂无匹配的审计记录。</p>
        <div v-else class="audit-list">
          <article v-for="event in auditEvents" :key="event.id" class="audit-row">
            <span class="audit-row__time">
              {{ new Date(event.createdAt).toLocaleString('zh-CN', { hour12: false }) }}
            </span>
            <span class="audit-row__action">{{ auditActionLabel(event.action) }}</span>
            <div class="audit-row__body">
              <strong>{{ event.changeSummary }}</strong>
              <small>
                {{ event.actorRole }} / {{ event.actorId }} · {{ event.targetType }} #{{ event.targetId }}
                <template v-if="event.requestId"> · 请求 {{ event.requestId }}</template>
              </small>
            </div>
          </article>
        </div>
      </section>
    </main>
  </div>
</template>
