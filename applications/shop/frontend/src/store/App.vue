<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ApiError, customerApi, storeApi } from '../shared/api'
import { errorMessage, formatPrice } from '../shared/format'
import type {
  CustomerAddress,
  CustomerAddressPayload,
  CustomerCart,
  CustomerSession,
  CheckoutPreview,
  OrderRefund,
  ShopOrder,
  StoreCategory,
  StoreProductCard,
  StoreProductDetail,
  StoreSku,
} from '../shared/types'

type AccountModal = '' | 'auth' | 'addresses' | 'cart' | 'checkout' | 'orders'

const categories = ref<StoreCategory[]>([])
const products = ref<StoreProductCard[]>([])
const activeCategory = ref('')
const loading = ref(false)
const error = ref('')

const detail = ref<StoreProductDetail | null>(null)
const detailSlug = ref('')
const detailLoading = ref(false)
const detailError = ref('')
const detailNotice = ref('')

const session = ref<CustomerSession | null>(null)
const accountModal = ref<AccountModal>('')
const authMode = ref<'login' | 'register'>('login')
const authHint = ref('')
const authError = ref('')
const authBusy = ref(false)
const authForm = reactive({ username: '', password: '', confirmPassword: '' })
const pendingSkuId = ref<number | null>(null)

const addresses = ref<CustomerAddress[]>([])
const addressBusy = ref(false)
const addressError = ref('')
const addressNotice = ref('')
const editingAddressId = ref<number | null>(null)
const addressForm = reactive({
  recipientName: '',
  phone: '',
  province: '',
  city: '',
  district: '',
  detailAddress: '',
})

const emptyCart = (): CustomerCart => ({ items: [], totalQuantity: 0, totalPriceCents: 0 })
const cart = ref<CustomerCart>(emptyCart())
const cartBusySku = ref<number | null>(null)
const cartError = ref('')
const cartNotice = ref('')
const cartDraft = reactive<Record<number, number>>({})

const selectedAddressId = ref<number | null>(null)
const checkoutPreview = ref<CheckoutPreview | null>(null)
const checkoutBusy = ref(false)
const checkoutError = ref('')
const checkoutNotice = ref('')
let checkoutIdempotencyKey = ''

const orders = ref<ShopOrder[]>([])
const selectedOrder = ref<ShopOrder | null>(null)
const ordersBusy = ref(false)
const ordersError = ref('')
const ordersNotice = ref('')
const paymentBusyOrderId = ref<number | null>(null)
const afterSalesBusy = ref(false)
const refundReason = ref('')
const returnCarrier = ref('')
const returnTrackingNo = ref('')
const returnNote = ref('')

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

function stockLabel(sku: StoreSku): string {
  if (sku.availableStock <= 0) return '暂时缺货'
  if (sku.availableStock < 10) return `仅剩 ${sku.availableStock} 件`
  return `库存 ${sku.availableStock} 件`
}

async function openDetail(product: StoreProductCard) {
  detailSlug.value = product.slug
  detail.value = null
  detailError.value = ''
  detailNotice.value = ''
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
  detailNotice.value = ''
  detailLoading.value = false
}

function isCustomerSession(cause: unknown): boolean {
  return cause instanceof ApiError && (cause.status === 401 || cause.status === 403)
}

function clearCustomerState() {
  session.value = null
  addresses.value = []
  cart.value = emptyCart()
  orders.value = []
  selectedOrder.value = null
  checkoutPreview.value = null
  Object.keys(cartDraft).forEach((key) => delete cartDraft[Number(key)])
}

function openAuth(mode: 'login' | 'register' = 'login', hint = '') {
  authMode.value = mode
  authHint.value = hint
  authError.value = ''
  authForm.password = ''
  authForm.confirmPassword = ''
  accountModal.value = 'auth'
}

function openAddresses() {
  if (!session.value) {
    openAuth('login', '登录后可以保存和管理自己的收货地址。')
    return
  }
  resetAddressForm()
  addressNotice.value = ''
  accountModal.value = 'addresses'
}

function openCart() {
  if (!session.value) {
    openAuth('login', '登录后可以跨会话保留购物车。')
    return
  }
  cartError.value = ''
  cartNotice.value = ''
  accountModal.value = 'cart'
}

async function openOrders() {
  if (!session.value) {
    openAuth('login', '登录后可以查看订单、模拟支付和取消待支付订单。')
    return
  }
  accountModal.value = 'orders'
  ordersError.value = ''
  ordersNotice.value = ''
  await loadOrders()
}

async function loadOrders() {
  ordersBusy.value = true
  ordersError.value = ''
  try {
    const result = await customerApi.listOrders(0, 50)
    orders.value = result.items
    if (selectedOrder.value) {
      selectedOrder.value = result.items.find((order) => order.id === selectedOrder.value?.id) ?? null
    }
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
    }
  } finally {
    ordersBusy.value = false
  }
}

async function viewOrder(order: ShopOrder) {
  if (selectedOrder.value?.id !== order.id) resetAfterSalesDraft()
  selectedOrder.value = order
  ordersError.value = ''
  try {
    replaceOrder(await customerApi.getOrder(order.id))
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
    }
  }
}

function checkoutItems() {
  return cart.value.items.map((item) => ({ skuId: item.skuId, quantity: item.quantity }))
}

