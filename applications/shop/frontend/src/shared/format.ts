import { ApiError } from './api'

export function formatPrice(cents: number): string {
  return new Intl.NumberFormat('zh-CN', {
    style: 'currency',
    currency: 'CNY',
    minimumFractionDigits: 2,
  }).format(cents / 100)
}

export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    const details = error.fields ? Object.values(error.fields).filter(Boolean) : []
    return details.length > 0 ? `${error.message}：${details.join('；')}` : error.message
  }
  if (error instanceof Error) return error.message
  return '请求失败，请稍后重试'
}