async function openCheckout() {
  if (!session.value || cart.value.items.length === 0) return
  if (addresses.value.length === 0) {
    resetAddressForm()
    addressNotice.value = '请先保存收货地址，再返回购物车结算。'
    accountModal.value = 'addresses'
    return
  }
  selectedAddressId.value = addresses.value[0].id
  accountModal.value = 'checkout'
  checkoutIdempotencyKey = ''
  await refreshCheckoutPreview()
}

async function refreshCheckoutPreview() {
  if (!selectedAddressId.value || cart.value.items.length === 0) return
  checkoutBusy.value = true
  checkoutError.value = ''
  checkoutNotice.value = ''
  checkoutPreview.value = null
  checkoutIdempotencyKey = ''
  try {
    checkoutPreview.value = await customerApi.previewCheckout(selectedAddressId.value, checkoutItems())
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      checkoutError.value = errorMessage(cause)
    }
  } finally {
    checkoutBusy.value = false
  }
}

async function confirmCheckout() {
  const preview = checkoutPreview.value
  if (!preview || !selectedAddressId.value) return
  if (preview.lines.some((line) => !line.purchasable)) {
    checkoutError.value = '报价中有已下架或库存不足的商品，请返回购物车调整。'
    return
  }
  checkoutBusy.value = true
  checkoutError.value = ''
  checkoutNotice.value = ''
  if (!checkoutIdempotencyKey) checkoutIdempotencyKey = newRequestKey('order')
  try {
    const created = await customerApi.createOrder(
      {
        addressId: selectedAddressId.value,
        items: preview.lines.map((line) => ({ skuId: line.skuId, quantity: line.quantity })),
        expectedTotalCents: preview.totalAmountCents,
        quoteFingerprint: preview.quoteFingerprint,
      },
      checkoutIdempotencyKey,
    )
    selectedOrder.value = created
    orders.value = [created, ...orders.value.filter((order) => order.id !== created.id)]
    checkoutPreview.value = null
    checkoutIdempotencyKey = ''
    try {
      applyCart(await customerApi.getCart())
      addresses.value = await customerApi.listAddresses()
    } catch {
      // The order is already committed. A later refresh reconciles the local cart/address cache.
    }
    ordersNotice.value = `订单 ${created.orderNo} 已创建，库存已为本订单预留。`
    accountModal.value = 'orders'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      if (cause instanceof ApiError && cause.code === 'PRICE_CHANGED') checkoutIdempotencyKey = ''
      checkoutError.value = errorMessage(cause)
    }
  } finally {
    checkoutBusy.value = false
  }
}

async function payOrder(order: ShopOrder, outcome: 'SUCCESS' | 'FAILED') {
  paymentBusyOrderId.value = order.id
  ordersError.value = ''
  ordersNotice.value = ''
  const reference = `${outcome === 'SUCCESS' ? 'MOCK-PAY' : 'MOCK-DECLINE'}-${Date.now()}`
  try {
    const result = await customerApi.payOrder(
      order.id,
      outcome,
      reference,
      newRequestKey('pay'),
    )
    replaceOrder(result.order)
    ordersNotice.value =
      result.result === 'SUCCESS'
        ? `模拟支付成功 · ${result.attemptNo}`
        : `模拟支付失败 · ${result.attemptNo}，订单仍可继续支付或取消`
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
      try {
        replaceOrder(await customerApi.getOrder(order.id))
      } catch {
        // Keep the last known order when the refresh also fails.
      }
    }
  } finally {
    paymentBusyOrderId.value = null
  }
}

async function cancelOrder(order: ShopOrder) {
  if (!window.confirm(`确定取消订单 ${order.orderNo} 吗？预留库存会立即释放。`)) return
  paymentBusyOrderId.value = order.id
  ordersError.value = ''
  ordersNotice.value = ''
  try {
    replaceOrder(await customerApi.cancelOrder(order.id))
    ordersNotice.value = '订单已取消，预占库存已释放'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
    }
  } finally {
    paymentBusyOrderId.value = null
  }
}

function resetAfterSalesDraft() {
  refundReason.value = ''
  returnCarrier.value = ''
  returnTrackingNo.value = ''
  returnNote.value = ''
}

function isActiveRefund(refund: OrderRefund | null): boolean {
  return refund?.status === 'REQUESTED' || refund?.status === 'WAITING_RETURN'
}

function canRequestRefund(order: ShopOrder): boolean {
  return (
    ['PAID', 'SHIPPED', 'COMPLETED'].includes(order.status) &&
    (!order.refund || order.refund.status === 'REJECTED')
  )
}

function refundStatusLabel(status: OrderRefund['status']): string {
  return {
    REQUESTED: '等待运营审核',
    WAITING_RETURN: '等待退回商品',
    SUCCEEDED: '退款完成',
    REJECTED: '申请已驳回',
  }[status]
}

async function confirmReceipt(order: ShopOrder) {
  if (!window.confirm(`确认已经收到订单 ${order.orderNo} 的全部商品吗？`)) return
  afterSalesBusy.value = true
  ordersError.value = ''
  ordersNotice.value = ''
  try {
    replaceOrder(await customerApi.confirmReceipt(order.id, newRequestKey('receive')))
    ordersNotice.value = '已确认收货，订单已完成'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
    }
  } finally {
    afterSalesBusy.value = false
  }
}

async function requestRefund(order: ShopOrder) {
  const reason = refundReason.value.trim()
  if (!reason) {
    ordersError.value = '请填写退款原因'
    return
  }
  afterSalesBusy.value = true
  ordersError.value = ''
  ordersNotice.value = ''
  try {
    const result = await customerApi.requestRefund(order.id, reason, newRequestKey('refund'))
    replaceOrder(result.order)
    refundReason.value = ''
    ordersNotice.value =
      result.refund.status === 'SUCCEEDED'
        ? '该订单已经完成全额退款'
        : result.refund.status === 'WAITING_RETURN'
          ? '退款已在处理中，请继续退回商品'
          : '全额退款申请已提交，等待运营审核'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
    }
  } finally {
    afterSalesBusy.value = false
  }
}

async function submitRefundReturn(refund: OrderRefund | null) {
  if (!refund) return
  const carrier = returnCarrier.value.trim()
  const trackingNo = returnTrackingNo.value.trim()
  if (!carrier || !trackingNo) {
    ordersError.value = '请填写退货物流公司和物流单号'
    return
  }
  afterSalesBusy.value = true
  ordersError.value = ''
  ordersNotice.value = ''
  try {
    const result = await customerApi.submitReturn(
      refund.id,
      { carrier, trackingNo, note: returnNote.value.trim() },
      newRequestKey('return'),
    )
    replaceOrder(result.order)
    resetAfterSalesDraft()
    ordersNotice.value = '退货物流已提交，等待运营确认入库并退款'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      ordersError.value = errorMessage(cause)
    }
  } finally {
    afterSalesBusy.value = false
  }
}

function replaceOrder(updated: ShopOrder) {
  orders.value = orders.value.map((order) => (order.id === updated.id ? updated : order))
  if (selectedOrder.value?.id === updated.id) selectedOrder.value = updated
}

function newRequestKey(prefix: string): string {
  const random =
    typeof crypto !== 'undefined' && 'randomUUID' in crypto
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(16).slice(2)}`
  return `${prefix}-${random}`
}

function orderStatusLabel(status: ShopOrder['status']): string {
  return {
    PENDING_PAYMENT: '待支付',
    PAID: '已支付',
    CANCELLED: '已取消',
    SHIPPED: '已发货',
    COMPLETED: '已完成',
    REFUNDED: '已退款',
  }[status]
}

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'
}

function closeAccountModal() {
  if (accountModal.value === 'auth') {
    pendingSkuId.value = null
  }
  accountModal.value = ''
}

async function submitAuth() {
  authError.value = ''
  if (authMode.value === 'register' && authForm.password !== authForm.confirmPassword) {
    authError.value = '两次输入的密码不一致'
    return
  }
  authBusy.value = true
  try {
    session.value =
      authMode.value === 'register'
        ? await customerApi.register(authForm.username.trim(), authForm.password)
        : await customerApi.login(authForm.username.trim(), authForm.password)
    authForm.password = ''
    authForm.confirmPassword = ''
    await loadCustomerData()
    const skuId = pendingSkuId.value
    pendingSkuId.value = null
    if (skuId !== null) {
      await addSkuToCart(skuId)
      accountModal.value = 'cart'
    } else {
      accountModal.value = ''
    }
  } catch (cause) {
    authError.value = errorMessage(cause)
  } finally {
    authBusy.value = false
  }
}

async function logout() {
  try {
    await customerApi.logout()
  } catch {
    // Local customer state is cleared even if the server session already expired.
  }
  clearCustomerState()
  accountModal.value = ''
}

function applyCart(value: CustomerCart) {
  cart.value = value
  for (const item of value.items) {
    cartDraft[item.skuId] = item.quantity
  }
}

async function loadCustomerData() {
  if (!session.value) return
  try {
    const [addressList, cartValue] = await Promise.all([
      customerApi.listAddresses(),
      customerApi.getCart(),
    ])
    addresses.value = addressList
    applyCart(cartValue)
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      return
    }
    cartError.value = errorMessage(cause)
  }
}

async function addSkuToCart(skuId: number) {
  if (!session.value) {
    pendingSkuId.value = skuId
    openAuth('login', '登录或注册后即可把该规格加入购物车。')
    return
  }
  cartBusySku.value = skuId
  cartError.value = ''
  detailNotice.value = ''
  try {
    applyCart(await customerApi.addCartItem(skuId, 1))
    detailNotice.value = '已加入购物车。'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      pendingSkuId.value = skuId
      openAuth('login', '会话已失效，请重新登录后继续。')
      return
    }
    detailNotice.value = errorMessage(cause)
  } finally {
    cartBusySku.value = null
  }
}

async function updateCartItem(skuId: number) {
  const quantity = Number(cartDraft[skuId])
  if (!Number.isInteger(quantity) || quantity < 1 || quantity > 99) {
    cartError.value = '数量必须是 1～99 的整数'
    return
  }
  cartBusySku.value = skuId
  cartError.value = ''
  try {
    applyCart(await customerApi.updateCartItem(skuId, quantity))
    cartNotice.value = '购物车数量已更新'
  } catch (cause) {
    if (!isCustomerSession(cause)) cartError.value = errorMessage(cause)
    else {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    }
  } finally {
    cartBusySku.value = null
  }
}

async function removeCartItem(skuId: number) {
  cartBusySku.value = skuId
  cartError.value = ''
  try {
    applyCart(await customerApi.removeCartItem(skuId))
    delete cartDraft[skuId]
    cartNotice.value = '已从购物车移除'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      cartError.value = errorMessage(cause)
    }
  } finally {
    cartBusySku.value = null
  }
}

function resetAddressForm() {
  editingAddressId.value = null
  addressForm.recipientName = ''
  addressForm.phone = ''
  addressForm.province = ''
  addressForm.city = ''
  addressForm.district = ''
  addressForm.detailAddress = ''
  addressError.value = ''
}

function editAddress(address: CustomerAddress) {
  editingAddressId.value = address.id
  addressForm.recipientName = address.recipientName
  addressForm.phone = address.phone
  addressForm.province = address.province
  addressForm.city = address.city
  addressForm.district = address.district
  addressForm.detailAddress = address.detailAddress
  addressError.value = ''
  addressNotice.value = ''
}

function addressPayload(): CustomerAddressPayload {
  const payload: CustomerAddressPayload = {
    recipientName: addressForm.recipientName.trim(),
    phone: addressForm.phone.trim(),
    province: addressForm.province.trim(),
    city: addressForm.city.trim(),
    district: addressForm.district.trim(),
    detailAddress: addressForm.detailAddress.trim(),
  }
  if (editingAddressId.value !== null) {
    payload.version = addresses.value.find((item) => item.id === editingAddressId.value)?.version
  }
  return payload
}

async function saveAddress() {
  addressError.value = ''
  addressNotice.value = ''
  const payload = addressPayload()
  if (editingAddressId.value !== null && payload.version === undefined) {
    addressError.value = '地址版本缺失，请刷新后重试'
    return
  }
  addressBusy.value = true
  try {
    if (editingAddressId.value === null) {
      await customerApi.createAddress(payload)
      addressNotice.value = '收货地址已保存'
    } else {
      await customerApi.updateAddress(editingAddressId.value, payload)
      addressNotice.value = '收货地址已更新'
    }
    addresses.value = await customerApi.listAddresses()
    resetAddressForm()
    addressNotice.value = editingAddressId.value === null ? addressNotice.value : '收货地址已更新'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      addressError.value = errorMessage(cause)
    }
  } finally {
    addressBusy.value = false
  }
}

async function removeAddress(address: CustomerAddress) {
  if (!window.confirm(`确定删除「${address.recipientName}」的这条收货地址吗？`)) return
  addressBusy.value = true
  addressError.value = ''
  try {
    await customerApi.deleteAddress(address.id)
    addresses.value = await customerApi.listAddresses()
    if (editingAddressId.value === address.id) resetAddressForm()
    addressNotice.value = '收货地址已删除'
  } catch (cause) {
    if (isCustomerSession(cause)) {
      clearCustomerState()
      openAuth('login', '会话已失效，请重新登录。')
    } else {
      addressError.value = errorMessage(cause)
    }
  } finally {
    addressBusy.value = false
  }
}

onMounted(async () => {
  const categoryPromise = storeApi.listCategories().catch(() => [])
  const customerPromise = customerApi
    .me()
    .then(async (value) => {
      session.value = value
      await loadCustomerData()
    })
    .catch(() => clearCustomerState())
  try {
    categories.value = await categoryPromise
  } catch {
    categories.value = []
  }
  await Promise.all([customerPromise, loadProducts()])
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
          <button v-if="session" type="button" class="nav-link" @click="openAddresses">收货地址</button>
          <button v-if="session" type="button" class="nav-link" @click="openOrders">我的订单</button>
          <button type="button" class="nav-link nav-link--cart" @click="openCart">
            购物车
            <span v-if="cart.totalQuantity > 0" class="nav-count">{{ cart.totalQuantity }}</span>
          </button>
          <span v-if="session" class="account-chip">买家 {{ session.username }}</span>
          <button v-if="session" type="button" class="nav-link" @click="logout">退出</button>
          <button v-else type="button" class="btn btn-primary btn--compact" @click="openAuth('login')">登录 / 注册</button>
          <span class="nav-divider" aria-hidden="true"></span>
          <a class="btn btn-ghost btn--compact" href="/admin.html">运营后台</a>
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
            <div><strong>{{ categories.length || '—' }}</strong><span>生活品类</span></div>
            <div><strong>{{ products.length }}</strong><span>{{ activeCategory ? '分类好物' : '件精选商品' }}</span></div>
            <div><strong>真实库存</strong><span>规格级可见</span></div>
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
              <span>价格与库存以当前数据为准</span>
            </div>
            <div class="spec-purchase-list">
              <div v-for="sku in detail.skus" :key="sku.id" class="spec-purchase-row">
                <div>
                  <strong>{{ sku.specLabel }}</strong>
                  <span>{{ stockLabel(sku) }}</span>
                </div>
                <span class="price">{{ formatPrice(sku.priceCents) }}</span>
                <button
                  type="button"
                  class="btn btn-primary btn-card"
                  :disabled="sku.availableStock <= 0 || cartBusySku === sku.id"
                  @click="addSkuToCart(sku.id)"
                >
                  {{ sku.availableStock <= 0 ? '暂时缺货' : cartBusySku === sku.id ? '加入中…' : '加入购物车' }}
                </button>
              </div>
            </div>
            <p v-if="detailNotice" class="alert alert--success product-action-notice">{{ detailNotice }}</p>
            <p class="product-modal__notice">
              加入购物车后可按实时库存提交订单，并在 30 分钟内完成模拟支付；待支付订单也可主动取消。
            </p>
          </div>
        </template>
      </section>
    </div>

    <div v-if="accountModal" class="modal-backdrop" @click.self="closeAccountModal">
      <section
        v-if="accountModal === 'auth'"
        class="modal account-modal account-modal--auth"
        role="dialog"
        aria-modal="true"
        aria-label="买家登录与注册"
      >
        <button type="button" class="modal__close" aria-label="关闭" @click="closeAccountModal">×</button>
        <p class="eyebrow">CUSTOMER ACCOUNT</p>
        <h2>{{ authMode === 'login' ? '买家登录' : '注册买家账号' }}</h2>
        <p v-if="authHint" class="muted modal__hint">{{ authHint }}</p>
        <div class="account-tabs">
          <button type="button" :class="{ 'account-tabs__active': authMode === 'login' }" @click="authMode = 'login'; authError = ''">
            登录
          </button>
          <button type="button" :class="{ 'account-tabs__active': authMode === 'register' }" @click="authMode = 'register'; authError = ''">
            注册
          </button>
        </div>
        <form class="stack" @submit.prevent="submitAuth">
          <label class="field">
            <span>用户名</span>
            <input
              v-model="authForm.username"
              autocomplete="username"
              minlength="3"
              maxlength="40"
              pattern="[A-Za-z0-9][A-Za-z0-9._-]{2,39}"
              placeholder="3～40 位字母、数字或 . _ -"
              required
            />
          </label>
          <label class="field">
            <span>密码</span>
            <input
              v-model="authForm.password"
              type="password"
              :autocomplete="authMode === 'login' ? 'current-password' : 'new-password'"
              minlength="8"
              maxlength="72"
              placeholder="至少 8 个字符"
              required
            />
          </label>
          <label v-if="authMode === 'register'" class="field">
            <span>确认密码</span>
            <input
              v-model="authForm.confirmPassword"
              type="password"
              autocomplete="new-password"
              minlength="8"
              maxlength="72"
              required
            />
          </label>
          <p v-if="authError" class="alert alert--error">{{ authError }}</p>
          <button type="submit" class="btn btn-primary btn-block" :disabled="authBusy">
            {{ authBusy ? '处理中…' : authMode === 'login' ? '登录' : '注册并登录' }}
          </button>
          <p class="muted auth-card__foot">
            管理员请前往 <a href="/admin.html">运营后台</a> 登录；两个入口会明确区分身份域。
          </p>
        </form>
      </section>

      <section
        v-else-if="accountModal === 'addresses'"
        class="modal account-modal"
        role="dialog"
        aria-modal="true"
        aria-label="收货地址"
      >
        <button type="button" class="modal__close" aria-label="关闭" @click="closeAccountModal">×</button>
        <div class="account-modal__head">
          <div>
            <p class="eyebrow">ADDRESS BOOK</p>
            <h2>收货地址</h2>
            <p class="muted">买家 {{ session?.username }} · 最多保存 20 条地址</p>
          </div>
          <button type="button" class="btn btn-ghost" @click="resetAddressForm">+ 新增地址</button>
        </div>
        <p v-if="addressError" class="alert alert--error">{{ addressError }}</p>
        <p v-if="addressNotice" class="alert alert--success">{{ addressNotice }}</p>
        <div class="address-layout">
          <div class="address-list">
            <p v-if="addresses.length === 0" class="empty-inline">还没有地址，请在右侧填写第一条地址。</p>
            <article v-for="address in addresses" :key="address.id" class="address-card">
              <div>
                <strong>{{ address.recipientName }}</strong>
                <span>{{ address.phone }}</span>
              </div>
              <p>{{ address.province }} {{ address.city }} {{ address.district }} {{ address.detailAddress }}</p>
              <div class="address-card__actions">
                <button type="button" class="btn btn-link" @click="editAddress(address)">编辑</button>
                <button type="button" class="btn btn-link btn-link--danger" :disabled="addressBusy" @click="removeAddress(address)">
                  删除
                </button>
              </div>
            </article>
          </div>
          <form class="stack address-form" @submit.prevent="saveAddress">
            <h3>{{ editingAddressId === null ? '新增地址' : '编辑地址' }}</h3>
            <div class="field-row">
              <label class="field">
                <span>收件人</span>
                <input v-model="addressForm.recipientName" maxlength="60" required />
              </label>
              <label class="field">
                <span>联系电话</span>
                <input v-model="addressForm.phone" maxlength="30" pattern="[0-9+() -]{6,30}" required />
              </label>
            </div>
            <div class="field-row field-row--three">
              <label class="field">
                <span>省份</span>
                <input v-model="addressForm.province" maxlength="60" required />
              </label>
              <label class="field">
                <span>城市</span>
                <input v-model="addressForm.city" maxlength="60" required />
              </label>
              <label class="field">
                <span>区县</span>
                <input v-model="addressForm.district" maxlength="60" required />
              </label>
            </div>
            <label class="field">
              <span>详细地址</span>
              <textarea v-model="addressForm.detailAddress" rows="2" maxlength="240" required></textarea>
            </label>
            <div class="form-actions">
              <button type="submit" class="btn btn-primary" :disabled="addressBusy">
                {{ addressBusy ? '保存中…' : editingAddressId === null ? '保存地址' : '保存修改' }}
              </button>
              <button v-if="editingAddressId !== null" type="button" class="btn btn-ghost" @click="resetAddressForm">
                取消编辑
              </button>
            </div>
          </form>
        </div>
      </section>

      <section
        v-else-if="accountModal === 'cart'"
        class="modal account-modal account-modal--wide"
        role="dialog"
        aria-modal="true"
        aria-label="购物车"
      >
        <button type="button" class="modal__close" aria-label="关闭" @click="closeAccountModal">×</button>
        <div class="account-modal__head">
          <div>
            <p class="eyebrow">SHOPPING BAG</p>
            <h2>购物车</h2>
            <p class="muted">买家 {{ session?.username }} · 共 {{ cart.totalQuantity }} 件</p>
          </div>
          <button type="button" class="btn btn-ghost" @click="closeAccountModal">继续选购</button>
        </div>
        <p v-if="cartError" class="alert alert--error">{{ cartError }}</p>
        <p v-if="cartNotice" class="alert alert--success">{{ cartNotice }}</p>
        <div v-if="cart.items.length === 0" class="empty-state cart-empty">
          <h2>购物车还是空的</h2>
          <p>回到商品详情选择有库存的规格加入购物车。</p>
        </div>
        <div v-else class="cart-list">
          <article v-for="item in cart.items" :key="item.skuId" class="cart-row" :class="{ 'cart-row--disabled': !item.purchasable }">
            <img v-if="item.imageUrl" :src="item.imageUrl" :alt="item.productName" />
            <span v-else class="cart-row__placeholder">{{ item.productName.slice(0, 1) }}</span>
            <div class="cart-row__main">
              <strong>{{ item.productName }}</strong>
              <span>{{ item.specLabel }} · {{ item.skuCode }}</span>
              <span v-if="!item.purchasable" class="badge badge--draft">规格已停用或商品已下架</span>
              <span v-else-if="!item.stockEnough" class="badge badge--draft">库存不足，当前可用 {{ item.availableStock }}</span>
              <span v-else class="muted">当前库存 {{ item.availableStock }} 件</span>
            </div>
            <div class="cart-row__price">
              <span class="price">{{ formatPrice(item.unitPriceCents) }}</span>
              <span>小计 {{ formatPrice(item.lineTotalCents) }}</span>
            </div>
            <div class="cart-row__actions">
              <input
                v-model.number="cartDraft[item.skuId]"
                class="quantity-input"
                type="number"
                min="1"
                max="99"
                :disabled="!item.purchasable || cartBusySku === item.skuId"
                aria-label="购买数量"
              />
              <button
                type="button"
                class="btn btn-ghost"
                :disabled="!item.purchasable || cartBusySku === item.skuId"
                @click="updateCartItem(item.skuId)"
              >
                更新
              </button>
              <button
                type="button"
                class="btn btn-link btn-link--danger"
                :disabled="cartBusySku === item.skuId"
                @click="removeCartItem(item.skuId)"
              >
                移除
              </button>
            </div>
          </article>
        </div>
        <div v-if="cart.items.length > 0" class="cart-summary">
          <div>
            <span>待结算金额（结算时将重新确认价格）</span>
            <strong>{{ formatPrice(cart.totalPriceCents) }}</strong>
          </div>
          <button type="button" class="btn btn-primary" @click="openCheckout">去结算</button>
        </div>
      </section>

      <section
        v-else-if="accountModal === 'checkout'"
        class="modal account-modal account-modal--wide"
        role="dialog"
        aria-modal="true"
        aria-label="确认结算"
      >
        <button type="button" class="modal__close" aria-label="关闭" @click="closeAccountModal">×</button>
        <div class="account-modal__head">
          <div>
            <p class="eyebrow">SECURE CHECKOUT</p>
            <h2>确认订单</h2>
            <p class="muted">价格、可售状态与库存以服务端本次报价为准</p>
          </div>
          <button type="button" class="btn btn-ghost" @click="accountModal = 'cart'">返回购物车</button>
        </div>
        <label class="field checkout-address">
          <span>收货地址</span>
          <select v-model.number="selectedAddressId" :disabled="checkoutBusy" @change="refreshCheckoutPreview">
            <option v-for="address in addresses" :key="address.id" :value="address.id">
              {{ address.recipientName }} · {{ address.phone }} · {{ address.province }} {{ address.city }}
              {{ address.district }} {{ address.detailAddress }}
            </option>
          </select>
        </label>
        <p v-if="checkoutError" class="alert alert--error">{{ checkoutError }}</p>
        <p v-if="checkoutNotice" class="alert alert--success">{{ checkoutNotice }}</p>
        <p v-if="checkoutBusy && !checkoutPreview" class="empty-state">正在重新计算价格与库存…</p>
        <template v-else-if="checkoutPreview">
          <div class="order-item-list">
            <article v-for="line in checkoutPreview.lines" :key="line.skuId" class="order-item">
              <img v-if="line.imageUrl" :src="line.imageUrl" :alt="line.productName" />
              <span v-else class="cart-row__placeholder">{{ line.productName.slice(0, 1) }}</span>
              <div class="order-item__main">
                <strong>{{ line.productName }}</strong>
                <span>{{ line.specLabel }} · {{ line.skuCode }}</span>
                <span v-if="!line.purchasable" class="badge badge--draft">
                  {{ line.availableStock < line.quantity ? `库存不足，仅剩 ${line.availableStock} 件` : '已下架或停用' }}
                </span>
              </div>
              <span>{{ formatPrice(line.unitPriceCents) }} × {{ line.quantity }}</span>
              <strong>{{ formatPrice(line.lineTotalCents) }}</strong>
            </article>
          </div>
          <div class="checkout-total">
            <div>
              <span>应付总额</span>
              <strong>{{ formatPrice(checkoutPreview.totalAmountCents) }}</strong>
            </div>
            <button
              type="button"
              class="btn btn-primary"
              :disabled="checkoutBusy || checkoutPreview.lines.some((line) => !line.purchasable)"
              @click="confirmCheckout"
            >
              {{ checkoutBusy ? '正在锁定库存…' : '提交订单并预留库存' }}
            </button>
          </div>
          <p class="muted checkout-note">
            提交后库存最多预留 30 分钟。模拟支付不会发起真实扣款；支付失败不会消耗预留，取消或超时会释放库存。
          </p>
        </template>
      </section>

      <section
        v-else
        class="modal account-modal account-modal--wide"
        role="dialog"
        aria-modal="true"
        aria-label="我的订单"
      >
        <button type="button" class="modal__close" aria-label="关闭" @click="closeAccountModal">×</button>
        <div class="account-modal__head">
          <div>
            <p class="eyebrow">ORDER ARCHIVE</p>
            <h2>我的订单</h2>
            <p class="muted">共 {{ orders.length }} 笔订单 · 订单与商品信息均保留快照</p>
          </div>
          <button type="button" class="btn btn-ghost" :disabled="ordersBusy" @click="loadOrders">
            {{ ordersBusy ? '刷新中…' : '刷新订单' }}
          </button>
        </div>
        <p v-if="ordersError" class="alert alert--error">{{ ordersError }}</p>
        <p v-if="ordersNotice" class="alert alert--success">{{ ordersNotice }}</p>
        <p v-if="ordersBusy && orders.length === 0" class="empty-state">正在加载订单…</p>
        <div v-else-if="orders.length === 0" class="empty-state">
          <h2>还没有订单</h2>
          <p>从购物车确认收货地址并提交订单后，可以在这里完成模拟支付或取消。</p>
        </div>
        <template v-else>
          <div class="order-list">
            <button
              v-for="order in orders"
              :key="order.id"
              type="button"
              class="order-row"
              :class="{ 'order-row--active': selectedOrder?.id === order.id }"
              @click="viewOrder(order)"
            >
              <span><strong>{{ order.orderNo }}</strong><small>{{ formatTime(order.createdAt) }}</small></span>
              <span class="order-status" :class="`order-status--${order.status.toLowerCase()}`">
                {{ orderStatusLabel(order.status) }}
              </span>
              <strong>{{ formatPrice(order.totalAmountCents) }}</strong>
            </button>
          </div>
          <article v-if="selectedOrder" class="order-detail">
            <div class="order-detail__head">
              <div>
                <p class="eyebrow">ORDER DETAIL</p>
                <h3>{{ selectedOrder.orderNo }}</h3>
                <span class="order-status" :class="`order-status--${selectedOrder.status.toLowerCase()}`">
                  {{ orderStatusLabel(selectedOrder.status) }}
                </span>
              </div>
              <div class="order-detail__actions" v-if="selectedOrder.status === 'PENDING_PAYMENT'">
                <button
                  type="button"
                  class="btn btn-primary"
                  :disabled="paymentBusyOrderId === selectedOrder.id"
                  @click="payOrder(selectedOrder, 'SUCCESS')"
                >
                  {{ paymentBusyOrderId === selectedOrder.id ? '处理中…' : '模拟支付成功' }}
                </button>
                <button
                  type="button"
                  class="btn btn-ghost"
                  :disabled="paymentBusyOrderId === selectedOrder.id"
                  @click="payOrder(selectedOrder, 'FAILED')"
                >
                  模拟支付失败
                </button>
                <button
                  type="button"
                  class="btn btn-link btn-link--danger"
                  :disabled="paymentBusyOrderId === selectedOrder.id"
                  @click="cancelOrder(selectedOrder)"
                >
                  取消订单
                </button>
              </div>
            </div>
            <dl class="order-facts">
              <div><dt>下单时间</dt><dd>{{ formatTime(selectedOrder.createdAt) }}</dd></div>
              <div><dt>支付截止</dt><dd>{{ formatTime(selectedOrder.expiresAt) }}</dd></div>
              <div v-if="selectedOrder.paidAt"><dt>支付时间</dt><dd>{{ formatTime(selectedOrder.paidAt) }}</dd></div>
              <div v-if="selectedOrder.cancelledAt">
                <dt>取消时间</dt>
                <dd>{{ formatTime(selectedOrder.cancelledAt) }} · {{ selectedOrder.cancelReason === 'EXPIRED' ? '超时关闭' : '买家取消' }}</dd>
              </div>
            </dl>
            <div class="order-address">
              <strong>{{ selectedOrder.recipientName }} · {{ selectedOrder.phone }}</strong>
              <span>
                {{ selectedOrder.province }} {{ selectedOrder.city }} {{ selectedOrder.district }}
                {{ selectedOrder.detailAddress }}
              </span>
              <small>地址快照版本 v{{ selectedOrder.addressVersion }}，之后修改地址簿不会改变本订单</small>
            </div>
            <div class="order-item-list">
              <div v-for="item in selectedOrder.items" :key="item.skuId" class="order-item">
                <img v-if="item.imageUrl" :src="item.imageUrl" :alt="item.productName" />
                <span v-else class="cart-row__placeholder">{{ item.productName.slice(0, 1) }}</span>
                <div class="order-item__main">
                  <strong>{{ item.productName }}</strong>
                  <span>{{ item.specLabel }} · {{ item.skuCode }}</span>
                </div>
                <span>{{ formatPrice(item.unitPriceCents) }} × {{ item.quantity }}</span>
                <strong>{{ formatPrice(item.lineTotalCents) }}</strong>
              </div>
            </div>
            <div class="order-detail__total">
              <span>订单总额（{{ selectedOrder.currency }}）</span>
              <strong>{{ formatPrice(selectedOrder.totalAmountCents) }}</strong>
            </div>

            <section v-if="selectedOrder.shipment" class="after-sales-card">
              <div class="after-sales-card__head">
                <div>
                  <p class="eyebrow">FULFILLMENT</p>
                  <h4>物流履约</h4>
                </div>
                <button
                  v-if="selectedOrder.status === 'SHIPPED' && !isActiveRefund(selectedOrder.refund)"
                  type="button"
                  class="btn btn-primary"
                  :disabled="afterSalesBusy"
                  @click="confirmReceipt(selectedOrder)"
                >
                  {{ afterSalesBusy ? '处理中…' : '确认收货' }}
                </button>
              </div>
              <dl class="order-facts">
                <div><dt>物流公司</dt><dd>{{ selectedOrder.shipment.carrier }}</dd></div>
                <div><dt>物流单号</dt><dd>{{ selectedOrder.shipment.trackingNo }}</dd></div>
                <div><dt>发货时间</dt><dd>{{ formatTime(selectedOrder.shipment.shippedAt) }}</dd></div>
                <div v-if="selectedOrder.shipment.receivedAt">
                  <dt>确认收货</dt><dd>{{ formatTime(selectedOrder.shipment.receivedAt) }}</dd>
                </div>
              </dl>
              <p v-if="selectedOrder.shipment.note" class="muted">{{ selectedOrder.shipment.note }}</p>
            </section>

            <section class="after-sales-card">
              <div class="after-sales-card__head">
                <div>
                  <p class="eyebrow">AFTER-SALES</p>
                  <h4>全额退款与退货</h4>
                </div>
                <span
                  v-if="selectedOrder.refund"
                  class="badge"
                  :class="selectedOrder.refund.status === 'SUCCEEDED' ? 'badge--ok' : 'badge--draft'"
                >
                  {{ refundStatusLabel(selectedOrder.refund.status) }}
                </span>
              </div>

              <p v-if="isActiveRefund(selectedOrder.refund)" class="muted">
                处理中的退款会暂时阻止发货或确认收货；运营审核和退货入库完成前请勿重复提交。
              </p>

              <template v-if="selectedOrder.refund">
                <div class="refund-summary">
                  <strong>整单退款 {{ formatPrice(selectedOrder.refund.amountCents) }}</strong>
                  <span>申请原因：{{ selectedOrder.refund.reason }}</span>
                  <small v-if="selectedOrder.refund.reviewedAt">
                    运营处理 {{ formatTime(selectedOrder.refund.reviewedAt) }}
                    <template v-if="selectedOrder.refund.reviewNote">
                      · {{ selectedOrder.refund.reviewNote }}
                    </template>
                  </small>
                </div>
              </template>

              <form
                v-if="canRequestRefund(selectedOrder)"
                class="after-sales-form"
                @submit.prevent="requestRefund(selectedOrder)"
              >
                <label class="field">
                  <span>{{ selectedOrder.refund?.status === 'REJECTED' ? '补充原因并重新申请' : '退款原因' }}</span>
                  <textarea
                    v-model="refundReason"
                    rows="2"
                    maxlength="500"
                    placeholder="说明申请整单退款的原因"
                    required
                  />
                </label>
                <button class="btn btn-ghost" type="submit" :disabled="afterSalesBusy">
                  {{ afterSalesBusy ? '提交中…' : selectedOrder.refund?.status === 'REJECTED' ? '重新申请' : '申请全额退款' }}
                </button>
              </form>

              <template v-if="selectedOrder.refund?.status === 'WAITING_RETURN'">
                <div v-if="selectedOrder.refund.returnSubmittedAt" class="return-summary">
                  <strong>退货物流已提交</strong>
                  <span>
                    {{ selectedOrder.refund.returnCarrier }} · {{ selectedOrder.refund.returnTrackingNo }}
                  </span>
                  <small>提交时间：{{ formatTime(selectedOrder.refund.returnSubmittedAt) }}</small>
                  <p v-if="selectedOrder.refund.returnNote" class="muted">
                    {{ selectedOrder.refund.returnNote }}
                  </p>
                </div>
                <form v-else class="after-sales-form after-sales-form--return" @submit.prevent="submitRefundReturn(selectedOrder.refund)">
                  <label class="field">
                    <span>退货物流公司</span>
                    <input v-model="returnCarrier" maxlength="60" placeholder="例如：顺丰模拟" required />
                  </label>
                  <label class="field">
                    <span>退货物流单号</span>
                    <input v-model="returnTrackingNo" maxlength="100" placeholder="填写退回商品的物流单号" required />
                  </label>
                  <label class="field field--grow">
                    <span>退货备注</span>
                    <input v-model="returnNote" maxlength="240" placeholder="选填，例如：原包装完整" />
                  </label>
                  <button class="btn btn-primary" type="submit" :disabled="afterSalesBusy">
                    {{ afterSalesBusy ? '提交中…' : '提交退货物流' }}
                  </button>
                </form>
              </template>

              <p v-if="selectedOrder.refund?.status === 'REQUESTED'" class="refund-hint">
                运营审核通过后：未发货订单会直接完成退款；已发货或已完成订单需要继续提交退货物流。
              </p>
              <p v-if="selectedOrder.refund?.status === 'SUCCEEDED'" class="alert alert--success">
                全额退款已完成，整单商品库存已回补。
              </p>
            </section>
          </article>
        </template>
      </section>
    </div>

    <footer class="site-footer store-footer">
      <strong>SRE 生活选物</strong>
      <span>Java 电商演示店铺 · 买家和交易数据持久化于 MySQL · 图片仅作商品展示</span>
    </footer>
  </div>
</template>
